package org.bensam.touristry;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import org.bensam.touristry.block.*;

import java.util.function.Function;
import java.util.function.Supplier;

public class ModBlocks {
    private ModBlocks() {}

    // Beacon and experience blocks
    private static TouristBeaconBlock touristBeacon;
    public static final Supplier<TouristBeaconBlock> TOURIST_BEACON = () -> touristBeacon;

    private static DiningExperienceBlock diningExperience;
    public static final Supplier<DiningExperienceBlock> DINING_EXPERIENCE = () -> diningExperience;

    private static LodgingExperienceBlock lodgingExperience;
    public static final Supplier<LodgingExperienceBlock> LODGING_EXPERIENCE = () -> lodgingExperience;

    private static ShoppingExperienceBlock shoppingExperience;
    public static final Supplier<ShoppingExperienceBlock> SHOPPING_EXPERIENCE = () -> shoppingExperience;

    private static SightseeingExperienceBlock sightseeingExperience;
    public static final Supplier<SightseeingExperienceBlock> SIGHTSEEING_EXPERIENCE = () -> sightseeingExperience;

    // Seats
    private static SeatBlock woodenStool;
    public static final Supplier<SeatBlock> WOODEN_STOOL = () -> woodenStool;

    // Shelving
    private static GondolaShelfBlock blackGondolaShelf;
    public static final Supplier<GondolaShelfBlock> BLACK_GONDOLA_SHELF = () -> blackGondolaShelf;

    private static GondolaShelfBlock whiteGondolaShelf;
    public static final Supplier<GondolaShelfBlock> WHITE_GONDOLA_SHELF = () -> whiteGondolaShelf;

    private static GondolaShelfBlock woodenGondolaShelf;
    public static final Supplier<GondolaShelfBlock> WOODEN_GONDOLA_SHELF = () -> woodenGondolaShelf;

    private static DisplayCaseBlock woodenDisplayCaseLeft;
    public static final Supplier<DisplayCaseBlock> WOODEN_DISPLAY_CASE_LEFT = () -> woodenDisplayCaseLeft;

    private static DisplayCaseBlock woodenDisplayCaseMiddle;
    public static final Supplier<DisplayCaseBlock> WOODEN_DISPLAY_CASE_MIDDLE = () -> woodenDisplayCaseMiddle;

    private static DisplayCaseBlock woodenDisplayCaseRight;
    public static final Supplier<DisplayCaseBlock> WOODEN_DISPLAY_CASE_RIGHT = () -> woodenDisplayCaseRight;


    public static void initialize() {
        // Register mod blocks.
        touristBeacon = register(
                "tourist_beacon",
                TouristBeaconBlock::new,
                BlockBehaviour.Properties.of()
                        .mapColor(MapColor.COLOR_PURPLE)
                        .instrument(NoteBlockInstrument.BASEDRUM)
                        .lightLevel(blockState -> blockState.getValue(TouristBeaconBlock.OPEN_FOR_BUSINESS) ? 12 : 0)
                        .requiresCorrectToolForDrops()
                        .sound(SoundType.STONE)
                        .strength(5.0F, 1200.0F) // destroy time, explosion resistance
        );

        diningExperience = register(
                "dining_experience",
                DiningExperienceBlock::new,
                BlockBehaviour.Properties.of()
                        .sound(SoundType.WOOD)
                        .strength(4.0F, 800.0F),
                true
        );

        lodgingExperience = register(
                "lodging_experience",
                LodgingExperienceBlock::new,
                BlockBehaviour.Properties.of()
                        .sound(SoundType.WOOD)
                        .strength(4.0F, 800.0F),
                true
        );

        shoppingExperience = register(
                "shopping_experience",
                ShoppingExperienceBlock::new,
                BlockBehaviour.Properties.of()
                        .sound(SoundType.WOOD)
                        .strength(3.0F, 800.0F),
                true
        );

        sightseeingExperience = register(
                "sightseeing_experience",
                SightseeingExperienceBlock::new,
                BlockBehaviour.Properties.of()
                        .sound(SoundType.WOOD)
                        .strength(4.0F, 800.0F),
                true
        );

        woodenStool = register(
                "wooden_stool",
                SeatBlock::new,
                BlockBehaviour.Properties.of()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.COLOR_MAGENTA)
                        .sound(SoundType.WOOD)
                        .strength(2.0F, 3.0F)
        );

        blackGondolaShelf = register(
                "black_gondola_shelf",
                GondolaShelfBlock::new,
                BlockBehaviour.Properties.of()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.COLOR_BLACK)
                        .sound(SoundType.WOOD)
                        .strength(3.0F, 4.0F)
        );

        whiteGondolaShelf = register(
                "white_gondola_shelf",
                GondolaShelfBlock::new,
                BlockBehaviour.Properties.of()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.TERRACOTTA_WHITE)
                        .sound(SoundType.WOOD)
                        .strength(3.0F, 4.0F)
        );

        woodenGondolaShelf = register(
                "wooden_gondola_shelf",
                GondolaShelfBlock::new,
                BlockBehaviour.Properties.of()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.COLOR_BROWN)
                        .sound(SoundType.WOOD)
                        .strength(3.0F, 4.0F)
        );

        woodenDisplayCaseLeft = register(
                "wooden_display_case_left",
                DisplayCaseBlock::new,
                BlockBehaviour.Properties.of()
                        .noOcclusion()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.COLOR_BROWN)
                        .sound(SoundType.WOOD)
                        .strength(4.0F, 4.0F)
        );

        woodenDisplayCaseMiddle = register(
                "wooden_display_case_middle",
                DisplayCaseBlock::new,
                BlockBehaviour.Properties.of()
                        .noOcclusion()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.COLOR_BROWN)
                        .sound(SoundType.WOOD)
                        .strength(4.0F, 4.0F)
        );

        woodenDisplayCaseRight = register(
                "wooden_display_case_right",
                DisplayCaseBlock::new,
                BlockBehaviour.Properties.of()
                        .noOcclusion()
                        .ignitedByLava()
                        .instrument(NoteBlockInstrument.BASS)
                        .mapColor(MapColor.COLOR_BROWN)
                        .sound(SoundType.WOOD)
                        .strength(4.0F, 4.0F)
        );
    }

    public static <T extends Block> T register(
            String name,
            Function<BlockBehaviour.Properties, T> blockFactory,
            BlockBehaviour.Properties settings
    ) {
        return register(name, blockFactory, settings, false);
    }

    public static <T extends Block> T register(
            String name,
            Function<BlockBehaviour.Properties, T> blockFactory,
            BlockBehaviour.Properties settings,
            boolean itemCarriesInventory
    ) {
        // Create the block key.
        ResourceKey<Block> blockKey = ResourceKey.create(
                Registries.BLOCK,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, name)
        );

        // Create the block instance.
        T block = blockFactory.apply(settings.setId(blockKey));

        // Create the block item key.
        ResourceKey<Item> blockItemKey = ResourceKey.create(
                Registries.ITEM,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, name)
        );

        // Configure the item properties.
        Item.Properties itemProperties = new Item.Properties()
                .setId(blockItemKey)
                .useBlockDescriptionPrefix();

        if (itemCarriesInventory) {
            itemProperties.component(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        }

        // Create the block item instance.
        BlockItem blockItem = new BlockItem(block, itemProperties);

        // Register the block item.
        Registry.register(BuiltInRegistries.ITEM, blockItemKey, blockItem);

        // Register the block.
        return Registry.register(BuiltInRegistries.BLOCK, blockKey, block);
    }
}
