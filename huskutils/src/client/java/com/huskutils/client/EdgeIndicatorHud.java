package com.huskutils.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public abstract class EdgeIndicatorHud<T extends LivingEntity> implements HudElement {
    private static final int EDGE_PAD = 8;
    private static final int BOTTOM_PAD = 64;
    private static final int CONTENT_GAP = 3;
    private static final int OVERHEAD_TOP_ROOM = 40;

    private static final int TEXT_RGB = 0xFFFFFF;
    private static final int INVISIBLE_ALPHA = 0x90;

    private static final Identifier INVISIBLE_ICON = Identifier.withDefaultNamespace("textures/mob_effect/invisibility.png");
    private static final int ICON_SIZE = 9;

    protected abstract Iterable<T> targets();

    protected abstract int arrowRgb();

    protected abstract boolean hasIcon(T target);

    protected abstract void drawIcon(GuiGraphicsExtractor g, T target, int x, int y);

    protected boolean showOverhead(T target) {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        float pt = delta.getGameTimeDeltaPartialTick(true);
        Vec3 me = mc.player.getPosition(pt);
        for (T target : targets()) {
            if (target.isRemoved()) {
                continue;
            }

            Vec3 you = target.getPosition(pt);

            if (showOverhead(target)) {
                Vec3 head = you.add(0, target.getBbHeight() + .5, 0);
                Camera camera = mc.gameRenderer.mainCamera();
                boolean inFront = head.subtract(camera.position()).toVector3f().dot(camera.forwardVector()) > 0;
                Vec3 ndc = mc.gameRenderer.projectPointToScreen(head);
                int sx = (int) ((ndc.x + 1) / 2 * g.guiWidth());
                int sy = (int) ((1 - ndc.y) / 2 * g.guiHeight());
                boolean onScreen = inFront && sx > EDGE_PAD && sx < g.guiWidth() - EDGE_PAD
                        && sy > OVERHEAD_TOP_ROOM && sy < g.guiHeight() - BOTTOM_PAD;

                if (onScreen) {
                    boolean invisible = target.isInvisible();
                    int alpha = (invisible ? INVISIBLE_ALPHA : 0xFF) << 24;
                    drawArrow(g, sx, sy, Math.PI, alpha | arrowRgb());
                    drawContent(g, mc, target, me.distanceTo(you), sx, sy, 0, 1, invisible, alpha | TEXT_RGB);
                    continue;
                }
            }

            float targetYaw = (float) Math.toDegrees(Math.atan2(you.z - me.z, you.x - me.x)) - 90.f;
            double rad = Math.toRadians(Mth.wrapDegrees(targetYaw - mc.player.getYRot(pt)));
            double dirX = Math.sin(rad);
            double dirY = -Math.cos(rad);

            double cx = g.guiWidth() / 2.0;
            double cy = g.guiHeight() / 2.0;
            double tx = dirX > 0 ? (g.guiWidth() - EDGE_PAD - cx) / dirX
                    : dirX < 0 ? (EDGE_PAD - cx) / dirX : Double.MAX_VALUE;
            double ty = dirY > 0 ? (g.guiHeight() - BOTTOM_PAD - cy) / dirY
                    : dirY < 0 ? (EDGE_PAD - cy) / dirY : Double.MAX_VALUE;
            double t = Math.min(tx, ty);
            int x = (int) (cx + dirX * t);
            int y = (int) (cy + dirY * t);

            boolean invisible = target.isInvisible();
            int alpha = (invisible ? INVISIBLE_ALPHA : 0xFF) << 24;

            drawArrow(g, x, y, rad, alpha | arrowRgb());
            drawContent(g, mc, target, me.distanceTo(you), x, y, dirX, dirY, invisible, alpha | TEXT_RGB);
        }
    }

    private static void drawArrow(GuiGraphicsExtractor g, int x, int y, double rad, int color) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.rotate((float) rad);
        g.fill(-1, -6, 1, -4, color);
        g.fill(-3, -4, 3, -2, color);
        g.fill(-5, -2, 5, 0, color);
        pose.popMatrix();
    }

    private void drawContent(GuiGraphicsExtractor g, Minecraft mc, T target, double dist,
                             int x, int y, double dirX, double dirY, boolean invisible, int textColor) {
        boolean hasIcon = hasIcon(target);
        String label = (int) dist + "m";
        int lineW = mc.font.width(label) + (invisible ? ICON_SIZE + 2 : 0);
        int blockW = Math.max(lineW, hasIcon ? 16 : 0);
        int blockH = mc.font.lineHeight + (hasIcon ? 18 : 0);

        // Push the block inward by half its size along the direction so it clears the arrow and the screen edge.
        double offset = CONTENT_GAP + Math.abs(dirX) * blockW / 2.0 + Math.abs(dirY) * blockH / 2.0;
        int bx = (int) (x - dirX * offset);
        int rowY = (int) (y - dirY * offset) - blockH / 2;

        if (hasIcon) {
            drawIcon(g, target, bx - 8, rowY);
            rowY += 18;
        }

        int lineX = bx - lineW / 2;
        if (invisible) {
            g.blit(RenderPipelines.GUI_TEXTURED, INVISIBLE_ICON, lineX, rowY, 0, 0,
                    ICON_SIZE, ICON_SIZE, 18, 18, 18, 18, 0xFFFFFFFF);
            lineX += ICON_SIZE + 2;
        }
        g.text(mc.font, label, lineX, rowY, textColor);
    }
}
