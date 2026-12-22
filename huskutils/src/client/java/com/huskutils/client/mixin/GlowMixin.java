package com.huskutils.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.huskutils.client.TargetScanner;
import com.huskutils.client.TrajectoryRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

@Mixin(Minecraft.class)
public class GlowMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void huskutils$glowTarget(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity == TrajectoryRenderer.glowTarget || TargetScanner.glowingPlayers.contains(entity) || TrajectoryRenderer.arrowTargets.contains(entity)) {
            cir.setReturnValue(true);
        }
    }
}
