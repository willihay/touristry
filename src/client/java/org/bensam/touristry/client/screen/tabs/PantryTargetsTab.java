package org.bensam.touristry.client.screen.tabs;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import org.bensam.touristry.menu.AbstractExperienceMenu;
import org.bensam.touristry.menu.DiningExperienceMenu;
import org.bensam.touristry.network.ExperienceScreenActionC2SPayload;
import org.bensam.touristry.network.ExperienceTargetRenameC2SPayload;
import org.bensam.touristry.tourism.experience.ExperienceScreenAction;
import org.bensam.touristry.tourism.experience.TargetView;

import java.util.List;

public class PantryTargetsTab<T extends Enum<T>> extends TargetsTab<T> {
    public PantryTargetsTab(Component tabTitle, T tabEnum, Item tabIcon, boolean enableTargetNaming, Component targetNameEditBoxLabel, boolean showVisitOrderToggle) {
        super(tabTitle, tabEnum, tabIcon, enableTargetNaming, targetNameEditBoxLabel, showVisitOrderToggle);
    }

    // Button hook overrides
    @Override
    protected boolean getSyncedOrderedTargets(AbstractExperienceMenu<?> menu) {
        return true;
    }

    @Override
    protected List<TargetView> getSyncedTargets(AbstractExperienceMenu<?> menu) {
        return ((DiningExperienceMenu) menu).getSyncedPantryTargets();
    }

    @Override
    protected void moveTarget(AbstractExperienceMenu<?> menu, int fromIndex, int toIndex) {
        ClientPlayNetworking.send(new ExperienceScreenActionC2SPayload(
                menu.getContainerId(),
                DiningExperienceMenu.PANTRY_TARGET_ID,
                ExperienceScreenAction.MOVE_TARGET,
                fromIndex,
                toIndex
        ));
    }

    @Override
    protected void removeTarget(AbstractExperienceMenu<?> menu, int selectedTarget) {
        ClientPlayNetworking.send(new ExperienceScreenActionC2SPayload(
                menu.getContainerId(),
                DiningExperienceMenu.PANTRY_TARGET_ID,
                ExperienceScreenAction.REMOVE_TARGET,
                selectedTarget,
                -1
        ));
    }

    @Override
    protected void removeAllTargets(AbstractExperienceMenu<?> menu) {
        ClientPlayNetworking.send(new ExperienceScreenActionC2SPayload(
                menu.getContainerId(),
                DiningExperienceMenu.PANTRY_TARGET_ID,
                ExperienceScreenAction.REMOVE_ALL_TARGETS,
                -1,
                -1
        ));
    }

    @Override
    protected void resetTargetName(AbstractExperienceMenu<?> menu, int selectedTarget) {
        ClientPlayNetworking.send(new ExperienceScreenActionC2SPayload(
                menu.getContainerId(),
                DiningExperienceMenu.PANTRY_TARGET_ID,
                ExperienceScreenAction.REMOVE_CUSTOM_TARGET_NAME,
                selectedTarget,
                -1
        ));
    }

    @Override
    protected void setSyncedTargetsListener(AbstractExperienceMenu<?> menu, Runnable listener) {
        ((DiningExperienceMenu) menu).setSyncedPantryTargetsListener(listener);
    }

    @Override
    protected void setTargetName(AbstractExperienceMenu<?> menu, int selectedTarget, String newName) {
        ClientPlayNetworking.send(new ExperienceTargetRenameC2SPayload(
                menu.getContainerId(),
                DiningExperienceMenu.PANTRY_TARGET_ID,
                selectedTarget,
                newName
        ));
    }

    @Override
    protected void syncTargets(AbstractExperienceMenu<?> menu) {
        ClientPlayNetworking.send(new ExperienceScreenActionC2SPayload(
                menu.getContainerId(),
                DiningExperienceMenu.PANTRY_TARGET_ID,
                ExperienceScreenAction.REQUEST_TARGETS,
                -1,
                -1
        ));
    }

    // Render methods
    @Override
    protected int getTargetDisplayNameColor(TargetView target) {
        return target.hasReservation() ? getOpaqueARGBColor(ChatFormatting.YELLOW.getColor()) : super.getTargetDisplayNameColor(target);
    }
}
