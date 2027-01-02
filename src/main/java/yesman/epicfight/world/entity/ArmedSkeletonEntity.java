package yesman.epicfight.world.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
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
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.registry.entries.EpicFightSounds;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageSources;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Parameterized Armed Skeleton archetype built from orbis_mobs Hytale armored models +
 * our approved Mixamo animation foundation (Spawn/Idle/Walk/Run/Hurt/Stun/Death + Alerted/Search) +
 * archetype-specific Mixamo combat animations & true 3D held Starter gear!
 *
 * Archetypes:
 *   - FIGHTER    (starter_sword)                         : agile duelist, slash & bash combo
 *   - GREATSWORD (starter_greatsword, 1.07x scale)       : heavy bruiser, wide cleave & slam
 *   - SHIELD     (starter_sword + starter_round_shield)  : blocks 55% frontal melee damage, opens on swing
 *   - ARCHER     (starter_bow)                           : kites 7..14 blocks, shoots real arrows on release
 *   - MAGE       (starter_staff)                         : kites 8..15 blocks, fires arcane bolt + close AoE wave
 */
public class ArmedSkeletonEntity extends Monster {
    public enum Archetype { FIGHTER, GREATSWORD, SHIELD, ARCHER, MAGE }

    public static final int ACTION_NONE = 0;
    public static final int ACTION_SPAWN = 1;
    public static final int ACTION_ALERTED = 2;
    public static final int ACTION_STUN = 3;
    public static final int ACTION_SEARCH = 4;
    public static final int ACTION_ATK_PRIMARY = 5;   // SwordAuto1 / GreatswordAuto1 / BowShoot / MagicBolt
    public static final int ACTION_ATK_SECONDARY = 6; // SwordAuto2 / GreatswordAuto2 / MagicWave
    public static final int ACTION_ATK_TERTIARY = 7;  // SwordAuto3 / GreatswordAuto3
    public static final int ACTION_ATK_FOURTH = 8;    // GreatswordAuto4 / SwordAuto4
    public static final int ACTION_ATK_FIFTH = 9;     // GreatswordAuto5 / SwordAuto5 (5th hit finisher!)
    public static final int ACTION_STEP_BACK = 10;    // Reactive backstep dodge (short i-frames)
    public static final int ACTION_ROLL_FWD = 11;     // Long-gap forward roll closer (i-frames)
    public static final int ACTION_ROLL_BACK = 12;    // Shield-break retreat roll (i-frames)
    public static final int ACTION_SUMMON = 13;       // Mage ultimate: summon skeleton minions rising around it!

    public static final int DEATH_FADE_START_TICKS = 54;
    public static final int DEATH_REMOVE_TICKS = 84;

