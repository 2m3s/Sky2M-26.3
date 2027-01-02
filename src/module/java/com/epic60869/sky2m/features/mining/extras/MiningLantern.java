package com.epic60869.sky2m.features.mining.extras;

import com.epic60869.sky2m.features.core.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.regex.Pattern;

final class MiningLantern {
    private static final Pattern NAME = Pattern.compile("((?:Dwarven|Mithril|Titanium|Glacite) Lantern|Will-o'-wisp)\\s+(\\d{1,5})s");
    private static final List<String> TIERS = List.of("Dwarven Lantern","Mithril Lantern","Titanium Lantern","Glacite Lantern","Will-o'-wisp");
    private record Light(String type, Vec3 pos, long end) {
        boolean global() { return TIERS.indexOf(type) >= 3 && Sky2MLocation.inMineshaft(); }
        boolean active(Vec3 player) { return global() || pos.distanceToSqr(player) < 900; }
        int score(Vec3 player) { return (active(player) ? 10 : 0) + TIERS.indexOf(type); }
    }
    private static Light light;
    private static boolean inRange;
    private static int ticks;
    private static List<Component> lines = List.of();

    private static boolean enabled() {
        var c = ShaftJournal.config();
        return c != null && c.lantern;
    }

    static void init() {
        Sky2MLocation.onAreaChange(a -> { light = null; lines = List.of(); });
        Sky2MHuds.setting("mining_lantern", MiningLantern::enabled);
        Sky2MHuds.register("mining_lantern", "Mining Lantern", () -> enabled() && !lines.isEmpty(),
            () -> lines, List.of(Component.literal("Titanium Lantern 42s • 12/30m")), 150, 510);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 10 != 0) return;
            lines = List.of();
            if (!enabled() || mc.level == null || mc.player == null || !Sky2MLocation.inMiningIsland()) {
                light = null;
                return;
            }
            long now = System.currentTimeMillis();
            Vec3 me = mc.player.position();
            Light best = null;
            for (var entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof ArmorStand stand) || !stand.hasCustomName()) continue;
                var m = NAME.matcher(Sky2MLocation.strip(stand.getCustomName().getString()));
                if (!m.find()) continue;
                Light candidate = new Light(m.group(1), stand.position(), now + Long.parseLong(m.group(2)) * 1000);
                if (best == null || candidate.score(me) > best.score(me) ||
                    candidate.score(me) == best.score(me) && candidate.end > best.end) best = candidate;
            }
            boolean previous = light != null && inRange;
            if (best != null) light = best;
            if (light == null) return;
            if (light.end <= now) {
                if (previous) Sky2MAlerts.chat(Component.literal(light.type + " expired").withColor(0xFF5555));
                light = null;
                return;
            }
            inRange = light.active(me);
            if (previous && !inRange) Sky2MAlerts.chat(Component.literal(light.type + " out of range").withColor(0xFFAA00));
            String range = light.global() ? "Shaft-wide" : Math.round(light.pos.distanceTo(me)) + "/30m";
            lines = List.of(Component.literal(light.type + " " + ((light.end - now + 999) / 1000)
                + "s • " + range + (inRange ? "" : " OUT")).withColor(inRange ? 0x55FFAA : 0xFF5555));
        });
    }
}
