package org.bensam.touristry.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import org.bensam.touristry.ModBlockEntities;
import org.bensam.touristry.ModBlocks;
import org.bensam.touristry.ModEntities;
import org.bensam.touristry.ModMenus;
import org.bensam.touristry.client.config.ModClientConfigManager;
import org.bensam.touristry.client.network.ConfigClientPackets;
import org.bensam.touristry.client.network.ExperienceClientPackets;
import org.bensam.touristry.client.render.ExperienceTargetOverlayRenderer;
import org.bensam.touristry.client.render.blockentity.DisplayShelfRenderer;
import org.bensam.touristry.client.render.entity.SeatRenderer;
import org.bensam.touristry.client.render.entity.TouristRenderer;
import org.bensam.touristry.client.screen.*;
import org.bensam.touristry.config.ConfigBridgeForClient;

public class TouristryClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// Initialize client config manager.
		ModClientConfigManager.initialize();

		// Initialize bridge that provides access to both synced server config and client config in client-side logic in src/main.
		ConfigBridgeForClient.initialize(
				//someItem -> someItem.getBalanceConfig(SyncedServerConfig.get()), // not in use at this time
				() -> ModClientConfigManager.getConfig().verboseTooltips()
		);

		// Register model layers.
		ModModelLayers.initialize();

		// Register network packet receivers.
		ConfigClientPackets.registerClientReceivers();
		ExperienceClientPackets.registerClientReceivers();

		// Register screens.
		MenuScreens.register(ModMenus.TOURIST_BEACON_MENU.get(), TouristBeaconScreen::new);
		MenuScreens.register(ModMenus.DINING_EXPERIENCE_MENU.get(), DiningExperienceScreen::new);
		MenuScreens.register(ModMenus.LODGING_EXPERIENCE_MENU.get(), LodgingExperienceScreen::new);
		MenuScreens.register(ModMenus.SHOPPING_EXPERIENCE_MENU.get(), ShoppingExperienceScreen::new);
		MenuScreens.register(ModMenus.SIGHTSEEING_EXPERIENCE_MENU.get(), SightseeingExperienceScreen::new);

		// Register renderers.
        BlockEntityRenderers.register(ModBlockEntities.DISPLAY_SHELF.get(), DisplayShelfRenderer::new);
		EntityRenderers.register(ModEntities.SEAT.get(), SeatRenderer::new);
		EntityRenderers.register(ModEntities.TOURIST.get(), TouristRenderer::new);
		ExperienceTargetOverlayRenderer.initialize();

        // Register render layers.
        // Use non-default render layers to support transparent pixels
        BlockRenderLayerMap.putBlock(ModBlocks.WOODEN_STOOL.get(), ChunkSectionLayer.CUTOUT);
        BlockRenderLayerMap.putBlock(ModBlocks.WOODEN_DISPLAY_CASE_LEFT.get(), ChunkSectionLayer.CUTOUT);
        BlockRenderLayerMap.putBlock(ModBlocks.WOODEN_DISPLAY_CASE_MIDDLE.get(), ChunkSectionLayer.CUTOUT);
        BlockRenderLayerMap.putBlock(ModBlocks.WOODEN_DISPLAY_CASE_RIGHT.get(), ChunkSectionLayer.CUTOUT);
	}
}