    private static final EntityDataAccessor<Integer> DATA_ACTION =
            SynchedEntityData.defineId(ArmedSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ACTION_TIMER =
            SynchedEntityData.defineId(ArmedSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ACTION_MAX_TICKS =
            SynchedEntityData.defineId(ArmedSkeletonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_BLOCKING =
            SynchedEntityData.defineId(ArmedSkeletonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_MMO_LEVEL =
            SynchedEntityData.defineId(ArmedSkeletonEntity.class, EntityDataSerializers.INT);

    private static final class ActiveBolt {
        Vec3 pos;
        final Vec3 vel;
        final float damage;
        int lifeTicks;
        ActiveBolt(Vec3 pos, Vec3 vel, float damage, int lifeTicks) {
            this.pos = pos; this.vel = vel; this.damage = damage; this.lifeTicks = lifeTicks;
        }
    }

    public final Archetype archetype;
    private final Set<Integer> hitThisSwing = new HashSet<>();
    private final List<ActiveBolt> activeBolts = new ArrayList<>();
    private final List<java.util.UUID> summonedMinionUuids = new ArrayList<>();
    private int attackCooldownTicks = 0;
    private int alertCooldownTicks = 0;
    private int searchCooldownTicks = 140;
    private int secondaryCooldownTicks = 0;
    private int summonCooldownTicks = 130; // Mage ultimate ready ~6.5s into first fight, then every 24-30s!
    private int comboStep = 0;
    private int comboWindowTicks = 0;
    private int dodgeCooldownTicks = 0;
    private int rollCooldownTicks = 0;
    private int shieldHitsLeft = 3;
    private int shieldBlockTicks = 0;
    private int shieldCooldownTicks = 0;
    private int reactiveBlockWindowTicks = 0;
    private Vec3 dodgeDir = Vec3.ZERO;
    private boolean rangedFiredThisAction = false;
    private boolean spawnedPlayed = false;
    private boolean gearEquipped = false;
    private boolean levelInitialized = false;

    public ArmedSkeletonEntity(EntityType<? extends Monster> type, Level level, Archetype archetype) {
        super(type, level);
        this.archetype = archetype;
        this.xpReward = 0; // Handled directly by MmoSkeletonLootAndLevel (1-3 / 1 / 0 EXP)
    }

    public static ArmedSkeletonEntity createFighter(EntityType<? extends Monster> t, Level l) {
        return new ArmedSkeletonEntity(t, l, Archetype.FIGHTER);
    }
    public static ArmedSkeletonEntity createGreatsword(EntityType<? extends Monster> t, Level l) {
        return new ArmedSkeletonEntity(t, l, Archetype.GREATSWORD);
    }
    public static ArmedSkeletonEntity createShield(EntityType<? extends Monster> t, Level l) {
        return new ArmedSkeletonEntity(t, l, Archetype.SHIELD);
    }
    public static ArmedSkeletonEntity createArcher(EntityType<? extends Monster> t, Level l) {
        return new ArmedSkeletonEntity(t, l, Archetype.ARCHER);
    }
    public static ArmedSkeletonEntity createMage(EntityType<? extends Monster> t, Level l) {
        return new ArmedSkeletonEntity(t, l, Archetype.MAGE);
    }

    public static double baseHpFor(Archetype a) {
        return switch (a) {
            case GREATSWORD -> 50.0D;
            case SHIELD -> 42.0D;
            case FIGHTER -> 35.0D;
            case MAGE -> 28.0D;
            case ARCHER -> 24.0D;
        };
    }

    public static AttributeSupplier.Builder createAttributes(Archetype a) {
        double hp = baseHpFor(a);
        double dmg = switch (a) {
            case GREATSWORD -> 7.0D;
            case FIGHTER, MAGE -> 5.0D;
            case SHIELD, ARCHER -> 4.0D;
        };
        double spd = switch (a) {
            case GREATSWORD -> 0.23D;
            case SHIELD -> 0.24D;
            case FIGHTER -> 0.26D;
            case ARCHER, MAGE -> 0.25D;
        };
        double armor = switch (a) {
            case SHIELD -> 5.0D;
            case GREATSWORD -> 4.0D;
            case FIGHTER -> 3.0D;
            default -> 1.0D;
        };
        double follow = (a == Archetype.ARCHER || a == Archetype.MAGE) ? 30.0D : 26.0D;
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, hp)
                .add(Attributes.MOVEMENT_SPEED, spd)
                .add(Attributes.ATTACK_DAMAGE, dmg)
                .add(Attributes.FOLLOW_RANGE, follow)
                .add(Attributes.ARMOR, armor)
                .add(Attributes.KNOCKBACK_RESISTANCE, a == Archetype.GREATSWORD ? 0.35D : (a == Archetype.SHIELD ? 0.25D : 0.0D));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ACTION, ACTION_NONE);
        builder.define(DATA_ACTION_TIMER, 0);
        builder.define(DATA_ACTION_MAX_TICKS, 20);
        builder.define(DATA_BLOCKING, false);
        builder.define(DATA_MMO_LEVEL, 1);
    }

    public int getMmoLevel() {
        return this.entityData.get(DATA_MMO_LEVEL);
    }

    public void setMmoLevel(int level) {
        int clamped = Math.max(MmoSkeletonLootAndLevel.MIN_LEVEL, Math.min(MmoSkeletonLootAndLevel.MAX_LEVEL, level));
        this.entityData.set(DATA_MMO_LEVEL, clamped);
        this.levelInitialized = true;
        double baseHp = baseHpFor(this.archetype);
        double baseDmg = switch (this.archetype) {
            case GREATSWORD -> 7.0D;
            case FIGHTER, MAGE -> 5.0D;
            case SHIELD, ARCHER -> 4.0D;
        };
        MmoSkeletonLootAndLevel.applyLevelScaling(this, clamped, baseHp, baseDmg);
    }

    @Override
    public net.minecraft.network.chat.Component getName() {
        return MmoSkeletonLootAndLevel.formatLevelName(super.getName(), getMmoLevel());
    }

    @Override
    public boolean isAlliedTo(Entity entity) {
        return MmoSkeletonLootAndLevel.isSkeletonAlly(entity) || super.isAlliedTo(entity);
    }

    @Override
    protected int getBaseExperienceReward() {
        return 0;
    }

    @Override
    public void die(DamageSource source) {
        if (!this.level().isClientSide() && !this.dead) {
            net.minecraft.world.item.Item preferred = switch (this.archetype) {
                case ARCHER -> EpicFightItems.BROKEN_ARROW.get();
                case MAGE -> EpicFightItems.TATTERED_CLOTH.get();
                default -> EpicFightItems.CRACKED_BONE.get();
            };
            MmoSkeletonLootAndLevel.handleDeathRewards(this, getMmoLevel(), source, preferred);
        }
        super.die(source);
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("MmoLevel", getMmoLevel());
        tag.putBoolean("MmoLevelInit", this.levelInitialized);
        if (!this.summonedMinionUuids.isEmpty()) {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (java.util.UUID id : this.summonedMinionUuids) {
                list.add(net.minecraft.nbt.NbtUtils.createUUID(id));
            }
            tag.put("SummonedMinions", list);
        }
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("MmoLevel")) {
            this.entityData.set(DATA_MMO_LEVEL, Math.max(1, tag.getInt("MmoLevel")));
            this.levelInitialized = tag.getBoolean("MmoLevelInit");
        }
        this.summonedMinionUuids.clear();
        if (tag.contains("SummonedMinions", net.minecraft.nbt.Tag.TAG_LIST)) {
            net.minecraft.nbt.ListTag list = tag.getList("SummonedMinions", net.minecraft.nbt.Tag.TAG_INT_ARRAY);
            for (int i = 0; i < list.size(); i++) {
                this.summonedMinionUuids.add(net.minecraft.nbt.NbtUtils.loadUUID(list.get(i)));
            }
        }
    }

    public boolean hasAliveSummonedMinions(ServerLevel sl) {
        this.summonedMinionUuids.removeIf(uuid -> {
            Entity e = sl.getEntity(uuid);
            return e == null || !e.isAlive();
        });
        return !this.summonedMinionUuids.isEmpty();
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new ArmedSkeletonGoal(this));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.42D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    private void ensureStarterGear() {
        if (this.gearEquipped || this.level().isClientSide()) return;
        this.gearEquipped = true;
        switch (this.archetype) {
            case FIGHTER -> this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(EpicFightItems.STARTER_SWORD.get()));
            case GREATSWORD -> this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(EpicFightItems.STARTER_GREATSWORD.get()));
            case SHIELD -> {
                this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(EpicFightItems.STARTER_SWORD.get()));
                this.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(EpicFightItems.STARTER_ROUND_SHIELD.get()));
            }
            case ARCHER -> this.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(EpicFightItems.STARTER_BOW.get()));
            case MAGE -> this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(EpicFightItems.STARTER_STAFF.get()));
        }
        // Keep starter gear purely visual (don't flood drops)
        this.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        this.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
    }

    public void startAction(int action, int maxTicks) {
        if (this.level().isClientSide() || !this.isAlive()) return;
        this.hitThisSwing.clear();
        this.rangedFiredThisAction = false;
        this.entityData.set(DATA_ACTION, action);
        this.entityData.set(DATA_ACTION_MAX_TICKS, Math.max(1, maxTicks));
        this.entityData.set(DATA_ACTION_TIMER, Math.max(1, maxTicks));
    }

    public void clearAction() {
        if (this.level().isClientSide()) return;
        this.hitThisSwing.clear();
        this.rangedFiredThisAction = false;
        this.entityData.set(DATA_ACTION, ACTION_NONE);
        this.entityData.set(DATA_ACTION_TIMER, 0);
    }

    @Override
    public void knockback(double strength, double x, double z) {
        // Shieldbearer holds ground firmly with ZERO knockback bounce while actively blocking!
        if (this.archetype == Archetype.SHIELD && isBlocking() && this.shieldCooldownTicks <= 0) {
            return;
        }
        super.knockback(strength, x, z);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean blockedHit = false;
        boolean breakTriggered = false;
        Vec3 preVel = this.getDeltaMovement();
        if (!this.level().isClientSide() && this.isAlive()) {
            // Completely ignore friendly fire from skeleton allies (arrows, magic waves, stray swings)
            if (MmoSkeletonLootAndLevel.isSkeletonAlly(source.getEntity())) {
                return false;
            }
            int curAct = this.getAction();
            int curRem = this.getActionTimer();
            if (curRem > 0 && (curAct == ACTION_STEP_BACK || curAct == ACTION_ROLL_FWD || curAct == ACTION_ROLL_BACK)) {
                int elapsed = Math.max(1, this.entityData.get(DATA_ACTION_MAX_TICKS)) - curRem;
                // Crisp Souls-like dodge i-frames during active step/roll frames
                if (elapsed >= 1 && elapsed <= 9) {
                    this.level().playSound(null, this.getX(), this.getY() + 1.0D, this.getZ(),
                            EpicFightSounds.WHOOSH_SMALL.get(), SoundSource.HOSTILE, 0.65F, 1.35F);
                    return false;
                }
            }
            // SHIELD skeleton raises shield reactively on threat & blocks 55% frontal dmg (up to 3 hits / 2.5s)!
            if (this.archetype == Archetype.SHIELD && isBlocking() && this.shieldCooldownTicks <= 0 && source.getEntity() != null) {
                Entity atk = source.getEntity();
                float yawRad = this.yBodyRot * ((float) Math.PI / 180.0F);
                double fx = -Mth.sin(yawRad), fz = Mth.cos(yawRad);
                double tx = atk.getX() - this.getX(), tz = atk.getZ() - this.getZ();
                double len = Math.hypot(tx, tz);
                if (len > 0.05D && ((tx / len) * fx + (tz / len) * fz) > 0.25D) {
                    blockedHit = true;
                    amount *= 0.45F;
                    this.shieldHitsLeft--;
                    this.reactiveBlockWindowTicks = 30;
                    // Layered metallic shield-block audio + bright spark burst on the shield face!
                    double sx = this.getX() + fx * 0.65D;
                    double sy = this.getY() + 1.15D;
                    double sz = this.getZ() + fz * 0.65D;
                    this.level().playSound(null, sx, sy, sz,
                            SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.15F, 0.92F + this.random.nextFloat() * 0.18F);
                    this.level().playSound(null, sx, sy, sz,
                            SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.22F, 1.65F + this.random.nextFloat() * 0.15F);
                    if (this.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.CRIT, sx, sy, sz, 10, 0.20, 0.20, 0.20, 0.16);
                        sl.sendParticles(ParticleTypes.ENCHANTED_HIT, sx, sy, sz, 6, 0.18, 0.18, 0.18, 0.10);
                        sl.sendParticles(ParticleTypes.CLOUD, sx, sy, sz, 3, 0.12, 0.12, 0.12, 0.02);
                    }
                    if (this.shieldHitsLeft <= 0) {
                        breakTriggered = true;
                    }
                }
            }
        }
        boolean damaged = super.hurt(source, amount);
        if (damaged && !this.level().isClientSide() && this.isAlive()) {
            if (blockedHit) {
                // Eliminate ALL knockback, vertical bounce, and hurt recoil animation while blocking!
                this.setDeltaMovement(preVel.x * 0.15D, Math.min(preVel.y, 0.0D), preVel.z * 0.15D);
                this.hurtTime = 0;
                this.hurtDuration = 0;
                this.hasImpulse = true;
                if (breakTriggered && source.getEntity() != null) {
                    triggerShieldBreak(source.getEntity().position());
                }
                return true;
            }
            if (this.archetype == Archetype.SHIELD && this.shieldCooldownTicks <= 0) {
                this.reactiveBlockWindowTicks = 35;
            }
            // Reactive backstep dodge chance after taking a hit for agile melee skeletons!
            boolean isMelee = (this.archetype == Archetype.FIGHTER || this.archetype == Archetype.GREATSWORD || this.archetype == Archetype.SHIELD);
            if (isMelee && this.dodgeCooldownTicks <= 0 && this.getAction() == ACTION_NONE
                    && source.getEntity() != null && this.random.nextFloat() < 0.40F) {
                startDodge(ACTION_STEP_BACK, source.getEntity().position(), false);
                this.dodgeCooldownTicks = 45 + this.random.nextInt(30);
                return damaged;
            }
            float stunThresh = (this.archetype == Archetype.GREATSWORD) ? 11.0F : 7.0F;
            if (amount >= stunThresh && this.getAction() != ACTION_SPAWN) {
                clearAction();
                startAction(ACTION_STUN, 22);
                this.entityData.set(DATA_BLOCKING, false);
            }
        }
        return damaged;
    }

    private void triggerShieldBreak(Vec3 threatPos) {
        this.entityData.set(DATA_BLOCKING, false);
        this.shieldHitsLeft = 3;
        this.shieldBlockTicks = 0;
        this.shieldCooldownTicks = 70; // 3.5s recovery circling around
        this.reactiveBlockWindowTicks = 0;
        this.level().playSound(null, this.getX(), this.getY() + 1.0D, this.getZ(),
                SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 0.95F, 0.95F);
        startDodge(ACTION_ROLL_BACK, threatPos, false);
    }

    private void startDodge(int action, Vec3 refPos, boolean towardRef) {
        Vec3 diff = towardRef ? refPos.subtract(this.position()) : this.position().subtract(refPos);
        Vec3 flat = new Vec3(diff.x, 0.0D, diff.z);
        this.dodgeDir = flat.lengthSqr() > 1e-4 ? flat.normalize() : getForwardVec().scale(towardRef ? 1.0D : -1.0D);
        int dur = (action == ACTION_STEP_BACK) ? 14 : 12;
        clearAction();
        startAction(action, dur);
        this.entityData.set(DATA_BLOCKING, false);
        double spd = (action == ACTION_STEP_BACK) ? 0.62D : 0.78D;
        this.setDeltaMovement(this.dodgeDir.x * spd, Math.max(this.getDeltaMovement().y, 0.14D), this.dodgeDir.z * spd);
        this.hasImpulse = true;
        this.level().playSound(null, this.getX(), this.getY() + 0.5D, this.getZ(),
                EpicFightSounds.WHOOSH_SMALL.get(), SoundSource.HOSTILE, 0.70F, 0.85F + this.random.nextFloat() * 0.25F);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        return false; // Real hits are strictly animation-synced inside tick()
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            ensureStarterGear();
            if (!this.levelInitialized && this.isAlive()) {
                setMmoLevel(MmoSkeletonLootAndLevel.rollLevel(this.random));
            }
            if (!this.spawnedPlayed && this.isAlive()) {
                this.spawnedPlayed = true;
                startAction(ACTION_SPAWN, 44);
            }
            if (this.attackCooldownTicks > 0) this.attackCooldownTicks--;
            if (this.alertCooldownTicks > 0) this.alertCooldownTicks--;
            if (this.searchCooldownTicks > 0) this.searchCooldownTicks--;
            if (this.secondaryCooldownTicks > 0) this.secondaryCooldownTicks--;
            if (this.summonCooldownTicks > 0 && this.archetype == Archetype.MAGE && this.getTarget() != null) {
                this.summonCooldownTicks--;
            }
            if (this.dodgeCooldownTicks > 0) this.dodgeCooldownTicks--;
            if (this.rollCooldownTicks > 0) this.rollCooldownTicks--;
            if (this.reactiveBlockWindowTicks > 0) this.reactiveBlockWindowTicks--;
            if (this.shieldCooldownTicks > 0) {
                this.shieldCooldownTicks--;
                if (this.shieldCooldownTicks == 0) {
                    this.shieldHitsLeft = 3;
                    this.shieldBlockTicks = 0;
                }
            }
            if (this.comboWindowTicks > 0) {
                this.comboWindowTicks--;
                if (this.comboWindowTicks == 0) this.comboStep = 0;
            }

            tickActiveBolts();

            int action = this.entityData.get(DATA_ACTION);
            int rem = this.entityData.get(DATA_ACTION_TIMER);
            if (rem > 0 && this.isAlive()) {
                int maxT = Math.max(1, this.entityData.get(DATA_ACTION_MAX_TICKS));
                int elapsed = maxT - rem;

                if (action == ACTION_ATK_PRIMARY || action == ACTION_ATK_SECONDARY || action == ACTION_ATK_TERTIARY
                        || action == ACTION_ATK_FOURTH || action == ACTION_ATK_FIFTH) {
                    handleCombatFrame(action, elapsed);
                } else if (action == ACTION_STEP_BACK || action == ACTION_ROLL_FWD || action == ACTION_ROLL_BACK) {
                    // Smooth horizontal glide synced to step/roll frames
                    if (elapsed < 8 && this.dodgeDir.lengthSqr() > 1e-4) {
                        double spd = (action == ACTION_STEP_BACK) ? 0.40D : 0.46D;
                        Vec3 cur = this.getDeltaMovement();
                        this.setDeltaMovement(this.dodgeDir.x * spd, cur.y, this.dodgeDir.z * spd);
                        this.hasImpulse = true;
                    }
                } else if (action == ACTION_SUMMON) {
                    handleSummonUltimateFrame(elapsed);
                } else if (action == ACTION_SEARCH && this.getTarget() != null) {
                    clearAction();
                    return;
                }

                if (rem - 1 <= 0) {
                    // Mage automatically transitions from WandCharge -> WandCast release!
                    if (this.archetype == Archetype.MAGE && action == ACTION_ATK_PRIMARY) {
                        fireMagicBolt();
                        startAction(ACTION_ATK_TERTIARY, 8);
                    } else {
                        clearAction();
                    }
                } else {
                    this.entityData.set(DATA_ACTION_TIMER, rem - 1);
                }
            } else if (this.isAlive() && this.getTarget() == null
                    && this.getNavigation().isDone() && this.searchCooldownTicks <= 0 && this.random.nextInt(45) == 0) {
                startAction(ACTION_SEARCH, 80);
                this.searchCooldownTicks = 240 + this.random.nextInt(140);
            }
        }
    }

    private void handleCombatFrame(int action, int elapsed) {
        switch (this.archetype) {
            case FIGHTER, SHIELD -> { // Exact epicfightx 5-hit sword combo — hit ticks synced to measured blade front-crossing peaks!
                float dmgBase = (this.archetype == Archetype.SHIELD) ? 0.95F : 1.00F;
                if (action == ACTION_ATK_PRIMARY) { // Auto1 (24t, peak t=4.3)
                    if (elapsed == 3) playWhoosh(false);
                    if (elapsed >= 3 && elapsed <= 10) {
                        float u = (elapsed - 3) / 7.0F;
                        sweepWeaponArc(0.55F, 2.00F, -0.80F + u * 1.60F, 0.45F, 0.90F, dmgBase, 1.65F, 0.34D, true, false);
                    }
                } else if (action == ACTION_ATK_SECONDARY) { // Auto2 (22t, peak t=4.5)
                    if (elapsed == 3) playWhoosh(false);
                    if (elapsed >= 3 && elapsed <= 10) {
                        float u = (elapsed - 3) / 7.0F;
                        sweepWeaponArc(0.55F, 2.00F, 0.80F - u * 1.60F, 0.45F, 0.90F, dmgBase * 1.04F, 1.75F, 0.36D, true, false);
                    }
                } else if (action == ACTION_ATK_TERTIARY) { // Auto3 (28t, peak t=4.3)
                    if (elapsed == 3) playWhoosh(false);
                    if (elapsed >= 4 && elapsed <= 12) {
                        float u = (elapsed - 4) / 8.0F;
                        sweepWeaponArc(0.55F, 2.15F, -0.70F + u * 1.40F, 0.48F, 0.92F, dmgBase * 1.10F, 1.90F, 0.42D, true, false);
                    }
                } else if (action == ACTION_ATK_FOURTH) { // Auto4 (24t, peak t=4.3)
                    if (elapsed == 3) playWhoosh(false);
                    if (elapsed >= 3 && elapsed <= 10) {
                        float u = (elapsed - 3) / 7.0F;
                        sweepWeaponArc(0.55F, 2.15F, 0.75F - u * 1.50F, 0.48F, 0.92F, dmgBase * 1.14F, 2.00F, 0.46D, true, false);
                    }
                } else if (action == ACTION_ATK_FIFTH) { // Auto5 finisher (26t, peak t=6.0)
                    if (elapsed == 4) playWhoosh(true);
                    if (elapsed >= 4 && elapsed <= 12) {
                        float u = (elapsed - 4) / 8.0F;
                        sweepWeaponArc(0.55F, 2.30F, -0.50F + u * 1.00F, 0.52F, 0.98F, dmgBase * 1.25F, 2.25F, 0.56D, true, true);
                    }
                }
            }
            case GREATSWORD -> { // Exact epicfightx 5-hit GS combo (~0.70x) — hit ticks synced to measured blade front-crossing peaks!
                if (action == ACTION_ATK_PRIMARY) { // Auto1 (48t, peak t=9.8)
                    if (elapsed == 8) playWhoosh(true);
                    if (elapsed >= 8 && elapsed <= 16) {
                        float u = (elapsed - 8) / 8.0F;
                        sweepWeaponArc(0.65F, 2.75F, -0.95F + u * 1.90F, 0.58F, 1.05F, 1.05F, 2.35F, 0.52D, true, true);
                    }
                } else if (action == ACTION_ATK_SECONDARY) { // Auto2 (52t, peak t=13.3)
                    if (elapsed == 10) playWhoosh(true);
                    if (elapsed >= 11 && elapsed <= 19) {
                        float u = (elapsed - 11) / 8.0F;
                        sweepWeaponArc(0.65F, 2.85F, 1.05F - u * 2.10F, 0.60F, 1.05F, 1.10F, 2.50F, 0.58D, true, true);
                    }
                } else if (action == ACTION_ATK_TERTIARY) { // Auto3 (48t, peak t=9.8)
                    if (elapsed == 8) playWhoosh(true);
                    if (elapsed >= 8 && elapsed <= 16) {
                        float u = (elapsed - 8) / 8.0F;
                        sweepWeaponArc(0.65F, 2.85F, -0.60F + u * 1.45F, 0.62F, 1.10F, 1.18F, 2.70F, 0.64D, true, true);
                    }
                } else if (action == ACTION_ATK_FOURTH) { // Auto4 (56t, peak t=14.4)
                    if (elapsed == 11) playWhoosh(true);
                    if (elapsed >= 12 && elapsed <= 22) {
                        float u = (elapsed - 12) / 10.0F;
                        sweepWeaponArc(0.65F, 2.90F, 0.90F - u * 1.80F, 0.62F, 1.10F, 1.22F, 2.85F, 0.70D, true, true);
                    }
                } else if (action == ACTION_ATK_FIFTH) { // Auto5 finisher (60t, peak t=15.4..49.2)
                    if (elapsed == 12 || elapsed == 44) playWhoosh(true);
                    if (elapsed >= 14 && elapsed <= 50) {
                        sweepMelee(0.0F, 2.95F, 1.15F, -1.0F, 1.35F, 3.20F, 0.90D, true, true);
                    }
                }
            }
            case ARCHER -> { // Native Hytale BowShoot (25t = 1.25s, exact release t0=1.00s -> tick 20!)
                if (elapsed == 20 && !this.rangedFiredThisAction) {
                    this.rangedFiredThisAction = true;
                    fireArrow();
                }
            }
            case MAGE -> { // Native Hytale WandCharge (20t = 1.00s) -> auto fires MagicBolt & plays WandCast (8t)!
                if (action == ACTION_ATK_PRIMARY) {
                    if (elapsed >= 3 && elapsed <= 19 && this.level() instanceof ServerLevel sl) {
                        Vec3 hPos = this.getEyePosition().add(getForwardVec().scale(0.8D)).add(0.0D, -0.2D, 0.0D);
                        sl.sendParticles(ParticleTypes.WITCH, hPos.x, hPos.y, hPos.z, 2, 0.14, 0.14, 0.14, 0.01);
                    }
                } else if (action == ACTION_ATK_SECONDARY) {
                    if (elapsed == 18 && !this.rangedFiredThisAction) {
                        this.rangedFiredThisAction = true;
                        castMagicWave();
                    }
                }
            }
        }
    }

    private Vec3 getForwardVec() {
        float rad = this.yBodyRot * ((float) Math.PI / 180.0F);
        return new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
    }

    private void playWhoosh(boolean heavy) {
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                heavy ? EpicFightSounds.WHOOSH_BIG.get() : EpicFightSounds.WHOOSH.get(),
                SoundSource.HOSTILE, heavy ? 0.90F : 0.70F, 0.88F + this.random.nextFloat() * 0.22F);
    }

    /**
     * Epic Fight MultiOBBCollider-style swept weapon hitbox:
     * Places 3 overlapping boxes along the swinging blade segment from hilt (startDist) to tip (endDist),
     * rotated across the horizontal swing arc (lateralYawRad). Each target is hit strictly once per swing.
     */
    private void sweepWeaponArc(float startDist, float endDist, float lateralYawRad,
                                float halfRadius, float halfH, float dmgMult, float impact,
                                double kb, boolean blade, boolean heavy) {
        float bodyRad = this.yBodyRot * ((float) Math.PI / 180.0F) + lateralYawRad;
        double dx = -Mth.sin(bodyRad);
        double dz =  Mth.cos(bodyRad);
        double oy = this.getY() + 1.05D;
        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * dmgMult;

        for (int i = 0; i < 3; i++) {
            double dist = startDist + (endDist - startDist) * (i / 2.0D);
            double cx = this.getX() + dx * dist;
            double cz = this.getZ() + dz * dist;
            AABB probe = new AABB(cx - halfRadius, oy - halfH, cz - halfRadius,
                    cx + halfRadius, oy + halfH, cz + halfRadius);
            List<LivingEntity> victims = this.level().getEntitiesOfClass(
                    LivingEntity.class, probe,
                    e -> e != this && e.isAlive() && !isSkeletonAlly(e) && !this.hitThisSwing.contains(e.getId())
            );
            for (LivingEntity v : victims) {
                if (!this.hasLineOfSight(v)) continue;
                this.hitThisSwing.add(v.getId());
                EpicFightDamageSource src = EpicFightDamageSources.mobAttack(this)
                        .setStunType(StunType.SHORT)
                        .setBaseImpact(impact);
                if (v.hurt(src, dmg)) {
                    SoundEvent hitSfx = blade
                            ? (heavy ? EpicFightSounds.BLUNT_HIT_HARD.get() : EpicFightSounds.BLADE_HIT.get())
                            : (heavy ? EpicFightSounds.BLUNT_HIT_HARD.get() : EpicFightSounds.BLUNT_HIT.get());
                    this.level().playSound(null, v.getX(), v.getY() + 1.0D, v.getZ(),
                            hitSfx, SoundSource.HOSTILE, heavy ? 1.05F : 0.90F, 0.90F + this.random.nextFloat() * 0.20F);
                    v.knockback(kb, this.getX() - v.getX(), this.getZ() - v.getZ());
                }
            }
        }
    }

    private void sweepMelee(float fwdDist, float halfW, float halfH, float coneDot,
                            float dmgMult, float impact, double kb, boolean blade, boolean heavy) {
        Vec3 fwd = getForwardVec();
        Vec3 center = new Vec3(this.getX() + fwd.x * fwdDist, this.getY() + 1.0D, this.getZ() + fwd.z * fwdDist);
        AABB box = new AABB(center.x - halfW, center.y - halfH, center.z - halfW,
                center.x + halfW, center.y + halfH, center.z + halfW);

        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * dmgMult;
        List<LivingEntity> victims = this.level().getEntitiesOfClass(
                LivingEntity.class, box,
                e -> e != this && e.isAlive() && !isSkeletonAlly(e) && !this.hitThisSwing.contains(e.getId())
        );

        for (LivingEntity v : victims) {
            double toX = v.getX() - this.getX(), toZ = v.getZ() - this.getZ();
            double len = Math.hypot(toX, toZ);
            if (len > 0.05D && ((toX / len) * fwd.x + (toZ / len) * fwd.z) < coneDot) continue;
            if (!this.hasLineOfSight(v)) continue;

            this.hitThisSwing.add(v.getId());
            EpicFightDamageSource src = EpicFightDamageSources.mobAttack(this)
                    .setStunType(StunType.SHORT)
                    .setBaseImpact(impact);
            if (v.hurt(src, dmg)) {
                SoundEvent hitSfx = blade
                        ? (heavy ? EpicFightSounds.BLUNT_HIT_HARD.get() : EpicFightSounds.BLADE_HIT.get())
                        : (heavy ? EpicFightSounds.BLUNT_HIT_HARD.get() : EpicFightSounds.BLUNT_HIT.get());
                this.level().playSound(null, v.getX(), v.getY() + 1.0D, v.getZ(),
                        hitSfx, SoundSource.HOSTILE, heavy ? 1.05F : 0.90F, 0.90F + this.random.nextFloat() * 0.20F);
                v.knockback(kb, this.getX() - v.getX(), this.getZ() - v.getZ());
            }
        }
    }

    private void fireArrow() {
        LivingEntity target = this.getTarget();
        if (target == null) return;
        AbstractArrow arrow = new Arrow(this.level(), this, new ItemStack(net.minecraft.world.item.Items.ARROW), null) {
            @Override
            protected boolean canHitEntity(Entity e) {
                if (MmoSkeletonLootAndLevel.isSkeletonAlly(e)) {
                    return false; // Arrows pass harmlessly through all skeleton allies!
                }
                return super.canHitEntity(e);
            }
        };
        arrow.setBaseDamage(this.getAttributeValue(Attributes.ATTACK_DAMAGE));
        arrow.setPos(this.getX(), this.getEyeY() - 0.15D, this.getZ());
        double dx = target.getX() - this.getX();
        double dy = target.getY(0.55D) - arrow.getY();
        double dz = target.getZ() - this.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + horiz * 0.16D, dz, 1.65F, 5.0F);
        this.playSound(SoundEvents.SKELETON_SHOOT, 1.0F, 0.95F + this.random.nextFloat() * 0.15F);
        this.level().addFreshEntity(arrow);
    }

    private void handleSummonUltimateFrame(int elapsed) {
        if (!(this.level() instanceof ServerLevel sl)) return;
        if (elapsed == 0) {
            sl.playSound(null, this.getX(), this.getY() + 1.0D, this.getZ(),
                    SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 1.15F, 0.95F);
        }
        // Rising purple arcane summoning ring around the Mage
        if (elapsed >= 2 && elapsed <= 24) {
            double rad = 2.6D;
            for (int i = 0; i < 6; i++) {
                double ang = (elapsed * 0.35D) + (Math.PI * 2.0D * i / 6.0D);
                sl.sendParticles(ParticleTypes.WITCH,
                        this.getX() + Math.cos(ang) * rad, this.getY() + 0.18D + (elapsed * 0.03D),
                        this.getZ() + Math.sin(ang) * rad, 1, 0.05, 0.12, 0.05, 0.02);
                sl.sendParticles(ParticleTypes.PORTAL,
                        this.getX() + Math.cos(ang) * rad, this.getY() + 0.35D,
                        this.getZ() + Math.sin(ang) * rad, 1, 0.08, 0.18, 0.08, 0.12);
            }
        }
        // Climax: summon 3 unarmed Skeleton minions slowly rising from the ground in a ring!
        if (elapsed == 24 && !this.rangedFiredThisAction) {
            this.rangedFiredThisAction = true;
            sl.playSound(null, this.getX(), this.getY() + 1.0D, this.getZ(),
                    SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.15F, 0.90F);
            int count = 3;
            LivingEntity tgt = this.getTarget();
            this.summonedMinionUuids.clear();
            for (int i = 0; i < count; i++) {
                double ang = (Math.PI * 2.0D * i / count) + this.random.nextDouble() * 0.4D;
                double mx = this.getX() + Math.cos(ang) * 2.4D;
                double mz = this.getZ() + Math.sin(ang) * 2.4D;
                double my = this.getY();
                HytaleSkeletonZombieEntity minion = yesman.epicfight.registry.entries.EpicFightEntityTypes.HYTALE_SKELETON_ZOMBIE.get().create(sl);
                if (minion != null) {
                    minion.moveTo(mx, my, mz, this.getYRot(), 0.0F);
                    minion.setMmoLevel(Math.max(1, Math.min(5, getMmoLevel())));
                    if (tgt != null && tgt.isAlive()) minion.setTarget(tgt);
                    sl.addFreshEntity(minion);
                    this.summonedMinionUuids.add(minion.getUUID());
                    // Force slow rising stand-up animation around the Mage!
                    minion.startAction(HytaleSkeletonZombieEntity.ACTION_SPAWN, 48);
                    sl.sendParticles(ParticleTypes.WITCH, mx, my + 0.4D, mz, 14, 0.32, 0.45, 0.32, 0.05);
                    sl.sendParticles(ParticleTypes.SOUL, mx, my + 0.2D, mz, 6, 0.25, 0.30, 0.25, 0.04);
                }
            }
        }
    }

    private void fireMagicBolt() {
        LivingEntity target = this.getTarget();
        if (target == null) return;
        Vec3 start = this.getEyePosition().add(getForwardVec().scale(0.85D)).add(0.0D, -0.15D, 0.0D);
        Vec3 aim = target.position().add(0.0D, target.getBbHeight() * 0.55D, 0.0D).subtract(start);
        Vec3 dir = aim.lengthSqr() > 1e-4 ? aim.normalize() : getForwardVec();
        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        this.activeBolts.add(new ActiveBolt(start, dir.scale(0.68D), dmg, 55));
        this.level().playSound(null, start.x, start.y, start.z,
                SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.75F, 1.45F);
    }

    private void castMagicWave() {
        if (this.level() instanceof ServerLevel sl) {
            sl.playSound(null, this.getX(), this.getY() + 0.5D, this.getZ(),
                    EpicFightSounds.SLAM_LIGHT.get(), SoundSource.HOSTILE, 0.95F, 1.25F);
            for (int i = 0; i < 24; i++) {
                double ang = (Math.PI * 2.0D) * (i / 24.0D);
                double px = this.getX() + Math.cos(ang) * 3.4D;
                double pz = this.getZ() + Math.sin(ang) * 3.4D;
                sl.sendParticles(ParticleTypes.WITCH, px, this.getY() + 0.6D, pz, 2, 0.15, 0.3, 0.15, 0.04);
                sl.sendParticles(ParticleTypes.PORTAL, px, this.getY() + 0.8D, pz, 1, 0.1, 0.2, 0.1, 0.15);
            }
        }
        AABB box = this.getBoundingBox().inflate(3.8D, 1.4D, 3.8D);
        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.95F;
        for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != this && e.isAlive() && !isSkeletonAlly(e))) {
            // Pure Magic Damage (reduced by MAGIC_RESISTANCE & Shield Magic Block, shows purple floating number!)
            DamageSource magicSrc = this.damageSources().indirectMagic(this, this);
            if (v.hurt(magicSrc, dmg)) {
                v.knockback(0.85D, this.getX() - v.getX(), this.getZ() - v.getZ());
                this.level().playSound(null, v.getX(), v.getY() + 1.0D, v.getZ(),
                        EpicFightSounds.BLUNT_HIT_HARD.get(), SoundSource.HOSTILE, 0.85F, 1.25F);
            }
        }
    }

    private void tickActiveBolts() {
        if (this.activeBolts.isEmpty() || !(this.level() instanceof ServerLevel sl)) return;
        Iterator<ActiveBolt> it = this.activeBolts.iterator();
        while (it.hasNext()) {
            ActiveBolt b = it.next();
            b.pos = b.pos.add(b.vel);
            b.lifeTicks--;
            sl.sendParticles(ParticleTypes.WITCH, b.pos.x, b.pos.y, b.pos.z, 3, 0.10, 0.10, 0.10, 0.01);
            sl.sendParticles(ParticleTypes.END_ROD, b.pos.x, b.pos.y, b.pos.z, 1, 0.04, 0.04, 0.04, 0.0);

            BlockPos bp = BlockPos.containing(b.pos);
            if (!sl.isEmptyBlock(bp) && sl.getBlockState(bp).isSolidRender(sl, bp)) {
                sl.sendParticles(ParticleTypes.WITCH, b.pos.x, b.pos.y, b.pos.z, 12, 0.25, 0.25, 0.25, 0.05);
                it.remove();
                continue;
            }
            AABB hitBox = new AABB(b.pos.x - 0.45, b.pos.y - 0.45, b.pos.z - 0.45,
                    b.pos.x + 0.45, b.pos.y + 0.45, b.pos.z + 0.45);
            List<LivingEntity> hits = sl.getEntitiesOfClass(LivingEntity.class, hitBox,
                    e -> e != this && e.isAlive() && !isSkeletonAlly(e));
            if (!hits.isEmpty()) {
                LivingEntity v = hits.get(0);
                // Pure Magic Damage (respects MAGIC_RESISTANCE & Shield Magic Block, shows purple floating number!)
                DamageSource magicSrc = this.damageSources().indirectMagic(this, this);
                if (v.hurt(magicSrc, b.damage)) {
                    sl.playSound(null, b.pos.x, b.pos.y, b.pos.z,
                            SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 0.90F, 1.25F);
                    v.knockback(0.35D, -b.vel.x, -b.vel.z);
                }
                sl.sendParticles(ParticleTypes.WITCH, b.pos.x, b.pos.y, b.pos.z, 16, 0.30, 0.30, 0.30, 0.08);
                it.remove();
                continue;
            }
            if (b.lifeTicks <= 0) it.remove();
        }
    }

    private static boolean isSkeletonAlly(Entity e) {
        return e instanceof ArmedSkeletonEntity
                || e instanceof HytaleSkeletonZombieEntity
                || e instanceof HytaleSkeletonEntity
                || e instanceof OrbisSkeletonEntity;
    }

    public int getAction() { return this.entityData.get(DATA_ACTION); }
    public int getActionTimer() { return this.entityData.get(DATA_ACTION_TIMER); }
    public int getActionMaxTicks() { return Math.max(1, this.entityData.get(DATA_ACTION_MAX_TICKS)); }
    public boolean isBlocking() { return this.entityData.get(DATA_BLOCKING); }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime >= DEATH_REMOVE_TICKS && !this.level().isClientSide() && !this.isRemoved()) {
            this.remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.SKELETON_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.SKELETON_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.SKELETON_DEATH; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { this.playSound(SoundEvents.SKELETON_STEP, 0.15F, 1.0F); }

    private static final class ArmedSkeletonGoal extends Goal {
        private final ArmedSkeletonEntity mob;
        private int recalcPathTicks = 0;
        private int strafeDir = 1;
        private int strafeTimer = 0;
        private int circleModeTicks = 0;
        private int modeCheckCooldown = 25;
        private Vec3 lastPathTarget = Vec3.ZERO;

        ArmedSkeletonGoal(ArmedSkeletonEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override public boolean canUse() { LivingEntity t = this.mob.getTarget(); return t != null && t.isAlive(); }
        @Override public boolean canContinueToUse() {
            LivingEntity t = this.mob.getTarget();
            return t != null && t.isAlive() && this.mob.isWithinRestriction(t.blockPosition());
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            this.mob.setAggressive(true);
            this.recalcPathTicks = 0;
            if (this.mob.alertCooldownTicks <= 0 && this.mob.getActionTimer() <= 0) {
                this.mob.startAction(ACTION_ALERTED, 18);
                this.mob.alertCooldownTicks = 160;
                this.mob.playSound(SoundEvents.SKELETON_AMBIENT, 0.85F, 1.15F);
            }
        }

        @Override
        public void stop() {
            this.mob.setAggressive(false);
            this.mob.entityData.set(DATA_BLOCKING, false);
            this.mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity target = this.mob.getTarget();
            if (target == null) return;
            this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);

            int act = this.mob.getAction();
            int timer = this.mob.getActionTimer();
            if (timer > 0) {
                this.mob.entityData.set(DATA_BLOCKING, false);
                this.mob.getNavigation().stop();
                if (act == ACTION_ALERTED) {
                    this.mob.lookAt(target, 35.0F, 35.0F);
                } else if (act == ACTION_ATK_PRIMARY || act == ACTION_ATK_SECONDARY || act == ACTION_ATK_TERTIARY
                        || act == ACTION_ATK_FOURTH || act == ACTION_ATK_FIFTH) {
                    boolean ranged = (this.mob.archetype == Archetype.ARCHER || this.mob.archetype == Archetype.MAGE);
                    if (ranged || (this.mob.getActionMaxTicks() - timer < 5)) {
                        this.mob.lookAt(target, 35.0F, 35.0F);
                    }
                }
                return;
            }

            double distSq = this.mob.distanceToSqr(target);
            boolean los = this.mob.hasLineOfSight(target);

            if (this.mob.archetype == Archetype.ARCHER || this.mob.archetype == Archetype.MAGE) {
                tickRanged(target, distSq, los);
            } else {
                tickMelee(target, distSq, los);
            }
        }

        private void tickMelee(LivingEntity target, double distSq, boolean los) {
            double reach = (this.mob.archetype == Archetype.GREATSWORD) ? 3.25D : 2.60D;
            boolean targetSwinging = (target.swingTime > 0 || target.attackAnim > 0.12F);
            double dist = Math.sqrt(distSq);

            // 1) Shieldbearer reactive block & stamina (~3 hits OR 2.5s = 50t continuous)
            if (this.mob.archetype == Archetype.SHIELD) {
                boolean wantBlock = this.mob.shieldCooldownTicks <= 0 && los
                        && (dist < 4.5D && (targetSwinging || this.mob.reactiveBlockWindowTicks > 0 || dist < 3.4D));
                this.mob.entityData.set(DATA_BLOCKING, wantBlock);
                if (wantBlock) {
                    this.mob.shieldBlockTicks++;
                    if (this.mob.shieldBlockTicks >= 50) {
                        this.mob.triggerShieldBreak(target.position());
                        this.circleModeTicks = 55;
                        return;
                    }
                } else if (this.mob.shieldBlockTicks > 0) {
                    this.mob.shieldBlockTicks = Math.max(0, this.mob.shieldBlockTicks - 1);
                }
            } else {
                this.mob.entityData.set(DATA_BLOCKING, false);
            }

            // 2) Reactive backstep dodge when player swings nearby OR proactive spacing reset (visible & smart!)
            if (los && this.mob.dodgeCooldownTicks <= 0 && this.mob.comboStep == 0) {
                if (targetSwinging && dist <= 4.6D && this.mob.getRandom().nextFloat() < 0.45F) {
                    this.mob.startDodge(ACTION_STEP_BACK, target.position(), false);
                    this.mob.dodgeCooldownTicks = 45 + this.mob.getRandom().nextInt(30);
                    this.circleModeTicks = 32 + this.mob.getRandom().nextInt(22);
                    return;
                }
                // Proactive surprise backstep when hanging right in player's face while waiting on attack CD
                if (dist < 3.1D && this.mob.attackCooldownTicks > 6 && this.mob.getRandom().nextFloat() < 0.08F) {
                    this.mob.startDodge(ACTION_STEP_BACK, target.position(), false);
                    this.mob.dodgeCooldownTicks = 65 + this.mob.getRandom().nextInt(35);
                    this.circleModeTicks = 34 + this.mob.getRandom().nextInt(24);
                    return;
                }
            }

            // 3) Rare forward gap-closer roll when player is far away (>7 blocks, cooldown 5..7s)
            if (los && dist > 7.0D && dist < 16.0D && this.mob.rollCooldownTicks <= 0
                    && this.mob.getRandom().nextFloat() < 0.05F) {
                this.mob.startDodge(ACTION_ROLL_FWD, target.position(), true);
                this.mob.rollCooldownTicks = 100 + this.mob.getRandom().nextInt(40);
                return;
            }

            // 4) Smoothly commit to chase when far (>5.2), otherwise switch cleanly between circle-strafe & pressure
            if (dist > 5.2D && this.mob.shieldCooldownTicks <= 0) {
                this.circleModeTicks = 0;
            } else if (this.circleModeTicks > 0) {
                this.circleModeTicks--;
            } else if (--this.modeCheckCooldown <= 0) {
                this.modeCheckCooldown = 55 + this.mob.getRandom().nextInt(35);
                if (this.mob.shieldCooldownTicks > 0 || (dist > 3.0D && dist < 5.4D && this.mob.comboStep == 0 && this.mob.getRandom().nextFloat() < 0.35F)) {
                    this.circleModeTicks = 36 + this.mob.getRandom().nextInt(24);
                    this.strafeDir = this.mob.getRandom().nextBoolean() ? 1 : -1;
                }
            }

            // 5) Attack / free-hit combo! If already mid-combo and player isn't swinging, keep pressuring!
            boolean allowAttack = dist <= reach && this.mob.attackCooldownTicks <= 0 && los
                    && (this.circleModeTicks <= 0 || this.mob.comboStep > 0 || !targetSwinging);
            if (allowAttack) {
                this.mob.getNavigation().stop();
                this.mob.lookAt(target, 45.0F, 45.0F);
                this.mob.entityData.set(DATA_BLOCKING, false);
                switch (this.mob.archetype) {
                    case FIGHTER, SHIELD -> {
                        int step = this.mob.comboStep % 5;
                        int action = switch (step) {
                            case 1 -> ACTION_ATK_SECONDARY;
                            case 2 -> ACTION_ATK_TERTIARY;
                            case 3 -> ACTION_ATK_FOURTH;
                            case 4 -> ACTION_ATK_FIFTH;
                            default -> ACTION_ATK_PRIMARY;
                        };
                        int dur = switch (step) {
                            case 1 -> 22;
                            case 2 -> 28;
                            case 3 -> 24;
                            case 4 -> 26;
                            default -> 24;
                        };
                        this.mob.startAction(action, dur);
                        if (step < 4) {
                            this.mob.comboStep = step + 1;
                            this.mob.comboWindowTicks = dur + 26;
                            this.mob.attackCooldownTicks = dur + 5;
                        } else {
                            this.mob.comboStep = 0;
                            this.mob.comboWindowTicks = 0;
                            this.mob.attackCooldownTicks = dur + 24 + this.mob.getRandom().nextInt(12);
                        }
                    }
                    case GREATSWORD -> {
                        int step = this.mob.comboStep % 5;
                        int action = switch (step) {
                            case 1 -> ACTION_ATK_SECONDARY;
                            case 2 -> ACTION_ATK_TERTIARY;
                            case 3 -> ACTION_ATK_FOURTH;
                            case 4 -> ACTION_ATK_FIFTH;
                            default -> ACTION_ATK_PRIMARY;
                        };
                        int dur = switch (step) {
                            case 1 -> 52;
                            case 2 -> 48;
                            case 3 -> 56;
                            case 4 -> 60;
                            default -> 48;
                        };
                        this.mob.startAction(action, dur);
                        if (step < 4) {
                            this.mob.comboStep = step + 1;
                            this.mob.comboWindowTicks = dur + 32;
                            this.mob.attackCooldownTicks = dur + 8;
                        } else {
                            this.mob.comboStep = 0;
                            this.mob.comboWindowTicks = 0;
                            this.mob.attackCooldownTicks = dur + 34 + this.mob.getRandom().nextInt(16);
                        }
                    }
                    default -> {}
                }
                return;
            }

            // 6) Smooth circle-strafe waiting around player OR continuous uninterrupted chase (no run-stop jitter!)
            if (this.circleModeTicks > 0 && los && dist < 5.8D && this.mob.comboStep == 0) {
                this.mob.lookAt(target, 30.0F, 30.0F);
                float fwd = (dist < 3.4D) ? -0.15F : (dist > 4.6D ? 0.25F : 0.0F);
                this.mob.getMoveControl().strafe(fwd, 0.38F * this.strafeDir);
                return;
            }

            // Only re-issue path when target moved meaningfully or navigation finished -> silky continuous run!
            if (--this.recalcPathTicks <= 0
                    || this.mob.getNavigation().isDone()
                    || target.position().distanceToSqr(this.lastPathTarget) > 0.64D) {
                this.recalcPathTicks = 10;
                this.lastPathTarget = target.position();
                double chase = (this.mob.archetype == Archetype.GREATSWORD)
                        ? (dist > 5.0D ? 1.18D : 1.06D)
                        : (this.mob.archetype == Archetype.SHIELD ? (dist > 5.0D ? 1.14D : 1.04D) : (dist > 5.0D ? 1.26D : 1.14D));
                this.mob.getNavigation().moveTo(target, chase);
            }
        }

        private void tickRanged(LivingEntity target, double distSq, boolean los) {
            boolean isMage = (this.mob.archetype == Archetype.MAGE);
            double minRange = isMage ? 7.0D : 6.5D;
            double maxRange = isMage ? 15.0D : 14.5D;

            // Mage ultimate: summon 3 unarmed Skeleton minions ONLY when all 3 previously summoned minions are dead!
            if (isMage && this.mob.summonCooldownTicks <= 0 && this.mob.attackCooldownTicks <= 10) {
                boolean hasAliveMinions = (this.mob.level() instanceof ServerLevel sl)
                        && this.mob.hasAliveSummonedMinions(sl);
                if (!hasAliveMinions) {
                    this.mob.getNavigation().stop();
                    this.mob.lookAt(target, 45.0F, 45.0F);
                    this.mob.startAction(ACTION_SUMMON, 34);
                    this.mob.attackCooldownTicks = 44;
                    this.mob.summonCooldownTicks = 480 + this.mob.getRandom().nextInt(140); // 24-31s
                    return;
                } else {
                    // Re-check in 2s until all 3 summoned minions are dead
                    this.mob.summonCooldownTicks = 40;
                }
            }

            // Mage defensive AoE wave when player rushes too close!
            if (isMage && distSq < 13.0D && this.mob.secondaryCooldownTicks <= 0 && this.mob.attackCooldownTicks <= 10) {
                this.mob.getNavigation().stop();
                this.mob.lookAt(target, 45.0F, 45.0F);
                this.mob.startAction(ACTION_ATK_SECONDARY, 38);
                this.mob.attackCooldownTicks = 48;
                this.mob.secondaryCooldownTicks = 160;
                return;
            }

            if (los && distSq <= maxRange * maxRange && this.mob.attackCooldownTicks <= 0) {
                this.mob.getNavigation().stop();
                this.mob.lookAt(target, 45.0F, 45.0F);
                int dur = isMage ? 20 : 25; // WandCharge 20t -> WandCast 8t | BowShoot 25t (release @ 20t)
                this.mob.startAction(ACTION_ATK_PRIMARY, dur);
                this.mob.attackCooldownTicks = dur + (isMage ? 30 : 22) + this.mob.getRandom().nextInt(16);
                return;
            }

            if (--this.strafeTimer <= 0) {
                this.strafeTimer = 30 + this.mob.getRandom().nextInt(30);
                this.strafeDir = this.mob.getRandom().nextBoolean() ? 1 : -1;
            }

            if (--this.recalcPathTicks <= 0) {
                this.recalcPathTicks = 8;
                if (distSq < minRange * minRange) {
                    // Back away from player while keeping facing
                    Vec3 away = this.mob.position().subtract(target.position()).normalize();
                    Vec3 dest = this.mob.position().add(away.scale(5.0D));
                    this.mob.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.05D);
                } else if (!los || distSq > maxRange * maxRange) {
                    this.mob.getNavigation().moveTo(target, 1.12D);
                } else {
                    // Gentle kiting strafe
                    this.mob.getMoveControl().strafe(0.0F, 0.35F * this.strafeDir);
                }
            }
        }
    }
}
