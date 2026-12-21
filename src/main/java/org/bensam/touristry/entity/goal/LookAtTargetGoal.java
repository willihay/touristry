package org.bensam.touristry.entity.goal;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.TouristEntity;

import java.util.EnumSet;

public class LookAtTargetGoal extends Goal {
    private static final int DEFAULT_MIN_LOOK_CHANGE_TICKS = 30;
    private static final int DEFAULT_MAX_LOOK_CHANGE_TICKS = 70;

    private final TouristEntity tourist;
    private final boolean canCrouch;
    private final boolean canUseCamera;
    private final int initialGazeTicks;

    private Vec3 lookAt;
    private boolean keepFocusClose;
    private int tickCount;
    private int ticksUntilNextLookChange;
    private boolean hasTakenPicture;
    private double xVariation;
    private double yVariation;
    private double zVariation;

    public LookAtTargetGoal(TouristEntity tourist, Vec3 lookAt, boolean keepFocusClose, boolean canCrouch, boolean canUseCamera) {
        this.tourist = tourist;
        this.lookAt = lookAt;
        //this.lookAtYaw = calculateYaw(tourist.position(), lookAt);
        this.keepFocusClose = keepFocusClose;
        this.canCrouch = canCrouch;
        this.canUseCamera = canUseCamera;
        this.initialGazeTicks = this.adjustedTickDelay(30 + this.tourist.getRandom().nextInt(20));
        this.setFlags(EnumSet.of(Goal.Flag.LOOK));
    }

    public static float calculateYaw(Vec3 from, Vec3 to) {
        double deltaX = to.x() - from.x();
        double deltaZ = to.z() - from.z();
        return (float) Math.toDegrees(Math.atan2(-deltaX, deltaZ));
    }

    @Override
    public boolean canUse() {
        return this.tourist.isAtExperienceTarget();
    }

    public void setKeepFocusClose(boolean keepFocusClose) {
        this.keepFocusClose = keepFocusClose;
    }

    public void setLookAt(Vec3 lookAt) {
        this.lookAt = lookAt;
    }

    @Override
    public void start() {
        this.tickCount = 0;
        TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                this,
                "{} is starting to look at target at {}",
                this.tourist.getName().getString(),
                this.lookAt
        );
    }

    @Override
    public void stop() {
        this.tourist.setCrouching(false);
        this.tourist.setUsingCamera(false);
    }

    @Override
    public void tick() {
        this.tickCount++;

        // Vary the look behavior to appear more natural:
        // 1. Initially, focus gaze on target.
        // 2. Then, start looking up/around occasionally.
        // 3. Add slight random variations when looking at target.
        // Also, if allowed, occasionally hold camera and "take pictures", and crouch as needed to look at targets below.
        
        if (this.tickCount <= this.initialGazeTicks) {
            // Initial focused gaze - look directly at target center.
            this.lookAtTarget(0.0, 0.0, 0.0);
        } else {
            // After initial gaze, or at calculated intervals, vary the look-at direction.
            if (this.ticksUntilNextLookChange <= 0) {
                // Time to change look direction. Prepare variations.
                this.chooseLookActionAndDirection();
                this.hasTakenPicture = false;
            } else {
                this.ticksUntilNextLookChange--;
            }

            // Decide what to look at based on remaining time and other factors.
            boolean readyToTakePicture = !hasTakenPicture && this.tourist.isUsingCamera() && (this.ticksUntilNextLookChange / 20) == 0;
            if (readyToTakePicture) {
                this.tourist.takePicture();
                this.hasTakenPicture = true;
            }

            this.lookAtTarget(this.xVariation, this.yVariation, this.zVariation);
        }
    }

    private void chooseLookActionAndDirection() {
        RandomSource random = this.tourist.getRandom();

        // Determine if tourist is going to use (or continue using) camera.
        boolean usingCamera = this.canUseCamera && !this.tourist.isSleeping() && !this.tourist.isEating() && random.nextDouble() < 0.25;
        this.tourist.setUsingCamera(usingCamera);

        // Calculate look offsets.
        double multiplier = 1;
        if (this.keepFocusClose) {
            multiplier = 0.8;
        }

        this.xVariation = (random.nextDouble() - 0.5) * multiplier; // -0.5 to +0.5
        this.yVariation = (random.nextDouble() - 0.2) * 0.5 * multiplier; // -0.1 to +0.4
        this.zVariation = (random.nextDouble() - 0.5) * multiplier; // -0.5 to +0.5
        if (usingCamera && random.nextDouble() < 0.25) {
            this.yVariation += (0.5 + (random.nextDouble() * 2.0)) * multiplier; // occasionally add 0.5 to 2 blocks up
        }

        // Determine if tourist will be crouching to get a closer look at a target below them.
        if (this.canCrouch) {
            this.tourist.setCrouching((this.lookAt.y + 0.25 + this.yVariation) < this.tourist.blockPosition().getY());
        }

        // Determine ticks before next change.
        if (this.tourist.isSleeping()) {
            this.ticksUntilNextLookChange = this.adjustedTickDelay(random.nextIntBetweenInclusive(100, 800)); // 5 to 40 seconds
        } else if (usingCamera) {
            this.ticksUntilNextLookChange = this.adjustedTickDelay(random.nextIntBetweenInclusive(60, 120)); // 3 to 6 seconds
        } else {
            int minTicks = DEFAULT_MIN_LOOK_CHANGE_TICKS;
            int maxTicks = DEFAULT_MAX_LOOK_CHANGE_TICKS;
            if (random.nextDouble() < 0.2) {
                minTicks *= 4;
                maxTicks *= 3;
            }
            this.ticksUntilNextLookChange = this.adjustedTickDelay(random.nextIntBetweenInclusive(minTicks, maxTicks));
        }
    }

    private void lookAtTarget(double xOffset, double yOffset, double zOffset) {
        this.tourist.getLookControl().setLookAt(
            this.lookAt.x + xOffset,
            this.lookAt.y + yOffset,
            this.lookAt.z + zOffset
        );
    }
}
