package org.bensam.touristry.block.layout;

import net.minecraft.world.phys.Vec3;

public class ThreeByThreeShelfLayout implements DisplayLayout {
    private static final int ROWS = 3;
    private static final int COLUMNS = 3;
    private static final double[] COLUMN_POSITIONS = { 0.3125, 0, -0.3125 };

    private final Vec3[] positions = new Vec3[ROWS * COLUMNS];

    public ThreeByThreeShelfLayout(double[] shelfHeights, double[] shelfDepths) {
        if (shelfHeights.length != ROWS || shelfDepths.length != ROWS) {
            throw new IllegalArgumentException(this.getClass().getSimpleName() + " requires exactly " + ROWS + " shelf heights and " + ROWS + " shelf depths");
        }

        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                this.positions[(row * COLUMNS) + col] = new Vec3(COLUMN_POSITIONS[col], shelfHeights[row] - 0.5, shelfDepths[row] - 0.5);
            }
        }
    }

    @Override
    public float getItemScale() {
        return 0.25F;
    }

    @Override
    public int getSlotCount() {
        return this.positions.length;
    }

    @Override
    public Vec3 getSlotPosition(int slot) {
        return this.positions[slot];
    }
}
