package org.bensam.touristry;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.bensam.touristry.block.entity.*;

import java.util.function.Supplier;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    private static BlockEntityType<TouristBeaconBlockEntity> touristBeacon;
    public static final Supplier<BlockEntityType<TouristBeaconBlockEntity>> TOURIST_BEACON = () -> touristBeacon;

    private static BlockEntityType<DiningExperienceBlockEntity> diningExperience;
    public static final Supplier<BlockEntityType<DiningExperienceBlockEntity>> DINING_EXPERIENCE = () -> diningExperience;

    private static BlockEntityType<LodgingExperienceBlockEntity> lodgingExperience;
    public static final Supplier<BlockEntityType<LodgingExperienceBlockEntity>> LODGING_EXPERIENCE = () -> lodgingExperience;

    private static BlockEntityType<ShoppingExperienceBlockEntity> shoppingExperience;
    public static final Supplier<BlockEntityType<ShoppingExperienceBlockEntity>> SHOPPING_EXPERIENCE = () -> shoppingExperience;

    private static BlockEntityType<SightseeingExperienceBlockEntity> sightseeingExperience;
    public static final Supplier<BlockEntityType<SightseeingExperienceBlockEntity>> SIGHTSEEING_EXPERIENCE = () -> sightseeingExperience;

    private static BlockEntityType<DisplayShelfBlockEntity> displayShelf;
    public static final Supplier<BlockEntityType<DisplayShelfBlockEntity>> DISPLAY_SHELF = () -> displayShelf;

    public static void initialize() {
        touristBeacon = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "tourist_beacon"),
                FabricBlockEntityTypeBuilder.create(
                        TouristBeaconBlockEntity::new,
                        ModBlocks.TOURIST_BEACON.get()
                ).build()
        );

        diningExperience = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "dining_experience"),
                FabricBlockEntityTypeBuilder.create(
                        DiningExperienceBlockEntity::new,
                        ModBlocks.DINING_EXPERIENCE.get()
                ).build()
        );

        lodgingExperience = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "lodging_experience"),
                FabricBlockEntityTypeBuilder.create(
                        LodgingExperienceBlockEntity::new,
                        ModBlocks.LODGING_EXPERIENCE.get()
                ).build()
        );

        shoppingExperience = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "shopping_experience"),
                FabricBlockEntityTypeBuilder.create(
                        ShoppingExperienceBlockEntity::new,
                        ModBlocks.SHOPPING_EXPERIENCE.get()
                ).build()
        );

        sightseeingExperience = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "sightseeing_experience"),
                FabricBlockEntityTypeBuilder.create(
                        SightseeingExperienceBlockEntity::new,
                        ModBlocks.SIGHTSEEING_EXPERIENCE.get()
                ).build()
        );

        displayShelf = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, "display_shelf"),
                FabricBlockEntityTypeBuilder.create(
                        DisplayShelfBlockEntity::new,
                        ModBlocks.BLACK_GONDOLA_SHELF.get(),
                        ModBlocks.WHITE_GONDOLA_SHELF.get(),
                        ModBlocks.WOODEN_GONDOLA_SHELF.get(),
                        ModBlocks.WOODEN_DISPLAY_CASE_LEFT.get(),
                        ModBlocks.WOODEN_DISPLAY_CASE_MIDDLE.get(),
                        ModBlocks.WOODEN_DISPLAY_CASE_RIGHT.get()
                ).build()
        );
    }
}
