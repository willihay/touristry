package org.bensam.touristry.tourism;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import org.bensam.touristry.Touristry;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class TouristNameGenerator {
    // Using volatile ensures that other threads see updated list references after a resource reload.
    // Combined with immutable lists, this allows safe concurrent reads without synchronization.
    private static volatile List<String> firstNames = List.of();
    private static volatile List<String> lastNames = List.of();

    private TouristNameGenerator() {}

    public static String generateName(RandomSource random) {
        List<String> first = firstNames;
        List<String> last = lastNames;

        String firstName = first.isEmpty() ? "Random" : first.get(random.nextInt(first.size()));
        String lastName = last.isEmpty() ? "Tourist" : last.get(random.nextInt(last.size()));

        return firstName + " " + lastName;
    }

    public static void load(ResourceManager resourceManager) {
        firstNames = readNames(resourceManager, Touristry.id("names/first_names.txt"));
        lastNames = readNames(resourceManager, Touristry.id("names/last_names.txt"));
    }

    private static List<String> readNames(ResourceManager resourceManager, Identifier id) {
        return resourceManager.getResource(id)
                .map(resource -> {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                            resource.open(),
                            StandardCharsets.UTF_8
                    ))) {
                        return reader.lines()
                                .map(String::trim)
                                .filter(line -> !line.isEmpty())
                                .filter(line -> !line.startsWith("#"))
                                .toList();
                    } catch (IOException | UncheckedIOException e) {
                        Touristry.LOGGER.error("Failed to read resource {}", id, e);
                        return null;
                    }
                })
                .orElseGet(List::of);
    }
}
