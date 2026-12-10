package org.bensam.touristry.client.screen.tabs;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

public class BedTargetsTab<T extends Enum<T>> extends TargetsTab<T> implements ReservationTargetsTab {
    public BedTargetsTab(Component tabTitle, T tabEnum, Item tabIcon, boolean enableTargetNaming, Component targetNameEditBoxLabel, boolean showVisitOrderToggle) {
        super(tabTitle, tabEnum, tabIcon, enableTargetNaming, targetNameEditBoxLabel, showVisitOrderToggle);
    }

    @Override
    public boolean isTargetOccupied(BlockPos bedPos) {
        Level level = Minecraft.getInstance().level;

        if (level != null) {
            BlockState blockState = level.getBlockState(bedPos);
            if (blockState.getBlock() instanceof BedBlock) {
                return blockState.getValue(BedBlock.OCCUPIED);
            }
        }

        return false;
    }
}
