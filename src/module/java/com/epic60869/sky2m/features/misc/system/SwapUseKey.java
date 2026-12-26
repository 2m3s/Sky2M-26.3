package com.epic60869.sky2m.features.misc.system;

import com.epic60869.sky2m.config.Sky2MConfig;
import com.epic60869.sky2m.custom.util.Input;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Swap Use Key: its Toggle Key (Misc > Swap Use Key) moves Minecraft's Use Item/Place Block onto another key (Left Click
 * by default) and back, for trophy fishing and the like. When that key is Attack's, Attack takes Use's key, so the two
 * swap. Minecraft's own key settings aren't changed: while swapped, those mappings report the other key's state
 * ({@code Sky2MGardenKeybindsMixin}), as Garden > Custom Keybinds does.
 */
public final class SwapUseKey {
    private static boolean swapped;
    /** The Toggle Key was down last tick: a setting, not a Controls key, so a live update can add it. */
    private static boolean toggleWasDown;
    /** Presses of each swapped mapping's new key not yet taken by Minecraft's consumeClick(). */
    private static final Map<KeyMapping, Integer> clicks = new IdentityHashMap<>();
    private static final Map<KeyMapping, Boolean> wasDown = new IdentityHashMap<>();

    private SwapUseKey() {}

    public static void init() {
        // Before Minecraft handles its keys this tick, count new presses of the swapped-in keys as clicks.
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (!active()) {
                clicks.clear();
                wasDown.clear();
                return;
            }
            for (KeyMapping mapping : new KeyMapping[] {mc.options.keyUse, mc.options.keyAttack}) {
                int code = swappedKey(mapping);
                if (code == NONE) continue;
                boolean down = isKeyDown(code);
                if (down && !wasDown.getOrDefault(mapping, false)) clicks.merge(mapping, 1, Integer::sum);
                wasDown.put(mapping, down);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Sky2MConfig c = Sky2MConfig.current();
            int toggleKey = c == null ? NONE : c.misc.swapUseKey.toggleKey;
            boolean down = mc.gui.screen() == null && isKeyDown(toggleKey);
            if (down && !toggleWasDown) toggle(mc);
            toggleWasDown = down;
        });
    }

    private static void toggle(Minecraft mc) {
        Sky2MConfig c = Sky2MConfig.current();
        if (c == null || mc.player == null) return;
        if (!swapped && c.misc.swapUseKey.useKey == NONE) {
            mc.gui.hud.setOverlayMessage(Component.literal("Swap Use Key: set the key Use moves to in /s2 (Misc > Swap Use Key)").withStyle(ChatFormatting.RED), false);
            return;
        }
        swapped = !swapped;
        clicks.clear();
        wasDown.clear();
        String to = swapped ? keyName(c.misc.swapUseKey.useKey) : mc.options.keyUse.getTranslatedKeyMessage().getString();
        mc.gui.hud.setOverlayMessage(Component.literal("Use Item: " + to + (swapped ? " (swapped)" : ""))
            .withStyle(swapped ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);
    }

    /** MoulConfig's "no key". */
    static final int NONE = -1;

    public static boolean swapped() {
        return swapped;
    }

    /** Swapped and not in a menu (menus keep the normal keys). */
    private static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return swapped && mc.player != null && mc.gui.screen() == null;
    }

    /**
     * The key a mapping follows while swapped, as a MoulConfig code, or {@link #NONE} when it keeps its own. Public for
     * the game test, which passes the keys in.
     */
    public static int swappedKey(boolean isUse, int useTo, int useCode, int attackCode) {
        if (useTo == NONE) return NONE;
        if (isUse) return useTo;
        // Use moved onto Attack's key: Attack takes Use's, so the two swap instead of one key doing both.
        return useTo == attackCode ? useCode : NONE;
    }

    private static int swappedKey(KeyMapping mapping) {
        Sky2MConfig c = Sky2MConfig.current();
        if (c == null) return NONE;
        var o = Minecraft.getInstance().options;
        if (mapping != o.keyUse && mapping != o.keyAttack) return NONE;
        return swappedKey(mapping == o.keyUse, c.misc.swapUseKey.useKey, code(o.keyUse), code(o.keyAttack));
    }

    /** A key mapping's bound key as a MoulConfig code: keyboard keys as GLFW codes, mouse buttons as -100 + button. */
    private static int code(KeyMapping mapping) {
        InputConstants.Key bound = InputConstants.getKey(mapping.saveString());
        // 26.3 numbers mouse buttons SDL's way; MoulConfig binds are -100 plus GLFW's number.
        if (bound.getType() == InputConstants.Type.MOUSE) return -100 + Input.glfwButton(bound.getValue());
        return bound.getType() == InputConstants.Type.KEYBOARD ? bound.getValue() : NONE;
    }

    /** Whether the mapping is swapped right now (so Minecraft's own key state is replaced). */
    public static boolean overrides(KeyMapping mapping) {
        return active() && swappedKey(mapping) != NONE;
    }

    public static boolean isDown(KeyMapping mapping) {
        return isKeyDown(swappedKey(mapping));
    }

    public static boolean consumeClick(KeyMapping mapping) {
        int left = clicks.getOrDefault(mapping, 0);
        if (left <= 0) return false;
        clicks.put(mapping, left - 1);
        return true;
    }

    private static String keyName(int code) {
        int mouse = Input.bindMouseButton(code);
        if (mouse == InputConstants.MOUSE_BUTTON_LEFT) return "Left Click";
        if (mouse == InputConstants.MOUSE_BUTTON_RIGHT) return "Right Click";
        if (mouse == InputConstants.MOUSE_BUTTON_MIDDLE) return "Middle Click";
        return Input.bindName(code);
    }

    private static boolean isKeyDown(int code) {
        if (code == NONE || code == 0) return false;
        int mouse = Input.bindMouseButton(code);
        return mouse >= 0 ? Input.mouseDown(mouse) : Input.keyDown(code);
    }
}
