package org.bensam.touristry.entity.goal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.ModSounds;
import org.bensam.touristry.block.SeatBlock;
import org.bensam.touristry.block.entity.AbstractExperienceBlockEntity;
import org.bensam.touristry.block.entity.DiningExperienceBlockEntity;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.SeatEntity;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.entity.TouristItemInterest;
import org.bensam.touristry.tourism.TourismManager;
import org.bensam.touristry.tourism.TouristEconomy;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.ExperienceVisit;
import org.bensam.touristry.tourism.experience.ItemPrice;

import java.util.*;

public class DiningExperienceGoal extends LookAtTargetGoal {
    private static final boolean ALLOW_MULTIPLE_PURCHASE_OF_SAME_MENU_ITEM = true;

    private final TouristEntity tourist;
    private final BlockPos diningExperiencePos;
    private final BlockPos actionPos;
    private final int startingTickCount;
    private final int durationAtTarget;
    private final boolean isOrderingHere;
    private final boolean isEatingHere;
    private final boolean isPayingHere;
    private final boolean isLingeringHere;

    private SeatEntity seat;
    private int adjustedTimeAtTarget;
    private int tickCount;
    private int itemsToEat;
    private int nextEatTick;

    public DiningExperienceGoal(
            TouristEntity tourist,
            GoalType goalType,
            BlockPos diningExperiencePos,
            BlockPos actionPos,
            Vec3 lookAtPos,
            int startingTickCount,
            int timeAtTarget
    ) {
        super(tourist, lookAtPos, goalType == GoalType.PAY, goalType != GoalType.EAT, goalType != GoalType.PAY);
        this.tourist = tourist;
        this.diningExperiencePos = diningExperiencePos;
        this.actionPos = actionPos;
        this.startingTickCount = startingTickCount;
        this.tickCount = this.adjustedTickDelay(startingTickCount);
        this.adjustedTimeAtTarget = this.adjustedTickDelay(timeAtTarget);
        this.durationAtTarget = Math.max(0, timeAtTarget - startingTickCount);

        this.isOrderingHere = goalType == GoalType.ORDER;
        this.isEatingHere = goalType == GoalType.EAT;
        this.isPayingHere = this.isOrderingHere || goalType == GoalType.PAY;
        this.isLingeringHere = this.isEatingHere && tourist.getMind().wantsToLingerAtExperience();
    }

    @Override
    public void start() {
        super.start();

        ExperienceVisit visit = this.tourist.getMind().getExperienceVisit();
        float allowance = 0;
        if (visit != null) {
            allowance = visit.budgetRemaining();
        }

        List<String> actions = new ArrayList<>();
        if (this.isOrderingHere) {
            actions.add("ordering from menu with a budget of " + allowance);
        }
        if (this.isEatingHere) {
            actions.add("sitting and eating");
        }
        if (this.isPayingHere) {
            actions.add("paying for food");
        }
        if (actions.isEmpty()) {
            actions.add("at target");
        }
        if (this.isLingeringHere) {
            actions.add("and will linger");
        }

        TouristEntity.logGoalActivity(Verbosity.MINOR_EVENTS,
                this,
                "{} is {} at {} for {} ticks (starting at tick {})",
                this.tourist.getName().getString(),
                String.join(", ", actions),
                this.actionPos.toShortString(),
                this.durationAtTarget,
                this.startingTickCount
        );

        ServerLevel serverLevel = getServerLevel(this.tourist);

        if (this.isOrderingHere && this.startingTickCount == 0) {
            // Select food from menu and update pantry inventory.
            this.orderFood(serverLevel);
        }

        if (this.isEatingHere) {
            BlockState blockState = serverLevel.getBlockState(this.actionPos);
            if (blockState.getBlock() instanceof SeatBlock) {
                this.sit(serverLevel, blockState);
            } else {
                TouristEntity.logGoalActivity(Verbosity.GAMEPLAY_WARNINGS,
                        this,
                        "No seat found for {} where expected at {}",
                        this.tourist.getName().getString(),
                        this.actionPos.toShortString());
            }

            this.itemsToEat = 1; // start with 1 to allow for eating a food item that they brought with them
            this.tourist.getMind().setReadyToEatAtRestaurant(false);
            if (this.tourist.getShoppingBag().isEmpty()) {
                this.adjustedTimeAtTarget = Math.min(this.tickCount + this.adjustedTickDelay(100), this.adjustedTimeAtTarget);
            } else {
                this.itemsToEat += this.tourist.getShoppingBag().size();
                this.nextEatTick = this.getNextEatTick(60, 120);
            }
        }
    }

