package org.bensam.touristry.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.bensam.touristry.ModEntities;
import org.bensam.touristry.Touristry;
import org.bensam.touristry.block.entity.AbstractExperienceBlockEntity;
import org.bensam.touristry.block.entity.TouristBeaconBlockEntity;
import org.bensam.touristry.config.ClothingOptionsLoader;
import org.bensam.touristry.config.ModServerConfigManager;
import org.bensam.touristry.config.Verbosity;
import org.bensam.touristry.entity.goal.*;
import org.bensam.touristry.entity.navigation.TouristPathNavigation;
import org.bensam.touristry.item.CameraModelType;
import org.bensam.touristry.tourism.TourismManager;
import org.bensam.touristry.tourism.TouristReview;
import org.bensam.touristry.tourism.VisitResult;
import org.bensam.touristry.tourism.experience.ItemPrice;
import org.bensam.touristry.tourism.experience.TouristExperience;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class TouristEntity extends AbstractVillager implements ContainerUser {
    private static final int BASE_MODEL_VARIANTS = 10;
    private static final float DEFAULT_NAV_PATH_LENGTH = 128;
    protected static final Identifier TOURIST_SPEED_VARIATION_ID = Touristry.id("tourist_speed_variation");

    private static final EntityDataAccessor<Integer> DATA_BASE_MODEL = SynchedEntityData.defineId(TouristEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_CLOTHING_VARIANT = SynchedEntityData.defineId(TouristEntity.class, EntityDataSerializers.STRING);

    private static final EntityDataAccessor<Boolean> DATA_CAMERA_ON_STICK = SynchedEntityData.defineId(TouristEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CROUCHING = SynchedEntityData.defineId(TouristEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_USING_CAMERA = SynchedEntityData.defineId(TouristEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_WAVING = SynchedEntityData.defineId(TouristEntity.class, EntityDataSerializers.BOOLEAN);

    private final TouristMind mind;
    private int baseModelVariant;
    private String clothingVariantKey = ClothingOptionsLoader.DEFAULT_KEY;
    private CameraModelType cameraModel;
    private ItemStack baseCamera;
    private ItemStack flashCamera;
    private List<ItemPrice> shoppingBag = new ArrayList<>();

    private boolean isEating;
    private BlockPos openContainer = null;
    private boolean registeredWithTourismManager;

    public TouristEntity(Level level) {
        this(ModEntities.TOURIST.get(), level);
    }

    public TouristEntity(EntityType<? extends TouristEntity> entityType, Level level) {
        super(entityType, level);
        // Only roll a new random appearance on the authoritative server side. If this ran on the client too
        // (e.g. when the client constructs its local entity instance upon receiving a spawn packet), the
        // client's own random roll would sometimes coincidentally match the synced-data default value
        // registered in defineSynchedData(), causing the server to omit that field from the spawn packet
        // (per SynchedEntityData.getNonDefaultValues()) and leaving the client's own mismatched roll in place.
        if (!level.isClientSide()) {
            this.setBaseModelVariant(this.generateBaseModelVariant());
            this.setClothingVariant(this.generateClothingVariant());
        }
        this.mind = new TouristMind(this);
        this.selectCameraModel();
        this.getNavigation().setCanOpenDoors(true);
        this.getNavigation().setCanFloat(true);
        this.getNavigation().setRequiredPathLength(DEFAULT_NAV_PATH_LENGTH);
        logActivity(Verbosity.LEVEL_1_DIAGNOSTICS,
                "Constructed tourist {} base={} clothing={}",
                this.uuid,
                this.baseModelVariant,
                this.clothingVariantKey
        );
    }

    // Instance creation helpers
    @Override
    protected PathNavigation createNavigation(Level level) {
        return new TouristPathNavigation(this, level);
    }

    public static AttributeSupplier.Builder createTouristAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.BLOCK_INTERACTION_RANGE, 4.5);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_BASE_MODEL, this.baseModelVariant);
        builder.define(DATA_CLOTHING_VARIANT, this.clothingVariantKey != null ? this.clothingVariantKey : "");

        builder.define(DATA_CAMERA_ON_STICK, false);
        builder.define(DATA_CROUCHING, false);
        builder.define(DATA_USING_CAMERA, false);
        builder.define(DATA_WAVING, false);
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor serverLevelAccessor, DifficultyInstance difficultyInstance, EntitySpawnReason entitySpawnReason, @Nullable SpawnGroupData spawnGroupData) {
        // Customize this tourist's movement speed.
        AttributeInstance speedAttribute = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttribute != null) {
            speedAttribute.addPermanentModifier(new AttributeModifier(
                    TOURIST_SPEED_VARIATION_ID,
                    this.generateSpeedModifier(),
                    AttributeModifier.Operation.ADD_VALUE
            ));
        }

        // Give tourists who are spawned via command some food to eat, for testing purposes.
        if (entitySpawnReason == EntitySpawnReason.COMMAND) {
            this.getInventory().addItem(new ItemStack(Items.APPLE, 3));
        }

        return super.finalizeSpawn(serverLevelAccessor, difficultyInstance, entitySpawnReason, spawnGroupData);
    }

    private int generateBaseModelVariant() {
        return this.random.nextIntBetweenInclusive(1, BASE_MODEL_VARIANTS);
    }

    private String generateClothingVariant() {
        return ClothingOptionsLoader.randomKey(this.random);
    }

    private double generateSpeedModifier() {
        double modifier = this.random.nextGaussian() * 0.03;
        if (this.random.nextFloat() < 0.05) {
            modifier += this.random.nextGaussian() * 0.05;
        }
        return Math.clamp(modifier, -0.1, 0.1);
    }

    private void selectCameraModel() {
        this.cameraModel = CameraModelType.getRandom(this.random);

        this.baseCamera = new ItemStack(this.cameraModel.getItem());
        if (this.cameraModel.hasBaseModelVariants()) {
            this.baseCamera.set(DataComponents.CUSTOM_MODEL_DATA, this.cameraModel.getRandomBaseModelData(this.random));
        }

        this.flashCamera = new ItemStack(this.cameraModel.getItem());
        if (this.cameraModel.hasFlashModelVariants()) {
            this.flashCamera.set(DataComponents.CUSTOM_MODEL_DATA, this.cameraModel.getRandomFlashModelData(this.random));
        }
    }

    // Persistence methods
    @Override
    protected void addAdditionalSaveData(ValueOutput valueOutput) {
        logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                "Saving {} ({}) base={} clothing={}",
                this.getPlainTextName(),
                this.uuid,
                this.baseModelVariant,
                this.clothingVariantKey
        );
        super.addAdditionalSaveData(valueOutput);
        valueOutput.putInt("BaseModelVariant", this.baseModelVariant);
        valueOutput.putString("ClothingVariantKey", this.clothingVariantKey);
        valueOutput.store("CameraModelVariant", CameraModelType.CODEC, this.cameraModel);
        valueOutput.store("BaseCamera", ItemStack.CODEC, this.baseCamera);
        valueOutput.store("FlashCamera", ItemStack.CODEC, this.flashCamera);
        if (!this.shoppingBag.isEmpty()) {
            valueOutput.store("ShoppingBag", ItemPrice.CODEC.listOf(), List.copyOf(this.shoppingBag));
        }
        this.mind.addAdditionalSaveData(valueOutput);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput valueInput) {
        super.readAdditionalSaveData(valueInput);
        this.setBaseModelVariant(valueInput.getIntOr("BaseModelVariant", this.baseModelVariant));
        this.setClothingVariant(valueInput.getStringOr("ClothingVariantKey", this.clothingVariantKey));
        this.cameraModel = valueInput.read("CameraModelVariant", CameraModelType.CODEC).orElse(this.cameraModel);
        this.baseCamera = valueInput.read("BaseCamera", ItemStack.CODEC).orElse(this.baseCamera);
        this.flashCamera = valueInput.read("FlashCamera", ItemStack.CODEC).orElse(this.flashCamera);
        this.shoppingBag = new ArrayList<>(
                valueInput.read("ShoppingBag", ItemPrice.CODEC.listOf()).orElse(List.of())
        );

        logActivity(Verbosity.LEVEL_2_DIAGNOSTICS,
                "Loaded {} ({}) base={} clothing={}",
                this.getPlainTextName(),
                this.uuid,
                this.baseModelVariant,
                this.clothingVariantKey
        );

        this.mind.readAdditionalSaveData(valueInput);

        if (this.level() instanceof ServerLevel serverLevel) {
            this.mind.onEntityLoaded(serverLevel);
        }
    }

    @Override
    public boolean save(ValueOutput valueOutput) {
        if (this.getVehicle() instanceof SeatEntity) {
            return this.saveAsPassenger(valueOutput);
        }
        return super.save(valueOutput);
    }

    @Override
    public boolean shouldBeSaved() {
        if (this.getVehicle() instanceof SeatEntity) {
            RemovalReason removalReason = this.getRemovalReason();
            return removalReason == null || removalReason.shouldSave();
        }
        return super.shouldBeSaved();
    }

    // Entity data helpers
    public int getBaseModelVariant() {
        return this.entityData.get(DATA_BASE_MODEL);
    }

    public void setBaseModelVariant(int value) {
        this.baseModelVariant = value;
        this.entityData.set(DATA_BASE_MODEL, value);
    }

    public String getClothingVariant() {
        return this.entityData.get(DATA_CLOTHING_VARIANT);
    }

    public void setClothingVariant(String value) {
        this.clothingVariantKey = value;
        this.entityData.set(DATA_CLOTHING_VARIANT, value);
    }

    public boolean isCrouching() {
        return this.entityData.get(DATA_CROUCHING);
    }

    public void setCrouching(boolean crouching) {
        this.entityData.set(DATA_CROUCHING, crouching);
    }

    public boolean isUsingCamera() {
        return this.entityData.get(DATA_USING_CAMERA);
    }

    public boolean isCameraOnStick() {
        return this.entityData.get(DATA_CAMERA_ON_STICK);
    }

    public void setUsingCamera(boolean usingCamera) {
        ItemStack camera = this.getCamera();

        if (usingCamera && !this.isBaby()) {
            this.giveItemToHold(camera);
        } else {
            if (this.hasHeldItem() && ItemStack.isSameItem(this.getMainHandItem(), camera)) {
                this.clearHeldItem();
            }
        }
        this.entityData.set(DATA_USING_CAMERA, usingCamera);
        this.entityData.set(DATA_CAMERA_ON_STICK, CameraModelType.isModelOnSelfieStick(camera.get(DataComponents.CUSTOM_MODEL_DATA)));
    }

    public boolean isWaving() {
        return this.entityData.get(DATA_WAVING);
    }

    protected void setWaving(boolean waving) {
        this.entityData.set(DATA_WAVING, waving);
    }

    public void setWavingAtEntity(Entity entity, boolean wave) {
        this.mind.setWavingAtEntity(entity, wave);
    }

    public static boolean wouldWaveAt(Entity entity) {
        return entity instanceof Player || entity instanceof AbstractVillager;
    }

    // Goal helpers
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this)); // JUMP
        this.goalSelector.addGoal(1, new MoveToTargetGoal(this)); // MOVE
        this.goalSelector.addGoal(2, new EatFoodGoal(this));
        this.goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(2, new OpenFenceGateGoal(this));
        this.goalSelector.addGoal(4, new TouristRandomStrollGoal(this, 0.6)); // MOVE
        this.goalSelector.addGoal(5, new TouristLookAtEntityGoal(this, Player.class, false, 18.0f, 0.02f)); // LOOK
        this.goalSelector.addGoal(5, new TouristLookAtEntityGoal(this, AbstractVillager.class, false, 20.0f, 0.02f)); // LOOK
        this.goalSelector.addGoal(5, new TouristLookAtEntityGoal(this, Animal.class, true, 8.0f, 0.02f)); // LOOK
        this.goalSelector.addGoal(6, new TouristRandomLookAroundGoal(this)); // LOOK
    }

    public void addExperienceGoal(Goal goal) {
        this.goalSelector.addGoal(3, goal);
    }

    public void removeExperienceGoal(Goal goal) {
        this.goalSelector.removeGoal(goal);
    }

    // Logging helpers
    public static void logActivity(Verbosity verbosityLevel, String message) {
        Verbosity verbosityConfig = ModServerConfigManager.getTouristEntityConfig().getVerbosityLevel();
        String format = "[TouristEntity] {}";

        if (verbosityLevel == Verbosity.ERRORS) {
            Touristry.LOGGER.error(format, message);
        } else if (verbosityLevel == Verbosity.GAMEPLAY_WARNINGS) {
            Touristry.LOGGER.warn(format, message);
        } else if (verbosityLevel.ordinal() <= verbosityConfig.ordinal()) {
            Touristry.LOGGER.info(format, message);
        }
    }

    public static void logActivity(Verbosity verbosityLevel, String message, Object... args) {
        Verbosity verbosityConfig = ModServerConfigManager.getTouristEntityConfig().getVerbosityLevel();
        String format = "[TouristEntity] " + message;

        if (verbosityLevel == Verbosity.ERRORS) {
            Touristry.LOGGER.error(format, args);
        } else if (verbosityLevel == Verbosity.GAMEPLAY_WARNINGS) {
            Touristry.LOGGER.warn(format, args);
        } else if (verbosityLevel.ordinal() <= verbosityConfig.ordinal()) {
            Touristry.LOGGER.info(format, args);
        }
    }

    public static void logGoalActivity(Verbosity verbosityLevel, Goal goal, String message, Object... args) {
        Verbosity verbosityConfig = ModServerConfigManager.getTouristEntityConfig().getVerbosityLevel();
        String format = "[TouristEntity] [" + goal.getClass().getSimpleName() + "] " + message;

        if (verbosityLevel == Verbosity.ERRORS) {
            Touristry.LOGGER.error(format, args);
        } else if (verbosityLevel == Verbosity.GAMEPLAY_WARNINGS) {
            Touristry.LOGGER.warn(format, args);
        } else if (verbosityLevel.ordinal() <= verbosityConfig.ordinal()) {
            Touristry.LOGGER.info(format, args);
        }
    }

    // Other helpers
    public void addToShoppingBag(ItemPrice newItem) {
        if (newItem.cost() == null) {
            logActivity(Verbosity.ERRORS,
                    "{} cannot add null cost item to shopping bag in addToShoppingBag(); caller should lookup default cost first",
                    this.getPlainTextName()
            );
            return;
        }

        for (ItemPrice bagItem : this.shoppingBag) {
            if (ItemStack.isSameItemSameComponents(bagItem.itemForSale(), newItem.itemForSale()) &&
                    ItemStack.isSameItemSameComponents(bagItem.cost(), newItem.cost())
            ) {
                bagItem.itemForSale().grow(newItem.itemForSale().getCount());
                bagItem.cost().grow(newItem.cost().getCount());
                return;
            }
        }

        this.shoppingBag.add(new ItemPrice(newItem.itemForSale(), newItem.cost()));
    }

    public void removeFromShoppingBag(ItemPrice itemPrice) {
        this.shoppingBag.remove(itemPrice);
    }

    public void applyExperienceToWorld(
            ServerLevel serverLevel,
            TouristReview review,
            @Nullable SoundEvent soundEvent
    ) {
        Component targetName = Component.literal("no specific target");

        switch (review.reviewTarget()) {
            case BEACON -> {
                TouristBeaconBlockEntity beaconBlockEntity = TourismManager.getBeaconBlockEntity(serverLevel, this.getBeaconTarget());
                if (beaconBlockEntity != null) {
                    targetName = beaconBlockEntity.getDisplayName();
                    if (review.applyRatingToTarget()) {
                        beaconBlockEntity.rateVisit(review.result(), serverLevel.getDayTime());
                    }
                }
            }

            case EXPERIENCE -> {
                TouristExperience experience = TourismManager.getTouristExperienceByPos(this.getExperienceTarget());
                if (experience != null) {
                    targetName = experience.getDisplayName();
                    if (review.applyRatingToTarget()) {
                        experience.rateVisit(review.result(), serverLevel.getDayTime());
                    }
                }
            }

            case NEAREST -> {
                TouristBeaconBlockEntity closestBeacon = TourismManager.findClosestBeaconEntity(this.blockPosition());
                AbstractExperienceBlockEntity closestExperience = TourismManager.findClosestExperience(this.blockPosition());

                if (closestBeacon != null || closestExperience != null) {
                    double closestBeaconDistanceSq = closestBeacon == null ? Double.MAX_VALUE : closestBeacon.getBlockPos().distSqr(this.blockPosition());
                    double closestExperienceDistanceSq = closestExperience == null ? Double.MAX_VALUE : closestExperience.getBlockPos().distSqr(this.blockPosition());
                    if (closestBeaconDistanceSq < closestExperienceDistanceSq && closestBeaconDistanceSq < ModServerConfigManager.getTourismManagerConfig().getMaxDistanceToExperienceSquared()) {
                        targetName = closestBeacon.getDisplayName();
                        if (review.applyRatingToTarget()) {
                            closestBeacon.rateVisit(review.result(), serverLevel.getDayTime());
                        }
                    } else if (closestExperienceDistanceSq < ModServerConfigManager.getTourismManagerConfig().getMaxDistanceToExperienceSquared()) {
                        targetName = closestExperience.getDisplayName();
                        if (review.applyRatingToTarget()) {
                            closestExperience.rateVisit(review.result(), serverLevel.getDayTime());
                        }
                    }
                }
            }

            default -> {}
        }

        MutableComponent message = review.prependTouristName() ? this.getDisplayName().copy().append(" ") : Component.empty();
        if (review.reviewMessage() != null) {
            message.append(review.reviewMessage());
            if (review.appendTargetNameOrPos()) {
                message.append(Component.literal(" ")).append(targetName);
            }
        } else {
            message.append(Component.literal("logged a " + review.result().name() + " experience from " + this.blockPosition().toShortString()));
            if (review.appendTargetNameOrPos()) {
                message.append(Component.literal(" for ")).append(targetName);
            }
        }

        if (review.announceToNearbyPlayers()) {
            this.sendMessageToNearbyPlayers(serverLevel, message);
        }

        if (soundEvent != null) {
            this.playSound(soundEvent);
        }

        logActivity(review.result().getLogLevel(), message.getString());
    }

    public void clearHeldItem() {
        this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    public void clearShoppingBag() {
        this.shoppingBag.clear();
    }

    @Override
    public void die(DamageSource damageSource) {
        if (this.level() instanceof ServerLevel serverLevel) {
            // Drop everything in shopping bag.
            this.dropAll();

            // Record experience.
            MutableComponent experienceMessage = damageSource.getLocalizedDeathMessage(this).copy();
            VisitResult visitResult = null;
            if (this.isTraveling()) {
                experienceMessage.append(Component.literal(" while traveling to"));
                visitResult = VisitResult.KILLED_EN_ROUTE;
            } else if (this.isAtTouristLocation()) {
                experienceMessage.append(Component.literal(" while at"));
                visitResult = VisitResult.KILLED_ON_PREMISES;
            } else if (this.isWandering()) {
                experienceMessage.append(Component.literal(" while wandering"));
                visitResult = VisitResult.KILLED_ON_PREMISES;
            }

            if (visitResult != null) {
                TouristReview review = new TouristReview(
                        this.mind.getState().reviewTarget(),
                        visitResult,
                        true,
                        true,
                        experienceMessage,
                        false,
                        true
                );
                this.mind.recordExperience(serverLevel, review);
            }

            // Perform tourist mind housekeeping, if needed.
            this.mind.onDeath(serverLevel);
        }

        super.die(damageSource);
    }

    public void dropAll() {
        // Drop contents of shopping bag.
        if (!this.shoppingBag.isEmpty()) {
            for (ItemPrice bagItem : this.shoppingBag) {
                this.drop(bagItem.itemForSale(), true, false);
            }

            this.shoppingBag.clear();
        }
    }

    public @Nullable BlockPos getBeaconTarget() {
        return this.mind.getBeaconPos();
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(@NonNull ServerLevel serverLevel, @NonNull AgeableMob ageableMob) {
        return null; // not applicable
    }

    protected ItemStack getCamera() {
        return this.isCameraFlashNeeded() ? this.flashCamera : this.baseCamera;
    }

    @Override
    public double getContainerInteractionRange() {
        return this.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.VILLAGER_DEATH;
    }

    public float getDefaultNavPathLength() {
        return DEFAULT_NAV_PATH_LENGTH;
    }

    public @Nullable BlockPos getExperienceTarget() {
        return this.mind.getExperiencePos();
    }

    private static MutableComponent getHurtMessage(DamageSource damageSource) {
        if (damageSource.getEntity() == null && damageSource.getDirectEntity() == null) {
            return Component.literal("hurt");
        } else if (damageSource.getEntity() == null) {
            return Component.literal("hurt by ").append(damageSource.getDirectEntity().getDisplayName());
        } else {
            return Component.literal("hurt by ").append(damageSource.getEntity().getDisplayName());
        }
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return SoundEvents.VILLAGER_HURT;
    }

    public TouristMind getMind() {
        return this.mind;
    }

    public ItemStack getRandomFoodFromInventory() {
        SimpleContainer inventory = this.getInventory();
        List<Integer> foodSlots = new ArrayList<>();

        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack itemStack = inventory.getItem(i);
            if (!itemStack.isEmpty() && TouristItemInterest.FOOD.isAMatch(itemStack, this.level())) {
                foodSlots.add(i);
            }
        }

        if (foodSlots.isEmpty()) {
            return ItemStack.EMPTY;
        }

        int randomSlot = foodSlots.get(this.random.nextInt(foodSlots.size()));
        ItemStack itemStack = inventory.getItem(randomSlot);
        ItemStack returnStack = itemStack.copyWithCount(1);
        itemStack.shrink(1);

        return returnStack;
    }

    public List<ItemPrice> getShoppingBag() {
        return List.copyOf(this.shoppingBag);
    }

    public int getTicksAtCurrentTarget() {
        return this.mind.getTicksAtCurrentTarget();
    }

    public void giveItemToHold(ItemStack itemStack) {
        this.setItemSlot(EquipmentSlot.MAINHAND, itemStack);
    }

    @Override
    public boolean hasContainerOpen(ContainerOpenersCounter containerOpenersCounter, BlockPos blockPos) {
        if (this.openContainer == null) {
            return false;
        }

        BlockState blockState = this.level().getBlockState(this.openContainer);
        return this.openContainer.equals(blockPos)
                || (blockState.getBlock() instanceof ChestBlock
                    && blockState.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && ChestBlock.getConnectedBlockPos(this.openContainer, blockState).equals(blockPos));
    }

    public boolean hasFood() {
        return this.getInventory().hasAnyMatching(itemStack -> TouristItemInterest.FOOD.isAMatch(itemStack, this.level()));
    }

    public boolean hasHeldItem() {
        return !(this.getMainHandItem().isEmpty());
    }

    public boolean hasNeutralPose() {
        return !this.isEating() && !this.isWaving() && !this.isCrouching() && !this.isUsingCamera();
    }

    @Override
    public boolean hurtServer(ServerLevel serverLevel, DamageSource damageSource, float f) {
        MutableComponent experienceMessage = getHurtMessage(damageSource);
        VisitResult visitResult = null;

        if (this.isTraveling()) {
            if (!this.mind.hasReportedHurtEnRoute()) {
                visitResult = VisitResult.HURT_EN_ROUTE;
                this.mind.updateMood(visitResult);
                experienceMessage.append(Component.literal(" while traveling to"));
            }
        } else if (this.isAtTouristLocation()) {
            if (!this.mind.hasReportedHurtOnPremises()) {
                this.mind.updateMood(VisitResult.HURT_ON_PREMISES);
                experienceMessage.append(Component.literal(" while at"));
            }
        } else if (this.isWandering()) {
            if (!this.mind.hasReportedHurtOnPremises()) {
                this.mind.updateMood(VisitResult.HURT_ON_PREMISES);
                experienceMessage.append(Component.literal(" while wandering"));
            }
        }

        if (visitResult != null) {
            TouristReview review = new TouristReview(
                    this.mind.getState().reviewTarget(),
                    visitResult,
                    true,
                    true,
                    experienceMessage,
                    true,
                    true
            );
            this.mind.recordExperience(serverLevel, review);
        }

        return super.hurtServer(serverLevel, damageSource, f);
    }

    public boolean isAtExperienceTarget() {
        return this.mind.getState().isAtTarget();
    }

    public boolean isAtTouristLocation() {
        return this.mind.getState().isAtTouristLocation();
    }

    private boolean isCameraFlashNeeded() {
        Vec3 eyePos = this.position().add(0, this.getEyeHeight(), 0);
        BlockPos eyeBlockPos = BlockPos.containing(eyePos);
        return TourismManager.isCameraLightLevelLow(this.level(), eyeBlockPos);
    }

    public boolean isEating() {
        return this.isEating;
    }

    public boolean isLookingAround() {
        return this.mind.getState().isLookingAround();
    }

    public boolean isTraveling() {
        return this.mind.getState().isTraveling();
    }

    public boolean isWandering() {
        return this.mind.getState().isWandering();
    }

    public void onDespawn(ServerLevel serverLevel) {
        serverLevel.gameEvent(GameEvent.TELEPORT, this.position(), GameEvent.Context.of(this));
        this.playTeleportEffects(serverLevel);

        TourismManager.unregisterTourist(this);
        this.discard();
    }

    @Override
    public void onRemoval(Entity.@NonNull RemovalReason removalReason) {
        logActivity(Verbosity.LEVEL_1_DIAGNOSTICS,
                "{} ({}) removed because {}",
                this.getPlainTextName(),
                this.getUUID(),
                removalReason
        );

        if (this.level() instanceof ServerLevel) {
            TourismManager.unregisterTourist(this);
            this.registeredWithTourismManager = false;
        }

        super.onRemoval(removalReason);
    }

    public void playTeleportEffects(ServerLevel serverLevel) {
        serverLevel.broadcastEntityEvent(this, EntityEvent.TELEPORT); // teleport particle effects
        this.playSound(SoundEvents.ENDERMAN_TELEPORT);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false; // prevents entity from de-spawning due to distance from players
    }

    @Override
    protected void rewardTradeXp(@NonNull MerchantOffer merchantOffer) {
        // not applicable
    }

    public void setEating(boolean eating) {
        this.isEating = eating;
    }

    public void setOpenContainer(BlockPos blockPos) {
        this.openContainer = blockPos;
    }

    public void stopNavigation() {
        this.getNavigation().stop();
    }

    @Override
    public void stopSleeping() {
        super.stopSleeping();

        if (this.level() instanceof ServerLevel serverLevel) {
            this.mind.onStopSleeping(serverLevel);
        }
    }

    public void takePicture() {
        if (this.isUsingCamera()) {
            if (this.isCameraFlashNeeded()) {
                this.playSound(this.cameraModel.getWithFlashSound());
            } else {
                this.playSound(this.cameraModel.getBaseSound());
            }
        }
    }

    @Override
    public void tick() {
        super.tick();

        if (this.isRemoved()) {
            return;
        }

        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        if (this.mind.getState() == TouristState.FINISHED) {
            TourismManager.unregisterTourist(this);
            this.discard();
            return;
        }

        if (TourismManager.shouldForceDespawn(this)) {
            this.dropAll();
            this.mind.onForcedDespawn(serverLevel);
            return;
        }

        if (!this.registeredWithTourismManager) {
            TourismManager.registerTourist(this);
            this.registeredWithTourismManager = true;
        }

        this.mind.tick(serverLevel);
    }

    @Override
    protected void updateTrades(@NonNull ServerLevel serverLevel) {
        // not applicable
    }

    private void sendMessageToNearbyPlayers(ServerLevel serverLevel, Component message) {
        double radiusSq = 70.0 * 70.0;

        for (ServerPlayer player : serverLevel.players()) {
            if (player.distanceToSqr(this) <= radiusSq) {
                player.sendSystemMessage(message);
            }
        }
    }
}
