package com.epic60869.sky2m.features.mining.dwarven;

import com.epic60869.sky2m.config.Sky2MConfig;
import com.epic60869.sky2m.features.core.Sky2MLocation;
import com.epic60869.sky2m.features.core.Sky2MWorldRender;
import com.epic60869.sky2m.features.hunting.IslandGraph;
import com.epic60869.sky2m.features.misc.hud.Sky2MCommissionHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Commission and Emissary Waypoints: in the Dwarven Mines, a beam on where each unfinished commission is done, and on
 * the nearest Emissary once one is DONE. The spots are SkyHanni's Dwarven Mines island graph's (its area, mob and
 * {@code mines_emissary} nodes), the nearest node of the right name to you; the commissions are the tab list's, as the
 * Commissions HUD reads them.
 */
public final class CommissionWaypoints {
    private static final String GRAPH = "DWARVEN_MINES";
    /** Commission name words -> the graph node name that marks where it's done. */
    private static final List<String[]> TARGETS = List.of(
        new String[]{"lava springs", "Lava Springs"},
        new String[]{"royal mines", "Royal Mines"},
        new String[]{"cliffside veins", "Cliffside Veins"},
        new String[]{"rampart's quarry", "Rampart's Quarry"},
        new String[]{"upper mines", "Upper Mines"},
        new String[]{"goblin", "Goblin Burrows"},
        new String[]{"glacite walker", "Glacite Walker"},
        new String[]{"treasure hoarder", "Treasure Hoarder"});
    private static boolean loaded;
    private static Vec3 ice;
    private static long nextIceCheck;