    @Override
    public void stop() {
        this.tourist.getMind().setReadyToEatAtRestaurant(false);
        this.stand();
        super.stop();
    }

    @Override
    public void tick() {
        super.tick();
        this.tickCount++;
        ServerLevel serverLevel = getServerLevel(this.tourist);

        if (this.isEatingHere) {
            if (this.tickCount >= this.nextEatTick) {
                if (!this.tourist.isEating() && this.itemsToEat > 0) {
                    this.tourist.getMind().setReadyToEatAtRestaurant(true);
                } else {
                    if (this.tourist.getMind().isReadyToEatAtRestaurant()) {
                        this.tourist.getMind().setReadyToEatAtRestaurant(false);
                        this.itemsToEat--;
                        if (this.itemsToEat > 0) {
                            this.nextEatTick = this.getNextEatTick(80, 160);
                        } else {
                            this.nextEatTick = Integer.MAX_VALUE;
                            if (!this.isLingeringHere) {
                                this.adjustedTimeAtTarget = Math.min(this.adjustedTimeAtTarget, this.tickCount + this.adjustedTickDelay(100));
                            }
                        }
                    }
                }
            }
        }

        if (this.tickCount >= this.adjustedTimeAtTarget) {
            if (this.isPayingHere && !this.tourist.getShoppingBag().isEmpty()) {
                // Pay for food.
                this.payForItems(serverLevel);
            }

            // Mark finished at this target.
            this.tourist.getMind().finishTargetGoal(serverLevel);
        }
    }

    private int getNextEatTick(int minTicks, int maxTicks) {
        int nextEatTick = this.tickCount + this.adjustedTickDelay(this.tourist.getRandom().nextIntBetweenInclusive(minTicks, maxTicks));

        if ((this.adjustedTimeAtTarget - nextEatTick) < 50) {
            return Integer.MAX_VALUE;
        }
        return nextEatTick;
    }

    private void orderFood(ServerLevel serverLevel) {
        ExperienceVisit visit = this.tourist.getMind().getExperienceVisit();
        if (visit == null || !(serverLevel.getBlockEntity(this.diningExperiencePos) instanceof DiningExperienceBlockEntity diningExperienceBlockEntity)) {
            return;
        }

        float allowance = visit.budgetRemaining();
        boolean hasReacted = false;

        // Gather all food items in all pantry containers.
        List<ItemStack> itemsInPantry = diningExperienceBlockEntity.getContentsOfAllPantryContainers(serverLevel, TouristItemInterest.FOOD);
        if (itemsInPantry.isEmpty()) {
            return;
        }

        // Fetch item prices and their quantity available in the container.
        HashMap<ItemPrice, Integer> itemPrices = new HashMap<>();
        for (ItemStack itemInContainer : itemsInPantry) {
            ItemPrice itemPrice = diningExperienceBlockEntity.getMenuPrice(itemInContainer);
            int qtyMultiple = itemPrice.itemForSale().getCount();
            int qtyAvailable = itemInContainer.getCount() / qtyMultiple;
            if (qtyAvailable > 0) {
                itemPrices.put(itemPrice, qtyAvailable);
            }
        }

        if (itemPrices.isEmpty()) {
            return;
        }

        // Build a list of menu items that the tourist wants to order.
        List<ItemPrice> order = new ArrayList<>();

        // Decide how many items to look for (i.e. how hungry are they?).
        // Most likely they will want 3 items.
        // Commonly, but less frequently, it will be 2 or 4 items.
        // Rarely, but on occasion, it will be 1 or 5 items.
        int desiredItems = Mth.clamp((int) Math.round(3 + (this.tourist.getRandom().nextGaussian() * 0.75)), 1, 5);

        for (int f = 1; f <= desiredItems; f++) {
            if (itemPrices.isEmpty()) {
                break;
            }

            // TODO: Look for items of particular interest to this tourist.

            // If no specific item of interest was found, look for something else to eat.
            int selectedIndex = this.tourist.getRandom().nextInt(itemPrices.size());
            Map.Entry<ItemPrice, Integer> selectedEntry = null;
            Iterator<Map.Entry<ItemPrice, Integer>> iterator = itemPrices.entrySet().iterator();
            for (int i = 0; i <= selectedIndex; i++) {
                selectedEntry = iterator.next();
            }
            ItemPrice itemBuyPrice = selectedEntry.getKey();

            ItemStack itemToBuy = itemBuyPrice.itemForSale();
            SimpleContainer inventory = this.tourist.getInventory();

            if ((ALLOW_MULTIPLE_PURCHASE_OF_SAME_MENU_ITEM || !order.contains(itemBuyPrice)) && inventory.canAddItem(itemToBuy)) {
                float itemValue = TouristEconomy.getEmeraldEquivalent(itemBuyPrice.cost());
                if (itemValue <= allowance) {
                    TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                            this,
                            "{} is buying {} {} from menu",
                            this.tourist.getName().getString(),
                            itemToBuy.getCount(),
                            itemToBuy.getItem().getName().getString()
                    );

                    // To make sure they can pay for and have room for each item they want,
                    // add the menu item to their inventory and keep track of how this will affect their allowance.
                    inventory.addItem(itemToBuy);
                    allowance -= itemValue;

                    // Add its price to their order.
                    order.add(itemBuyPrice);

                    // Adjust the list of items available to order.
                    if (selectedEntry.getValue() <= 1) {
                        // Tourist bought last of item.
                        itemPrices.remove(itemBuyPrice);
                    } else {
                        selectedEntry.setValue(selectedEntry.getValue() - 1);
                    }
                }
            }
        }

