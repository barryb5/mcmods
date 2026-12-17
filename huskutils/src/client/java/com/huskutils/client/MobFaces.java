package com.huskutils.client;

import java.util.Map;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

public class MobFaces {
    private static final int SIZE = 16;

    private record Face(Identifier texture, int u, int v, int width, int height, int textureWidth, int textureHeight) {}

    private static final Map<EntityType<?>, Face> FACES = Map.ofEntries(
            face(EntityTypes.ZOMBIE, "zombie/zombie", 8, 8, 8, 8, 64, 64),
            face(EntityTypes.HUSK, "zombie/husk", 8, 8, 8, 8, 64, 64),
            face(EntityTypes.DROWNED, "zombie/drowned", 8, 8, 8, 8, 64, 64),
            face(EntityTypes.ZOMBIE_VILLAGER, "zombie_villager/zombie_villager", 8, 8, 8, 10, 64, 64),
            face(EntityTypes.SKELETON, "skeleton/skeleton", 8, 8, 8, 8, 64, 32),
            face(EntityTypes.STRAY, "skeleton/stray", 8, 8, 8, 8, 64, 32),
            face(EntityTypes.BOGGED, "skeleton/bogged", 8, 8, 8, 8, 64, 32),
            face(EntityTypes.PARCHED, "skeleton/parched", 8, 8, 8, 8, 64, 64),
            face(EntityTypes.WITHER_SKELETON, "skeleton/wither_skeleton", 8, 8, 8, 8, 64, 32),
            face(EntityTypes.CREEPER, "creeper/creeper", 8, 8, 8, 8, 64, 32),
            face(EntityTypes.SPIDER, "spider/spider", 40, 12, 8, 8, 64, 32),
            face(EntityTypes.CAVE_SPIDER, "spider/cave_spider", 40, 12, 8, 8, 64, 32),
            face(EntityTypes.BLAZE, "blaze/blaze", 8, 8, 8, 8, 64, 32),
            face(EntityTypes.GHAST, "ghast/ghast", 32, 32, 32, 32, 128, 64),
            face(EntityTypes.WITCH, "witch/witch", 8, 8, 8, 10, 64, 128),
            face(EntityTypes.PILLAGER, "illager/pillager", 8, 8, 8, 10, 64, 64),
            face(EntityTypes.VINDICATOR, "illager/vindicator", 8, 8, 8, 10, 64, 64),
            face(EntityTypes.EVOKER, "illager/evoker", 8, 8, 8, 10, 64, 64),
            face(EntityTypes.ILLUSIONER, "illager/illusioner", 8, 8, 8, 10, 64, 64),
            face(EntityTypes.PIGLIN_BRUTE, "piglin/piglin_brute", 8, 8, 10, 8, 64, 64),
            face(EntityTypes.WITHER, "wither/wither", 8, 8, 8, 8, 64, 64)
    );

    private static Map.Entry<EntityType<?>, Face> face(EntityType<?> type, String path, int u, int v, int width, int height,
                                                       int textureWidth, int textureHeight) {
        Identifier texture = Identifier.withDefaultNamespace("textures/entity/" + path + ".png");
        return Map.entry(type, new Face(texture, u, v, width, height, textureWidth, textureHeight));
    }

    public static void draw(GuiGraphicsExtractor g, LivingEntity entity, int x, int y) {
        Face face = FACES.get(entity.getType());
        if (face == null) {
            ItemStack fallback = SpawnEggItem.byId(entity.getType()).map(ItemStack::new)
                    .orElseGet(() -> new ItemStack(Items.SKELETON_SKULL));
            g.item(fallback, x, y);
            return;
        }

        float scale = (float) SIZE / Math.max(face.width(), face.height());
        int w = Math.round(face.width() * scale);
        int h = Math.round(face.height() * scale);
        g.blit(RenderPipelines.GUI_TEXTURED, face.texture(), x + (SIZE - w) / 2, y + (SIZE - h) / 2, face.u(), face.v(),
                w, h, face.width(), face.height(), face.textureWidth(), face.textureHeight());
    }
}
