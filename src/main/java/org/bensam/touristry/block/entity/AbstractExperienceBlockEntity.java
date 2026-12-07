package org.bensam.touristry.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.bensam.touristry.ModComponents;
import org.bensam.touristry.ModItems;
import org.bensam.touristry.block.AbstractExperienceBlock;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.entity.TouristItemInterest;
import org.bensam.touristry.tourism.TourismManager;
import org.bensam.touristry.tourism.TouristReview;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.*;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.stream.IntStream;

public abstract class AbstractExperienceBlockEntity extends BaseContainerBlockEntity implements TouristExperience {
    public static final int DATA_REPUTATION = 0;
    public static final int DATA_OPEN_FOR_BUSINESS = 1;
    public static final int DATA_SYNC_GENERATION = 2;
    public static final int DATA_COUNT = 3;
    private static final int[] DEFAULT_TARGET_OVERLAY_COLORS = { 0xFFFFFFFF, 0xFF0F77FF };
    private static final int MIN_WAIT_AFTER_ARRIVAL_TICKS = 40;
    private static final int MAX_WAIT_AFTER_ARRIVAL_TICKS = 80;

    protected Set<UUID> currentGuests = new HashSet<>(); // for capacity tracking at experiences that need it
    private int syncGeneration = 0;

    // persisted fields
    protected UUID uuid;
    protected boolean openForBusiness;
    protected boolean orderedTargets;
    protected ItemStack entryFee = ItemStack.EMPTY;
    protected List<ExperienceTarget> targets;
    protected TouristLocationStats statistics;
    protected NonNullList<ItemStack> inventory;

