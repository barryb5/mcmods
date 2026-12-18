package com.huskutils.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;

public class MobIndicatorHud extends EdgeIndicatorHud<LivingEntity> {
    private static final float OVERHEAD_RANGE = 35.f;

    @Override
    protected boolean showOverhead(LivingEntity target) {
        return TargetScanner.visibleEntities.contains(target) && Minecraft.getInstance().player.distanceTo(target) <= OVERHEAD_RANGE;
    }

    @Override
    protected Iterable<LivingEntity> targets() {
        return TargetScanner.nearbyHostiles;
    }

    @Override
    protected int arrowRgb() {
        return 0xFF5555;
    }

    @Override
    protected boolean hasIcon(LivingEntity target) {
        return true;
    }

    @Override
    protected void drawIcon(GuiGraphicsExtractor g, LivingEntity target, int x, int y) {
        MobFaces.draw(g, target, x, y);
    }
}
