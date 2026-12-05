package org.bensam.touristry.tourism.experience;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

public record TargetView(
        BlockPos pos,
        BlockPos alternateOverlayDisplayPos,
        @Nullable UUID entityUUID,
        ItemStack itemStack,
        boolean isWideChest,
        boolean hasReservation,
        String displayName,
        int targetColor
) {
    public static final StreamCodec<RegistryFriendlyByteBuf, TargetView> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TargetView::pos,
            BlockPos.STREAM_CODEC, TargetView::alternateOverlayDisplayPos,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), target -> Optional.ofNullable(target.entityUUID()),
            ItemStack.STREAM_CODEC, TargetView::itemStack,
            ByteBufCodecs.BOOL, TargetView::isWideChest,
            ByteBufCodecs.BOOL, TargetView::hasReservation,
            ByteBufCodecs.STRING_UTF8, TargetView::displayName,
            ByteBufCodecs.VAR_INT, TargetView::targetColor,
            (pos, alternatePos, entityUUID, itemStack, isWideChest, hasReservation, displayName, targetColor) ->
                    new TargetView(pos, alternatePos, entityUUID.orElse(null), itemStack, isWideChest, hasReservation, displayName, targetColor)
    );
}
