package com.huskutils.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class HuskUtilsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(TargetScanner::tick);

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath("huskutils", "player_indicator"), new PlayerIndicatorHud());
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath("huskutils", "mob_indicator"), new MobIndicatorHud());
		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, SwingRangeCrosshair::new);

		LevelRenderEvents.END_EXTRACTION.register(TrajectoryRenderer::draw);
		LevelRenderEvents.END_EXTRACTION.register(TrajectoryRenderer::drawArrows);

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("huskutils", "main"));
		ContainerOutlines.toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.huskutils.container_outlines", InputConstants.KEY_O, category));

		RememberedContainers.forgetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.huskutils.forget_container",
				InputConstants.UNKNOWN.getValue(), category));

		ClientTickEvents.END_CLIENT_TICK.register(ContainerOutlines::tick);
		ClientTickEvents.END_CLIENT_TICK.register(RememberedContainers::tick);
		UseBlockCallback.EVENT.register(RememberedContainers::onUseBlock);
		UseEntityCallback.EVENT.register(RememberedContainers::onUseEntity);
		ScreenEvents.AFTER_INIT.register(RememberedContainers::onScreenOpened);
		UseBlockCallback.EVENT.register(CustomContainers::onUseBlock);
		UseEntityCallback.EVENT.register(CustomContainers::onUseEntity);
		ScreenEvents.AFTER_INIT.register(CustomContainers::onScreenOpened);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
			RememberedContainers.load(mc);
			CustomContainers.load(mc);
			LootMap.load(mc);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			RememberedContainers.unload();
			CustomContainers.unload();
			LootMap.unload();
		});
		LevelRenderEvents.END_EXTRACTION.register(ContainerOutlines::draw);
	}
}
