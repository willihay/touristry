package org.bensam.touristry.command;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.block.entity.AbstractExperienceBlockEntity;
import org.bensam.touristry.block.entity.TouristBeaconBlockEntity;
import org.bensam.touristry.entity.TouristEntity;
import org.bensam.touristry.tourism.TourismManager;
import org.bensam.touristry.tourism.TouristEconomy;
import org.bensam.touristry.tourism.experience.ExperienceTarget;
import org.bensam.touristry.tourism.experience.ItemPrice;
import org.bensam.touristry.tourism.experience.TouristExperience;
import org.bensam.touristry.tourism.experience.TouristLocationStats;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@SuppressWarnings("SameReturnValue")
public final class PlayerCommands {
    private PlayerCommands() {}

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("beacon")
                .then(addBeaconActions(
                        Commands.argument("beaconPos", BlockPosArgument.blockPos()),
                        ctx -> TourCommand.requireBeacon(
                                ctx.getSource(),
                                BlockPosArgument.getLoadedBlockPos(ctx, "beaconPos"))))
                .then(addBeaconActions(
                        Commands.literal("nearest"),
                        ctx -> TourCommand.requireNearestBeacon(ctx.getSource()))));

        root.then(Commands.literal("experience")
                .then(addExperienceActions(
                        Commands.argument("experiencePos", BlockPosArgument.blockPos()),
                        ctx -> TourCommand.requireExperience(
                                ctx.getSource(),
                                BlockPosArgument.getLoadedBlockPos(ctx, "experiencePos"))))
                .then(addExperienceActions(
                        Commands.literal("nearest"),
                        ctx -> TourCommand.requireNearestExperience(ctx.getSource()))));

        root.then(Commands.literal("list")
                .then(Commands.literal("beacons")
                        .executes(ctx -> listBeacons(ctx.getSource())))
                .then(Commands.literal("experiences")
                        .executes(ctx -> listExperiences(ctx.getSource())))
                .then(Commands.literal("tourists")
                        .executes(ctx -> listTourists(ctx.getSource())))
                .then(Commands.literal("touristSchedule")
                        .executes(ctx -> listTouristSchedule(ctx.getSource())))
                .then(Commands.literal("touristStatistics")
                        .executes(ctx -> listTouristStatistics(ctx.getSource()))));

        root.then(Commands.literal("next")
                .executes(ctx -> showNextSpawn(ctx.getSource())));

        root.then(Commands.literal("now")
                .executes(ctx -> showTimeAndDay(ctx.getSource())));

        root.then(Commands.literal("advanceTime")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("nextDay")
                        .executes(ctx -> setTimeNextDay(ctx.getSource())))
                .then(Commands.literal("nextSpawn")
                        .executes(ctx -> setTimeNextSpawn(ctx.getSource())))
                .then(Commands.literal("nextSunrise")
                        .executes(ctx -> setTimeNextSunrise(ctx.getSource())))
                .then(Commands.literal("nextSunset")
                        .executes(ctx -> setTimeNextSunset(ctx.getSource()))));
    }

    private static void showStats(CommandSourceStack source, TouristLocationStats stats, boolean showFailedSpawns) {
        source.sendSuccess(() -> Component.literal(
                        " - reputation: " + String.format("%.2f", stats.getReputation())
                                + "; total visits: " + stats.getTotalVisits()),
                false);
        source.sendSuccess(() -> Component.literal(
                        " - completed visits: " + stats.getCompletedVisits()
                                + "; abandoned visits: " + stats.getAbandonedVisits()),
                false);
        if (showFailedSpawns) {
            source.sendSuccess(() -> Component.literal(
                    " - failed spawns: " + stats.getFailedSpawns()
                            + "; navigation failures: " + stats.getNavFailures()),
                    false);
        }
        source.sendSuccess(() -> Component.literal(
                        " - closed early: " + stats.getClosedEarly()),
                false);
        source.sendSuccess(() -> Component.literal(
                        " - unaffordable to tourist: " + stats.getUnaffordable()
                                + "; failed payments: " + stats.getPaymentFailed()),
                false);
        source.sendSuccess(() -> Component.literal(
                        " - tourists hurt: " + stats.getTouristsHurt()
                                + "; tourists killed: " + stats.getTouristsKilled()),
                false);
        long lastVisitTicks = stats.getLastVisitTime();
        String lastVisit = lastVisitTicks == 0 ? "never" : TourismManager.getFriendlyTimeOfDay(lastVisitTicks, true, false);
        source.sendSuccess(() -> Component.literal(
                        " - last visit: " + lastVisit),
                false);
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T addBeaconActions(
            T parent,
            TourCommand.BeaconResolver resolver
    ) {
        return parent
                .then(Commands.literal("info")
                        .executes(ctx -> showBeaconInfo(
                                ctx.getSource(),
                                resolver.resolve(ctx))))
                .then(Commands.literal("toggleStatus")
                        .executes(ctx -> toggleBeaconStatus(
                                ctx.getSource(),
                                resolver.resolve(ctx))));
    }

    private static int showBeaconInfo(CommandSourceStack source, TouristBeaconBlockEntity beaconBlockEntity) {
        // beacon name
        Component message = beaconBlockEntity.getName().copy()
                .append(Component.literal(" @ " + beaconBlockEntity.getBlockPos().toShortString() + " info:"));
        source.sendSuccess(() -> message, false);

        // business status
        source.sendSuccess(() -> Component.literal(" - status: " + (beaconBlockEntity.isOpenForBusiness() ? "open for business" : "closed for business")), false);

        // nearby experiences
        List<TouristExperience> experiences = TourismManager.getTouristExperiencesNearBeacon(source.getLevel(), beaconBlockEntity);
        source.sendSuccess(() -> Component.literal(" - nearby experiences: " + experiences.size()), false);
        if (!experiences.isEmpty()) {
            for (TouristExperience experience : experiences) {
                MutableComponent experienceMessage = Component.literal("   - ")
                        .append(experience.getDisplayName());
                if (experience instanceof AbstractExperienceBlockEntity experienceBlockEntity) {
                    if (experienceBlockEntity.hasCustomName()) {
                        experienceMessage.append(Component.literal(" ("))
                                .append(experienceBlockEntity.getBlockState().getBlock().getName())
                                .append(Component.literal(")"));
                    }
                }
                experienceMessage.append(Component.literal(" @ " + experience.getBlockPos().toShortString()));
                source.sendSuccess(() -> experienceMessage, false);
            }
        }

        // stats
        TouristLocationStats stats = beaconBlockEntity.getStatistics();
        showStats(source, stats, true);

        // uuid
        source.sendSuccess(() -> Component.literal(" - uuid: " + beaconBlockEntity.getUUID().toString()), false);

        return 1;
    }

    private static int toggleBeaconStatus(CommandSourceStack source, TouristBeaconBlockEntity beaconBlockEntity) {
        beaconBlockEntity.setOpenForBusiness(!beaconBlockEntity.isOpenForBusiness());

        Component message = beaconBlockEntity.getName().copy()
                .append(Component.literal(" @ " + beaconBlockEntity.getBlockPos().toShortString() + " is now "))
                .append(Component.translatable(beaconBlockEntity.isOpenForBusiness()
                        ? "message.touristry.tourist_block.status.open_for_business"
                        : "message.touristry.tourist_block.status.closed_for_business"));
        source.sendSuccess(() -> message,  false);
        return 1;
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T addExperienceActions(
            T parent,
            TourCommand.ExperienceResolver resolver
    ) {
        return parent
                .then(Commands.literal("info")
                        .executes(ctx -> showExperienceInfo(
                                ctx.getSource(),
                                resolver.resolve(ctx))))
                .then(Commands.literal("toggleStatus")
                        .executes(ctx -> toggleExperienceStatus(
                                ctx.getSource(),
                                resolver.resolve(ctx))))
                .then(Commands.literal("toggleOrderedTargets")
                        .executes(ctx -> toggleOrderedTargets(
                                ctx.getSource(),
                                resolver.resolve(ctx))));
    }

    private static int showExperienceInfo(CommandSourceStack source, AbstractExperienceBlockEntity experienceBlockEntity) {
        // beacon name
        Component message = experienceBlockEntity.getName().copy()
                .append(Component.literal(" @ " + experienceBlockEntity.getBlockPos().toShortString() + " info:"));
        source.sendSuccess(() -> message, false);

        // business status
        source.sendSuccess(() -> Component.literal(" - status: " + (experienceBlockEntity.isOpenForBusiness() ? "open for business" : "closed for business")), false);

        // targets
        List<ExperienceTarget> targets = experienceBlockEntity.getTargets(source.getLevel());
        source.sendSuccess(() -> Component.literal(" - targets: " + targets.size())
                .append(experienceBlockEntity.isTargetListOrdered() ? " (visited in order)" : " (visited randomly)"), false);
        /* listing all targets is probably too much info; move to its own command if needed in the future
        for (ExperienceTarget target : targets) {
            Component targetMessage = Component.literal("   - ")
                    .append(target.getDisplayName(source.getLevel()))
                    .append(Component.literal(" @ " + target.pos().toShortString()));
            source.sendSuccess(() -> targetMessage, false);
        }
         */

        // stats
        TouristLocationStats stats = experienceBlockEntity.getStatistics();
        showStats(source, stats, false);

        // inventory
        MutableComponent inventoryMessage = Component.literal(" - inventory: ");
        Map<Item, Integer> totals = new LinkedHashMap<>();
        for (int i = 0; i < experienceBlockEntity.getPaymentSlotSize(); ++i) {
            ItemStack itemStack = experienceBlockEntity.getItem(i);
            if (!itemStack.isEmpty()) {
                totals.merge(itemStack.getItem(), itemStack.getCount(), Integer::sum);
            }
        }
        if (totals.isEmpty()) {
            inventoryMessage.append(Component.literal("empty"));
        } else {
            boolean first = true;
            for (Map.Entry<Item, Integer> entry : totals.entrySet()) {
                if (!first) {
                    inventoryMessage.append("; ");
                }
                inventoryMessage.append(entry.getKey().getName().copy());
                inventoryMessage.append(": " + entry.getValue());
                first = false;
            }
        }
        source.sendSuccess(() -> inventoryMessage, false);

        // uuid
        source.sendSuccess(() -> Component.literal(" - uuid: " + experienceBlockEntity.getUUID().toString()), false);

        return 1;
    }

    private static int toggleExperienceStatus(CommandSourceStack source, AbstractExperienceBlockEntity experienceBlockEntity) {
        experienceBlockEntity.setOpenForBusiness(!experienceBlockEntity.isOpenForBusiness());

        Component message = experienceBlockEntity.getName().copy()
                .append(Component.literal(" @ " + experienceBlockEntity.getBlockPos().toShortString() + " is now "))
                .append(Component.translatable(experienceBlockEntity.isOpenForBusiness()
                        ? "message.touristry.tourist_block.status.open_for_business"
                        : "message.touristry.tourist_block.status.closed_for_business"));
        source.sendSuccess(() -> message,  false);
        return 1;
    }

    private static int toggleOrderedTargets(CommandSourceStack source, AbstractExperienceBlockEntity experienceBlockEntity) {
        experienceBlockEntity.setOrderedTargets(!experienceBlockEntity.isTargetListOrdered());

        Component message = Component.translatable(experienceBlockEntity.isTargetListOrdered()
                        ? "message.touristry.tourist_block.targets.ordered"
                        : "message.touristry.tourist_block.targets.randomized",
                experienceBlockEntity.getPlainTextName());
        source.sendSuccess(() -> message,  false);
        return 1;
    }

    private static int listBeacons(CommandSourceStack source) {
        List<TouristBeaconBlockEntity> loadedBeacons = TourismManager.getTouristBeacons(source.getServer().overworld());
        if (loadedBeacons.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No tourist beacons found"), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Tourist beacon locations:"), false);

        for (int i = 0; i < loadedBeacons.size(); ++i) {
            TouristBeaconBlockEntity beaconBlockEntity = loadedBeacons.get(i);
            Component message = Component.literal((i + 1) + ") ")
                    .append(beaconBlockEntity.getName())
                    .append(Component.literal(" @ " + beaconBlockEntity.getBlockPos().toShortString() + " ("))
                    .append(Component.translatable(beaconBlockEntity.isOpenForBusiness()
                            ? "message.touristry.tourist_block.status.open_for_business"
                            : "message.touristry.tourist_block.status.closed_for_business"))
                    .append(Component.literal(")"));
            source.sendSuccess(() -> message, false);
        }
        return 1;
    }

    private static int listExperiences(CommandSourceStack source) {
        List<TouristExperience> loadedExperiences = TourismManager.getTouristExperiences(source.getServer().overworld());
        if (loadedExperiences.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No tourist experiences found"), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Tourist experiences:"), false);

        for (int i = 0; i < loadedExperiences.size(); ++i) {
            TouristExperience experience = loadedExperiences.get(i);
            MutableComponent name = experience.getDisplayName().copy();
            if (experience.hasCustomName()) {
                name.append(" (")
                        .append(experience.getDefaultName())
                        .append(")");
            }
            Component message = Component.literal((i + 1) + ") ")
                    .append(name)
                    .append(Component.literal(" @ " + experience.getBlockPos().toShortString()));
            source.sendSuccess(() -> message, false);
        }
        return 1;
    }

    private static int listTourists(CommandSourceStack source) {
        List<TouristEntity> tourists = TourismManager.getTourists();
        if (tourists.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No tourists currently in this world"), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Tourists:"), false);

        for (int i = 0; i < tourists.size(); i++) {
            TouristEntity touristEntity = tourists.get(i);
            Component message = Component.literal((i + 1) + ") ")
                    .append(touristEntity.getName())
                    .append(" @ " + touristEntity.blockPosition().toShortString());
            source.sendSuccess(() -> message, false);

            Component attributesMessage = Component.literal("   - Speed: " + String.format("%.2f", touristEntity.getAttributeValue(Attributes.MOVEMENT_SPEED)));
            source.sendSuccess(() -> attributesMessage, false);

            Component stateMessage = Component.literal("   - State: ")
                    .append(touristEntity.getMind().getStateForLogging());
            source.sendSuccess(() -> stateMessage, false);

            int visitDays = touristEntity.getMind().getVisitDayNumber();
            source.sendSuccess(() -> Component.literal("   - Current visit: " + visitDays + (visitDays == 1 ? " day" : " days")), false);

            if (touristEntity.getMind().isStayingOvernight()) {
                Component overnightMessage1 = Component.literal("   - Sleep time: ")
                        .append(TourismManager.getFriendlyTimeOfDay(touristEntity.getMind().getSleepTimeTicks(), false, true));
                source.sendSuccess(() -> overnightMessage1, false);

                Component overnightMessage2 = Component.literal("   - Wake time: ")
                        .append(TourismManager.getFriendlyTimeOfDay(touristEntity.getMind().getWakeTimeTicks(), false, true));
                source.sendSuccess(() -> overnightMessage2, false);
            } else {
                Component overnightMessage = Component.literal("   - Leave time: ")
                        .append(TourismManager.getFriendlyTimeOfDay(touristEntity.getMind().getLeaveTimeTicks(), false, true));
                source.sendSuccess(() -> overnightMessage, false);
            }

            Component interestsMessage = Component.literal("   - Interests: ")
                    .append(touristEntity.getMind().getInterests().stream().map(Enum::toString).collect(Collectors.joining(", ")));
            source.sendSuccess(() -> interestsMessage, false);
        }
        return 1;
    }

    private static int listTouristSchedule(CommandSourceStack source) {
        List<TourismManager.ScheduledTouristSpawn> pendingSpawns = TourismManager.getPendingSpawns();
        if (pendingSpawns.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No remaining tourists scheduled for today"), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Remaining tourist arrivals scheduled for today:"), false);

        for (int i = 0; i < pendingSpawns.size(); i++) {
            TourismManager.ScheduledTouristSpawn spawn = pendingSpawns.get(i);
            MutableComponent message = Component.literal((i + 1) + ") " + TourismManager.getFriendlyTimeOfDay(spawn.timeOfDay(), false, false) + " for ");
            TouristBeaconBlockEntity beaconBlockEntity = TourismManager.getBeaconBlockEntityByUUID(spawn.beaconUUID());
            if (beaconBlockEntity != null) {
                message.append(beaconBlockEntity.getName().copy());
                message.append(Component.literal(" @ " + beaconBlockEntity.getBlockPos().toShortString()));
            } else {
                message.append(Component.literal("beacon UUID: " + spawn.beaconUUID()));
            }
            source.sendSuccess(() -> message, false);
        }
        return 1;
    }

    private static int listTouristStatistics(CommandSourceStack source) {
        source.sendSuccess(
                () -> Component.literal("Highest recorded tourist daily budget: " + String.format("%.2f", TourismManager.getRecordHighestTouristBudget()) + " emeralds"),
                false
        );

        ItemPrice mostValuablePurchase = TourismManager.getRecordMostValuablePurchase();
        if (mostValuablePurchase.cost() != null && !mostValuablePurchase.cost().isEmpty()) {
            float value = TouristEconomy.getEmeraldEquivalent(mostValuablePurchase.cost());
            source.sendSuccess(
                    () -> Component.literal("Most valuable purchase: ")
                            .append(String.valueOf(mostValuablePurchase.itemForSale().getCount()))
                            .append(" ")
                            .append(mostValuablePurchase.itemForSale().getStyledHoverName())
                            .append(" for ")
                            .append(String.valueOf(mostValuablePurchase.cost().getCount()))
                            .append(" ")
                            .append(mostValuablePurchase.cost().getStyledHoverName())
                            .append(" worth " + value + " emeralds"),
                    false
            );
        } else {
            source.sendSuccess(
                    () -> Component.literal("Most valuable purchase: (no record)"),
                    false
            );
        }

        source.sendSuccess(
                () -> Component.literal("Longest stay: " + TourismManager.getRecordLongestStay() + " nights"),
                false
        );

        return 1;
    }

    private static int showNextSpawn(CommandSourceStack source) {
        List<TourismManager.ScheduledTouristSpawn> pendingSpawns = TourismManager.getPendingSpawns();
        if (pendingSpawns.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No pending tourist spawns"), false);
            return 1;
        }

        TourismManager.ScheduledTouristSpawn nextSpawn = pendingSpawns.getFirst();
        MutableComponent message = Component.literal("Next spawn at " + TourismManager.getFriendlyTimeOfDay(nextSpawn.timeOfDay(), false, false) + " for ");
        TouristBeaconBlockEntity beaconBlockEntity = TourismManager.getBeaconBlockEntityByUUID(nextSpawn.beaconUUID());
        if (beaconBlockEntity != null) {
            message.append(beaconBlockEntity.getName().copy());
            message.append(Component.literal(" @ " + beaconBlockEntity.getBlockPos().toShortString()));
        } else {
            message.append(Component.literal("beacon UUID: " + nextSpawn.beaconUUID()));
        }
        source.sendSuccess(() -> message, false);
        return 1;
    }

    private static int showTimeAndDay(CommandSourceStack source) {
        ServerLevel overworld = source.getServer().overworld();
        var player = source.getPlayer();
        if (player != null) {
            Vec3 eyePos = player.position().add(0, player.getEyeHeight(), 0);
            BlockPos eyeBlockPos = BlockPos.containing(eyePos);
            boolean isLowLight = TourismManager.isCameraLightLevelLow(source.getLevel(), eyeBlockPos);
            source.sendSuccess(() -> Component.literal("Current time: " + TourismManager.getFriendlyTimeOfDay(overworld.getDayTime(), true, true) + "; Camera light: " + (isLowLight ? "low" : "normal")), false);
        } else {
            source.sendSuccess(() -> Component.literal("Current time: " + TourismManager.getFriendlyTimeOfDay(overworld.getDayTime(), true, true)), false);
        }
        return 1;
    }

    private static int setTimeNextDay(CommandSourceStack source) {
        long currentDay = source.getServer().overworld().getDayTime() / 24000L;
        long newDayTime = (currentDay + 1L) * 24000L;
        return setTime(source, newDayTime);
    }

    private static int setTimeNextSpawn(CommandSourceStack source) {
        List<TourismManager.ScheduledTouristSpawn> pendingSpawns = TourismManager.getPendingSpawns();
        if (pendingSpawns.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No pending tourist spawns"), false);
            return (int) (source.getLevel().getDayTime() % 24000L);
        }

        TourismManager.ScheduledTouristSpawn nextSpawn = pendingSpawns.getFirst();
        long currentDayTime = source.getServer().overworld().getDayTime();
        long currentDay = currentDayTime / 24000L;
        return setTime(source, (currentDay * 24000L) + nextSpawn.timeOfDay());
    }

    private static int setTimeNextSunrise(CommandSourceStack source) {
        long currentDayTime = source.getServer().overworld().getDayTime();
        long currentDay = currentDayTime / 24000L;
        long currentTickTime = currentDayTime % 24000L;
        if (currentTickTime <= 23000L) {
            return setTime(source, (currentDay * 24000L) + 23000L);
        } else {
            return setTime(source, ((currentDay + 1L) * 24000L) + 23000L);
        }
    }

    private static int setTimeNextSunset(CommandSourceStack source) {
        long currentDayTime = source.getServer().overworld().getDayTime();
        long currentDay = currentDayTime / 24000L;
        long currentTickTime = currentDayTime % 24000L;
        if (currentTickTime <= 12000L) {
            return setTime(source, (currentDay * 24000L) + 12000L);
        } else {
            return setTime(source, ((currentDay + 1L) * 24000L) + 12000L);
        }
    }

    private static int setTime(CommandSourceStack source, long newTime) {
        for (ServerLevel serverLevel : source.getServer().getAllLevels()) {
            serverLevel.setDayTime(newTime);
        }

        source.getServer().forceTimeSynchronization();
        source.sendSuccess(() -> Component.literal("Time change: " + TourismManager.getFriendlyTimeOfDay(newTime, true, true)), true);
        return (int) (source.getLevel().getDayTime() % 24000L);
    }
}
