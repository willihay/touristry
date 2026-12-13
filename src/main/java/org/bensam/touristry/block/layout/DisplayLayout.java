package org.bensam.touristry.block.layout;

import net.minecraft.world.phys.Vec3;

public interface DisplayLayout {
    float getItemScale();
    int getSlotCount();
    Vec3 getSlotPosition(int slot);
}
