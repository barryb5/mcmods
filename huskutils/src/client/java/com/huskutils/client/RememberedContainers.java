package com.huskutils.client;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class RememberedContainers {
    private static final Logger LOGGER = LoggerFactory.getLogger("huskutils");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type FILE_TYPE = new TypeToken<Map<String, List<Saved>>>() {}.getType();

    private static final long OPEN_WINDOW_MS = 1500;
    private static final double DRAW_RANGE = 128.0;
    private static final double FORGET_REACH = 8.0;
    /** Containers opened this raid are drawn in this colour instead of their tier colour. */
    static final int COLOR = 0xFF55FFFF;

    private record Saved(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, boolean block) {
        static Saved of(AABB box, boolean block) {
            return new Saved(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, block);
        }

        AABB box() {
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    public static KeyMapping forgetKey;
    private static Map<String, List<Saved>> saved = new HashMap<>();
    private static Path file;

    private static Saved pending;
    private static long pendingTime;

    // What was last right-clicked, for logging which blocks/entities open container screens.
    private static String lastUsed;
    private static long lastUsedTime;

    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide()) {
            BlockPos pos = hit.getBlockPos();
            BlockEntity be = level.getBlockEntity(pos);
            boolean alreadyShown = be != null && (ContainerOutlines.isContainer(be) || be instanceof EnderChestBlockEntity);
            setPending(alreadyShown ? null : Saved.of(new AABB(pos), true));
            lastUsed = "block " + level.getBlockState(pos) + " at " + pos.toShortString()
                    + " blockEntity=" + (be == null ? "none" : be.getType() + " (" + be.getClass().getSimpleName() + ")");
            lastUsedTime = pendingTime;
        }
        return InteractionResult.PASS;
    }

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand, Entity entity, EntityHitResult hit) {
        if (level.isClientSide()) {
            setPending(Saved.of(entity.getBoundingBox(), false));
            lastUsed = "entity " + entity.getType() + " (" + entity.getClass().getSimpleName() + ")"
                    + " name=\"" + entity.getName().getString() + "\""
                    + (entity.hasCustomName() ? " customName=\"" + entity.getCustomName().getString() + "\"" : "")
                    + " vehicle=" + (entity.getVehicle() == null ? "none" : entity.getVehicle().getType())
                    + " passengers=" + entity.getPassengers().stream().map(p -> p.getType().toString()).toList()
                    + " at " + entity.blockPosition().toShortString();
            lastUsedTime = pendingTime;
        }
        return InteractionResult.PASS;
    }

    private static void logOpened(Screen screen) {
        if (!(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> acs)) {
            return;
        }
        String menuType;
        try {
            menuType = String.valueOf(acs.getMenu().getType());
        } catch (UnsupportedOperationException e) {
            menuType = "none";
        }
        boolean recent = lastUsed != null && System.currentTimeMillis() - lastUsedTime <= OPEN_WINDOW_MS;
        LOGGER.info("[container-detect] screen={} menu={} title=\"{}\" slots={} from={}",
                screen.getClass().getSimpleName(), menuType, screen.getTitle().getString(),
                acs.getMenu().slots.size(), recent ? lastUsed : "unknown (no recent click)");
    }

    private static void setPending(Saved target) {
        pending = target;
        pendingTime = System.currentTimeMillis();
    }

    public static void onScreenOpened(Minecraft mc, Screen screen, int width, int height) {
        logOpened(screen);
        boolean container = screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen
                || screen instanceof HopperScreen || screen instanceof DispenserScreen;
        if (!container || pending == null || mc.level == null
                || System.currentTimeMillis() - pendingTime > OPEN_WINDOW_MS) {
            return;
        }

        List<Saved> list = saved.computeIfAbsent(dimension(mc), k -> new ArrayList<>());
        Vec3 center = pending.box().getCenter();
        if (list.stream().noneMatch(s -> s.box().contains(center))) {
            list.add(pending);
            save();
        }
        pending = null;
    }

    /** Survives reconnects, so relogging mid-raid keeps this raid's marks. */
    private static String lastDim;

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        // Raids reuse dimension names (husk_woods_1, ...), so entering one from elsewhere starts it fresh.
        String dim = dimension(mc);
        if (!dim.equals(lastDim)) {
            if (lastDim != null && saved.remove(dim) != null) {
                save();
            }
            lastDim = dim;
        }

        while (forgetKey.consumeClick()) {
            forgetLookedAt(mc);
        }
    }

    private static void forgetLookedAt(Minecraft mc) {
        List<Saved> list = saved.get(dimension(mc));
        if (list == null) {
            return;
        }

        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1.0f).scale(FORGET_REACH));
        if (list.removeIf(s -> s.box().clip(eye, end).isPresent() || s.box().contains(eye))) {
            mc.player.sendOverlayMessage(Component.literal("Forgot container"));
            save();
        }
    }

    public static void prune(Minecraft mc) {
        List<Saved> list = saved.get(dimension(mc));
        if (list == null) {
            return;
        }

        boolean removed = list.removeIf(s -> {
            if (!s.block()) {
                return false;
            }
            BlockPos pos = BlockPos.containing(s.box().getCenter());
            return mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4) && mc.level.getBlockState(pos).isAir();
        });
        if (removed) {
            save();
        }
    }

    /** True if this box is a container opened this raid. */
    static boolean opened(Minecraft mc, AABB box) {
        List<Saved> list = saved.get(dimension(mc));
        return list != null && list.stream().anyMatch(s -> s.box().intersects(box.deflate(0.01)));
    }

    public static void draw(Minecraft mc) {
        List<Saved> list = saved.get(dimension(mc));
        if (list == null) {
            return;
        }

        Vec3 playerPos = mc.player.position();
        for (Saved s : list) {
            AABB box = s.box();
            // Loot spawns are random per raid, so only draw a remembered spot while its model is actually there
            // (and the tier outlines aren't already showing it).
            if (box.getCenter().distanceTo(playerPos) <= DRAW_RANGE
                    && CustomContainers.hasModelAt(mc.level, box) && !CustomContainers.outlined(box)) {
                Gizmos.cuboid(box, GizmoStyle.stroke(COLOR)).setAlwaysOnTop();
            }
        }
    }

    public static void load(Minecraft mc) {
        file = FabricLoader.getInstance().getConfigDir().resolve("huskutils/containers/" + serverKey(mc) + ".json");
        saved = new HashMap<>();
        if (!Files.exists(file)) {
            return;
        }

        try {
            Map<String, List<Saved>> read = GSON.fromJson(Files.readString(file), FILE_TYPE);
            if (read != null) {
                read.forEach((dim, list) -> saved.put(dim, new ArrayList<>(list)));
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read remembered containers from {}", file, e);
        }
    }

    public static void unload() {
        saved = new HashMap<>();
        file = null;
        pending = null;
    }

    private static void save() {
        if (file == null) {
            return;
        }

        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(saved, FILE_TYPE));
        } catch (IOException e) {
            LOGGER.warn("Could not save remembered containers to {}", file, e);
        }
    }

    private static String dimension(Minecraft mc) {
        return mc.level.dimension().identifier().toString();
    }

    static String serverKey(Minecraft mc) {
        String key;
        if (mc.getSingleplayerServer() != null) {
            key = "singleplayer_" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        } else if (mc.getCurrentServer() != null) {
            key = mc.getCurrentServer().ip;
        } else {
            key = "unknown";
        }
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