        // Move order items from pantry to their shopping bag for paying later.
        for (ItemPrice itemPrice : order) {
            ItemStack menuItem = itemPrice.itemForSale();
            diningExperienceBlockEntity.removeItemStackFromTargetContainers(serverLevel, menuItem);

            // Add menu item's item price to tourist's shopping bag.
            this.tourist.addToShoppingBag(itemPrice);
        }

        // Update tourist's allowance at the experience.
        this.tourist.getMind().updateExperienceVisitAllowance(allowance);
    }

    private void payForItems(ServerLevel serverLevel) {
        boolean paymentCompleted = false;
        if (serverLevel.getBlockEntity(this.diningExperiencePos) instanceof AbstractExperienceBlockEntity experienceBlockEntity) {
            for (ItemPrice purchase : this.tourist.getShoppingBag()) {
                if (experienceBlockEntity.tryDepositPayment(purchase.cost())) {
                    TourismManager.recordTouristPurchase(purchase);
                    float itemValue = (int) TouristEconomy.getEmeraldEquivalent(purchase.cost());
                    this.tourist.getMind().spendBudget(itemValue);
                    this.tourist.removeFromShoppingBag(purchase);
                    paymentCompleted = true;
                } else {
                    paymentCompleted = false;
                    break;
                }
            }
        }

        if (paymentCompleted) {
            serverLevel.playSound(null, this.diningExperiencePos, ModSounds.CASH_REGISTER, SoundSource.NEUTRAL);
            this.tourist.clearShoppingBag();
            this.tourist.getMind().updateExperienceVisitResult(VisitResult.GOOD);
        } else {
            this.tourist.getMind().updateExperienceVisitResult(VisitResult.PAYMENT_FAILED);
        }
    }

    private void sit(ServerLevel serverLevel, BlockState blockState) {
        SeatEntity seat = SeatEntity.create(serverLevel, this.actionPos);
        this.tourist.snapTo(seat.position());

        if (serverLevel.addFreshEntity(seat) && this.tourist.startRiding(seat)) {
            this.seat = seat;
            serverLevel.setBlockAndUpdate(this.actionPos, blockState.setValue(SeatBlock.OCCUPIED, true));
            TouristEntity.logGoalActivity(Verbosity.LEVEL_1_DIAGNOSTICS,
                    this,
                    "{} sitting at seat",
                    this.tourist.getName().getString()
            );
        } else {
            TouristEntity.logGoalActivity(Verbosity.GAMEPLAY_WARNINGS,
                    this,
                    "{} could not sit at seat",
                    this.tourist.getName().getString()
            );
            seat.discard();
        }
    }

    private void stand() {
        if (this.seat != null && this.tourist.getVehicle() == this.seat) {
            this.tourist.stopRiding();
            ServerLevel serverLevel = getServerLevel(this.tourist);
            BlockState blockState = serverLevel.getBlockState(this.actionPos);
            if (blockState.getBlock() instanceof SeatBlock) {
                serverLevel.setBlockAndUpdate(this.actionPos, blockState.setValue(SeatBlock.OCCUPIED, false));
            }
            TouristEntity.logGoalActivity(Verbosity.LEVEL_1_DIAGNOSTICS,
                    this,
                    "{} stopped sitting",
                    this.tourist.getName().getString()
            );
        }
    }
}
