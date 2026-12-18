package com.huskutils.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.ItemStack;

public class PlayerIndicatorHud extends EdgeIndicatorHud<AbstractClientPlayer> {
    private static final float OVERHEAD_RANGE = 75.f;

    @Override
    protected Iterable<AbstractClientPlayer> targets() {
        return TargetScanner.nearbyPlayers;
    }

    @Override
    protected boolean showOverhead(AbstractClientPlayer target) {
        return TargetScanner.visibleEntities.contains(target) && Minecraft.getInstance().player.distanceTo(target) <= OVERHEAD_RANGE;
    }

    @Override
    protected int arrowRgb() {
        return 0x3030B0;
    }

    @Override
    protected boolean hasIcon(AbstractClientPlayer target) {
        return !heldItem(target).isEmpty();
    }

    @Override
    protected void drawIcon(GuiGraphicsExtractor g, AbstractClientPlayer target, int x, int y) {
        g.item(heldItem(target), x, y);
    }

    private static ItemStack heldItem(AbstractClientPlayer target) {
        ItemStack held = target.getMainHandItem();
        return held.isEmpty() ? target.getOffhandItem() : held;
    }
}
