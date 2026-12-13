package org.bensam.touristry.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import org.bensam.touristry.block.entity.DisplayShelfBlockEntity;
import org.bensam.touristry.block.layout.DisplayLayout;
import org.jspecify.annotations.Nullable;

public abstract class AbstractDisplayShelfBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    protected AbstractDisplayShelfBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER));
    }

    public abstract DisplayLayout getLayout();

    // Answers whether a particular half can exist at its position.
    @Override
    protected boolean canSurvive(BlockState blockState, LevelReader levelReader, BlockPos blockPos) {
        BlockPos below = blockPos.below();
        BlockState belowState = levelReader.getBlockState(below);

        if (blockState.getValue(HALF) == DoubleBlockHalf.LOWER) {
            return belowState.isFaceSturdy(levelReader, below, Direction.UP); // block below the lower half must have a sturdy upper face
        }

        return belowState.is(this)
                && belowState.getValue(HALF) == DoubleBlockHalf.LOWER; // block below the upper half must be this shelf's lower half
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    protected long getSeed(BlockState blockState, BlockPos blockPos) {
        return Mth.getSeed(blockPos.getX(), blockPos.below(blockState.getValue(HALF) == DoubleBlockHalf.LOWER ? 0 : 1).getY(), blockPos.getZ());
    }

    private DisplayShelfBlockEntity getShelfBlockEntity(Level level, BlockPos blockPos, BlockState blockState) {
        BlockPos lowerPos = blockState.getValue(HALF) == DoubleBlockHalf.LOWER ? blockPos : blockPos.below();
        BlockState lowerState = level.getBlockState(lowerPos);

        if (!lowerState.is(this) || lowerState.getValue(HALF) != DoubleBlockHalf.LOWER) {
            return null;
        }

        return level.getBlockEntity(lowerPos) instanceof DisplayShelfBlockEntity displayShelfBlockEntity
                ? displayShelfBlockEntity
                : null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext blockPlaceContext) {
        BlockPos blockPos = blockPlaceContext.getClickedPos();
        Level level = blockPlaceContext.getLevel();
        if (blockPos.getY() < level.getMaxY() && level.getBlockState(blockPos.above()).canBeReplaced(blockPlaceContext)) {
            return this.defaultBlockState().setValue(FACING, blockPlaceContext.getHorizontalDirection().getOpposite());
        } else {
            return null;
        }
    }

    @Override
    protected boolean isPathfindable(BlockState blockState, PathComputationType pathComputationType) {
        return pathComputationType != PathComputationType.LAND && super.isPathfindable(blockState, pathComputationType);
    }

    @Override
    public BlockState mirror(BlockState blockState, Mirror mirror) {
        return blockState.rotate(mirror.getRotation(blockState.getValue(FACING)));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos blockPos, BlockState blockState) {
        return blockState.getValue(HALF) == DoubleBlockHalf.LOWER
                ? new DisplayShelfBlockEntity(blockPos, blockState)
                : null;
    }

    // Runs before a player breaks a half.
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos blockPos, BlockState blockState, Player player) {
        // If a player in creative mode is destroying the upper half, destroy the lower half without dropping items.
        if (!level.isClientSide()
                && player.preventsBlockDrops()
                && blockState.getValue(HALF) == DoubleBlockHalf.UPPER
        ) {
            BlockPos below = blockPos.below();
            BlockState lower = level.getBlockState(below);

            if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
                level.destroyBlock(below, false, player); // "false" blocks loot drop
            }
        }

        return super.playerWillDestroy(level, blockPos, blockState, player);
    }

    @Override
    public BlockState rotate(BlockState blockState, Rotation rotation) {
        return blockState.setValue(FACING, rotation.rotate(blockState.getValue(FACING)));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos blockPos, BlockState blockState, @Nullable LivingEntity livingEntity, ItemStack itemStack) {
        level.setBlockAndUpdate(blockPos.above(), blockState.setValue(HALF, DoubleBlockHalf.UPPER));
    }

    // Called when a neighboring block changes. Returns the block state unchanged, or returns AIR so that the block can be removed.
    // For example, removing the lower half updates the upper half, where it sees its partner missing and removes itself.
    // Removing the shelf's support will first remove the lower half, which then causes the upper half to be removed.
    @Override
    protected BlockState updateShape(
            BlockState blockState,
            LevelReader level,
            ScheduledTickAccess ticks,
            BlockPos blockPos,
            Direction neighborDirection,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random
    ) {
        // Identify where the partner block should be.
        DoubleBlockHalf half = blockState.getValue(HALF);
        Direction otherDirection = half.getDirectionToOther();

        // If the neighbor changed and isn't the same shelf with the opposite half, return air.
        if (neighborDirection == otherDirection) {
            DoubleBlockHalf expectedHalf = half.getOtherHalf();

            if (!neighborState.is(this) || neighborState.getValue(HALF) != expectedHalf) {
                return Blocks.AIR.defaultBlockState();
            }
        }

        // If the block below the lower half changed, see if this block can survive. If not, return air.
        if (half == DoubleBlockHalf.LOWER
                && neighborDirection == Direction.DOWN
                && !blockState.canSurvive(level, blockPos)
        ) {
            return Blocks.AIR.defaultBlockState();
        }

        return super.updateShape(blockState, level, ticks, blockPos, neighborDirection, neighborPos, neighborState, random);
    }
}
