package yesman.epicfight.world.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageSources;
import yesman.epicfight.world.damagesource.StunType;

/**
 * Second test mob sharing Hytale's skeleton.blockymodel, but driven by converted
 * Mixamo animations from Not_So_Scary_Zombie_Pack (.blockyanim):
 *   Idle, Walk, Run, Attack (claw), Attack2 (punch), Attack3 (headbutt), Hurt, Death.
 */
public class HytaleSkeletonZombieEntity extends Monster {
    private static final EntityDataAccessor<Integer> DATA_ATTACK_VARIANT =
            SynchedEntityData.defineId(HytaleSkeletonZombieEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ATTACK_TIMER =
            SynchedEntityData.defineId(HytaleSkeletonZombieEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ATTACK_MAX_TICKS =
            SynchedEntityData.defineId(HytaleSkeletonZombieEntity.class, EntityDataSerializers.INT);

    // Death.blockyanim is 70 frames at 60 FPS (~24 MC ticks) + 3.0s (60 ticks) hold = 84 ticks total
    private static final int DEATH_REMOVE_TICKS = 84;

    public HytaleSkeletonZombieEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 10;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 45.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.ATTACK_DAMAGE, 5.0D)
                .add(Attributes.FOLLOW_RANGE, 26.0D)
                .add(Attributes.ARMOR, 2.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ATTACK_VARIANT, 0);
        builder.define(DATA_ATTACK_TIMER, 0);
        builder.define(DATA_ATTACK_MAX_TICKS, 24);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.18D, false));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.78D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        int variant = this.random.nextInt(3);
        int maxTicks = switch (variant) {
            case 1 -> 24; // Attack2 (zombie punching)
            case 2 -> 34; // Attack3 (zombie headbutt)
            default -> 38; // Attack (zombie claw)
        };
        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float impact = (variant == 2) ? 2.4F : 1.7F;
        double kb = (variant == 2) ? 0.55D : 0.40D;

        EpicFightDamageSource src = EpicFightDamageSources.mobAttack(this)
                .setStunType(StunType.SHORT)
                .setBaseImpact(impact);
        boolean hit = target.hurt(src, dmg);
        if (hit && target instanceof LivingEntity living && !this.level().isClientSide()) {
            double dx = this.getX() - living.getX();
            double dz = this.getZ() - living.getZ();
            living.knockback(kb, dx, dz);
        }
        if (!this.level().isClientSide()) {
            this.entityData.set(DATA_ATTACK_VARIANT, variant);
            this.entityData.set(DATA_ATTACK_MAX_TICKS, maxTicks);
            this.entityData.set(DATA_ATTACK_TIMER, maxTicks);
        }
        return hit;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            int t = this.entityData.get(DATA_ATTACK_TIMER);
            if (t > 0) {
                this.entityData.set(DATA_ATTACK_TIMER, t - 1);
            }
        }
    }

    public int getAttackVariant() {
        return this.entityData.get(DATA_ATTACK_VARIANT);
    }

    public int getAttackTimer() {
        return this.entityData.get(DATA_ATTACK_TIMER);
    }

    public int getAttackMaxTicks() {
        return Math.max(1, this.entityData.get(DATA_ATTACK_MAX_TICKS));
    }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime >= DEATH_REMOVE_TICKS && !this.level().isClientSide() && !this.isRemoved()) {
            this.level().broadcastEntityEvent(this, (byte) 60);
            this.remove(Entity.RemovalReason.KILLED);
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
}
