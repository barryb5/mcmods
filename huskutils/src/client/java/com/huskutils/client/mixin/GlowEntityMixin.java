package com.huskutils.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.huskutils.client.TrajectoryRenderer;

import net.minecraft.world.entity.Entity;

@Mixin(Entity.class)
public class GlowEntityMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void huskutils$glowColor(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this == TrajectoryRenderer.glowTarget) {
            cir.setReturnValue(0xFF5555);
        }
    }
}
