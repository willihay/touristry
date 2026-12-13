package org.bensam.touristry.block.layout;

import net.minecraft.world.phys.Vec3;

public class ThreeByThreeShelfLayout implements DisplayLayout {
    private static final Vec3[] POSITIONS = {
            // Top
            new Vec3( 0.3125, 0.7500, 0.15625),
            new Vec3( 0.0000, 0.7500, 0.15625),
            new Vec3(-0.3125, 0.7500, 0.15625),

            // Middle
            new Vec3( 0.3125, 0.1875, 0.15625),
            new Vec3( 0.0000, 0.1875, 0.15625),
            new Vec3(-0.3125, 0.1875, 0.15625),

            // Bottom
            new Vec3( 0.3125, -0.3750, 0.15625),
            new Vec3( 0.0000, -0.3750, 0.15625),
            new Vec3(-0.3125, -0.3750, 0.15625)
    };

    @Override
    public float getItemScale() {
        return 0.25F;
    }

    @Override
    public int getSlotCount() {
        return POSITIONS.length;
    }

    @Override
    public Vec3 getSlotPosition(int slot) {
        return POSITIONS[slot];
    }
}
