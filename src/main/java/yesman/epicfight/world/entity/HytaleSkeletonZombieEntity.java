package yesman.epicfight.world.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageSources;
import yesman.epicfight.world.damagesource.StunType;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Second test mob sharing Hytale's skeleton.blockymodel, driven by converted
 * Mixamo animations from Not_So_Scary_Zombie_Pack (.blockyanim):
 *   Idle, Walk, Run, Attack (claw), Attack2 (punch), Attack3 (headbutt), Hurt, Death.
 *
 * Uses true animation-synced frontal AABB hitboxes:
 *   - Attack  (claw):     42 ticks total | active window ticks 11..16 (~31.7% peak extension)
 *   - Attack2 (punch):    24 ticks total | active window ticks 14..18 (~64.5% peak extension)
 *   - Attack3 (headbutt): 34 ticks total | active window ticks  4.. 8 (~15.4% peak extension)
 * Dodge out of the frontal cone before the active window and the swing cleanly misses!
 */
public class HytaleSkeletonZombieEntity extends Monster {
    private static final EntityDataAccessor<Integer> DATA_ATTACK_VARIANT =
            SynchedEntityData.defineId(HytaleSkeletonZombieEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ATTACK_TIMER =
            SynchedEntityData.defineId(HytaleSkeletonZombieEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ATTACK_MAX_TICKS =
            SynchedEntityData.defineId(HytaleSkeletonZombieEntity.class, EntityDataSerializers.INT);

    // Death.blockyanim is 70 frames at 60 FPS (~24 MC ticks) + 1.5s solid hold (30 ticks) + 1.5s smooth fade (30 ticks) = 84 ticks total
    public static final int DEATH_FADE_START_TICKS = 54;
    public static final int DEATH_REMOVE_TICKS = 84;

    private final Set<Integer> hitThisSwing = new HashSet<>();
    private int attackCooldownTicks = 0;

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
        builder.define(DATA_ATTACK_MAX_TICKS, 42);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new TimedZombieAttackGoal(this, 1.18D));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.42D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    public void startAttack(int variant) {
        if (this.level().isClientSide() || this.getAttackTimer() > 0 || !this.isAlive()) {
            return;
        }
        int maxTicks = switch (variant) {
            case 1 -> 24; // Attack2 (punch)
            case 2 -> 34; // Attack3 (headbutt)
            default -> 42; // Attack (claw swipe)
        };
        this.hitThisSwing.clear();
        this.entityData.set(DATA_ATTACK_VARIANT, variant);
        this.entityData.set(DATA_ATTACK_MAX_TICKS, maxTicks);
        this.entityData.set(DATA_ATTACK_TIMER, maxTicks);
        this.attackCooldownTicks = maxTicks + 10 + this.random.nextInt(10);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        // Real damage is dealt strictly during the animation-synced frontal hitbox window inside tick().
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            if (this.attackCooldownTicks > 0) {
                this.attackCooldownTicks--;
            }
            int remaining = this.entityData.get(DATA_ATTACK_TIMER);
            if (remaining > 0 && this.isAlive()) {
                int maxTicks = Math.max(1, this.entityData.get(DATA_ATTACK_MAX_TICKS));
                int elapsed = maxTicks - remaining; // 0 .. maxTicks-1
                int variant = this.entityData.get(DATA_ATTACK_VARIANT);

                // Exact measured active hitbox windows matching peak bone forward extension
                int winStart, winEnd;
                float fwdDist, halfW, halfH, coneDot, impact, dmgMult;
                double kb;
                switch (variant) {
                    case 1 -> { // Attack2: Zombie Punch (peak @ 64.5% -> tick 15)
                        winStart = 14; winEnd = 18;
                        fwdDist = 1.25F; halfW = 0.85F; halfH = 0.90F; coneDot = 0.35F;
                        impact = 1.75F; dmgMult = 1.00F; kb = 0.42D;
                    }
                    case 2 -> { // Attack3: Zombie Headbutt (peak @ 15.4% -> tick 5)
                        winStart = 4; winEnd = 8;
                        fwdDist = 1.05F; halfW = 0.80F; halfH = 0.85F; coneDot = 0.45F;
                        impact = 2.40F; dmgMult = 1.25F; kb = 0.58D;
                    }
                    default -> { // Attack: Zombie Claw Swipe (peak @ 31.7% -> tick 13)
                        winStart = 11; winEnd = 16;
                        fwdDist = 1.25F; halfW = 1.10F; halfH = 0.95F; coneDot = 0.22F;
                        impact = 1.65F; dmgMult = 1.05F; kb = 0.38D;
                    }
                }

                if (elapsed >= winStart && elapsed <= winEnd) {
                    performHitboxSweep(fwdDist, halfW, halfH, coneDot, dmgMult, impact, kb);
                }

                this.entityData.set(DATA_ATTACK_TIMER, remaining - 1);
                if (remaining - 1 == 0) {
                    this.hitThisSwing.clear();
                }
            }
        }
    }

