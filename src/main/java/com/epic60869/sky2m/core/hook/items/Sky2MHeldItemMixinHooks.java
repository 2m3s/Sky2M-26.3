package com.epic60869.sky2m.core.hook.items;

import com.epic60869.sky2m.core.hook.HookSlot;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First-person held item transform, swing style and update fix (Sky2MHeldItemMixin). */
public interface Sky2MHeldItemMixinHooks {
    HookSlot<Sky2MHeldItemMixinHooks> SLOT = HookSlot.of(new Sky2MHeldItemMixinHooks() {});

    default boolean keepUpdatedItemVisible(boolean original, ItemStack currentlyVisible, ItemStack expected) {
        return original;
    }

    /** The first-person item's transform and swing style, on the pose just before the item is drawn. */
    default void transformHeldItem(ItemStack stack, PoseStack pose) {}

    /** Draws the held item ({@code draw}) with Held Item Swing's animation. */
    default void renderWithSwing(ItemStack stack, float attack, net.minecraft.world.entity.HumanoidArm arm, Runnable draw) {
        draw.run();
    }

    default void swingInPlace(PoseStack pose, float x, float y, float z, Operation<Void> original) {
        original.call(pose, x, y, z);
    }

    default void replaceHeldItemSwing(CallbackInfo ci) {}
}
