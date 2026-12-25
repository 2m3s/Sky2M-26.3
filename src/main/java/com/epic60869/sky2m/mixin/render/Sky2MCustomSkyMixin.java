package com.epic60869.sky2m.mixin.render;

import com.epic60869.sky2m.core.hook.render.Sky2MCustomSkyMixinHooks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom Skies: resource pack sky layers over the sky colour, under the sun, moon and stars. */
@Mixin(SkyRenderer.class)
public abstract class Sky2MCustomSkyMixin {
    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void sky2m$customSky(RenderPass pass, PoseStack pose, float sunAngle, float moonAngle, float starAngle, MoonPhase phase,
                                 float rainBrightness, float starBrightness, CallbackInfo ci) {
        Sky2MCustomSkyMixinHooks.SLOT.get().customSky(pass, pose, sunAngle);
    }
}