    private void performHitboxSweep(float fwdDist, float halfW, float halfH, float coneDot,
                                    float dmgMult, float impact, double kb) {
        float yawRad = this.yBodyRot * ((float) Math.PI / 180.0F);
        double fx = -Mth.sin(yawRad);
        double fz =  Mth.cos(yawRad);

        Vec3 center = new Vec3(this.getX() + fx * fwdDist, this.getY() + 1.0D, this.getZ() + fz * fwdDist);
        AABB hitbox = new AABB(
                center.x - halfW, center.y - halfH, center.z - halfW,
                center.x + halfW, center.y + halfH, center.z + halfW
        );

        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * dmgMult;
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class, hitbox,
                e -> e != this && e.isAlive() && !(e instanceof HytaleSkeletonZombieEntity)
                        && !(e instanceof HytaleSkeletonEntity) && !this.hitThisSwing.contains(e.getId())
        );

        for (LivingEntity victim : victims) {
            double toX = victim.getX() - this.getX();
            double toZ = victim.getZ() - this.getZ();
            double len = Math.hypot(toX, toZ);
            if (len > 0.05D) {
                double dot = (toX / len) * fx + (toZ / len) * fz;
                if (dot < coneDot) {
                    continue; // Target is behind / outside the frontal swing arc
                }
            }
            if (!this.hasLineOfSight(victim)) {
                continue;
            }
            this.hitThisSwing.add(victim.getId());
            EpicFightDamageSource src = EpicFightDamageSources.mobAttack(this)
                    .setStunType(StunType.SHORT)
                    .setBaseImpact(impact);
            if (victim.hurt(src, dmg)) {
                double dx = this.getX() - victim.getX();
                double dz = this.getZ() - victim.getZ();
                victim.knockback(kb, dx, dz);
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

    public boolean canStartAttack() {
        return this.attackCooldownTicks <= 0 && this.getAttackTimer() <= 0;
    }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime >= DEATH_REMOVE_TICKS && !this.level().isClientSide() && !this.isRemoved()) {
            // Silent removal (no vanilla byte-60 death smoke poof; model fades out smoothly in BlockyEntityRenderer)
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

    /**
     * Custom chase-and-commit melee goal: plants feet and locks facing smoothly during the swing
     * so players can read the windup and roll/sidestep the frontal hitbox!
     */
    private static final class TimedZombieAttackGoal extends Goal {
        private final HytaleSkeletonZombieEntity mob;
        private final double speedModifier;
        private int recalcPathTicks = 0;

        TimedZombieAttackGoal(HytaleSkeletonZombieEntity mob, double speedModifier) {
            this.mob = mob;
            this.speedModifier = speedModifier;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.mob.getTarget();
            return target != null && target.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.mob.getTarget();
            return target != null && target.isAlive() && this.mob.isWithinRestriction(target.blockPosition());
        }

        @Override
        public void start() {
            this.mob.setAggressive(true);
            this.recalcPathTicks = 0;
        }

        @Override
        public void stop() {
            this.mob.setAggressive(false);
            this.mob.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = this.mob.getTarget();
            if (target == null) return;

            this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
            int timer = this.mob.getAttackTimer();

            if (timer > 0) {
                // Plant feet during active attack swing (slight tracking only in first windup ticks)
                this.mob.getNavigation().stop();
                int maxT = this.mob.getAttackMaxTicks();
                if (maxT - timer < 4) {
                    this.mob.lookAt(target, 25.0F, 25.0F);
                }
                return;
            }

            double distSq = this.mob.distanceToSqr(target);
            double reach = 2.45D;
            if (distSq <= reach * reach && this.mob.canStartAttack() && this.mob.hasLineOfSight(target)) {
                this.mob.getNavigation().stop();
                this.mob.lookAt(target, 45.0F, 45.0F);
                int variant = this.mob.getRandom().nextInt(3);
                this.mob.startAttack(variant);
                return;
            }

            if (--this.recalcPathTicks <= 0) {
                this.recalcPathTicks = 6 + this.mob.getRandom().nextInt(5);
                this.mob.getNavigation().moveTo(target, this.speedModifier);
            }
        }
    }
}
