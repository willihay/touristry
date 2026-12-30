package org.bensam.touristry.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.bensam.touristry.ModBlockEntities;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.entity.goal.GoalType;
import org.bensam.touristry.entity.goal.SightseeingExperienceGoal;
import org.bensam.touristry.menu.SightseeingExperienceMenu;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.ExperienceTarget;
import org.bensam.touristry.tourism.experience.ExperienceVisit;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class SightseeingExperienceBlockEntity extends AbstractExperienceBlockEntity {
    public static final int IDEAL_TARGET_APPROACH_DISTANCE = 2; // Tourist should try to stand this far away for sightseeing targets
    public static final int MAX_TARGET_APPROACH_DISTANCE = 6; // Skip target if tourist can't get closer than this distance
    public static final int MIN_WAIT_AFTER_ARRIVAL_TICKS = 60;
    public static final int MAX_WAIT_AFTER_ARRIVAL_TICKS = 200;
    public static final int MIN_TICKS_AT_TARGET = 100;
    public static final int PAYMENT_SLOT_SIZE = 9;
    public static final int TARGET_KEY_INDEX = PAYMENT_SLOT_SIZE;
    public static final int ENTRY_FEE_INDEX = TARGET_KEY_INDEX + 1;
    public static final int TOTAL_INVENTORY_SIZE = PAYMENT_SLOT_SIZE + 2;

    public SightseeingExperienceBlockEntity(BlockPos blockPos, BlockState blockState) {
        super(ModBlockEntities.SIGHTSEEING_EXPERIENCE.get(), blockPos, blockState, TOTAL_INVENTORY_SIZE);
    }

    @Override
    public @Nullable Goal createGoalForTarget(TouristEntity tourist, ServerLevel serverLevel, ExperienceTarget target, int targetsCompleted, int totalTargets) {
        if (target.pos().equals(this.getBlockPos())) {
            // Tourist is stopping at experience block before continuing to sights.
            return new SightseeingExperienceGoal(
                    tourist,
                    GoalType.ARRIVE,
                    target.pos(),
                    tourist.getTicksAtCurrentTarget(),
                    tourist.getRandom().nextIntBetweenInclusive(MIN_WAIT_AFTER_ARRIVAL_TICKS, MAX_WAIT_AFTER_ARRIVAL_TICKS)
            );
        }

        // Calculate duration modifier as needed.
        int durationModifier = 0;
        if (target.isBlock()) {
            BlockEntity blockEntity = serverLevel.getBlockEntity(target.pos());
            // Extend duration of lectern targets that have books by the number of written pages in the book.
            if (blockEntity instanceof LecternBlockEntity lectern) {
                ItemStack book = lectern.getBook();
                if (!book.isEmpty() && book.has(DataComponents.WRITTEN_BOOK_CONTENT)) {
                    WrittenBookContent content = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
                    if (content != null) {
                        durationModifier = Math.min(content.pages().size() * 10, 160); // extend duration by 10 ticks per written page (max 160)
                    }
                }
            }
        } else if (target.isEntity()) {
            Entity entity = serverLevel.getEntity(target.entityUUID());
            // Extend duration of painting targets by the size of the painting.
            if (entity instanceof Painting painting) {
                int area = painting.getVariant().value().area();
                durationModifier = area * 5; // extend duration by 5 ticks per unit of area
            }
        }

        return new SightseeingExperienceGoal(
                tourist,
                GoalType.LOOK,
                target.pos(),
                tourist.getTicksAtCurrentTarget(),
                MIN_TICKS_AT_TARGET + durationModifier);
    }

    @Override
    protected AbstractContainerMenu createMenu(int i, Inventory inventory) {
        return new SightseeingExperienceMenu(i, inventory, this, this.data, ContainerLevelAccess.create(this.level, this.getBlockPos()));
    }

    @Override
    public Component getDefaultName() {
        return Component.translatable("block.touristry.sightseeing_experience");
    }

    @Override
    public int getPaymentSlotSize() {
        return PAYMENT_SLOT_SIZE;
    }

    @Override
    public int getIdealApproachDistanceToTarget() {
        return IDEAL_TARGET_APPROACH_DISTANCE;
    }

    @Override
    public int getMaxApproachDistanceToTarget() {
        return MAX_TARGET_APPROACH_DISTANCE;
    }

    @Override
    public List<ExperienceTarget> getTargetsForVisit(TouristEntity tourist, ServerLevel serverLevel) {
        List<ExperienceTarget> targetList = super.getTargetsForVisit(tourist, serverLevel);

        // Add sightseeing experience block as first target so that tourists pause here before continuing on to the sights.
        targetList.addFirst(new ExperienceTarget(
                this.getBlockPos(),
                this.getApproachFromDirection(),
                null,
                serverLevel.getDayTime(),
                "",
                null
        ));

        return targetList;
    }

    @Override
    public VisitResult getVisitResult(@NonNull ExperienceVisit visit) {
        return visit.targetsCompleted() > 1 && visit.allTargetsCompleted() ? VisitResult.GOOD : VisitResult.NO_RESULT;
    }

    private boolean isSightseeingBlock(BlockState blockState) {
        return blockState.is(Blocks.LECTERN);
    }

    private boolean isSightseeingEntity(Entity entity) {
        return entity instanceof Painting ||
                entity instanceof ItemFrame ||
                entity instanceof GlowItemFrame;
    }

    @Override
    protected boolean isTargetValid(ServerLevel serverLevel, ExperienceTarget target) {
        // Check entity targets (paintings, item frames).
        if (target.isEntity()) {
            Entity entity = serverLevel.getEntity(target.entityUUID());
            return this.isSightseeingEntity(entity);
        }

        // Check if block still exists and is valid for sightseeing.
        BlockState blockState = serverLevel.getBlockState(target.pos());
        return !blockState.isAir() && this.isSightseeingBlock(blockState);
    }
}
