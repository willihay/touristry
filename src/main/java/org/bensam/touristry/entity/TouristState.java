package org.bensam.touristry.entity;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import org.bensam.touristry.tourism.TouristLocation;

import java.util.Locale;

// When adding new states, be sure to update the following:
// - TouristMind::getStateForLogging
// - TouristMind::getStateTargetName
public enum TouristState implements StringRepresentable {
    IDLE(false, false, TouristLocation.WORLD, TouristLocation.WORLD),
    DESPAWNING(false, false, TouristLocation.WORLD, TouristLocation.WORLD),
    EXPERIENCING_TARGET(false, true, TouristLocation.EXPERIENCE, TouristLocation.EXPERIENCE),
    LOOKING_AROUND(false, false, TouristLocation.WORLD, TouristLocation.WORLD),
    TRAVELING_TO_BEACON(true, false, TouristLocation.WORLD, TouristLocation.BEACON),
    TRAVELING_TO_EXPERIENCE(false, true, TouristLocation.BEACON, TouristLocation.EXPERIENCE),
    TRAVELING_TO_EXPERIENCE_TARGET(false, true, TouristLocation.EXPERIENCE, TouristLocation.EXPERIENCE),
    WANDERING_NEARBY(false, false, TouristLocation.WORLD, TouristLocation.WORLD),
    WANDERING_WORLD(false, false, TouristLocation.WORLD, TouristLocation.WORLD),
    FINISHED(false, false, TouristLocation.WORLD, TouristLocation.WORLD);

    public static final Codec<TouristState> CODEC = StringRepresentable.fromEnum(TouristState::values);

    private final boolean requiresBeaconPos;
    private final boolean requiresExperiencePos;
    private final TouristLocation touristLocation;
    private final TouristLocation reviewTarget;

    TouristState(boolean requiresBeaconPos, boolean requiresExperiencePos, TouristLocation touristLocation, TouristLocation reviewTarget) {
        this.requiresBeaconPos = requiresBeaconPos;
        this.requiresExperiencePos = requiresExperiencePos;
        this.touristLocation = touristLocation;
        this.reviewTarget = reviewTarget;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean isAtExperience() {
        return this.touristLocation == TouristLocation.EXPERIENCE;
    }

    public boolean isAtTarget() {
        return this == EXPERIENCING_TARGET;
    }

    public boolean isAtTouristLocation() {
        return this.touristLocation != TouristLocation.WORLD;
    }

    public boolean isLookingAround() {
        return this == LOOKING_AROUND;
    }

    public boolean isTraveling() {
        return this == TRAVELING_TO_BEACON || this == TRAVELING_TO_EXPERIENCE || this == TRAVELING_TO_EXPERIENCE_TARGET;
    }

    public boolean isWandering() {
        return this == WANDERING_WORLD || this == WANDERING_NEARBY;
    }

    public boolean requiresBeaconPos() {
        return this.requiresBeaconPos;
    }

    public boolean requiresExperiencePos() {
        return this.requiresExperiencePos;
    }

    public TouristLocation reviewTarget() {
        return this.reviewTarget;
    }

    public TouristLocation touristLocation() {
        return this.touristLocation;
    }
}
