package com.huskutils.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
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
	}
}
