package org.bensam.touristry.entity.goal;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.TouristEntity;

import java.util.EnumSet;

public class TouristRandomLookAroundGoal extends RandomLookAroundGoal {

    private final TouristEntity tourist;

    public TouristRandomLookAroundGoal(TouristEntity tourist) {
        super(tourist);
        this.tourist = tourist;
        this.setFlags(EnumSet.of(Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return this.tourist.isLookingAround() || (!this.tourist.isTraveling() && super.canUse());
    }

    @Override
    public boolean canContinueToUse() {
        return this.tourist.isLookingAround() || (!this.tourist.isTraveling() && super.canContinueToUse());
    }

    @Override
    public void start() {
        super.start();

        TouristEntity.logGoalActivity(Verbosity.LEVEL_1_DIAGNOSTICS,
                this,
                "{} is looking around",
                this.tourist.getName().getString()
        );
    }
}
