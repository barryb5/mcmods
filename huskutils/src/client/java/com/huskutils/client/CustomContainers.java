package com.huskutils.client;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side "furniture" loot containers: an invisible hitbox (barrier block or interaction entity)
 * plus a display entity (or armor stand) carrying the model. When a loot screen opens from such a
 * hitbox, the nearest model is learned; every model with a learned look is then outlined.
 */
public class CustomContainers {
    private static final Logger LOGGER = LoggerFactory.getLogger("huskutils");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type FILE_TYPE = new TypeToken<Set<String>>() {}.getType();

    // Loot screens read like "Supply Crate Unsearched 1 free" / "... Searching 40% ..." / "... Searched ..." / "... Empty ...".
    private static final Pattern LOOT_TITLE = Pattern.compile("(Unsearched|Searching|Searched|Empty).*\\d+ free");
    private static final long CLICK_WINDOW_MS = 1500;
    private static final double MODEL_SEARCH = 2.5;
    private static final double SCAN_RANGE = 64.0;

    /** Loot tiers by outline colour. Purple and gold are drawn at any distance the client has the entity loaded. */
    enum Tier {
        PURPLE(0xFFFF55FF, true),
        GOLD(0xFFFFC21A, true),
        BLUE(0xFF3D9BFF, false),
        GREEN(0xFF55FF55, false);

        final int color;
        final boolean anyRange;

        Tier(int color, boolean anyRange) {
            this.color = color;
            this.anyRange = anyRange;
        }
    }

    private record Kind(String name, Tier tier) {}

    // Nexo item models on the server's resource pack. Models not listed here are green once learned.
    private static final Map<String, Kind> MODELS = Map.ofEntries(
            Map.entry("nexo:techno_backpack", new Kind("Duffel Bag", Tier.PURPLE)),
            Map.entry("nexo:techno_computer_parts", new Kind("Computer Parts", Tier.PURPLE)),
            Map.entry("nexo:techno_large_safe", new Kind("Locked Safe", Tier.PURPLE)),
            Map.entry("nexo:techno_large_safe_gray", new Kind("Large Safe", Tier.PURPLE)),
            Map.entry("nexo:techno_corpse1", new Kind("Slumped Soldier", Tier.PURPLE)),
            Map.entry("nexo:techno_corpse2", new Kind("Fallen Soldier", Tier.PURPLE)),
            Map.entry("nexo:techno_corpse3", new Kind("Dead Soldier", Tier.PURPLE)),
            Map.entry("nexo:techno_medical_crate", new Kind("Medical Crate", Tier.GOLD)),
            Map.entry("nexo:techno_medical_kit", new Kind("First Aid Kit", Tier.GOLD)),
            Map.entry("nexo:techno_lootbox", new Kind("Lockbox", Tier.BLUE)),
            Map.entry("nexo:techno_tool_crate", new Kind("Tool Crate", Tier.BLUE)),
            Map.entry("nexo:techno_crate", new Kind("Supply Crate", Tier.GREEN)),
            Map.entry("nexo:techno_food_crate", new Kind("Food Crate", Tier.GREEN)),
            Map.entry("nexo:techno_elite_crate", new Kind("Elite Crate", Tier.GREEN)),
            Map.entry("nexo:techno_military_crate", new Kind("Military Crate", Tier.PURPLE)),
            Map.entry("nexo:husk_bookshelf", new Kind("Bookshelf", Tier.PURPLE)),
            Map.entry("nexo:techno_potion_box", new Kind("Potion Box", Tier.GREEN)),
            Map.entry("nexo:techno_clothes", new Kind("Clothes", Tier.GREEN)),
            Map.entry("nexo:techno_clothes_blue", new Kind("Blue Raincoat", Tier.GREEN)),
            Map.entry("nexo:techno_clothes_red", new Kind("Red Clothes", Tier.GREEN)),
            Map.entry("nexo:techno_clothes_yellow", new Kind("Yellow Clothes", Tier.GREEN)));
    static final String MINECART_MODEL = "minecraft:chest_minecart";
    private static final Kind PLAYER_CORPSE = new Kind("Player Corpse", Tier.PURPLE);
    private static final Kind OTHER_SAFE = new Kind("Safe", Tier.PURPLE);
    private static final Kind LEARNED = new Kind("Learned container", Tier.GREEN);

    private record Outline(AABB box, int color) {}

    private static Set<String> learned = new LinkedHashSet<>();
    private static Path file;
    private static final List<Outline> boxes = new ArrayList<>();

