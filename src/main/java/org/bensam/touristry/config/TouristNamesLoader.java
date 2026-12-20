package org.bensam.touristry.config;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.bensam.touristry.Touristry;
import org.bensam.touristry.tourism.TouristNameGenerator;

public class TouristNamesLoader implements ResourceManagerReloadListener {
    public static final Identifier ID = Touristry.id("tourist_names");

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        TouristNameGenerator.load(resourceManager);
    }
}
