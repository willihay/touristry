package org.bensam.touristry.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.bensam.touristry.block.layout.DisplayLayout;
import org.bensam.touristry.block.layout.ThreeByThreeShelfLayout;

public class DisplayCaseBlock extends AbstractDoubleDisplayShelfBlock {
    private static final int ROWS = 3;
    private static final int COLUMNS = 3;
    private static final double[] SHELF_HEIGHTS = { 23.0 / 16.0, 14.0 / 16.0, 5.0 / 16.0 };
    private static final double[] SHELF_HIT_HEIGHTS = { 22.0 / 16.0, 14.0 / 16.0, 0.0 };
    private static final double[] SHELF_DEPTHS = { 9.0 / 16.0, 9.0 / 16.0, 9.0 / 16.0 };
    private static final DisplayLayout LAYOUT = new ThreeByThreeShelfLayout(SHELF_HEIGHTS, SHELF_DEPTHS);

    public static final MapCodec<DisplayCaseBlock> CODEC = simpleCodec(DisplayCaseBlock::new);

    public DisplayCaseBlock(Properties properties) {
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
    protected double getShelfHitHeight(int row) {
        if (row < 0 || row >= ROWS) {
            throw new IllegalArgumentException("Invalid row index: " + row);
        }

        return SHELF_HIT_HEIGHTS[row];
    }
}
