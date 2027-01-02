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
 * Orbis Skeleton (native Hytale compact export with 17 curated animations):
 *   Idle, Search, Walk, Run, Sprint, Spawn, Alerted,
 *   Attack (Swing_Left), Attack2 (Swing_Right), Attack3 (NPC heavy Swing_Left),
 *   Hurt, Hurt2, HurtHeavy, Death..Death4.
 *
 * All 3 attacks use FK-measured frontal AABB hitbox windows matching peak hand extension:
 *   - Attack  (Swing_Left):      16 ticks (0.80s) | active ticks 7..10  (peak R-Hand Z=+49.8 @ 46.7%)
 *   - Attack2 (Swing_Right):     16 ticks (0.80s) | active ticks 7..10  (peak L-Hand Z=+50.2 @ 46.7%)
 *   - Attack3 (NPC heavy slash): 18 ticks (0.90s) | active ticks 9..12  (peak R-Hand Z=+48.1 @ 56.0%)
 */
public class OrbisSkeletonEntity extends Monster {
    public static final int ACTION_NONE = 0;
    public static final int ACTION_SPAWN = 1;
    public static final int ACTION_ALERTED = 2;
    public static final int ACTION_ATTACK1 = 3;
    public static final int ACTION_ATTACK2 = 4;
    public static final int ACTION_ATTACK3 = 5;
    public static final int ACTION_SEARCH = 6;

    // Corpse timeline: death anim (~17..24 ticks) + solid hold + 1.5s smooth fade (no vanilla smoke)
    public static final int DEATH_FADE_START_TICKS = 54;
    public static final int DEATH_REMOVE_TICKS = 84;

