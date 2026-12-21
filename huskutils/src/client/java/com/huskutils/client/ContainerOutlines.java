package com.huskutils.client;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ContainerOutlines {
    private static final int SCAN_CHUNKS = 4;
    private static final int SCAN_INTERVAL = 10;
    private static final int COLOR = CustomContainers.Tier.GREEN.color;

    public static KeyMapping toggleKey;
    private static boolean enabled;
    private static int timer;
    private static final List<AABB> boxes = new ArrayList<>();

    public static void tick(Minecraft mc) {
        while (toggleKey.consumeClick()) {
            enabled = !enabled;
            if (mc.player != null) {
                mc.player.sendOverlayMessage(Component.literal("Container outlines " + (enabled ? "on" : "off")));
            }
        }

        if (!enabled || mc.player == null || mc.level == null) {
            boxes.clear();
            CustomContainers.clear();
            return;
        }
        if (++timer < SCAN_INTERVAL) {
            return;
        }
        timer = 0;
        RememberedContainers.prune(mc);

        boxes.clear();
        ChunkPos center = mc.player.chunkPosition();
        for (int cx = center.x() - SCAN_CHUNKS; cx <= center.x() + SCAN_CHUNKS; ++cx) {
            for (int cz = center.z() - SCAN_CHUNKS; cz <= center.z() + SCAN_CHUNKS; ++cz) {
                if (!mc.level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity be : mc.level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (isContainer(be)) {
                        AABB box = containerBox(mc.level, be);
                        if (!boxes.contains(box)) {
                            boxes.add(box);
                        }
                    }
                }
            }
        }
        CustomContainers.scan(mc);
    }

    private static AABB containerBox(Level level, BlockEntity be) {
        BlockPos pos = be.getBlockPos();
        BlockState state = be.getBlockState();
        AABB box = state.getShape(level, pos).bounds().move(pos);
        if (state.getValueOrElse(ChestBlock.TYPE, ChestType.SINGLE) == ChestType.SINGLE) {
            return box;
        }

        BlockPos otherPos = pos.relative(ChestBlock.getConnectedDirection(state));
        VoxelShape other = level.getBlockState(otherPos).getShape(level, otherPos);
        return other.isEmpty() ? box : box.minmax(other.bounds().move(otherPos));
    }

    static boolean isContainer(BlockEntity be) {
        return be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof ShulkerBoxBlockEntity || be instanceof ContainerEntity;
    }

    public static void draw(LevelExtractionContext context) {
        for (AABB box : boxes) {
            Gizmos.cuboid(box, GizmoStyle.stroke(COLOR)).setAlwaysOnTop();
        }
        CustomContainers.draw();

        Minecraft mc = Minecraft.getInstance();
        if (enabled && mc.player != null && mc.level != null) {
            RememberedContainers.draw(mc);
        }
    }
}
