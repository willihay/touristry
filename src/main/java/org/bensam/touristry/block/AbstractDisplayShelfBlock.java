package org.bensam.touristry.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.bensam.touristry.block.entity.DisplayShelfBlockEntity;
import org.bensam.touristry.block.layout.DisplayLayout;
import org.jspecify.annotations.Nullable;

import java.util.OptionalInt;

public abstract class AbstractDisplayShelfBlock extends BaseEntityBlock implements SelectableSlotContainer, WorldlyContainerHolder {
    private static final WorldlyContainer EMPTY_CONTAINER = new EmptyShelfContainer();

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    protected AbstractDisplayShelfBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    private static class EmptyShelfContainer extends SimpleContainer implements WorldlyContainer {
        private static final int[] NO_SLOTS = new int[0];

        EmptyShelfContainer() { super(0); }

        @Override
        public int[] getSlotsForFace(Direction direction) {
            return NO_SLOTS;
        }

        @Override
        public boolean canPlaceItemThroughFace(int i, ItemStack itemStack, @Nullable Direction direction) {
            return false;
        }

        @Override
        public boolean canTakeItemThroughFace(int i, ItemStack itemStack, Direction direction) {
            return false;
        }
    }

    public abstract DisplayLayout getLayout();
    protected abstract double getShelfHitHeight(int row); // row 0 is the top row

    public boolean canAutomationAccessSlotsThroughFace(BlockState blockState, Direction direction) {
        return direction == Direction.DOWN || direction == blockState.getValue(FACING).getOpposite();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState blockState, Level level, BlockPos blockPos, Direction direction) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(blockPos));
    }

    @Override
    public WorldlyContainer getContainer(BlockState blockState, LevelAccessor level, BlockPos blockPos) {
        DisplayShelfBlockEntity displayShelfBlockEntity = this.getShelfBlockEntity(level, blockPos, blockState);
        return displayShelfBlockEntity != null ? displayShelfBlockEntity : EMPTY_CONTAINER;
    }

    protected double getHitHeight(BlockHitResult hit, BlockState blockState) {
        return hit.getLocation().y - hit.getBlockPos().getY();
    }

    protected @Nullable DisplayShelfBlockEntity getShelfBlockEntity(LevelAccessor level, BlockPos blockPos, BlockState blockState) {
        return level.getBlockEntity(blockPos) instanceof DisplayShelfBlockEntity displayShelfBlockEntity
                ? displayShelfBlockEntity
                : null;
    }

    protected OptionalInt getShelfSlot(BlockHitResult hit, BlockState blockState) {
        OptionalInt gridSlot = this.getHitSlot(hit, blockState.getValue(FACING));
        if (gridSlot.isEmpty()) {
            return OptionalInt.empty();
        }

        int column = gridSlot.getAsInt() % this.getColumns();

        // SelectableSlotContainer's row is relative to the clicked block; call a helper to get the height, to allow for double height shelf blocks.
        double height = this.getHitHeight(hit, blockState);

        int row = -1;
        for (int r = 0; r < this.getRows(); r++) {
            if (height >= this.getShelfHitHeight(r)) {
                row = r;
                break;
            }
        }

        return row >= 0 ? OptionalInt.of(row * this.getColumns() + column) : OptionalInt.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState blockState) {
        return true;
    }

    @Override
    public BlockState mirror(BlockState blockState, Mirror mirror) {
        return blockState.rotate(mirror.getRotation(blockState.getValue(FACING)));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos blockPos, BlockState blockState) {
        return new DisplayShelfBlockEntity(blockPos, blockState);
    }

    @Override
    public BlockState rotate(BlockState blockState, Rotation rotation) {
        return blockState.setValue(FACING, rotation.rotate(blockState.getValue(FACING)));
    }

    @Override
    protected InteractionResult useItemOn(
            ItemStack heldItem,
            BlockState blockState,
            Level level,
            BlockPos blockPos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        OptionalInt selection = this.getShelfSlot(hit, blockState);
        DisplayShelfBlockEntity shelfBlockEntity = this.getShelfBlockEntity(level, blockPos, blockState);
        if (selection.isEmpty() || shelfBlockEntity == null) {
            return InteractionResult.PASS;
        }

        int slot = selection.getAsInt();
        if (slot < 0 || slot >= shelfBlockEntity.getContainerSize()) {
            return InteractionResult.PASS;
        }

        ItemStack displayedItem = shelfBlockEntity.getItem(slot);
        if (heldItem.isEmpty() && displayedItem.isEmpty()) {
            return InteractionResult.PASS;
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        boolean isPlacing = !heldItem.isEmpty();
        boolean isTaking = !displayedItem.isEmpty();

        // Perform the swap.
        ItemStack placedItem = heldItem.copy();
        ItemStack takenItem = player.hasInfiniteMaterials() && displayedItem.isEmpty()
                ? heldItem.copy() // creative mode item cloning
                : displayedItem.copy();

        shelfBlockEntity.setItem(slot, placedItem);

        Inventory inventory = player.getInventory();
        inventory.setItem(inventory.getSelectedSlot(), takenItem);
        inventory.setChanged();

        SoundEvent sound = isTaking
                ? (isPlacing ? SoundEvents.SHELF_SINGLE_SWAP : SoundEvents.SHELF_TAKE_ITEM)
                : SoundEvents.SHELF_PLACE_ITEM;
        level.playSound(null, blockPos, sound, SoundSource.BLOCKS, 1.0F, 1.0F);

        // Notify game-event listeners of the game event that just took place.
        UseEffects effects = takenItem.get(DataComponents.USE_EFFECTS);
        if (effects == null || effects.interactVibrations()) {
            level.gameEvent(
                    GameEvent.ITEM_INTERACT_FINISH,
                    shelfBlockEntity.getBlockPos(),
                    GameEvent.Context.of(shelfBlockEntity.getBlockState())
            );
        }

        return InteractionResult.SUCCESS.heldItemTransformedTo(takenItem);
    }
}
