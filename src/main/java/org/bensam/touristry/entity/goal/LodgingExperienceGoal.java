package org.bensam.touristry.entity.goal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.block.entity.LodgingExperienceBlockEntity;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.tourism.TourismManager;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.ExperienceVisit;

public class LodgingExperienceGoal extends LookAtTargetGoal {
    private final GoalType goalType;
    private final TouristEntity tourist;
    private final BlockPos targetPos;
    private final int durationTicks;
    private final int minimumTimeAtTarget;

    private int tickCount;
    private boolean startedSleeping;
    private String targetName;

    public LodgingExperienceGoal(TouristEntity tourist, GoalType goalType, BlockPos targetPos, int startingTickCount, int timeAtTarget) {
        super(tourist, Vec3.atCenterOf(targetPos), goalType == GoalType.ARRIVE, true, true);
        this.goalType = goalType;
        this.tourist = tourist;
        this.targetPos = targetPos;
        this.tickCount = this.adjustedTickDelay(startingTickCount);
        this.startedSleeping = this.tourist.isSleeping();
        this.minimumTimeAtTarget = this.startedSleeping ? this.tickCount : this.adjustedTickDelay(timeAtTarget);
        this.durationTicks = Math.max(0, timeAtTarget - startingTickCount);
        this.targetName = "target";
    }

    @Override
    public void start() {
        super.start();

        ExperienceVisit visit = this.tourist.getMind().getExperienceVisit();
        if (visit != null && !visit.remainingTargets().isEmpty()) {
            this.targetName = visit.remainingTargets().getFirst().getDisplayName(getServerLevel(this.tourist)).getString();
        }

        if (this.goalType == GoalType.ARRIVE) {
            TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    this,
                    "{} is looking at lodging experience block for {} ticks",
                    this.tourist.getName().getString(),
                    this.durationTicks
            );
        } else if (this.goalType == GoalType.SLEEP) {
            if (this.startedSleeping) {
                TouristEntity.logGoalActivity(Verbosity.MINOR_EVENTS,
                        this,
                        "{} is sleeping in {} at {}",
                        this.tourist.getName().getString(),
                        this.targetName,
                        this.targetPos.toShortString()
                );
            } else {
                TouristEntity.logGoalActivity(Verbosity.MINOR_EVENTS,
                        this,
                        "{} is sleeping in {} at {} after looking around for {} ticks",
                        this.tourist.getName().getString(),
                        this.targetName,
                        this.targetPos.toShortString(),
                        this.durationTicks
                );
            }
        } else if (this.goalType == GoalType.PAY) {
            TouristEntity.logGoalActivity(Verbosity.MINOR_EVENTS,
                    this,
                    "{} is paying for stay at {} for {} ticks",
                    this.tourist.getName().getString(),
                    this.targetName,
                    this.durationTicks
            );
        } else {
            TouristEntity.logGoalActivity(Verbosity.GAMEPLAY_WARNINGS,
                    this,
                    "{} has unexpected goal type: {}",
                    this.tourist.getName().getString(),
                    this.goalType
            );
            this.tickCount = this.minimumTimeAtTarget;
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.tickCount++;
        ServerLevel serverLevel = getServerLevel(this.tourist);

        if (this.tickCount >= this.minimumTimeAtTarget) {
            if (this.goalType == GoalType.SLEEP) {
                if (!this.tourist.isSleeping()) {
                    if (!this.startedSleeping) {
                        this.tourist.startSleeping(this.targetPos);
                        this.setLookAt(Vec3.atCenterOf(this.targetPos.above(2)));
                        this.tourist.getMind().setSleepTime(serverLevel.getDayTime());
                        this.startedSleeping = true;
                        TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                                this,
                                "{} started sleeping in {} at {}",
                                this.tourist.getName().getString(),
                                this.targetName,
                                TourismManager.getFriendlyTimeOfDay(this.tourist.getMind().getSleepTimeTicks(), false, false)
                        );
                    } else {
                        this.tourist.getMind().finishTargetGoal(serverLevel);
                    }
                }
            } else if (this.goalType == GoalType.PAY) {
                this.payForStay(serverLevel);
                this.tourist.getMind().finishTargetGoal(serverLevel);
            } else {
                this.tourist.getMind().finishTargetGoal(serverLevel);
            }
        }
    }

    private void payForStay(ServerLevel serverLevel) {
        boolean paymentCompleted = false;
        if (serverLevel.getBlockEntity(this.targetPos) instanceof LodgingExperienceBlockEntity lodgingBlockEntity) {
            ItemStack cost = lodgingBlockEntity.getDefaultCost();
            if (lodgingBlockEntity.tryDepositPayment(cost)) {
                paymentCompleted = true; // note: lodging cost does not come out of tourist's daily spending budget
            }
        }

        if (paymentCompleted) {
            this.tourist.getMind().updateExperienceVisitResult(VisitResult.GOOD);
        } else {
            this.tourist.getMind().updateExperienceVisitResult(VisitResult.PAYMENT_FAILED);
        }
    }
}
