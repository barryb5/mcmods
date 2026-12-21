package com.huskutils.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;

public class TargetScanner {
    public static final float PLAYER_RANGE = 100.f;
    public static final float MOB_RANGE = 35.f;
    /** Players this close glow red, like a mob the bow trajectory hits. */
    public static final float PLAYER_GLOW_RANGE = 50.f;
    public static final float SWING_SCAN_RANGE = 10.f;

    public static LivingEntity swingTarget;

    public static final List<AbstractClientPlayer> nearbyPlayers = new ArrayList<>();
    public static final List<LivingEntity> nearbyHostiles = new ArrayList<>();
    public static final Set<LivingEntity> visibleEntities = new HashSet<>();
    public static final Set<Entity> glowingPlayers = new HashSet<>();

    public static void tick(Minecraft client) {
        nearbyPlayers.clear();
        nearbyHostiles.clear();
        visibleEntities.clear();
        glowingPlayers.clear();
        swingTarget = null;

        if (client.player == null || client.level == null) {
            return;
        }

        for (AbstractClientPlayer player : client.level.players()) {
            // "corpse-<id>" players are the server's lootable dead bodies, not real players.
            if (player == client.player || player.isSpectator() || !player.isAlive()
                    || player.getGameProfile().name().startsWith("corpse-")) {
                continue;
            }

            if (client.player.distanceTo(player) <= PLAYER_GLOW_RANGE) {
                glowingPlayers.add(player);
            }
            if (client.player.distanceTo(player) <= PLAYER_RANGE) {
                nearbyPlayers.add(player);
                if (client.player.hasLineOfSight(player)) {
                    visibleEntities.add(player);
                }
            }
        }

        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity mob) || !isHostile(mob) || !mob.isAlive() || mob.isInvisible()) {
                continue;
            }

            if (client.player.distanceTo(mob) <= MOB_RANGE) {
                nearbyHostiles.add(mob);
                if (client.player.hasLineOfSight(mob)) {
                    visibleEntities.add(mob);
                }
            }
        }

        if (SwingRangeCrosshair.isMeleeWeapon(client.player.getMainHandItem())) {
            float shortestDist = SWING_SCAN_RANGE;
            for (Entity entity : client.level.entitiesForRendering()) {
                if (!(entity instanceof Mob || entity instanceof Player) || entity == client.player
                        || entity.isSpectator() || !entity.isAlive()) {
                    continue;
                }

                float dist = client.player.distanceTo(entity);
                if (dist <= shortestDist && client.player.hasLineOfSight(entity)) {
                    shortestDist = dist;
                    swingTarget = (LivingEntity) entity;
                }
            }
        }
    }

    private static boolean isHostile(LivingEntity entity) {
        return entity instanceof Enemy && !(entity instanceof NeutralMob) && !(entity instanceof Piglin);
    }
}