    protected final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case DATA_REPUTATION -> (int) Math.round(statistics.getReputation() * 100.0);
                case DATA_OPEN_FOR_BUSINESS -> openForBusiness ? 1 : 0;
                case DATA_SYNC_GENERATION -> syncGeneration;
                default -> throw new IndexOutOfBoundsException("Invalid container data index: " + i);
            };
        }

        @Override
        public void set(int i, int value) {
            switch (i) {
                case DATA_REPUTATION, DATA_OPEN_FOR_BUSINESS -> { /* ignore: synced display-only value */ }
                case DATA_SYNC_GENERATION -> syncGeneration = value;
                default -> throw new IndexOutOfBoundsException("Invalid container data index: " + i);
            }
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    protected AbstractExperienceBlockEntity(BlockEntityType<?> blockEntityType, BlockPos blockPos, BlockState blockState, int inventorySize) {
        super(blockEntityType, blockPos, blockState);

        this.uuid = UUID.randomUUID();
        this.openForBusiness = false;
        this.orderedTargets = true;
        this.targets = new ArrayList<>();
        this.statistics = new TouristLocationStats();
        this.inventory = NonNullList.withSize(inventorySize, ItemStack.EMPTY);
    }

    protected boolean addTarget(ServerLevel serverLevel, ExperienceTarget target) {
        if (this.isTargetValid(serverLevel, target)) {
            this.targets.add(target);
            this.setChanged();
            return true;
        }
        return false;
    }

    @Override
    public boolean addBlockTarget(ServerLevel serverLevel, BlockPos blockPos, Direction playerFacing) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return false;
        }

        long timeAdded = serverLevel.getDayTime();
        ExperienceTarget target = new ExperienceTarget(blockPos, playerFacing.getOpposite(), null, timeAdded, "", null);
        return this.addTarget(serverLevel, target);
    }

    @Override
    public boolean addEntityTarget(ServerLevel serverLevel, BlockPos entityPos, Direction playerFacing, UUID entityUUID) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return false;
        }

        long timeAdded = serverLevel.getDayTime();
        ExperienceTarget target = new ExperienceTarget(entityPos, playerFacing.getOpposite(), entityUUID, timeAdded, "", null);
        return this.addTarget(serverLevel, target);
    }

    @Override
    public boolean canSpendBudgetHere() {
        return this.hasEntryFee();
    }

    public void cancelReservation(TouristEntity touristEntity) {
        this.clearTargetReservations(touristEntity.getUUID());
    }

    public void clearAllTargetReservations() {
        boolean changed = false;
        for (int i = 0; i < this.targets.size(); i++) {
            ExperienceTarget target = this.targets.get(i);
            if (target.hasReservation()) {
                this.targets.set(i, target.withoutReservation());
                changed = true;
            }
        }

        if (changed) {
            this.setChanged();
        }
    }

    @Override
    public void clearContent() {
        super.clearContent();
        this.setChanged();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        // Register this block entity for tourism when block entity is attached back into a chunk/world.
        // This handles BOTH world load and item placement paths.
        this.syncTourismRegistration();
    }

    public void clearTargetReservations(UUID reservation) {
        boolean changed = false;
        for (int i = 0; i < this.targets.size(); i++) {
            ExperienceTarget target = this.targets.get(i);
            if (reservation.equals(target.reservation())) {
                this.targets.set(i, target.withoutReservation());
                changed = true;
            }
        }

        if (changed) {
            this.setChanged();
        }
    }

    public ItemStack createTargetKey() {
        ItemStack key = new ItemStack(ModItems.EXPERIENCE_TARGET_KEY.get());

        key.set(ModComponents.TOURIST_EXPERIENCE_KEY_UUID, this.uuid);

        MutableComponent keyName = Component.literal("Key for ").append(this.getName().copy());
        if (!this.hasCustomName()) {
            keyName.append(" " + this.uuid.toString().substring(0, 8));
        }
        key.set(DataComponents.ITEM_NAME, keyName);

        return key;
    }

    @Override
    public Direction getApproachFromDirection() {
        BlockState blockState = this.getBlockState();
        if (blockState.hasProperty(AbstractExperienceBlock.FACING)) {
            return blockState.getValue(AbstractExperienceBlock.FACING);
        }
        return Direction.NORTH;
    }

    private static BlockPos getBlockPosInFront(BlockPos blockPos, Direction approachFrom) {
        return blockPos.relative(approachFrom);
    }

    public static BlockPos getCanonicalChestTargetPos(ServerLevel serverLevel, BlockPos blockPos) {
        BlockState blockState = serverLevel.getBlockState(blockPos);
        if (blockState.getBlock() instanceof ChestBlock && blockState.getValue(ChestBlock.TYPE) == ChestType.RIGHT) {
            return ChestBlock.getConnectedBlockPos(blockPos, blockState);
        }
        return blockPos;
    }

    @Override
    public int getContainerSize() {
        return this.inventory.size();
    }

    public List<ItemStack> getContentsOfAllTargetContainers(ServerLevel serverLevel, @Nullable TouristItemInterest matchingInterest) {
        List<ItemStack> contents = new ArrayList<>();

        for (ExperienceTarget target : this.targets) {
            getTargetContainerContents(serverLevel, contents, target.pos(), matchingInterest);
        }

        return contents;
    }

    public int getCurrentCapacity() {
        return this.currentGuests.size();
    }

    @Override
    public ItemStack getEntryFee() {
        return this.entryFee.copy();
    }

    @Override
    protected @NonNull NonNullList<ItemStack> getItems() {
        return this.inventory;
    }

    public int getMaxCapacity() {
        return 10; // override in subclasses
    }

    public int getMinWaitAfterArrivalTicks() {
        return MIN_WAIT_AFTER_ARRIVAL_TICKS;
    }

    public int getMaxWaitAfterArrivalTicks() {
        return MAX_WAIT_AFTER_ARRIVAL_TICKS;
    }

    public abstract int getPaymentSlotSize();

    public int getPostArrivalWaitTicks(RandomSource randomSource) {
        return randomSource.nextIntBetweenInclusive(this.getMinWaitAfterArrivalTicks(), this.getMaxWaitAfterArrivalTicks());
    }

    @Override
    public TouristLocationStats getStatistics() {
        return this.statistics;
    }

    // Returns Container found at BlockPos, including the combined inventory of a double-wide chest, if applicable.
    public static @Nullable Container getTargetContainer(ServerLevel serverLevel, BlockPos blockPos) {
        BlockState blockState = serverLevel.getBlockState(blockPos);
        if (blockState.getBlock() instanceof ChestBlock chestBlock) {
            return ChestBlock.getContainer(chestBlock, blockState, serverLevel, blockPos, false);
        }

        BlockEntity blockEntity = serverLevel.getBlockEntity(blockPos);
        return blockEntity instanceof Container container ? container : null;
    }

    // Returns the inventory of a container. Use when caller provides the Container, having already called getTargetContainer() if necessary.
    public static List<ItemStack> getTargetContainerContents(ServerLevel serverLevel, Container container, @Nullable TouristItemInterest matchingInterest) {
        List<ItemStack> contents = new ArrayList<>();
        getTargetContainerContents(serverLevel, contents, container, matchingInterest);
        return contents;
    }

    // Returns the inventory of a container at BlockPos, including the combined inventory of a double-wide chest, if applicable.
    public static List<ItemStack> getTargetContainerContents(ServerLevel serverLevel, BlockPos targetPos, @Nullable TouristItemInterest matchingInterest) {
        List<ItemStack> contents = new ArrayList<>();
        getTargetContainerContents(serverLevel, contents, targetPos, matchingInterest);
        return contents;
    }

    // Adds the inventory of a container at BlockPos, including the combined inventory of a double-wide chest if applicable, to the provided List of contents.
    public static void getTargetContainerContents(ServerLevel serverLevel, List<ItemStack> contents, BlockPos targetPos, @Nullable TouristItemInterest matchingInterest) {
        Container container = AbstractExperienceBlockEntity.getTargetContainer(serverLevel, targetPos);
        if (container != null) {
            getTargetContainerContents(serverLevel, contents, container, matchingInterest);
        }
    }

    // Adds the inventory of a provided Container to the provided List of contents. Assumes provided Container already represents a double-wide chest, if applicable.
    public static void getTargetContainerContents(ServerLevel serverLevel, List<ItemStack> contents, Container container, @Nullable TouristItemInterest matchingInterest) {
        if (container.iterator() instanceof Container.ContainerIterator it) {
            while (it.hasNext()) {
                ItemStack itemInContainer = it.next();
                if (!itemInContainer.isEmpty()) {
                    if (matchingInterest != null && !matchingInterest.isAMatch(itemInContainer, serverLevel)) {
                        continue;
                    }

                    boolean merged = false;

                    for (ItemStack existingItem : contents) {
                        if (ItemStack.isSameItemSameComponents(itemInContainer, existingItem)) {
                            existingItem.grow(itemInContainer.getCount());
                            merged = true;
                            break;
                        }
                    }

                    if (!merged) {
                        ItemStack copyOfItem = itemInContainer.copy();
                        if (copyOfItem.isDamageableItem()) {
                            copyOfItem.setDamageValue(0);
                        }
                        contents.add(copyOfItem);
                    }
                }
            }
        }
    }

    @Override
    public List<TargetOverlayView> getTargetOverlayViews(ServerLevel serverLevel) {
        this.pruneInvalidTargets(serverLevel);
        return this.getTargetOverlayViews(serverLevel, this.targets, DEFAULT_TARGET_OVERLAY_COLORS[0], DEFAULT_TARGET_OVERLAY_COLORS[1]);
    }

    protected List<TargetOverlayView> getTargetOverlayViews(
            ServerLevel serverLevel,
            List<ExperienceTarget> targetList,
            int targetColor,
            int targetAltColor
    ) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return Collections.emptyList();
        }

        List<TargetOverlayView> targetOverlays = new ArrayList<>();
        IntStream.range(0, targetList.size())
                .forEach(i -> {
                    ExperienceTarget target = targetList.get(i);
                    targetOverlays.add(new TargetOverlayView(
                            target.pos(),
                            getBlockPosInFront(target.pos(), target.approachFrom()),
                            target.entityUUID(),
                            i + 1,
                            targetColor,
                            targetAltColor));
                });
        return targetOverlays;
    }

    public List<TargetView> getTargetViews(ServerLevel serverLevel) {
        return this.getTargetViews(serverLevel, this.targets, DEFAULT_TARGET_OVERLAY_COLORS[0]);
    }

    protected List<TargetView> getTargetViews(ServerLevel serverLevel, List<ExperienceTarget> targetList, int targetColor) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return Collections.emptyList();
        }

        this.pruneInvalidTargets(serverLevel);
        List<TargetView> targetView = new ArrayList<>();
        for (ExperienceTarget target : targetList) {
            // Get ItemStack representation of target for rendering in target list.
            ItemStack targetItemStack = target.getItemStack(serverLevel);
            if (targetItemStack == ItemStack.EMPTY) {
                targetItemStack = new ItemStack(Items.AIR);
            }

            // Determine if the target is the "wide chest" special case, which doesn't render as a wide chest from its ItemStack.
            // Setting a boolean value here flags this special case for rendering a special texture.
            boolean isWideChest = false;
            BlockEntity blockEntity = serverLevel.getBlockEntity(target.pos());
            if (blockEntity instanceof ChestBlockEntity) {
                BlockState blockState = serverLevel.getBlockState(target.pos());
                isWideChest = blockState.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
            }

            targetView.add(new TargetView(
                    target.pos(),
                    getBlockPosInFront(target.pos(), target.approachFrom()),
                    target.entityUUID(),
                    targetItemStack,
                    isWideChest,
                    target.hasReservation(),
                    target.getDisplayName(serverLevel).getString(),
                    targetColor)
            );
        }
        return targetView;
    }

    public List<ExperienceTarget> getTargets(ServerLevel serverLevel) {
        this.pruneInvalidTargets(serverLevel);
        return List.copyOf(this.targets);
    }

    @Override
    public List<ExperienceTarget> getTargetsForVisit(TouristEntity tourist, ServerLevel serverLevel) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return Collections.emptyList();
        }

        this.pruneInvalidTargets(serverLevel);
        List<ExperienceTarget> targetList = new ArrayList<>(this.targets);
        if (!this.orderedTargets) {
            Collections.shuffle(targetList);
        }
        return targetList;
    }

    @Override
    public UUID getUUID() {
        return this.uuid;
    }

    @Override
    public boolean hasAvailableBeds() {
        return false;
    }

    public boolean hasCapacity() {
        return this.getCurrentCapacity() < this.getMaxCapacity();
    }

    @Override
    public boolean hasEntryFee() {
        return !this.entryFee.isEmpty();
    }

    @Override
    public boolean hasTarget(ServerLevel serverLevel, BlockPos blockPos) {
        return this.hasTarget(serverLevel, blockPos, this.targets);
    }

    protected boolean hasTarget(ServerLevel serverLevel, BlockPos blockPos, List<ExperienceTarget> targetList) {
        this.normalizeChestTargetPositions(serverLevel, targetList);
        BlockPos canonicalBlockPos = getCanonicalChestTargetPos(serverLevel, blockPos);
        return targetList.stream().anyMatch(target -> target.pos().equals(canonicalBlockPos));
    }

    public void incrementSyncGeneration() {
        this.syncGeneration++;
    }

    @Override
    public boolean isDiningExperience() {
        return false;
    }

    @Override
    public boolean isLodgingExperience() {
        return false;
    }

    @Override
    public boolean isOpenForBusiness() {
        return this.openForBusiness;
    }

    public boolean isTargetListOrdered() {
        return this.orderedTargets;
    }

    protected abstract boolean isTargetValid(ServerLevel serverLevel, ExperienceTarget target);

    public @Nullable ExperienceTarget locateReservation(TouristEntity tourist) {
        UUID touristUUID = tourist.getUUID();
        return this.targets.stream()
                .filter(target -> target.isReservedBy(touristUUID))
                .findFirst().orElse(null);
    }

    public @Nullable ExperienceTarget makeReservation(TouristEntity tourist) {
        List<Integer> available = new ArrayList<>();
        for (int i = 0; i < this.targets.size(); i++) {
            if (!this.targets.get(i).hasReservation()) {
                available.add(i);
            }
        }

        if (available.isEmpty()) {
            return null;
        }

        int targetIndex = this.orderedTargets
                ? available.getFirst()
                : available.get(tourist.getRandom().nextInt(available.size()));

        ExperienceTarget reservation = this.targets.get(targetIndex).withReservation(tourist.getUUID());
        this.targets.set(targetIndex, reservation);
        this.setChanged();
        return reservation;
    }

    public boolean moveTarget(int fromIndex, int toIndex) {
        return this.moveTarget(fromIndex, toIndex, this.targets);
    }

    protected boolean moveTarget(int fromIndex, int toIndex, List<ExperienceTarget> targetList) {
        int lastIndex = targetList.size() - 1;
        if (fromIndex < 0 || fromIndex > lastIndex || toIndex < 0 || toIndex > lastIndex) {
            return false;
        }

        if (fromIndex == toIndex) {
            return true;
        }

        ExperienceTarget targetToMove = targetList.remove(fromIndex);
        targetList.add(toIndex, targetToMove);
        this.setChanged();
        return true;
    }

    protected void normalizeChestTargetPositions(ServerLevel serverLevel, List<ExperienceTarget> targetList) {
        List<ExperienceTarget> normalizedTargets = new ArrayList<>(targetList.size());
        Set<BlockPos> blockTargetPositions = new HashSet<>();
        boolean changed = false;

        for (ExperienceTarget target : targetList) {
            if (!target.isBlock()) {
                // Leave entity targets unchanged.
                normalizedTargets.add(target);
                continue;
            }

            // Get current canonical position of blocks, in preparation for converting previously single-chest locations
            // into their new, left-hand canonical position, as needed.
            BlockPos canonicalBlockPos = getCanonicalChestTargetPos(serverLevel, target.pos());

            // Discard duplicate block targets after normalization.
            if (!blockTargetPositions.add(canonicalBlockPos)) {
                changed = true;
                continue;
            }

            // Replace records of moved targets.
            if (!canonicalBlockPos.equals(target.pos())) {
                target = new ExperienceTarget(
                        canonicalBlockPos,
                        target.approachFrom(),
                        target.entityUUID(),
                        target.registeredAtTicks(),
                        target.customName(),
                        target.reservation()
                );
                changed = true;
            }

            // Keep the normalized target.
            normalizedTargets.add(target);
        }

        if (changed) {
            targetList = normalizedTargets;
            this.setChanged();
        }
    }

    @Override
    public ExperienceVisit onLostTravelingToTarget(@NonNull ExperienceVisit visit) {
        List<ExperienceTarget> remainingTargets = new ArrayList<>(visit.remainingTargets());
        if (!remainingTargets.isEmpty()) {
            remainingTargets.removeFirst(); // remove target
        }
        return visit.withTargets(remainingTargets);
    }

    @Override
    public void onTouristArrival(TouristEntity tourist, ServerLevel serverLevel) {}

    @Override
    public void onTouristDeparture(TouristEntity tourist, ServerLevel serverLevel, boolean completed) {}

    @Override
    public ExperienceVisit prepareToLeaveEarly(@NonNull ExperienceVisit visit) {
        if (visit.remainingTargets().size() <= 1) {
            // There are no remaining targets, or none after the current target, so just return the current visit unchanged.
            return visit;
        }

        List<ExperienceTarget> updatedTargets = new ArrayList<>();
        updatedTargets.add(visit.remainingTargets().getFirst());

        return visit.withTargets(updatedTargets);
    }

    protected void pruneInvalidTargets() {
        if (this.level instanceof ServerLevel serverLevel) {
            this.pruneInvalidTargets(serverLevel);
        }
    }

    protected void pruneInvalidTargets(ServerLevel serverLevel) {
        this.pruneInvalidTargets(serverLevel, this.targets);
    }

    protected void pruneInvalidTargets(ServerLevel serverLevel, List<ExperienceTarget> targetList) {
        if (serverLevel != serverLevel.getServer().overworld()) {
            return;
        }
        this.normalizeChestTargetPositions(serverLevel, targetList);
        boolean changed = targetList.removeIf(target ->
                serverLevel.isLoaded(target.pos()) && !isTargetValid(serverLevel, target));
        if (changed) {
            this.setChanged();
        }
    }

    // VisitResult::ARRIVED requires current time in ticks
    @Override
    public void rateVisit(VisitResult result, long currentTimeTicks) {
        this.statistics.setReputation(TouristReview.calculateNewReputation(this.statistics.getReputation(), result));

        // Use a Runnable to make compiler catch forgotten updates when new VisitResult enums are added.
        Runnable update = switch (result) {
            case ARRIVED -> () -> this.statistics.recordVisit(currentTimeTicks);
            case GOOD, GREAT -> this.statistics::recordCompletedVisit;
            case UNFAVORABLE -> this.statistics::recordAbandonedVisit;
            case LOST -> this.statistics::recordNavFailure;
            case CLOSED_EARLY -> this.statistics::recordClosedEarly;
            case UNAFFORDABLE -> this.statistics::recordUnaffordable;
            case PAYMENT_FAILED -> this.statistics::recordPaymentFailed;
            case HURT_EN_ROUTE, HURT_ON_PREMISES -> this.statistics::recordTouristHurt;
            case KILLED_EN_ROUTE, KILLED_ON_PREMISES -> this.statistics::recordTouristKilled;
            case FAILED_SPAWN -> () -> {};
        };
        update.run();

        this.setChanged();
    }

    public void removeItemStackFromTargetContainers(ServerLevel serverLevel, ItemStack itemStack) {
        this.removeItemStackFromTargetContainers(serverLevel, itemStack, this.targets);
    }

    protected void removeItemStackFromTargetContainers(ServerLevel serverLevel, ItemStack itemStack, List<ExperienceTarget> targetList) {
        int count = itemStack.getCount();

        for (ExperienceTarget target : targetList) {
            Container container = getTargetContainer(serverLevel, target.pos());
            if (container != null) {
                if (container.iterator() instanceof Container.ContainerIterator it) {
                    // Find item in container and reduce its quantity by remaining count.
                    boolean changed = false;
                    while (it.hasNext()) {
                        ItemStack itemInContainer = it.next();
                        if (!itemInContainer.isEmpty() && ItemStack.isSameItemSameComponents(itemInContainer, itemStack)) {
                            int shrinkBy = Math.min(count, itemInContainer.getCount());
                            itemInContainer.shrink(shrinkBy);
                            count -= shrinkBy;
                            changed = true;

                            if (count <= 0) {
                                container.setChanged();
                                return;
                            }
                        }
                    }
                    if (changed) {
                        container.setChanged();
                    }
                }
            }
        }
    }

    public void removeTarget(int index) {
        if (index < 0 || index >= this.targets.size()) {
            return;
        }
        
        this.targets.remove(index);
        this.setChanged();
    }

    @Override
    public boolean removeTarget(ServerLevel serverLevel, BlockPos pos) {
        return this.removeTarget(serverLevel, pos, this.targets);
    }

    protected boolean removeTarget(ServerLevel serverLevel, BlockPos pos, List<ExperienceTarget> targetList) {
        this.normalizeChestTargetPositions(serverLevel, targetList);
        BlockPos canonicalBlockPos = getCanonicalChestTargetPos(serverLevel, pos);
        boolean removed = targetList.removeIf(target -> target.pos().equals(canonicalBlockPos));
        if (removed) {
            this.setChanged();
        }
        return removed;
    }

    public void removeAllTargets() {
        this.targets.clear();
        this.setChanged();
    }
    
    @Override
    public boolean removeEntityTargetById(ServerLevel serverLevel, UUID entityUUID) {
        boolean removed = this.targets.removeIf(target -> entityUUID.equals(target.entityUUID()));
        if (removed) {
            this.setChanged();
        }
        return removed;
    }

    public void removeTargetCustomName(int targetIndex) {
        if (targetIndex < 0 || targetIndex >= this.targets.size()) {
            return; // invalid target index
        }

        ExperienceTarget target = this.targets.get(targetIndex);
        if (!target.customName().isEmpty()) {
            this.setTargetCustomName(targetIndex, "");
        }
    }

    public void resetAllStats() {
        this.statistics.resetAll();
        this.setChanged();
    }

    public void resetReputation() {
        this.statistics.resetReputation();
        this.setChanged();
    }

    public void setEntryFee(ItemStack itemStack) {
        this.entryFee = itemStack.copy();
        this.setChanged();
    }

    @Override
    protected void setItems(NonNullList<ItemStack> nonNullList) {
        this.inventory = nonNullList;
    }

    public void setOpenForBusiness(boolean openForBusiness) {
        this.openForBusiness = openForBusiness;
        BlockState blockState = this.getBlockState();
        if (blockState.hasProperty(AbstractExperienceBlock.OPEN_FOR_BUSINESS) && this.level != null) {
            this.level.setBlockAndUpdate(this.getBlockPos(), blockState.setValue(AbstractExperienceBlock.OPEN_FOR_BUSINESS, openForBusiness));
        }
        this.setChanged();
    }

    public void setOrderedTargets(boolean orderedTargets) {
        this.orderedTargets = orderedTargets;
        this.setChanged();
    }

    @Override
    public void setRemoved() {
        TourismManager.unregisterTouristExperience(this);
        super.setRemoved();
    }

    public boolean setTargetCustomName(int targetIndex, String name) {
        return this.setTargetCustomName(targetIndex, name, this.targets);
    }

    protected boolean setTargetCustomName(int targetIndex, String name, List<ExperienceTarget> targetList) {
        if (targetIndex < 0 || targetIndex >= targetList.size()) {
            return false; // invalid target index
        }

        ExperienceTarget target = targetList.get(targetIndex);
        if (target.customName().equals(name)) {
            return false; // no change
        }

        targetList.set(targetIndex, target.withCustomName(name));
        this.setChanged();
        return true;
    }

    private void syncTourismRegistration() {
        if (this.level instanceof ServerLevel) {
            if (!this.isRemoved()) {
                TourismManager.registerTouristExperience(this);
            } else {
                TourismManager.unregisterTouristExperience(this);
            }
        }
    }

    @Override
    public boolean tryDepositPayment(ItemStack itemStack) {
        if (!this.isOpenForBusiness()) {
            return false;
        }

        if (itemStack.isEmpty()) {
            return true;
        }

        ItemStack depositStack = itemStack.copy();

        for (int i = 0; i < this.getPaymentSlotSize(); i++) {
            ItemStack slotStack = this.getItem(i);
            if (!slotStack.isEmpty() && (!ItemStack.isSameItemSameComponents(slotStack, depositStack)
                    || slotStack.getCount() >= slotStack.getMaxStackSize())) {
                continue;
            }

            if (slotStack.isEmpty()) {
                this.setItem(i, depositStack);
                return true;
            } else {
                int depositCount = depositStack.getCount();
                int slotCount = slotStack.getCount();
                int totalCount = slotCount + depositCount;
                int overMax = totalCount > slotStack.getMaxStackSize() ? totalCount - slotStack.getMaxStackSize() : 0;
                if (overMax == 0) {
                    slotStack.setCount(totalCount);
                    this.setChanged();
                    return true;
                }
                slotStack.setCount(slotStack.getMaxStackSize());
                this.setChanged();
                depositStack.setCount(overMax);
            }
        }

        return false;
    }

    //region Persistence Methods
    @Override
    protected void loadAdditional(ValueInput valueInput) {
        super.loadAdditional(valueInput);

        valueInput.read("UUID", UUIDUtil.CODEC).ifPresent(UUID -> this.uuid = UUID);
        this.setOpenForBusiness(valueInput.getBooleanOr("OpenForBusiness", this.openForBusiness));
        this.setOrderedTargets(valueInput.getBooleanOr("OrderedTargets", this.orderedTargets));
        this.entryFee = valueInput.read("EntryFee", ItemStack.CODEC).orElse(this.entryFee);
        this.targets = new ArrayList<>(valueInput.read("Targets", ExperienceTarget.CODEC.listOf()).orElse(List.of()));
        valueInput.read("Statistics", TouristLocationStats.CODEC).ifPresent(statistics -> this.statistics = statistics);
        this.inventory = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(valueInput, this.inventory);

        // Tourism registration happens in clearRemoved() after level is set, not here (level is still null).
    }

    @Override
    protected void saveAdditional(ValueOutput valueOutput) {
        super.saveAdditional(valueOutput);

        valueOutput.store("UUID", UUIDUtil.CODEC, this.getUUID());
        valueOutput.putBoolean("OpenForBusiness", this.openForBusiness);
        valueOutput.putBoolean("OrderedTargets", this.orderedTargets);
        if (!this.entryFee.isEmpty()) {
            valueOutput.store("EntryFee", ItemStack.CODEC, this.entryFee);
        }
        valueOutput.store("Targets", ExperienceTarget.CODEC.listOf(), this.targets);
        valueOutput.store("Statistics", TouristLocationStats.CODEC, this.statistics);
        ContainerHelper.saveAllItems(valueOutput, this.inventory);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter dataComponentGetter) {
        super.applyImplicitComponents(dataComponentGetter);

        // Restore additional components when BlockItem is placed as a Block/Block Entity.
        this.uuid = dataComponentGetter.getOrDefault(
                ModComponents.TOURIST_EXPERIENCE_UUID,
                this.getUUID()
        );
        this.setOpenForBusiness(dataComponentGetter.getOrDefault(
                ModComponents.TOURIST_EXPERIENCE_STATUS,
                this.openForBusiness
        ));
        this.setOrderedTargets(dataComponentGetter.getOrDefault(
                ModComponents.TOURIST_EXPERIENCE_ORDERED_TARGETS,
                this.orderedTargets
        ));
        this.entryFee = dataComponentGetter.getOrDefault(
                ModComponents.TOURIST_EXPERIENCE_ENTRY_FEE,
                this.entryFee
        );
        this.targets = new ArrayList<>(dataComponentGetter.getOrDefault(
                ModComponents.TOURIST_EXPERIENCE_TARGETS,
                List.of()
        ));
        this.statistics = dataComponentGetter.getOrDefault(
                ModComponents.TOURIST_EXPERIENCE_STATISTICS,
                new TouristLocationStats()
        );

        this.pruneInvalidTargets();
        this.syncTourismRegistration();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);

        // Collect additional components to save in components container in BlockItem when block breaks.
        builder.set(ModComponents.TOURIST_EXPERIENCE_UUID, this.uuid);
        builder.set(ModComponents.TOURIST_EXPERIENCE_STATUS, this.openForBusiness);
        builder.set(ModComponents.TOURIST_EXPERIENCE_ORDERED_TARGETS, this.orderedTargets);
        if (!this.entryFee.isEmpty()) {
            builder.set(ModComponents.TOURIST_EXPERIENCE_ENTRY_FEE, this.entryFee);
        }
        if (!this.targets.isEmpty()) {
            builder.set(ModComponents.TOURIST_EXPERIENCE_TARGETS, List.copyOf(this.targets));
        }
        builder.set(ModComponents.TOURIST_EXPERIENCE_STATISTICS, this.statistics);
    }

    @Override
    public void removeComponentsFromTag(ValueOutput valueOutput) {
        super.removeComponentsFromTag(valueOutput);

        // Remove raw tag entries for data that is carried by custom components in the block item form.
        valueOutput.discard("UUID");
        valueOutput.discard("OpenForBusiness");
        valueOutput.discard("OrderedTargets");
        valueOutput.discard("EntryFee");
        valueOutput.discard("Targets");
        valueOutput.discard("Statistics");
    }

    @Override
    public void preRemoveSideEffects(@NonNull BlockPos blockPos, @NonNull BlockState blockState) {
        // Overriding with an empty method prevents spilling contents on block break.
    }
    //endregion
}
