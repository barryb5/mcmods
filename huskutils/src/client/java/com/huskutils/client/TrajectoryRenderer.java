package com.huskutils.client;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class TrajectoryRenderer {
    private static final int MAX_TICKS = 100;
    private static final double GRAVITY = 0.05;
    private static final double AIR_DRAG = 0.99;
    private static final double WATER_DRAG = 0.6;
    private static final double BOW_POWER = 3.0;
    private static final double CROSSBOW_POWER = 3.15;

    private static final int LINE_COLOR = 0xFFFFFFFF;
    private static final int BLOCK_HIT_COLOR = 0xFFFFFF55;
    private static final int ENTITY_HIT_COLOR = 0xFFFF5555;

    public static Entity glowTarget;

    private enum Landing { NONE, BLOCK, ENTITY }

    private record Trajectory(List<Vec3> points, Landing landing, Entity target) {}

    public static void draw(LevelExtractionContext context) {
        glowTarget = null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        double speed = launchSpeed(player);
        if (speed == 0) {
            return;
        }

        Trajectory trajectory = simulate(player, speed, context.deltaTracker().getGameTimeDeltaPartialTick(true));
        glowTarget = trajectory.target();
        List<Vec3> points = trajectory.points();
        for (int i = 1; i < points.size(); ++i) {
            Gizmos.line(points.get(i - 1), points.get(i), LINE_COLOR, 2.0f);
        }

        if (trajectory.landing() != Landing.NONE) {
            int color = trajectory.landing() == Landing.ENTITY ? ENTITY_HIT_COLOR : BLOCK_HIT_COLOR;
            Gizmos.point(points.getLast(), color, 6.0f);
        }
    }

    private static double launchSpeed(LocalPlayer player) {
        ItemStack using = player.getUseItem();
        if (player.isUsingItem() && using.getItem() instanceof BowItem) {
            float power = BowItem.getPowerForTime(player.getTicksUsingItem());
            return power < 0.1f ? 0 : power * BOW_POWER;
        }

        for (ItemStack stack : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) {
                ChargedProjectiles loaded = stack.get(DataComponents.CHARGED_PROJECTILES);
                return loaded != null && loaded.contains(Items.FIREWORK_ROCKET) ? 0 : CROSSBOW_POWER;
            }
        }
        return 0;
    }

    private static Trajectory simulate(LocalPlayer player, double speed, float pt) {
        Vec3 pos = player.getEyePosition(pt).subtract(0, 0.1, 0);
        double pitch = Math.toRadians(player.getXRot(pt));
        double yaw = Math.toRadians(player.getYRot(pt));
        Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));

        Vec3 movement = player.getKnownMovement();
        Vec3 velocity = dir.scale(speed).add(movement.x, player.onGround() ? 0 : movement.y, movement.z);

        List<Vec3> points = new ArrayList<>();
        points.add(pos);
        for (int i = 0; i < MAX_TICKS; ++i) {
            Vec3 next = pos.add(velocity);
            BlockHitResult blockHit = player.level().clip(
                    new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            boolean hitBlock = blockHit.getType() != HitResult.Type.MISS;
            if (hitBlock) {
                next = blockHit.getLocation();
            }

            EntityHitResult entityHit = clipEntities(player, pos, next);
            if (entityHit != null) {
                points.add(entityHit.getLocation());
                return new Trajectory(points, Landing.ENTITY, entityHit.getEntity());
            }

            points.add(next);
            if (hitBlock) {
                return new Trajectory(points, Landing.BLOCK, null);
            }

            pos = next;
            boolean inWater = player.level().getFluidState(BlockPos.containing(pos)).is(FluidTags.WATER);
            velocity = velocity.scale(inWater ? WATER_DRAG : AIR_DRAG).subtract(0, GRAVITY, 0);
        }
        return new Trajectory(points, Landing.NONE, null);
    }

    private static EntityHitResult clipEntities(LocalPlayer player, Vec3 from, Vec3 to) {
        AABB area = new AABB(from, to).inflate(1.0);
        EntityHitResult closest = null;
        for (Entity entity : player.level().getEntities(player, area,
                e -> e instanceof LivingEntity && e.isPickable() && !e.isSpectator())) {
            Vec3 hit = entity.getBoundingBox().inflate(0.05).clip(from, to).orElse(null);
            if (hit != null && (closest == null || from.distanceToSqr(hit) < from.distanceToSqr(closest.getLocation()))) {
                closest = new EntityHitResult(entity, hit);
            }
        }
        return closest;
    }
}
