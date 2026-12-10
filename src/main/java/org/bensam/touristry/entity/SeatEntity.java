package org.bensam.touristry.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.bensam.touristry.ModEntities;
import org.bensam.touristry.block.SeatBlock;
import org.bensam.touristry.config.Verbosity;

public class SeatEntity extends Entity {
    private BlockPos seatPos;

    public SeatEntity(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    public static SeatEntity create(Level level, BlockPos seatBlockPos) {
        return create(level, seatBlockPos, seatBlockPos.getX() + 0.5, seatBlockPos.getY(), seatBlockPos.getZ() + 0.5);
    }

    public static SeatEntity create(Level level, BlockPos seatBlockPos, double x, double y, double z) {
        SeatEntity seat = new SeatEntity(ModEntities.SEAT.get(), level);
        seat.seatPos = seatBlockPos;
        seat.setPos(x, y, z);
        return seat;
    }

    public void setSeatBlockPos(BlockPos seatPos) {
        this.seatPos = seatPos;
    }

    @Override
    public void tick() {
        super.tick();

        if (!this.level().isClientSide() && this.getPassengers().isEmpty()) {
            BlockState blockState = this.level().getBlockState(this.seatPos);
            if (blockState.getBlock() instanceof SeatBlock) {
                this.level().setBlockAndUpdate(this.seatPos, blockState.setValue(SeatBlock.OCCUPIED, false));
            }

            TouristEntity.logActivity(Verbosity.LEVEL_1_DIAGNOSTICS, "[SeatEntity] Discarding SeatEntity at {}", this.position());
            this.discard();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public boolean hurtServer(ServerLevel serverLevel, DamageSource damageSource, float f) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 1.0;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput valueOutput) {}

    @Override
    protected void readAdditionalSaveData(ValueInput valueInput) {}

    @Override
    public boolean shouldBeSaved() {
        return false; // seat entity should be recreated when world reloads
    }
}
