package org.bensam.touristry.entity.goal;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.ModSounds;
import org.bensam.touristry.block.entity.AbstractExperienceBlockEntity;
import org.bensam.touristry.block.entity.ShoppingExperienceBlockEntity;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.tourism.TourismManager;
import org.bensam.touristry.tourism.TouristEconomy;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.ExperienceVisit;
import org.bensam.touristry.tourism.experience.ItemPrice;
import org.bensam.touristry.tourism.experience.TouristExperience;

import java.util.*;

public class ShoppingExperienceGoal extends LookAtTargetGoal {
    private static final float CHANCE_TO_WANT_RANDOM_ITEM = 0.1F;

    private final TouristEntity tourist;
    private final boolean isPurchaseCounter;
    private final BlockPos shoppingExperiencePos;
    private final BlockPos targetPos;
    private final int durationAtTarget;
    private final int adjustedTimeAtTarget;
    private int tickCount;

    public ShoppingExperienceGoal(TouristEntity tourist, GoalType goalType, BlockPos shoppingExperiencePos, BlockPos targetPos, int startingTickCount, int timeAtTarget) {
        super(tourist, Vec3.atCenterOf(targetPos), true, true, false);
        this.tourist = tourist;
        this.isPurchaseCounter = goalType == GoalType.PAY;
        this.shoppingExperiencePos = shoppingExperiencePos;
        this.targetPos = targetPos;
        this.tickCount = this.adjustedTickDelay(startingTickCount);
        this.adjustedTimeAtTarget = (this.isPurchaseCounter && this.tourist.getShoppingBag().isEmpty()) ? 0 : this.adjustedTickDelay(timeAtTarget);
        this.durationAtTarget = this.adjustedTimeAtTarget == 0 ? 0 : Math.max(0, timeAtTarget - startingTickCount);
    }