    // The tunnel graph has no Glacite vein nodes. Check nearby packed ice instead of labelling another ore.
    private static Vec3 nearbyGlacite(Vec3 me) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !Sky2MLocation.inGlaciteTunnels()) return null;
        if (System.currentTimeMillis() < nextIceCheck) return ice;
        nextIceCheck = System.currentTimeMillis() + 1000;
        ice = null;
        BlockPos center = BlockPos.containing(me);
        // 26.3's withinManhattan takes one distance only: scan the same 14/7/14 box and keep the nearest exposed ice.
        int best = Integer.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-14, -7, -14), center.offset(14, 7, 14))) {
            int distance = p.distManhattan(center);
            if (distance >= best) continue;
            if (!mc.level.hasChunkAt(p) || !mc.level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.PACKED_ICE)) continue;
            if (mc.level.getBlockState(p.above()).isAir() || mc.level.getBlockState(p.north()).isAir()
                    || mc.level.getBlockState(p.south()).isAir() || mc.level.getBlockState(p.east()).isAir()
                    || mc.level.getBlockState(p.west()).isAir()) {
                ice = Vec3.atCenterOf(p.above());
                best = distance;
            }
        }
        return ice;
    }

    private static boolean tunnelTargets() {
        var c = Sky2MConfig.current();
        return c != null && c.mining.glaciteMineshaft.tunnelTargets;
    }

    private static String tunnelMaterial(String commission) {
        String name = commission.toUpperCase(Locale.ROOT);
        if (!name.contains("COLLECTOR")) return "";
        for (String material : List.of("AQUAMARINE", "PERIDOT", "CITRINE", "ONYX", "TUNGSTEN", "UMBER", "GLACITE")) {
            if (name.contains(material)) return material;
        }
        return "";
    }

    private static Vec3 tunnelSpot(IslandGraph graph, String commission, Vec3 me) {
        String material = tunnelMaterial(commission);
        if (material.equals("GLACITE")) return nearbyGlacite(me);
        if (material.isEmpty() || graph == null) return null;
        Vec3 best = null;
        for (int i : graph.withTag("grind_ores")) {
            String ore = Sky2MLocation.strip(graph.names[i]).toLowerCase(Locale.ROOT).replace(" gemstone", "");
            if (!material.equalsIgnoreCase(ore)) continue;
            if (best == null || graph.pos[i].distanceToSqr(me) < best.distanceToSqr(me)) best = graph.pos[i];
        }
        return best;
    }

    private CommissionWaypoints() {}

    private static Sky2MConfig.MiningCommissions config() {
        Sky2MConfig c = Sky2MConfig.current();
        return c == null ? null : c.mining.commissions;
    }

    /** Whether the commission list should be kept up to date for the waypoints (the HUD may be off). */
    public static boolean wantsCommissions() {
        Sky2MConfig.MiningCommissions c = config();
        if (c == null || !Sky2MLocation.inDwarvenMines()) return false;
        return c.waypoints || c.emissaryWaypoints || tunnelTargets();
    }

    public static void init() {
        Sky2MWorldRender.register(collector -> {
            if (!wantsCommissions()) return;
            if (!loaded) {
                loaded = true;
                IslandGraph.load(GRAPH);
                IslandGraph.load("GLACITE_TUNNELS");
            }
            IslandGraph graph = IslandGraph.get(GRAPH);
            Minecraft mc = Minecraft.getInstance();
            if (graph == null || mc.player == null) return;
            Vec3 me = mc.player.position();
            Sky2MConfig.MiningCommissions c = config();
            boolean anyDone = false;

            for (Map.Entry<String, Boolean> commission : Sky2MCommissionHud.current().entrySet()) {
                if (commission.getValue()) {
                    anyDone = true;
                    continue;
                }
                if (tunnelTargets()) {
                    Vec3 spot = tunnelSpot(IslandGraph.get("GLACITE_TUNNELS"), commission.getKey(), me);
                    if (spot != null) {
                        mark(collector, spot, commission.getKey(), 0x55FFCC, me);
                        continue;
                    }
                }
                if (!c.waypoints) continue;
                String target = targetOf(commission.getKey());
                Vec3 at = target == null ? null : nearestNamed(graph, target, null, me);
                if (at != null) mark(collector, at, commission.getKey(), 0x55FFFF, me);
            }
            if (anyDone && c.emissaryWaypoints) {
                Vec3 best = null;
                String name = null;
                for (int i : graph.withTag("mines_emissary")) {
                    if (best == null || graph.pos[i].distanceToSqr(me) < best.distanceToSqr(me)) {
                        best = graph.pos[i];
                        name = graph.names[i];
                    }
                }
                if (best != null) mark(collector, best, "Claim: " + name, 0x55FF55, me);
            }
        });
    }

    /** The graph node name for a commission ("Lava Springs Mithril" -> "Lava Springs"), or null for one done anywhere. */
    public static String targetOf(String commission) {
        String lower = commission.toLowerCase(Locale.ROOT);
        for (String[] t : TARGETS) if (lower.contains(t[0])) return t[1];
        return null;
    }

    private static Vec3 nearestNamed(IslandGraph graph, String name, String tag, Vec3 me) {
        Vec3 best = null;
        for (int i = 0; i < graph.pos.length; i++) {
            if (!name.equals(graph.names[i]) || tag != null && !graph.tags.get(i).contains(tag)) continue;
            if (best == null || graph.pos[i].distanceToSqr(me) < best.distanceToSqr(me)) best = graph.pos[i];
        }
        return best;
    }

    private static void mark(com.epic60869.sky2m.sb.utils.render.primitive.PrimitiveCollector collector, Vec3 at, String label,
                             int colour, Vec3 me) {
        BlockPos pos = BlockPos.containing(at.x, at.y - 1, at.z);
        float[] rgb = {(colour >> 16 & 255) / 255f, (colour >> 8 & 255) / 255f, (colour & 255) / 255f};
        collector.submitFilledBoxWithBeaconBeam(pos, rgb, 0.5f, true);
        Vec3 text = Vec3.atCenterOf(pos).add(0, 1.5, 0);
        collector.submitText(Component.literal(label).withColor(colour), text, 2f, true);
        collector.submitText(Component.literal(Math.round(me.distanceTo(at)) + "m").withStyle(ChatFormatting.YELLOW),
            text.add(0, -0.6, 0), 1.5f, true);
    }
}
