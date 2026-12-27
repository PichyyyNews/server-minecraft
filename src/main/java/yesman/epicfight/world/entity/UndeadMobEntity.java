package yesman.epicfight.world.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.mob.UndeadMobPatch;

/**
 * Custom MMO Undead family using the 64x64 player-proportion Biped mesh and Mixamo Scary Zombie animations:
 * - SHAMBLER (Rotting Shambler): Balanced frontline undead with Aggro Roar + Claw Swipe + Neck Bite (Bleed + self-heal).
 * - GHOUL    (Feral Ghoul): Fast 4-legged hunter that ambushes from ground feast and inflicts Slow.
 * - CRAWLER  (Wretched Crawler): Low-profile prone crawler that inflicts heavy Slow + Bleed.
 */
public class UndeadMobEntity extends Monster {
    public enum Variant {
        SHAMBLER("rotting_shambler", 0.85F),
        GHOUL("feral_ghoul", 1.25F),
        CRAWLER("wretched_crawler", 0.72F);

        public final String textureName;
        public final float soundPitch;

        Variant(String textureName, float soundPitch) {
            this.textureName = textureName;
            this.soundPitch = soundPitch;
        }
    }

    private final Variant variant;
    private long nextScreamTick = 0L;

    public UndeadMobEntity(EntityType<? extends UndeadMobEntity> entityType, Level level, Variant variant) {
        super(entityType, level);
        this.variant = variant;
        this.xpReward = variant == Variant.SHAMBLER ? 12 : (variant == Variant.GHOUL ? 10 : 8);
    }

    public static UndeadMobEntity createShambler(EntityType<UndeadMobEntity> type, Level level) {
        return new UndeadMobEntity(type, level, Variant.SHAMBLER);
    }

    public static UndeadMobEntity createGhoul(EntityType<UndeadMobEntity> type, Level level) {
        return new UndeadMobEntity(type, level, Variant.GHOUL);
    }

    public static UndeadMobEntity createCrawler(EntityType<UndeadMobEntity> type, Level level) {
        return new UndeadMobEntity(type, level, Variant.CRAWLER);
    }

    public Variant getVariant() {
        if (this.variant != null) {
            return this.variant;
        }
        // Safe during EntityEvent.EntityConstructing fired inside super(entityType, level) before field assignment!
        EntityType<?> type = this.getType();
        if (type == yesman.epicfight.registry.entries.EpicFightEntityTypes.FERAL_GHOUL.get()) {
            return Variant.GHOUL;
        }
        if (type == yesman.epicfight.registry.entries.EpicFightEntityTypes.WRETCHED_CRAWLER.get()) {
            return Variant.CRAWLER;
        }
        return Variant.SHAMBLER;
    }

    public static AttributeSupplier.Builder createShamblerAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 55.0D)
                .add(Attributes.ATTACK_DAMAGE, 7.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.29D)
                .add(Attributes.ARMOR, 2.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.20D)
                .add(Attributes.FOLLOW_RANGE, 26.0D);
    }

    public static AttributeSupplier.Builder createGhoulAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.ATTACK_DAMAGE, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.36D)
                .add(Attributes.ARMOR, 0.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.10D)
                .add(Attributes.FOLLOW_RANGE, 30.0D);
    }

    public static AttributeSupplier.Builder createCrawlerAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 36.0D)
                .add(Attributes.ATTACK_DAMAGE, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.ARMOR, 1.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.35D)
                .add(Attributes.FOLLOW_RANGE, 24.0D);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.85D));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public void setTarget(LivingEntity target) {
        boolean newlyAggroed = target != null && this.getTarget() == null;
        super.setTarget(target);

        if (newlyAggroed && this.variant == Variant.SHAMBLER && !this.level().isClientSide()
                && this.level() instanceof ServerLevel sl) {
            long now = sl.getGameTime();
            if (now >= this.nextScreamTick) {
                this.nextScreamTick = now + 400L; // 20s cooldown
                UndeadMobPatch patch = EpicFightCapabilities.getEntityPatch(this, UndeadMobPatch.class);
                if (patch != null && !patch.getEntityState().inaction()) {
                    patch.playAnimationSynchronized(Animations.UNDEAD_SCREAM, 0.08F);
                    this.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 120, 1, false, false));
                    sl.playSound(null, this.getX(), this.getY(), this.getZ(),
                            SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.35F, 0.55F);
                    sl.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 1.5D, this.getZ(),
                            10, 0.35D, 0.25D, 0.35D, 0.03D);
                    // Alert nearby undead within 12 blocks and enrage them!
                    AABB alertBox = this.getBoundingBox().inflate(12.0D, 4.0D, 12.0D);
                    for (UndeadMobEntity ally : sl.getEntitiesOfClass(UndeadMobEntity.class, alertBox,
                            e -> e != this && e.isAlive())) {
                        if (ally.getTarget() == null) {
                            ally.setTarget(target);
                        }
                        ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0, false, false));
                    }
                }
            }
        }
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && target instanceof LivingEntity living && !this.level().isClientSide()) {
            applyVariantOnHitEffects(living);
        }
        return hit;
    }

    public void applyVariantOnHitEffects(LivingEntity target) {
        if (this.variant == Variant.SHAMBLER) {
            UndeadMobPatch patch = EpicFightCapabilities.getEntityPatch(this, UndeadMobPatch.class);
            boolean isNeckBite = patch != null
                    && patch.getAnimator().getPlayerFor(null) != null
                    && patch.getAnimator().getPlayerFor(null).getAnimation().equals(Animations.UNDEAD_NECK_BITE);
            if (isNeckBite) {
                target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0));
                this.heal(5.0F);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.DAMAGE_INDICATOR, target.getX(), target.getY() + 1.2D, target.getZ(),
                            6, 0.25D, 0.25D, 0.25D, 0.05D);
                }
            }
        } else if (this.variant == Variant.GHOUL) {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 0));
        } else if (this.variant == Variant.CRAWLER) {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0));
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ZOMBIE_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ZOMBIE_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ZOMBIE_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return (this.random.nextFloat() - this.random.nextFloat()) * 0.12F + this.variant.soundPitch;
    }
}
