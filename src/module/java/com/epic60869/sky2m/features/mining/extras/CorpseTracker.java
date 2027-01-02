package com.epic60869.sky2m.features.mining.extras;

import com.epic60869.sky2m.features.core.Sky2MAlerts;
import com.epic60869.sky2m.features.core.Sky2MHuds;
import com.epic60869.sky2m.features.core.Sky2MLocation;
import com.google.gson.Gson;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CorpseTracker {
    private static final String ID = "corpse_tracker";
    private static final Gson JSON = new Gson();
    private static Path folder, file;
    private static Data data = new Data();
    private static double sessionProfit;
    private static boolean sessionNpc;
    private static boolean readable;

    private static final class Data {
        Map<String, Long> corpses = new LinkedHashMap<>();
        Map<String, Long> loot = new LinkedHashMap<>();
    }

    private CorpseTracker() {}

    static void init(Path configDir) {
        folder = configDir.resolve("sky2m/corpse-tracker");
        Sky2MHuds.setting(ID, CorpseTracker::enabled);
        Sky2MHuds.register(ID, "Corpse Tracker", () -> enabled() && Sky2MLocation.inMineshaft(),
            CorpseTracker::lines, List.of(Component.literal("Frozen Corpses • 12"),
                Component.literal("Lapis 8 • Tungsten 2 • Umber 1 • Vanguard 1"),
                Component.literal("Session profit 1.2M")), 8, 290);
    }

    private static boolean enabled() {
        var c = ShaftJournal.config();
        return c != null && c.corpseTracker;
    }

    private static void load() {
        String name = ShaftJournal.profileFileName();
        if (name == null || folder == null) return;
        Path path = folder.resolve(name);
        if (path.equals(file)) return;
        file = path;
        data = new Data();
        sessionProfit = 0;
        readable = true;
        if (!Files.exists(file)) return;
        try {
            Data saved = JSON.fromJson(Files.readString(file), Data.class);
            if (saved == null || saved.corpses == null || saved.loot == null) throw new IOException("Invalid tracker data");
            data = saved;
        } catch (IOException | RuntimeException e) {
            readable = false;
            Sky2MAlerts.chat(Component.literal("Couldn't read corpse tracker data. Saving paused.").withStyle(ChatFormatting.RED));
        }
    }

    private static void save() {
        if (!readable) return;
        try {
            Files.createDirectories(folder);
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, JSON.toJson(data));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Sky2MAlerts.chat(Component.literal("Couldn't save corpse tracker data.").withStyle(ChatFormatting.RED));
        }
    }

    static void record(String type, List<ExtrasUtil.Loot> loot, double net, boolean npc) {
        load();
        if (sessionNpc != npc) sessionProfit = 0;
        sessionNpc = npc;
        sessionProfit += net;
        data.corpses.merge(type, 1L, Long::sum);
        for (var item : loot) data.loot.merge(item.name(), (long) item.amount(), Long::sum);
        save();
    }

    public static void reset() {
        load();
        data = new Data();
        sessionProfit = 0;
        save();
    }

    public static long count() {
        load();
        return data.corpses.values().stream().mapToLong(Long::longValue).sum();
    }

    public static Map<String, Long> loot() {
        load();
        return new LinkedHashMap<>(data.loot);
    }

    public static String itemId(String name) {
        return ExtrasUtil.idByName(name);
    }

    private static Component countLine(String type, ChatFormatting colour) {
        return Component.literal(type + " ").withStyle(colour)
            .append(Component.literal(String.valueOf(data.corpses.getOrDefault(type, 0L))).withStyle(ChatFormatting.WHITE));
    }

    private static List<Component> lines() {
        long total = count();
        boolean npc = ShaftJournal.config().npcOnly;
        double profit = npc == sessionNpc ? sessionProfit : 0;
        return List.of(
            Component.literal("Frozen Corpses • " + total).withStyle(ChatFormatting.AQUA),
            countLine("Lapis", ChatFormatting.BLUE).copy().append("  ").append(countLine("Tungsten", ChatFormatting.GRAY)),
            countLine("Umber", ChatFormatting.GOLD).copy().append("  ").append(countLine("Vanguard", ChatFormatting.WHITE)),
            Component.literal(npc ? "Session profit (NPC) " : "Session profit ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(ExtrasUtil.coins(profit)).withStyle(profit < 0 ? ChatFormatting.RED : ChatFormatting.GREEN)));
    }
}
