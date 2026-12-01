package org.bensam.touristry;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.bensam.touristry.entity.SeatEntity;
import org.bensam.touristry.entity.TouristEntity;

import java.util.function.Supplier;

public final class ModEntities {
    private static EntityType<SeatEntity> seatEntity;
    public static final Supplier<EntityType<SeatEntity>> SEAT = () -> seatEntity;

    private static EntityType<TouristEntity> touristEntity;
    public static final Supplier<EntityType<TouristEntity>> TOURIST = () -> touristEntity;

    private ModEntities() {}

    public static void initialize() {
        seatEntity = register(
                "seat",
                EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                        .sized(0.01F, 0.01F)
                        .clientTrackingRange(1)
        );

        touristEntity = register(
                "tourist",
                EntityType.Builder.<TouristEntity>of(TouristEntity::new, MobCategory.CREATURE)
                        .sized(0.6F, 1.95F)
                        .eyeHeight(1.62F)
                        .clientTrackingRange(10)
        );
        FabricDefaultAttributeRegistry.register(touristEntity, TouristEntity.createTouristAttributes());
    }

    public static <T extends Entity> EntityType<T> register(
            String name,
            EntityType.Builder<T> builder
    ) {
        ResourceKey<EntityType<?>> entityKey = ResourceKey.create(
                Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(Touristry.MOD_ID, name)
        );

        return Registry.register(
                BuiltInRegistries.ENTITY_TYPE,
                entityKey,
                builder.build(entityKey)
        );
    }
}
