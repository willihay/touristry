package org.bensam.touristry.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.bensam.touristry.block.entity.AbstractExperienceBlockEntity;
import org.bensam.touristry.block.entity.LodgingExperienceBlockEntity;
import org.bensam.touristry.block.entity.TouristBeaconBlockEntity;
import org.bensam.touristry.config.ModServerConfigManager;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.tourism.*;
import org.bensam.touristry.tourism.experience.ExperienceTarget;
import org.bensam.touristry.tourism.experience.ExperienceVisit;
import org.bensam.touristry.tourism.experience.TouristExperience;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

public final class TouristMind {
    //region Constants
    private static final float BUDGET_MIN_EMERALDS = 4.0F;
    private static final float BUDGET_MAX_EMERALDS = 1000.0F;
    private static final double BUDGET_MEAN_EMERALDS = 12.0F;
    private static final double BUDGET_STD_DEV_EMERALDS = 2.0D;
    private static final int CHECK_MOOD_INTERVAL_TICKS = 250;
    private static final double MIN_MOOD = -3.0;
    private static final double MAX_MOOD = 4.0;
    private static final int MIN_ACTIVITY_INTERVAL_TICKS = 200;
    private static final int MAX_ACTIVITY_INTERVAL_TICKS = 2000;
    private static final long MIN_TICKS_BEFORE_MAP_TOGGLE = 20;
    private static final int MIN_WAIT_AT_BEACON_AFTER_ARRIVAL_TICKS = 40;
    private static final int MAX_WAIT_AT_BEACON_AFTER_ARRIVAL_TICKS = 80;
    private static final int MAX_WAVE_COUNT = 3;
    private static final int MIN_WAVE_AT_ENTITY_INTERVAL_TICKS = 20 * 30; // 30 game seconds
    //endregion

    //region Fields
    // Tourist entity-related
    private final TouristEntity tourist;
    private TouristState state;
    private float dailyBudgetEmeralds; // does not include budget for overnight accommodations, which is handled separately
    private int dayNumberOfVisit;
    private int eveningActivityStartTimeTicks;
    private int goodExperiencesToday;
    private List<TouristItemInterest> interests = new ArrayList<>();
    private boolean isHungry;
    private boolean wantsToStayOvernight;
    private long lastMapToggleTicks; // (not persisted)
    private double mood;
    private int nextMoodCheckTicks; // (not persisted)
    private float remainingBudgetEmeralds;
    private boolean reportedHurtEnRoute;
    private boolean reportedHurtOnPremises;
    private int sleepTimeTicks;
    private int waitTicks;
    private int wakeTimeTicks;
    private final Map<UUID, WaveRecord> waveMemory = new HashMap<>(); // (not persisted)

    // Beacon-related
    private BlockPos beaconPos;
    private Set<UUID> visitedBeaconUUIDs = new HashSet<>(); // set of beacons already visited during this trip

    // Experience-related
    private BlockPos experienceBlockPos; // position of the current experience block
    private List<UUID> availableExperienceUUIDs = new ArrayList<>(); // experiences at current beacon (cached on arrival)
    private UUID overnightExperienceUUID;
    private Set<UUID> visitedExperienceUUIDs = new HashSet<>(); // experiences already visited today
    private int ticksAtCurrentExperience;
    private boolean hasPreparedToLeaveEarly; // (not persisted)

    // Experience target-related
    private BlockPos targetPos; // position of the specific target within an experience (only for TRAVELING_TO_EXPERIENCE_TARGET)
    private ExperienceVisit currentExperienceVisit;
    private ExperienceTarget currentExperienceTarget; // (not persisted)
    private final List<Goal> injectedExperienceGoals = new ArrayList<>(); // (not persisted)
    private int ticksAtCurrentTarget;
    private boolean isReadyToEatAtRestaurant; // (not persisted)
    //endregion

    private record WaveRecord(int count, int lastWaveTick) {}

    public TouristMind(TouristEntity tourist) {
        this.tourist = tourist;
        this.beaconPos = null;
        this.dailyBudgetEmeralds = this.generateDailyBudget();
        this.dayNumberOfVisit = 1;
        this.experienceBlockPos = null;
        this.mood = this.generateRandomStartingMood();
        this.nextMoodCheckTicks = this.random().nextInt(CHECK_MOOD_INTERVAL_TICKS);
        this.remainingBudgetEmeralds = this.dailyBudgetEmeralds;
        this.state = TouristState.IDLE;
        this.targetPos = null;
        this.decideOvernightInterest();
        this.generatePersonalInterests();
    }

    public static void logActivity(Verbosity verbosityLevel, String message, Object... args) {
        TouristEntity.logActivity(verbosityLevel, "[TouristMind] " + message, args);
    }

    //region Initialization Methods
    private void decideOvernightInterest() {
        this.eveningActivityStartTimeTicks = 12000 + this.random().nextInt(1000);
        this.sleepTimeTicks = this.eveningActivityStartTimeTicks;
        this.wakeTimeTicks = Mth.clamp((int) Math.round(2000 + this.random().nextGaussian() * 300), 1000, 4000);
        this.wantsToStayOvernight = this.random().nextFloat() < (0.2F + (1.0F / (2.0F * this.dayNumberOfVisit)));
    }

    private float generateDailyBudget() {
        double budget = BUDGET_MEAN_EMERALDS + (this.random().nextGaussian() * BUDGET_STD_DEV_EMERALDS);
        return Math.clamp(Math.round(budget), BUDGET_MIN_EMERALDS, BUDGET_MAX_EMERALDS);
    }

    private void generatePersonalInterests() {
        for (TouristItemInterest interest : TouristItemInterest.values()) {
            if (this.random().nextFloat() < interest.probabilityOfInterest()) {
                this.interests.add(interest);
                if (interest == TouristItemInterest.EPIC_ITEMS) {
                    this.dailyBudgetEmeralds += 100;
                } else if (interest == TouristItemInterest.RARE_ITEMS) {
                    this.dailyBudgetEmeralds += 25;
                }
            }
        }

        if (this.interests.isEmpty()) {
            this.interests.add(TouristItemInterest.GENERAL);
        }
    }

    private double generateRandomStartingMood() {
        return 1.0 + this.random().nextDouble();
    }

    public void postInitialize() {
        TourismManager.recordTouristBudget(this.dailyBudgetEmeralds);
    }

    /**
     * Called after entity and mind data have been fully loaded.
     * Reconstructs runtime state that cannot be serialized (e.g., Goals).
     *
     * <p>CRITICAL: Must be called from TouristEntity.readAdditionalSaveData()
     * after mind.readAdditionalSaveData() completes.</p>
     */
    public void onEntityLoaded(ServerLevel serverLevel) {
       if (this.state.isAtTarget()) {
           this.reconstructExperienceGoals(serverLevel);
       }
    }

