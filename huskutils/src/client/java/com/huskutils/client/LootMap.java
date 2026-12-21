package com.huskutils.client;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Maps purple/gold spawn spots; barriers arrive with chunks, so mapped spots can be outlined before their model is sent.
public class LootMap {
    private static final Logger LOGGER = LoggerFactory.getLogger("huskutils");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type FILE_TYPE = new TypeToken<Data>() {}.getType();

    // The server always sends furniture entities within this range.
    private static final double TRUSTED_RANGE = 24.0;
    // Models can arrive after the chunk.
    private static final long NEAR_CONFIRM_MS = 3000;
    private static final long SAVE_INTERVAL_MS = 30_000;

    static class Spot {
        String model;
        String name;
        String tier;
        double x, y, z;
        double minX, minY, minZ, maxX, maxY, maxZ;
        boolean barrier;
        int seen;
        int missing;
        int barrierNoModel;
        double firstSeenDistance = -1; // estimates the server's tracking range
        long firstSeen, lastSeen;

        AABB box() {
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    static class Data {
        // map -> "x, y, z" -> spot
        Map<String, Map<String, Spot>> spots = new LinkedHashMap<>();
        boolean barriersUnreliable;
        double maxFirstSeenDistance;
    }

    private static Data data = new Data();
    private static Path file;
    private static boolean dirty;
    private static long lastSave;
    // Count each spawn once.
    private static final Set<Integer> counted = new HashSet<>();
    private static final Set<String> presentThisScan = new HashSet<>();

    static void observe(Minecraft mc, Entity e, String model, String name, CustomContainers.Tier tier, AABB box, boolean barrier) {
        String dim = dimension(mc);
        Vec3 p = e.position();
        String key = BlockPos.containing(p).toShortString();
        presentThisScan.add(dim + "|" + key);

        Spot s = data.spots.computeIfAbsent(dim, k -> new LinkedHashMap<>()).get(key);
        long now = System.currentTimeMillis();
        if (s == null) {
            s = new Spot();
            s.model = model;
            s.x = p.x;
            s.y = p.y;
            s.z = p.z;
            s.firstSeen = now;
            data.spots.get(dim).put(key, s);
        }
        s.model = model;
        s.name = name;
        s.tier = tier.name();
        s.barrier = barrier;
        s.minX = box.minX;
        s.minY = box.minY;
        s.minZ = box.minZ;
        s.maxX = box.maxX;
        s.maxY = box.maxY;
        s.maxZ = box.maxZ;
        s.lastSeen = now;

        if (counted.add(e.getId())) {
            s.seen++;
            double d = e.distanceTo(mc.player);
            if (s.firstSeenDistance < 0 || d < s.firstSeenDistance) {
                s.firstSeenDistance = d;
            }
            if (d > data.maxFirstSeenDistance) {
                data.maxFirstSeenDistance = d;
            }
            LOGGER.info("[loot-map] {} {} at {} in {}, first seen {} blocks away", tier, name, BlockPos.containing(p).toShortString(), dim, Math.round(d));
        }
        dirty = true;
    }

    static void afterScan(Minecraft mc, BiConsumer<AABB, CustomContainers.Tier> outline) {
        String dim = dimension(mc);
        String instance = mc.level.dimension().identifier().toString();
        if (!instance.equals(lastDim)) {
            // New raid: new entity ids, spots re-checked.
            lastDim = instance;
            checked.clear();
            nearSince.clear();
        }
        Map<String, Spot> spots = data.spots.get(dim);
        if (spots != null) {
            Vec3 me = mc.player.position();
            for (Map.Entry<String, Spot> entry : spots.entrySet()) {
                Spot s = entry.getValue();
                if (presentThisScan.contains(dim + "|" + entry.getKey())) {
                    nearSince.remove(s);
                    continue;
                }
                BlockPos pos = BlockPos.containing(s.x, s.y, s.z);
                if (!mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
                    continue;
                }
                boolean barriers = s.barrier && hasBarrier(mc, s.box());
                double d = me.distanceTo(new Vec3(s.x, s.y, s.z));
                if (d <= TRUSTED_RANGE) {
                    // The model would have been sent by now, so nothing spawned here.
                    long since = nearSince.computeIfAbsent(s, k -> System.currentTimeMillis());
                    if (System.currentTimeMillis() - since >= NEAR_CONFIRM_MS && checkOnce(s)) {
                        s.missing++;
                        if (barriers) {
                            s.barrierNoModel++;
                            if (!data.barriersUnreliable) {
                                data.barriersUnreliable = true;
                                LOGGER.info("[loot-map] barriers at {} remain without a model; far outlines off", pos.toShortString());
                            }
                        }
                        dirty = true;
                    }
                } else {
                    nearSince.remove(s);
                    boolean fixed = !s.barrier && CustomContainers.MINECART_MODEL.equals(s.model) && s.missing == 0;
                    if (barriers && !data.barriersUnreliable || fixed) {
                        outline.accept(s.box(), CustomContainers.Tier.valueOf(s.tier));
                    }
                }
            }
        }
        presentThisScan.clear();

        if (dirty && System.currentTimeMillis() - lastSave > SAVE_INTERVAL_MS) {
            save();
        }
    }

    private static final Set<Spot> checked = new HashSet<>();
    private static final Map<Spot, Long> nearSince = new java.util.HashMap<>();
    private static String lastDim;

    private static boolean checkOnce(Spot s) {
        return checked.add(s);
    }

    private static boolean hasBarrier(Minecraft mc, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX - 1e-3, box.maxY - 1e-3, box.maxZ - 1e-3))) {
            if (mc.level.getBlockState(pos).is(Blocks.BARRIER)) {
                return true;
            }
        }
        return false;
    }

    // Raid copies (husk_woods_1..5) share one map's spots.
    private static String dimension(Minecraft mc) {
        return mapOf(mc.level.dimension().identifier().toString());
    }

    static String mapOf(String dimension) {
        return dimension.replaceFirst("_\\d+$", "");
    }

    static void load(Minecraft mc) {
        file = FabricLoader.getInstance().getConfigDir().resolve("huskutils/loot_map/" + RememberedContainers.serverKey(mc) + ".json");
        data = new Data();
        counted.clear();
        checked.clear();
        if (!Files.exists(file)) {
            return;
        }
        try {
            Data read = GSON.fromJson(Files.readString(file), FILE_TYPE);
            if (read != null && read.spots != null) {
                data = read;
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read loot map from {}", file, e);
        }
    }

    static void unload() {
        save();
        data = new Data();
        file = null;
        counted.clear();
        checked.clear();
        presentThisScan.clear();
    }

    private static void save() {
        lastSave = System.currentTimeMillis();
        if (file == null || !dirty) {
            return;
        }
        dirty = false;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(data, FILE_TYPE));
        } catch (IOException e) {
            LOGGER.warn("Could not save loot map to {}", file, e);
        }
    }
}
