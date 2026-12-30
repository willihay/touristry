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
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.ModBlockEntities;
import org.bensam.touristry.ModComponents;
import org.bensam.touristry.block.AbstractExperienceBlock;
import org.bensam.touristry.block.SeatBlock;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.entity.TouristItemInterest;
import org.bensam.touristry.entity.goal.DiningExperienceGoal;
import org.bensam.touristry.entity.goal.GoalType;
import org.bensam.touristry.menu.DiningExperienceMenu;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.*;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class DiningExperienceBlockEntity extends AbstractExperienceBlockEntity {
    public static final int MAX_TARGET_APPROACH_DISTANCE = 4; // Skip target if tourist can't get closer than this distance
    public static final int MIN_WAIT_AFTER_ARRIVAL_TICKS = 40;
    public static final int MAX_WAIT_AFTER_ARRIVAL_TICKS = 100;
    public static final int MIN_TICKS_CHOOSING_FOOD_AT_COUNTER = 80;
    public static final int MAX_TICKS_CHOOSING_FOOD_AT_COUNTER = 200;
    public static final int MIN_TICKS_EATING_FOOD = 500;
    public static final int MAX_TICKS_EATING_FOOD = 1500;
    public static final int TICKS_AT_BLOCK_WHEN_PAYING = 60;
    public static final int PAYMENT_SLOT_SIZE = 9;
    private static final int[] PANTRY_TARGET_OVERLAY_COLORS = { 0xFFFFC814, 0xFF91C0FF };

    private ItemStack defaultCost = ItemStack.EMPTY;
    private LinkedHashMap<ItemStackKey, ItemPrice> menuPrices;
    private List<ExperienceTarget> pantryTargets;

    public DiningExperienceBlockEntity(BlockPos blockPos, BlockState blockState) {
        super(ModBlockEntities.DINING_EXPERIENCE.get(), blockPos, blockState, PAYMENT_SLOT_SIZE);

        this.menuPrices = new LinkedHashMap<>();
        this.pantryTargets = new ArrayList<>();

        if (this.defaultCost.isEmpty()) {
            this.defaultCost = new ItemStack(Items.EMERALD);
        }
    }

    @Override
    protected boolean addTarget(ServerLevel serverLevel, ExperienceTarget target) {
        if (this.isPantryBlock(serverLevel, target.pos())) {
            this.pantryTargets.add(target);
            this.setChanged();
            return true;
        }

        return super.addTarget(serverLevel, target);
    }

    @Override
    public boolean canSpendBudgetHere() {
        return true;
    }

    @Override
    public @Nullable Goal createGoalForTarget(TouristEntity tourist, ServerLevel serverLevel, ExperienceTarget target, int targetsCompleted, int totalTargets) {
        GoalType goalType;
        Vec3 lookAtPos = Vec3.atCenterOf(target.pos().above());
        int ticksAtTarget;

        if (target.pos().equals(this.getBlockPos())) {
            if (targetsCompleted == 0) {
                goalType = GoalType.ORDER;
                if (totalTargets == 1) {
                    ticksAtTarget = tourist.getRandom().nextIntBetweenInclusive(MIN_TICKS_CHOOSING_FOOD_AT_COUNTER, MAX_TICKS_CHOOSING_FOOD_AT_COUNTER);
                } else {
                    ticksAtTarget = tourist.getRandom().nextIntBetweenInclusive(MIN_WAIT_AFTER_ARRIVAL_TICKS, MAX_WAIT_AFTER_ARRIVAL_TICKS);
                }
            } else {
                goalType = GoalType.PAY;
                ticksAtTarget = TICKS_AT_BLOCK_WHEN_PAYING;
            }
        } else {
            goalType = GoalType.EAT;
            // Calculate the table position to look at, assuming the target is a seat.
            BlockState seatState = serverLevel.getBlockState(target.pos());
            if (seatState.getBlock() instanceof SeatBlock) {
                Direction lookDirection = seatState.getValue(SeatBlock.FACING);
                lookAtPos = Vec3.atCenterOf(target.pos().relative(lookDirection).above());
            }
            ticksAtTarget = tourist.getRandom().nextIntBetweenInclusive(MIN_TICKS_EATING_FOOD, MAX_TICKS_EATING_FOOD);
        }

        return new DiningExperienceGoal(
                tourist,
                goalType,
                this.getBlockPos(),
                target.pos(),
                lookAtPos,
                tourist.getTicksAtCurrentTarget(),
                ticksAtTarget
        );
    }

    @Override
    protected AbstractContainerMenu createMenu(int i, Inventory inventory) {
        return new DiningExperienceMenu(i, inventory, this, this.data, ContainerLevelAccess.create(this.level, this.getBlockPos()));
    }

    @Override
    public Direction getApproachFromDirection() {
        BlockState blockState = this.getBlockState();
        if (blockState.hasProperty(AbstractExperienceBlock.FACING)) {
            return blockState.getValue(AbstractExperienceBlock.FACING).getOpposite();
        }
        return Direction.NORTH;
    }

    @Override
    public int getConcurrentCapacity() {
        return 2 + super.getConcurrentCapacity(); // dining experiences can comfortably serve at least 2 take-out customers at a time, plus the number of seats they have
    }

    public List<ItemStack> getContentsOfAllPantryContainers(ServerLevel serverLevel, @Nullable TouristItemInterest matchingInterest) {
        List<ItemStack> contents = new ArrayList<>();

        for (ExperienceTarget target : this.pantryTargets) {
            getTargetContainerContents(serverLevel, contents, target.pos(), matchingInterest);
        }

        return contents;
    }

    public ItemStack getDefaultCost() {
        return this.defaultCost.copy();
    }

    @Override
    public Component getDefaultName() {
        return Component.translatable("block.touristry.dining_experience");
    }

    public @Nullable ItemPrice getMenuPrice(int index) {
        List<ItemPrice> menuPriceList = this.getMenuPrices();

        if (index >= 0 && index < menuPriceList.size()) {
            return menuPriceList.get(index);
        }
        return null;
    }

    public @NonNull ItemPrice getMenuPrice(ItemStack itemStack) {
        ItemPrice menuPrice = this.lookupItemPriceFor(itemStack);
        if (menuPrice != null && menuPrice.cost() != null) {
            return menuPrice;
        }

        return new ItemPrice(itemStack.copyWithCount(1), this.getDefaultCost());
    }

    public List<ItemPrice> getMenuPrices() {
        return this.menuPrices.values().stream()
                .sorted(ItemPrice.DISPLAY_ORDER)
                .toList();
    }

    public List<TargetView> getPantryTargetViews(ServerLevel serverLevel) {
        return this.getTargetViews(serverLevel, this.pantryTargets, PANTRY_TARGET_OVERLAY_COLORS[0]);
    }

    @Override
    public int getPaymentSlotSize() {
        return PAYMENT_SLOT_SIZE;
    }

    @Override
    public int getMaxApproachDistanceToTarget() {
        return MAX_TARGET_APPROACH_DISTANCE;
    }

    @Override
    public List<TargetOverlayView> getTargetOverlayViews(ServerLevel serverLevel) {
        // Get seating target overlays.
        List<TargetOverlayView> overlayViews = super.getTargetOverlayViews(serverLevel);

        // Add pantry target overlays to seating target overlays.
        overlayViews.addAll(this.getTargetOverlayViews(
                serverLevel,
                this.pantryTargets,
                PANTRY_TARGET_OVERLAY_COLORS[0],
                PANTRY_TARGET_OVERLAY_COLORS[1]));

        return overlayViews;
    }

    @Override
    public List<ExperienceTarget> getTargetsForVisit(TouristEntity tourist, ServerLevel serverLevel) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return Collections.emptyList();
        }

        List<ExperienceTarget> targetList = new ArrayList<>();
        this.pruneInvalidTargets(serverLevel);

        // Add dining experience block as first target so that tourists either order here or pause here before continuing on to their seat.
        targetList.add(new ExperienceTarget(
                this.getBlockPos(),
                this.getApproachFromDirection(),
                null,
                serverLevel.getDayTime(),
                "",
                null
        ));

        if (tourist.getMind().wantsSeatAtDiningExperience()) {
            // Try to reserve a seat.
            ExperienceTarget reservation = this.makeReservation(tourist);

            // Add the seating reservation as the first target, if applicable.
            // If there's no reservation, tourist will try to buy food "at the counter" (from the dining experience).
            if (reservation != null) {
                targetList.add(reservation);

                // Tourists finish their dining experience at the block entity to pay for their food.
                targetList.add(new ExperienceTarget(
                        this.getBlockPos(),
                        this.getApproachFromDirection(),
                        null,
                        serverLevel.getDayTime(),
                        "",
                        null
                ));
            }
        }

        return targetList;
    }

    @Override
    public boolean hasTarget(ServerLevel serverLevel, BlockPos blockPos) {
        if (this.isPantryBlock(serverLevel, blockPos)) {
            return this.hasTarget(serverLevel, blockPos, this.pantryTargets);
        }
        return super.hasTarget(serverLevel, blockPos);
    }

    public int importItemsFromPantry(ServerLevel serverLevel) {
        int numAdded = 0;

        this.pruneInvalidTargets(serverLevel);

        for (ExperienceTarget target : this.pantryTargets) {
            if (target.isBlock()) {
                Container container = AbstractExperienceBlockEntity.getTargetContainer(serverLevel, target.pos());
                if (container != null) {
                    if (container.iterator() instanceof ContainerIterator it) {
                        while (it.hasNext()) {
                            ItemStack itemInContainer = it.next();
                            if (!itemInContainer.isEmpty() && TouristItemInterest.FOOD.isAMatch(itemInContainer, serverLevel)) {
                                ItemStack copyOfItem = itemInContainer.copyWithCount(1);
                                if (copyOfItem.isDamageableItem()) {
                                    copyOfItem.setDamageValue(0);
                                }
                                ItemPrice itemPrice = new ItemPrice(copyOfItem, this.getDefaultCost());
                                if (this.menuPrices.putIfAbsent(new ItemStackKey(copyOfItem), itemPrice) == null) {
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
    public boolean isDiningExperience() {
        return true;
    }

    protected boolean isPantryBlock(ServerLevel serverLevel, BlockPos pos) {
        BlockEntity blockEntity = serverLevel.getBlockEntity(pos);
        return blockEntity instanceof Container && !(blockEntity instanceof TouristExperience);
    }

    protected boolean isSeatingBlock(ServerLevel serverLevel, BlockPos pos) {
        BlockState blockState = serverLevel.getBlockState(pos);
        return blockState.getBlock() instanceof SeatBlock;
    }

    @Override
    protected boolean isTargetValid(ServerLevel serverLevel, ExperienceTarget target) {
        // Check entity targets.
        if (target.isEntity()) {
            // There are currently no valid pantry entities.
            return false;
        }

        // Check if block is valid as a seat.
        if (this.isSeatingBlock(serverLevel, target.pos())) {
            return true;
        }

        // Check if block is valid as a food pantry.
        return this.isPantryBlock(serverLevel, target.pos());
    }

    public @Nullable ItemPrice lookupItemPriceFor(ItemStack itemStack) {
        return this.menuPrices.get(new ItemStackKey(itemStack));
    }

    public boolean movePantryTarget(int fromIndex, int toIndex) {
        return this.moveTarget(fromIndex, toIndex, this.pantryTargets);
    }

    @Override
    public ExperienceVisit onLostTravelingToTarget(@NonNull ExperienceVisit visit) {
        // If tourist gets lost traveling either to their seat OR back to the dining experience to pay for their visit,
        // remove ALL remaining targets so that they leave without paying.
        List<ExperienceTarget> remainingTargets = new ArrayList<>();
        return visit.withTargets(remainingTargets).withResult(VisitResult.LOST);
    }

    @Override
    public void onTouristDeparture(TouristEntity tourist, ServerLevel serverLevel, boolean completed) {
        this.cancelReservation(tourist);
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

    @Override
    protected void pruneInvalidTargets(ServerLevel serverLevel) {
        this.pruneInvalidTargets(serverLevel, this.pantryTargets);
        super.pruneInvalidTargets(serverLevel);
    }

    public void removeAllMenuPrices() {
        if (!this.menuPrices.isEmpty()) {
            this.menuPrices.clear();
            this.setChanged();
        }
    }

    public void removeDefaultMenuPrices() {
        ItemStack defaultCost = this.getDefaultCost();
        Iterator<Map.Entry<ItemStackKey, ItemPrice>> iterator = this.menuPrices.entrySet().iterator();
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

    public boolean removeMenuPrice(@NonNull ItemPrice menuPrice) {
        boolean removed = this.menuPrices.remove(new ItemStackKey(menuPrice.itemForSale())) != null;
        if (removed) {
            this.setChanged();
        }
        return removed;
    }

    @Override
    public void removeItemStackFromTargetContainers(ServerLevel serverLevel, ItemStack itemStack) {
        this.removeItemStackFromTargetContainers(serverLevel, itemStack, this.pantryTargets);
    }

    public void removePantryTarget(int index) {
        if (index < 0 || index >= this.pantryTargets.size()) {
            return;
        }

        this.pantryTargets.remove(index);
        this.setChanged();
    }

    public void removePantryTargetCustomName(int targetIndex) {
        if (targetIndex < 0 || targetIndex >= this.pantryTargets.size()) {
            return; // invalid target index
        }

        ExperienceTarget target = this.pantryTargets.get(targetIndex);
        if (!target.customName().isEmpty()) {
            this.setTargetCustomName(targetIndex, "", this.pantryTargets);
        }
    }

    @Override
    public boolean removeTarget(ServerLevel serverLevel, BlockPos pos) {
        if (this.isPantryBlock(serverLevel, pos)) {
            return this.removeTarget(serverLevel, pos, this.pantryTargets);
        }
        return super.removeTarget(serverLevel, pos);
    }

    public void removeAllPantryTargets() {
        this.pantryTargets.clear();
        this.setChanged();
    }

    public void resetDefaultCost() {
        this.defaultCost = new ItemStack(Items.EMERALD);
        this.setChanged();
    }

    public void setDefaultCost(ItemStack itemStack) {
        this.defaultCost = itemStack.copy();
        this.setChanged();
    }

    public boolean setPantryTargetCustomName(int targetIndex, String name) {
        return this.setTargetCustomName(targetIndex, name, this.pantryTargets);
    }

    public void updateMenuPrice(@NonNull ItemPrice menuPrice) {
        this.menuPrices.put(new ItemStackKey(menuPrice.itemForSale()), menuPrice);
        this.setChanged();
    }

    //region Persistence Methods
    @Override
    protected void loadAdditional(ValueInput valueInput) {
        super.loadAdditional(valueInput);

        this.defaultCost = valueInput.read("DefaultCost", ItemStack.OPTIONAL_CODEC).orElse(this.defaultCost);
        this.menuPrices = valueInput.read("MenuPrices", ItemPrice.MAP_CODEC).orElse(new LinkedHashMap<>());
        this.pantryTargets = new ArrayList<>(valueInput.read("PantryTargets", ExperienceTarget.CODEC.listOf()).orElse(List.of()));
    }

    @Override
    protected void saveAdditional(ValueOutput valueOutput) {
        super.saveAdditional(valueOutput);

        valueOutput.store("DefaultCost", ItemStack.OPTIONAL_CODEC, this.defaultCost);
        valueOutput.store("MenuPrices", ItemPrice.MAP_CODEC, this.menuPrices);
        valueOutput.store("PantryTargets", ExperienceTarget.CODEC.listOf(), this.pantryTargets);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter dataComponentGetter) {
        super.applyImplicitComponents(dataComponentGetter);

        // Restore additional components when BlockItem is placed as a Block/Block Entity.
        this.defaultCost = dataComponentGetter.getOrDefault(ModComponents.TOURIST_EXPERIENCE_ITEM_DEFAULT_COST, this.defaultCost);
        this.menuPrices = dataComponentGetter.getOrDefault(ModComponents.TOURIST_EXPERIENCE_ITEM_PRICES, new LinkedHashMap<>());
        this.pantryTargets = new ArrayList<>(dataComponentGetter.getOrDefault(ModComponents.TOURIST_EXPERIENCE_PANTRY_TARGETS, List.of()));

        if (this.level instanceof ServerLevel serverLevel) {
            this.pruneInvalidTargets(serverLevel, this.pantryTargets);
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);

        // Collect additional components to save in components container in BlockItem when block breaks.
        builder.set(ModComponents.TOURIST_EXPERIENCE_ITEM_DEFAULT_COST, this.defaultCost.copy());

        if (!this.menuPrices.isEmpty()) {
            builder.set(ModComponents.TOURIST_EXPERIENCE_ITEM_PRICES, this.menuPrices);
        }

        if (!this.pantryTargets.isEmpty()) {
            builder.set(ModComponents.TOURIST_EXPERIENCE_PANTRY_TARGETS, List.copyOf(this.pantryTargets));
        }
    }

    @Override
    public void removeComponentsFromTag(ValueOutput valueOutput) {
        super.removeComponentsFromTag(valueOutput);

        // Remove raw tag entries for data that is carried by custom components in the block item form.
        valueOutput.discard("DefaultCost");
        valueOutput.discard("MenuPrices");
        valueOutput.discard("PantryTargets");
    }
    //endregion
}
