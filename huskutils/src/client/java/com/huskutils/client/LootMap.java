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

/**
 * Records where purple/gold loot has been seen, per server and map (raid instances of the same map,
 * like husk_woods_1..5, are merged), in config/huskutils/loot_map/&lt;server&gt;.json, so spawn spots can be mapped.
 *
 * Also lets barrier-based containers be outlined beyond the server's entity tracking range: barrier
 * blocks arrive with the chunk, so a mapped spot whose barriers are present can be shown before its
 * model entity is sent. That's only trusted while barriers have never been seen without their model
 * up close; one such sighting turns the far outlines off for the server.
 *
 * Minecart chests are vanilla entities with no barrier, but they appear to be fixed map props, so a
 * mapped one is outlined at any range until it is once found missing up close.
 */
public class LootMap {
    private static final Logger LOGGER = LoggerFactory.getLogger("huskutils");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type FILE_TYPE = new TypeToken<Data>() {}.getType();

    /** Within this distance the server always sends furniture entities, so a missing model really is missing. */
    private static final double TRUSTED_RANGE = 24.0;
    /** How long to be near a spot before calling it empty, since models can arrive after the chunk. */
    private static final long NEAR_CONFIRM_MS = 3000;
    private static final long SAVE_INTERVAL_MS = 30_000;

    static class Spot {
        String model;
        String name;
        String tier;
        double x, y, z;
        double minX, minY, minZ, maxX, maxY, maxZ;
        boolean barrier;
        int seen;          // separate times the model was sent to the client here
        int missing;       // up-close checks with no model here
        int barrierNoModel; // up-close checks with barriers but no model
        double firstSeenDistance = -1; // closest "first appeared" distance, to estimate tracking range
        long firstSeen, lastSeen;

        AABB box() {
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    static class Data {
        /** dimension -> "x, y, z" of the model -> spot (the model can change, e.g. a safe once unlocked) */
        Map<String, Map<String, Spot>> spots = new LinkedHashMap<>();
        boolean barriersUnreliable;
        double maxFirstSeenDistance;
    }

    private static Data data = new Data();
    private static Path file;
    private static boolean dirty;
    private static long lastSave;
    /** Entity ids already counted this connection, so a sighting is counted once per spawn. */
    private static final Set<Integer> counted = new HashSet<>();
    private static final Set<String> presentThisScan = new HashSet<>();

    /** A purple/gold model entity the client currently has. */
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

    /**
     * After a scan: checks mapped spots with no model, and outlines far barrier spots that look spawned.
     * {@code outline} receives each far spot's box and tier.
     */
    static void afterScan(Minecraft mc, BiConsumer<AABB, CustomContainers.Tier> outline) {
        String dim = dimension(mc);
        String instance = mc.level.dimension().identifier().toString();
        if (!instance.equals(lastDim)) {
            // New raid: models get new entity ids and spots can be re-checked.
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
                    // Close enough, for long enough, that the model would have been sent: nothing spawned here.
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

    // Count a missing spot once per raid, not every scan while standing there.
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

    /**
     * The map, not the raid instance: husk_woods_1..5 are copies of The Woods, so they share one list of
     * spots, while other maps (husk_woods-christmas_N, the Nether...) each keep their own.
     */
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
