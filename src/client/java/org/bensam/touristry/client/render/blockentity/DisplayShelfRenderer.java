package org.bensam.touristry.client.render.blockentity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.HashCommon;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.block.AbstractDoubleDisplayShelfBlock;
import org.bensam.touristry.block.entity.DisplayShelfBlockEntity;
import org.bensam.touristry.block.layout.DisplayLayout;
import org.bensam.touristry.client.render.blockentity.state.DisplayShelfRenderState;
import org.jspecify.annotations.Nullable;

@Environment(EnvType.CLIENT)
public class DisplayShelfRenderer implements BlockEntityRenderer<DisplayShelfBlockEntity, DisplayShelfRenderState> {
    private final ItemModelResolver itemModelResolver;

    public DisplayShelfRenderer(BlockEntityRendererProvider.Context context) {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public DisplayShelfRenderState createRenderState() {
        return new DisplayShelfRenderState();
    }

    @Override
    public void extractRenderState(
            DisplayShelfBlockEntity shelfBlockEntity,
            DisplayShelfRenderState shelfRenderState,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderer.super.extractRenderState(shelfBlockEntity, shelfRenderState, partialTick, cameraPos, crumblingOverlay);
        shelfRenderState.items = new ItemStackRenderState[shelfBlockEntity.getContainerSize()];
        int p = HashCommon.long2int(shelfBlockEntity.getBlockPos().asLong());

        for (int i = 0; i < shelfBlockEntity.getContainerSize(); ++i) {
            ItemStack itemStack = shelfBlockEntity.getItem(i);
            if (!itemStack.isEmpty()) {
                ItemStackRenderState itemStackRenderState = new ItemStackRenderState();
                this.itemModelResolver.updateForTopItem(
                        itemStackRenderState,
                        itemStack,
                        ItemDisplayContext.ON_SHELF,
                        shelfBlockEntity.level(),
                        shelfBlockEntity,
                        p + i
                );
                shelfRenderState.items[i] = itemStackRenderState;
            }
        }
    }

    @Override
    public void submit(
            DisplayShelfRenderState shelfRenderState,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            CameraRenderState cameraRenderState
    ) {
        DisplayLayout layout = ((AbstractDoubleDisplayShelfBlock) shelfRenderState.blockState.getBlock()).getLayout();
        // Block facing defaults to north, and toYrot() returns 180 for north, for example, where we'd want yRot to be 0.
        float yRot = 180.0F - shelfRenderState.blockState.getValue(AbstractDoubleDisplayShelfBlock.FACING).toYRot();

        for (int i = 0; i < shelfRenderState.items.length; ++i) {
            ItemStackRenderState itemStackRenderState = shelfRenderState.items[i];
            if (itemStackRenderState != null) {
                this.submitItem(shelfRenderState, itemStackRenderState, poseStack, submitNodeCollector, layout, i, yRot);
            }
        }
    }

    private void submitItem(
            DisplayShelfRenderState shelfRenderState,
            ItemStackRenderState itemStackRenderState,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            DisplayLayout layout,
            int slot,
            float yRot
    ) {
        Vec3 pos = layout.getSlotPosition(slot);
        float scale = layout.getItemScale();
        AABB bounds = itemStackRenderState.getModelBoundingBox();

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F); // layout offsets are measured from (lower) block's center.
        poseStack.mulPose(Axis.YP.rotationDegrees(yRot)); // rotate coordinate system to match block's facing
        poseStack.translate(pos.x, pos.y + 0.001, pos.z); // move to the selected slot, with a small Y-offset to reduce Z-fighting with shelf surface

        // Keep the item orientation consistent with vanilla's ON_SHELF rendering.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F)); // now that we've moved to the slot position, rotate to orient with ON_SHELF convention
        poseStack.scale(scale, scale, scale); // uniformly scale the item as needed to fit on the shelf

        // Move the item so that the bottom of its bounding box meets the slot position, translating in the scaled item coordinate system.
        // Avoids applying an invalid translation if the model has no finite lower bound.
        if (Double.isFinite(bounds.minY)) {
            poseStack.translate(0.0, -bounds.minY, 0.0);
        }

        // Queue the item for rendering and then restore the original pose stack for the next slot.
        itemStackRenderState.submit(poseStack, submitNodeCollector, shelfRenderState.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }
}
