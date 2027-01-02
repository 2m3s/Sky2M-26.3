package com.epic60869.sky2m.price;

import com.epic60869.sky2m.custom.RepoItems;
import com.epic60869.sky2m.custom.util.Compat;
import com.epic60869.sky2m.features.misc.items.Sky2MStorageSearch;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * /s2 setchest: a chest on your island set to one recipe. Opening it shows that recipe's ingredients against what's in
 * the chest only (and, for one you're short of, what it's made from, so 800 Enchanted Mithril counts toward 10 Refined
 * Mithril). Items in set chests are kept for their recipe: /s2 recipe doesn't count them.
 */
public final class Sky2MRecipeChests {
    /** A chest's recipe; {@code subs}: also show and count what its ingredients are made from. */
    private record Assignment(String id, int amount, boolean subs) {}

    /** "profile|chestId" -> its recipe. */
    private static final Map<String, Assignment> CHESTS = new LinkedHashMap<>();
    /** Built recipe trees by "id x amount" (recipes come from the NEU repo, so they're built off the render thread). */
    private static final Map<String, Sky2MCraftHelper.Plan> PLANS = new ConcurrentHashMap<>();
    private static final Set<String> BUILDING = ConcurrentHashMap.newKeySet();
    private static final int ROW = 18;
    private static final int PAD = 4;
    static final String HUD_ID = "recipe_chest";
    private static Path file;

    /** Where the panel's "Sub-ingredients" switch was drawn last frame, in the panel's own coordinates. */
    private static int toggleX0, toggleY0, toggleX1, toggleY1;
    /** Where the panel was drawn last frame: screen x, y and its scale. */
    private static float[] drawnAt;
    private static boolean toggleShown;

    private Sky2MRecipeChests() {}

