package com.epic60869.sky2m.features.mining.extras;

import com.epic60869.sky2m.config.Sky2MConfig;
import com.epic60869.sky2m.custom.util.Compat;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.world.InteractionResult;
import com.epic60869.sky2m.features.core.*;
import com.epic60869.sky2m.features.mining.OrderedWaypoints;
import com.epic60869.sky2m.features.misc.items.Sky2MStorageSearch;
import com.epic60869.sky2m.price.Sky2MPriceTooltip;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static com.epic60869.sky2m.features.mining.extras.ShaftValues.Sample;

public final class ShaftJournal {
    private static final Map<String,String> TYPES = Map.ofEntries(
        Map.entry("AMET","Amethyst"), Map.entry("AQUA","Aquamarine"), Map.entry("JADE","Jade"),
        Map.entry("JASP","Jasper"), Map.entry("LITT","Littlefoot's Den"), Map.entry("ONYX","Onyx"),
        Map.entry("OPAL","Opal"), Map.entry("PERI","Peridot"), Map.entry("RUBY","Ruby"),
        Map.entry("SAPP","Sapphire"), Map.entry("TITA","Titanium"), Map.entry("TOPA","Topaz"),
        Map.entry("AMBE","Amber"), Map.entry("CITR","Citrine"), Map.entry("TUNG","Tungsten"),
        Map.entry("UMBE","Umber"), Map.entry("FAIR","Fairy"));
    private static final Gson JSON = new Gson();
    private static Path folder, file;
    private static List<Run> history = new ArrayList<>();
    private static Run live;
    private static long lastEntry, searchStart, spawnSeconds, session = System.currentTimeMillis(), lastTick;
    private static boolean entering;
    private static long portalAt, warnedEntry;
    private record Use(String id, int count, long at) {}
    private static Use pending;
    private static final Map<String,Long> tunnelExpenses = new HashMap<>();