    @Override
    public void start() {
        super.start();

        ExperienceVisit visit = this.tourist.getMind().getExperienceVisit();

        if (this.isPurchaseCounter) {
            Component experienceName = Component.literal("unknown experience");
            if (visit != null) {
                TouristExperience experience = TourismManager.getTouristExperienceById(visit.experienceUUID());
                if (experience != null) {
                    experienceName = experience.getDisplayName();
                }
            }
            TouristEntity.logGoalActivity(Verbosity.MINOR_EVENTS,
                    this,
                    "{} is paying for {} items at {} for {} ticks",
                    this.tourist.getName().getString(),
                    this.tourist.getShoppingBag().size(),
                    experienceName.getString(),
                    this.durationAtTarget
            );
        } else {
            Container container = AbstractExperienceBlockEntity.getTargetContainer(getServerLevel(this.tourist), this.targetPos);
            if (container != null) {
                container.startOpen(this.tourist);
                this.tourist.setOpenContainer(this.targetPos);
            }

            float allowance = 0;
            if (visit != null) {
                allowance = visit.budgetRemaining();
            }
            TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                    this,
                    "{} is shopping at target with a budget of {} for {} ticks",
                    this.tourist.getName().getString(),
                    allowance,
                    this.durationAtTarget
            );
        }
    }

    @Override
    public void stop() {
        super.stop();

        Container container = AbstractExperienceBlockEntity.getTargetContainer(getServerLevel(this.tourist), this.targetPos);
        if (container != null) {
            container.stopOpen(this.tourist);
            this.tourist.setOpenContainer(null);
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.tickCount++;
        ServerLevel serverLevel = getServerLevel(this.tourist);

        if (this.tickCount >= this.adjustedTimeAtTarget) {
            if (this.isPurchaseCounter) {
                if (!this.tourist.getShoppingBag().isEmpty()) {
                    // Pay for items in shopping bag.
                    this.payForItems(serverLevel);
                }
            } else {
                // Make purchase decision.
                this.makePurchaseDecision(serverLevel);
            }

            // Mark finished at this target.
            this.tourist.getMind().finishTargetGoal(serverLevel);
        }
    }

    private void makePurchaseDecision(ServerLevel serverLevel) {
        ExperienceVisit visit = this.tourist.getMind().getExperienceVisit();
        if (visit == null || !(serverLevel.getBlockEntity(this.shoppingExperiencePos) instanceof ShoppingExperienceBlockEntity shoppingExperienceBlockEntity)) {
            return;
        }

        float allowance = visit.budgetRemaining();
        boolean hasReacted = false;

        // Gather all items in target container.
        Container targetContainer = AbstractExperienceBlockEntity.getTargetContainer(serverLevel, this.targetPos);
        if (targetContainer == null) {
            return;
        }

        List<ItemStack> itemsInContainer = AbstractExperienceBlockEntity.getTargetContainerContents(serverLevel, targetContainer, null);
        if (itemsInContainer.isEmpty()) {
            return;
        }

        // Fetch item prices and their quantity available in the container.
        HashMap<ItemPrice, Integer> itemPrices = new HashMap<>();
        for (ItemStack itemInContainer : itemsInContainer) {
            ItemPrice itemPrice = shoppingExperienceBlockEntity.getItemPrice(itemInContainer);
            int qtyMultiple = itemPrice.itemForSale().getCount();
            int qtyAvailable = itemInContainer.getCount() / qtyMultiple;
            if (qtyAvailable > 0) {
                itemPrices.put(itemPrice, qtyAvailable);
            }
        }

        if (itemPrices.isEmpty()) {
            return;
        }

        List<ItemPrice> shoppingBag = this.tourist.getShoppingBag();

        // Build a shopping cart of new items that the tourist wants to buy.
        List<ItemPrice> newItemsForBag = new ArrayList<>();

        // Look for items of interest to this tourist.
        for (Map.Entry<ItemPrice, Integer> entry : itemPrices.entrySet()) {
            ItemPrice itemPrice = entry.getKey();
            ItemStack itemForSale = itemPrice.itemForSale();
            // TODO: Check fairness of price, too.
            if (!shoppingBag.contains(itemPrice) && tourist.getMind().isItemOfInterest(itemForSale)) {
                int qtyAvailable = entry.getValue();
                // TODO: Use qtyAvailable to consider buying more than 1 quantity.
                float itemValue = TouristEconomy.getEmeraldEquivalent(itemPrice.cost());
                if (itemValue <= allowance) {
                    newItemsForBag.add(itemPrice); // only buying 1 quantity for now
                    allowance -= itemValue;
                    this.tourist.playSound(SoundEvents.VILLAGER_CELEBRATE);
                    hasReacted = true;
                    break;
                } else if (!hasReacted) {
                    this.tourist.playSound(ModSounds.TOURIST_WHAT);
                    hasReacted = true;
                }
            }
        }

        // If no specific item of interest was found, there's still a chance they might want something they see.
        if (newItemsForBag.isEmpty() && this.tourist.getRandom().nextFloat() < CHANCE_TO_WANT_RANDOM_ITEM) {
            int selectedIndex = this.tourist.getRandom().nextInt(itemPrices.size());
            Map.Entry<ItemPrice, Integer> selectedEntry = null;
            Iterator<Map.Entry<ItemPrice, Integer>> iterator = itemPrices.entrySet().iterator();
            for (int i = 0; i <= selectedIndex; i++) {
                selectedEntry = iterator.next();
            }
            ItemPrice itemToBuy = selectedEntry.getKey();

            if (!shoppingBag.contains(itemToBuy)) {
                TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                        this,
                        "{} found random item of interest: {}",
                        this.tourist.getName().getString(),
                        itemToBuy.itemForSale().getItem().getName().getString()
                );

                int qtyAvailable = selectedEntry.getValue();
                // TODO: Use qtyAvailable to consider buying more than 1 quantity.
                float itemValue = TouristEconomy.getEmeraldEquivalent(itemToBuy.cost());
                if (itemValue <= allowance) {
                    newItemsForBag.add(itemToBuy); // only buying 1 quantity for now
                    allowance -= itemValue;
                }
            }
        }

        // Move items to buy from container to tourist's shopping bag.
        for (ItemPrice purchase : newItemsForBag) {
            if (targetContainer.iterator() instanceof Container.ContainerIterator it) {
                ItemStack itemBuying = purchase.itemForSale();
                int countBuying = itemBuying.getCount();
                TouristEntity.logGoalActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                        this,
                        "{} is adding {} {} to shopping bag",
                        this.tourist.getName().getString(),
                        countBuying,
                        itemBuying.getItem().getName().getString()
                );

                // Find item to buy in container and reduce its quantity by purchase count.
                boolean changed = false;
                while (it.hasNext()) {
                    ItemStack itemInContainer = it.next();
                    if (!itemInContainer.isEmpty() && ItemStack.isSameItemSameComponents(itemInContainer, itemBuying)) {
                        int shrinkBy = Math.min(countBuying, itemInContainer.getCount());
                        itemInContainer.shrink(shrinkBy);
                        countBuying -= shrinkBy;
                        changed = true;

                        if (countBuying <= 0) {
                            break;
                        }
                    }
                }
                if (changed) {
                    targetContainer.setChanged();
                }

                // Add item to buy to tourist's shopping bag.
                this.tourist.addToShoppingBag(purchase);
            }
        }

        // Update tourist's allowance at the experience.
        this.tourist.getMind().updateExperienceVisitAllowance(allowance);
    }

    private void payForItems(ServerLevel serverLevel) {
        boolean paymentCompleted = false;
        if (serverLevel.getBlockEntity(this.targetPos) instanceof AbstractExperienceBlockEntity experienceBlockEntity) {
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
            serverLevel.playSound(null, this.targetPos, ModSounds.CASH_REGISTER, SoundSource.NEUTRAL);
            this.tourist.clearShoppingBag();
            this.tourist.getMind().updateExperienceVisitResult(VisitResult.GOOD);
        } else {
            this.tourist.dropAll();
            this.tourist.getMind().updateExperienceVisitResult(VisitResult.PAYMENT_FAILED);
        }
    }
}
