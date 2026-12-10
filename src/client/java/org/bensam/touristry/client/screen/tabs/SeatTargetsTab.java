package org.bensam.touristry.client.screen.tabs;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.bensam.touristry.block.SeatBlock;

public class SeatTargetsTab <T extends Enum<T>> extends TargetsTab<T> implements ReservationTargetsTab {
    public SeatTargetsTab(Component tabTitle, T tabEnum, Item tabIcon, boolean enableTargetNaming, Component targetNameEditBoxLabel, boolean showVisitOrderToggle) {
        super(tabTitle, tabEnum, tabIcon, enableTargetNaming, targetNameEditBoxLabel, showVisitOrderToggle);
    }

    @Override
    public boolean isTargetOccupied(BlockPos seatPos) {
        Level level = Minecraft.getInstance().level;

        if (level != null) {
            BlockState blockState = level.getBlockState(seatPos);
            if (blockState.getBlock() instanceof SeatBlock) {
                return blockState.getValue(SeatBlock.OCCUPIED);
            }
        }

        return false;
    }
}