    private static int quantity(String id) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        int amount = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && id.equals(Compat.neuName(stack))) amount += stack.getCount();
        }
        return amount;
    }

    private static void checkUse() {
        if (pending == null) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || now() - pending.at > 4500 || !config().journal) {
            pending = null;
        } else if (quantity(pending.id) < pending.count) {
            if (recording()) live.used.merge(pending.id,1L,Long::sum);
            else if (Sky2MLocation.inGlaciteTunnels()) tunnelExpenses.merge(pending.id,1L,Long::sum);
            pending = null;
        }
    }
    private static final Map<String,Long> lastItems = new HashMap<>(), recentAmounts = new HashMap<>(), pendingDrops = new HashMap<>();
    private static long lootAt;
    private static final java.util.regex.Pattern ESSENCE = java.util.regex.Pattern.compile("\\+([\\d,]+) Fossil Essence\\b");

    static double npc(String id) {
        return Objects.requireNonNullElse(Sky2MPriceTooltip.npcSellPrice(id), 0d);
    }
    private static int ticks;

    private static final class Run {
        String code = "";
        long start, session, search, seconds, firstGem, lastGem;
        boolean npc;
        double expenses;
        Map<String,Long> gems = new LinkedHashMap<>(), drops = new LinkedHashMap<>(),
            used = new LinkedHashMap<>(), corpses = new LinkedHashMap<>();
        Map<String,Double> prices = new HashMap<>();

        double total(Map<String,Long> items) {
            double total = 0;
            for (var entry : items.entrySet()) {
                String id = entry.getKey();
                boolean cost = items == used;
                String key = cost ? "-" + id : id;
                double price = prices.getOrDefault(key, 0d);
                if (!prices.containsKey(key) && !id.startsWith("?")) {
                    if (npc) price = ShaftJournal.npc(id);
                    else price = cost ? ExtrasUtil.costById(id) : ExtrasUtil.unitById(id);
                    if (price > 0 || seconds > 0) prices.put(key, Math.max(0, price));
                }
                total += Math.max(0, price) * entry.getValue();
            }
            return total;
        }

        Sample sample() {
            long visit = seconds > 0 ? seconds : Math.max(1,(now() - start)/1000);
            double mining = firstGem == 0 ? 0 : Math.min(visit, Math.max(1,(lastGem-firstGem)/1000 + 1));
            double costs = total(used);
            double keys = used.entrySet().stream().filter(e -> e.getKey().endsWith("_KEY"))
                .mapToDouble(e -> e.getValue() * prices.getOrDefault("-" + e.getKey(),0d)).sum();
            return new Sample(code, search, visit, mining, total(gems), total(drops), keys, costs - keys + expenses);
        }
    }

    static MiningExtrasConfig.GlaciteMineshaft config() {
        var cfg = Sky2MConfig.current();
        return cfg == null ? null : cfg.mining.glaciteMineshaft;
    }

    private static long now() { return System.currentTimeMillis(); }
    private static void say(String message) { Sky2MAlerts.chat(Component.literal(message).withColor(0x77DDFF)); }
    private static String coins(double value) { return ExtrasUtil.coins(value); }
    private static String time(double seconds) { return Sky2MTime.seconds(Math.round(seconds)); }

    static String profileFileName() {
        var client = Minecraft.getInstance();
        if (client == null || client.player == null) return null;
        var player = client.player;
        String profile = Sky2MStorageSearch.currentProfile().replaceAll("[^A-Za-z0-9_-]", "");
        return player.getUUID() + "-" + profile + ".json";
    }

    private static void load() {
        if (live != null) return;
        String name = profileFileName();
        if (name == null) return;
        Path path = folder.resolve(name);
        if (path.equals(file)) return;
        file = path;
        history = new ArrayList<>();
        if (Files.exists(path)) try {
            Run[] runs = JSON.fromJson(Files.readString(path), Run[].class);
            for (Run r : runs) if (r != null && r.code != null && r.seconds > 0) history.add(r);
        } catch (Exception e) {
            file = null;
            say("Couldn't read the mineshaft journal. Leaving the original file untouched.");
        }
    }

    private static void save() {
        if (file == null) return;
        try {
            Files.createDirectories(folder);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, JSON.toJson(history));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { say("Mineshaft journal save failed: " + e.getMessage()); }
    }

    public static boolean recording() {
        return live != null && config() != null && config().journal;
    }

    public static void gem(String id, long count) {
        if (!recording() || count <= 0) return;
        // A corpse item may also appear as an inventory or sack gain on either side of its loot message.
        if (now() - lootAt < 4000) {
            long credit = pendingDrops.getOrDefault(id, 0L);
            pendingDrops.put(id, Math.max(0,credit-count));
            count -= Math.min(count,credit);
            if (count == 0) return;
        }
        lastItems.put(id, now());
        recentAmounts.put(id,count);
        if (live.firstGem == 0) live.firstGem = now();
        live.lastGem = now();
        live.gems.merge(id, count, Long::sum);
    }

    static void corpse(String type, String key, List<ExtrasUtil.Loot> loot) {
        if (!recording()) return;
        live.corpses.merge(type, 1L, Long::sum);
        if (now()-lootAt >= 4000) pendingDrops.clear();
        lootAt = now();
        if (key != null) live.used.merge(key, 1L, Long::sum);
        for (var item : loot) {
            String id = ExtrasUtil.idByName(item.name());
            live.drops.merge(id.isEmpty() ? "?" + item.name() : id, (long)item.amount(), Long::sum);
            long duplicate = now() - lastItems.getOrDefault(id,0L) < 2500
                ? Math.min(recentAmounts.getOrDefault(id,0L),item.amount()) : 0;
            if (duplicate > 0) {
                live.gems.computeIfPresent(id,(k,n) -> n <= duplicate ? null : n-duplicate);
                recentAmounts.remove(id);
                if (live.gems.isEmpty()) live.firstGem = live.lastGem = 0;
            }
            pendingDrops.merge(id,item.amount()-duplicate,Long::sum);
        }
    }

    private static void chat(String text) {
        var c = config();
        if (c == null) return;
        if (Sky2MLocation.inDwarvenMines() && (text.equals("WOW! You found a Glacite Mineshaft portal!")
                || text.equals("MINESHAFT! A Mineshaft portal spawned nearby!"))) {
            if (searchStart > 0 && text.startsWith("WOW!")) spawnSeconds = (now() - searchStart) / 1000;
            portalAt = now();
            searchStart = 0;
            long left = lastEntry + 30_000 - now();
            if (c.entryWarning && left > 0) say("Possible entry cooldown • wait about " + ((left+999)/1000) + "s");
        }
        if (!recording()) return;
        if (text.equals("You placed a Portable Campfire!")) live.used.merge("PORTABLE_CAMPFIRE",1L,Long::sum);
        var essence = ESSENCE.matcher(text);
        if (essence.find() && !text.contains(":")) live.drops.merge("ESSENCE_FOSSIL",
            Long.parseLong(essence.group(1).replace(",","")),Long::sum);
        if (text.equals("EXCAVATOR! You found a Suspicious Scrap!")) live.drops.merge("SUSPICIOUS_SCRAP",1L,Long::sum);
        if (text.matches("(?:Ruby|Amber|Jade|Amethyst|Topaz|Onyx|Aquamarine|Peridot|Citrine|Jasper|Opal|Sapphire) Crystal"))
            live.drops.put(text.toUpperCase(Locale.ROOT).replace(' ','_'),1L);
    }

    private static void area(String area) {
        if (recording()) {
            live.seconds = Math.max(1,(now()-live.start)/1000);
            if (live.code.isEmpty()) live.code = "Unknown";
            live.sample(); // Freeze prices on exit.
            history.add(live);
            save();
        }
        live = null;
        pending = null;
        entering = area.equals("Mineshaft");
        if (!entering) {
            if (!area.isEmpty() && !area.equals("Dwarven Mines")) {
                searchStart = spawnSeconds = 0;
                tunnelExpenses.clear();
            }
            return;
        }
        lastEntry = now();
        lastItems.clear();
        recentAmounts.clear();
        pendingDrops.clear();
        if (config() != null && config().journal) {
            load();
            live = new Run();
            live.start = lastEntry;
            live.session = session;
            live.npc = config().npcOnly;
            live.search = now() - portalAt <= 45_000 ? spawnSeconds : 0;
            live.used.putAll(tunnelExpenses);
        }
        tunnelExpenses.clear();
        searchStart = spawnSeconds = 0;
    }

    private static void tick() {
        if (++ticks % 5 != 0 || config() == null) return;
        checkUse();
        long remaining = lastEntry + 30000 - now();
        if (config().entryWarning && remaining > 0 && warnedEntry != lastEntry && Sky2MLocation.inDwarvenMines()
                && Minecraft.getInstance().gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen
                && Sky2MLocation.strip(screen.getTitle().getString()).trim().equals("Glacite Mineshaft")) {
            warnedEntry = lastEntry;
            say("Possible entry cooldown • wait about " + ((remaining+999)/1000) + "s");
        }
        if (now() - portalAt > 45_000) spawnSeconds = 0;
        if (!Sky2MLocation.inGlaciteTunnels()) searchStart = 0;
        else if (searchStart == 0 && spawnSeconds == 0) searchStart = now();
        if (lastTick > 0 && now() - lastTick > 120_000) searchStart = spawnSeconds = 0;
        lastTick = now();
        if (!entering || !Sky2MLocation.inMineshaft()) return;
        String code = OrderedWaypoints.shaftCode();
        if (code.isEmpty()) return;
        entering = false;
        GlaciteMineshaft.layout(code);
        if (live != null) live.code = code;
        if (config().shaftChat) {
            String name = TYPES.getOrDefault(code.substring(0,4),"Unknown");
            say(name + (code.endsWith("_C") ? " Crystal" : "") + " Mineshaft • " + code);
            if (recording()) estimate(code);
        }
    }

    private static List<Run> runs() {
        load();
        boolean npc = live != null ? live.npc : config().npcOnly;
        return history.stream().filter(r -> r.npc == npc).toList();
    }

    private static List<Sample> samples() {
        return runs().stream().map(Run::sample).toList();
    }

    private static void estimate(String code) {
        var e = ShaftValues.estimate(samples(), code);
        say(e.verdict() + " • " + code + " • " + e.samples() + " mined • avg spawn " +
            (e.spawn() > 0 ? time(e.spawn()) : "unknown") + (e.samples() > 0 ? "\nEst. mining net " + coins(e.expected())
            + " in " + time(e.seconds()) + " • " + coins(e.expected()*3600/e.seconds()) + "/h" : "")
            + (e.verdict().equals("Learning") ? "" : " • advantage " + coins(e.advantage())));
    }

    private static void detail(Run r) {
        Sample s = r.sample();
        say(s.code() + " • " + time(s.visit()) + " • " + (r.npc ? "NPC" : "Market") + " net " + coins(s.net())
            + "\nMined " + coins(s.gems()) + " " + r.gems + "\nCorpses " + r.corpses + " • drops " + coins(s.loot())
            + " " + r.drops + "\nExpenses " + coins(s.costs()) + " " + r.used + " • manual " + coins(r.expenses));
    }

    private static void list(int page) {
        List<Run> all = runs();
        if (all.isEmpty()) { say("No completed shafts yet in this pricing mode."); return; }
        StringBuilder text = new StringBuilder("Shaft journal • newest first");
        for (int i = (page - 1)*8; i < Math.min(page*8,all.size()); i++) {
            Run r = all.get(all.size()-1-i);
            text.append("\n#").append(i+1).append(" ").append(r.code).append(" • ").append(time(r.seconds))
                .append(" • ").append(coins(r.sample().net())).append(" • ").append(new java.util.Date(r.start));
        }
        say(text.toString());
    }

    private static void sessions() {
        var groups = new LinkedHashMap<Long,List<Sample>>();
        for (Run r : runs()) groups.computeIfAbsent(r.session, k -> new ArrayList<>()).add(r.sample());
        var all = samples();
        if (all.isEmpty()) { say("Complete a shaft to see session rates."); return; }
        double mean = all.stream().mapToDouble(Sample::loot).average().orElse(0);
        for (var entry : groups.reversed().entrySet().stream().limit(6).toList()) {
            var batch = entry.getValue();
            double net = batch.stream().mapToDouble(Sample::net).sum();
            double elapsed = batch.stream().mapToDouble(s -> s.visit()+s.search()).sum();
            double luck = batch.stream().mapToDouble(Sample::loot).sum() - batch.size()*mean;
            say(new java.util.Date(entry.getKey()) + " • " + batch.size() + " shafts • " + coins(net)
                + " • " + coins(net*3600/elapsed) + "/h • loot vs average " + coins(luck)
                + " • normalized " + coins((net-luck)*3600/elapsed) + "/h");
        }
    }

    private static int run(Runnable action) {
        if (config() == null || !config().journal) say("Enable Mineshaft Journal in Mining first.");
        else action.run();
        return 1;
    }

    static void init(Path dir) {
        folder = dir.resolve("sky2m/shaft-journal");
        UseItemCallback.EVENT.register((player,level,hand) -> {
            if (level.isClientSide() && config() != null && config().journal && (recording() || Sky2MLocation.inGlaciteTunnels())) {
                var stack = player.getItemInHand(hand);
                String name = Sky2MLocation.strip(Compat.realName(stack).getString());
                if (name.matches(".*(Chilled Pristine Potato|Filet O' Fortune|Fiesta Flask|Cold Resistance [IVX]+ (Splash )?Potion).*")) {
                    String id = Compat.neuName(stack);
                    if (!id.isEmpty()) pending = new Use(id,quantity(id),now());
                }
            }
            return InteractionResult.PASS;
        });
        Sky2MLocation.onAreaChange(ShaftJournal::area);
        Sky2MChat.onChat(message -> chat(message.text().trim()));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(
            ClientCommands.literal("s2shaft").executes(c -> run(() -> {
                if (live != null) detail(live);
                say("/s2shaft history [page] • view <number> • sessions • new • worth • expense <coins> • upgrade <cost> <yield %>");
            }))
            .then(ClientCommands.literal("history").executes(c -> run(() -> list(1)))
                .then(ClientCommands.argument("page", IntegerArgumentType.integer(1, 1000000))
                    .executes(c -> run(() -> list(IntegerArgumentType.getInteger(c,"page"))))))
            .then(ClientCommands.literal("view").then(ClientCommands.argument("number", IntegerArgumentType.integer(1))
                .executes(c -> run(() -> {
                    var all = runs();
                    int i = all.size() - IntegerArgumentType.getInteger(c,"number");
                    if (i < 0) say("No such run."); else detail(all.get(i));
                }))))
            .then(ClientCommands.literal("sessions").executes(c -> run(ShaftJournal::sessions)))
            .then(ClientCommands.literal("new").executes(c -> run(() -> {
                session = now();
                say("New session starts with your next shaft.");
            })))
            .then(ClientCommands.literal("worth").executes(c -> run(() -> {
                if (live != null && !live.code.isEmpty()) estimate(live.code); else say("Enter a mineshaft first.");
            })))
            .then(ClientCommands.literal("expense").then(ClientCommands.argument("coins",DoubleArgumentType.doubleArg(0,1e12))
                .executes(c -> run(() -> {
                    if (live == null) { say("Enter a mineshaft first."); return; }
                    live.expenses = DoubleArgumentType.getDouble(c,"coins");
                    say("Manual consumable expense set to " + coins(live.expenses));
                }))))
            .then(ClientCommands.literal("upgrade").then(ClientCommands.argument("cost",DoubleArgumentType.doubleArg(0,1e12))
                .then(ClientCommands.argument("percent",DoubleArgumentType.doubleArg(0.01,1000))
                    .executes(c -> run(() -> {
                        var u = ShaftValues.upgrade(samples(),DoubleArgumentType.getDouble(c,"cost"),DoubleArgumentType.getDouble(c,"percent"));
                        if (u.perHour() == 0) say("Record gemstone earnings first.");
                        else say("Estimated extra " + coins(u.perHour()) + "/h • payback " + String.format(Locale.ROOT,"%.1fh",u.paybackHours()));
                    })))))));
    }
}
