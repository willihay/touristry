package org.bensam.touristry.client.screen.tabs;

import net.minecraft.core.BlockPos;

public interface ReservationTargetsTab {
    boolean isTargetOccupied(BlockPos pos);
}
