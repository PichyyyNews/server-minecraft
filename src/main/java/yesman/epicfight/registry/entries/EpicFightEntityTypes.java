package yesman.epicfight.registry.entries;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.entity.AreaEffectBreath;
import yesman.epicfight.world.entity.BellCollisionEntity;
import yesman.epicfight.world.entity.DeathHarvestOrb;
import yesman.epicfight.world.entity.DodgeLocationIndicator;
import yesman.epicfight.world.entity.DroppedNetherStar;
import yesman.epicfight.world.entity.TrainingDummyEntity;
import yesman.epicfight.world.entity.UndeadMobEntity;
import yesman.epicfight.world.entity.WitherGhostClone;
import yesman.epicfight.world.entity.WitherSkeletonMinion;

public final class EpicFightEntityTypes {
	private EpicFightEntityTypes() {}
	
	public static final DeferredRegister<EntityType<?>> REGISTRY = DeferredRegister.create(Registries.ENTITY_TYPE, EpicFightMod.MODID);
	
	public static final DeferredHolder<EntityType<?>, EntityType<AreaEffectBreath>> AREA_EFFECT_BREATH = REGISTRY.register("area_effect_breath", () ->
		EntityType.Builder.<AreaEffectBreath>of(AreaEffectBreath::new, MobCategory.MISC)
			.fireImmune().sized(6.0F, 0.5F).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).noSummon().build("area_effect_breath")
		);

	public static final DeferredHolder<EntityType<?>, EntityType<BellCollisionEntity>> BELL_COLLISION = REGISTRY.register("bell_collision", () ->
		EntityType.Builder.<BellCollisionEntity>of(BellCollisionEntity::new, MobCategory.MISC)
			.sized(2.6F, 2.8F).clientTrackingRange(8).updateInterval(1).noSummon().noSave().build("bell_collision")
		);
	
	public static final DeferredHolder<EntityType<?>, EntityType<DroppedNetherStar>> DROPPED_NETHER_STAR = REGISTRY.register("dropped_nether_star", () ->
		EntityType.Builder.<DroppedNetherStar>of(DroppedNetherStar::new, MobCategory.MISC)
			.sized(0.25F, 0.25F).clientTrackingRange(6).updateInterval(20).noSummon().build("dropped_nether_star")
		);
	
	public static final DeferredHolder<EntityType<?>, EntityType<WitherSkeletonMinion>> WITHER_SKELETON_MINION = REGISTRY.register("wither_skeleton_minion", () ->
		EntityType.Builder.<WitherSkeletonMinion>of(WitherSkeletonMinion::new, MobCategory.MONSTER)
			.fireImmune().immuneTo(Blocks.WITHER_ROSE).sized(0.7F, 2.4F).clientTrackingRange(8).build("wither_skeleton_minion")
		);
	
	public static final DeferredHolder<EntityType<?>, EntityType<WitherGhostClone>> WITHER_GHOST_CLONE = REGISTRY.register("wither_ghost", () -> 
		EntityType.Builder.<WitherGhostClone>of(WitherGhostClone::new, MobCategory.MONSTER)
			.fireImmune().sized(0.9F, 3.5F).clientTrackingRange(10).build("wither_ghost")
		);
	
	public static final DeferredHolder<EntityType<?>, EntityType<DeathHarvestOrb>> DEATH_HARVEST_ORB = REGISTRY.register("death_harvest_orb", () ->
		EntityType.Builder.<DeathHarvestOrb>of(DeathHarvestOrb::new, MobCategory.MISC)
			.sized(0.5F, 0.5F).clientTrackingRange(6).updateInterval(1).noSummon().noSave().build("death_harvest_orb")
		);
	
	public static final DeferredHolder<EntityType<?>, EntityType<DodgeLocationIndicator>> DODGE_LOCATION_INDICATOR = REGISTRY.register("dodge_left", () ->
		EntityType.Builder.<DodgeLocationIndicator>of(DodgeLocationIndicator::new, MobCategory.MISC)
			.sized(0.0F, 0.0F).clientTrackingRange(6).updateInterval(1).noSummon().noSave().build("dodge_left")
		);

	public static final DeferredHolder<EntityType<?>, EntityType<TrainingDummyEntity>> TRAINING_DUMMY = REGISTRY.register("training_dummy", () ->
		EntityType.Builder.<TrainingDummyEntity>of(TrainingDummyEntity::new, MobCategory.MISC)
			.fireImmune().sized(0.6F, 1.95F).clientTrackingRange(8).updateInterval(3).build("training_dummy")
		);

	// Custom MMO Undead Family (Player-model Biped + Mixamo Scary Zombie animations)
	public static final DeferredHolder<EntityType<?>, EntityType<UndeadMobEntity>> ROTTING_SHAMBLER = REGISTRY.register("rotting_shambler", () ->
		EntityType.Builder.<UndeadMobEntity>of(UndeadMobEntity::createShambler, MobCategory.MONSTER)
			.sized(0.6F, 1.95F).clientTrackingRange(8).build("rotting_shambler")
		);
	public static final DeferredHolder<EntityType<?>, EntityType<UndeadMobEntity>> FERAL_GHOUL = REGISTRY.register("feral_ghoul", () ->
		EntityType.Builder.<UndeadMobEntity>of(UndeadMobEntity::createGhoul, MobCategory.MONSTER)
			.sized(0.75F, 1.25F).clientTrackingRange(8).build("feral_ghoul")
		);
	public static final DeferredHolder<EntityType<?>, EntityType<UndeadMobEntity>> WRETCHED_CRAWLER = REGISTRY.register("wretched_crawler", () ->
		EntityType.Builder.<UndeadMobEntity>of(UndeadMobEntity::createCrawler, MobCategory.MONSTER)
			.sized(0.85F, 0.80F).clientTrackingRange(8).build("wretched_crawler")
		);

	// Native Hytale .blockymodel test entity (loads .blockymodel + attachments + .blockyanim directly!)
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.HytaleSkeletonEntity>> HYTALE_SKELETON = REGISTRY.register("hytale_skeleton", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.HytaleSkeletonEntity>of(yesman.epicfight.world.entity.HytaleSkeletonEntity::new, MobCategory.MONSTER)
			.sized(0.65F, 2.0F).clientTrackingRange(8).build("hytale_skeleton")
		);

	// Second test mob: same Hytale skeleton.blockymodel, driven by converted Mixamo Not_So_Scary_Zombie_Pack animations
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.HytaleSkeletonZombieEntity>> HYTALE_SKELETON_ZOMBIE = REGISTRY.register("hytale_skeleton_zombie", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.HytaleSkeletonZombieEntity>of(yesman.epicfight.world.entity.HytaleSkeletonZombieEntity::new, MobCategory.MONSTER)
			.sized(0.65F, 2.0F).clientTrackingRange(8).build("hytale_skeleton_zombie")
		);

	// Third test mob: Orbis Skeleton (17 curated Hytale animations: Spawn, Alerted, Search, Sprint, 3 slashes, 3 hurts, 4 deaths)
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.OrbisSkeletonEntity>> ORBIS_SKELETON = REGISTRY.register("orbis_skeleton", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.OrbisSkeletonEntity>of(yesman.epicfight.world.entity.OrbisSkeletonEntity::new, MobCategory.MONSTER)
			.sized(0.65F, 2.0F).clientTrackingRange(8).build("orbis_skeleton")
		);

	// 5 Armed Skeleton Archetypes (orbis_mobs armored models + Mixamo combat clips + held Starter weapons/shields)
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.ArmedSkeletonEntity>> SKELETON_FIGHTER = REGISTRY.register("skeleton_fighter", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.ArmedSkeletonEntity>of(yesman.epicfight.world.entity.ArmedSkeletonEntity::createFighter, MobCategory.MONSTER)
			.sized(0.65F, 2.0F).clientTrackingRange(8).build("skeleton_fighter")
		);
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.ArmedSkeletonEntity>> SKELETON_GREATSWORD = REGISTRY.register("skeleton_greatsword", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.ArmedSkeletonEntity>of(yesman.epicfight.world.entity.ArmedSkeletonEntity::createGreatsword, MobCategory.MONSTER)
			.sized(0.72F, 2.15F).clientTrackingRange(8).build("skeleton_greatsword")
		);
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.ArmedSkeletonEntity>> SKELETON_SHIELD = REGISTRY.register("skeleton_shield", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.ArmedSkeletonEntity>of(yesman.epicfight.world.entity.ArmedSkeletonEntity::createShield, MobCategory.MONSTER)
			.sized(0.68F, 2.05F).clientTrackingRange(8).build("skeleton_shield")
		);
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.ArmedSkeletonEntity>> SKELETON_ARCHER = REGISTRY.register("skeleton_archer", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.ArmedSkeletonEntity>of(yesman.epicfight.world.entity.ArmedSkeletonEntity::createArcher, MobCategory.MONSTER)
			.sized(0.65F, 2.0F).clientTrackingRange(8).build("skeleton_archer")
		);
	public static final DeferredHolder<EntityType<?>, EntityType<yesman.epicfight.world.entity.ArmedSkeletonEntity>> SKELETON_MAGE = REGISTRY.register("skeleton_mage", () ->
		EntityType.Builder.<yesman.epicfight.world.entity.ArmedSkeletonEntity>of(yesman.epicfight.world.entity.ArmedSkeletonEntity::createMage, MobCategory.MONSTER)
			.sized(0.65F, 2.0F).clientTrackingRange(8).build("skeleton_mage")
		);
	
	public static void registerSpawnPlacementsEvent(final RegisterSpawnPlacementsEvent event) {
		event.register(WITHER_SKELETON_MINION.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkAnyLightMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.OR);
		event.register(ROTTING_SHAMBLER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.OR);
		event.register(FERAL_GHOUL.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.OR);
		event.register(WRETCHED_CRAWLER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.OR);
    }
}
