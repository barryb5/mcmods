package com.huskutils.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

public class PlayerIndicatorHud extends EdgeIndicatorHud<AbstractClientPlayer> {
    private static final float OVERHEAD_RANGE = 75.f;
    private static final int DRAWING_COLOR = 0xFFFFFFFF;
    private static final int READY_COLOR = 0xFF55FF55;
    private static final int LOADED_COLOR = 0xFFFFC21A;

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
        ItemStack held = heldItem(target);
        g.item(target, held, x, y, 0);
        drawUseBar(g, target, held, x, y);
    }

    private static void drawUseBar(GuiGraphicsExtractor g, AbstractClientPlayer target, ItemStack held, int x, int y) {
        float progress;
        int color;
        if (held.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(held)) {
            progress = 1.f;
            color = LOADED_COLOR;
        } else if (target.isUsingItem() && held.getItem() instanceof BowItem) {
            progress = BowItem.getPowerForTime(target.getTicksUsingItem());
            color = progress >= 1.f ? READY_COLOR : DRAWING_COLOR;
        } else if (target.isUsingItem() && held.getItem() instanceof CrossbowItem) {
            progress = Math.min(1.f, (float) target.getTicksUsingItem() / CrossbowItem.getChargeDuration(held, target));
            color = DRAWING_COLOR;
        } else {
            return;
        }

        g.fill(x + 2, y + 13, x + 15, y + 15, 0xFF000000);
        g.fill(x + 2, y + 13, x + 2 + Math.round(13 * progress), y + 14, color);
    }

    private static ItemStack heldItem(AbstractClientPlayer target) {
        if (target.isUsingItem()) {
            return target.getUseItem();
        }
        ItemStack held = target.getMainHandItem();
        return held.isEmpty() ? target.getOffhandItem() : held;
    }
}
