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
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Rebuilt Awakened Mage (samus2002) — 9 separate TPS-aligned skills:
 * - Every cast aims horizontally straight ahead using player yaw (never downward TPS mouse pitch)
 * - ZERO ArmorStand entities for projectiles: client-side velocity integration in BbModelVfxClient
 *   gives 144Hz silky-smooth flight with zero teleporting or bounce-back
 * - Exact Blockbench/ModelEngine bone offsets verified against every .bbmodel file
 * - Sorcery Combo split cleanly into 3 standalone skills: Fireball, Glacial Spikes, Thunder Strike
 * - No Epic Fight circleSlamFracture blocks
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
    private static final DustColorTransitionOptions DUST_CAST_FIRE = dust(0xFFE066, 0xFF3300, 0.95F);
    private static final DustColorTransitionOptions DUST_CAST_HOLY = dust(0xFFF6C2, 0xFFB81C, 0.95F);
    private static final BlockParticleOption ICE_CRACK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState());

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<ActiveProjectile> PROJECTILES = new ArrayList<>();
    private static final List<OrbitalCrit> ORBITALS = new ArrayList<>();
    private static final List<BurnEffect> BURNS = new ArrayList<>();
    private static final List<FreezeCage> FREEZE_CAGES = new ArrayList<>();
    private static final List<GroundBurnZone> BURN_ZONES = new ArrayList<>();

    private static final Map<UUID, Long> MANA_BARRIER_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ROOTED_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> HOVER_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> AIMING_WAVE_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, String> AIMING_SKILL = new ConcurrentHashMap<>();
    private static long NEXT_KEY_ID = 1L;

    public static boolean isAimableSkill(String skillId) {
        return "am_fireball".equals(skillId)
                || "am_blazing_barrage".equals(skillId)
                || "ac_divine_revelation".equals(skillId)
                || "ac_cruciform_judgement".equals(skillId);
    }

    public static boolean setAimPose(ServerPlayer player, boolean aiming) {
        return setAimPose(player, aiming, "");
    }

    public static boolean setAimPose(ServerPlayer player, boolean aiming, String skillId) {
        UUID id = player.getUUID();
        if (aiming) {
            String sid = skillId == null ? "" : skillId;
            boolean isHoly = sid.startsWith("ac_");
            AIMING_WAVE_TICK.put(id, 0);
            AIMING_SKILL.put(id, sid);
            SkillPhaseAnimator.clear(id);
            yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch patch =
                    EpicFightCapabilities.getEntityPatch(player, yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch.class);
            if (patch != null && Animations.BIPED_WAVE_HAND_LOOP != null) {
                patch.playAnimationSynchronized(Animations.BIPED_WAVE_HAND_LOOP, 0.08F);
            }
            if (player.level() instanceof ServerLevel sl) {
                if (isHoly) {
                    sl.playSound(null, player.getX(), player.getY() + 1.0D, player.getZ(),
                            SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.70F, 1.25F);
                    sendPhoton(sl, "buff_holy", player.position(), player.getId());
                } else {
                    sl.playSound(null, player.getX(), player.getY() + 1.0D, player.getZ(),
                            SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.55F, 1.15F);
                    sendPhoton(sl, "buff_fire", player.position(), player.getId());
                }
            }
            return true;
        }
        AIMING_SKILL.remove(id);
        if (AIMING_WAVE_TICK.remove(id) != null) {
            yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch patch =
                    EpicFightCapabilities.getEntityPatch(player, yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch.class);
            if (patch != null && Animations.BIPED_WAVE_HAND_LOOP != null) {
                patch.stopPlaying(Animations.BIPED_WAVE_HAND_LOOP);
            }
            return true;
        }
        return false;
    }

    private static Vec3 aimVector(float yawDeg, float pitchDeg) {
        double yawRad = Math.toRadians(yawDeg);
        double pitchRad = Math.toRadians(pitchDeg);
        double cosPitch = Math.cos(pitchRad);
        return new Vec3(
                -Math.sin(yawRad) * cosPitch,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosPitch
        ).normalize();
    }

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
        final String effectKey;
        Vec3 pos;
        Vec3 vel;
        final double accelPerTick;
        final Vec3 startPos;
        final double maxDistSq;
        final double hitRadius;
        final boolean collideEntities;
        final boolean collideBlocks;
        final boolean trailFlame;
        final boolean trailIce;
        final boolean trailBlast;
        int lifeTicks;
        final Consumer<Vec3> onImpact;

        ActiveProjectile(ServerLevel level, ServerPlayer caster, String effectKey,
                         Vec3 startPos, Vec3 vel, double accelPerTick, double maxDist, double hitRadius,
                         boolean collideEntities, boolean collideBlocks,
                         boolean trailFlame, boolean trailIce, boolean trailBlast,
                         int maxTicks, Consumer<Vec3> onImpact) {
            this.level = level;
            this.caster = caster;
            this.effectKey = effectKey;
            this.startPos = startPos;
            this.pos = startPos;
            this.vel = vel;
            this.accelPerTick = accelPerTick;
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
                finish(this.pos, this.lifeTicks < 0);
                return true;
            }
            if (this.accelPerTick != 1.0D && this.vel.lengthSqr() < 2.25D) {
                this.vel = this.vel.scale(this.accelPerTick);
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
                    LivingEntity first = hits.stream()
                            .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(this.pos)))
                            .orElse(hits.get(0));
                    finish(first.position().add(0.0D, first.getBbHeight() * 0.5D, 0.0D), true);
                    return true;
                }
            }

            this.pos = next;
            if (this.effectKey != null && !this.effectKey.isEmpty()
                    && (this.accelPerTick != 1.0D || (this.lifeTicks & 1) == 0)) {
                float yaw = (float) Math.toDegrees(Math.atan2(-this.vel.x, this.vel.z));
                yesman.epicfight.network.server.SPUpdateBbModelVfx upd =
                        new yesman.epicfight.network.server.SPUpdateBbModelVfx(this.effectKey, this.pos.x, this.pos.y, this.pos.z, yaw);
                for (ServerPlayer viewer : this.level.players()) {
                    if (viewer.distanceToSqr(this.pos.x, this.pos.y, this.pos.z) <= SYNC_RADIUS_SQ) {
                        EpicFightNetworkManager.sendToPlayer(upd, viewer);
                    }
                }
            }
            // Projectile trails are rendered natively by Photon 2 (TailSpec) on the client.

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
                yesman.epicfight.world.skilltree.SkillTreeEvents.skipNextCrit(this.target.getUUID());
                this.target.hurt(this.caster.damageSources().indirectMagic(this.caster, this.caster), this.dmgPerSec);
                emit(this.level, ParticleTypes.SMALL_FLAME, this.target.getX(), this.target.getY() + 1.0D, this.target.getZ(),
                        8, 0.3D, 0.65D, 0.3D, 0.03D);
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
                    this.target.hurt(this.caster.damageSources().indirectMagic(this.caster, this.caster), this.shatterDamage);
                }
                this.level.playSound(null, this.target.getX(), this.target.getY(), this.target.getZ(),
                        SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.2F);
                emit(this.level, ICE_CRACK, this.target.getX(), this.target.getY() + 1.0D, this.target.getZ(),
                        16, 0.45D, 0.85D, 0.45D, 0.03D);
                emit(this.level, ParticleTypes.SNOWFLAKE, this.target.getX(), this.target.getY() + 1.0D, this.target.getZ(),
                        8, 0.45D, 0.85D, 0.45D, 0.03D);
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
        ROOTED_UNTIL.remove(uuid);
        HOVER_UNTIL.remove(uuid);
        AIMING_WAVE_TICK.remove(uuid);
        AIMING_SKILL.remove(uuid);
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
        // Replaced by Photon 2 VFX across all Awakened Mage skills (zero vanilla Minecraft particles).
    }

    private static void sendPhoton(ServerLevel level, String spec, Vec3 pos) {
        sendPhoton(level, spec, pos, -1);
    }

    private static void sendPhoton(ServerLevel level, String spec, Vec3 pos, int followEntityId) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                "ma_vfx/photon_" + spec, "photon",
                pos.x, pos.y, pos.z, 0.0D,
                0.0F, 1.0F, 0.2F, 1.0F, followEntityId
        ));
    }

    private static void sendPhotonAoe(ServerLevel level, String theme, Vec3 pos, float radius, float durationSec) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                "ma_vfx/photon_aoe_" + theme, "photon",
                pos.x, pos.y, pos.z, 0.0D,
                0.0F, radius, durationSec, 1.0F, -1
        ));
    }

    private static void playSound(ServerLevel level, double x, double y, double z, String name, float volume, float pitch) {
        ResourceLocation id = EpicFightMod.identifier("awakened_mage." + name);
        level.playSound(null, x, y, z, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, volume, pitch);
    }

    private static void broadcast(ServerLevel level, Vec3 pos, SPPlayBbModelVfx pkt) {
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId) {
        sendBbVfx(level, modelFile, anim, pos, yOffset, yaw, scale, durationSec, speed, followEntityId, true, "");
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId,
                                  boolean fadeBrightness, String key) {
        sendBbVfx(level, modelFile, anim, pos, yOffset, yaw, scale, durationSec, speed, followEntityId, fadeBrightness, key, "");
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId,
                                  boolean fadeBrightness, String key, String visibilitySelector) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                BASE + modelFile, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, speed, followEntityId, 0, 1, visibilitySelector, -1.0F, fadeBrightness, key
        ));
    }

    private static void sendCrossPackVfx(ServerLevel level, String fullPath, String anim, Vec3 pos, double yOffset,
                                         float yaw, float scale, float durationSec, float speed, int followEntityId,
                                         boolean fadeBrightness, String key, String visibilitySelector) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                fullPath, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, speed, followEntityId, 0, 1, visibilitySelector, -1.0F, fadeBrightness, key
        ));
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame, float durationSec,
                                     int followEntityId, String key) {
        sendFlipbook(level, prefix, frameCount, anim, pos, yOffset, yaw, scale, ticksPerFrame, durationSec, followEntityId, key, "");
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame, float durationSec,
                                     int followEntityId, String key, String visibilitySelector) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followEntityId, frameCount, ticksPerFrame, visibilitySelector, -1.0F, true, key
        ));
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

    /** Horizontal forward vector purely from player body/head yaw (TPS-safe: NEVER pitches into the dirt!). */
    private static Vec3 flatForward(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        return new Vec3(-Math.sin(rad), 0.0D, Math.cos(rad)).normalize();
    }

    private static Vec3 flatForward(ServerPlayer player) {
        return flatForward(player.getYRot());
    }

    /** Horizontal left vector matching BbModel.java's (180 - yaw) rotation convention (+X at yaw=0). */
    private static Vec3 flatLeft(Vec3 fwd) {
        return new Vec3(fwd.z, 0.0D, -fwd.x);
    }

    private static Vec3 snapToFloor(ServerLevel level, ServerPlayer player, double x, double startY, double z, double fallbackY) {
        BlockHitResult down = level.clip(new ClipContext(
                new Vec3(x, startY, z),
                new Vec3(x, startY - 24.0D, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (down.getType() == HitResult.Type.BLOCK) {
            return new Vec3(x, down.getLocation().y + 0.03D, z);
        }
        return SkillGrounding.floor(level, new Vec3(x, fallbackY, z));
    }

    /** Casts horizontally forward from player's chest and snaps the hit point to the ground (TPS-friendly!). */
    private static Vec3 forwardGroundPoint(ServerLevel level, ServerPlayer player, double dist) {
        Vec3 fwd = flatForward(player);
        Vec3 chest = new Vec3(player.getX(), player.getY() + 1.2D, player.getZ());
        Vec3 end = chest.add(fwd.scale(dist));
        BlockHitResult wall = level.clip(new ClipContext(chest, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 hit = wall.getType() == HitResult.Type.BLOCK ? wall.getLocation().subtract(fwd.scale(0.6D)) : end;
        return snapToFloor(level, player, hit.x, hit.y + 3.0D, hit.z, player.getY());
    }

    private static void spawnRing(ServerLevel level, Vec3 center, double radius, int points, int perPt, ParticleOptions p) {
        // Retired Photon flat rings in favor of bone-sliced 3D .bbmodel sigils & impact waves.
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
                SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.75F, 1.25F);
        int pulses = Math.max(1, durationTicks / 10);
        for (int i = 0; i < pulses; i++) {
            schedule(i * 10, () -> {
                if (target.isAlive() && !target.isRemoved()) {
                    emit(level, ICE_CRACK, target.getX(), target.getY() + 0.15D, target.getZ(), 7, 0.35D, 0.1D, 0.35D, 0.03D);
                }
            });
        }
    }

    private static void applyFreeze(ServerLevel level, ServerPlayer caster, LivingEntity target, float shatterDmg, int durationTicks) {
        target.clearFire();
        synchronized (BURNS) {
            BURNS.removeIf(b -> b.target.getUUID().equals(target.getUUID()));
        }
        SkillCrowdControl.applyFreeze(target, durationTicks);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.2F);
        emit(level, ICE_CRACK, target.getX(), target.getY() + 1.0D, target.getZ(), 14, 0.4D, 0.8D, 0.4D, 0.03D);
        emit(level, ParticleTypes.SNOWFLAKE, target.getX(), target.getY() + 1.0D, target.getZ(), 8, 0.4D, 0.8D, 0.4D, 0.03D);
        synchronized (FREEZE_CAGES) {
            if (FREEZE_CAGES.stream().anyMatch(c -> c.target.getUUID().equals(target.getUUID()))) return;
            String key = nextKey("freeze_cage");
            // cryo_prison_cage raw bounds Y[-0.09, +1.84] -> yOffset=0.0 seats it cleanly around target feet!
            sendBbVfx(level, "cryo_prison_cage.bbmodel", "crystal_the_enemy", target.position(), 0.0D,
                    target.getYRot(), 1.0F, durationTicks / 20.0F, 1.0F, target.getId(), true, key);
            FREEZE_CAGES.add(new FreezeCage(level, caster, target, key, shatterDmg, durationTicks));
        }
    }

    private static void spawnFireballExplosion(ServerLevel level, Vec3 pos, float yaw, float scale) {
        // Genuine 8-frame 3D fireball explosion flipbook (PhotonSkillVfx adds dynamic Point Light automatically!)
        sendFlipbook(level, "fireball_explosion", 8, "animation", pos, 0.0D, yaw, scale, 2, 0.90F, -1, "");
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
            if (target.hurt(caster.damageSources().indirectMagic(caster, caster), dmg)) {
                hit.add(target);
                count++;
                emit(level, ParticleTypes.CRIT, target.getX(), target.getY() + 1.1D, target.getZ(), 5, 0.25D, 0.25D, 0.25D, 0.08D);
                if (kbH != 0.0D || kbV != 0.0D) {
                    Vec3 dir = target.position().subtract(center);
                    Vec3 flat = new Vec3(dir.x, 0.0D, dir.z);
                    Vec3 n = flat.lengthSqr() > 1.0E-4D ? flat.normalize() : flatForward(caster);
                    target.setDeltaMovement(n.x * kbH, kbV, n.z * kbH);
                    target.hurtMarked = true;
                }
            }
        }
        return hit;
    }

    /** Launches a silky-smooth client-interpolated projectile (NO ArmorStand entity, ZERO jitter/bounce!). */
    private static void launchSmoothProjectile(ServerLevel level, ServerPlayer caster, Vec3 start, Vec3 velocityPerTick,
                                               double accelPerTick, float yaw,
                                               double maxDist, double hitRadius, int maxTicks,
                                               String modelFile, String anim, float scale,
                                               boolean trailFlame, boolean trailIce, boolean trailBlast,
                                               boolean collideEntities, Consumer<Vec3> onImpact) {
        String key = "";
        if (modelFile != null && !modelFile.isEmpty()) {
            key = nextKey("proj");
            float durSec = (maxTicks + 6) / 20.0F;
            broadcast(level, start, new SPPlayBbModelVfx(
                    BASE + modelFile, anim,
                    start.x, start.y, start.z, 0.0D,
                    yaw, scale, durSec, 1.0F,
                    -1, 0, 1, "", -1.0F, false, key,
                    (float) velocityPerTick.x, (float) velocityPerTick.y, (float) velocityPerTick.z,
                    (float) accelPerTick
            ));
        }
        synchronized (PROJECTILES) {
            PROJECTILES.add(new ActiveProjectile(
                    level, caster, key, start, velocityPerTick, accelPerTick,
                    maxDist, hitRadius, collideEntities, true,
                    trailFlame, trailIce, trailBlast, maxTicks, onImpact
            ));
        }
    }

    // ==================== 9 SEPARATE TPS-ALIGNED AWAKENED MAGE SKILLS ====================

    /** 1. Mana Barrier (Common): 1-hit shield + projectile deflection with 9 cyan/violet orbital rings. */
    public static void castManaBarrier(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_BARRIER, 0.06F);
        schedule(12, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        MANA_BARRIER_UNTIL.put(player.getUUID(), level.getGameTime() + 300L);
        level.playSound(null, player.getX(), player.getY() + 1.0D, player.getZ(),
                SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.85F, 1.35F);
        sendCrossPackVfx(level, "bbmodels/awakened_cleric/bell_of_absolution_vfx_shield.bbmodel", "divine_shield",
                player.position(), 0.0D, player.getYRot(), 0.95F, 15.0F, 1.0F, player.getId(),
                true, "am_barrier:" + player.getUUID(), "@tint:6EC8FF");
    }

    /** 2. Fireball (Common): Smooth horizontal fireball straight forward from player chest + Burn explosion. */
    public static void castFireball(ServerPlayer player, ServerLevel level) {
        castFireballInternal(player, level, player.getYRot(), flatForward(player.getYRot()));
    }

    /** 2b. Fireball (Aimed TPS): Fires straight along the player's crosshair direction (up/down/left/right). */
    public static void castFireballAimed(ServerPlayer player, ServerLevel level, float aimYaw, float aimPitch) {
        player.setYRot(aimYaw);
        player.setYBodyRot(aimYaw);
        castFireballInternal(player, level, aimYaw, aimVector(aimYaw, aimPitch));
    }

    private static void castFireballInternal(ServerPlayer player, ServerLevel level, float yaw, Vec3 dir) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_FIREBALL, 0.05F);
        schedule(12, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        Vec3 start = new Vec3(player.getX(), player.getY() + 1.35D, player.getZ()).add(dir.scale(1.0D));
        playSound(level, start.x, start.y, start.z, "fire_ball", 0.78F, 0.9F + level.random.nextFloat() * 0.2F);

        launchSmoothProjectile(level, player, start, dir.scale(1.05D), 1.0D, yaw,
                32.0D, 1.05D, 46,
                "fireball.bbmodel", "animation", 1.0F,
                false, false, false, true, impact -> {
                    playSound(level, impact.x, impact.y, impact.z, "fire_explode", 0.78F, 0.9F + level.random.nextFloat() * 0.2F);
                    spawnFireballExplosion(level, impact.add(0.0D, 0.25D, 0.0D), yaw, 0.85F);
                    shake(level, impact, 18.0D, 0.65F, 0.16F);
                    List<LivingEntity> hit = damageArea(level, player, impact, 3.0D, 2.5D, 5,
                            ActiveSkillDamage.spell(player, 1.15D), 0.18D, 0.16D);
                    float burnDmg = ActiveSkillDamage.spell(player, 0.22D);
                    for (LivingEntity e : hit) {
                        applyBurn(level, player, e, burnDmg, 80);
                    }
                });
    }

    /** 3. Glacial Spikes (Common): Fixed forward fan of 5 ice spikes matched to exact bone timing & angles. */
    public static void castGlacialSpikes(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_GLACIAL_SPIKES, 0.06F);
        schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        float yaw = player.getYRot();
        Vec3 fwd = flatForward(yaw);
        Vec3 left = flatLeft(fwd);
        Vec3 origin = new Vec3(player.getX(), player.getY() + 1.15D, player.getZ()).add(fwd.scale(0.6D));

        // followEntityId = -1 so turning/walking after cast never twists the spike fan!
        sendBbVfx(level, "glacial_spike.bbmodel", "animation", origin, 0.0D, yaw, 1.0F, 1.15F, 1.0F, -1);

        // Exact match to h_bone1..h_bone5: t=0, 2, 4, 6, 8 ticks, ry=-45, -22.5, 0, +22.5, +45 deg
        double[] leftAngles = { 45.0D, 22.5D, 0.0D, -22.5D, -45.0D };
        for (int i = 0; i < leftAngles.length; i++) {
            final double rad = Math.toRadians(leftAngles[i]);
            final int delay = i * 2;
            schedule(delay, () -> {
                if (!player.isAlive()) return;
                playSound(level, origin.x, origin.y, origin.z, "glacial_spikes_shoot",
                        0.72F, 0.9F + level.random.nextFloat() * 0.2F);
                Vec3 dir = fwd.scale(Math.cos(rad)).add(left.scale(Math.sin(rad))).normalize();
                Vec3 iceVel = dir.scale(1.15D);
                String iceKey = nextKey("ice");
                broadcast(level, origin, new SPPlayBbModelVfx(
                        "ma_vfx/photon_tail_glacial_spike", "photon",
                        origin.x, origin.y, origin.z, 0.0D,
                        yaw, 1.0F, 1.0F, 1.0F, -1,
                        0, 1, "", -1.0F, false, iceKey,
                        (float) iceVel.x, (float) iceVel.y, (float) iceVel.z, 1.0F
                ));
                synchronized (PROJECTILES) {
                    PROJECTILES.add(new ActiveProjectile(
                            level, player, iceKey, origin, iceVel, 1.0D,
                            9.0D, 0.85D, true, true,
                            false, false, false, 14, impact -> {
                                sendBbVfx(level, "cryo_prison.bbmodel", "animation", impact, -0.15D,
                                        yaw, 0.42F, 1.0F, 1.4F, -1, true, "", "@show_only:allef_ice_break");
                                List<LivingEntity> hit = damageArea(level, player, impact, 2.4D, 2.2D, 3,
                                        ActiveSkillDamage.spell(player, 0.85D), 0.12D, 0.08D);
                                for (LivingEntity e : hit) {
                                    applySlow(level, e, 60);
                                }
                            }
                    ));
                }
            });
        }
    }

    /** 4. Thunder Strike (Rare): Triple lightning pillar straight ahead (8 blocks) + crack + rubbles. */
    public static void castThunderStrike(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        // Custom snappy one-hand Zeus lightning call -> fierce point strike!
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_ZEUS_THUNDER_STRIKE, 0.06F);
        schedule(19, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        float yaw = player.getYRot();
        Vec3 casterPos = player.position();
        Vec3 casterFloor = SkillGrounding.playerFloor(level, player);
        Vec3 target = forwardGroundPoint(level, player, 8.0D);

        // Caster-side electric VFX: coiling thunder_teleport ring + 3D electric floor circle!
        sendFlipbook(level, "thunder_teleport", 10, "animation", casterPos, 0.0D, yaw, 0.92F, 1, 0.65F, player.getId(), "");
        sendFlipbook(level, "thunder_explosion", 10, "animation", casterFloor, 0.08D, yaw, 0.58F, 1, 0.65F, -1, "", "@show_only:allef_circle");
        emit(level, ParticleTypes.ELECTRIC_SPARK, casterPos.x, casterPos.y + 1.5D, casterPos.z, 16, 0.55D, 0.75D, 0.55D, 0.16D);
        emit(level, ParticleTypes.END_ROD, casterPos.x, casterPos.y + 2.2D, casterPos.z, 6, 0.35D, 0.45D, 0.35D, 0.03D);
        playSound(level, casterPos.x, casterPos.y, casterPos.z, "thunder_teleport", 0.78F, 1.15F);

        // Sync strike right on the fierce downward-point beat (t = 6 ticks / 0.30s!)
        schedule(4, () -> {
            if (!player.isAlive()) return;
            // Crackling lightning arc connecting caster to impact target!
            Vec3 from = player.position().add(0.0D, 1.45D, 0.0D);
            Vec3 to = target.add(0.0D, 0.6D, 0.0D);
            Vec3 delta = to.subtract(from);
            int steps = 14;
            for (int i = 1; i <= steps; i++) {
                double f = i / (double) steps;
                double jitX = (level.random.nextDouble() - 0.5D) * 0.45D;
                double jitY = (level.random.nextDouble() - 0.5D) * 0.45D;
                double jitZ = (level.random.nextDouble() - 0.5D) * 0.45D;
                Vec3 pt = from.add(delta.scale(f)).add(jitX, jitY, jitZ);
                emit(level, DUST_THUNDER_ARC, pt.x, pt.y, pt.z, 2, 0.04D, 0.04D, 0.04D, 0.0D);
                if (i % 2 == 0) {
                    emit(level, ParticleTypes.ELECTRIC_SPARK, pt.x, pt.y, pt.z, 2, 0.06D, 0.06D, 0.06D, 0.05D);
                }
            }
        });

        schedule(5, () -> {
            if (!player.isAlive()) return;
            sendFlipbook(level, "thunder_strike", 8, "animation2", target, 0.0D, yaw, 1.0F, 1, 0.9F, -1, "");
        });
        schedule(6, () -> {
            if (!player.isAlive()) return;
            sendFlipbook(level, "thunder_strike", 8, "animation4", target, 0.0D, yaw, 1.0F, 1, 0.9F, -1, "");
            playSound(level, target.x, target.y, target.z, "thunder_strike", 0.85F, 0.9F + level.random.nextFloat() * 0.2F);
        });
        schedule(7, () -> {
            if (!player.isAlive()) return;
            sendFlipbook(level, "thunder_strike", 8, "animation3", target, 0.0D, yaw, 1.0F, 1, 0.9F, -1, "");
            sendBbVfx(level, "vfx_earthquake_rupture_1.bbmodel", "skill2", target, 0.03D, yaw, 1.0F, 2.2F, 1.0F, -1);
            sendBbVfx(level, "vfx_rubbles.bbmodel", "skill", target, 0.0D, level.random.nextFloat() * 360.0F, 1.0F, 2.1F, 1.0F, -1);
            emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, target.x, target.y + 0.15D, target.z, 8, 1.0D, 0.15D, 1.0D, 0.06D);
            emit(level, DUST_THUNDER_ARC, target.x, target.y + 0.8D, target.z, 20, 1.4D, 1.3D, 1.4D, 0.0D);
            playSound(level, target.x, target.y, target.z, "rupture_quick", 0.65F, 0.95F + level.random.nextFloat() * 0.15F);
            shake(level, target, 24.0D, 1.35F, 0.24F);
            damageArea(level, player, target.add(0.0D, 1.0D, 0.0D), 4.8D, 3.5D, 7,
                    ActiveSkillDamage.spell(player, 1.65D), 0.30D, 0.35D);
        });
    }

    /**
     * 4b. Thunder Storm (Legendary — Zeus Tempest):
     *  - Phase 1 (t=0..28, 1.4s): Ascend skyward raising hand (BIPED_WAVE_HAND_LOOP) while lightning spirals inward,
     *    thunder_teleport coils around caster, storm rings expand on the ground, and distant warning arcs flicker.
     *  - Phase 2 (t=28): Command eruption with thunder_explosion shockwave + 18 randomized AoE Thunder Strikes (360°).
     *  - Phase 3 (t=98): Tri-bolt Judgment Finale + earthquake rupture + rubbles + LONG Stun (2.5s) + gentle landing.
     */
    public static void castThunderStorm(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        // Phase 1: Custom Zeus animation — coil -> skyward ascension with both arms high overhead -> slam -> hover command!
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_ZEUS_THUNDER_STORM, 0.08F);
        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 22, 4, false, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 165, 0, false, false, false));

        // Lock mid-air hover from t=22 until storm ends at t=98 (no camera zoom, zero bobbing!)
        schedule(22, () -> {
            if (!player.isAlive()) return;
            player.removeEffect(MobEffects.LEVITATION);
            player.setNoGravity(true);
            player.setDeltaMovement(0.0D, 0.0D, 0.0D);
            player.hurtMarked = true;
            HOVER_UNTIL.put(player.getUUID(), level.getGameTime() + 78L);
        });

        Vec3 castStart = player.position();
        Vec3 startFloor = snapToFloor(level, player, castStart.x, castStart.y + 1.5D, castStart.z, castStart.y);
        float castYaw = player.getYRot();

        // Deep divine charge-up audio + ambient storm buildup
        level.playSound(null, castStart.x, castStart.y, castStart.z,
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 0.65F);
        level.playSound(null, castStart.x, castStart.y, castStart.z,
                SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.90F, 0.55F);
        playSound(level, castStart.x, castStart.y, castStart.z, "thunder_teleport", 0.85F, 0.72F);
        level.playSound(null, castStart.x, castStart.y, castStart.z,
                SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 0.55F, 0.60F);

        // Single persistent 10-block 3D electric storm perimeter sigil on the ground (clean, zero overlap!)
        String stormSigilKey = nextKey("storm_sigil");
        sendCrossPackVfx(level, "bbmodels/awakened_cleric/divine_cathedral_vfx.bbmodel", "divine_sigil",
                startFloor, 0.04D, castYaw, 5.65F, 5.2F, 1.0F, -1,
                true, stormSigilKey, "@tint:55DDFF|@show_only:all_sigill");

        // Coiling native thunder_teleport electric rings around the ascending caster!
        sendFlipbook(level, "thunder_teleport", 10, "animation", castStart, 0.0D, castYaw, 1.25F, 2, 1.0F, player.getId(), "");
        schedule(12, () -> {
            if (!player.isAlive()) return;
            sendFlipbook(level, "thunder_teleport", 10, "animation", player.position(), 0.0D,
                    player.getYRot() + 90.0F, 1.45F, 2, 0.95F, player.getId(), "");
            playSound(level, player.getX(), player.getY(), player.getZ(), "thunder_teleport", 0.80F, 1.05F);
        });

        // Imploding storm energy rings + expanding floor warning zone (t = 0..24)
        for (int i = 0; i <= 6; i++) {
            final int step = i;
            schedule(i * 4, () -> {
                if (!player.isAlive()) return;
                double shrinkR = 8.5D - step * 1.15D;
                double warnR = 2.8D + step * 1.45D;
                Vec3 p = player.position();
                Vec3 g = snapToFloor(level, player, p.x, p.y + 1.5D, p.z, startFloor.y);
                // Shrinking upper halo pulled inward into caster's raised hand
                spawnRing(level, p.add(0.0D, 1.8D, 0.0D), shrinkR, 20, 2, DUST_THUNDER_ARC);
                // Expanding storm perimeter on the ground below
                spawnRing(level, g.add(0.0D, 0.14D, 0.0D), warnR, 26, 1, DUST_THUNDER_ARC);
                emit(level, ParticleTypes.ELECTRIC_SPARK, p.x, p.y + 1.4D, p.z, 10, 0.9D, 0.9D, 0.9D, 0.16D);
                emit(level, ParticleTypes.END_ROD, p.x, p.y + 2.0D, p.z, 6, 0.65D, 0.65D, 0.65D, 0.04D);
                shake(level, p, 24.0D, 0.22F + step * 0.08F, 0.14F);
            });
        }

        // Pre-strike warning crackles across the battlefield before the eruption (t = 14, 18, 22)
        for (int w : new int[]{14, 18, 22}) {
            schedule(w, () -> {
                if (!player.isAlive()) return;
                for (int k = 0; k < 2; k++) {
                    double ang = level.random.nextDouble() * Math.PI * 2.0D;
                    double dist = 3.0D + level.random.nextDouble() * 8.0D;
                    Vec3 wp = snapToFloor(level, player,
                            player.getX() + Math.cos(ang) * dist, player.getY() + 3.0D,
                            player.getZ() + Math.sin(ang) * dist, startFloor.y);
                    spawnRing(level, wp.add(0.0D, 0.12D, 0.0D), 1.8D, 14, 1, DUST_THUNDER_ARC);
                    emit(level, ParticleTypes.ELECTRIC_SPARK, wp.x, wp.y + 0.5D, wp.z, 8, 0.45D, 0.45D, 0.45D, 0.08D);
                }
            });
        }

        // Phase 2: RELEASE THE TEMPEST! (t = 28)
        schedule(28, () -> {
            if (!player.isAlive()) return;
            player.removeEffect(MobEffects.LEVITATION);
            // BIPED_ZEUS_THUNDER_STORM continues seamlessly into its explosive command slam at t=28!
            Vec3 p = player.position();
            Vec3 g = snapToFloor(level, player, p.x, p.y + 1.5D, p.z, startFloor.y);
            sendFlipbook(level, "thunder_explosion", 10, "animation", p.add(0.0D, 0.45D, 0.0D), 0.0D, player.getYRot(), 1.35F, 2, 1.05F, -1, "");
            playSound(level, p.x, p.y, p.z, "thunder_strike", 1.0F, 0.62F);
            level.playSound(null, p.x, p.y, p.z,
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.0F, 0.78F);
            spawnRing(level, g.add(0.0D, 0.16D, 0.0D), 5.5D, 32, 2, DUST_THUNDER_ARC);
            spawnRing(level, g.add(0.0D, 0.18D, 0.0D), 10.0D, 40, 1, DUST_THUNDER_ARC);
            shake(level, p, 36.0D, 1.65F, 0.32F);
        });

        // Wait: keep token active for Phase 2/3 by NOT calling stopToIdle before t=28! Fix cleanly below:
        // Swirling storm aura around caster during barrage (t = 30..94)
        for (int t = 30; t <= 94; t += 4) {
            final int tick = t;
            schedule(t, () -> {
                if (!player.isAlive()) return;
                double r = 2.2D + (((tick - 30) % 16) * 0.48D);
                Vec3 pFloor = snapToFloor(level, player, player.getX(), player.getY() + 1.5D, player.getZ(), startFloor.y);
                spawnRing(level, pFloor.add(0.0D, 0.12D, 0.0D), r, 16, 1, DUST_THUNDER_ARC);
                emit(level, ParticleTypes.END_ROD,
                        player.getX(), player.getY() + 1.2D, player.getZ(),
                        4, 1.8D, 0.8D, 1.8D, 0.03D);
            });
        }

        // 18 randomized thunder_strike AoE bolts all around the player (full 360°, r = 2.6..11.5m)
        String[] boltAnims = { "animation2", "animation3", "animation4" };
        int[] strikeTicks = { 30, 34, 38, 42, 46, 49, 53, 56, 60, 64, 67, 71, 75, 78, 82, 86, 90, 94 };
        for (int i = 0; i < strikeTicks.length; i++) {
            final int idx = i;
            schedule(strikeTicks[i], () -> {
                if (!player.isAlive()) return;
                double ang = level.random.nextDouble() * Math.PI * 2.0D;
                double dist = 2.6D + level.random.nextDouble() * 8.9D;
                double tx = player.getX() + Math.cos(ang) * dist;
                double tz = player.getZ() + Math.sin(ang) * dist;
                Vec3 target = snapToFloor(level, player, tx, player.getY() + 2.0D, tz, startFloor.y);
                float boltYaw = level.random.nextFloat() * 360.0F;
                float boltScale = 0.94F + level.random.nextFloat() * 0.38F;
                String anim = boltAnims[idx % boltAnims.length];

                // Dual-layered crisp bolt flash + ozone burst + subtle rumble
                sendFlipbook(level, "thunder_strike", 8, anim, target, 0.0D, boltYaw, boltScale, 1, 0.84F, -1, "");
                schedule(1, () -> sendFlipbook(level, "thunder_strike", 8,
                        boltAnims[(idx + 1) % boltAnims.length], target, 0.0D, boltYaw + 60.0F, boltScale * 0.95F, 1, 0.80F, -1, ""));

                emit(level, DUST_THUNDER_ARC, target.x, target.y + 1.0D, target.z, 14, 1.2D, 1.4D, 1.2D, 0.0D);
                emit(level, ParticleTypes.ELECTRIC_SPARK, target.x, target.y + 0.8D, target.z, 10, 0.9D, 0.9D, 0.9D, 0.14D);
                playSound(level, target.x, target.y, target.z, "thunder_strike",
                        0.58F, 0.80F + level.random.nextFloat() * 0.42F);
                shake(level, target, 20.0D, 0.65F, 0.14F);

                List<LivingEntity> hit = damageArea(level, player, target.add(0.0D, 1.0D, 0.0D), 3.8D, 3.2D, 7,
                        ActiveSkillDamage.spell(player, 1.05D), 0.22D, 0.24D);
                for (LivingEntity e : hit) {
                    SkillCrowdControl.applyStun(e, StunType.SHORT, 16);
                }
            });
        }

        // Phase 3 — Climax Judgment Finale at t=98: 3 massive synchronized storm pillars + rupture + LONG stun (2.5s)!
        schedule(98, () -> {
            if (!player.isAlive()) return;
            stopBbVfx(level, stormSigilKey, startFloor);
            // Release mid-air hover -> gentle descent via SLOW_FALLING after the final judgment strikes!
            HOVER_UNTIL.remove(player.getUUID());
            player.setNoGravity(false);
            player.fallDistance = 0.0F;
            Vec3 finCenter = snapToFloor(level, player, player.getX(), player.getY() + 1.5D, player.getZ(), startFloor.y);
            double baseAng = level.random.nextDouble() * Math.PI * 2.0D;
            level.playSound(null, finCenter.x, finCenter.y, finCenter.z,
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.0F, 0.72F);
            playSound(level, finCenter.x, finCenter.y, finCenter.z, "rupture_quick", 0.82F, 0.85F);
            shake(level, finCenter, 36.0D, 1.95F, 0.36F);

            for (int k = 0; k < 3; k++) {
                double a = baseAng + k * (Math.PI * 2.0D / 3.0D);
                double fx = finCenter.x + Math.cos(a) * 4.5D;
                double fz = finCenter.z + Math.sin(a) * 4.5D;
                Vec3 fPos = snapToFloor(level, player, fx, finCenter.y + 3.5D, fz, finCenter.y);
                float fYaw = (float) Math.toDegrees(a);
                sendFlipbook(level, "thunder_strike", 8, "animation2", fPos, 0.0D, fYaw, 1.42F, 1, 1.08F, -1, "");
                sendFlipbook(level, "thunder_strike", 8, "animation4", fPos, 0.0D, fYaw + 45.0F, 1.35F, 1, 1.02F, -1, "");
                sendBbVfx(level, "vfx_earthquake_rupture_1.bbmodel", "skill2", fPos, 0.03D, fYaw, 1.18F, 2.2F, 1.0F, -1);
                sendBbVfx(level, "vfx_rubbles.bbmodel", "skill", fPos, 0.0D, level.random.nextFloat() * 360.0F, 1.12F, 2.0F, 1.0F, -1);
                emit(level, DUST_THUNDER_ARC, fPos.x, fPos.y + 1.1D, fPos.z, 22, 1.6D, 1.5D, 1.6D, 0.0D);
                playSound(level, fPos.x, fPos.y, fPos.z, "thunder_strike", 0.78F, 0.75F + k * 0.12F);
            }

            List<LivingEntity> stunned = damageArea(level, player, finCenter.add(0.0D, 1.0D, 0.0D), 9.5D, 4.0D, 12,
                    ActiveSkillDamage.spell(player, 1.85D), 0.45D, 0.42D);
            for (LivingEntity e : stunned) {
                SkillCrowdControl.applyStun(e, StunType.LONG, 50);
            }
        });

        schedule(108, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

        // 5. Teleport Strike (Rare): Horizontal blink forward + thunder explosion + EF StunType.LONG (2s).
    public static void castTeleportStrike(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_BLINK_STRIKE, 0.04F);
        float yaw = player.getYRot();
        Vec3 fwd = flatForward(yaw);
        Vec3 start = player.position();

        sendFlipbook(level, "thunder_teleport", 10, "animation", start, 0.0D, yaw, 1.0F, 1, 0.75F, -1, "");
        playSound(level, start.x, start.y, start.z, "thunder_teleport", 0.95F, 0.9F + level.random.nextFloat() * 0.2F);

        schedule(4, () -> {
            if (!player.isAlive()) return;
            Vec3 chest = new Vec3(player.getX(), player.getY() + 1.0D, player.getZ());
            Vec3 desired = chest.add(fwd.scale(6.5D));
            BlockHitResult clip = level.clip(new ClipContext(chest, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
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
            sendFlipbook(level, "thunder_explosion", 10, "animation", arrival.add(0.0D, 0.55D, 0.0D), 0.0D, yaw, 0.9F, 2, 1.0F, -1, "");
            playSound(level, arrival.x, arrival.y, arrival.z, "thunder_strike", 0.80F, 0.65F + level.random.nextFloat() * 0.15F);
            emit(level, DUST_THUNDER_ARC, arrival.x, arrival.y + 0.9D, arrival.z, 26, 2.2D, 1.0D, 2.2D, 0.0D);
            shake(level, arrival, 22.0D, 1.25F, 0.22F);

            List<LivingEntity> hit = damageArea(level, player, arrival.add(0.0D, 1.0D, 0.0D), 5.0D, 3.0D, 7,
                    ActiveSkillDamage.spell(player, 1.50D), 0.25D, 0.20D);
            for (LivingEntity target : hit) {
                SkillCrowdControl.applyStun(target, StunType.LONG, 40);
                synchronized (ORBITALS) {
                    ORBITALS.add(new OrbitalCrit(level, target, 40));
                }
            }
            SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION);
        });
    }

    /** 6. Cryo Prison (Rare): Ground ice prison straight ahead (8.5 blocks) + encasing cages + shatter. */
    public static void castCryoPrison(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_CRYO_PRISON, 0.06F);
        schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        float yaw = player.getYRot();
        Vec3 target = forwardGroundPoint(level, player, 8.5D);
        sendBbVfx(level, "cryo_prison.bbmodel", "animation", target, 0.0D, yaw, 1.0F, 5.55F, 1.0F, -1);
        playSound(level, target.x, target.y, target.z, "ice_charge", 1.0F, 0.75F);

        schedule(24, () -> {
            if (!player.isAlive()) return;
            playSound(level, target.x, target.y, target.z, "ice_spike_creation", 0.85F, 0.75F);
            emit(level, ParticleTypes.SNOWFLAKE, target.x, target.y + 1.5D, target.z, 45, 3.5D, 2.0D, 3.5D, 0.06D);
            shake(level, target, 24.0D, 1.15F, 0.22F);
            List<LivingEntity> hit = damageArea(level, player, target.add(0.0D, 1.2D, 0.0D), 6.5D, 4.0D, 15,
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

    /** 7. Hailpiercer (Epic): Frost inhale at player floor (already extends 0..7.7m ahead) + 3 ice spike waves. */
    public static void castHailpiercer(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_HAILPIERCER, 0.08F);

        float yaw = player.getYRot();
        Vec3 fwd = flatForward(yaw);
        Vec3 left = flatLeft(fwd);
        Vec3 baseFloor = SkillGrounding.playerFloor(level, player);

        // hailpiercer_inhale_breath already stretches Z_FWD[0..+7.73] from origin!
        sendBbVfx(level, "hailpiercer_inhale_breath.bbmodel", "animation", baseFloor, 0.05D, yaw, 1.0F, 1.45F, 1.0F, -1);
        playSound(level, baseFloor.x, baseFloor.y, baseFloor.z, "ice_charge", 1.0F, 0.95F + level.random.nextFloat() * 0.15F);

        // 5 inhale pull pulses pulling enemies in front toward caster
        for (int i = 0; i < 5; i++) {
            schedule(i * 5, () -> {
                if (!player.isAlive()) return;
                Vec3 origin = baseFloor.add(fwd.scale(5.5D));
                AABB box = new AABB(origin.x - 5.5D, origin.y - 2.0D, origin.z - 5.5D,
                        origin.x + 5.5D, origin.y + 3.5D, origin.z + 5.5D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                        t -> t != player && t.isAlive() && !t.getTags().contains(VFX_TAG))) {
                    Vec3 pull = baseFloor.add(fwd.scale(1.8D)).subtract(e.position());
                    Vec3 flat = new Vec3(pull.x, 0.0D, pull.z);
                    if (flat.lengthSqr() > 0.25D) {
                        Vec3 n = flat.normalize().scale(0.45D);
                        e.setDeltaMovement(e.getDeltaMovement().add(n.x, 0.05D, n.z));
                        e.hurtMarked = true;
                    }
                }
            });
        }

        // hailpiercer.bbmodel already extends Z_FWD[-0.3..+9.27], so spawn right at baseFloor!
        schedule(30, () -> {
            if (!player.isAlive()) return;
            // BIPED_MAGE_HAILPIERCER already snaps forward with a twin-palm shockwave thrust at t=30!
            playSound(level, baseFloor.x, baseFloor.y, baseFloor.z, "ice_spike_creation", 0.85F, 0.95F);
            sendBbVfx(level, "hailpiercer.bbmodel", "ice_spike_o", baseFloor, 0.05D, yaw, 1.0F, 2.15F, 1.0F, -1);
            shake(level, baseFloor, 20.0D, 0.9F, 0.18F);

            schedule(2, () -> hailDamageAt(level, player, baseFloor.add(fwd.scale(3.0D))));
            schedule(7, () -> hailDamageAt(level, player, baseFloor.add(fwd.scale(7.5D))));
            schedule(12, () -> hailDamageAt(level, player, baseFloor.add(fwd.scale(12.0D))));

            schedule(5, () -> {
                Vec3 p1 = baseFloor.add(fwd.scale(2.5D)).add(left.scale(1.0D));
                playSound(level, p1.x, p1.y, p1.z, "ice_spike_creation", 0.85F, 1.05F);
                sendBbVfx(level, "hailpiercer.bbmodel", "ice_spike", p1, 0.05D, yaw, 1.0F, 2.15F, 1.0F, -1);
            });
            schedule(10, () -> {
                Vec3 p2 = baseFloor.add(fwd.scale(4.5D));
                playSound(level, p2.x, p2.y, p2.z, "ice_spike_creation", 0.85F, 1.1F);
                sendBbVfx(level, "hailpiercer.bbmodel", "ice_spike2", p2, 0.05D, yaw, 1.0F, 2.15F, 1.0F, -1);
            });
            schedule(31, () -> playSound(level, baseFloor.x, baseFloor.y, baseFloor.z, "ice_break", 0.75F, 1.0F));
            schedule(16, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
        });
    }

    private static void hailDamageAt(ServerLevel level, ServerPlayer player, Vec3 pos) {
        if (!player.isAlive()) return;
        emit(level, ICE_CRACK, pos.x, pos.y + 0.6D, pos.z, 14, 0.6D, 0.6D, 0.6D, 0.04D);
        List<LivingEntity> hit = damageArea(level, player, pos.add(0.0D, 1.0D, 0.0D), 4.5D, 3.0D, 5,
                ActiveSkillDamage.spell(player, 1.75D), 0.25D, 0.30D);
        for (LivingEntity e : hit) {
            applySlow(level, e, 80);
        }
    }

    /** 8. Blazing Barrage (Epic): 6 spinning magic fire circles -> 6 smooth fireballs from exact centers -> Fireblast. */
    public static void castBlazingBarrage(ServerPlayer player, ServerLevel level) {
        castBlazingBarrageInternal(player, level, player.getYRot(), flatForward(player.getYRot()));
    }

    /** 8b. Blazing Barrage (Aimed TPS): Fires all 6 fireballs + final Fireblast along exact crosshair direction. */
    public static void castBlazingBarrageAimed(ServerPlayer player, ServerLevel level, float aimYaw, float aimPitch) {
        player.setYRot(aimYaw);
        player.setYBodyRot(aimYaw);
        castBlazingBarrageInternal(player, level, aimYaw, aimVector(aimYaw, aimPitch));
    }

    private static void castBlazingBarrageInternal(ServerPlayer player, ServerLevel level, float castYaw, Vec3 aimDir) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_MAGE_BLAZING_BARRAGE, 0.08F);

        // Root caster firmly in place until Blazing Barrage finishes (t=67 ticks): no MOVEMENT_SLOWDOWN so FOV never zooms!
        int rootTicks = 67;
        ROOTED_UNTIL.put(player.getUUID(), level.getGameTime() + rootTicks);
        player.addEffect(new MobEffectInstance(MobEffects.JUMP, rootTicks, 128, false, false, false));
        player.setDeltaMovement(0.0D, Math.min(0.0D, player.getDeltaMovement().y), 0.0D);
        player.hurtMarked = true;

        Vec3 castFwd = flatForward(castYaw);
        Vec3 castLeft = flatLeft(castFwd);
        Vec3 castOrigin = player.position();

        // Exact player-local (left +X, up +Y, fwd +Z) extracted directly from magic_fire_circle.bbmodel!
        String[] circleAnims = { "animation6", "animation7", "animation4", "animation5", "animation2", "animation3" };
        double[] circleBaseY = { 2.4D, 2.4D, 2.4D, 2.4D, 3.5D, 3.5D };
        double[] cLeft = {  1.12D, -1.12D,  3.01D, -3.01D,  1.68D, -1.68D };
        double[] cUp   = {  0.00D,  0.00D, -0.24D, -0.24D, -0.03D, -0.03D };
        double[] cFwd  = {  0.00D,  0.00D,  0.95D,  0.95D,  0.32D,  0.32D };

        for (int i = 0; i < 6; i++) {
            final int idx = i;
            schedule(i * 3, () -> {
                if (!player.isAlive()) return;
                if (idx % 2 == 0) {
                    playSound(level, castOrigin.x, castOrigin.y, castOrigin.z, "fire_circle", 0.72F, 0.9F + level.random.nextFloat() * 0.2F);
                }
                sendBbVfx(level, "magic_fire_circle.bbmodel", circleAnims[idx], castOrigin,
                        circleBaseY[idx], castYaw, 1.0F, 1.4F, 1.0F, -1);

                schedule(4, () -> {
                    if (!player.isAlive()) return;
                    // Launch straight from the exact glowing center of its own circle along aimDir!
                    Vec3 start = castOrigin
                            .add(castLeft.scale(cLeft[idx]))
                            .add(0.0D, circleBaseY[idx] + cUp[idx], 0.0D)
                            .add(castFwd.scale(cFwd[idx]));
                    String fbAnim = (idx % 2 == 0) ? "animation3" : "animation4";
                    playSound(level, start.x, start.y, start.z, "fire_ball", 0.65F, 0.95F + level.random.nextFloat() * 0.15F);
                    launchSmoothProjectile(level, player, start, aimDir.scale(0.32D), 1.22D, castYaw,
                            32.0D, 1.05D, 50,
                            "fireball.bbmodel", fbAnim, 1.0F,
                            false, false, false, true, impact -> {
                                playSound(level, impact.x, impact.y, impact.z, "fire_explode", 0.72F, 0.9F + level.random.nextFloat() * 0.2F);
                                spawnFireballExplosion(level, impact.add(0.0D, 0.2D, 0.0D), castYaw, 0.85F);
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

        // Giant Fireblast charge at t=25 (anchored strictly to castOrigin!)
        schedule(25, () -> {
            if (!player.isAlive()) return;
            Vec3 floor = snapToFloor(level, player, castOrigin.x, castOrigin.y + 1.5D, castOrigin.z, castOrigin.y);
            sendBbVfx(level, "big_fireball_charge.bbmodel", "animation", floor, 0.0D, castYaw, 1.0F, 2.8F, 1.0F, -1);
            playSound(level, floor.x, floor.y, floor.z, "fire_circle", 0.85F, 0.55F);
        });

        // Fireblast beam damage & flames synced at t=55 right on the double-palm thrust beat!
        schedule(55, () -> {
            if (!player.isAlive()) return;
            Vec3 start = new Vec3(castOrigin.x, castOrigin.y + 1.35D, castOrigin.z).add(aimDir.scale(1.5D));
            playSound(level, start.x, start.y, start.z, "fire_blast", 0.95F, 0.95F + level.random.nextFloat() * 0.1F);
            shake(level, start, 22.0D, 1.25F, 0.24F);
            String beamKey = nextKey("fblast");
            Vec3 beamVel = aimDir.scale(1.25D);
            broadcast(level, start, new SPPlayBbModelVfx(
                    "ma_vfx/photon_tail_fireblast_beam", "photon",
                    start.x, start.y, start.z, 0.0D,
                    castYaw, 1.0F, 1.4F, 1.0F, -1,
                    0, 1, "", -1.0F, false, beamKey,
                    (float) beamVel.x, (float) beamVel.y, (float) beamVel.z, 1.0F
            ));
            synchronized (PROJECTILES) {
                PROJECTILES.add(new ActiveProjectile(
                        level, player, beamKey, start, beamVel, 1.0D,
                        18.0D, 2.0D, true, true,
                        false, false, false, 22, impact -> {
                            spawnFireballExplosion(level, impact.add(0.0D, 0.25D, 0.0D), castYaw, 1.25F);
                            List<LivingEntity> hit = damageArea(level, player, impact, 4.5D, 3.0D, 7,
                                    ActiveSkillDamage.spell(player, 1.95D), 0.35D, 0.30D);
                            float burnDmg = ActiveSkillDamage.spell(player, 0.28D);
                            for (LivingEntity e : hit) {
                                applyBurn(level, player, e, burnDmg, 100);
                            }
                        }
                ));
            }
            schedule(12, () -> {
                ROOTED_UNTIL.remove(player.getUUID());
                SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION);
            });
        });
    }

    /** 9. Meteor of Doom (Legendary): Levitate + charge overhead -> smooth falling meteor straight onto forward ground target. */
    public static void castMeteorOfDoom(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        // Custom Atlas-hold -> explosive two-hand hurl animation locked frame-for-frame to launch at t=40 & impact at t=54!
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_METEOR_OF_DOOM, 0.10F);

        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 24, 1, false, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 90, 0, false, false, false));
        schedule(25, () -> {
            if (player.isAlive()) {
                player.removeEffect(MobEffects.LEVITATION);
                player.setNoGravity(true);
                player.setDeltaMovement(0.0D, 0.0D, 0.0D);
                player.hurtMarked = true;
                HOVER_UNTIL.put(player.getUUID(), level.getGameTime() + 25L);
            }
        });

        String chargeKey = nextKey("meteor_charge");
        String meteorCastSigilKey = nextKey("meteor_cast_sigil");
        Vec3 casterFloor = snapToFloor(level, player, player.getX(), player.getY() + 1.5D, player.getZ(), player.getY());
        sendBbVfx(level, "meteor_of_doom.bbmodel", "charge_meteor", player.position(), 0.2D,
                player.getYRot(), 1.0F, 2.05F, 1.0F, player.getId(), true, chargeKey);
        sendCrossPackVfx(level, "bbmodels/awakened_cleric/divine_cathedral_vfx.bbmodel", "divine_sigil",
                casterFloor, 0.04D, player.getYRot(), 2.25F, 2.05F, 1.0F, -1,
                true, meteorCastSigilKey, "@tint:FF5511|@show_only:all_sigill");
        playSound(level, player.getX(), player.getY(), player.getZ(), "meteor_creation", 1.0F, 0.95F + level.random.nextFloat() * 0.1F);

        schedule(40, () -> {
            if (!player.isAlive()) return;
            stopBbVfx(level, chargeKey, player.position());
            stopBbVfx(level, meteorCastSigilKey, casterFloor);
            // BIPED_METEOR_OF_DOOM automatically hits its explosive two-hand hurl right at t=40 (2.00s)!
            schedule(10, () -> {
                HOVER_UNTIL.remove(player.getUUID());
                player.setNoGravity(false);
                player.fallDistance = 0.0F;
            });
            schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

            // meteor_of_doom.bbmodel under Conv B extends Y[-2.65,+5.28] -> offset launchPos up cleanly!
            float yaw = player.getYRot();
            Vec3 fwd = flatForward(yaw);
            Vec3 targetGround = forwardGroundPoint(level, player, 10.5D);
            // Single 10-block 3D fiery impact sigil on the target ground!
            sendCrossPackVfx(level, "bbmodels/awakened_cleric/divine_cathedral_vfx.bbmodel", "divine_sigil",
                    targetGround, 0.04D, yaw, 5.65F, 2.8F, 1.0F, -1,
                    true, nextKey("meteor_impact_sigil"), "@tint:FF5511|@show_only:all_sigill");
            Vec3 launchPos = new Vec3(player.getX(), player.getY() + 7.5D, player.getZ()).add(fwd.scale(1.0D));
            int flightTicks = 14;
            Vec3 vel = targetGround.subtract(launchPos).scale(1.0D / flightTicks);
            playSound(level, launchPos.x, launchPos.y, launchPos.z, "meteor_shoot", 0.85F, 0.95F + level.random.nextFloat() * 0.1F);

            // Smooth client-velocity falling meteor -> zero teleporting or bounce-back!
            launchSmoothProjectile(level, player, launchPos, vel, 1.0D, yaw,
                    40.0D, 1.25D, flightTicks,
                    "meteor_of_doom.bbmodel", "meteor_impact", 0.95F,
                    true, false, false, false, impact -> {
                        Vec3 g = targetGround;
                        playSound(level, g.x, g.y, g.z, "meteor_explosion", 1.0F, 0.92F + level.random.nextFloat() * 0.12F);
                        playSound(level, g.x, g.y, g.z, "rupture_quick", 0.85F, 0.95F);
                        sendBbVfx(level, "meteor_of_doom_cross.bbmodel", "meteor_impact", g, 0.04D, yaw, 1.0F, 4.85F, 1.0F, -1);
                        emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, g.x, g.y + 0.25D, g.z, 28, 2.3D, 1.2D, 2.3D, 0.09D);
                        emit(level, ParticleTypes.SMALL_FLAME, g.x, g.y + 0.25D, g.z, 45, 2.3D, 1.2D, 2.3D, 0.09D);
                        shake(level, g, 34.0D, 2.25F, 0.42F);

                        spawnExplosionCluster(level, g, yaw, 2, 0.8D);
                        schedule(3, () -> spawnExplosionCluster(level, g, yaw, 3, 3.2D));
                        schedule(6, () -> spawnExplosionCluster(level, g, yaw, 4, 6.2D));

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
            Vec3 p = center.add(Math.cos(a) * r, 0.35D, Math.sin(a) * r);
            spawnFireballExplosion(level, p, yaw + level.random.nextFloat() * 360.0F, 0.85F);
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

        Entity direct = event.getSource().getDirectEntity();
        if (direct instanceof Projectile proj) {
            proj.setDeltaMovement(proj.getDeltaMovement().scale(-1.1D));
            proj.hurtMarked = true;
        }
        if (player.level() instanceof ServerLevel sl) {
            stopBbVfx(sl, "am_barrier:" + player.getUUID(), player.position());
            playSound(sl, player.getX(), player.getY() + 1.0D, player.getZ(), "mana_barrier_break",
                    0.85F, 0.9F + sl.random.nextFloat() * 0.2F);
            sendBbVfx(sl, "cryo_prison.bbmodel", "animation", player.position(), 0.0D, player.getYRot(),
                    0.55F, 1.15F, 1.3F, -1, true, "", "@tint:6EC8FF|@show_only:allef_ice_break");
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // 0. Render swirling fire casting VFX on player while holding to aim Fireball / Blazing Barrage.
        if (!AIMING_WAVE_TICK.isEmpty()) {
            int tick = event.getServer().getTickCount();
            for (UUID uid : new ArrayList<>(AIMING_WAVE_TICK.keySet())) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(uid);
                if (player == null || !player.isAlive()) {
                    AIMING_WAVE_TICK.remove(uid);
                    AIMING_SKILL.remove(uid);
                    continue;
                }
                if (tick % 2 == 0 && player.level() instanceof ServerLevel sl) {
                    String sid = AIMING_SKILL.getOrDefault(uid, "");
                    boolean isHoly = sid.startsWith("ac_");
                    boolean big = "am_blazing_barrage".equals(sid) || "ac_cruciform_judgement".equals(sid);
                    DustColorTransitionOptions dustOpt = isHoly ? DUST_CAST_HOLY : DUST_CAST_FIRE;
                    double radius = big ? 1.25D : 0.90D;
                    double baseAngle = tick * 0.35D;
                    int strands = big ? 3 : 2;
                    // Subtle buff aura fires only on aim start (no repetitive loop bursts).
                }
            }
        }

        // 0b. Keep casters rooted firmly during channeled spells (e.g. Blazing Barrage).
        if (!ROOTED_UNTIL.isEmpty()) {
            for (Map.Entry<UUID, Long> entry : ROOTED_UNTIL.entrySet()) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
                if (player == null || !player.isAlive() || player.level().getGameTime() > entry.getValue()) {
                    ROOTED_UNTIL.remove(entry.getKey());
                    continue;
                }
                Vec3 dm = player.getDeltaMovement();
                if (Math.abs(dm.x) > 1.0E-4D || Math.abs(dm.z) > 1.0E-4D || dm.y > 0.0D) {
                    player.setDeltaMovement(0.0D, Math.min(0.0D, dm.y), 0.0D);
                    player.hurtMarked = true;
                }
            }
        }

        // 0c. Keep Zeus-casting Thunder Storm players hovering smoothly mid-air until the storm finishes.
        if (!HOVER_UNTIL.isEmpty()) {
            for (Map.Entry<UUID, Long> entry : HOVER_UNTIL.entrySet()) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
                if (player == null || !player.isAlive() || player.level().getGameTime() > entry.getValue()) {
                    if (player != null) {
                        player.setNoGravity(false);
                        player.fallDistance = 0.0F;
                    }
                    HOVER_UNTIL.remove(entry.getKey());
                    continue;
                }
                player.setNoGravity(true);
                player.fallDistance = 0.0F;
                Vec3 dm = player.getDeltaMovement();
                if (dm.lengthSqr() > 1.0E-5D) {
                    player.setDeltaMovement(0.0D, 0.0D, 0.0D);
                    player.hurtMarked = true;
                }
            }
        }

        // 1. Mana Barrier orbitals (exact 9 counter-rotating dust streams)
        if (!MANA_BARRIER_UNTIL.isEmpty()) {
            double t = event.getServer().getTickCount() * (Math.PI * 2.0D / 30.0D);
            for (Map.Entry<UUID, Long> entry : MANA_BARRIER_UNTIL.entrySet()) {
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
                if (player == null || !player.isAlive() || player.level().getGameTime() > entry.getValue()) {
                    MANA_BARRIER_UNTIL.remove(entry.getKey());
                    continue;
                }
                // Mana Barrier aura fires only on cast activation (no repetitive tick-loop bursts).
            }
        }

        // 2. Smooth projectile hitboxes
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