    private void reconstructExperienceGoals(ServerLevel serverLevel) {
        if (this.currentExperienceVisit == null) {
            // Inconsistent state - should not be EXPERIENCING_TARGET with no current visit.
            logActivity(Verbosity.GAMEPLAY_WARNINGS,
                    "Load warning: State for {} is EXPERIENCING_TARGET but current experience visit is null",
                    this.tourist.getName().getString()
            );
            this.planNextMove(serverLevel);
            return;
        }

        if (this.currentExperienceTarget == null) {
            // Inconsistent state - should have a target.
            logActivity(Verbosity.GAMEPLAY_WARNINGS,
                    "Load warning: State for {} is EXPERIENCING_TARGET but current experience target is null",
                    this.tourist.getName().getString()
            );
            this.chooseExperienceTarget(serverLevel);
            return;
        }

        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
        if (experience == null) {
            // Experience was unloaded / removed - exit gracefully.
            logActivity(Verbosity.GAMEPLAY_WARNINGS,
                    "Load warning: Experience {} for {} no longer exists",
                    this.currentExperienceVisit.experienceUUID(),
                    this.tourist.getName().getString()
            );
            this.exitCurrentExperience(serverLevel, VisitResult.UNFAVORABLE, false, null);
            return;
        }

        // Recreate and inject the goal for the current target.
        Goal experienceGoal = experience.createGoalForTarget(
                this.tourist,
                serverLevel,
                this.currentExperienceTarget,
                this.currentExperienceVisit.targetsCompleted(),
                this.currentExperienceVisit.totalTargets()
        );

        if (experienceGoal != null) {
            this.injectExperienceGoal(experienceGoal);
            logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    "Load: Reconstructed {} for {}",
                    experienceGoal.getClass().getSimpleName(),
                    this.tourist.getName().getString()
            );
        }
    }
    //endregion

    //region Persistence Methods
    public void addAdditionalSaveData(ValueOutput valueOutput) {
        valueOutput.store("State", TouristState.CODEC, this.state);

        if (!this.availableExperienceUUIDs.isEmpty()) {
            valueOutput.store("AvailableExperiences", UUIDUtil.CODEC.listOf(), this.availableExperienceUUIDs);
        }

        if (this.overnightExperienceUUID != null) {
            valueOutput.store("OvernightExperience", UUIDUtil.CODEC, this.overnightExperienceUUID);
        }

        // Serialize visited beacons as a list.
        if (!this.visitedBeaconUUIDs.isEmpty()) {
            valueOutput.store("VisitedBeacons", UUIDUtil.CODEC.listOf(), List.copyOf(this.visitedBeaconUUIDs));
        }

        // Serialize visited experiences as a list.
        if (!this.visitedExperienceUUIDs.isEmpty()) {
            valueOutput.store("VisitedExperiences", UUIDUtil.CODEC.listOf(), List.copyOf(this.visitedExperienceUUIDs));
        }

        if (!this.interests.isEmpty()) {
            valueOutput.store("Interests", TouristItemInterest.CODEC.listOf(), List.copyOf(this.interests));
        }

        if (this.currentExperienceVisit != null) {
            valueOutput.store("CurrentExperienceVisit", ExperienceVisit.CODEC, this.currentExperienceVisit);
        }

        if (this.beaconPos != null) {
            valueOutput.store("BeaconPos", BlockPos.CODEC, this.beaconPos);
        }
        if (this.experienceBlockPos != null) {
            valueOutput.store("ExperienceBlockPos", BlockPos.CODEC, this.experienceBlockPos);
        }
        if (this.targetPos != null) {
            valueOutput.store("TargetPos", BlockPos.CODEC, this.targetPos);
        }

        valueOutput.putBoolean("ReportedHurtEnRoute", this.reportedHurtEnRoute);
        valueOutput.putBoolean("ReportedHurtOnPremises", this.reportedHurtOnPremises);
        valueOutput.putDouble("Mood", this.mood);
        valueOutput.putInt("GoodExperiencesToday", this.goodExperiencesToday);
        valueOutput.putInt("EveningActivityStartTime", this.eveningActivityStartTimeTicks);
        valueOutput.putBoolean("IsHungry", this.isHungry);
        valueOutput.putBoolean("WantsToStayOvernight", this.wantsToStayOvernight);
        valueOutput.putInt("TicksAtCurrentExperience", this.ticksAtCurrentExperience);
        valueOutput.putInt("TicksAtCurrentTarget", this.ticksAtCurrentTarget);
        valueOutput.putInt("WaitTicks", this.waitTicks);
        valueOutput.putFloat("DailyBudget", this.dailyBudgetEmeralds);
        valueOutput.putFloat("RemainingBudget", this.remainingBudgetEmeralds);
        valueOutput.putInt("DayNumberOfVisit", this.dayNumberOfVisit);
        valueOutput.putInt("SleepTime", this.sleepTimeTicks);
        valueOutput.putInt("WakeTime", this.wakeTimeTicks);
    }

    public void readAdditionalSaveData(ValueInput valueInput) {
        this.beaconPos = valueInput.read("BeaconPos", BlockPos.CODEC).orElse(null);
        this.state = valueInput.read("State", TouristState.CODEC).orElse(TouristState.WANDERING_WORLD);

        this.availableExperienceUUIDs = new ArrayList<>(
                valueInput.read("AvailableExperiences", UUIDUtil.CODEC.listOf()).orElse(List.of())
        );

        this.overnightExperienceUUID = valueInput.read("OvernightExperience", UUIDUtil.CODEC).orElse(null);

        this.visitedBeaconUUIDs = new HashSet<>(
                valueInput.read("VisitedBeacons", UUIDUtil.CODEC.listOf()).orElse(List.of())
        );

        this.visitedExperienceUUIDs = new HashSet<>(
                valueInput.read("VisitedExperiences", UUIDUtil.CODEC.listOf()).orElse(List.of())
        );

        // Back compat support - deserialize first visit in experience tracker.
        // TODO: Remove before publishing.
        List<ExperienceVisit> trackerList = valueInput.read("ExperienceTargetTracker", ExperienceVisit.CODEC.listOf())
                .orElse(List.of());
        this.currentExperienceVisit = trackerList.isEmpty() ? null : trackerList.getFirst();

        List<TouristItemInterest> interests = new ArrayList<>(
                valueInput.read("Interests", TouristItemInterest.CODEC.listOf()).orElse(List.of())
        );
        if (!interests.isEmpty()) {
            this.interests = List.copyOf(interests);
        }

        this.currentExperienceVisit = valueInput.read("CurrentExperienceVisit", ExperienceVisit.CODEC).orElse(null);
        this.experienceBlockPos = valueInput.read("ExperienceBlockPos", BlockPos.CODEC).orElse(null);
        this.targetPos = valueInput.read("TargetPos", BlockPos.CODEC).orElse(null);
        this.reportedHurtEnRoute = valueInput.getBooleanOr("ReportedHurtEnRoute", false);
        this.reportedHurtOnPremises = valueInput.getBooleanOr("ReportedHurtOnPremises", false);
        this.mood = valueInput.getDoubleOr("Mood", this.mood);
        this.tourist.setUnhappyCounter(this.mood < 0 ? 1 : 0);
        this.goodExperiencesToday = valueInput.getIntOr("GoodExperiencesToday", 0);
        this.eveningActivityStartTimeTicks = valueInput.getIntOr("EveningActivityStartTime", this.eveningActivityStartTimeTicks);
        this.isHungry = valueInput.getBooleanOr("IsHungry", false);
        this.wantsToStayOvernight = valueInput.getBooleanOr("WantsToStayOvernight", false);
        this.ticksAtCurrentExperience = valueInput.getIntOr("TicksAtCurrentExperience", 0);
        this.ticksAtCurrentTarget = valueInput.getIntOr("TicksAtCurrentTarget", 0);
        this.waitTicks = valueInput.getIntOr("WaitTicks", 0);
        this.dailyBudgetEmeralds = valueInput.getFloatOr("DailyBudgetEmeralds", this.dailyBudgetEmeralds);
        this.remainingBudgetEmeralds = valueInput.getFloatOr("RemainingBudgetEmeralds", this.remainingBudgetEmeralds);
        this.dayNumberOfVisit = valueInput.getIntOr("DayNumberOfVisit", this.dayNumberOfVisit);
        this.sleepTimeTicks = valueInput.getIntOr("SleepTime", this.eveningActivityStartTimeTicks);
        this.wakeTimeTicks = valueInput.getIntOr("WakeTime", this.wakeTimeTicks);

        // Reconstruct currentExperienceTarget from currentExperienceVisit.
        if (this.currentExperienceVisit != null) {
            List<ExperienceTarget> remaining = this.currentExperienceVisit.remainingTargets();
            if (!remaining.isEmpty()) {
                this.currentExperienceTarget = remaining.getFirst();
            }
        }

        // Run post-initialization steps.
        this.postInitialize();
    }
    //endregion

    //region Tick Methods
    public void tick(ServerLevel serverLevel) {
        if (this.state == TouristState.FINISHED) {
            return;
        }

        if (this.state == TouristState.IDLE) {
            this.tickIdle(serverLevel); // used primarily for debugging and planning purposes
        }

        if (this.tourist.isSleeping()) {
            if (this.isTimeToWake()) {
                this.tourist.stopSleeping();
            }
        } else {
            // Evening activity transition check
            if (this.isTimeForEveningActivity()) {
                if (this.state.isAtExperience() && !this.isAtOvernightLodging()) {
                    if (!this.hasPreparedToLeaveEarly) {
                        this.updateExperienceVisitResult(VisitResult.GOOD);
                        this.prepareToLeaveExperienceEarly();
                    }
                } else if (!this.state.isLookingAround() && (!this.wantsToStayOvernight || this.isMidnightOrLater())) {
                    this.transitionTo(TouristState.DESPAWNING);
                    return;
                }
            }

            // Mood check
            if (this.isTimeToCheckMood() && this.nextMoodCheckTicks <= 0) {
                if (this.isInMoodToDespawn()) {
                    if (this.state.isAtExperience()) {
                        if (!this.hasPreparedToLeaveEarly) {
                            this.prepareToLeaveExperienceEarly();
                        }
                    } else {
                        this.recordBadMood(serverLevel);
                        this.transitionTo(TouristState.DESPAWNING);
                        return;
                    }
                } else {
                    this.nextMoodCheckTicks = CHECK_MOOD_INTERVAL_TICKS;
                }
            } else {
                this.nextMoodCheckTicks--;
            }
        }

        // State-specific tick handlers
        if (this.state.isAtExperience()) {
            this.ticksAtCurrentExperience++;
        }

        switch (this.state) {
            case EXPERIENCING_TARGET -> this.tickExperiencingTarget(serverLevel);

            case LOOKING_AROUND, WANDERING_NEARBY -> {
                if (this.waitTicks <= 0 && this.tourist.hasNeutralPose()) {
                    this.tourist.clearHeldItem();
                    this.planNextMove(serverLevel);
                } else {
                    this.waitTicks--;
                    if (this.random().nextFloat() < 0.05f) {
                        this.toggleHeldMapWhileWaiting(serverLevel);
                    }
                }
            }

            case WANDERING_WORLD -> {
                if ((this.waitTicks <= 0 || this.isTimeForEveningActivity()) && this.tourist.hasNeutralPose()) {
                    this.tourist.clearHeldItem();
                    this.planNextMove(serverLevel);
                } else {
                    this.waitTicks--;
                }
            }

            // Other states don't need per-tick updates.
            default -> {}
        }
    }

    // Perform checks while the target Goal created by the experience runs until it considers the visit complete.
    private void tickExperiencingTarget(ServerLevel serverLevel) {
        if (this.currentExperienceVisit == null) {
            this.planNextMove(serverLevel);
            return;
        }

        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());

        if (experience == null) {
            this.exitCurrentExperience(serverLevel, VisitResult.UNFAVORABLE, false, null);
            return;
        }

        if (!this.tourist.isSleeping() && !this.hasPreparedToLeaveEarly) {
            if (!experience.isOpenForBusiness()) {
                if (!this.currentExperienceVisit.hasReviewed()) {
                    this.updateMood(VisitResult.CLOSED_EARLY);
                    this.recordExperience(serverLevel, new TouristReview(
                            this.state.reviewTarget(),
                            VisitResult.CLOSED_EARLY,
                            true,
                            true,
                            Component.literal("is leaving experience that closed early at"),
                            true,
                            true
                    ));
                    this.updateExperienceVisitReviewed();
                }
                this.prepareToLeaveExperienceEarly();
            }
        }

        this.ticksAtCurrentTarget++;
    }

    private void tickIdle(ServerLevel serverLevel) {
        // add test code here
    }
    //endregion

    //region State Transition Methods
    private void transitionTo(TouristState newState) {
        if (!(this.tourist.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        // Validate prerequisites before transition.
        TouristBeaconBlockEntity beaconBlockEntity = null;
        if (newState.requiresBeaconPos()) {
            if (this.beaconPos != null) {
                beaconBlockEntity = TourismManager.getBeaconBlockEntity(serverLevel, this.beaconPos);
            }

            if (beaconBlockEntity == null) {
                beaconBlockEntity = TourismManager.findClosestBeaconEntity(this.tourist.blockPosition());
                if (beaconBlockEntity != null) {
                    this.beaconPos = beaconBlockEntity.getBlockPos();
                    logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                            "{} set new beacon position to {}",
                            this.tourist.getName().getString(),
                            this.beaconPos.toShortString()
                    );
                } else {
                    logActivity(Verbosity.GAMEPLAY_WARNINGS,
                            "{} cannot transition to {} - no beacon available",
                            this.tourist.getName().getString(),
                            newState
                    );
                    this.transitionTo(TouristState.WANDERING_WORLD); // fallback
                    return;
                }
            }
        }

        TouristExperience experience = null;
        if (newState.requiresExperiencePos()) {
            if (this.experienceBlockPos != null) {
                experience = TourismManager.getTouristExperienceByPos(this.experienceBlockPos);
            }

            if (experience == null) {
                logActivity(Verbosity.GAMEPLAY_WARNINGS,
                        "{} cannot transition to {} - experience block not available",
                        this.tourist.getName().getString(),
                        newState
                );
                this.planNextMove(serverLevel); // fallback
                return;
            }
        }

        if (newState == TouristState.TRAVELING_TO_EXPERIENCE_TARGET ||
                newState == TouristState.EXPERIENCING_TARGET
        ) {
            if (this.targetPos == null) {
                logActivity(Verbosity.GAMEPLAY_WARNINGS,
                        "{} cannot transition to {} - target BlockPos not set",
                        this.tourist.getName().getString(),
                        newState
                );
                this.removeCurrentTarget(false);
                this.chooseExperienceTarget(serverLevel); // fallback
                return;
            }
        }

        String stateForLogging = this.getStateForLogging(newState);
        if (this.state == newState) {
            logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    "{} re-entering state {}",
                    this.tourist.getName().getString(),
                    stateForLogging
            );
        } else {
            logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    "{} transitioning state to {}",
                    this.tourist.getName().getString(),
                    stateForLogging
            );
        }

        this.state = newState;

        // Call state transition handlers, if applicable.
        switch (newState) {
            case DESPAWNING -> this.onDespawn(serverLevel);
            case LOOKING_AROUND -> this.beginLookingAround();
            case TRAVELING_TO_BEACON -> this.beginTravelingToBeacon();
            case TRAVELING_TO_EXPERIENCE -> this.beginTravelingToExperienceBlock();
            case WANDERING_NEARBY -> this.beginWanderingNearby();
            case WANDERING_WORLD -> this.beginWanderingWorld();
            default -> { /* not applicable or post-transition handled by tick() handler */ }
        }
    }

    public void arriveAtDestination(ServerLevel serverLevel) {
        if (!this.state.isTraveling()) {
            return;
        }

        // Stop navigation and clear held item.
        this.tourist.stopNavigation();
        this.tourist.clearHeldItem();

        // Call the appropriate arrival helper.
        switch (this.state) {
            case TRAVELING_TO_BEACON -> this.arriveAtBeacon(serverLevel);

            case TRAVELING_TO_EXPERIENCE -> this.arriveAtExperience(serverLevel);

            case TRAVELING_TO_EXPERIENCE_TARGET -> this.arriveAtExperienceTarget(serverLevel);
        }
    }

    private void arriveAtBeacon(ServerLevel serverLevel) {
        TouristBeaconBlockEntity beaconBlockEntity = TourismManager.getBeaconBlockEntity(tourist.level(), this.beaconPos);
        if (beaconBlockEntity == null) {
            // No beacon found at beaconPos!
            this.updateMood(VisitResult.LOST);
            Component experienceMessage = Component.literal("did not find a beacon at");
            this.recordExperience(serverLevel, new TouristReview(
                    this.state.reviewTarget(),
                    VisitResult.LOST,
                    true,
                    true,
                    experienceMessage,
                    true,
                    true));

            // Plan a different activity.
            this.planNextMove(serverLevel);
            return;
        }

        if (!beaconBlockEntity.isOpenForBusiness()) {
            this.updateMood(VisitResult.CLOSED_EARLY);
            Component experienceMessage = Component.literal("found beacon closed at");
            this.recordExperience(serverLevel, new TouristReview(
                    this.state.reviewTarget(),
                    VisitResult.CLOSED_EARLY,
                    true,
                    true,
                    experienceMessage,
                    true,
                    true));

            // Plan a different activity.
            this.planNextMove(serverLevel);
            return;
        }

        this.updateMood(VisitResult.ARRIVED);
        Component experienceMessage = Component.literal("arrived at");
        this.recordExperience(serverLevel, new TouristReview(
                this.state.reviewTarget(),
                VisitResult.ARRIVED,
                true,
                false,
                experienceMessage,
                true,
                true));

        // Begin short pause before choosing activity.
        this.waitTicks = this.random().nextIntBetweenInclusive(MIN_WAIT_AT_BEACON_AFTER_ARRIVAL_TICKS, MAX_WAIT_AT_BEACON_AFTER_ARRIVAL_TICKS);
        this.transitionTo(TouristState.LOOKING_AROUND);
    }

    private void arriveAtExperience(ServerLevel serverLevel) {
        TouristExperience experience = TourismManager.getTouristExperienceByPos(this.experienceBlockPos);
        if (experience == null) {
            this.planNextMove(serverLevel);
            return;
        }

        // Reset experience-specific tracking.
        this.ticksAtCurrentExperience = 0;

        // Mark as visited.
        this.visitedExperienceUUIDs.add(experience.getUUID());

        // Check if the experience is open for business.
        if (!experience.isOpenForBusiness()) {
            this.updateMood(VisitResult.CLOSED_EARLY);
            this.recordExperience(serverLevel, new TouristReview(
                    this.state.reviewTarget(),
                    VisitResult.CLOSED_EARLY,
                    true,
                    true,
                    Component.literal("found experience closed at"),
                    true,
                    true
            ));
            this.planNextMove(serverLevel);
            return;
        }

        // Pay entry fee, if applicable.
        ItemStack entryFee = experience.getEntryFee();
        if (!entryFee.isEmpty()) {
            float feeValue = (int) TouristEconomy.getEmeraldEquivalent(entryFee);
            // TODO Use TouristEconomy to determine if entry fee is reasonable.
            if (feeValue > this.remainingBudgetEmeralds && this.remainingBudgetEmeralds >= 1.0F) {
                this.updateMood(VisitResult.UNAFFORDABLE);
                this.recordExperience(serverLevel, new TouristReview(
                        this.state.reviewTarget(),
                        VisitResult.UNAFFORDABLE,
                        true,
                        false,
                        Component.literal("found experience too expensive at"),
                        true,
                        true
                ));
                this.planNextMove(serverLevel);
                return;
            }

            if (experience.tryDepositPayment(entryFee)) {
                this.spendBudget(feeValue);
            } else {
                // Payment failed. Assume that we cannot enter this experience.
                this.updateMood(VisitResult.PAYMENT_FAILED);
                this.recordExperience(serverLevel, new TouristReview(
                        this.state.reviewTarget(),
                        VisitResult.PAYMENT_FAILED,
                        true,
                        true,
                        Component.literal("could not pay entry fee for"),
                        true,
                        true
                ));
                this.planNextMove(serverLevel);
                return;
            }
        }

        // Get experience targets.
        List<ExperienceTarget> targets = experience.getTargetsForVisit(this.tourist, serverLevel);

        if (targets.isEmpty()) {
            // Experience has no targets. Just wander here briefly.
            if (this.isTimeForEveningActivity()) {
                this.waitTicks = this.random().nextIntBetweenInclusive(20, 100); // in the evening, override with shorter wander time for urgency
            }
            this.transitionTo(TouristState.WANDERING_NEARBY);
            return;
        }

        // Call experience lifecycle method.
        experience.onTouristArrival(this.tourist, serverLevel);

        // Create an ExperienceVisit for tracking this visit.
        this.currentExperienceVisit = new ExperienceVisit(
                experience.getUUID(),
                this.generateAllowanceForExperience(experience),
                new ArrayList<>(targets),
                0,
                targets.size(),
                VisitResult.ARRIVED,
                false
        );

        // Record arrival.
        this.updateMood(VisitResult.ARRIVED);
        this.recordExperience(serverLevel, new TouristReview(
                this.state.reviewTarget(),
                VisitResult.ARRIVED,
                true,
                false,
                Component.literal("arrived at"),
                true,
                true));

        this.chooseExperienceTarget(serverLevel);
    }

    private void arriveAtExperienceTarget(ServerLevel serverLevel) {
        if (this.currentExperienceVisit == null || this.currentExperienceTarget == null) {
            this.chooseExperienceTarget(serverLevel);
            return;
        }

        // Reset tick counter for this target.
        this.ticksAtCurrentTarget = 0;

        // Now inject experience-specific goals.
        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());

        if (experience == null) {
            this.exitCurrentExperience(serverLevel, VisitResult.UNFAVORABLE, false, null);
            return;
        }

        Goal experienceGoal = experience.createGoalForTarget(
                this.tourist,
                serverLevel,
                this.currentExperienceTarget,
                this.currentExperienceVisit.targetsCompleted(),
                this.currentExperienceVisit.totalTargets()
        );

        if (experienceGoal != null) {
            this.injectExperienceGoal(experienceGoal);
            logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    "{} injected experience goal {}",
                    this.tourist.getName().getString(),
                    experienceGoal.getClass().getSimpleName()
            );
        }

        this.transitionTo(TouristState.EXPERIENCING_TARGET);
    }

    private void beginLookingAround() {
        this.lastMapToggleTicks = this.tourist.level().getDayTime();
    }

    private void beginTravelingToBeacon() {
        this.clearBeaconSession();
    }

    private void beginTravelingToExperienceBlock() {
        this.tourist.giveItemToHold(new ItemStack(Items.MAP));
    }

    private void beginWanderingNearby() {
        this.tourist.clearHeldItem();
        this.lastMapToggleTicks = this.tourist.level().getDayTime();
        if (this.waitTicks <= 0) {
            this.waitTicks = this.random().nextIntBetweenInclusive(MIN_ACTIVITY_INTERVAL_TICKS, MAX_ACTIVITY_INTERVAL_TICKS) / 2;
        }
        logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                "{} wandering in the vicinity for {} ticks",
                this.tourist.getName().getString(),
                this.waitTicks
        );
    }

    private void beginWanderingWorld() {
        this.beaconPos = null;
        this.clearBeaconSession();
        this.tourist.clearHeldItem();
        this.waitTicks = this.random().nextIntBetweenInclusive(MIN_ACTIVITY_INTERVAL_TICKS, MAX_ACTIVITY_INTERVAL_TICKS);
        logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                "{} wandering world for {} ticks",
                this.tourist.getName().getString(),
                this.waitTicks
        );
    }

    private @Nullable TouristBeaconBlockEntity chooseClosestBeaconEntityInRange() {
        TouristBeaconBlockEntity beaconBlockEntity = TourismManager.findClosestBeaconEntity(this.tourist.blockPosition());
        if (beaconBlockEntity != null) {
            double radiusSq = ModServerConfigManager.getConfig().tourismManagerConfig().getMaxDistanceToExperienceSquared();
            if (this.tourist.blockPosition().distSqr(beaconBlockEntity.getBlockPos()) <= radiusSq) {
                this.beaconPos = beaconBlockEntity.getBlockPos();
            }
        }
        return beaconBlockEntity;
    }

    private void chooseActivity(ServerLevel serverLevel) {

    }

    private void chooseExperience(ServerLevel serverLevel) {
        this.clearExperienceSession();

        if (this.wantsToStayOvernight && this.isTimeForEveningActivity()) {
            this.chooseOvernightLodging(serverLevel);
            return;
        }

        this.availableExperienceUUIDs = TourismManager.getTouristExperiencesNearPos(serverLevel, this.tourist.blockPosition(), true)
                .stream()
                .filter(TouristExperience::isOpenForBusiness)
                .filter(experience -> !experience.isLodgingExperience())
                .map(TouristExperience::getUUID)
                .collect(Collectors.toCollection(ArrayList::new));

        this.availableExperienceUUIDs.removeAll(this.visitedExperienceUUIDs);

        if (this.availableExperienceUUIDs.isEmpty()) {
            this.chooseActivity(serverLevel);
            return;
        }

        // Choose an experience randomly, but tend to prefer one that's close.
        int n = this.availableExperienceUUIDs.size();
        double r = this.random().nextDouble();
        UUID experienceUUID = this.availableExperienceUUIDs.get((int) (r * r * n));
        TouristExperience experience = TourismManager.getTouristExperienceById(experienceUUID);

        // Safeguard against null, but this should never happen.
        if (experience == null) {
            this.chooseActivity(serverLevel);
            return;
        }
        this.experienceBlockPos = experience.getBlockPos().immutable();
        this.transitionTo(TouristState.TRAVELING_TO_EXPERIENCE);
    }

    private void chooseExperienceTarget(ServerLevel serverLevel) {
        if (this.currentExperienceVisit == null) {
            // Error state - no current experience.
            this.planNextMove(serverLevel);
            return;
        }

        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
        if (experience == null) {
            // Experience unloaded - exit gracefully.
            this.exitCurrentExperience(serverLevel, VisitResult.UNFAVORABLE, false, null);
            return;
        }

        List<ExperienceTarget> remainingTargets = this.currentExperienceVisit.remainingTargets();
        if (remainingTargets.isEmpty()) {
            // All targets attempted - exit experience.
            VisitResult result = this.currentExperienceVisit.result();
            if (result == VisitResult.ARRIVED) {
                result = experience.getVisitResult(this.currentExperienceVisit);
            }
            this.exitCurrentExperience(serverLevel, result, true, null);
            return;
        }

        // Begin navigation to the target.
        this.currentExperienceTarget = remainingTargets.getFirst();
        this.targetPos = this.currentExperienceTarget.pos().immutable();
        this.transitionTo(TouristState.TRAVELING_TO_EXPERIENCE_TARGET);
    }

    private void chooseOvernightLodging(ServerLevel serverLevel) {
        List<TouristExperience> candidates = TourismManager.getTouristExperiencesNearPos(serverLevel, this.tourist.blockPosition(), false)
                .stream()
                .filter(TouristExperience::isOpenForBusiness)
                .filter(TouristExperience::hasAvailableBeds)
                .toList();

        if (candidates.isEmpty()) {
            this.transitionTo(TouristState.DESPAWNING);
            return;
        }

        TouristExperience lodging = candidates.get(this.random().nextInt(candidates.size()));
        this.overnightExperienceUUID = lodging.getUUID();
        this.experienceBlockPos = lodging.getBlockPos().immutable();
        this.transitionTo(TouristState.TRAVELING_TO_EXPERIENCE);
    }

    private void exitCurrentExperience(ServerLevel serverLevel, VisitResult result, boolean completed, @Nullable Component customMessage) {
        if (this.currentExperienceVisit == null) {
            this.planNextMove(serverLevel);
            return;
        }

        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());

        if (experience != null) {
            // Call experience lifecycle method.
            experience.onTouristDeparture(this.tourist, serverLevel, completed);

            if (!this.currentExperienceVisit.hasReviewed()) {
                // Record experience for tourist.
                this.updateMood(result);
                this.recordExperience(serverLevel, new TouristReview(
                        this.state.reviewTarget(),
                        result,
                        true,
                        false,
                        customMessage != null ? customMessage : Component.literal("is exiting experience"),
                        true,
                        true
                ));
            }
        }

        // Clear experience-specific goals.
        this.clearInjectedGoals();

        // Reset tracking.
        this.clearExperienceSession();
        this.planNextMove(serverLevel);
    }

    public void finishTargetGoal(ServerLevel serverLevel) {
        // Remove experience-specific goals.
        this.clearInjectedGoals();

        // Mark target as complete.
        this.removeCurrentTarget(true);

        // Choose next activity (or exit if experience is complete).
        this.chooseExperienceTarget(serverLevel);
    }

    private void forceDepartCurrentExperience(ServerLevel serverLevel) {
        if (this.currentExperienceVisit != null) {
            TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
            if (experience != null) {
                experience.onTouristDeparture(this.tourist, serverLevel, false);
            }
            this.currentExperienceVisit = null;
        }
    }

    public void onDeath(ServerLevel serverLevel) {
        this.clearInjectedGoals();
        this.forceDepartCurrentExperience(serverLevel);
        this.transitionTo(TouristState.FINISHED);
    }

    private void onDespawn(ServerLevel serverLevel) {
        if (this.tourist.isSleeping()) {
            this.tourist.stopSleeping();
        }
        this.cancelOvernightReservation();
        this.tourist.onDespawn(serverLevel);
        this.transitionTo(TouristState.FINISHED);
    }

    public void onForcedDespawn(ServerLevel serverLevel) {
        this.clearInjectedGoals();
        this.forceDepartCurrentExperience(serverLevel);
        this.transitionTo(TouristState.DESPAWNING);
    }

    public void onLost() {
        if (!this.state.isTraveling()) {
            return;
        }

        this.tourist.stopNavigation();

        if (!(this.tourist.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        if (this.state == TouristState.TRAVELING_TO_EXPERIENCE_TARGET) {
            this.updateMood(VisitResult.LOST);
            if (this.currentExperienceVisit == null || this.currentExperienceTarget == null) {
                Component experienceMessage = Component.literal("got lost traveling in");
                this.exitCurrentExperience(serverLevel, VisitResult.LOST, false, experienceMessage);
                return;
            }

            // Let the experience update the current visit upon tourist lost.
            ExperienceTarget target = this.currentExperienceTarget;
            TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
            if (experience != null) {
                String lostMessage = "got lost traveling to target " + target.getDisplayName(serverLevel).getString() + " at " + experience.getDisplayName().getString();
                logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                        "{} {}",
                        this.tourist.getName().getString(),
                        lostMessage
                );
                this.currentExperienceVisit = experience.onLostTravelingToTarget(this.currentExperienceVisit);
                this.chooseExperienceTarget(serverLevel);
            } else {
                // If the experience is not loaded, then default to exiting the current experience.
                Component lostMessage = Component.literal("got lost traveling to target ")
                        .append(target.getDisplayName(serverLevel))
                        .append(" at");
                this.exitCurrentExperience(serverLevel, VisitResult.LOST, false, lostMessage);
            }
        } else {
            this.updateMood(VisitResult.LOST);
            this.recordExperience(serverLevel, new TouristReview(
                    this.state.reviewTarget(),
                    VisitResult.LOST,
                    true,
                    true,
                    Component.literal("got lost traveling to"),
                    true,
                    true
            ));

            if (this.state == TouristState.TRAVELING_TO_EXPERIENCE) {
                TouristExperience experience = TourismManager.getTouristExperienceByPos(this.experienceBlockPos);
                if (experience != null) {
                    this.visitedExperienceUUIDs.add(experience.getUUID());
                }
            }

            this.planNextMove(serverLevel);
        }
    }

    public void onSpawn(@Nullable TouristBeaconBlockEntity beaconBlockEntity, @Nullable AbstractExperienceBlockEntity experienceBlockEntity) {
        this.postInitialize();

        // Set initial beacon spawn point, if applicable.
        if (beaconBlockEntity != null) {
            this.beaconPos = beaconBlockEntity.getBlockPos().immutable();
            this.visitedBeaconUUIDs.add(beaconBlockEntity.getUUID());
        }

        // Set initial experience and start traveling there, if applicable.
        if (experienceBlockEntity != null) {
            this.experienceBlockPos = experienceBlockEntity.getBlockPos().immutable();
            if (experienceBlockEntity.isLodgingExperience()) {
                this.overnightExperienceUUID = experienceBlockEntity.getUUID();
            }
            this.transitionTo(TouristState.TRAVELING_TO_EXPERIENCE);
            return;
        }

        // Begin a short look-around.
        this.waitTicks = this.random().nextIntBetweenInclusive(20, 40);
        this.transitionTo(TouristState.LOOKING_AROUND);
    }

    public void onStopSleeping(ServerLevel serverLevel) {
        if (this.state == TouristState.DESPAWNING) {
            return; // if a tourist is despawning while sleeping, it must be a forced despawn; just return from here
        }

        int tickTimeOfDay = (int) (serverLevel.getDayTime() % 24000L);
        boolean needsToCheckOut = this.isAtOvernightLodging() && this.state.isAtTarget();

        if (Math.abs(tickTimeOfDay - this.wakeTimeTicks) <= 200 && !this.reportedHurtOnPremises) {
            this.startNewDay(true);
            Component experienceMessage = Component.literal("woke up in a good mood at");
            this.recordExperience(serverLevel, new TouristReview(
                    this.state.reviewTarget(),
                    VisitResult.GOOD,
                    true,
                    false,
                    experienceMessage,
                    true,
                    true));
        } else {
            this.startNewDay(false);
            Component experienceMessage = Component.literal("woke up abruptly at");
            this.recordExperience(serverLevel, new TouristReview(
                    this.state.reviewTarget(),
                    VisitResult.UNFAVORABLE,
                    true,
                    false,
                    experienceMessage,
                    true,
                    true));
            this.updateExperienceVisitReviewed(); // this is a terminal review result
        }

        if (!needsToCheckOut) {
            this.planNextMove(serverLevel);
        }
    }

    private void planNextMove(ServerLevel serverLevel) {
        // Choose an experience or other local activity, or just wander the world for a while.

        List<TouristBeaconBlockEntity> closestBeacons;
        double maxTravelDistanceToNextBeaconSq = ModServerConfigManager.getConfig().touristEntityConfig().getMaxTravelDistanceToNextBeaconSquared();
        closestBeacons = TourismManager.getTouristBeaconsByDistance(
                serverLevel,
                this.tourist.blockPosition(),
                beaconBlockEntity ->
                        !this.visitedBeaconUUIDs.contains(beaconBlockEntity.getUUID())
                                && beaconBlockEntity.isOpenForBusiness()
                                && this.tourist.blockPosition().distSqr(beaconBlockEntity.getBlockPos()) <= maxTravelDistanceToNextBeaconSq
        );

        if (!closestBeacons.isEmpty()) {
            TouristBeaconBlockEntity beaconBlockEntity = closestBeacons.get(this.random().nextInt(closestBeacons.size()));
            this.prepareForJourney(beaconBlockEntity);
            return;
        }

        this.transitionTo(TouristState.WANDERING_WORLD);
    }

    public void prepareForJourney(@NonNull BlockEntity blockEntity) {
        if (blockEntity instanceof TouristBeaconBlockEntity beaconBlockEntity) {
            this.clearBeaconSession();
            this.beaconPos = beaconBlockEntity.getBlockPos().immutable();
            this.visitedBeaconUUIDs.add(beaconBlockEntity.getUUID());
            this.chooseExperience((ServerLevel) this.tourist.level());
        } else if (blockEntity instanceof AbstractExperienceBlockEntity experienceBlockEntity) {
            this.beaconPos = null;
            this.experienceBlockPos = experienceBlockEntity.getBlockPos().immutable();
            if (experienceBlockEntity.isLodgingExperience()) {
                this.overnightExperienceUUID = experienceBlockEntity.getUUID();
            }
            this.transitionTo(TouristState.TRAVELING_TO_EXPERIENCE);
        }
    }

    public void prepareForJourney(@NonNull TouristBeaconBlockEntity beaconBlockEntity, @NonNull AbstractExperienceBlockEntity experienceBlockEntity) {
        this.clearBeaconSession();
        this.beaconPos = beaconBlockEntity.getBlockPos().immutable();
        this.visitedBeaconUUIDs.add(beaconBlockEntity.getUUID());

        this.experienceBlockPos = experienceBlockEntity.getBlockPos().immutable();
        if (experienceBlockEntity.isLodgingExperience()) {
            this.overnightExperienceUUID = experienceBlockEntity.getUUID();
        }

        this.transitionTo(TouristState.TRAVELING_TO_EXPERIENCE);
    }

    private void prepareToLeaveExperienceEarly() {
        this.hasPreparedToLeaveEarly = true;

        if (this.currentExperienceVisit == null) {
            return;
        }

        // Update current visit.
        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
        if (experience == null) {
            return; // no experience -> no update
        }
        this.currentExperienceVisit = experience.prepareToLeaveEarly(this.currentExperienceVisit);
    }

    private void removeCurrentTarget(boolean markCompleted) {
        if (this.currentExperienceVisit == null) {
            return;
        }

        // Update current visit.
        List<ExperienceTarget> remainingTargets = new ArrayList<>(this.currentExperienceVisit.remainingTargets());
        if (!remainingTargets.isEmpty()) {
            remainingTargets.removeFirst(); // remove target
        }

        this.currentExperienceVisit = new ExperienceVisit(
                this.currentExperienceVisit.experienceUUID(),
                this.currentExperienceVisit.budgetRemaining(),
                remainingTargets,
                markCompleted ? this.currentExperienceVisit.targetsCompleted() + 1 : this.currentExperienceVisit.targetsCompleted(),
                this.currentExperienceVisit.totalTargets(),
                this.currentExperienceVisit.result(),
                this.currentExperienceVisit.hasReviewed()
        );
    }
    //endregion

    //region Helper Methods
    public boolean avoidWater() {
        return this.state == TouristState.WANDERING_NEARBY;
    }

    private void cancelOvernightReservation() {
        if (this.overnightExperienceUUID != null) {
            TouristExperience experience = TourismManager.getTouristExperienceById(this.overnightExperienceUUID);
            if (experience instanceof LodgingExperienceBlockEntity lodging) {
                lodging.cancelReservation(this.tourist);
                this.overnightExperienceUUID = null;
            }
        }
    }

    public boolean canEatNow() {
        return !this.tourist.isUsingCamera()
                && !this.tourist.isWaving();
    }

    private void clearBeaconSession() {
        this.resetBeaconJourneyStats();
        this.availableExperienceUUIDs.clear();
        this.clearExperienceSession();
    }

    private void clearExperienceSession() {
        this.currentExperienceVisit = null;
        this.currentExperienceTarget = null;
        this.hasPreparedToLeaveEarly = false;
        this.experienceBlockPos = null;
        this.targetPos = null;
    }

    private void clearInjectedGoals() {
        for (Goal goal : this.injectedExperienceGoals) {
            this.tourist.removeExperienceGoal(goal);
        }
        this.injectedExperienceGoals.clear();
    }

    // Prerequisite: entry fee for current experience has already been paid.
    private float generateAllowanceForExperience(TouristExperience experience) {
        if (!experience.canSpendBudgetHere()) {
            return 0;
        }

        float remainingBudget = this.remainingBudgetEmeralds;
        if (remainingBudget <= 1.0F) {
            return remainingBudget;
        }

        int remainingPlacesToSpendBudget = 0;

        for (UUID availableExperienceUUID : this.availableExperienceUUIDs) {
            TouristExperience availableExperience = TourismManager.getTouristExperienceById(availableExperienceUUID);
            if (availableExperience != null &&
                    availableExperience.canSpendBudgetHere() &&
                    TouristEconomy.getEmeraldEquivalent(availableExperience.getEntryFee()) < remainingBudget
            ) {
                remainingPlacesToSpendBudget++;
            }
        }

        if (remainingPlacesToSpendBudget <= 1) {
            // The current experience is the only place remaining in the list of available experiences. They can spend it all here!
            return remainingBudget;
        }

        // Determine the number of experiences at the moment where the tourist wants to spend their remaining daily budget.
        // This number will usually be less than the total number of remaining experiences, centered around half of them,
        // resulting in a larger allowance for the current experience than simply dividing their budget by the number of remaining experiences.
        double medianPlacesToSpendBudget = remainingPlacesToSpendBudget / 2.0D;
        int placesTouristWantsToSpendBudget = (int) Math.clamp(medianPlacesToSpendBudget + (this.random().nextGaussian() * 2.0D), 1, remainingPlacesToSpendBudget);
        return remainingBudget / placesTouristWantsToSpendBudget;
    }

    public @Nullable BlockPos getBeaconPos() {
        return this.beaconPos;
    }

    public @Nullable BlockPos getExperiencePos() {
        return this.experienceBlockPos;
    }

    public @Nullable ExperienceVisit getExperienceVisit() {
        return this.currentExperienceVisit;
    }

    public List<TouristItemInterest> getInterests() {
        return List.copyOf(this.interests);
    }

    public int getLeaveTimeTicks() {
        return this.eveningActivityStartTimeTicks;
    }

    public String getLocationNameOrPos() {
        TouristLocation currentLocation = this.state.touristLocation();
        switch (currentLocation) {
            case BEACON -> {
                return TourismManager.getTouristBlockNameOrPos(this.tourist.level(), currentLocation, this.beaconPos).getString();
            }

            case EXPERIENCE -> {
                return TourismManager.getTouristBlockNameOrPos(this.tourist.level(), currentLocation, this.experienceBlockPos).getString();
            }

            default -> {
                return "";
            }
        }
    }

    public int getMaxDistanceAwayFromTarget() {
        if (this.state == TouristState.TRAVELING_TO_EXPERIENCE_TARGET && this.currentExperienceVisit != null) {
            TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
            if (experience != null) {
                return experience.getMaxApproachDistanceToTarget();
            }
        }
        return TouristExperience.DEFAULT_MAX_TARGET_APPROACH_DISTANCE;
    }

    public @Nullable BlockPos getMoveToTargetPos(boolean returnIdealNavPos) {
        if (this.state == TouristState.TRAVELING_TO_BEACON) {
            if (this.beaconPos != null) {
                if (returnIdealNavPos) {
                    return this.beaconPos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(this.random()));
                } else {
                    return this.beaconPos;
                }
            }
        } else if (this.state == TouristState.TRAVELING_TO_EXPERIENCE) {
            if (this.experienceBlockPos != null) {
                if (returnIdealNavPos) {
                    TouristExperience experience = TourismManager.getTouristExperienceByPos(this.experienceBlockPos);
                    if (experience == null) {
                        return null;
                    }
                    return this.experienceBlockPos.relative(experience.getApproachFromDirection());
                } else {
                    return this.experienceBlockPos;
                }
            }
        } else if (this.state == TouristState.TRAVELING_TO_EXPERIENCE_TARGET) {
            if (this.targetPos != null) {
                if (returnIdealNavPos) {
                    if (this.currentExperienceVisit != null && this.currentExperienceTarget != null) {
                        TouristExperience experience = TourismManager.getTouristExperienceById(this.currentExperienceVisit.experienceUUID());
                        if (experience == null) {
                            return null;
                        }
                        return this.targetPos.relative(this.currentExperienceTarget.approachFrom(), experience.getIdealApproachDistanceToTarget());
                    }
                } else {
                    return this.targetPos;
                }
            }
        }

        return null;
    }

    public int getSleepTimeTicks() {
        return this.sleepTimeTicks;
    }

    public TouristState getState() {
        return this.state;
    }

    public String getStateForLogging() {
        return this.getStateForLogging(this.state);
    }

    public String getStateForLogging(TouristState state) {
        String stateName = this.tourist.isSleeping() ? "SLEEPING while " + state.toString() : state.toString();
        String targetName = this.getStateTargetName(state);
        if (targetName.isEmpty()) {
            targetName = "(unknown)";
        }

        String logMessageSuffix = switch (state) {
            case TRAVELING_TO_BEACON, TRAVELING_TO_EXPERIENCE, TRAVELING_TO_EXPERIENCE_TARGET,
                 WANDERING_NEARBY, EXPERIENCING_TARGET -> " " + targetName;
            default -> "";
        };

        return stateName + logMessageSuffix;
    }

    public String getStateTargetName() {
        return this.getStateTargetName(this.state);
    }

    public String getStateTargetName(TouristState state) {
        switch (state) {
            case TRAVELING_TO_BEACON -> {
                TouristBeaconBlockEntity beaconBlockEntity = TourismManager.getBeaconBlockEntity(this.tourist.level(), this.beaconPos);
                if (beaconBlockEntity != null) {
                    return beaconBlockEntity.getPlainTextName();
                } else {
                    return "";
                }
            }
            case TRAVELING_TO_EXPERIENCE, WANDERING_NEARBY -> {
                TouristExperience experience = TourismManager.getTouristExperienceByPos(this.experienceBlockPos);
                if (experience != null) {
                    return experience.getDisplayName().getString();
                } else {
                    return "";
                }
            }
            case TRAVELING_TO_EXPERIENCE_TARGET, EXPERIENCING_TARGET -> {
                if (this.targetPos == null) {
                    return "";
                }
                String targetName;
                if (this.currentExperienceTarget != null && this.tourist.level() instanceof ServerLevel serverLevel) {
                    targetName = this.currentExperienceTarget.getDisplayName(serverLevel).getString() + " at " + this.targetPos.toShortString();
                } else {
                    targetName = this.targetPos.toShortString();
                }
                TouristExperience experience = TourismManager.getTouristExperienceByPos(this.experienceBlockPos);
                if (experience != null) {
                    return targetName + " from " + experience.getDisplayName().getString();
                } else {
                    return targetName;
                }
            }
            default -> { return ""; }
        }
    }

    public int getTicksAtCurrentTarget() {
        return this.ticksAtCurrentTarget;
    }

    public int getVisitDayNumber() {
        return this.dayNumberOfVisit;
    }

    public int getWakeTimeTicks() {
        return this.wakeTimeTicks;
    }

    public boolean hasReportedHurtEnRoute() {
        return this.reportedHurtEnRoute;
    }

    public boolean hasReportedHurtOnPremises() {
        return this.reportedHurtOnPremises;
    }

    private void injectExperienceGoal(Goal goal) {
        this.tourist.addExperienceGoal(goal);
        this.injectedExperienceGoals.add(goal);
    }

    public boolean isAtOvernightLodging() {
        if (this.currentExperienceVisit != null) {
            return this.currentExperienceVisit.experienceUUID().equals(this.overnightExperienceUUID);
        }
        return false;
    }

    public boolean isReadyToEatAtRestaurant() {
        return this.isReadyToEatAtRestaurant;
    }

    public boolean isHungry() {
        return this.isHungry;
    }

    private boolean isInMoodToDespawn() {
        if (mood >= 0) {
            return false;
        }

        if (mood <= MIN_MOOD) {
            return true;
        }

        return this.random().nextDouble() < (mood / MIN_MOOD);
    }

    public boolean isItemOfInterest(ItemStack itemStack) {
        boolean itemDamaged = itemStack.isDamaged();
        boolean usedOkay = this.interests.contains(TouristItemInterest.SECONDHAND_ITEMS);

        for (TouristItemInterest interest : this.interests) {
            if (interest == TouristItemInterest.SECONDHAND_ITEMS) {
                continue;
            }

            if (interest.isAMatch(itemStack, this.tourist.level())) {
                if (!itemDamaged || usedOkay) {
                    logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                            "{} found {} matching interest {}",
                            this.tourist.getName().getString(),
                            itemStack.getItem().getName().getString(),
                            interest
                    );
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isMidnightOrLater() {
        return (this.tourist.level().getDayTime() % 24000L) >= 18000L;
    }

    public boolean isStayingOvernight() {
        return this.wantsToStayOvernight;
    }

    private boolean isTimeForEveningActivity() {
        int timeOfDayTicks = (int) (this.tourist.level().getDayTime() % 24000L);
        return timeOfDayTicks >= this.eveningActivityStartTimeTicks;
    }

    private boolean isTimeToCheckMood() {
        int timeOfDayTicks = (int) (this.tourist.level().getDayTime() % 24000L);
        return !this.tourist.isSleeping() && timeOfDayTicks >= 6000;
    }

    private boolean isTimeToWake() {
        int timeOfDayTicks = (int) (this.tourist.level().getDayTime() % 24000L);
        return timeOfDayTicks >= this.wakeTimeTicks && timeOfDayTicks < this.sleepTimeTicks;
    }

    private RandomSource random() {
        return this.tourist.getRandom();
    }

    private void recordBadMood(ServerLevel serverLevel) {
        Component moodMessage;
        boolean appendTargetName = true;
        if (this.state.isAtTouristLocation()) {
            moodMessage = Component.literal("is in a bad mood and is leaving early from");
        } else {
            moodMessage = Component.literal("is in a bad mood and is leaving early");
            appendTargetName = false;
        }

        // Impl note: applyRatingToTarget is false because rating has likely already been applied.
        TouristReview review = new TouristReview(
                this.state.reviewTarget(),
                VisitResult.UNFAVORABLE,
                false,
                false,
                moodMessage,
                true,
                appendTargetName
        );
        this.recordExperience(serverLevel, review);
    }

    public void recordExperience(ServerLevel serverLevel, TouristReview review) {
        SoundEvent soundEvent = null;

        switch (review.result()) {
            case ARRIVED, GOOD, GREAT -> soundEvent = SoundEvents.VILLAGER_CELEBRATE;
            case LOST, CLOSED_EARLY, PAYMENT_FAILED, UNFAVORABLE -> soundEvent = SoundEvents.VILLAGER_NO;
            case HURT_EN_ROUTE -> this.reportedHurtEnRoute = true;
            case HURT_ON_PREMISES -> this.reportedHurtOnPremises = true;
        }

        this.tourist.applyExperienceToWorld(serverLevel, review, soundEvent);
    }

    private void recordGoodExperience(ServerLevel serverLevel) {
        Component moodMessage;
        VisitResult result = VisitResult.GOOD;

        this.updateMood(result);

        if (this.mood >= MAX_MOOD) {
            moodMessage = Component.literal("had a great time at");
            result = VisitResult.GREAT;
        } else {
            moodMessage = Component.literal("had a good time at");
        }

        TouristReview review = new TouristReview(
                this.state.reviewTarget(),
                result,
                true,
                false,
                moodMessage,
                true,
                true
        );
        this.recordExperience(serverLevel, review);
    }

    private void resetBeaconJourneyStats() {
        this.reportedHurtEnRoute = false;
        this.reportedHurtOnPremises = false;
    }

    private void startNewDay(boolean wokeInGoodMood) {
        TourismManager.recordTouristOvernights(this.dayNumberOfVisit);
        this.dayNumberOfVisit++;
        this.availableExperienceUUIDs.clear();
        this.visitedExperienceUUIDs.clear();
        this.goodExperiencesToday = 0;
        this.hasPreparedToLeaveEarly = false;
        this.isHungry = true;
        this.lastMapToggleTicks = 0;
        this.overnightExperienceUUID = null;
        this.mood = wokeInGoodMood ? this.generateRandomStartingMood() : this.random().nextDouble() * MIN_MOOD;
        this.tourist.setUnhappyCounter(this.mood < 0 ? 1 : 0);
        this.nextMoodCheckTicks = this.random().nextInt(CHECK_MOOD_INTERVAL_TICKS);
        this.remainingBudgetEmeralds = this.dailyBudgetEmeralds;
        this.reportedHurtEnRoute = false;
        this.reportedHurtOnPremises = false;
        this.waveMemory.clear();
        this.decideOvernightInterest();
    }

    public void setReadyToEatAtRestaurant(boolean readyToEat) {
        this.isReadyToEatAtRestaurant = readyToEat;
    }

    public void setSleepTime(long sleepTimeTicks) {
        this.sleepTimeTicks = (int) (sleepTimeTicks % 24000L);
    }

    public void setWavingAtEntity(Entity entity, boolean wave) {
        if (!wave) {
            this.tourist.setWaving(false);
            logActivity(Verbosity.LEVEL_1_DIAGNOSTICS,
                    "{} stopped waving at {} ({})",
                    this.tourist.getName().getString(),
                    entity == null ? "no one" : entity.getName().getString(),
                    entity == null ? "N/A" : entity.getUUID().toString()
            );
            return;
        }

        if (TouristEntity.wouldWaveAt(entity)) {
            WaveRecord waveRecord = this.waveMemory.getOrDefault(entity.getUUID(), new WaveRecord(0, -1));
            int tickTimeOfDay = (int) (entity.level().getDayTime() % 24000L);
            if (waveRecord.count() < MAX_WAVE_COUNT &&
                    tickTimeOfDay > (waveRecord.lastWaveTick() + MIN_WAVE_AT_ENTITY_INTERVAL_TICKS)
            ) {
                waveRecord = new WaveRecord(waveRecord.count() + 1, tickTimeOfDay);
                this.waveMemory.put(entity.getUUID(), waveRecord);
                this.tourist.setWaving(true);
                logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                        "{} waving at {} ({}) count={}",
                        this.tourist.getName().getString(),
                        entity.getName().getString(),
                        entity.getUUID().toString(),
                        waveRecord.count()
                );
            }
        }
    }

    public void spendBudget(float amount) {
        this.remainingBudgetEmeralds -= amount;
    }

    private void toggleHeldMap() {
        if (this.tourist.hasHeldItem()) {
            this.tourist.clearHeldItem();
        } else {
            this.tourist.giveItemToHold(new ItemStack(Items.MAP));
        }
    }

    private void toggleHeldMapWhileWaiting(ServerLevel serverLevel) {
        if (this.tourist.hasNeutralPose()
                && serverLevel.getDayTime() >= (this.lastMapToggleTicks + MIN_TICKS_BEFORE_MAP_TOGGLE)
        ) {
            if (this.tourist.hasHeldItem() && this.waitTicks < 20) {
                return; // don't put away the map near the end of the wait cycle
            }
            this.toggleHeldMap();
            this.lastMapToggleTicks = serverLevel.getDayTime();
        }
    }

    public void updateExperienceVisitAllowance(float newAllowance) {
        if (this.currentExperienceVisit == null) {
            return;
        }

        // Update allowance in current visit.
        this.currentExperienceVisit = new ExperienceVisit(
                this.currentExperienceVisit.experienceUUID(),
                newAllowance,
                this.currentExperienceVisit.remainingTargets(),
                this.currentExperienceVisit.targetsCompleted(),
                this.currentExperienceVisit.totalTargets(),
                this.currentExperienceVisit.result(),
                this.currentExperienceVisit.hasReviewed()
        );
    }

    public void updateExperienceVisitResult(VisitResult newResult) {
        if (this.currentExperienceVisit == null) {
            return;
        }

        // Update result in current visit.
        this.currentExperienceVisit = this.currentExperienceVisit.withResult(newResult);
    }

    public void updateExperienceVisitReviewed() {
        if (this.currentExperienceVisit == null) {
            return;
        }

        // Mark current visit as reviewed.
        this.currentExperienceVisit = this.currentExperienceVisit.withReviewed();
    }

    public void updateHunger() {
        this.isHungry = false;
    }

    public void updateMood(VisitResult result) {
        double positiveNormalized = Math.max(0.0, this.mood) / (MAX_MOOD + 1.0);
        double negativeNormalized = Math.max(0.0, -this.mood) / MAX_MOOD;

        double change = switch (result) {
            case NO_RESULT -> 0.0;

            case ARRIVED -> result.getMoodDelta() * (1.0 - positiveNormalized) * (1.0 + 0.5 * negativeNormalized);

            case GOOD, GREAT -> {
                this.goodExperiencesToday++;
                VisitResult modifiedResult = this.goodExperiencesToday % 3 == 0 ? VisitResult.GREAT : result;
                yield modifiedResult.getMoodDelta() * (1.0 - positiveNormalized) * (1.0 + 0.5 * negativeNormalized);
            }

            case UNFAVORABLE, FAILED_SPAWN, LOST, CLOSED_EARLY, UNAFFORDABLE, PAYMENT_FAILED, HURT_EN_ROUTE, HURT_ON_PREMISES, KILLED_EN_ROUTE, KILLED_ON_PREMISES ->
                    result.getMoodDelta() * (0.75 + 0.5 * positiveNormalized);
        };

        this.mood = Mth.clamp(this.mood + change, MIN_MOOD, MAX_MOOD);
        this.tourist.setUnhappyCounter(this.mood < 0 ? 1 : 0);
    }

    public boolean wantsSeatAtDiningExperience() {
        return this.random().nextFloat() < 0.8F;
    }

    public boolean wantsToLingerAtExperience() {
        return this.random().nextFloat() < 0.2F;
    }
    //endregion
}
