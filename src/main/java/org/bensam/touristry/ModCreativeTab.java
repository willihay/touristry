package org.bensam.touristry;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

import java.util.function.Supplier;

public final class ModCreativeTab {
    private ModCreativeTab() {}

    public static final ResourceKey<CreativeModeTab> CUSTOM_CREATIVE_TAB_KEY =
            ResourceKey.create(
                    BuiltInRegistries.CREATIVE_MODE_TAB.key(),
                    Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "creative_tab")
            );

    private static CreativeModeTab tabInternal;
    public static final Supplier<CreativeModeTab> CUSTOM_CREATIVE_TAB = () -> tabInternal;

    public static void initialize() {
        // Build the custom creative tab.
        tabInternal = FabricItemGroup.builder()
                .icon(() -> new ItemStack(ModBlocks.TOURIST_BEACON.get().asItem()))
                .title(Component.translatable("itemGroup.touristry"))
                .displayItems((params, output) -> {
                    output.accept(ModBlocks.TOURIST_BEACON.get().asItem());
                    output.accept(ModBlocks.DINING_EXPERIENCE.get().asItem());
                    output.accept(ModBlocks.LODGING_EXPERIENCE.get().asItem());
                    output.accept(ModBlocks.SHOPPING_EXPERIENCE.get().asItem());
                    output.accept(ModBlocks.SIGHTSEEING_EXPERIENCE.get().asItem());
                    output.accept(ModItems.KEY_BLANK.get());
                    output.accept(ModBlocks.WOODEN_STOOL.get().asItem());
                    output.accept(ModBlocks.BLACK_GONDOLA_SHELF.get().asItem());
                    output.accept(ModBlocks.WHITE_GONDOLA_SHELF.get().asItem());
                    output.accept(ModBlocks.WOODEN_GONDOLA_SHELF.get().asItem());
                    output.accept(ModBlocks.WOODEN_DISPLAY_CASE_LEFT.get());
                    output.accept(ModBlocks.WOODEN_DISPLAY_CASE_MIDDLE.get());
                    output.accept(ModBlocks.WOODEN_DISPLAY_CASE_RIGHT.get().asItem());
                    output.accept(ModItems.TOURIST_CAMERA.get());
                    output.accept(ModItems.TOURIST_CAMERA_INSTAMATIC.get());
                    output.accept(ModItems.TOURIST_PHONE.get());
                })
                .build();

        // Register the custom creative tab.
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, CUSTOM_CREATIVE_TAB_KEY, tabInternal);
    }
}
