package org.bensam.touristry.client.screen;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.bensam.touristry.ModBlocks;
import org.bensam.touristry.ModItems;
import org.bensam.touristry.client.screen.tabs.ItemPricingTab;
import org.bensam.touristry.client.screen.tabs.PantryTargetsTab;
import org.bensam.touristry.client.screen.tabs.StatusTab;
import org.bensam.touristry.client.screen.tabs.TargetsTab;
import org.bensam.touristry.menu.DiningExperienceMenu;

import java.util.List;

public class DiningExperienceScreen extends AbstractTabbedExperienceScreen<DiningExperienceMenu, DiningExperienceMenu.Tab> {
    private static final int BG_TEXTURE_WIDTH = 512;
    private static final int BG_SCREEN_WIDTH = 276;
    private static final int BG_SCREEN_HEIGHT = 166;
    private static final Component MENU_TAB_TITLE = Component.translatable("screen.touristry.tourist_block.tab.menu");
    private static final Component MENU_IMPORT_TOOLTIP = Component.translatable("screen.touristry.tourist_block.menu.import.tooltip");
    private static final Component PANTRY_TAB_TITLE = Component.translatable("screen.touristry.tourist_block.tab.food_storage");
    private static final Component PANTRY_TARGET_NAME_EDITBOX_LABEL = Component.translatable("screen.touristry.tourist_block.target.food_storage_name.label");
    private static final Component SEATING_TAB_TITLE = Component.translatable("screen.touristry.tourist_block.tab.seating");
    private static final Component SEATING_TARGET_NAME_EDITBOX_LABEL = Component.translatable("screen.touristry.tourist_block.target.seat_name.label");

    public DiningExperienceScreen(DiningExperienceMenu containerMenu, Inventory inventory, Component title) {
        super(containerMenu, inventory, title, List.of(
                new StatusTab<>(null, DiningExperienceMenu.Tab.STATUS, ModBlocks.DINING_EXPERIENCE.get().asItem()),
                new PantryTargetsTab<>(PANTRY_TAB_TITLE, DiningExperienceMenu.Tab.PANTRY, Blocks.CHEST.asItem(), true, PANTRY_TARGET_NAME_EDITBOX_LABEL, false),
                new ItemPricingTab<>(MENU_TAB_TITLE, DiningExperienceMenu.Tab.MENU, Items.EMERALD, MENU_IMPORT_TOOLTIP),
                new TargetsTab<>(SEATING_TAB_TITLE, DiningExperienceMenu.Tab.SEATING, ModBlocks.WOODEN_STOOL.get().asItem(), true, SEATING_TARGET_NAME_EDITBOX_LABEL, true)
        ));
        this.imageWidth = BG_SCREEN_WIDTH;
    }

    @Override
    protected int getBackgroundTextureWidth() {
        return BG_TEXTURE_WIDTH;
    }

    @Override
    public int getScreenWidth() {
        return BG_SCREEN_WIDTH;
    }

    @Override
    public int getScreenHeight() {
        return BG_SCREEN_HEIGHT;
    }
}
