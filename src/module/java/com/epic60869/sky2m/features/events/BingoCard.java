package com.epic60869.sky2m.features.events;

import com.epic60869.sky2m.custom.util.Compat;
import com.epic60869.sky2m.features.core.Sky2MChat;
import com.epic60869.sky2m.features.core.Sky2MHuds;
import com.epic60869.sky2m.features.core.Sky2MLocation;
import com.epic60869.sky2m.features.misc.items.Sky2MStorageSearch;
import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.component.ItemLore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Public goals come from Hypixel. Personal progress comes from the player's card and completion messages. */
final class BingoCard {
    private static final String ID = "bingo_card";
    private static final String COMPLETE = "BINGO GOAL COMPLETE!";
    private static final Pattern PROGRESS = Pattern.compile("(?:Progress: ?)?[\\d,.]+(?:[kKmMbB])?\\s*/\\s*\\d.*|.*\\d+(?:\\.\\d+)?%.*|.*Tier [IVX]+.*");
    private static final Gson JSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final HttpRequest REQUEST = HttpRequest.newBuilder(URI.create("https://api.hypixel.net/v2/resources/skyblock/bingo"))
        .timeout(Duration.ofSeconds(12)).build();

    record Goal(String id, String name, String lore, List<Long> tiers, long progress) {
        boolean community() { return tiers != null && !tiers.isEmpty(); }
        int tier() {
            if (!community()) return 0;
            int reached = 0;
            for (long target : tiers) if (progress >= target) reached++;
            return reached;
        }
    }

    record Card(long id, String name, long start, long end, List<Goal> goals) {}
    record Progress(boolean done, String detail) {}
    private record MenuGoal(String name, String description, boolean community, Progress progress) {}

    private static Card card;
    private static final Map<String, Progress> progress = new LinkedHashMap<>();
    private static final List<String> pending = new ArrayList<>();
    private static List<MenuGoal> lastMenu = List.of();
    private static String profile = "";
    private static long refreshAt;
    private static boolean fetching, open, failed;
    private static int ticks;

    private BingoCard() {}

