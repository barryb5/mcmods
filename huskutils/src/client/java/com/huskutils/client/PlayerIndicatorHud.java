package com.huskutils.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.ItemStack;

public class PlayerIndicatorHud extends EdgeIndicatorHud<AbstractClientPlayer> {
    @Override
    protected Iterable<AbstractClientPlayer> targets() {
        return TargetScanner.nearbyPlayers;
    }

    @Override
    protected int arrowRgb() {
        return 0xADD8E6;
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
