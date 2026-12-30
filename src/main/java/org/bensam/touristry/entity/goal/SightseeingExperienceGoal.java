package org.bensam.touristry.entity.goal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.TouristEntity;

public class SightseeingExperienceGoal extends LookAtTargetGoal {
    private final TouristEntity tourist;
    private final GoalType goalType;
    private final int durationAtTarget;
    private int tickCount;
    private final int adjustedTimeAtTarget;

    public SightseeingExperienceGoal(TouristEntity tourist, GoalType goalType, BlockPos targetPos, int startingTickCount, int timeAtTarget) {
        super(tourist, Vec3.atCenterOf(targetPos), goalType == GoalType.ARRIVE, true, true);
        this.tourist = tourist;
        this.goalType = goalType;
        this.tickCount = this.adjustedTickDelay(startingTickCount);
        this.adjustedTimeAtTarget = this.adjustedTickDelay(timeAtTarget);
        this.durationAtTarget = Math.max(0, timeAtTarget - startingTickCount);
    }

    @Override
    public void start() {
        super.start();

        if (this.goalType == GoalType.ARRIVE) {
            TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    this,
                    "{} is looking at sightseeing experience block for {} ticks",
                    this.tourist.getName().getString(),
                    this.durationAtTarget
            );
        } else {
            TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    this,
                    "{} is starting sightseeing at target for {} ticks",
                    this.tourist.getName().getString(),
                    this.durationAtTarget
            );
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.tickCount++;

        if (this.tickCount >= this.adjustedTimeAtTarget && (!this.tourist.isUsingCamera() || (this.tickCount - this.adjustedTimeAtTarget) > this.adjustedTickDelay(20))) {
            this.tourist.getMind().finishTargetGoal(getServerLevel(this.tourist));
        }
    }
}
