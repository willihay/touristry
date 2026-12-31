package org.bensam.touristry.entity;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import org.bensam.touristry.tourism.TouristLocation;
import org.bensam.touristry.tourism.TouristReview;

import java.util.Locale;

// When adding new states, be sure to update the following:
// - TouristMind::getStateForLogging
// - TouristMind::getStateTargetName
public enum TouristState implements StringRepresentable {
    IDLE(false, false, TouristLocation.WORLD, TouristReview.ReviewLocation.NONE),
    DESPAWNING(false, false, TouristLocation.WORLD, TouristReview.ReviewLocation.NONE),
    EXPERIENCING_TARGET(false, true, TouristLocation.EXPERIENCE, TouristReview.ReviewLocation.EXPERIENCE),
    LOOKING_AROUND(false, false, TouristLocation.BEACON, TouristReview.ReviewLocation.NEAREST),
    TRAVELING_TO_BEACON(true, false, TouristLocation.WORLD, TouristReview.ReviewLocation.BEACON),
    TRAVELING_TO_EXPERIENCE(false, true, TouristLocation.BEACON, TouristReview.ReviewLocation.EXPERIENCE),
    TRAVELING_TO_EXPERIENCE_TARGET(false, true, TouristLocation.EXPERIENCE, TouristReview.ReviewLocation.EXPERIENCE),
    WANDERING_NEARBY(false, false, TouristLocation.BEACON, TouristReview.ReviewLocation.NEAREST),
    WANDERING_WORLD(false, false, TouristLocation.WORLD, TouristReview.ReviewLocation.NEAREST),
    FINISHED(false, false, TouristLocation.WORLD, TouristReview.ReviewLocation.NONE);

    public static final Codec<TouristState> CODEC = StringRepresentable.fromEnum(TouristState::values);

    private final boolean requiresBeaconPos;
    private final boolean requiresExperiencePos;
    private final TouristLocation touristLocation;
    private final TouristReview.ReviewLocation reviewTarget;

    TouristState(boolean requiresBeaconPos, boolean requiresExperiencePos, TouristLocation touristLocation, TouristReview.ReviewLocation reviewTarget) {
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

    public TouristReview.ReviewLocation reviewTarget() {
        return this.reviewTarget;
    }

    public TouristLocation touristLocation() {
        return this.touristLocation;
    }
}
