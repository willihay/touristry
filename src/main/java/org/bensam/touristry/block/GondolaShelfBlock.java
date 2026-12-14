package org.bensam.touristry.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.bensam.touristry.block.layout.DisplayLayout;
import org.bensam.touristry.block.layout.ThreeByThreeShelfLayout;

import java.util.Map;

public class GondolaShelfBlock extends AbstractDoubleDisplayShelfBlock {
    private static final int ROWS = 3;
    private static final int COLUMNS = 3;
    private static final double[] SHELF_HEIGHTS = { 20.0 / 16.0, 11.0 / 16.0, 2.0 / 16.0 };
    private static final double[] SHELF_HIT_HEIGHTS = { 20.0 / 16.0, 11.0 / 16.0, 0.0 };
    private static final double[] SHELF_DEPTHS = { 10.5 / 16.0, 10.5 / 16.0, 10.5 / 16.0 };
    private static final DisplayLayout LAYOUT = new ThreeByThreeShelfLayout(SHELF_HEIGHTS, SHELF_DEPTHS);

    public static final MapCodec<GondolaShelfBlock> CODEC = simpleCodec(GondolaShelfBlock::new);

    private static final VoxelShape LOWER_SHAPE = Shapes.or(
            Block.box(0, 0, 4, 16, 2, 16), // base: 16 wide, 12 deep, 2 high
            Block.box(0, 2, 6, 16, 16, 16) // lower part of column of shelves, including backboard
    );
    private static final Map<Direction, VoxelShape> LOWER_SHAPE_BY_DIRECTION = Shapes.rotateHorizontal(LOWER_SHAPE);

    private static final VoxelShape UPPER_SHAPE =
            Block.box(0, 0, 6, 16, 16, 16); // upper part of column of shelves, including backboard
    private static final Map<Direction, VoxelShape> UPPER_SHAPE_BY_DIRECTION = Shapes.rotateHorizontal(UPPER_SHAPE);

    public GondolaShelfBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public DisplayLayout getLayout() {
        return LAYOUT;
    }

    @Override
    public int getRows() {
        return ROWS;
    }

    @Override
    public int getColumns() {
        return COLUMNS;
    }

    @Override
    protected VoxelShape getShape(BlockState blockState, BlockGetter blockGetter, BlockPos blockPos, CollisionContext collisionContext) {
        return (blockState.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER_SHAPE_BY_DIRECTION : UPPER_SHAPE_BY_DIRECTION)
                .get(blockState.getValue(FACING));
    }

    @Override
    protected double getShelfHitHeight(int row) {
        if (row < 0 || row >= ROWS) {
            throw new IllegalArgumentException("Invalid row index: " + row);
        }

        return SHELF_HIT_HEIGHTS[row];
    }

    @Override
    protected boolean isPathfindable(BlockState blockState, PathComputationType pathComputationType) {
        return pathComputationType != PathComputationType.LAND && super.isPathfindable(blockState, pathComputationType);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState blockState) {
        return true;
    }
}