    public static void init(Path configDir) {
        file = configDir.resolve("sky2m-recipechests.json");
        load();
        // Movable and scalable in /s2 gui (open it with the chest open); until then it sits beside the chest.
        com.epic60869.sky2m.features.core.Sky2MHuds.registerPanel(HUD_ID, "Recipe Chest", () -> true, 180, 60, g -> {
            var font = Minecraft.getInstance().font;
            g.text(font, Component.literal("10x ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("Refined Mithril").withStyle(ChatFormatting.GOLD)), PAD, PAD, 0xFFFFFFFF, true);
            g.text(font, Component.literal("Recipe Chest (open the chest to see it)").withStyle(ChatFormatting.GRAY), PAD, PAD + 12, 0xFFFFFFFF, true);
        });
        com.epic60869.sky2m.features.core.Sky2MHuds.setSettingsSearch(HUD_ID, "Recipe (Craft Helper)");
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) return;
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> render(container, g, mouseX, mouseY));
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                if (event.button() != 0 || !overToggle(event.x(), event.y())) return true;
                String key = openKey();
                Assignment a = key == null ? null : CHESTS.get(key);
                if (a == null) return true;
                CHESTS.put(key, new Assignment(a.id(), a.amount(), !a.subs()));
                save();
                return false;
            });
        });
        // A broken chest forgets its recipe, as storage forgets its items.
        net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
            if (!Sky2MStorageSearch.onIsland() || !(state.getBlock() instanceof ChestBlock)) return;
            String prefix = Sky2MStorageSearch.currentProfile() + "|";
            String at = pos.getX() + "," + pos.getY() + "," + pos.getZ();
            boolean removed = CHESTS.keySet().removeIf(k -> k.startsWith(prefix)
                && List.of(k.substring(prefix.length()).split(";")).contains(at));
            if (removed) save();
        });
    }

    /** The ids of the current profile's chests that have a recipe: /s2 recipe doesn't count what's in them. */
    public static Set<String> assignedChests() {
        String prefix = Sky2MStorageSearch.currentProfile() + "|";
        Set<String> out = new java.util.HashSet<>();
        for (String key : CHESTS.keySet()) if (key.startsWith(prefix)) out.add(key.substring(prefix.length()));
        return out;
    }

    // ------------------------------------------------------------------------------------------------ command

    /** /s2 setchest <item> [amount], /s2 setchest clear, /s2 setchest list; with no argument, what the chest you look at is set to. */
    public static LiteralArgumentBuilder<FabricClientCommandSource> command() {
        return literal("setchest")
            .executes(c -> {
                String key = lookedAtKey();
                if (key == null) return 0;
                Assignment a = CHESTS.get(key);
                if (a == null) message(Component.literal("This chest has no recipe. Use /s2 setchest <item> [amount].").withStyle(ChatFormatting.GRAY));
                else message(Component.literal("This chest is set to ").withStyle(ChatFormatting.GRAY).append(title(a)));
                return 1;
            })
            .then(literal("clear").executes(c -> {
                String key = lookedAtKey();
                if (key == null) return 0;
                if (CHESTS.remove(key) == null) {
                    message(Component.literal("This chest has no recipe.").withStyle(ChatFormatting.GRAY));
                    return 0;
                }
                save();
                message(Component.literal("Cleared this chest's recipe: its items count toward /s2 recipe again.").withStyle(ChatFormatting.GRAY));
                return 1;
            }))
            .then(literal("list").executes(c -> {
                String prefix = Sky2MStorageSearch.currentProfile() + "|";
                int shown = 0;
                for (Map.Entry<String, Assignment> e : CHESTS.entrySet()) {
                    if (!e.getKey().startsWith(prefix)) continue;
                    String at = e.getKey().substring(prefix.length()).split(";")[0].replace(",", ", ");
                    message(title(e.getValue()).copy().append(Component.literal("  at " + at).withStyle(ChatFormatting.DARK_GRAY)));
                    shown++;
                }
                if (shown == 0) message(Component.literal("No chests have a recipe. Look at one on your island and use /s2 setchest <item> [amount].").withStyle(ChatFormatting.GRAY));
                return 1;
            }))
            .then(argument("item", StringArgumentType.greedyString())
                .suggests(Sky2MRecipeCommand::itemSuggestions)
                .executes(c -> {
                    String raw = StringArgumentType.getString(c, "item").trim();
                    Sky2MRecipeCommand.Wanted wanted = Sky2MRecipeCommand.parseWanted(raw);
                    if (wanted == null) {
                        message(Component.literal("Unknown SkyBlock item: " + raw).withStyle(ChatFormatting.RED));
                        return 0;
                    }
                    String key = lookedAtKey();
                    if (key == null) return 0;
                    Assignment old = CHESTS.get(key);
                    Assignment a = new Assignment(wanted.id(), wanted.amount(), old == null || old.subs());
                    CHESTS.put(key, a);
                    save();
                    plan(a);
                    message(Component.literal("Set this chest to ").withStyle(ChatFormatting.GRAY).append(title(a))
                        .append(Component.literal(". Open it to see what it needs; its items no longer count toward /s2 recipe.").withStyle(ChatFormatting.GRAY)));
                    return 1;
                }));
    }

    /** The key of the island chest under your crosshair, or null (after saying why). */
    private static String lookedAtKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        if (!Sky2MStorageSearch.onIsland()) {
            message(Component.literal("Recipe chests work on your private island: look at a chest there.").withStyle(ChatFormatting.RED));
            return null;
        }
        if (Sky2MStorageSearch.currentProfile().isEmpty()) {
            message(Component.literal("Sky2M doesn't know your profile yet: rejoin SkyBlock and try again.").withStyle(ChatFormatting.RED));
            return null;
        }
        String id = null;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            id = Sky2MStorageSearch.chestIdAt(mc.level, hit.getBlockPos());
        }
        if (id == null) {
            message(Component.literal("Look at a chest on your island first.").withStyle(ChatFormatting.RED));
            return null;
        }
        return Sky2MStorageSearch.currentProfile() + "|" + id;
    }

    private static String openKey() {
        String id = Sky2MStorageSearch.openChestId();
        String profile = Sky2MStorageSearch.currentProfile();
        return id == null || profile.isEmpty() ? null : profile + "|" + id;
    }

    // ------------------------------------------------------------------------------------------------ panel

    private static Sky2MCraftHelper.Plan plan(Assignment a) {
        String key = a.id() + " x" + a.amount();
        Sky2MCraftHelper.Plan plan = PLANS.get(key);
        if (plan == null && BUILDING.add(key)) {
            CompletableFuture.supplyAsync(() -> Sky2MCraftHelper.plan(Map.of(a.id(), a.amount())))
                .whenComplete((built, error) -> {
                    if (built != null) PLANS.put(key, built);
                    BUILDING.remove(key);
                });
        }
        return plan;
    }

    /** What the open chest holds, by SkyBlock id (the chest's own slots, not your inventory). */
    private static Map<String, Integer> contents(AbstractContainerScreen<?> screen) {
        Map<String, Integer> counts = new HashMap<>();
        List<Slot> slots = screen.getMenu().slots;
        for (int i = 0; i < slots.size() - 36; i++) {
            ItemStack stack = slots.get(i).getItem();
            String id = Compat.neuName(stack);
            if (!id.isEmpty()) counts.merge(id, stack.getCount(), Integer::sum);
        }
        return counts;
    }

    /** The rows shown: the recipe's ingredients and, with sub-ingredients on, what one you're short of is made from. Public for the game test. */
    public static List<Sky2MCraftHelper.PlanRow> shownRows(List<Sky2MCraftHelper.PlanRow> rows, boolean subs) {
        List<Sky2MCraftHelper.PlanRow> out = new ArrayList<>();
        int skipBelow = Integer.MAX_VALUE;
        for (Sky2MCraftHelper.PlanRow row : rows) {
            if (row.depth() == 0) continue;
            if (row.depth() > skipBelow) continue;
            skipBelow = Integer.MAX_VALUE;
            if (row.done()) skipBelow = row.depth();
            if (!subs && row.depth() > 1) continue;
            if (row.need() <= 0) continue;
            out.add(row);
        }
        return out;
    }

    private static void render(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        toggleShown = false;
        drawnAt = null;
        String key = openKey();
        Assignment a = key == null ? null : CHESTS.get(key);
        if (a == null) return;
        Minecraft mc = Minecraft.getInstance();
        var font = mc.font;
        var accessor = (com.epic60869.sky2m.sb.mixins.accessors.AbstractContainerScreenAccessor) screen;

        Component title = title(a);
        Component toggle = Component.literal("Sub-ingredients: ").withStyle(ChatFormatting.GRAY)
            .append(a.subs() ? Component.literal("On").withStyle(ChatFormatting.GREEN) : Component.literal("Off").withStyle(ChatFormatting.RED));
        Sky2MCraftHelper.Plan plan = plan(a);
        List<Sky2MCraftHelper.PlanRow> rows = plan == null ? List.of() : shownRows(Sky2MCraftHelper.rows(plan, contents(screen)), a.subs());
        // As many rows as fit on the screen at the panel's scale, with a line saying how many more there are.
        float scale = com.epic60869.sky2m.features.core.Sky2MHuds.placement(HUD_ID).scale;
        int fit = Math.max(3, (int) ((g.guiHeight() / Math.max(0.1f, scale) - PAD * 2 - 24 - 12) / ROW));
        int hidden = Math.max(0, rows.size() - fit);
        if (hidden > 0) rows = rows.subList(0, fit);

        List<Component> labels = new ArrayList<>();
        for (Sky2MCraftHelper.PlanRow row : rows) labels.add(rowLabel(row));
        String status = plan == null ? "Loading recipes..." : rows.isEmpty() ? "This chest has everything!"
            : hidden > 0 ? "+" + hidden + " more (turn Sub-ingredients off to see fewer)" : null;
        int inner = Math.max(font.width(title), font.width(toggle));
        for (int i = 0; i < rows.size(); i++) {
            inner = Math.max(inner, Math.max(0, rows.get(i).depth() - 1) * 10 + 20 + font.width(labels.get(i)));
        }
        if (status != null) inner = Math.max(inner, font.width(status));
        int width = inner + PAD * 2;
        int height = PAD * 2 + 24 + rows.size() * ROW + (status != null ? 12 : 0);

        // Until it's moved in /s2 gui: beside the chest, on the side with room.
        int autoX = accessor.getX() - width - 6;
        if (autoX < 2) autoX = accessor.getX() + accessor.getImageWidth() + 6;
        int autoY = accessor.getY();
        List<Sky2MCraftHelper.PlanRow> shown = rows;
        drawnAt = com.epic60869.sky2m.features.core.Sky2MHuds.drawPanel(HUD_ID, g, autoX, autoY, width, height, pg -> {
            pg.fill(0, 0, width, height, 0xD0101010);
            pg.text(font, title, PAD, PAD, 0xFFFFFFFF, true);
            int ty = PAD + 11;
            pg.text(font, toggle, PAD, ty, 0xFFFFFFFF, true);
            toggleX0 = PAD; toggleY0 = ty - 1; toggleX1 = PAD + font.width(toggle); toggleY1 = ty + 9;
            int row = PAD + 24;
            for (int i = 0; i < shown.size(); i++) {
                Sky2MCraftHelper.PlanRow r = shown.get(i);
                int indent = Math.max(0, r.depth() - 1) * 10;
                ItemStack icon = RepoItems.itemStack(r.id());
                if (icon != null && !icon.isEmpty()) pg.item(icon, PAD + indent, row);
                pg.text(font, labels.get(i), PAD + indent + 20, row + 4, 0xFFFFFFFF, true);
                row += ROW;
            }
            if (status != null) pg.text(font, status, PAD, row + 1, shown.isEmpty() && plan != null ? 0xFF55FF55 : 0xFFAAAAAA, true);
        });
        toggleShown = true;
        if (overToggle(mouseX, mouseY)) {
            g.setTooltipForNextFrame(font, List.of(
                Component.literal("Click to " + (a.subs() ? "hide" : "show") + " what the ingredients are made from").withStyle(ChatFormatting.YELLOW)),
                java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private static Component rowLabel(Sky2MCraftHelper.PlanRow r) {
        boolean done = r.done();
        float progress = r.need() <= 0 ? 1f : Math.min(1f, r.have() / (float) r.need());
        int colour = ARGB.srgbLerp(progress, 0xFF5555, 0x55FF55);
        return Component.literal(done ? "✔ " : "✖ ").withStyle(done ? ChatFormatting.GREEN : ChatFormatting.RED)
            .append(Component.literal(String.format(Locale.US, "%,d/%,d ", Math.min(r.have(), r.need()), r.need())).withColor(colour))
            .append(Component.literal(Sky2MRecipeCommand.displayName(r.id())).withStyle(r.depth() <= 1 ? ChatFormatting.WHITE : ChatFormatting.GRAY));
    }

    /** Whether the mouse (screen coordinates) is on the Sub-ingredients switch as it was last drawn. */
    private static boolean overToggle(double mouseX, double mouseY) {
        float[] at = drawnAt;
        if (!toggleShown || at == null || at[2] <= 0) return false;
        double lx = (mouseX - at[0]) / at[2], ly = (mouseY - at[1]) / at[2];
        return lx >= toggleX0 && lx < toggleX1 && ly >= toggleY0 && ly < toggleY1;
    }

    private static Component title(Assignment a) {
        return Component.literal(String.format(Locale.US, "%,dx ", a.amount())).withStyle(ChatFormatting.GRAY)
            .append(Component.literal(Sky2MRecipeCommand.displayName(a.id())).withStyle(ChatFormatting.GOLD));
    }

    private static void message(Component text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.gui.hud.getChat().addClientSystemMessage(Compat.PREFIX.get().append(text));
    }

    // ------------------------------------------------------------------------------------------------ saving

    private static void load() {
        CHESTS.clear();
        try {
            if (file == null || !Files.exists(file)) return;
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> e : root.entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                if (!o.has("id")) continue;
                CHESTS.put(e.getKey(), new Assignment(o.get("id").getAsString(),
                    o.has("amount") ? Math.max(1, o.get("amount").getAsInt()) : 1,
                    !o.has("subs") || o.get("subs").getAsBoolean()));
            }
        } catch (Exception e) {
            System.err.println("[Sky2M] Failed to load recipe chests: " + e.getMessage());
        }
    }

    private static void save() {
        if (file == null) return;
        try {
            JsonObject root = new JsonObject();
            CHESTS.forEach((key, a) -> {
                JsonObject o = new JsonObject();
                o.addProperty("id", a.id());
                o.addProperty("amount", a.amount());
                o.addProperty("subs", a.subs());
                root.add(key, o);
            });
            Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[Sky2M] Failed to save recipe chests: " + e.getMessage());
        }
    }
}
