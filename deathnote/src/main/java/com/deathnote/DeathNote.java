package com.deathnote;

import com.google.common.collect.Lists;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Stream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DeathNote implements ModInitializer {
	public static final String MOD_ID = "deathnote";
	public static final GameRule<Integer> EXECUTION_EXPIRY = GameRuleBuilder.forInteger(60).range(1, 3600).category(GameRuleCategory.PLAYER).buildAndRegister(id("execution_expiry"));

	public static Set<Execution> executions = new HashSet<>();

	private static final String TAIL =
			"\\s+(?<method>\\p{L}+)" +                                 // method keyword
			"\\s+(?<delay>\\d{1,9})" +                                 // delay amount (max 9 digits, so parseInt is safe)
			"\\s*(?<unit>[a-z]+)?\\s*$";                               // unit, optional

	private static final Pattern MOB_ENTRY = Pattern.compile(
			"^\\s*(?<name>\\p{L}[\\p{L}'-]*\\s+\\p{L}[\\p{L}'-]*)" + TAIL,
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private static final Pattern PLAYER_ENTRY = Pattern.compile(
			"^\\s*(?<name>\\w{3,16})" + TAIL,
			Pattern.CASE_INSENSITIVE);

	// Logger
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Death Note initialized");

		ModItems.init();
		ServerTickEvents.END_SERVER_TICK.register(this::onTick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof Mob && entity.isAlive() && !entity.hasCustomName()) {
				entity.setCustomName(Component.literal(Names.randomName(world.getRandom())));
				entity.setCustomNameVisible(true);
			}
		});
	}

	public void onTick(MinecraftServer server) {
		List<Execution> due = executions.stream()
				.filter(x -> !x.executed
						&& x.executionTick <= server.getTickCount()
						&& (server.getTickCount() - x.executionTick) < (server.getGameRules().get(EXECUTION_EXPIRY) * 20))
				.toList();

		if (due.isEmpty()) {
			return;
		}
		// Execute execution
		for (ServerLevel serverLevel : server.getAllLevels()) {
			List<Entity> snapshot = Lists.newArrayList(serverLevel.getAllEntities());

			for (Entity e : snapshot) {
				if (e.isRemoved() || !e.hasCustomName()) {
					continue;
				}
				String customName = e.getCustomName().getString().toLowerCase(Locale.ROOT);
				for (Execution execution : due) {
					if (execution.targetsPlayer) {
						continue;
					}
					if (customName.equals(execution.target.toLowerCase(Locale.ROOT))) {
						// Kill entity
						if (execution.method == Method.BURNING) {
							fireExecution(serverLevel, e);
						} else if (execution.method == Method.LIGHTNING) {
							lightningExecution(serverLevel, e);
						} else if (execution.method == Method.EXPLOSION) {
							explosionExecution(serverLevel, e);
						} else if (execution.method == Method.DROWNING) {
							drowningExecution(serverLevel, e);
							execution.executed = true;
						} else if (execution.method == Method.CRUSH) {
							crushExecution(serverLevel, e);
							execution.executed = true;
						} else if (execution.method == Method.HEART_ATTACK) {
							heartAttackExecution(serverLevel, e);
						} else if (execution.method == Method.NUKE) {
							nukeExecution(serverLevel, e);
						} else {
							e.kill(serverLevel);
						}
						if (!e.isAlive())
						{
							e.clearFire();
							execution.executed = true;
						}
					}
				}
			}
		}

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel playerLevel = player.level();
			for (Execution execution : due) {
				if (!execution.targetsPlayer || !player.getGameProfile().name().equalsIgnoreCase(execution.target)) {
					continue;
				}

				if (execution.method == Method.BURNING) {
					fireExecution(playerLevel, player);
				} else if (execution.method == Method.LIGHTNING) {
					lightningExecution(playerLevel, player);
				} else if (execution.method == Method.EXPLOSION) {
					explosionExecution(playerLevel, player);
				} else if (execution.method == Method.DROWNING) {
					drowningExecution(playerLevel, player);
					execution.executed = true;
				} else if (execution.method == Method.CRUSH) {
					crushExecution(playerLevel, player);
					execution.executed = true;
				} else if (execution.method == Method.HEART_ATTACK) {
					heartAttackExecution(playerLevel, player);
				} else if (execution.method == Method.NUKE) {
					nukeExecution(playerLevel, player);
				} else {
					player.kill(playerLevel);
				}
				if (!player.isAlive()) {
					player.clearFire();
					execution.executed = true;
				}

			}
		}
	}

	public static void handleBookContent(MinecraftServer server, Stream<String> content) {
		// Each element is a whole page, which may hold several lines.
		content.forEach(page -> {
			for (String line : page.split("\\R")) {
				boolean targetsPlayer = false;
				Matcher matcher = MOB_ENTRY.matcher(line);
				if (!matcher.matches()) {
					matcher = PLAYER_ENTRY.matcher(line);
					if (!matcher.matches()) {
						continue;
					}
					targetsPlayer = true;
				}

				Method method = Method.matchDescriptions(matcher.group("method"));
				if (method == null) {
					continue;
				}

				String target = matcher.group("name").trim().replaceAll("\\s+", " ");
				int delay = getTicksFromDurationUnit(Integer.parseInt(matcher.group("delay")), matcher.group("unit"));

				long deadline = (long) server.getTickCount() + delay;
				executions.add(new Execution(target, method, (int) Math.min(deadline, Integer.MAX_VALUE), targetsPlayer));

			}
		});
	}

	public static void fireExecution(ServerLevel level, Entity entity) {
		if (!entity.isOnFire()) {
			level.sendParticles(ParticleTypes.FLAME, entity.position().x, entity.position().y + 1, entity.position().z, 5, .25, .25, .25, .02);
			entity.igniteForSeconds(5);
		}
		if (entity.fireImmune()) {
			entity.kill(level);
		}
	}

	public static void lightningExecution(ServerLevel level, Entity entity) {
		LightningBolt lightningBolt = new LightningBolt(EntityTypes.LIGHTNING_BOLT, level);

		lightningBolt.setPos(entity.position());
		level.addFreshEntity(lightningBolt);
	}

	public static void explosionExecution(ServerLevel level, Entity entity) {
		level.explode(null, entity.position().x, entity.position().y, entity.position().z, 4.f, Level.ExplosionInteraction.TNT);
	}

	public static void drowningExecution(ServerLevel level, Entity entity) {
		entity.teleportTo(entity.blockPosition().getX() + .5, entity.blockPosition().getY(), entity.blockPosition().getZ() + .5);
		entity.setDeltaMovement(Vec3.ZERO);
		entity.resetFallDistance();

		BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
		BlockState glass = Blocks.GLASS.defaultBlockState();
		BlockState water = Blocks.WATER.defaultBlockState();

		BlockPos base = entity.blockPosition();
		BlockPos min = base.offset(-1, -1, -1);
		BlockPos max = base.offset(1, 2, 1);

		// Obsidian shell, water interior: one pass over the whole box.
		for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
			boolean isShell = pos.getX() == min.getX() || pos.getX() == max.getX()
					|| pos.getY() == min.getY() || pos.getY() == max.getY()
					|| pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
			level.setBlockAndUpdate(pos, isShell ? obsidian : water);
		}

		// Windows at head height on all four walls.
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			level.setBlockAndUpdate(base.above().relative(direction), glass);
		}

		// If it can breathe underwater kill it normally
        LivingEntity livingEntity = entity.asLivingEntity();
        if (livingEntity != null && livingEntity.canBreatheUnderwater()) {
			entity.kill(level);
		}
	}

	public static void crushExecution(ServerLevel level, Entity entity) {
		entity.teleportTo(entity.blockPosition().getX() + .5, entity.blockPosition().getY(), entity.blockPosition().getZ() + .5);
		entity.setDeltaMovement(Vec3.ZERO);
		entity.resetFallDistance();

		BlockState floor = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState walls = Blocks.IRON_BARS.defaultBlockState();

		BlockPos base = entity.blockPosition();
		BlockPos baseMin = base.offset(-1, -1, -1);
		BlockPos baseMax = base.offset(1, -1, 1);

		for (BlockPos pos : BlockPos.betweenClosed(baseMin, baseMax)) {
			level.setBlockAndUpdate(pos, floor);
		}

		BlockPos wallMin = base.offset(-1, 0, -1);
		BlockPos wallMax = base.offset(1, 2, 1);

		for (BlockPos pos : BlockPos.betweenClosed(wallMin, wallMax)) {
			level.setBlockAndUpdate(pos, walls);
		}

		for (BlockPos pos : BlockPos.betweenClosed(base, base.offset(0, 50, 0))) {
			if (!level.isEmptyBlock(pos)) {
				level.removeBlock(pos, false);
			}
		}

		FallingBlockEntity anvil = FallingBlockEntity.fall(level, entity.blockPosition().above(48), Blocks.ANVIL.defaultBlockState());
		FallingBlockEntity anvil2 = FallingBlockEntity.fall(level, entity.blockPosition().above(50), Blocks.ANVIL.defaultBlockState());
		anvil.setHurtsEntities(4.f, 1000);
		anvil2.setHurtsEntities(4.f, 1000);
	}

	public static void heartAttackExecution(ServerLevel level, Entity entity) {
		DamageSource damageSource = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).get(DamageTypes.GENERIC_KILL).orElseThrow());
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, entity.position().x, entity.position().y + 1, entity.position().z, 5, .25, .25, .25, .02);
		entity.hurtServer(level, damageSource, 200.f);
	}

	public static void nukeExecution(ServerLevel level, Entity entity) {
		level.explode(null, entity.position().x, entity.position().y, entity.position().z, 25.f, Level.ExplosionInteraction.TNT);
	}

	public static int getTicksFromDurationUnit(int duration, String unit) {
		long ticksPerUnit;
		if ("m".equals(unit)) {
			ticksPerUnit = 20L * 60;
		} else if ("h".equals(unit)) {
			ticksPerUnit = 20L * 60 * 60;
		} else if ("d".equals(unit)) {
			ticksPerUnit = 20L * 60 * 60 * 24;
		} else if ("w".equals(unit)) {
			ticksPerUnit = 20L * 60 * 60 * 24 * 7;
		} else if ("y".equals(unit)) {
			ticksPerUnit = 20L * 60 * 60 * 24 * 365;
		} else {
			// defaults to seconds
			ticksPerUnit = 20L;
		}

		// Multiply as long so the product cannot wrap, then clamp back into int range.
		long ticks = (long) duration * ticksPerUnit;
		return (int) Math.min(ticks, Integer.MAX_VALUE);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
