package org.bensam.touristry.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.bensam.touristry.ModBlockEntities;
import org.bensam.touristry.ModComponents;
import org.bensam.touristry.block.AbstractExperienceBlock;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.entity.goal.ShoppingExperienceGoal;
import org.bensam.touristry.menu.ShoppingExperienceMenu;
import org.bensam.touristry.tourism.experience.ExperienceTarget;
import org.bensam.touristry.tourism.experience.ExperienceVisit;
import org.bensam.touristry.tourism.experience.ItemPrice;
import org.bensam.touristry.tourism.experience.TouristExperience;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class ShoppingExperienceBlockEntity extends AbstractExperienceBlockEntity {
    public static final int IDEAL_TARGET_APPROACH_DISTANCE = 1; // Tourist should try to stand this far away for shopping targets
    public static final int MAX_TARGET_APPROACH_DISTANCE = 4; // Skip target if tourist can't get closer than this distance
    public static final int MAX_RANGE_TO_TARGET = 100;
    public static final int MIN_TICKS_AT_TARGET = 60;
    public static final int MAX_TICKS_AT_TARGET = 100;
    public static final int MIN_WAIT_AFTER_ARRIVAL_TICKS = 5;
    public static final int MAX_WAIT_AFTER_ARRIVAL_TICKS = 20;
    public static final int TICKS_AT_BLOCK_WHEN_PURCHASING = 40;
    public static final int PAYMENT_SLOT_SIZE = 9;

    private ItemStack defaultCost = ItemStack.EMPTY;
    private LinkedHashMap<ItemStackKey, ItemPrice> itemPrices;

    public ShoppingExperienceBlockEntity(BlockPos blockPos, BlockState blockState) {
        super(ModBlockEntities.SHOPPING_EXPERIENCE.get(), blockPos, blockState, PAYMENT_SLOT_SIZE);

        this.itemPrices = new LinkedHashMap<>();

        if (this.defaultCost.isEmpty()) {
            this.defaultCost = new ItemStack(Items.EMERALD);
        }
    }

    @Override
    public boolean canSpendBudgetHere() {
        return true;
    }

    @Override
    public @Nullable Goal createGoalForTarget(TouristEntity tourist, ServerLevel serverLevel, ExperienceTarget target) {
        int ticksAtBlock = 0;
        boolean isPayingHere = target.pos().equals(this.getBlockPos());

        // Determine how long the tourist will visibly pause at the target while making a purchase decision.
        if (isPayingHere) {
            ticksAtBlock = TICKS_AT_BLOCK_WHEN_PURCHASING;
        } else {
            // Gather all items in target container.
            List<ItemStack> itemsInContainer = AbstractExperienceBlockEntity.getTargetContainerContents(serverLevel, target.pos(), null);
            int numItemsInTargetContainer = itemsInContainer.size();
            int minTicksAtTarget = Math.min((numItemsInTargetContainer + 1) * 15, MIN_TICKS_AT_TARGET);
            if (minTicksAtTarget < MIN_TICKS_AT_TARGET) {
                // If there are only a few, keep the visit short.
                ticksAtBlock = minTicksAtTarget;
            } else {
                ticksAtBlock = tourist.getRandom().nextIntBetweenInclusive(minTicksAtTarget, MAX_TICKS_AT_TARGET);
            }
        }

        return new ShoppingExperienceGoal(
                tourist,
                this.getBlockPos(),
                target.pos(),
                tourist.getTicksAtCurrentTarget(),
                ticksAtBlock,
                isPayingHere);
    }

    @Override
    protected AbstractContainerMenu createMenu(int i, Inventory inventory) {
        return new ShoppingExperienceMenu(i, inventory, this, this.data, ContainerLevelAccess.create(this.level, this.getBlockPos()));
    }

    @Override
    public Direction getApproachFromDirection() {
        BlockState blockState = this.getBlockState();
        if (blockState.hasProperty(AbstractExperienceBlock.FACING)) {
            return blockState.getValue(AbstractExperienceBlock.FACING).getOpposite();
        }
        return Direction.NORTH;
    }

    public ItemStack getDefaultCost() {
        return this.defaultCost.copy();
    }

    @Override
    public Component getDefaultName() {
        return Component.translatable("block.touristry.shopping_experience");
    }

    public @Nullable ItemPrice getItemPrice(int index) {
        List<ItemPrice> itemPriceList = this.getItemPrices();

        if (index >= 0 && index < itemPriceList.size()) {
            return itemPriceList.get(index);
        }
        return null;
    }

    public @NonNull ItemPrice getItemPrice(ItemStack itemStack) {
        ItemPrice itemPrice = this.lookupItemPriceFor(itemStack);
        if (itemPrice != null && itemPrice.cost() != null) {
            return itemPrice;
        }

        return new ItemPrice(itemStack.copyWithCount(1), this.getDefaultCost());
    }

    public List<ItemPrice> getItemPrices() {
        return this.itemPrices.values().stream()
                .sorted(ItemPrice.DISPLAY_ORDER)
                .toList();
    }

    @Override
    public int getMaxRangeToTarget() {
        return MAX_RANGE_TO_TARGET;
    }

    @Override
    public int getMinWaitAfterArrivalTicks() {
        return MIN_WAIT_AFTER_ARRIVAL_TICKS;
    }

    @Override
    public int getMaxWaitAfterArrivalTicks() {
        return MAX_WAIT_AFTER_ARRIVAL_TICKS;
    }

    @Override
    public int getPaymentSlotSize() {
        return PAYMENT_SLOT_SIZE;
    }

    @Override
    public int getTargetIdealApproachDistance() {
        return IDEAL_TARGET_APPROACH_DISTANCE;
    }

    @Override
    public int getTargetMaxApproachDistance() {
        return MAX_TARGET_APPROACH_DISTANCE;
    }

    @Override
    public List<ExperienceTarget> getTargetsForVisit(TouristEntity tourist, ServerLevel serverLevel) {
        List<ExperienceTarget> targets = super.getTargetsForVisit(tourist, serverLevel);

        if (!targets.isEmpty()) {
            // Add shopping experience block entity as last target so that tourists can return here to pay for items.
            targets.add(new ExperienceTarget(
                    this.getBlockPos(),
                    this.getApproachFromDirection(),
                    null,
                    serverLevel.getDayTime(),
                    "",
                    null
            ));
        }

        return targets;
    }

    public int importItemsFromTargets(ServerLevel serverLevel) {
        int numAdded = 0;

        this.pruneInvalidTargets(serverLevel);

        for (ExperienceTarget target : this.targets) {
            if (target.isBlock()) {
                Container container = AbstractExperienceBlockEntity.getTargetContainer(serverLevel, target.pos());
                if (container != null) {
                    if (container.iterator() instanceof ContainerIterator it) {
                        while (it.hasNext()) {
                            ItemStack itemInContainer = it.next();
                            if (!itemInContainer.isEmpty()) {
                                ItemStack copyOfItem = itemInContainer.copyWithCount(1);
                                if (copyOfItem.isDamageableItem()) {
                                    copyOfItem.setDamageValue(0);
                                }
                                ItemPrice itemPrice = new ItemPrice(copyOfItem, this.getDefaultCost());
                                if (this.itemPrices.putIfAbsent(new ItemStackKey(copyOfItem), itemPrice) == null) {
                                    numAdded++;
                                }
                            }
                        }
                    }
                }
            }
        }

        if (numAdded > 0) {
            this.setChanged();
        }

        return numAdded;
    }

    @Override
    protected boolean isTargetValid(ServerLevel serverLevel, ExperienceTarget target) {
        // Check entity targets.
        if (target.isEntity()) {
            // There are currently no valid shopping entities.
            return false;
        }

        // Check if block still exists and is valid for shopping.
        BlockEntity blockEntity = serverLevel.getBlockEntity(target.pos());
        return blockEntity instanceof Container && !(blockEntity instanceof TouristExperience);
    }

    public @Nullable ItemPrice lookupItemPriceFor(ItemStack itemStack) {
        return this.itemPrices.get(new ItemStackKey(itemStack));
    }

    @Override
    public ExperienceVisit prepareToLeaveEarly(@NonNull ExperienceVisit visit) {
        if (visit.remainingTargets().isEmpty()) {
            return visit;
        }

        List<ExperienceTarget> updatedTargets = new ArrayList<>();
        boolean haveAddedCurrentTarget = false;
        for (ExperienceTarget target : visit.remainingTargets()) {
            if (!haveAddedCurrentTarget || target.pos().equals(this.getBlockPos())) {
                updatedTargets.add(target);
                haveAddedCurrentTarget = true;
            }
        }

        return visit.withTargets(updatedTargets);
    }

    public boolean removeItemPrice(@NonNull ItemPrice itemPrice) {
        boolean removed = this.itemPrices.remove(new ItemStackKey(itemPrice.itemForSale())) != null;
        if (removed) {
            this.setChanged();
        }
        return removed;
    }

    public void removeAllItemPrices() {
        if (!this.itemPrices.isEmpty()) {
            this.itemPrices.clear();
            this.setChanged();
        }
    }

    public void removeDefaultItemPrices() {
        ItemStack defaultCost = this.getDefaultCost();
        Iterator<Map.Entry<ItemStackKey, ItemPrice>> iterator = this.itemPrices.entrySet().iterator();
        boolean removed = false;

        while (iterator.hasNext()) {
            Map.Entry<ItemStackKey, ItemPrice> entry = iterator.next();
            ItemPrice price = entry.getValue();

            if (price.itemForSale().getCount() > 1) {
                continue;
            }

            if (price.cost() == null || ItemStack.matches(price.cost(), defaultCost)) {
                iterator.remove();
                removed = true;
            }
        }

        if (removed) {
            this.setChanged();
        }
    }

    public void resetDefaultCost() {
        this.defaultCost = new ItemStack(Items.EMERALD);
        this.setChanged();
    }

    public void setDefaultCost(ItemStack itemStack) {
        this.defaultCost = itemStack.copy();
        this.setChanged();
    }

    public void updateItemPrice(@NonNull ItemPrice itemPrice) {
        this.itemPrices.put(new ItemStackKey(itemPrice.itemForSale()), itemPrice);
        this.setChanged();
    }

    //region Persistence Methods
    @Override
    protected void loadAdditional(ValueInput valueInput) {
        super.loadAdditional(valueInput);

        this.defaultCost = valueInput.read("DefaultCost", ItemStack.OPTIONAL_CODEC).orElse(this.defaultCost);
        this.itemPrices = valueInput.read("ItemPrices", ItemPrice.MAP_CODEC).orElse(new LinkedHashMap<>());
    }

    @Override
    protected void saveAdditional(ValueOutput valueOutput) {
        super.saveAdditional(valueOutput);

        valueOutput.store("DefaultCost", ItemStack.OPTIONAL_CODEC, this.defaultCost);
        valueOutput.store("ItemPrices", ItemPrice.MAP_CODEC, this.itemPrices);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter dataComponentGetter) {
        super.applyImplicitComponents(dataComponentGetter);

        // Restore additional components when BlockItem is placed as a Block/Block Entity.
        this.defaultCost = dataComponentGetter.getOrDefault(ModComponents.TOURIST_EXPERIENCE_ITEM_DEFAULT_COST, this.defaultCost);
        this.itemPrices = dataComponentGetter.getOrDefault(ModComponents.TOURIST_EXPERIENCE_ITEM_PRICES, new LinkedHashMap<>());
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);

        // Collect additional components to save in components container in BlockItem when block breaks.
        builder.set(ModComponents.TOURIST_EXPERIENCE_ITEM_DEFAULT_COST, this.defaultCost.copy());

        if (!this.itemPrices.isEmpty()) {
            builder.set(ModComponents.TOURIST_EXPERIENCE_ITEM_PRICES, this.itemPrices);
        }
    }

    @Override
    public void removeComponentsFromTag(ValueOutput valueOutput) {
        super.removeComponentsFromTag(valueOutput);

        // Remove raw tag entries for data that is carried by custom components in the block item form.
        valueOutput.discard("DefaultCost");
        valueOutput.discard("ItemPrices");
    }
    //endregion
}
