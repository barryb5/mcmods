package com.huskutils.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

public class SwingRangeCrosshair implements HudElement {
    private static final Identifier CROSSHAIR = Identifier.withDefaultNamespace("hud/crosshair");
    private static final int SIZE = 15;
    private static final int IN_RANGE_COLOR = 0xFF55FF55;
    private static final int OUT_OF_RANGE_COLOR = 0xFFFF5555;

    private final HudElement vanilla;

    public SwingRangeCrosshair(HudElement vanilla) {
        this.vanilla = vanilla;
    }

    public static boolean isMeleeWeapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
        vanilla.extractRenderState(g, delta);

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator() || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        ItemStack held = mc.player.getMainHandItem();
        if (!isMeleeWeapon(held)) {
            return;
        }

        int color;
        if (wouldHit(mc, held)) {
            color = IN_RANGE_COLOR;
        } else {
            LivingEntity target = TargetScanner.swingTarget;
            if (target == null || target.isRemoved()) {
                return;
            }
            color = OUT_OF_RANGE_COLOR;
        }

        g.blitSprite(RenderPipelines.GUI_TEXTURED, CROSSHAIR,
                (g.guiWidth() - SIZE) / 2, (g.guiHeight() - SIZE) / 2, SIZE, SIZE, color);
    }

    private static boolean wouldHit(Minecraft mc, ItemStack held) {
        if (!(mc.hitResult instanceof EntityHitResult hit)) {
            return false;
        }

        Entity entity = hit.getEntity();
        return (entity instanceof Mob || entity instanceof Player)
                && mc.player.isWithinAttackRange(held, entity.getBoundingBox(), 0.0);
    }
}
