package org.bensam.touristry.entity.goal;

import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.TouristEntity;

public class EatFoodGoal extends Goal {
    private final TouristEntity tourist;

    public EatFoodGoal(TouristEntity tourist) {
        this.tourist = tourist;
    }

    @Override
    public boolean canUse() {
        return (this.tourist.getMind().isReadyToEatAtRestaurant()
                || (this.tourist.getMind().isHungry()
                    && (this.tourist.getMind().getState().isWandering() || this.tourist.getMind().getState().isTraveling())
                    && this.tourist.getRandom().nextDouble() < 0.02))
                && this.tourist.getMind().canEatNow()
                && this.tourist.hasFood();
    }

    @Override
    public boolean canContinueToUse() {
        return this.tourist.isUsingItem();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ItemStack food = this.tourist.getRandomFoodFromInventory();
        this.tourist.giveItemToHold(food);
        this.tourist.setEating(true);

        Consumable consumable = food.get(DataComponents.CONSUMABLE);
        if (consumable != null) {
            consumable.startConsuming(this.tourist, food, this.tourist.getUsedItemHand());
        }

        TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                this,
                "{} started eating {}",
                this.tourist.getName().getString(),
                food.getDisplayName().getString()
        );
    }

    // Purposely ignores whether they finished eating, as well as leftover items like empty bowls and bottles.
    @Override
    public void stop() {
        this.tourist.playSound(SoundEvents.PLAYER_BURP);
        this.tourist.setEating(false);
        this.tourist.clearHeldItem();
        this.tourist.getMind().updateHunger();
    }
}
