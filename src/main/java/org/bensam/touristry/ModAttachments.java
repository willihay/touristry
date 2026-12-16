package org.bensam.touristry;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;

import java.util.UUID;

public final class ModAttachments {
    private ModAttachments() {}

    public static final AttachmentType<UUID> LINKED_TOURIST_EXPERIENCE_UUID =
            AttachmentRegistry.createPersistent(
                    Touristry.id("linked_tourist_beacon_uuid"),
                    UUIDUtil.CODEC
            );

    public static void initialize() {
        Touristry.LOGGER.debug("Registering Fabric attachments");
    }
}