    static void init() {
        var saved = EventsFeatures.object(ID);
        if (saved.has("card")) {
            try {
                card = parse(saved.get("card").toString());
            } catch (RuntimeException ignored) {
                card = null;
            }
        }
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            for (String root : Compat.COMMAND_ROOTS) {
                dispatcher.register(ClientCommands.literal(root).then(ClientCommands.literal("bingo").executes(c -> {
                    open = true;
                    return 1;
                })));
            }
        });
        Sky2MChat.onChat(message -> {
            String text = message.text().trim();
            if (!enabled() || !text.startsWith(COMPLETE)) return;
            String name = text.substring(COMPLETE.length()).trim();
            if (name.isEmpty()) return;
            selectProfile(Minecraft.getInstance());
            if (card == null || profile.isEmpty() || System.currentTimeMillis() > card.end) pending.add(name);
            else complete(name);
            refresh();
        });
        ClientTickEvents.END_CLIENT_TICK.register(BingoCard::tick);
        Sky2MHuds.setting(ID, () -> enabled() && EventsFeatures.config().bingo.hud);
        Sky2MHuds.register(ID, "Bingo Progress", () -> enabled() && EventsFeatures.config().bingo.hud && bingoProfile(),
            () -> List.of(Component.literal(summary()).withColor(0x55FFFF)),
            List.of(Component.literal("Bingo • 8/20 personal • 2/5 community").withColor(0x55FFFF)), 8, 115);
    }

    private static boolean enabled() {
        return EventsFeatures.config() != null && EventsFeatures.config().bingo.enabled;
    }

    private static boolean bingoProfile() {
        return Sky2MLocation.onSkyblock() && (Sky2MLocation.scoreboardTitle().contains("Ⓑ")
            || Sky2MLocation.scoreboard().stream().anyMatch(line -> line.contains("Ⓑ")));
    }

    private static void tick(Minecraft mc) {
        if (open) {
            open = false;
            selectProfile(mc);
            refresh();
            mc.gui.setScreen(new BingoCardScreen());
        }
        if (++ticks % 10 != 0 || !enabled() || mc.player == null) return;
        boolean menu = mc.gui.screen() instanceof AbstractContainerScreen<?> screen
            && Sky2MLocation.strip(screen.getTitle().getString()).trim().equals("Bingo Card");
        if (!menu && !bingoProfile() && !(mc.gui.screen() instanceof BingoCardScreen)) return;
        selectProfile(mc);
        if (System.currentTimeMillis() >= refreshAt) refresh();
        if (menu) readMenu((AbstractContainerScreen<?>) mc.gui.screen());
        else lastMenu = List.of();
    }

    static Card parse(String json) {
        var root = JsonParser.parseString(json).getAsJsonObject();
        Card result = JSON.fromJson(root, Card.class);
        if (result == null || result.goals == null || result.goals.size() != 25
                || result.goals.stream().anyMatch(g -> g.id == null || g.name == null || g.lore == null)
                || result.goals.stream().map(Goal::id).distinct().count() != 25) {
            throw new IllegalArgumentException("Incomplete Bingo card");
        }
        return result;
    }

    private static void refresh() {
        if (fetching) return;
        fetching = true;
        refreshAt = System.currentTimeMillis() + 300_000;
        HTTP.sendAsync(REQUEST, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
            return parse(response.body());
        }).whenComplete((next, error) -> Minecraft.getInstance().execute(() -> {
            fetching = false;
            failed = error != null;
            if (failed) {
                refreshAt = System.currentTimeMillis() + 60_000;
                return;
            }
            if (!next.equals(card)) {
                card = next;
                EventsFeatures.object(ID).add("card", JSON.toJsonTree(card));
                EventsFeatures.save();
            }
            selectProfile(Minecraft.getInstance());
        }));
    }

    private static void selectProfile(Minecraft mc) {
        if (mc.player == null || card == null) return;
        String key = mc.player.getUUID() + "/" + Sky2MStorageSearch.currentProfile() + "/" + card.id;
        if (key.equals(profile)) return;
        profile = key;
        lastMenu = List.of();
        progress.clear();
        var saved = EventsFeatures.object(ID).get(profile);
        if (saved != null && saved.isJsonObject()) {
            for (var entry : saved.getAsJsonObject().entrySet()) {
                progress.put(entry.getKey(), JSON.fromJson(entry.getValue(), Progress.class));
            }
        }
        for (String name : pending) complete(name);
        pending.clear();
    }

    private static void saveProgress() {
        EventsFeatures.object(ID).add(profile, JSON.toJsonTree(progress));
        EventsFeatures.save();
    }

    private static void complete(String name) {
        List<Goal> matches = card.goals.stream().filter(g -> !g.community() && g.name.equalsIgnoreCase(name)
            && !done(g)).toList();
        if (matches.size() != 1) return;
        progress.put(matches.getFirst().id, new Progress(true, ""));
        saveProgress();
    }

    private static void readMenu(AbstractContainerScreen<?> screen) {
        if (card == null || profile.isEmpty()) return;
        List<MenuGoal> goals = new ArrayList<>();
        for (var slot : screen.getMenu().slots) {
            if (slot.container instanceof Inventory || !slot.hasItem()) continue;
            var stack = slot.getItem();
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            List<String> lines = lore.lines().stream().map(line -> Sky2MLocation.strip(line.getString()).trim()).toList();
            boolean community = lines.stream().anyMatch(line -> line.endsWith("Community Goal"));
            if (!community && lines.stream().noneMatch(line -> line.endsWith("Personal Goal"))) continue;
            boolean done = lines.stream().anyMatch(line -> line.contains("GOAL REACHED"));
            String detail = lines.stream().filter(line -> PROGRESS.matcher(line).matches()).findFirst().orElse("");
            goals.add(new MenuGoal(Sky2MLocation.strip(stack.getHoverName().getString()).trim(),
                String.join(" ", lines), community, new Progress(done, detail)));
        }
        if (goals.isEmpty() || goals.equals(lastMenu)) return;
        lastMenu = List.copyOf(goals);
        Map<String, Progress> updated = new LinkedHashMap<>();
        List<Goal> ordered = new ArrayList<>();
        for (MenuGoal entry : goals) {
            var matches = card.goals.stream().filter(g -> g.name.equalsIgnoreCase(entry.name)
                && g.community() == entry.community && !updated.containsKey(g.id)).toList();
            if (matches.size() > 1) {
                matches = matches.stream().filter(g -> entry.description.contains(Sky2MLocation.strip(g.lore))).toList();
            }
            if (matches.size() != 1) continue;
            Goal goal = matches.getFirst();
            ordered.add(goal);
            updated.put(goal.id, entry.progress);
        }
        boolean reordered = ordered.size() == 25 && !ordered.equals(card.goals);
        if (reordered) {
            card = new Card(card.id, card.name, card.start, card.end, ordered);
            EventsFeatures.object(ID).add("card", JSON.toJsonTree(card));
        }
        boolean changed = updated.entrySet().stream().anyMatch(e -> !e.getValue().equals(progress.get(e.getKey())));
        if (changed || reordered) {
            progress.putAll(updated);
            saveProgress();
        }
    }

    static Card card() { return card; }

    static String status() {
        if (card == null) return failed ? "Could not load Bingo. Retrying automatically." : "Loading Bingo card...";
        if (failed) return "Saved card • retrying update";
        if (System.currentTimeMillis() < card.start) return "Upcoming event";
        if (System.currentTimeMillis() > card.end) return "Event ended";
        return "Hover for details • Open Hypixel's Bingo Card to sync progress";
    }

    static boolean done(Goal goal) {
        Progress state = progress.get(goal.id);
        return (state != null && state.done) || (goal.community() && goal.tier() == goal.tiers.size());
    }

    static String detail(Goal goal) {
        if (goal.community()) {
            int tier = goal.tier();
            long target = goal.tiers.get(Math.min(tier, goal.tiers.size() - 1));
            return String.format(java.util.Locale.US, "Tier %d/%d • %,d / %,d", tier, goal.tiers.size(), goal.progress, target);
        }
        Progress state = progress.get(goal.id);
        if (done(goal)) return "Completed";
        return state == null ? "Open the Bingo Card to sync" : state.detail.isEmpty() ? "In progress" : state.detail;
    }

    static String summary() {
        if (card == null) return "Bingo • " + status();
        long personal = card.goals.stream().filter(g -> !g.community() && done(g)).count();
        long community = card.goals.stream().filter(g -> g.community() && done(g)).count();
        long total = card.goals.stream().filter(Goal::community).count();
        return "Bingo • " + personal + "/" + (card.goals.size() - total) + " personal • " + community + "/" + total + " community";
    }
}