    private static final EntityDataAccessor<Integer> DATA_ACTION =
            SynchedEntityData.defineId(OrbisSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ACTION_TIMER =
            SynchedEntityData.defineId(OrbisSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ACTION_MAX_TICKS =
            SynchedEntityData.defineId(OrbisSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_HURT_VARIANT =
            SynchedEntityData.defineId(OrbisSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_DEATH_VARIANT =
            SynchedEntityData.defineId(OrbisSkeletonEntity.class, EntityDataSerializers.INT);

    private final Set<Integer> hitThisSwing = new HashSet<>();
    private int attackCooldownTicks = 0;
    private int alertCooldownTicks = 0;
    private int searchCooldownTicks = 120;
    private int lastAttackChoice = -1;
    private boolean spawnedPlayed = false;

    public OrbisSkeletonEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 48.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.ATTACK_DAMAGE, 5.0D)
                .add(Attributes.FOLLOW_RANGE, 26.0D)
                .add(Attributes.ARMOR, 2.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ACTION, ACTION_NONE);
        builder.define(DATA_ACTION_TIMER, 0);
        builder.define(DATA_ACTION_MAX_TICKS, 16);
        builder.define(DATA_HURT_VARIANT, 0);
        builder.define(DATA_DEATH_VARIANT, 0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new OrbisSkeletonCombatGoal(this));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.42D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    public void startAction(int action, int maxTicks) {
        if (this.level().isClientSide() || !this.isAlive()) {
            return;
        }
        this.hitThisSwing.clear();
        this.entityData.set(DATA_ACTION, action);
        this.entityData.set(DATA_ACTION_MAX_TICKS, Math.max(1, maxTicks));
        this.entityData.set(DATA_ACTION_TIMER, Math.max(1, maxTicks));
    }

    public void clearAction() {
        if (this.level().isClientSide()) return;
        this.hitThisSwing.clear();
        this.entityData.set(DATA_ACTION, ACTION_NONE);
        this.entityData.set(DATA_ACTION_TIMER, 0);
    }

    public void startAttack(int variant) {
        if (this.level().isClientSide() || !this.isAlive() || this.isAttacking()) {
            return;
        }
        this.lastAttackChoice = variant;
        int action = switch (variant) {
            case 1 -> ACTION_ATTACK2;
            case 2 -> ACTION_ATTACK3;
            default -> ACTION_ATTACK1;
        };
        int maxTicks = (variant == 2) ? 18 : 16;
        startAction(action, maxTicks);
        this.attackCooldownTicks = maxTicks + 10 + this.random.nextInt(10);
        this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.55F, 0.85F + this.random.nextFloat() * 0.25F);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide() && this.isAlive()) {
            // Heavy hits (>= 8 dmg) trigger dramatic stagger flinch; light hits alternate Hurt/Hurt2
            int hv = (amount >= 8.0F) ? 2 : this.random.nextInt(2);
            this.entityData.set(DATA_HURT_VARIANT, hv);
        }
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        if (!this.level().isClientSide() && this.isAlive()) {
            this.entityData.set(DATA_DEATH_VARIANT, this.random.nextInt(4));
            clearAction();
        }
        super.die(source);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        // Real damage is dealt strictly during the animation-synced hitbox window in tick()
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            if (!this.spawnedPlayed && this.isAlive()) {
                this.spawnedPlayed = true;
                startAction(ACTION_SPAWN, 20);
            }
            if (this.attackCooldownTicks > 0) this.attackCooldownTicks--;
            if (this.alertCooldownTicks > 0) this.alertCooldownTicks--;
            if (this.searchCooldownTicks > 0) this.searchCooldownTicks--;

            int action = this.entityData.get(DATA_ACTION);
            int remaining = this.entityData.get(DATA_ACTION_TIMER);
            if (remaining > 0 && this.isAlive()) {
                int maxTicks = Math.max(1, this.entityData.get(DATA_ACTION_MAX_TICKS));
                int elapsed = maxTicks - remaining;

                if (action == ACTION_ATTACK1 || action == ACTION_ATTACK2) {
                    // Swing_Left / Swing_Right: peak hand Z=+50 @ ~46.7% -> active ticks 7..10
                    if (elapsed >= 7 && elapsed <= 10) {
                        performHitboxSweep(1.30F, 1.15F, 0.95F, 0.25F, 1.00F, 1.65F, 0.38D);
                    }
                } else if (action == ACTION_ATTACK3) {
                    // NPC heavy Swing_Left: peak hand Z=+48 @ ~56% -> active ticks 9..12
                    if (elapsed >= 9 && elapsed <= 12) {
                        performHitboxSweep(1.35F, 1.05F, 0.95F, 0.30F, 1.25F, 2.25F, 0.56D);
                    }
                } else if (action == ACTION_SEARCH && this.getTarget() != null) {
                    // Immediately cancel idle Search when a player comes into view
                    clearAction();
                    return;
                }

                if (remaining - 1 <= 0) {
                    clearAction();
                } else {
                    this.entityData.set(DATA_ACTION_TIMER, remaining - 1);
                }
            } else if (this.isAlive() && this.getTarget() == null && this.getNavigation().isDone()
                    && this.searchCooldownTicks <= 0 && this.random.nextInt(40) == 0) {
                // Idle creepy look-around animation when patrolling and stopped
                startAction(ACTION_SEARCH, 80);
                this.searchCooldownTicks = 220 + this.random.nextInt(140);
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
                e -> e != this && e.isAlive()
                        && !(e instanceof OrbisSkeletonEntity)
                        && !(e instanceof HytaleSkeletonZombieEntity)
                        && !(e instanceof HytaleSkeletonEntity)
                        && !this.hitThisSwing.contains(e.getId())
        );

        for (LivingEntity victim : victims) {
            double toX = victim.getX() - this.getX();
            double toZ = victim.getZ() - this.getZ();
            double len = Math.hypot(toX, toZ);
            if (len > 0.05D) {
                double dot = (toX / len) * fx + (toZ / len) * fz;
                if (dot < coneDot) continue;
            }
            if (!this.hasLineOfSight(victim)) continue;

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

    public int getAction() {
        return this.entityData.get(DATA_ACTION);
    }

    public int getActionTimer() {
        return this.entityData.get(DATA_ACTION_TIMER);
    }

    public int getActionMaxTicks() {
        return Math.max(1, this.entityData.get(DATA_ACTION_MAX_TICKS));
    }

    public int getHurtVariant() {
        return this.entityData.get(DATA_HURT_VARIANT);
    }

    public int getDeathVariant() {
        return this.entityData.get(DATA_DEATH_VARIANT);
    }

    public boolean isAttacking() {
        int a = getAction();
        return getActionTimer() > 0 && (a == ACTION_ATTACK1 || a == ACTION_ATTACK2 || a == ACTION_ATTACK3);
    }

    public boolean canStartAttack() {
        return this.attackCooldownTicks <= 0 && getActionTimer() <= 0;
    }

    private int pickNextAttack() {
        // Alternate Left / Right slashes with occasional heavy Attack3 so combat feels dynamic
        int roll = this.random.nextInt(10);
        if (roll < 3 && this.lastAttackChoice != 2) return 2;
        if (this.lastAttackChoice == 0) return 1;
        return 0;
    }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime >= DEATH_REMOVE_TICKS && !this.level().isClientSide() && !this.isRemoved()) {
            // Silent removal: corpse fades out smoothly in OrbisSkeletonRenderer with zero vanilla smoke
            this.remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SKELETON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SKELETON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SKELETON_DEATH;
    }

    private static final class OrbisSkeletonCombatGoal extends Goal {
        private final OrbisSkeletonEntity mob;
        private int recalcPathTicks = 0;

        OrbisSkeletonCombatGoal(OrbisSkeletonEntity mob) {
            this.mob = mob;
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
            // Play Alerted twitch when first spotting a player (if not spawning/attacking)
            if (this.mob.alertCooldownTicks <= 0 && this.mob.getActionTimer() <= 0) {
                this.mob.startAction(ACTION_ALERTED, 18);
                this.mob.alertCooldownTicks = 140;
                this.mob.playSound(SoundEvents.SKELETON_AMBIENT, 0.9F, 1.25F);
            }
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
            int action = this.mob.getAction();
            int timer = this.mob.getActionTimer();

            if (timer > 0) {
                if (action == ACTION_SPAWN) {
                    this.mob.getNavigation().stop();
                    return;
                }
                if (action == ACTION_ALERTED) {
                    this.mob.getNavigation().stop();
                    this.mob.lookAt(target, 35.0F, 35.0F);
                    return;
                }
                if (action == ACTION_ATTACK1 || action == ACTION_ATTACK2 || action == ACTION_ATTACK3) {
                    // Plant feet and commit to the swing (slight tracking only during earliest windup)
                    this.mob.getNavigation().stop();
                    if (this.mob.getActionMaxTicks() - timer < 4) {
                        this.mob.lookAt(target, 28.0F, 28.0F);
                    }
                    return;
                }
            }

            double distSq = this.mob.distanceToSqr(target);
            double reach = 2.45D;
            if (distSq <= reach * reach && this.mob.canStartAttack() && this.mob.hasLineOfSight(target)) {
                this.mob.getNavigation().stop();
                this.mob.lookAt(target, 45.0F, 45.0F);
                this.mob.startAttack(this.mob.pickNextAttack());
                return;
            }

            if (--this.recalcPathTicks <= 0) {
                this.recalcPathTicks = 6;
                // Sprint faster when far (>5 blocks), crisp run when closing in
                double chaseSpeed = (distSq > 25.0D) ? 1.24D : 1.04D;
                this.mob.getNavigation().moveTo(target, chaseSpeed);
            }
        }
    }
}
