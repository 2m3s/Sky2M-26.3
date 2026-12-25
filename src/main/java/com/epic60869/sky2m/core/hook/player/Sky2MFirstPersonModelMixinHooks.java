package com.epic60869.sky2m.core.hook.player;

import com.epic60869.sky2m.core.hook.HookSlot;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;

public interface Sky2MFirstPersonModelMixinHooks {
    HookSlot<Sky2MFirstPersonModelMixinHooks> SLOT = HookSlot.of(new Sky2MFirstPersonModelMixinHooks() {});

    /** Draws a Play as Mob model's arm in place of the player's; true when it did (vanilla then draws none). */
    default boolean customArm(net.minecraft.world.entity.HumanoidArm arm, PoseStack pose, SubmitNodeCollector collector, int light) {
        return false;
    }

    /** true = vanilla draws its right arm. */
    default boolean customRightArm(PoseStack pose, SubmitNodeCollector collector, int light) {
        return true;
    }

    /** true = vanilla draws its left arm. */
    default boolean customLeftArm(PoseStack pose, SubmitNodeCollector collector, int light) {
        return true;
    }

    default void armHoldingItem(AbstractClientPlayer player, InteractionHand hand, PoseStack pose, SubmitNodeCollector collector, int light) {}
}