    private static Vec3 clickPos;
    private static long clickTime;

    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide()) {
            boolean hitbox = level.getBlockState(hit.getBlockPos()).is(Blocks.BARRIER);
            setClick(hitbox ? Vec3.atCenterOf(hit.getBlockPos()) : null);
        }
        return InteractionResult.PASS;
    }

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand, Entity entity, EntityHitResult hit) {
        if (level.isClientSide()) {
            // An interaction riding a display is an NPC (e.g. the goblin trader), not furniture.
            setClick(entity instanceof Interaction && entity.getVehicle() == null ? entity.getBoundingBox().getCenter() : null);
        }
        return InteractionResult.PASS;
    }

    private static void setClick(Vec3 pos) {
        clickPos = pos;
        clickTime = System.currentTimeMillis();
    }

    public static void onScreenOpened(Minecraft mc, Screen screen, int width, int height) {
        if (!(screen instanceof ContainerScreen) || clickPos == null || mc.level == null
                || System.currentTimeMillis() - clickTime > CLICK_WINDOW_MS) {
            return;
        }
        String title = clean(screen.getTitle().getString());
        if (!LOOT_TITLE.matcher(title).find()) {
            return;
        }

        Vec3 at = clickPos;
        clickPos = null;
        List<Entity> models = mc.level.getEntities((Entity) null, new AABB(at, at).inflate(MODEL_SEARCH),
                e -> signature(e) != null);
        LOGGER.info("[container-detect] loot screen \"{}\" at {}; nearby models: {}", title, at,
                models.stream().map(e -> signature(e) + " @" + e.position().distanceTo(at)).toList());
        Entity model = models.stream().min(Comparator.comparingDouble(e -> e.position().distanceToSqr(at))).orElse(null);
        if (model == null) {
            return;
        }

        String sig = signature(model);
        if (learned.add(sig)) {
            save();
            String name = title.split("Unsearched|Searching|Searched|Empty")[0].trim();
            LOGGER.info("[container-detect] learned \"{}\" as {}", name, sig);
            if (mc.player != null) {
                mc.player.sendOverlayMessage(Component.literal("Learned container: " + name));
            }
        }
    }

    /** Called from ContainerOutlines' scan while outlines are on. */
    static void scan(Minecraft mc) {
        boxes.clear();
        Vec3 me = mc.player.position();
        // Every entity the client has loaded, so purple/gold reach as far as the server sends entities.
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof MinecartChest) {
                // Vanilla minecart chests: outlined gold and mapped so their spots show beyond entity range.
                add(e.getBoundingBox(), Tier.GOLD);
                LootMap.observe(mc, e, MINECART_MODEL, "Minecart Chest", Tier.GOLD, e.getBoundingBox(), false);
                continue;
            }
            Kind kind = kind(e);
            if (kind == null || !kind.tier().anyRange && e.position().distanceTo(me) > SCAN_RANGE) {
                continue;
            }
            boolean player = e instanceof Player;
            AABB box = player ? e.getBoundingBox() : hitbox(mc.level, e);
            add(box, kind.tier());
            if (kind.tier().anyRange && !player) {
                String model = modelOf(signature(e));
                LootMap.observe(mc, e, model == null ? signature(e) : model, kind.name(), kind.tier(), box, isBarrierBox(mc.level, box));
            }
        }
        // Barrier-based purple/gold spots beyond the server's entity range.
        LootMap.afterScan(mc, CustomContainers::add);
    }

    private static void add(AABB box, Tier tier) {
        if (boxes.stream().noneMatch(o -> o.box().intersects(box.deflate(0.01)))) {
            Minecraft mc = Minecraft.getInstance();
            boxes.add(new Outline(box, RememberedContainers.opened(mc, box) ? RememberedContainers.COLOR : tier.color));
        }
    }

    /** True if a live model entity sits in or right next to this box. */
    static boolean hasModelAt(Level level, AABB box) {
        return !level.getEntities((Entity) null, box.inflate(1.0), e -> signature(e) != null).isEmpty();
    }

    /** True if this box is already outlined by this scan. */
    static boolean outlined(AABB box) {
        return boxes.stream().anyMatch(o -> o.box().intersects(box.deflate(0.01)));
    }

    private static boolean isBarrierBox(Level level, AABB box) {
        BlockPos c = BlockPos.containing(box.getCenter());
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
            if (box.intersects(new AABB(pos).deflate(0.01)) && level.getBlockState(pos).is(Blocks.BARRIER)) {
                return true;
            }
        }
        return false;
    }

    /** The kind of loot container an entity is, or null if it isn't one. */
    private static Kind kind(Entity e) {
        // Dead players are left as fake player entities named "corpse-<id>".
        if (e instanceof Player p && p != Minecraft.getInstance().player) {
            return p.getGameProfile().name().startsWith("corpse-") ? PLAYER_CORPSE : null;
        }
        String sig = signature(e);
        if (sig == null) {
            return null;
        }
        String model = modelOf(sig);
        if (model != null) {
            Kind known = MODELS.get(model);
            if (known != null) {
                return known;
            }
            if (model.contains("safe")) {
                return OTHER_SAFE;
            }
        }
        return learned.contains(sig) ? LEARNED : null;
    }

    private static String modelOf(String sig) {
        int i = sig.indexOf(" model=");
        if (i < 0) {
            return null;
        }
        int end = sig.indexOf(' ', i + 7);
        return sig.substring(i + 7, end < 0 ? sig.length() : end);
    }

    static void clear() {
        boxes.clear();
    }

    /** The clickable hitbox belonging to a model: its interaction entity, else adjacent barriers, else its block. */
    private static AABB hitbox(Level level, Entity model) {
        Vec3 p = model.position();
        List<Entity> interactions = level.getEntities((Entity) null, new AABB(p, p).inflate(1.5),
                e -> e instanceof Interaction && e.getVehicle() == null);
        if (!interactions.isEmpty()) {
            return interactions.stream().map(Entity::getBoundingBox).reduce(AABB::minmax).get();
        }

        AABB box = null;
        BlockPos base = BlockPos.containing(p);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-1, -1, -1), base.offset(1, 1, 1))) {
            if (level.getBlockState(pos).is(Blocks.BARRIER)) {
                AABB b = new AABB(pos);
                box = box == null ? b : box.minmax(b);
            }
        }
        return box != null ? box : new AABB(base);
    }

    /** What a model looks like, independent of where it is. Null for entities that can't be furniture models. */
    private static String signature(Entity e) {
        if (e instanceof Display.ItemDisplay d) {
            return item("item_display", d.getSlot(0).get());
        }
        if (e instanceof Display.BlockDisplay d) {
            Display.BlockDisplay.BlockRenderState state = d.blockRenderState();
            BlockState block = state == null ? null : state.blockState();
            return block == null || block.isAir() ? null : "block_display " + block;
        }
        if (e instanceof ArmorStand s) {
            return item("armor_stand", s.getItemBySlot(EquipmentSlot.HEAD));
        }
        return null;
    }

    private static String item(String kind, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(kind).append(' ').append(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if (stack.has(DataComponents.ITEM_MODEL)) {
            sb.append(" model=").append(stack.get(DataComponents.ITEM_MODEL));
        }
        if (stack.has(DataComponents.CUSTOM_MODEL_DATA)) {
            sb.append(" cmd=").append(stack.get(DataComponents.CUSTOM_MODEL_DATA));
        }
        if (stack.has(DataComponents.PROFILE)) {
            sb.append(" profile=").append(stack.get(DataComponents.PROFILE));
        }
        return sb.toString();
    }

    /** Drops the invisible formatting characters servers wrap title segments in. */
    private static String clean(String s) {
        return s.replaceAll("[\\p{Cf}\\p{Co}\\p{Cn}�]", " ").replaceAll("\\s+", " ").trim();
    }

    public static void draw() {
        for (Outline o : boxes) {
            Gizmos.cuboid(o.box(), GizmoStyle.stroke(o.color())).setAlwaysOnTop();
        }
    }

    public static void load(Minecraft mc) {
        file = FabricLoader.getInstance().getConfigDir().resolve("huskutils/custom_containers/" + RememberedContainers.serverKey(mc) + ".json");
        learned = new LinkedHashSet<>();
        if (!Files.exists(file)) {
            return;
        }
        try {
            Set<String> read = GSON.fromJson(Files.readString(file), FILE_TYPE);
            if (read != null) {
                learned.addAll(read);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read learned containers from {}", file, e);
        }
    }

    public static void unload() {
        learned = new LinkedHashSet<>();
        file = null;
        clickPos = null;
        boxes.clear();
    }

    private static void save() {
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(learned, FILE_TYPE));
        } catch (IOException e) {
            LOGGER.warn("Could not save learned containers to {}", file, e);
        }
    }
}
