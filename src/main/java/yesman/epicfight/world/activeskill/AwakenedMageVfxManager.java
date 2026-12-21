package yesman.epicfight.world.activeskill;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.network.server.SPStopBbModelVfx;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Exact 1:1 port of all 7 Awakened Mage (samus2002) skills:
 * - Mana Barrier (9 counter-rotating cyan->violet orbitals, 1-hit block + projectile deflection)
 * - Sorcery Combo (4-stage cyclic: Fireball -> Fireball -> 5-way Glacial Spikes -> Triple Thunder Strike)
 * - Teleport Strike (blink + thunder teleport/explosion flipbooks + EF StunType.LONG + crit orbit)
 * - Cryo Prison (ground ice prison + freeze cages around enemies + shatter burst & damage)
 * - Hailpiercer (inhale pull-waves + 3-stage piercing ice spike line)
 * - Blazing Barrage (6 spinning magic fire circles -> 6 accelerating fireballs -> giant Fireblast)
 * - Meteor of Doom (levitate + overhead meteor charge -> falling meteor -> flaming cross crater + burn zone)
 *
 * Uses smooth invisible ArmorStand anchors for flying projectiles so client rendering interpolates cleanly.
 * No Epic Fight circleSlamFracture blocks — uses the pack's own VFX models & particles exclusively.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class AwakenedMageVfxManager {
    private static final String BASE = "bbmodels/awakened_mage/";
    private static final String VFX_TAG = "epicfight_vfx_anchor";
    private static final double SYNC_RADIUS_SQ = 72.0D * 72.0D;

    private static final DustColorTransitionOptions DUST_MANA_BARRIER = dust(0x84D8FF, 0x7913FF, 0.55F);
    private static final DustColorTransitionOptions DUST_MANA_BREAK = dust(0xB8EEFF, 0x9933FF, 1.15F);
    private static final DustColorTransitionOptions DUST_METEOR_RING = dust(0xFFA216, 0xFF0000, 1.15F);
    private static final DustColorTransitionOptions DUST_METEOR_RING_OUTER = dust(0xFFA216, 0xFF0000, 0.90F);
    private static final DustColorTransitionOptions DUST_THUNDER_ARC = dust(0xE8D4FF, 0x8F2BFF, 1.0F);
    private static final BlockParticleOption ICE_CRACK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState());

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<ActiveProjectile> PROJECTILES = new ArrayList<>();
    private static final List<OrbitalCrit> ORBITALS = new ArrayList<>();
    private static final List<BurnEffect> BURNS = new ArrayList<>();
    private static final List<FreezeCage> FREEZE_CAGES = new ArrayList<>();
    private static final List<GroundBurnZone> BURN_ZONES = new ArrayList<>();

    private static final Map<UUID, Long> MANA_BARRIER_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SORCERY_STAGE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SORCERY_EXPIRE = new ConcurrentHashMap<>();
    private static long NEXT_KEY_ID = 1L;

    private AwakenedMageVfxManager() {}

    private static DustColorTransitionOptions dust(int rgb1, int rgb2, float size) {
        return new DustColorTransitionOptions(
                new Vector3f(((rgb1 >> 16) & 0xFF) / 255.0F, ((rgb1 >> 8) & 0xFF) / 255.0F, (rgb1 & 0xFF) / 255.0F),
                new Vector3f(((rgb2 >> 16) & 0xFF) / 255.0F, ((rgb2 >> 8) & 0xFF) / 255.0F, (rgb2 & 0xFF) / 255.0F),
                size
        );
    }

    private static final class ScheduledTask {
        int ticksLeft;
        final Runnable action;

        ScheduledTask(int ticksLeft, Runnable action) {
            this.ticksLeft = ticksLeft;
            this.action = action;
        }
    }

    private static final class ActiveProjectile {
        final ServerLevel level;
        final ServerPlayer caster;
        final ArmorStand anchor; // may be null for invisible ray projectiles (glacial spikes)
        final String effectKey;
        Vec3 pos;
        Vec3 vel;
        final double accelFactor;
        final double maxDistSq;
        final Vec3 startPos;
        final double hitRadius;
        final boolean collideEntities;
        final boolean collideBlocks;
        final boolean trailFlame;
        final boolean trailIce;
        final boolean trailBlast;
        int lifeTicks;
        final Consumer<Vec3> onImpact;

        ActiveProjectile(ServerLevel level, ServerPlayer caster, ArmorStand anchor, String effectKey,
                         Vec3 startPos, Vec3 vel, double accelFactor, double maxDist, double hitRadius,
                         boolean collideEntities, boolean collideBlocks,
                         boolean trailFlame, boolean trailIce, boolean trailBlast,
                         int maxTicks, Consumer<Vec3> onImpact) {
            this.level = level;
            this.caster = caster;
            this.anchor = anchor;
            this.effectKey = effectKey;
            this.startPos = startPos;
            this.pos = startPos;
            this.vel = vel;
            this.accelFactor = accelFactor;
            this.maxDistSq = maxDist * maxDist;
            this.hitRadius = hitRadius;
            this.collideEntities = collideEntities;
            this.collideBlocks = collideBlocks;
            this.trailFlame = trailFlame;
            this.trailIce = trailIce;
            this.trailBlast = trailBlast;
            this.lifeTicks = maxTicks;
            this.onImpact = onImpact;
        }

        boolean step() {
            if (!this.caster.isAlive() || this.caster.isRemoved() || this.lifeTicks-- <= 0) {
                finish(this.pos, false);
                return true;
            }
            if (this.accelFactor != 1.0D && this.vel.lengthSqr() < 2.25D) {
                this.vel = this.vel.scale(this.accelFactor);
            }
            Vec3 next = this.pos.add(this.vel);

            if (this.collideBlocks) {
                BlockHitResult blockHit = this.level.clip(new ClipContext(
                        this.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.caster));
                if (blockHit.getType() == HitResult.Type.BLOCK) {
                    finish(blockHit.getLocation(), true);
                    return true;
                }
            }

            if (this.collideEntities) {
                AABB sweep = new AABB(
                        Math.min(this.pos.x, next.x) - this.hitRadius,
                        Math.min(this.pos.y, next.y) - this.hitRadius,
                        Math.min(this.pos.z, next.z) - this.hitRadius,
                        Math.max(this.pos.x, next.x) + this.hitRadius,
                        Math.max(this.pos.y, next.y) + this.hitRadius,
                        Math.max(this.pos.z, next.z) + this.hitRadius
                );
                List<LivingEntity> hits = this.level.getEntitiesOfClass(LivingEntity.class, sweep,
                        e -> e != this.caster && e.isAlive() && !e.getTags().contains(VFX_TAG));
                if (!hits.isEmpty()) {
                    LivingEntity first = hits.get(0);
                    finish(first.position().add(0.0D, first.getBbHeight() * 0.5D, 0.0D), true);
                    return true;
                }
            }

            this.pos = next;
            if (this.anchor != null && !this.anchor.isRemoved()) {
                this.anchor.moveTo(this.pos.x, this.pos.y, this.pos.z, this.anchor.getYRot(), 0.0F);
                this.anchor.setYBodyRot(this.anchor.getYRot());
            }

            if (this.trailFlame) {
                emit(this.level, ParticleTypes.SMALL_FLAME, this.pos.x, this.pos.y, this.pos.z, 6, 0.12D, 0.12D, 0.12D, 0.03D);
            }
            if (this.trailIce) {
                emit(this.level, ParticleTypes.SNOWFLAKE, this.pos.x, this.pos.y, this.pos.z, 3, 0.08D, 0.08D, 0.08D, 0.02D);
            }
            if (this.trailBlast) {
                emit(this.level, ParticleTypes.CAMPFIRE_COSY_SMOKE, this.pos.x, this.pos.y, this.pos.z, 5, 0.55D, 0.30D, 0.55D, 0.08D);
                emit(this.level, ParticleTypes.SMALL_FLAME, this.pos.x, this.pos.y, this.pos.z, 14, 0.55D, 0.30D, 0.55D, 0.08D);
            }

            if (this.pos.distanceToSqr(this.startPos) >= this.maxDistSq) {
                finish(this.pos, true);
                return true;
            }
            return false;
        }

        private void finish(Vec3 impactPos, boolean trigger) {
            if (this.effectKey != null && !this.effectKey.isEmpty()) {
                stopBbVfx(this.level, this.effectKey, impactPos);
            }
            if (this.anchor != null && !this.anchor.isRemoved()) {
                this.anchor.discard();
            }
            if (trigger && this.onImpact != null) {
                this.onImpact.accept(impactPos);
            }
        }
    }

    private static final class OrbitalCrit {
        final ServerLevel level;
        final LivingEntity target;
        int ticksLeft;
        int tick;

        OrbitalCrit(ServerLevel level, LivingEntity target, int ticksLeft) {
            this.level = level;
            this.target = target;
            this.ticksLeft = ticksLeft;
        }

        boolean step() {
            if (!this.target.isAlive() || this.target.isRemoved() || this.ticksLeft-- <= 0) return true;
            this.tick++;
            double angle = (this.tick % 22) * (Math.PI * 2.0D / 22.0D);
            emit(this.level, ParticleTypes.CRIT,
                    this.target.getX() + Math.cos(angle) * 0.5D,
                    this.target.getY() + this.target.getBbHeight() + 0.45D,
                    this.target.getZ() + Math.sin(angle) * 0.5D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            return false;
        }
    }

    private static final class BurnEffect {
        final ServerLevel level;
        final ServerPlayer caster;
        final LivingEntity target;
        final float dmgPerSec;
        int ticksLeft;

        BurnEffect(ServerLevel level, ServerPlayer caster, LivingEntity target, float dmgPerSec, int durationTicks) {
            this.level = level;
            this.caster = caster;
            this.target = target;
            this.dmgPerSec = dmgPerSec;
            this.ticksLeft = durationTicks;
            target.igniteForSeconds(Math.max(1.0F, durationTicks / 20.0F));
        }

        boolean step() {
            if (!this.target.isAlive() || this.target.isRemoved() || this.ticksLeft-- <= 0) return true;
            if (hasFreezeCage(this.target.getUUID())) {
                this.target.clearFire();
                return true;
            }
            if (this.ticksLeft % 20 == 0) {
                this.target.hurt(this.caster.damageSources().playerAttack(this.caster), this.dmgPerSec);
                emit(this.level, ParticleTypes.SMALL_FLAME, this.target.getX(), this.target.getY() + 1.0D, this.target.getZ(),
                        10, 0.3D, 0.65D, 0.3D, 0.03D);
                this.level.playSound(null, this.target.getX(), this.target.getY(), this.target.getZ(),
                        SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.45F, 1.35F);
            }
            return false;
        }
    }

    private static final class FreezeCage {
        final ServerLevel level;
        final ServerPlayer caster;
        final LivingEntity target;
        final String effectKey;
        final float shatterDamage;
        int ticksLeft;

        FreezeCage(ServerLevel level, ServerPlayer caster, LivingEntity target, String effectKey, float shatterDamage, int durationTicks) {
            this.level = level;
            this.caster = caster;
            this.target = target;
            this.effectKey = effectKey;
            this.shatterDamage = shatterDamage;
            this.ticksLeft = durationTicks;
        }

        boolean step() {
            if (!this.target.isAlive() || this.target.isRemoved()) {
                stopBbVfx(this.level, this.effectKey, this.target.position());
                return true;
            }
            this.ticksLeft--;
            if (this.ticksLeft <= 0) {
                stopBbVfx(this.level, this.effectKey, this.target.position());
                if (this.caster.isAlive()) {
                    this.target.hurt(this.caster.damageSources().playerAttack(this.caster), this.shatterDamage);
                }
                this.level.playSound(null, this.target.getX(), this.target.getY(), this.target.getZ(),
                        SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.2F);
                emit(this.level, ICE_CRACK, this.target.getX(), this.target.getY() + 1.0D, this.target.getZ(),
                        18, 0.45D, 0.85D, 0.45D, 0.03D);
                emit(this.level, ParticleTypes.SNOWFLAKE, this.target.getX(), this.target.getY() + 1.0D, this.target.getZ(),
                        10, 0.45D, 0.85D, 0.45D, 0.03D);
                return true;
            }
            return false;
        }
    }

    private static final class GroundBurnZone {
        final ServerLevel level;
        final ServerPlayer caster;
        final Vec3 center;
        final float burnDmgPerSec;
        int ticksLeft;
        int tick;

        GroundBurnZone(ServerLevel level, ServerPlayer caster, Vec3 center, float burnDmgPerSec, int durationTicks) {
            this.level = level;
            this.caster = caster;
            this.center = center;
            this.burnDmgPerSec = burnDmgPerSec;
            this.ticksLeft = durationTicks;
        }

        boolean step() {
            if (this.ticksLeft-- <= 0 || !this.caster.isAlive()) return true;
            this.tick++;
            if (this.tick % 2 == 0) {
                spawnRing(this.level, this.center.add(0.0D, 0.12D, 0.0D), 8.5D, 56, 1, DUST_METEOR_RING);
                spawnRing(this.level, this.center.add(0.0D, 0.12D, 0.0D), 9.4D, 64, 1, DUST_METEOR_RING_OUTER);
            }
            if (this.tick % 10 == 0) {
                AABB area = new AABB(
                        this.center.x - 9.5D, this.center.y - 1.5D, this.center.z - 9.5D,
                        this.center.x + 9.5D, this.center.y + 3.0D, this.center.z + 9.5D);
                for (LivingEntity e : this.level.getEntitiesOfClass(LivingEntity.class, area,
                        t -> t != this.caster && t.isAlive() && !t.getTags().contains(VFX_TAG))) {
                    applyBurn(this.level, this.caster, e, this.burnDmgPerSec, 60);
                }
            }
            return false;
        }
    }

    public static void clearPlayer(UUID uuid) {
        MANA_BARRIER_UNTIL.remove(uuid);
        SORCERY_STAGE.remove(uuid);
        SORCERY_EXPIRE.remove(uuid);
    }

    private static boolean hasFreezeCage(UUID targetId) {
        synchronized (FREEZE_CAGES) {
            for (FreezeCage c : FREEZE_CAGES) {
                if (c.target.getUUID().equals(targetId)) return true;
            }
        }
        return false;
    }

    private static String nextKey(String prefix) {
        return "am:" + prefix + ":" + (NEXT_KEY_ID++);
    }

    private static void emit(ServerLevel level, ParticleOptions particle, double x, double y, double z,
                             int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(x, y, z) <= SYNC_RADIUS_SQ) {
                level.sendParticles(viewer, particle, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }

    private static void playSound(ServerLevel level, double x, double y, double z, String name, float volume, float pitch) {
        ResourceLocation id = EpicFightMod.identifier("awakened_mage." + name);
        level.playSound(null, x, y, z, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, volume, pitch);
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId) {
        sendBbVfx(level, modelFile, anim, pos, yOffset, yaw, scale, durationSec, speed, followEntityId, true, "");
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId,
                                  boolean fadeBrightness, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + modelFile, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, speed, followEntityId, 0, 1, "", -1.0F, fadeBrightness, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame, float durationSec,
                                     int followEntityId, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followEntityId, frameCount, ticksPerFrame, "", -1.0F, true, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void stopBbVfx(ServerLevel level, String key, Vec3 pos) {
        if (key == null || key.isEmpty()) return;
        SPStopBbModelVfx pkt = new SPStopBbModelVfx(key);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void schedule(int delayTicks, Runnable action) {
        if (delayTicks <= 0) {
            action.run();
            return;
        }
        synchronized (TASKS) {
            TASKS.add(new ScheduledTask(delayTicks, action));
        }
    }

    private static void shake(ServerLevel level, Vec3 pos, double range, float intensity, float durationSec) {
        SPCameraShake.broadcast(level, pos, range, intensity, durationSec);
    }

    private static Vec3 flatLook(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0D, look.z);
        return flat.lengthSqr() > 1.0E-4D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static Vec3 snapToFloor(ServerLevel level, ServerPlayer player, double x, double startY, double z, double fallbackY) {
        BlockHitResult down = level.clip(new ClipContext(
                new Vec3(x, startY, z),
                new Vec3(x, startY - 24.0D, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (down.getType() == HitResult.Type.BLOCK) {
            return new Vec3(x, down.getLocation().y + 0.025D, z);
        }
        return SkillGrounding.floor(level, new Vec3(x, fallbackY, z));
    }

    private static Vec3 aimGroundPoint(ServerLevel level, ServerPlayer player, double maxDist) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(maxDist));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 base = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : end;
        return snapToFloor(level, player, base.x, base.y + 3.0D, base.z, base.y);
    }

    private static ArmorStand spawnAnchor(ServerLevel level, Vec3 pos, float yaw) {
        ArmorStand stand = new ArmorStand(level, pos.x, pos.y, pos.z);
        stand.setInvisible(true);
        stand.setInvulnerable(true);
        stand.setNoGravity(true);
        stand.setSilent(true);
        stand.addTag(VFX_TAG);
        stand.setYRot(yaw);
        stand.setYBodyRot(yaw);
        stand.yRotO = yaw;
        stand.yBodyRotO = yaw;
        level.addFreshEntity(stand);
        return stand;
    }

    private static void spawnRing(ServerLevel level, Vec3 center, double radius, int points, int perPt, ParticleOptions p) {
        for (int i = 0; i < points; i++) {
            double a = (i / (double) points) * Math.PI * 2.0D;
            emit(level, p, center.x + Math.cos(a) * radius, center.y, center.z + Math.sin(a) * radius,
                    perPt, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static void applyBurn(ServerLevel level, ServerPlayer caster, LivingEntity target, float dmgPerSec, int durationTicks) {
        if (hasFreezeCage(target.getUUID())) return;
        synchronized (BURNS) {
            for (BurnEffect b : BURNS) {
                if (b.target.getUUID().equals(target.getUUID())) {
                    b.ticksLeft = Math.max(b.ticksLeft, durationTicks);
                    return;
                }
            }
            BURNS.add(new BurnEffect(level, caster, target, dmgPerSec, durationTicks));
        }
    }

    private static void applySlow(ServerLevel level, LivingEntity target, int durationTicks) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, durationTicks, 1, false, false, true));
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.8F, 1.25F);
        int pulses = Math.max(1, durationTicks / 10);
        for (int i = 0; i < pulses; i++) {
            schedule(i * 10, () -> {
                if (target.isAlive() && !target.isRemoved()) {
                    emit(level, ICE_CRACK, target.getX(), target.getY() + 0.15D, target.getZ(), 8, 0.35D, 0.1D, 0.35D, 0.03D);
                }
            });
        }
    }

    private static void applyFreeze(ServerLevel level, ServerPlayer caster, LivingEntity target, float shatterDmg, int durationTicks) {
        target.clearFire();
        synchronized (BURNS) {
            BURNS.removeIf(b -> b.target.getUUID().equals(target.getUUID()));
        }
        LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        if (ep != null) {
            ep.applyStun(StunType.LONG, durationTicks / 20.0F);
        } else {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, durationTicks, 6, false, false, true));
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.2F);
        emit(level, ICE_CRACK, target.getX(), target.getY() + 1.0D, target.getZ(), 14, 0.4D, 0.8D, 0.4D, 0.03D);
        emit(level, ParticleTypes.SNOWFLAKE, target.getX(), target.getY() + 1.0D, target.getZ(), 8, 0.4D, 0.8D, 0.4D, 0.03D);
        synchronized (FREEZE_CAGES) {
            if (FREEZE_CAGES.stream().anyMatch(c -> c.target.getUUID().equals(target.getUUID()))) return;
            String key = nextKey("freeze_cage");
            sendBbVfx(level, "cryo_prison_cage.bbmodel", "crystal_the_enemy", target.position(), 0.2D,
                    target.getYRot(), 1.0F, durationTicks / 20.0F, 1.0F, target.getId(), true, key);
            FREEZE_CAGES.add(new FreezeCage(level, caster, target, key, shatterDmg, durationTicks));
        }
    }

    private static void spawnFireballExplosion(ServerLevel level, Vec3 pos, float yaw, float scale) {
        // Double overlapping ModelEngine flipbook burst (exact match to VFX_AwakenedMage_Fireball_Explosion_FULL)
        sendFlipbook(level, "fireball_explosion", 8, "animation", pos, 0.0D, yaw, scale, 1, 0.75F, -1, "");
        sendFlipbook(level, "fireball_explosion", 8, "animation2", pos, 0.0D, yaw, scale, 1, 0.75F, -1, "");
        emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x, pos.y + 0.2D, pos.z, 6, 0.55D, 0.55D, 0.55D, 0.08D);
    }

    private static List<LivingEntity> damageArea(ServerLevel level, ServerPlayer caster, Vec3 center,
                                                 double rH, double rV, int limit, float dmg, double kbH, double kbV) {
        AABB box = new AABB(center.x - rH, center.y - rV, center.z - rH,
                center.x + rH, center.y + rV, center.z + rH);
        List<LivingEntity> targets = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !e.getTags().contains(VFX_TAG)));
        targets.sort((a, b) -> Double.compare(a.distanceToSqr(center), b.distanceToSqr(center)));
        List<LivingEntity> hit = new ArrayList<>();
        int count = 0;
        for (LivingEntity target : targets) {
            if (count >= limit) break;
            if (target.hurt(caster.damageSources().playerAttack(caster), dmg)) {
                hit.add(target);
                count++;
                emit(level, ParticleTypes.CRIT, target.getX(), target.getY() + 1.1D, target.getZ(), 5, 0.25D, 0.25D, 0.25D, 0.08D);
                if (kbH != 0.0D || kbV != 0.0D) {
                    Vec3 dir = target.position().subtract(center);
                    Vec3 flat = new Vec3(dir.x, 0.0D, dir.z);
                    Vec3 n = flat.lengthSqr() > 1.0E-4D ? flat.normalize() : flatLook(caster);
                    target.setDeltaMovement(n.x * kbH, kbV, n.z * kbH);
                    target.hurtMarked = true;
                }
            }
        }
        return hit;
    }

    private static void launchVisualProjectile(ServerLevel level, ServerPlayer caster, Vec3 start, Vec3 dir,
                                               float yaw, double speedPerTick, double accelFactor,
                                               double maxDist, double hitRadius,
                                               String modelFile, String anim, float scale, double modelYOffset,
                                               boolean trailFlame, boolean trailIce, boolean trailBlast,
                                               boolean collideEntities, Consumer<Vec3> onImpact) {
        Vec3 normDir = dir.lengthSqr() > 1.0E-4D ? dir.normalize() : flatLook(caster);
        ArmorStand anchor = null;
        String key = "";
        if (modelFile != null && !modelFile.isEmpty()) {
            anchor = spawnAnchor(level, start, yaw);
            key = nextKey("proj");
            sendBbVfx(level, modelFile, anim, start, modelYOffset, yaw, scale, 4.5F, 1.0F, anchor.getId(), false, key);
        }
        synchronized (PROJECTILES) {
            PROJECTILES.add(new ActiveProjectile(
                    level, caster, anchor, key, start, normDir.scale(speedPerTick), accelFactor,
                    maxDist, hitRadius, collideEntities, true,
                    trailFlame, trailIce, trailBlast, 90, onImpact
            ));
        }
    }

    // ==================== 7 AWAKENED MAGE SKILLS ====================

    /** 1. Mana Barrier (Common): 1-hit shield + projectile deflection with 9 cyan/violet orbital rings. */
    public static void castManaBarrier(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.08F);
        schedule(10, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        MANA_BARRIER_UNTIL.put(player.getUUID(), level.getGameTime() + 300L); // 15s max duration
        level.playSound(null, player.getX(), player.getY() + 1.0D, player.getZ(),
                SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.85F, 1.35F);
        emit(level, DUST_MANA_BREAK, player.getX(), player.getY() + 1.0D, player.getZ(), 22, 0.55D, 0.65D, 0.55D, 0.0D);
    }

    /** 2. Sorcery Combo (Common): 4-stage cyclic Fireball -> Fireball -> Glacial Spikes -> Thunder Strike. */
    public static void castSorceryCombo(ServerPlayer player, ServerLevel level) {
        long now = level.getGameTime();
        long exp = SORCERY_EXPIRE.getOrDefault(player.getUUID(), 0L);
        int stage = now > exp ? 0 : SORCERY_STAGE.getOrDefault(player.getUUID(), 0);
        SORCERY_STAGE.put(player.getUUID(), (stage + 1) % 4);
        SORCERY_EXPIRE.put(player.getUUID(), now + 300L); // 15s window

        long token = SkillPhaseAnimator.begin(player);
        float yaw = player.getYRot();

        if (stage == 0 || stage == 1) {
            // Stage 1 & 2: Fireball
            SkillPhaseAnimator.playPhase(player, token, Animations.SPEAR_ONEHAND_AUTO, 0.05F);
            schedule(10, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

            Vec3 eye = player.getEyePosition().add(player.getLookAngle().scale(0.6D)).subtract(0.0D, 0.25D, 0.0D);
            playSound(level, eye.x, eye.y, eye.z, "fire_ball", 0.75F, 0.9F + level.random.nextFloat() * 0.2F);
            launchVisualProjectile(level, player, eye, player.getLookAngle(), yaw,
                    1.05D, 1.0D, 30.0D, 1.05D,
                    "fireball.bbmodel", "animation", 1.0F, 0.0D,
                    true, false, false, true, impact -> {
                        playSound(level, impact.x, impact.y, impact.z, "fire_explode", 0.75F, 0.9F + level.random.nextFloat() * 0.2F);
                        spawnFireballExplosion(level, impact, yaw, 1.0F);
                        shake(level, impact, 18.0D, 0.65F, 0.16F);
                        List<LivingEntity> hit = damageArea(level, player, impact, 3.0D, 2.5D, 5,
                                ActiveSkillDamage.spell(player, 1.05D), 0.18D, 0.18D);
                        float burnDmg = ActiveSkillDamage.spell(player, 0.20D);
                        for (LivingEntity e : hit) {
                            applyBurn(level, player, e, burnDmg, 80);
                        }
                    });
        } else if (stage == 2) {
            // Stage 3: Glacial Spikes fan volley
            SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.05F);
            schedule(16, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

            Vec3 front = player.position().add(flatLook(player).scale(0.5D)).add(0.0D, 1.3D, 0.0D);
            sendBbVfx(level, "glacial_spike.bbmodel", "animation", front, 0.0D, yaw, 1.0F, 1.1F, 1.0F, player.getId());

            double[] angles = { -45.0D, -22.5D, 0.0D, 22.5D, 45.0D };
            Vec3 baseLook = player.getLookAngle();
            for (int i = 0; i < angles.length; i++) {
                final double rad = Math.toRadians(angles[i]);
                final int delay = i * 3;
                schedule(delay, () -> {
                    if (!player.isAlive()) return;
                    playSound(level, player.getX(), player.getY(), player.getZ(), "glacial_spikes_shoot",
                            0.72F, 0.9F + level.random.nextFloat() * 0.2F);
                    double cos = Math.cos(rad);
                    double sin = Math.sin(rad);
                    Vec3 dir = new Vec3(baseLook.x * cos - baseLook.z * sin, baseLook.y, baseLook.x * sin + baseLook.z * cos);
                    Vec3 origin = player.getEyePosition().subtract(0.0D, 0.25D, 0.0D);
                    launchVisualProjectile(level, player, origin, dir, yaw,
                            1.25D, 1.0D, 12.0D, 0.8D,
                            "", "", 1.0F, 0.0D,
                            false, true, false, true, impact -> {
                                List<LivingEntity> hit = damageArea(level, player, impact, 2.5D, 2.2D, 3,
                                        ActiveSkillDamage.spell(player, 0.80D), 0.12D, 0.10D);
                                for (LivingEntity e : hit) {
                                    applySlow(level, e, 60);
                                }
                            });
                });
            }
        } else {
            // Stage 4: Triple Thunder Strike + rupture crack + rubbles
            SkillPhaseAnimator.playPhase(player, token, Animations.THE_GUILLOTINE, 0.06F);
            schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

            Vec3 target = aimGroundPoint(level, player, 20.0D);
            sendFlipbook(level, "thunder_strike", 8, "animation2", target, 0.0D, yaw, 1.0F, 1, 0.9F, -1, "");
            schedule(1, () -> sendFlipbook(level, "thunder_strike", 8, "animation4", target, 0.0D, yaw, 1.0F, 1, 0.9F, -1, ""));
            schedule(1, () -> playSound(level, target.x, target.y, target.z, "thunder_strike", 0.78F, 0.9F + level.random.nextFloat() * 0.2F));
            schedule(2, () -> {
                sendFlipbook(level, "thunder_strike", 8, "animation3", target, 0.0D, yaw, 1.0F, 1, 0.9F, -1, "");
                sendBbVfx(level, "vfx_earthquake_rupture_1.bbmodel", "skill2", target, 0.02D, yaw, 1.0F, 2.2F, 1.0F, -1);
                sendBbVfx(level, "vfx_rubbles.bbmodel", "skill", target, 0.0D, level.random.nextFloat() * 360.0F, 1.0F, 2.1F, 1.0F, -1);
                emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, target.x, target.y + 0.15D, target.z, 8, 1.0D, 0.15D, 1.0D, 0.06D);
                emit(level, DUST_THUNDER_ARC, target.x, target.y + 0.8D, target.z, 18, 1.4D, 1.2D, 1.4D, 0.0D);
                playSound(level, target.x, target.y, target.z, "rupture_quick", 0.65F, 0.95F + level.random.nextFloat() * 0.15F);
                shake(level, target, 24.0D, 1.35F, 0.24F);
                damageArea(level, player, target.add(0.0D, 1.0D, 0.0D), 5.0D, 3.5D, 7,
                        ActiveSkillDamage.spell(player, 1.65D), 0.30D, 0.35D);
            });
        }
    }

    /** 3. Teleport Strike (Rare): Thunder blink forward + electric AoE burst + EF StunType.LONG. */
    public static void castTeleportStrike(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_FORWARD, 0.04F);
        float yaw = player.getYRot();
        Vec3 start = player.position();

        sendFlipbook(level, "thunder_teleport", 10, "animation", start, 0.0D, yaw, 1.0F, 1, 0.75F, -1, "");
        playSound(level, start.x, start.y, start.z, "thunder_teleport", 0.95F, 0.9F + level.random.nextFloat() * 0.2F);

        schedule(4, () -> {
            if (!player.isAlive()) return;
            Vec3 eye = player.getEyePosition();
            Vec3 fwd = flatLook(player);
            Vec3 desired = start.add(fwd.scale(6.5D));
            BlockHitResult clip = level.clip(new ClipContext(
                    eye, eye.add(fwd.scale(6.5D)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 land = clip.getType() == HitResult.Type.BLOCK
                    ? clip.getLocation().subtract(fwd.scale(0.85D))
                    : desired;
            double gy = snapToFloor(level, player, land.x, player.getY() + 2.5D, land.z, player.getY()).y;
            BlockPos checkPos = BlockPos.containing(land.x, gy, land.z);
            if (!level.getBlockState(checkPos).isAir() && level.getBlockState(checkPos.above()).isAir()) {
                gy = checkPos.getY() + 1.0D;
            }
            player.teleportTo(level, land.x, gy, land.z, yaw, player.getXRot());
            player.fallDistance = 0.0F;

            Vec3 arrival = player.position();
            sendFlipbook(level, "thunder_teleport", 10, "animation", arrival, 0.0D, yaw, 1.0F, 1, 0.75F, -1, "");
            sendFlipbook(level, "thunder_explosion", 10, "animation", arrival, 0.0D, yaw, 1.0F, 2, 1.05F, -1, "");
            playSound(level, arrival.x, arrival.y, arrival.z, "thunder_strike", 0.80F, 0.65F + level.random.nextFloat() * 0.15F);
            emit(level, DUST_THUNDER_ARC, arrival.x, arrival.y + 0.9D, arrival.z, 26, 2.2D, 1.0D, 2.2D, 0.0D);
            shake(level, arrival, 22.0D, 1.25F, 0.22F);

            List<LivingEntity> hit = damageArea(level, player, arrival.add(0.0D, 1.0D, 0.0D), 5.0D, 3.0D, 7,
                    ActiveSkillDamage.spell(player, 1.50D), 0.25D, 0.20D);
            for (LivingEntity target : hit) {
                LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
                if (ep != null) {
                    ep.applyStun(StunType.LONG, 2.0F);
                }
                synchronized (ORBITALS) {
                    ORBITALS.add(new OrbitalCrit(level, target, 40));
                }
            }
            SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION);
        });
    }

    /** 4. Cryo Prison (Rare): Ground ice prison -> massive freeze AoE + encasing crystal cages + shatter. */
    public static void castCryoPrison(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.08F);
        schedule(14, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        float yaw = player.getYRot();
        Vec3 target = aimGroundPoint(level, player, 25.0D);
        sendBbVfx(level, "cryo_prison.bbmodel", "animation", target, 0.0D, yaw, 1.0F, 5.55F, 1.0F, -1);
        playSound(level, target.x, target.y, target.z, "ice_charge", 1.0F, 0.75F);

        schedule(24, () -> {
            if (!player.isAlive()) return;
            playSound(level, target.x, target.y, target.z, "ice_spike_creation", 0.85F, 0.75F);
            emit(level, ParticleTypes.SNOWFLAKE, target.x, target.y + 1.5D, target.z, 45, 3.5D, 2.0D, 3.5D, 0.06D);
            shake(level, target, 24.0D, 1.15F, 0.22F);
            List<LivingEntity> hit = damageArea(level, player, target.add(0.0D, 1.2D, 0.0D), 7.0D, 4.0D, 15,
                    ActiveSkillDamage.spell(player, 1.40D), 0.08D, 0.10D);
            float shatterDmg = ActiveSkillDamage.spell(player, 0.75D);
            for (LivingEntity e : hit) {
                applyFreeze(level, player, e, shatterDmg, 60);
            }
        });

        schedule(80, () -> {
            playSound(level, target.x, target.y, target.z, "ice_break", 0.85F, 0.95F + level.random.nextFloat() * 0.15F);
            emit(level, ICE_CRACK, target.x, target.y + 3.5D, target.z, 70, 1.8D, 1.5D, 1.8D, 0.04D);
            emit(level, ICE_CRACK, target.x, target.y + 1.0D, target.z, 70, 2.5D, 1.3D, 2.5D, 0.04D);
        });
    }

    /** 5. Hailpiercer (Epic): Frost inhale pull waves -> 3-stage piercing ice spike line. */
    public static void castHailpiercer(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.08F);

        float yaw = player.getYRot();
        Vec3 fwd = flatLook(player);
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        Vec3 inhalePos = floor.add(fwd.scale(1.5D));
        sendBbVfx(level, "hailpiercer_inhale_breath.bbmodel", "animation", inhalePos, 0.0D, yaw, 1.0F, 1.4F, 1.0F, -1);
        playSound(level, floor.x, floor.y, floor.z, "ice_charge", 1.0F, 0.95F + level.random.nextFloat() * 0.15F);

        // 5 inhale pull pulses
        for (int i = 0; i < 5; i++) {
            schedule(i * 5, () -> {
                if (!player.isAlive()) return;
                Vec3 pf = flatLook(player);
                Vec3 origin = player.position().add(pf.scale(6.0D));
                AABB box = new AABB(origin.x - 6.0D, origin.y - 2.0D, origin.z - 6.0D,
                        origin.x + 6.0D, origin.y + 3.5D, origin.z + 6.0D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                        t -> t != player && t.isAlive() && !t.getTags().contains(VFX_TAG))) {
                    Vec3 pull = player.position().add(pf.scale(2.0D)).subtract(e.position());
                    Vec3 flat = new Vec3(pull.x, 0.0D, pull.z);
                    if (flat.lengthSqr() > 0.25D) {
                        Vec3 n = flat.normalize().scale(0.45D);
                        e.setDeltaMovement(e.getDeltaMovement().add(n.x, 0.05D, n.z));
                        e.hurtMarked = true;
                    }
                }
            });
        }

        // Release 3-stage line eruption at t=30, 35, 40
        schedule(30, () -> {
            if (!player.isAlive()) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.SPEAR_ONEHAND_AUTO, 0.04F);
            Vec3 lf = flatLook(player);
            Vec3 base = SkillGrounding.playerFloor(level, player);
            Vec3 right = new Vec3(-lf.z, 0.0D, lf.x);
            float lyaw = player.getYRot();

            playSound(level, base.x, base.y, base.z, "ice_spike_creation", 0.85F, 0.95F);
            sendBbVfx(level, "hailpiercer.bbmodel", "ice_spike_o", base.add(lf.scale(2.0D)), 0.0D, lyaw, 1.0F, 2.1F, 1.0F, -1);
            shake(level, base, 20.0D, 0.9F, 0.18F);

            schedule(2, () -> hailDamageAt(level, player, base.add(lf.scale(3.0D))));
            schedule(7, () -> hailDamageAt(level, player, base.add(lf.scale(9.0D))));
            schedule(12, () -> hailDamageAt(level, player, base.add(lf.scale(15.0D))));

            schedule(5, () -> {
                Vec3 p1 = base.add(lf.scale(6.0D)).add(right.scale(-1.0D));
                playSound(level, p1.x, p1.y, p1.z, "ice_spike_creation", 0.85F, 1.05F);
                sendBbVfx(level, "hailpiercer.bbmodel", "ice_spike", p1, 0.0D, lyaw, 1.0F, 2.1F, 1.0F, -1);
            });
            schedule(10, () -> {
                Vec3 p2 = base.add(lf.scale(10.0D));
                playSound(level, p2.x, p2.y, p2.z, "ice_spike_creation", 0.85F, 1.1F);
                sendBbVfx(level, "hailpiercer.bbmodel", "ice_spike2", p2, 0.0D, lyaw, 1.0F, 2.1F, 1.0F, -1);
            });
            schedule(31, () -> playSound(level, base.x, base.y, base.z, "ice_break", 0.75F, 1.0F));
            schedule(16, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
        });
    }

    private static void hailDamageAt(ServerLevel level, ServerPlayer player, Vec3 pos) {
        if (!player.isAlive()) return;
        emit(level, ICE_CRACK, pos.x, pos.y + 0.6D, pos.z, 14, 0.6D, 0.6D, 0.6D, 0.04D);
        List<LivingEntity> hit = damageArea(level, player, pos.add(0.0D, 1.0D, 0.0D), 5.0D, 3.0D, 5,
                ActiveSkillDamage.spell(player, 1.75D), 0.25D, 0.30D);
        for (LivingEntity e : hit) {
            applySlow(level, e, 80);
        }
    }

    /** 6. Blazing Barrage (Epic): 6 spinning fire circles -> 6 accelerating fireballs -> massive Fireblast. */
    public static void castBlazingBarrage(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.08F);

        String[] circleAnims = { "animation6", "animation7", "animation4", "animation5", "animation2", "animation3" };
        double[] circleY = { 2.4D, 2.4D, 2.4D, 2.4D, 3.5D, 3.5D };
        double[] sideOffsets = { -1.05D, 1.05D, -3.15D, 3.15D, -1.55D, 1.55D };
        double[] eyeYOffsets = { -0.35D, -0.35D, -0.35D, -0.35D, 0.65D, 0.65D };

        for (int i = 0; i < 6; i++) {
            final int idx = i;
            schedule(i * 3, () -> {
                if (!player.isAlive()) return;
                float yaw = player.getYRot();
                if (idx % 2 == 0) {
                    playSound(level, player.getX(), player.getY(), player.getZ(), "fire_circle", 0.72F, 0.9F + level.random.nextFloat() * 0.2F);
                }
                sendBbVfx(level, "magic_fire_circle.bbmodel", circleAnims[idx], player.position(),
                        circleY[idx], yaw, 1.0F, 1.4F, 1.0F, player.getId());

                schedule(4, () -> {
                    if (!player.isAlive()) return;
                    float syaw = player.getYRot();
                    Vec3 fwd = flatLook(player);
                    Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
                    Vec3 start = player.getEyePosition().add(right.scale(sideOffsets[idx])).add(0.0D, eyeYOffsets[idx], 0.0D);
                    String fbAnim = (idx % 2 == 0) ? "animation3" : "animation4";
                    playSound(level, start.x, start.y, start.z, "fire_ball", 0.65F, 0.95F + level.random.nextFloat() * 0.15F);
                    launchVisualProjectile(level, player, start, player.getLookAngle(), syaw,
                            0.35D, 1.22D, 30.0D, 1.05D,
                            "fireball.bbmodel", fbAnim, 1.0F, 0.0D,
                            true, false, false, true, impact -> {
                                playSound(level, impact.x, impact.y, impact.z, "fire_explode", 0.72F, 0.9F + level.random.nextFloat() * 0.2F);
                                spawnFireballExplosion(level, impact, syaw, 1.0F);
                                shake(level, impact, 16.0D, 0.55F, 0.14F);
                                List<LivingEntity> hit = damageArea(level, player, impact, 3.0D, 2.5D, 3,
                                        ActiveSkillDamage.spell(player, 0.90D), 0.15D, 0.12D);
                                float burnDmg = ActiveSkillDamage.spell(player, 0.22D);
                                for (LivingEntity e : hit) {
                                    applyBurn(level, player, e, burnDmg, 80);
                                }
                            });
                });
            });
        }

        // Giant Fireblast charge at t=25
        schedule(25, () -> {
            if (!player.isAlive()) return;
            Vec3 floor = SkillGrounding.playerFloor(level, player);
            sendBbVfx(level, "big_fireball_charge.bbmodel", "animation", floor, 0.0D, player.getYRot(), 1.0F, 2.85F, 1.0F, player.getId());
            playSound(level, floor.x, floor.y, floor.z, "fire_circle", 0.85F, 0.55F);
        });

        // Release Fireblast beam at t=55
        schedule(55, () -> {
            if (!player.isAlive()) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.SPEAR_ONEHAND_AUTO, 0.04F);
            float yaw = player.getYRot();
            Vec3 eye = player.getEyePosition().subtract(0.0D, 0.2D, 0.0D);
            playSound(level, eye.x, eye.y, eye.z, "fire_blast", 0.95F, 0.95F + level.random.nextFloat() * 0.1F);
            shake(level, eye, 22.0D, 1.25F, 0.24F);
            launchVisualProjectile(level, player, eye, player.getLookAngle(), yaw,
                    1.25D, 1.0D, 16.0D, 2.0D,
                    "", "", 1.0F, 0.0D,
                    false, false, true, true, impact -> {
                        spawnFireballExplosion(level, impact, yaw, 1.35F);
                        List<LivingEntity> hit = damageArea(level, player, impact, 4.5D, 3.0D, 7,
                                ActiveSkillDamage.spell(player, 1.95D), 0.35D, 0.30D);
                        float burnDmg = ActiveSkillDamage.spell(player, 0.28D);
                        for (LivingEntity e : hit) {
                            applyBurn(level, player, e, burnDmg, 100);
                        }
                    });
            schedule(12, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
        });
    }

    /** 7. Meteor of Doom (Legendary): Levitate + charge overhead -> launch falling meteor -> flaming cross crater. */
    public static void castMeteorOfDoom(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.10F);

        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 24, 1, false, false, false));
        schedule(25, () -> {
            if (player.isAlive()) {
                player.removeEffect(MobEffects.LEVITATION);
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 45, 0, false, false, false));
            }
        });

        String chargeKey = nextKey("meteor_charge");
        sendBbVfx(level, "meteor_of_doom.bbmodel", "charge_meteor", player.position(), 1.5D,
                player.getYRot(), 1.0F, 2.0F, 1.0F, player.getId(), true, chargeKey);
        playSound(level, player.getX(), player.getY(), player.getZ(), "meteor_creation", 1.0F, 0.95F + level.random.nextFloat() * 0.1F);

        schedule(40, () -> {
            if (!player.isAlive()) return;
            stopBbVfx(level, chargeKey, player.position());
            SkillPhaseAnimator.playPhase(player, token, Animations.THE_GUILLOTINE, 0.05F);
            schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

            float yaw = player.getYRot();
            Vec3 launchPos = player.getEyePosition().add(0.0D, 3.6D, 0.0D);
            Vec3 look = player.getLookAngle();
            // Angle downward slightly so it arcs cleanly into the ground target ahead
            Vec3 aimDir = new Vec3(look.x, Math.min(-0.28D, look.y - 0.18D), look.z).normalize();
            playSound(level, launchPos.x, launchPos.y, launchPos.z, "meteor_shoot", 0.85F, 0.95F + level.random.nextFloat() * 0.1F);

            launchVisualProjectile(level, player, launchPos, aimDir, yaw,
                    0.95D, 1.02D, 50.0D, 1.35D,
                    "meteor_of_doom.bbmodel", "meteor_impact", 1.0F, 0.0D,
                    true, false, false, false, impact -> {
                        Vec3 g = snapToFloor(level, player, impact.x, impact.y + 3.0D, impact.z, impact.y);
                        playSound(level, g.x, g.y, g.z, "meteor_explosion", 1.0F, 0.92F + level.random.nextFloat() * 0.12F);
                        playSound(level, g.x, g.y, g.z, "rupture_quick", 0.85F, 0.95F);
                        sendBbVfx(level, "meteor_of_doom_cross.bbmodel", "meteor_impact", g, 0.03D, 0.0F, 1.0F, 4.85F, 1.0F, -1);
                        emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, g.x, g.y + 0.25D, g.z, 28, 2.3D, 1.2D, 2.3D, 0.09D);
                        emit(level, ParticleTypes.SMALL_FLAME, g.x, g.y + 0.25D, g.z, 45, 2.3D, 1.2D, 2.3D, 0.09D);
                        shake(level, g, 34.0D, 2.25F, 0.42F);

                        // Staggered concentric fireball explosions matching MythicMobs Meteor_Of_Doom_EXPLOSION_BIT
                        spawnExplosionCluster(level, g, yaw, 3, 0.5D);
                        schedule(3, () -> spawnExplosionCluster(level, g, yaw, 7, 3.0D));
                        schedule(6, () -> spawnExplosionCluster(level, g, yaw, 12, 6.0D));

                        List<LivingEntity> hit = damageArea(level, player, g.add(0.0D, 1.5D, 0.0D), 10.0D, 4.5D, 12,
                                ActiveSkillDamage.spell(player, 2.85D), 0.55D, 0.50D);
                        float burnDmg = ActiveSkillDamage.spell(player, 0.32D);
                        for (LivingEntity e : hit) {
                            applyBurn(level, player, e, burnDmg, 100);
                        }
                        synchronized (BURN_ZONES) {
                            BURN_ZONES.add(new GroundBurnZone(level, player, g, burnDmg, 80));
                        }
                    });
        });
    }

    private static void spawnExplosionCluster(ServerLevel level, Vec3 center, float yaw, int count, double radius) {
        for (int i = 0; i < count; i++) {
            double a = level.random.nextDouble() * Math.PI * 2.0D;
            double r = level.random.nextDouble() * radius;
            Vec3 p = center.add(Math.cos(a) * r, 0.2D, Math.sin(a) * r);
            spawnFireballExplosion(level, p, yaw + level.random.nextFloat() * 360.0F, 1.0F);
        }
    }

    // ==================== EVENTS & TICK LOOP ====================

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Long until = MANA_BARRIER_UNTIL.get(player.getUUID());
        if (until == null) return;
        if (player.level().getGameTime() > until) {
            MANA_BARRIER_UNTIL.remove(player.getUUID());
            return;
        }
        event.setCanceled(true);
        MANA_BARRIER_UNTIL.remove(player.getUUID());

        // Deflect incoming projectile cleanly
        Entity direct = event.getSource().getDirectEntity();
        if (direct instanceof Projectile proj) {
            proj.setDeltaMovement(proj.getDeltaMovement().scale(-1.1D));
            proj.hurtMarked = true;
        }
        if (player.level() instanceof ServerLevel sl) {
            playSound(sl, player.getX(), player.getY() + 1.0D, player.getZ(), "mana_barrier_break",
                    0.85F, 0.9F + sl.random.nextFloat() * 0.2F);
            emit(sl, DUST_MANA_BREAK, player.getX(), player.getY() + 1.0D, player.getZ(), 32, 0.55D, 0.75D, 0.55D, 0.0D);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // 1. Mana Barrier orbitals (exact 9 counter-rotating dust streams around caster)
        if (!MANA_BARRIER_UNTIL.isEmpty()) {
            double t = event.getServer().getTickCount() * (Math.PI * 2.0D / 30.0D);
            for (Map.Entry<UUID, Long> entry : MANA_BARRIER_UNTIL.entrySet()) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
                if (player == null || !player.isAlive() || player.level().getGameTime() > entry.getValue()) {
                    MANA_BARRIER_UNTIL.remove(entry.getKey());
                    continue;
                }
                if (!(player.level() instanceof ServerLevel sl)) continue;
                double[] ys = { 1.0D, 1.3D, 0.7D };
                double[] dirs = { -1.0D, 1.0D, 1.0D };
                for (int ring = 0; ring < 3; ring++) {
                    double baseA = t * dirs[ring];
                    for (int k = 0; k < 3; k++) {
                        double a = baseA + k * (Math.PI * 2.0D / 3.0D);
                        emit(sl, DUST_MANA_BARRIER,
                                player.getX() + Math.cos(a) * 0.8D,
                                player.getY() + ys[ring],
                                player.getZ() + Math.sin(a) * 0.8D,
                                1, 0.02D, 0.02D, 0.02D, 0.0D);
                    }
                }
            }
        }

        // 2. Smooth anchor-tracked projectiles
        synchronized (PROJECTILES) {
            Iterator<ActiveProjectile> it = PROJECTILES.iterator();
            while (it.hasNext()) {
                if (it.next().step()) it.remove();
            }
        }

        // 3. Stun orbital crit rings
        synchronized (ORBITALS) {
            Iterator<OrbitalCrit> it = ORBITALS.iterator();
            while (it.hasNext()) {
                if (it.next().step()) it.remove();
            }
        }

        // 4. Burn DoTs
        synchronized (BURNS) {
            Iterator<BurnEffect> it = BURNS.iterator();
            while (it.hasNext()) {
                if (it.next().step()) it.remove();
            }
        }

        // 5. Cryo Prison freeze cages
        synchronized (FREEZE_CAGES) {
            Iterator<FreezeCage> it = FREEZE_CAGES.iterator();
            while (it.hasNext()) {
                if (it.next().step()) it.remove();
            }
        }

        // 6. Meteor burning ground zones
        synchronized (BURN_ZONES) {
            Iterator<GroundBurnZone> it = BURN_ZONES.iterator();
            while (it.hasNext()) {
                if (it.next().step()) it.remove();
            }
        }

        // 7. Scheduled tasks
        List<Runnable> ready = null;
        synchronized (TASKS) {
            Iterator<ScheduledTask> it = TASKS.iterator();
            while (it.hasNext()) {
                ScheduledTask st = it.next();
                st.ticksLeft--;
                if (st.ticksLeft <= 0) {
                    if (ready == null) ready = new ArrayList<>();
                    ready.add(st.action);
                    it.remove();
                }
            }
        }
        if (ready != null) {
            for (Runnable r : ready) {
                r.run();
            }
        }
    }
}
