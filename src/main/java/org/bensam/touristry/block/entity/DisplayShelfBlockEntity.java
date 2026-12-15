package org.bensam.touristry.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.*;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.ModBlockEntities;
import org.bensam.touristry.block.AbstractDisplayShelfBlock;
import org.bensam.touristry.block.AbstractDoubleDisplayShelfBlock;
import org.jspecify.annotations.Nullable;

import java.util.stream.IntStream;

public class DisplayShelfBlockEntity extends BlockEntity implements WorldlyContainer, ItemOwner, Nameable {
    private static final int[] NO_SLOTS = new int[0];

    private final SimpleContainer inventory;
    private final int[] slots;
    private @Nullable Component name;

    public DisplayShelfBlockEntity(BlockPos blockPos, BlockState blockState) {
        super(ModBlockEntities.DISPLAY_SHELF.get(), blockPos, blockState);

        AbstractDisplayShelfBlock block = (AbstractDisplayShelfBlock) blockState.getBlock();
        int slotCount = block.getLayout().getSlotCount();
        this.inventory = new SimpleContainer(slotCount);
        this.inventory.addListener(container -> this.setChanged());
        this.slots = IntStream.range(0, slotCount).toArray();
    }

    // Persistence methods
    @Override
    protected void applyImplicitComponents(DataComponentGetter dataComponentGetter) {
        super.applyImplicitComponents(dataComponentGetter);
        this.name = dataComponentGetter.get(DataComponents.CUSTOM_NAME);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(DataComponents.CUSTOM_NAME, this.name);
    }

    @Override
    public void removeComponentsFromTag(ValueOutput valueOutput) {
        valueOutput.discard("CustomName");
    }

    @Override
    protected void loadAdditional(ValueInput valueInput) {
        super.loadAdditional(valueInput);

        this.inventory.getItems().clear();
        ContainerHelper.loadAllItems(valueInput, this.inventory.getItems());
        this.name = parseCustomNameSafe(valueInput, "CustomName");
    }

    @Override
    protected void saveAdditional(ValueOutput valueOutput) {
        super.saveAdditional(valueOutput);

        ContainerHelper.saveAllItems(valueOutput, this.inventory.getItems());
        valueOutput.storeNullable("CustomName", ComponentSerialization.CODEC, this.name);
    }

    // Other BlockEntity implementation
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        return saveWithoutMetadata(provider);
    }

    @Override
    public void setChanged() {
        super.setChanged();

        if (this.level != null && !this.level.isClientSide()) {
            BlockState blockState = this.getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, blockState, blockState, Block.UPDATE_ALL);

            if (blockState.getBlock() instanceof AbstractDoubleDisplayShelfBlock
                    && blockState.getValue(AbstractDoubleDisplayShelfBlock.HALF) == DoubleBlockHalf.LOWER) {
                BlockPos upperPos = this.worldPosition.above();
                BlockState upperBlockState = this.level.getBlockState(upperPos);

                if (upperBlockState.is(blockState.getBlock())
                        && upperBlockState.getValue(AbstractDoubleDisplayShelfBlock.HALF) == DoubleBlockHalf.UPPER) {
                    this.level.updateNeighbourForOutputSignal(upperPos, upperBlockState.getBlock());
                }
            }
        }
    }

    // WorldlyContainer implementation
    @Override
    public boolean canPlaceItemThroughFace(int i, ItemStack itemStack, @Nullable Direction direction) {
        BlockState blockState = this.getBlockState();
        AbstractDisplayShelfBlock block = (AbstractDisplayShelfBlock) blockState.getBlock();
        return block.canAutomationAccessSlotsThroughFace(blockState, direction);
    }

    @Override
    public boolean canTakeItemThroughFace(int i, ItemStack itemStack, Direction direction) {
        BlockState blockState = this.getBlockState();
        AbstractDisplayShelfBlock block = (AbstractDisplayShelfBlock) blockState.getBlock();
        return block.canAutomationAccessSlotsThroughFace(blockState, direction);
    }

    @Override
    public int[] getSlotsForFace(Direction direction) {
        BlockState blockState = this.getBlockState();
        AbstractDisplayShelfBlock block = (AbstractDisplayShelfBlock) blockState.getBlock();
        return block.canAutomationAccessSlotsThroughFace(blockState, direction) ? this.slots : NO_SLOTS;
    }

    // Container implementation
    @Override
    public int getContainerSize() {
        return this.inventory.getContainerSize();
    }

    @Override
    public boolean isEmpty() {
        return this.inventory.isEmpty();
    }

    @Override
    public ItemStack getItem(int i) {
        return this.inventory.getItem(i);
    }

    @Override
    public ItemStack removeItem(int i, int j) {
        return this.inventory.removeItem(i, j);
    }

    @Override
    public ItemStack removeItemNoUpdate(int i) {
        return this.inventory.removeItemNoUpdate(i);
    }

    @Override
    public void setItem(int i, ItemStack itemStack) {
        this.inventory.setItem(i, itemStack);
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        this.inventory.clearContent();
    }

    // ItemOwner implementation
    @Override
    public Level level() {
        return this.level;
    }

    @Override
    public Vec3 position() {
        return this.getBlockPos().getCenter();
    }

    @Override
    public float getVisualRotationYInDegrees() {
        return this.getBlockState().getValue(AbstractDisplayShelfBlock.FACING).getOpposite().toYRot();
    }

    // Nameable implementation
    @Override
    public @Nullable Component getCustomName() {
        return this.name;
    }

    protected Component getDefaultName() {
        return this.getBlockState().getBlock().getName();
    }

    @Override
    public Component getName() {
        return this.name != null ? this.name : this.getDefaultName();
    }
}
