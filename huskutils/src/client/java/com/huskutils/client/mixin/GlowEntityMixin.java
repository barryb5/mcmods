package com.huskutils.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.huskutils.client.TargetScanner;
import com.huskutils.client.TrajectoryRenderer;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

@Mixin(Entity.class)
public class GlowEntityMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void huskutils$glowColor(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this == TrajectoryRenderer.glowTarget && (Object) this instanceof Player) {
            // Green to stand out from the red proximity glow.
            cir.setReturnValue(0x55FF55);
        } else if ((Object) this == TrajectoryRenderer.glowTarget) {
            cir.setReturnValue(0xFF5555);
        } else if (TrajectoryRenderer.arrowTargets.contains((Object) this)) {
            cir.setReturnValue(0xFFAA00);
        } else if (TargetScanner.glowingPlayers.contains((Object) this)) {
            cir.setReturnValue(0xFF5555);
        }
    }
}
