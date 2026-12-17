package com.huskutils.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;

public class TargetScanner {
    public static final float PLAYER_RANGE = 100.f;
    public static final float MOB_RANGE = 25.f;

    public static final List<AbstractClientPlayer> nearbyPlayers = new ArrayList<>();
    public static final List<LivingEntity> nearbyHostiles = new ArrayList<>();

    public static void tick(Minecraft client) {
        nearbyPlayers.clear();
        nearbyHostiles.clear();
        if (client.player == null || client.level == null) {
            return;
        }

        for (AbstractClientPlayer player : client.level.players()) {
            if (player == client.player || player.isSpectator() || !player.isAlive()) {
                continue;
            }

            if (client.player.distanceTo(player) <= PLAYER_RANGE) {
                nearbyPlayers.add(player);
            }
        }

        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity mob) || !isHostile(mob) || !mob.isAlive() || mob.isInvisible()) {
                continue;
            }

            if (client.player.distanceTo(mob) <= MOB_RANGE) {
                nearbyHostiles.add(mob);
            }
        }
    }

    private static boolean isHostile(LivingEntity entity) {
        return entity instanceof Enemy && !(entity instanceof NeutralMob) && !(entity instanceof Piglin);
    }
}
