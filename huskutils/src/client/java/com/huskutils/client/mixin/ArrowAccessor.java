package com.huskutils.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.entity.projectile.arrow.AbstractArrow;

@Mixin(AbstractArrow.class)
public interface ArrowAccessor {
    @Invoker
    boolean callIsInGround();

    @Invoker
    float callGetWaterInertia();
}
