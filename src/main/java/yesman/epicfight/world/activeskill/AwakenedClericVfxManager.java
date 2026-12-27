package yesman.epicfight.world.activeskill;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;
import yesman.epicfight.api.utils.LevelUtil;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.entity.BellCollisionEntity;
import yesman.epicfight.registry.entries.EpicFightEntityTypes;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.network.server.SPStopBbModelVfx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Exact 1:1 port of all 7 Awakened Cleric MythicMobs skills:
 * - Native .bbmodel bone-hierarchy keyframe animations (emissive fullbright)
 * - Exact YAML timings, delays, radii, ring expansions, cross polygons, smoke & dust colors
 * - Epic Fight ground fractures + debris + camera shake on key impacts
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class AwakenedClericVfxManager {
    private static final String BASE = "bbmodels/awakened_cleric/";

    private static final DustColorTransitionOptions DUST_REVELATION = dust(0xFFFDEA, 0xFFFB93, 1.15F);
    private static final DustColorTransitionOptions DUST_HEAL = dust(0xFFF9C3, 0xAEFF2B, 1.05F);
    private static final DustColorTransitionOptions DUST_RING_GOLD = dust(0xFFFFFF, 0xFFF046, 1.20F);
    private static final DustColorTransitionOptions DUST_RING_CYAN = dust(0xFFFFFF, 0xB9F6FF, 1.20F);
    private static final DustColorTransitionOptions DUST_SLOW_BLUE = dust(0xC0EBFF, 0x456AFF, 1.25F);
    private static final DustColorTransitionOptions DUST_SHIELD_GOLD = dust(0xFFF9C3, 0xFFC62B, 1.15F);
    private static final DustColorTransitionOptions DUST_BEAM_INNER = dust(0xFFFFFF, 0xFFF8A6, 1.20F);
    private static final DustColorTransitionOptions DUST_BEAM_OUTER = dust(0xFFFFAB, 0xFFD446, 1.25F);
    private static final DustColorTransitionOptions DUST_CATHEDRAL_A = dust(0xFFFFFF, 0xFFE44A, 1.30F);
    private static final DustColorTransitionOptions DUST_CATHEDRAL_B = dust(0xFFFFFF, 0xFFED87, 1.30F);

    private static final double[] BELL_RING_RADII = { 3, 4, 5, 6, 7, 8, 8.5, 9, 9.4, 9.7, 9.9, 10, 10.1 };
    private static final int[] BELL_RING_DELAYS = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 15, 18 };
    private static final double BELL_HEIGHT_OFFSET = 0.35D;
    private static final long BELL_RING_COOLDOWN_TICKS = 10L;

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<OrbitalCrit> ORBITALS = new ArrayList<>();
    private static final Map<UUID, Long> INVINCIBLE_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, BellState> ACTIVE_BELLS = new ConcurrentHashMap<>();
    private static final Map<UUID, BenedictionOrb> ACTIVE_BENEDICTION_ORBS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ACTIVE_CATHEDRALS = new ConcurrentHashMap<>();
    private static final String BELL_TAG = "epicfight_bell_of_absolution";

    private AwakenedClericVfxManager() {}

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

    private static final class OrbitalCrit {
        final ServerLevel level;
        final LivingEntity target;
        int ticksLeft;
        int tick = 0;

        OrbitalCrit(ServerLevel level, LivingEntity target, int durationTicks) {
            this.level = level;
            this.target = target;
            this.ticksLeft = durationTicks;
        }

        boolean step() {
            if (!this.target.isAlive() || this.target.isRemoved() || this.ticksLeft <= 0) return true;
            this.tick++;
            this.ticksLeft--;
            double angle = (this.tick % 22) * (Math.PI * 2.0D / 22.0D);
            emit(this.level, ParticleTypes.CRIT,
                    this.target.getX() + Math.cos(angle) * 0.5D,
                    this.target.getY() + 2.3D,
                    this.target.getZ() + Math.sin(angle) * 0.5D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            return false;
        }
    }

    private static final class BenedictionOrb {
        final UUID id;
        final UUID casterId;
        final ServerLevel level;
        final Vec3 position;
        final String effectKey;
        final long expiresAt;
        final float healAmount;

        BenedictionOrb(UUID id, UUID casterId, ServerLevel level, Vec3 position, String effectKey, long expiresAt,
                       float healAmount) {
            this.id = id;
            this.casterId = casterId;
            this.level = level;
            this.position = position;
            this.effectKey = effectKey;
            this.expiresAt = expiresAt;
            this.healAmount = healAmount;
        }
    }

    private enum BellPhase { SPAWNING, IDLE, ACTIVATED, FINISHED }

    private static final class BellState {
        final ServerPlayer caster;
        final ServerLevel level;
        final Interaction hitbox;
        final ArmorStand visualAnchor;
        final BellCollisionEntity collisionBody;
        final Vec3 center;
        final float yaw;
        final String effectKey;
        final long expiresAt;
        BellPhase phase;
        long lastActionTimestamp = -1L;
        long lastFallbackSwingTick = Long.MIN_VALUE;
        long suppressPollUntil = Long.MIN_VALUE;
        long lastRingTick = -100L;
        long hitSequence;
        int hitCount;

        BellState(ServerPlayer caster, ServerLevel level, Interaction hitbox, ArmorStand visualAnchor,
                  BellCollisionEntity collisionBody, Vec3 center, float yaw, String effectKey, long expiresAt) {
            this.caster = caster;
            this.level = level;
            this.hitbox = hitbox;
            this.visualAnchor = visualAnchor;
            this.collisionBody = collisionBody;
            this.center = center;
            this.yaw = yaw;
            this.effectKey = effectKey;
            this.expiresAt = expiresAt;
            this.phase = BellPhase.SPAWNING;
        }
    }

    /** Replaced by Photon 2 VFX across all Awakened Cleric skills (zero vanilla Minecraft particles). */
    private static void emit(ServerLevel level, ParticleOptions particle, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
    }

    private static void sendPhoton(ServerLevel level, String spec, Vec3 pos) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                "ma_vfx/photon_" + spec, "photon",
                pos.x, pos.y, pos.z, 0.0D,
                0.0F, 1.0F, 0.2F, 1.0F, -1
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 64.0D * 64.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendPhotonAoe(ServerLevel level, String theme, Vec3 pos, float radius, float durationSec) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                "ma_vfx/photon_aoe_" + theme, "photon",
                pos.x, pos.y, pos.z, 0.0D,
                0.0F, radius, durationSec, 1.0F, -1
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 64.0D * 64.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset, float yaw, float scale, float durationSec, float speed, int followEntityId) {
        sendBbVfx(level, modelFile, anim, pos, yOffset, yaw, scale, durationSec, speed, followEntityId, "");
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset, float yaw,
                                  float scale, float durationSec, float speed, int followEntityId, String effectKey) {
        sendBbVfx(level, modelFile, anim, pos, yOffset, yaw, scale, durationSec, speed, followEntityId,
                effectKey, "", -1.0F);
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset, float yaw,
                                  float scale, float durationSec, float speed, int followEntityId, String effectKey,
                                  String visibilitySelector, float visibilityAfterSec) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(BASE + modelFile, anim, pos.x, pos.y, pos.z, yOffset, yaw, scale,
                durationSec, speed, followEntityId, 0, 1, visibilitySelector, visibilityAfterSec, false, effectKey);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 64.0D * 64.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendBbVfxProjectile(ServerLevel level, String modelFile, String anim, Vec3 pos,
                                            float yaw, float scale, float durationSec, float speed,
                                            String effectKey, Vec3 velPerTick) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + modelFile, anim, pos.x, pos.y, pos.z, 0.0D, yaw, scale,
                durationSec, speed, -1, 0, 1, "", -1.0F, true, effectKey,
                (float) velPerTick.x, (float) velPerTick.y, (float) velPerTick.z, 1.0F
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 80.0D * 80.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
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

    private static void stopBbVfx(ServerLevel level, String effectKey, Vec3 pos) {
        if (effectKey == null || effectKey.isEmpty()) return;
        SPStopBbModelVfx pkt = new SPStopBbModelVfx(effectKey);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 64.0D * 64.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    /** True single-instance ModelEngine `remapmodel` flipbook: ONE continuous bone animation + texture frame swap + brightness fade. */
    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos, double yOffset,
                                     float yaw, float scale, int ticksPerFrame, float durationSec,
                                     String hideBone, float hideBoneAfterSec, boolean fadeBrightness, int followEntityId) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, yOffset, yaw, scale, durationSec, 1.0F, followEntityId,
                frameCount, ticksPerFrame, hideBone, hideBoneAfterSec, fadeBrightness
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 64.0D * 64.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    public static void schedule(int delayTicks, Runnable action) {
        if (delayTicks <= 0) {
            action.run();
            return;
        }
        synchronized (TASKS) {
            TASKS.add(new ScheduledTask(delayTicks, action));
        }
    }

    public static void playSound(ServerLevel level, double x, double y, double z, String name, float volume, float pitch) {
        ResourceLocation id = EpicFightMod.identifier("awakened_cleric." + name);
        level.playSound(null, x, y, z, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, volume, pitch);
    }

    private static void fracture(ServerLevel level, ServerPlayer player, Vec3 pos, double radius) {
        // Disabled per user request: no Epic Fight ground fracture blocks on imported pack skills.
    }

    private static void shake(ServerLevel level, Vec3 pos, double range, float intensity, float durationSec) {
        SPCameraShake.broadcast(level, pos, range, intensity, durationSec);
    }

    private static Vec3 flatLook(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0D, look.z);
        return flat.lengthSqr() > 1.0E-4D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static ArmorStand spawnVfxAnchor(ServerLevel level, Vec3 pos) {
        return spawnVfxAnchor(level, pos, 0.0F);
    }

    private static ArmorStand spawnVfxAnchor(ServerLevel level, Vec3 pos, float yaw) {
        ArmorStand anchor = EntityType.ARMOR_STAND.create(level);
        if (anchor == null) return null;
        anchor.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
        anchor.yRotO = yaw;
        anchor.setYBodyRot(yaw);
        anchor.yBodyRotO = yaw;
        anchor.setInvisible(true);
        anchor.setInvulnerable(true);
        anchor.setNoGravity(true);
        anchor.setSilent(true);
        anchor.addTag("epicfight_vfx_anchor");
        level.addFreshEntity(anchor);
        return anchor;
    }

    private static void spawnRing(ServerLevel level, Vec3 center, double radius, int points, ParticleOptions particle) {
        // Retired Photon flat rings in favor of bone-sliced 3D .bbmodel sigils & impact waves.
    }

    private static void spawnExpandingRing(ServerLevel level, Vec3 center, ParticleOptions particle) {
        // Retired Photon flat rings in favor of bone-sliced 3D .bbmodel impact waves.
    }

    /** Bell has no idle floor ring per design; expanding 3D wave plays on each Bell strike. */
    private static void spawnBellAoeBoundary(ServerLevel level, Vec3 center) {
    }

    /** Compact two-colour impact: short sparks instead of the old 13-wave dust storm. */
    private static void spawnBellStrikeFx(ServerLevel level, Vec3 center) {
        for (int i = 0; i < 16; i++) {
            double angle = (i / 16.0D) * Math.PI * 2.0D;
            Vec3 dir = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            for (int step = 0; step < 2; step++) {
                Vec3 p = center.add(dir.scale(0.45D + step * 0.55D)).add(0.0D, 0.55D + step * 0.08D, 0.0D);
                emit(level, DUST_RING_GOLD, p.x, p.y, p.z, 1, 0.025D, 0.035D, 0.025D, 0.02D);
                emit(level, DUST_RING_CYAN, p.x, p.y + 0.04D, p.z, 1, 0.025D, 0.035D, 0.025D, 0.02D);
            }
        }
        emit(level, ParticleTypes.END_ROD, center.x, center.y + 0.7D, center.z, 8,
                0.28D, 0.35D, 0.28D, 0.035D);
    }

    private static void spawnSquareCrossPolygon(ServerLevel level, Vec3 center, double scale, double yawDeg, ParticleOptions particle) {
        double rad = Math.toRadians(yawDeg);
        double[][] corners = new double[4][2];
        for (int i = 0; i < 4; i++) {
            double a = rad + i * Math.PI * 0.5D;
            corners[i][0] = center.x + Math.cos(a) * scale;
            corners[i][1] = center.z + Math.sin(a) * scale;
        }
        for (int i = 0; i < 4; i++) {
            double x0 = corners[i][0], z0 = corners[i][1];
            double x1 = corners[(i + 2) % 4][0], z1 = corners[(i + 2) % 4][1];
            int steps = 28;
            for (int s = 0; s <= steps; s++) {
                double f = s / (double) steps;
                emit(level, particle, x0 + (x1 - x0) * f, center.y + 0.1D, z0 + (z1 - z0) * f, 1, 0, 0, 0, 0);
            }
        }
    }

    private static void emitCathedralPillar(ServerLevel level, Vec3 center) {
        emit(level, ParticleTypes.END_ROD, center.x, center.y + 1.0D, center.z, 34, 0.45D, 5.5D, 0.45D, 0.06D);
        emit(level, DUST_CATHEDRAL_A, center.x, center.y + 0.25D, center.z, 28, 0.9D, 0.2D, 0.9D, 0.02D);
        spawnRing(level, center.add(0.0D, 0.1D, 0.0D), 2.5D, 40, DUST_CATHEDRAL_B);
    }

    private static void emitCathedralStream(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 0.1D) return;
        Vec3 dir = delta.scale(1.0D / length);
        Vec3 side = new Vec3(-dir.z, 0.0D, dir.x);
        for (int i = 0; i <= 12; i++) {
            double f = i / 12.0D;
            double zig = Math.sin(f * Math.PI * 4.0D) * 0.18D;
            Vec3 p = from.add(delta.scale(f)).add(side.scale(zig));
            emit(level, DUST_CATHEDRAL_B, p.x, p.y + 0.4D, p.z, 2, 0.06D, 0.06D, 0.06D, 0.01D);
        }
    }

    private static void spawnSlowBlueTrail(ServerLevel level, LivingEntity target, int durationTicks) {
        for (int t = 0; t < durationTicks; t += 5) {
            schedule(t, () -> {
                if (target.isAlive()) {
                    emit(level, DUST_SLOW_BLUE, target.getX(), target.getY() + 0.1D, target.getZ(), 8, 0.4D, 0.1D, 0.4D, 0.01D);
                }
            });
        }
    }

    private static void healAllies(ServerLevel level, Vec3 center, double radius, float healAmount, ParticleOptions burst) {
        AABB box = new AABB(center.x - radius, center.y - 2.5D, center.z - radius, center.x + radius, center.y + 3.5D, center.z + radius);
        for (ServerPlayer ally : level.getEntitiesOfClass(ServerPlayer.class, box, LivingEntity::isAlive)) {
            ally.heal(healAmount);
            level.playSound(null, ally.getX(), ally.getY(), ally.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.65F, 1.2F);
            emit(level, burst, ally.getX(), ally.getY() + 0.7D, ally.getZ(), 28, 0.4D, 0.7D, 0.4D, 0.0D);
        }
    }

    private static void damageEnemies(ServerLevel level, ServerPlayer caster, Vec3 center, double radius, double vRadius, float dmg, double kbUp, int stunSlowTicks, boolean blueSlowFx) {
        AABB box = new AABB(center.x - radius, center.y - vRadius, center.z - radius, center.x + radius, center.y + vRadius, center.z + radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !(e instanceof ArmorStand)
                        && !e.getTags().contains("epicfight_vfx_anchor")
                        && !e.getTags().contains(BELL_TAG))) {
            target.hurt(caster.damageSources().indirectMagic(caster, caster), dmg);
            playSound(level, target.getX(), target.getY(), target.getZ(), "hit_impact_thud", 0.75F, 0.85F);
            if (stunSlowTicks > 0) {
                if (blueSlowFx) {
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stunSlowTicks, 1, false, false));
                    spawnSlowBlueTrail(level, target, stunSlowTicks);
                } else {
                    LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
                    if (ep != null) {
                        ep.applyStun(StunType.LONG, stunSlowTicks / 20.0F);
                    }
                    synchronized (ORBITALS) {
                        ORBITALS.add(new OrbitalCrit(level, target, stunSlowTicks));
                    }
                }
            }
            if (kbUp != 0.0D) {
                target.push(0.0D, kbUp, 0.0D);
                target.hurtMarked = true;
            }
        }
    }

    /** Bell-only AOE: damages hostile mobs, never the caster or nearby players. */
    private static void damageBellEnemies(ServerLevel level, ServerPlayer caster, Vec3 center) {
        double radius = 10.0D;
        double vRadius = 3.5D;
        AABB box = new AABB(center.x - radius, center.y - vRadius, center.z - radius,
                center.x + radius, center.y + vRadius, center.z + radius);
        float damage = ActiveSkillDamage.spell(caster, 0.45D);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && !(e instanceof Player) && e.isAlive()
                        && !(e instanceof ArmorStand)
                        && !e.getTags().contains("epicfight_vfx_anchor")
                        && !e.getTags().contains(BELL_TAG))) {
            if (!target.hurt(caster.damageSources().indirectMagic(caster, caster), damage)) continue;
            playSound(level, target.getX(), target.getY(), target.getZ(), "hit_impact_thud", 0.65F, 0.9F);
            emit(level, DUST_RING_GOLD, target.getX(), target.getY() + 1.0D, target.getZ(),
                    2, 0.16D, 0.28D, 0.16D, 0.02D);
            emit(level, DUST_RING_CYAN, target.getX(), target.getY() + 1.0D, target.getZ(),
                    2, 0.16D, 0.28D, 0.16D, 0.02D);
            LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
            if (patch != null) patch.applyStun(StunType.SHORT, 1.25F);
            target.push(0.0D, 0.10D, 0.0D);
            target.hurtMarked = true;
        }
    }

    private static void damageWaveTargets(ServerLevel level, ServerPlayer caster, Vec3 center, double radius,
                                          double vRadius, float dmg, Map<UUID, Long> hitCooldown) {
        long now = level.getGameTime();
        AABB box = new AABB(center.x - radius, center.y - vRadius, center.z - radius,
                center.x + radius, center.y + vRadius, center.z + radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !(e instanceof ArmorStand)
                        && !e.getTags().contains("epicfight_vfx_anchor")
                        && !e.getTags().contains(BELL_TAG))) {
            Long nextHit = hitCooldown.get(target.getUUID());
            if (nextHit != null && now < nextHit) continue;
            hitCooldown.put(target.getUUID(), now + 10L);
            if (!target.hurt(caster.damageSources().indirectMagic(caster, caster), dmg)) continue;
            playSound(level, target.getX(), target.getY(), target.getZ(), "hit_impact_thud", 0.75F, 0.85F);
            LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
            if (ep != null) ep.applyStun(StunType.LONG, 2.0F);
            synchronized (ORBITALS) {
                ORBITALS.add(new OrbitalCrit(level, target, 40));
            }
            target.push(0.0D, 0.12D, 0.0D);
            target.hurtMarked = true;
        }
    }

    // ==================== 7 AWAKENED CLERIC SKILLS (1:1 YAML TIMING & PARTICLES) ====================

    /** 1. Sacred Combo: ST1 (swing_left) -> ST2 (swing_right) -> ST3 (lunge + bash) -> ST4 (smash + rupture + smoke + heal) */
    public static void castSacredCombo(ServerPlayer player, ServerLevel level) {
        // ST1 (0t)
        schedule(0, () -> {
            if (!player.isAlive()) return;
            float yaw = player.getYRot();
            Vec3 pos = SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(0.2D)).add(0, 1.4D, 0);
            playSound(level, player.getX(), player.getY(), player.getZ(), "mace_swing", 0.8F, 1.0F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "swing_left", pos, 0.0D, yaw, 1.0F, 1, 0.65F, "ef_mace_swing", 0.50F, true, -1);
            emit(level, DUST_REVELATION, pos.x + flatLook(player).x * 1.4D, pos.y, pos.z + flatLook(player).z * 1.4D, 16, 0.8D, 0.4D, 0.8D, 0.02D);
            shake(level, pos, 10.0D, 0.35F, 0.10F);
            damageEnemies(level, player, SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(1.6D)).add(0, 1, 0), 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.65D, 0.25D), 0.08D, 0, false);
        });
        // ST2 (7t)
        schedule(7, () -> {
            if (!player.isAlive()) return;
            float yaw = player.getYRot();
            Vec3 pos = SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(0.2D)).add(0, 1.4D, 0);
            playSound(level, player.getX(), player.getY(), player.getZ(), "mace_swing", 0.8F, 1.08F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "swing_right", pos, 0.0D, yaw, 1.0F, 1, 0.65F, "ef_mace_swing", 0.50F, true, -1);
            emit(level, DUST_REVELATION, pos.x + flatLook(player).x * 1.4D, pos.y, pos.z + flatLook(player).z * 1.4D, 16, 0.8D, 0.4D, 0.8D, 0.02D);
            shake(level, pos, 10.0D, 0.45F, 0.10F);
            damageEnemies(level, player, SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(1.6D)).add(0, 1, 0), 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.75D, 0.30D), 0.08D, 0, false);
        });
        // ST3 (14t lunge + 17t bash)
        schedule(14, () -> {
            if (!player.isAlive()) return;
            Vec3 fwd = flatLook(player);
            player.setDeltaMovement(fwd.x * 0.45D, -0.03D, fwd.z * 0.45D);
            player.hurtMarked = true;
            playSound(level, player.getX(), player.getY(), player.getZ(), "move1", 0.7F, 1.0F);
        });
        schedule(17, () -> {
            if (!player.isAlive()) return;
            Vec3 fwd = flatLook(player);
            Vec3 pos = SkillGrounding.playerFloor(level, player).add(fwd.scale(2.2D)).add(0, 1.1D, 0);
            playSound(level, pos.x, pos.y, pos.z, "bash", 0.85F, 1.0F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "holy_bash", pos, 0.0D, player.getYRot(), 1.0F, 1, 0.85F, "ef_mace_swing", 0.0F, true, -1);
            emit(level, DUST_RING_GOLD, pos.x, pos.y + 0.1D, pos.z, 22, 1.0D, 0.3D, 1.0D, 0.02D);
            shake(level, pos, 12.0D, 0.65F, 0.14F);
            damageEnemies(level, player, pos, 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.85D, 0.35D), 0.12D, 0, false);
        });
        // ST4 (24t smash + 26t smoke + rupture + 27t rupture_quick sound)
        schedule(24, () -> {
            if (!player.isAlive()) return;
            Vec3 pos = SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(1.5D));
            playSound(level, pos.x, pos.y, pos.z, "holy_impact", 0.9F, 0.65F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "holy_ground_smash", pos, 0.0D, player.getYRot(), 1.0F, 2, 1.15F, "ef_mace_swing", 0.0F, true, -1);
            sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion", pos, 0.05D, player.getYRot(),
                    1.35F, 1.15F, 1.0F, -1, "", "@show_only:all_ef_circle_impact", -1.0F);
            emit(level, DUST_RING_GOLD, pos.x, pos.y + 0.2D, pos.z, 36, 1.5D, 0.3D, 1.5D, 0.04D);
            damageEnemies(level, player, pos.add(0, 1, 0), 4.0D, 2.5D, ActiveSkillDamage.hybrid(player, 1.00D, 0.50D), 0.25D, 0, false);
            healAllies(level, pos, 4.0D, ActiveSkillDamage.heal(player, 0.15D), DUST_HEAL);
            schedule(2, () -> {
                fracture(level, player, pos, 2.4D);
                shake(level, pos, 18.0D, 1.35F, 0.25F);
                emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x, pos.y + 0.1D, pos.z, 10, 1.0D, 0.1D, 1.0D, 0.07D);
            });
            schedule(3, () -> playSound(level, pos.x, pos.y, pos.z, "rupture_quick", 0.7F, 1.0F));
        });
    }

    /** 2. Divine Revelation: smooth 144Hz client-velocity holy wave — full 21-block range, zero teleporting! */
    public static void castDivineRevelation(ServerPlayer player, ServerLevel level) {
        Vec3 dir = flatLook(player);
        launchDivineRevelation(player, level, dir, player.getYRot(), false);
    }

    public static void castDivineRevelationAimed(ServerPlayer player, ServerLevel level, float aimYaw, float aimPitch) {
        Vec3 dir = aimVector(aimYaw, aimPitch);
        launchDivineRevelation(player, level, dir, aimYaw, true);
    }

    private static void launchDivineRevelation(ServerPlayer player, ServerLevel level, Vec3 dir, float yaw, boolean aimed) {
        Vec3 floorStart = SkillGrounding.playerFloor(level, player);
        Vec3 spawnStart = (aimed ? player.getEyePosition().add(0.0D, -0.35D, 0.0D) : floorStart.add(0.0D, 0.22D, 0.0D))
                .add(dir.scale(0.85D));
        String coreKey = "divine_revelation_core:" + player.getUUID() + ":" + level.getGameTime();
        String waveKey = "divine_revelation_wave:" + player.getUUID() + ":" + level.getGameTime();
        playSound(level, floorStart.x, floorStart.y, floorStart.z, "holy_impact", 0.85F, 1.0F);
        playSound(level, floorStart.x, floorStart.y, floorStart.z, "mace_swing", 0.75F, 1.10F);
        sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "divine_sigil", floorStart, 0.04D, yaw,
                1.15F, 1.10F, 1.0F, -1, "", "@show_only:all_sigill", -1.0F);
        sendBbVfx(level, "divine_revelation_vfx.bbmodel", "on", floorStart, 0.0D, yaw, 1.0F, 1.25F, 1.0F, player.getId(), coreKey);

        final int waveSteps = 38;
        final double stepDist = 0.56D; // 38 * 0.56 = 21.3 blocks full range!
        Vec3 vel = dir.scale(stepDist);
        sendBbVfxProjectile(level, "sacred_combo_vfx_5.bbmodel", "holy_wave", spawnStart,
                yaw, 1.08F, (waveSteps + 6) / 20.0F, 0.55F, waveKey, vel);
        shake(level, floorStart, 16.0D, 0.90F, 0.20F);

        Map<UUID, Long> hitCooldown = new ConcurrentHashMap<>();
        for (int i = 1; i <= waveSteps; i++) {
            final int step = i;
            schedule(i, () -> {
                if (!player.isAlive()) return;
                Vec3 p = spawnStart.add(dir.scale(step * stepDist));
                emit(level, DUST_REVELATION, p.x, p.y, p.z, 4, 0.45D, 0.15D, 0.45D, 0.01D);
                emit(level, ParticleTypes.END_ROD, p.x, p.y + 0.18D, p.z, 2, 0.35D, 0.12D, 0.35D, 0.02D);
                damageWaveTargets(level, player, p.add(0, 0.65D, 0), 3.0D, 2.3D,
                        ActiveSkillDamage.spell(player, 0.90D), hitCooldown);
                healAllies(level, p.add(0, 0.65D, 0), 3.0D, ActiveSkillDamage.heal(player, 0.10D), DUST_HEAL);
            });
        }
        schedule(waveSteps + 2, () -> stopBbVfx(level, waveKey, spawnStart.add(dir.scale(waveSteps * stepDist))));
    }

    /** 3. Orbs of Benediction: divine_revelation_vfx at self + 5 orbs scattered within r=9 healing allies in r=4 */
    public static void castOrbsOfBenediction(ServerPlayer player, ServerLevel level) {
        clearBenedictionOrbs(player.getUUID());
        Vec3 c = SkillGrounding.playerFloor(level, player);
        sendBbVfx(level, "divine_revelation_vfx.bbmodel", "on", c, 0.05D, player.getYRot(), 1.0F, 1.4F, 1.0F, -1);
        shake(level, c, 10.0D, 0.35F, 0.15F);
        for (int r = 0; r < 3; r++) {
            schedule(r * 2, () -> playSound(level, c.x, c.y, c.z, "orbs", 0.85F, 0.85F));
        }
        for (int i = 0; i < 5; i++) {
            double ang = (i * Math.PI * 2.0D / 5.0D) + level.random.nextDouble() * 0.4D;
            double dist = 2.8D + level.random.nextDouble() * 4.5D;
            Vec3 orbPos = c.add(Math.cos(ang) * dist, 0.2D, Math.sin(ang) * dist);
            String effectKey = "orbs_of_benediction:" + player.getUUID() + ":" + i + ":" + level.getGameTime();
            sendBbVfx(level, "orbs_of_benediction_vfx.bbmodel", "loop", orbPos, 0.0D, player.getYRot(),
                    1.0F, 8.0F, 1.0F, -1, effectKey);
            UUID orbId = UUID.randomUUID();
            ACTIVE_BENEDICTION_ORBS.put(orbId, new BenedictionOrb(orbId, player.getUUID(), level, orbPos,
                    effectKey, level.getGameTime() + 160L, ActiveSkillDamage.heal(player, 0.18D)));
        }
    }

    private static void clearBenedictionOrbs(UUID casterId) {
        ACTIVE_BENEDICTION_ORBS.entrySet().removeIf(entry -> {
            BenedictionOrb orb = entry.getValue();
            if (orb.casterId.equals(casterId)) {
                stopBbVfx(orb.level, orb.effectKey, orb.position);
                return true;
            }
            return false;
        });
    }

    private static void tickBenedictionOrbs() {
        for (Map.Entry<UUID, BenedictionOrb> entry : ACTIVE_BENEDICTION_ORBS.entrySet()) {
            BenedictionOrb orb = entry.getValue();
            if (orb.level.getGameTime() >= orb.expiresAt) {
                stopBbVfx(orb.level, orb.effectKey, orb.position);
                ACTIVE_BENEDICTION_ORBS.remove(entry.getKey(), orb);
                continue;
            }

            AABB pickupBox = new AABB(orb.position.x - 1.25D, orb.position.y - 1.25D, orb.position.z - 1.25D,
                    orb.position.x + 1.25D, orb.position.y + 1.75D, orb.position.z + 1.25D);
            ServerPlayer collector = orb.level.getEntitiesOfClass(ServerPlayer.class, pickupBox, LivingEntity::isAlive)
                    .stream().filter(player -> player.distanceToSqr(orb.position) <= 1.8D).findFirst().orElse(null);
            if (collector == null) continue;

            stopBbVfx(orb.level, orb.effectKey, orb.position);
            ACTIVE_BENEDICTION_ORBS.remove(entry.getKey(), orb);
            collector.heal(orb.healAmount);
            orb.level.playSound(null, collector.getX(), collector.getY(), collector.getZ(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8F, 1.35F);
            sendBbVfx(orb.level, "orbs_of_benediction_vfx.bbmodel", "loop", collector.position(), 0.25D,
                    collector.getYRot(), 1.15F, 0.65F, 1.25F, collector.getId(), "",
                    "@tint:55EE88|@show_only:all_ef_circle_holy", -1.0F);
            emit(orb.level, DUST_HEAL, collector.getX(), collector.getY() + 0.7D, collector.getZ(),
                    30, 0.4D, 0.7D, 0.4D, 0.0D);
        }
    }

    /** 4. Cruciform Judgement: smooth 144Hz client-velocity x_shape_wave (20-block full range) -> holy_explosion! */
    public static void castCruciformJudgement(ServerPlayer player, ServerLevel level) {
        Vec3 dir = flatLook(player);
        launchCruciformJudgement(player, level, dir, player.getYRot(), false);
    }

    public static void castCruciformJudgementAimed(ServerPlayer player, ServerLevel level, float aimYaw, float aimPitch) {
        Vec3 dir = aimVector(aimYaw, aimPitch);
        launchCruciformJudgement(player, level, dir, aimYaw, true);
    }

    private static void launchCruciformJudgement(ServerPlayer player, ServerLevel level, Vec3 dir, float yaw, boolean aimed) {
        Vec3 origin = (aimed
                ? player.getEyePosition().add(0.0D, -0.35D, 0.0D)
                : SkillGrounding.playerFloor(level, player).add(0.0D, 0.85D, 0.0D))
                .add(dir.scale(0.65D));
        String projectileKey = "cruciform_projectile:" + player.getUUID() + ":" + level.getGameTime();
        playSound(level, origin.x, origin.y, origin.z, "holy_wave_x", 0.75F, 1.0F);

        final int maxSteps = 26;
        final double stepDist = 0.78D; // 26 * 0.78 = 20.3 blocks full range!
        Vec3 vel = dir.scale(stepDist);
        sendBbVfxProjectile(level, "cruciform_judgment_vfx.bbmodel", "x_shape_wave", origin,
                yaw, 1.05F, (maxSteps + 5) / 20.0F, 1.15F, projectileKey, vel);

        final boolean[] detonated = { false };
        for (int s = 1; s <= maxSteps; s++) {
            final int step = s;
            schedule(s, () -> {
                if (detonated[0]) return;
                if (!player.isAlive()) {
                    detonated[0] = true;
                    stopBbVfx(level, projectileKey, origin.add(dir.scale(step * stepDist)));
                    return;
                }
                Vec3 previous = origin.add(dir.scale((step - 1) * stepDist));
                Vec3 current = origin.add(dir.scale(step * stepDist));
                Vec3 min = new Vec3(Math.min(previous.x, current.x), Math.min(previous.y, current.y), Math.min(previous.z, current.z));
                Vec3 max = new Vec3(Math.max(previous.x, current.x), Math.max(previous.y, current.y), Math.max(previous.z, current.z));
                AABB sweep = new AABB(min, max).inflate(1.20D);
                LivingEntity hitTarget = level.getEntitiesOfClass(LivingEntity.class, sweep, e ->
                        e != player && e.isAlive() && !(e instanceof ArmorStand)
                                && !e.getTags().contains("epicfight_vfx_anchor")
                                && !e.getTags().contains(BELL_TAG)
                ).stream().findFirst().orElse(null);
                emit(level, DUST_REVELATION, current.x, current.y, current.z, 4, 0.25D, 0.15D, 0.25D, 0.01D);
                if (hitTarget != null || step == maxSteps) {
                    detonated[0] = true;
                    Vec3 impact = hitTarget == null ? current : hitTarget.position().add(0.0D, 0.1D, 0.0D);
                    stopBbVfx(level, projectileKey, current);
                    detonateCruciform(player, level, impact, yaw);
                }
            });
        }
    }

    private static void detonateCruciform(ServerPlayer player, ServerLevel level, Vec3 impact, float yaw) {
        if (!player.isAlive()) return;
        playSound(level, impact.x, impact.y, impact.z, "holy_explosion", 0.95F, 1.0F);
        sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion", impact, 0.0D, yaw, 1.25F, 1.4F, 1.0F, -1);
        fracture(level, player, impact, 3.6D);
        shake(level, impact, 26.0D, 1.85F, 0.30F);
        damageEnemies(level, player, impact, 5.0D, 3.5D, ActiveSkillDamage.spell(player, 1.85D), 0.35D, 0, false);
            // Delayed stun + orbital crit (10 ticks later, exact YAML)
            schedule(10, () -> {
                AABB box = new AABB(impact.x - 5.0D, impact.y - 2.0D, impact.z - 5.0D, impact.x + 5.0D, impact.y + 3.5D, impact.z + 5.0D);
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
                    LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
                    if (ep != null) {
                        ep.applyStun(StunType.LONG, 2.0F);
                    }
                    synchronized (ORBITALS) {
                        ORBITALS.add(new OrbitalCrit(level, target, 40));
                    }
                }
            });
    }

    /** 5. Bell of Absolution: a visible idle bell with a separate one-shot Interaction hitbox. */
    public static void castBellOfAbsolution(ServerPlayer player, ServerLevel level) {
        clearExistingBells(level, player);
        Vec3 c = SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(2.5D));
        float yaw = player.getYRot();
        ArmorStand visualAnchor = spawnVfxAnchor(level, c.add(0.0D, BELL_HEIGHT_OFFSET, 0.0D), yaw);
        Interaction hitbox = EntityType.INTERACTION.create(level);
        if (visualAnchor == null || hitbox == null) {
            if (visualAnchor != null) visualAnchor.discard();
            return;
        }
        visualAnchor.addTag(BELL_TAG);
        hitbox.moveTo(c.x, c.y + BELL_HEIGHT_OFFSET, c.z, yaw, 0.0F);
        CompoundTag hitboxData = new CompoundTag();
        hitbox.saveWithoutId(hitboxData);
        hitboxData.putFloat("width", 2.2F);
        hitboxData.putFloat("height", 2.8F);
        hitboxData.putBoolean("response", true);
        hitbox.load(hitboxData);
        hitbox.addTag(BELL_TAG);
        level.addFreshEntity(hitbox);
        BellCollisionEntity collisionBody = EpicFightEntityTypes.BELL_COLLISION.get().create(level);
        if (collisionBody == null) {
            hitbox.discard();
            visualAnchor.discard();
            return;
        }
        collisionBody.setInvisible(true);
        collisionBody.setInvulnerable(true);
        collisionBody.setSilent(true);
        collisionBody.addTag(BELL_TAG);
        collisionBody.moveTo(c.x, c.y + BELL_HEIGHT_OFFSET, c.z, yaw, 0.0F);
        level.addFreshEntity(collisionBody);
        String effectKey = "bell_of_absolution:" + player.getUUID();
        // The Bell is a short interaction window: 8 seconds from summon.
        ACTIVE_BELLS.put(hitbox.getUUID(), new BellState(player, level, hitbox, visualAnchor, collisionBody, c, yaw,
                effectKey, level.getGameTime() + 160L));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.65F, 1.15F);
        sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_spawn", visualAnchor.position(), 0.0D, yaw,
                1.0F, 1.0F, 1.0F, visualAnchor.getId(), effectKey);
        schedule(20, () -> {
            if (bellIsActive(hitbox.getUUID())) {
                BellState state = ACTIVE_BELLS.get(hitbox.getUUID());
                state.phase = BellPhase.IDLE;
                sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_idle", visualAnchor.position(), 0.0D,
                        yaw, 1.0F, 600.0F, 1.0F, visualAnchor.getId(), effectKey);
            }
        });
    }

    /** Plays one Bell strike. This is intentionally repeatable for every hit during the window. */
    private static void ringBell(BellState bell) {
        long now = bell.level.getGameTime();
        if (bell.phase == BellPhase.FINISHED || now >= bell.expiresAt) return;
        if (now - bell.lastRingTick < BELL_RING_COOLDOWN_TICKS) return;
        bell.lastRingTick = now;
        bell.phase = BellPhase.IDLE;
        ServerLevel level = bell.level;
        ServerPlayer player = bell.caster;
        Vec3 c = bell.center;
        float yaw = bell.yaw;
        long sequence = ++bell.hitSequence;
        bell.hitCount++;
        sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_hit", bell.visualAnchor.position(), 0.0D, yaw,
                1.0F, 1.2F, 1.0F, bell.visualAnchor.getId(), bell.effectKey);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0F, 0.75F);
        spawnBellStrikeFx(level, c);
        // Every strike gets its own key so rapid hits layer explosions instead of replacing the previous one.
        String explosionKey = bell.effectKey + ":holy_explosion:" + sequence;
        Vec3 bellVisualCenter = bell.visualAnchor.position().subtract(0.0D, 0.65D, 0.0D);
        sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion", bellVisualCenter, 0.0D, yaw,
                3.3F, 1.7F, 1.0F, -1, explosionKey,
                "@show_only:all_ef_line_divine,all_ef_mini_aura_holy", -1.0F);
        sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion", c, 0.06D, yaw,
                3.6F, 1.35F, 1.0F, -1, explosionKey + ":ring",
                "@show_only:all_ef_circle_impact", -1.0F);
        playSound(level, c.x, c.y, c.z, "holy_explosion", 0.72F, 1.0F);
        schedule(36, () -> {
            stopBbVfx(level, explosionKey, c);
            stopBbVfx(level, explosionKey + ":ring", c);
        });
        damageBellEnemies(level, player, c);
        healAllies(level, c, 10.0D, ActiveSkillDamage.heal(player, 0.22D), DUST_HEAL);
        shake(level, c, 16.0D, 0.55F, 0.16F);
        // One strike grants the existing protection buff; later strikes still
        // restart the animation and rings without stacking another shield.
        if (bell.hitCount == 1 && player.isAlive()) {
            INVINCIBLE_UNTIL.put(player.getUUID(), level.getGameTime() + 60L);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.45F, 1.25F);
            sendBbVfx(level, "bell_of_absolution_vfx_shield.bbmodel", "divine_shield", player.position(), 0.0D,
                    yaw, 1.0F, 3.0F, 1.0F, player.getId(), bell.effectKey + ":shield");
            emit(level, DUST_SHIELD_GOLD, player.getX(), player.getY() + 0.7D, player.getZ(), 50, 0.45D, 0.7D, 0.45D, 0.0D);
            shake(level, c, 22.0D, 1.45F, 0.28F);
        }

        // Return to idle only if no newer hit has restarted the animation.
        schedule(24, () -> {
            if (bell.phase != BellPhase.FINISHED && bell.hitSequence == sequence) {
                sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_idle", bell.visualAnchor.position(), 0.0D,
                        yaw, 1.0F, 8.0F, 1.0F, bell.visualAnchor.getId(), bell.effectKey);
            }
        });
    }

    private static boolean bellIsActive(UUID hitboxId) {
        BellState state = ACTIVE_BELLS.get(hitboxId);
        return state != null && state.phase != BellPhase.FINISHED && !state.hitbox.isRemoved();
    }

    /**
     * Reads the action recorded by the vanilla Interaction entity itself.
     *
     * Epic Fight can consume the normal NeoForge AttackEntityEvent while it is
     * building its own combat command. Interaction still records the attacker
     * in skipAttackInteraction(), so this is the authoritative fallback and
     * does not depend on the player's vanilla swinging flag.
     */
    private static long actionTimestamp(CompoundTag saved, String name) {
        if (!saved.contains(name)) return -1L;
        CompoundTag action = saved.getCompound(name);
        return action.contains("timestamp") ? action.getLong("timestamp") : -1L;
    }

    private static boolean bellWasUsed(BellState bell) {
        LivingEntity attacker = bell.hitbox.getLastAttacker();
        if (attacker instanceof ServerPlayer attackerPlayer && attackerPlayer.getUUID().equals(bell.caster.getUUID())) {
            CompoundTag saved = new CompoundTag();
            bell.hitbox.saveWithoutId(saved);
            long latest = actionTimestamp(saved, "attack");
            if (latest > bell.lastActionTimestamp) {
                bell.lastActionTimestamp = latest;
                return true;
            }
        }

        long now = bell.level.getGameTime();
        if (now <= bell.suppressPollUntil) return false;

        // Last-resort ray fallback for combat integrations that bypass both
        // Interaction callbacks and the normal player attack path.
        ServerPlayer player = bell.caster;
        if (!player.swinging || player.distanceToSqr(bell.center) > 64.0D
                || now - bell.lastFallbackSwingTick < 3L) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(8.0D));
        if (!bell.hitbox.getBoundingBox().inflate(0.45D).clip(eye, end).isPresent()) return false;
        bell.lastFallbackSwingTick = now;
        return true;
    }

    /** Resolves both the large Interaction hitbox and the invisible model anchor. */
    private static BellState bellForTarget(Entity target) {
        if (!(target instanceof Interaction) && !(target instanceof ArmorStand) && !(target instanceof BellCollisionEntity)) return null;
        for (BellState bell : ACTIVE_BELLS.values()) {
            if (bell.hitbox == target || bell.visualAnchor == target || bell.collisionBody == target) return bell;
        }
        return null;
    }

    private static void finishBell(BellState bell) {
        if (bell.phase == BellPhase.FINISHED) return;
        bell.phase = BellPhase.FINISHED;
        if (bell.caster.isAlive()) {
            // The Bell's final blessing is the reward for keeping it active.
            bell.caster.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,
                    200, 0, false, true, true));
            Vec3 playerPos = bell.caster.position();
            String rewardShieldKey = bell.effectKey + ":shield_reward";
            // Show the Bell shield around the player when the final armor buff is granted.
            sendBbVfx(bell.level, "bell_of_absolution_vfx_shield.bbmodel", "divine_shield", playerPos, 0.0D,
                    bell.yaw, 1.0F, 4.0F, 1.0F, bell.caster.getId(), rewardShieldKey);
            emit(bell.level, DUST_SHIELD_GOLD, bell.caster.getX(), bell.caster.getY() + 0.8D,
                    bell.caster.getZ(), 36, 0.4D, 0.65D, 0.4D, 0.02D);
            schedule(80, () -> {
                stopBbVfx(bell.level, rewardShieldKey, bell.caster.position());
            });
        }
        ACTIVE_BELLS.remove(bell.hitbox.getUUID(), bell);
        stopBbVfx(bell.level, bell.effectKey, bell.center);
        stopBbVfx(bell.level, bell.effectKey + ":shield", bell.center);
        bell.hitbox.discard();
        bell.visualAnchor.discard();
        bell.collisionBody.discard();
    }

    private static void clearExistingBells(ServerLevel level, ServerPlayer caster) {
        ACTIVE_BELLS.entrySet().removeIf(entry -> {
            BellState state = entry.getValue();
            if (state.caster.getUUID().equals(caster.getUUID()) && state.level == level) {
                finishBell(state);
                return true;
            }
            return false;
        });
        AABB area = caster.getBoundingBox().inflate(32.0D, 16.0D, 32.0D);
        for (Interaction interaction : level.getEntitiesOfClass(Interaction.class, area,
                entity -> entity.getTags().contains(BELL_TAG))) interaction.discard();
        for (ArmorStand stand : level.getEntitiesOfClass(ArmorStand.class, area,
                entity -> entity.getTags().contains(BELL_TAG))) stand.discard();
        for (BellCollisionEntity body : level.getEntitiesOfClass(BellCollisionEntity.class, area,
                entity -> entity.getTags().contains(BELL_TAG))) body.discard();
        // Also clean collision bodies from an older dev run (the previous
        // implementation used invisible Slimes).
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.getTags().contains(BELL_TAG))) body.discard();
    }

    /** 6. Sanctuary Beam: summon -> 32t windup -> 140t (7s) beam with 1 persistent 3D 10-block sigil, heal+RESISTANCE, dmg+slow */
    public static void castSanctuaryBeam(ServerPlayer player, ServerLevel level) {
        Vec3 target = SkillGrounding.playerFloor(level, player).add(flatLook(player).scale(5.0D));
        float yaw = player.getYRot();
        String beamSigilKey = "sanctuary_beam_sigil:" + player.getUUID() + ":" + level.getGameTime();
        playSound(level, target.x, target.y, target.z, "holy_summon", 0.9F, 1.0F);
        sendBbVfx(level, "sanctuary_beam_vfx.bbmodel", "on", target, 0.1D, yaw, 1.0F, 8.6F, 1.0F, -1);
        // Single persistent 10-block 3D ground sigil (matches Divine Cathedral cleanly, zero overlapping rings!)
        sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "divine_sigil", target, 0.04D, yaw,
                5.65F, 8.6F, 1.0F, -1, beamSigilKey, "@show_only:all_sigill", -1.0F);

        // Exact YAML 32-tick windup before eruption!
        schedule(32, () -> {
            if (!player.isAlive()) return;
            playSound(level, target.x, target.y, target.z, "holy_explosion", 0.95F, 1.0F);
            shake(level, target, 22.0D, 1.30F, 0.28F);
            sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion", target, 0.08D, yaw,
                    2.2F, 1.35F, 1.0F, -1, "", "@show_only:all_ef_circle_impact,all_ef_light_impact", -1.0F);
            for (int r = 0; r < 3; r++) {
                schedule(r * 10, () -> playSound(level, target.x, target.y, target.z, "stream_loop", 0.8F, 1.0F));
            }
            // Active heal+RESISTANCE & damage+slow every 15 ticks for 140 ticks
            for (int t = 0; t <= 135; t += 15) {
                schedule(t, () -> {
                    healAllies(level, target, 10.0D, ActiveSkillDamage.heal(player, 0.10D), DUST_HEAL);
                    AABB aBox = new AABB(target.x - 10, target.y - 2, target.z - 10, target.x + 10, target.y + 4, target.z + 10);
                    for (ServerPlayer ally : level.getEntitiesOfClass(ServerPlayer.class, aBox, LivingEntity::isAlive)) {
                        ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 0, false, false));
                    }
                    damageEnemies(level, player, target, 10.0D, 3.5D, ActiveSkillDamage.spell(player, 0.60D), 0.05D, 40, true);
                    shake(level, target, 16.0D, 0.45F, 0.12F);
                });
            }
            schedule(140, () -> stopBbVfx(level, beamSigilKey, target));
        });
    }

    /** 7. Divine Cathedral (reworked): stationary holy cross with idle & despawn; every 0.7s for 10s emits Bell light burst, Resistance buff & heal to nearby allies. */
    public static void castDivineCathedral(ServerPlayer player, ServerLevel level) {
        long now = level.getGameTime();
        Long activeUntil = ACTIVE_CATHEDRALS.get(player.getUUID());
        if (activeUntil != null && activeUntil > now) return;
        final int spawnTicks = 31;    // holy_spiritual_cross_spawn length = 1.55s
        final int activeTicks = 200;  // 10.0s active duration
        final int despawnTicks = 35;  // holy_spiritual_cross_despawn length = 1.75s
        final int totalTicks = spawnTicks + activeTicks + despawnTicks;
        ACTIVE_CATHEDRALS.put(player.getUUID(), now + totalTicks);

        Vec3 c = SkillGrounding.playerFloor(level, player);
        float yaw = player.getYRot();
        String crossKey = "divine_cathedral_cross:" + player.getUUID();
        String sigilKey = crossKey + ":sigil";
        Vec3 burstCenter = c.add(0.0D, 0.35D, 0.0D);

        // Stationary summoning animation (kneeling prayer pose -> smooth idle cutoff as cross erupts)
        long animToken = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, animToken, Animations.BIPED_KNEEL, 0.12F);
        schedule(24, () -> SkillPhaseAnimator.stopToIdle(player, animToken, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));

        // Spawn holy cross only (no wings, no launch/hover, no pillars/streams/debuffs)
        playSound(level, c.x, c.y, c.z, "holy_summon", 1.0F, 0.85F);
        sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "holy_spiritual_cross_spawn",
                c, 0.0D, yaw, 1.15F, 1.60F, 1.0F, -1, crossKey);

        // Golden light explosion as the cross emerges!
        schedule(10, () -> {
            sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion",
                    burstCenter, 0.0D, yaw, 1.55F, 1.4F, 1.0F, -1, crossKey + ":spawn_boom");
            playSound(level, c.x, c.y, c.z, "holy_explosion", 0.90F, 0.95F);
            shake(level, c, 24.0D, 1.35F, 0.28F);
        });

        // Ground magic circle matched to exact 10-block AoE radius (20m diameter):
        // plane=7.5m * 0.35 * 1.5 * 0.9 = 3.54m at scale=1.0 -> scale=5.65F gives ~20.0m diameter!
        sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "divine_sigil",
                c, 0.04D, yaw, 5.65F, (spawnTicks + activeTicks) / 20.0F, 1.0F, -1, sigilKey,
                "@show_only:all_sigill", -1.0F);

        // Transition seamlessly to idle animation for 10 seconds
        schedule(spawnTicks, () -> sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "holy_spiritual_idle",
                c, 0.0D, yaw, 1.15F, activeTicks / 20.0F, 1.0F, -1, crossKey));

        // Every 0.7s (14 ticks) for 10s: Bell-style expanding light burst + Resistance buff + heal to nearby players
        for (int offset = 0; offset < activeTicks; offset += 14) {
            final int pulseIdx = offset / 14;
            schedule(spawnTicks + offset, () -> {
                String pulseKey = crossKey + ":pulse:" + pulseIdx;
                sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion",
                        burstCenter, 0.0D, yaw, 3.0F, 1.25F, 1.0F, -1, pulseKey,
                        "@show_only:all_ef_line_divine,all_ef_mini_aura_holy", -1.0F);
                spawnBellStrikeFx(level, c);
                playSound(level, c.x, c.y, c.z, "holy_explosion", 0.55F, 1.05F);
                shake(level, c, 14.0D, 0.35F, 0.12F);

                AABB aura = new AABB(c.x - 10.0D, c.y - 3.0D, c.z - 10.0D,
                        c.x + 10.0D, c.y + 6.0D, c.z + 10.0D);
                for (ServerPlayer ally : level.getEntitiesOfClass(ServerPlayer.class, aura, LivingEntity::isAlive)) {
                    ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 1, false, true, true));
                }
                if (player.isAlive()) {
                    healAllies(level, c, 10.0D, ActiveSkillDamage.heal(player, 0.14D), DUST_HEAL);
                }
            });
        }

        // Play despawn animation cleanly at the end of 10s (both cross & AoE magic circle fade out smoothly)
        schedule(spawnTicks + activeTicks, () -> {
            playSound(level, c.x, c.y, c.z, "holy_impact", 0.65F, 0.85F);
            stopBbVfx(level, sigilKey, c);
            sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "holy_spiritual_cross_despawn",
                    c, 0.0D, yaw, 1.15F, 1.75F, 1.0F, -1, crossKey);
        });

        schedule(totalTicks, () -> ACTIVE_CATHEDRALS.remove(player.getUUID(), now + totalTicks));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        tickBenedictionOrbs();
        for (Map.Entry<UUID, BellState> entry : ACTIVE_BELLS.entrySet()) {
            BellState bell = entry.getValue();
            if (bell.hitbox.isRemoved() || bell.visualAnchor.isRemoved() || bell.level.getGameTime() >= bell.expiresAt) {
                finishBell(bell);
            } else {
                if (bell.phase == BellPhase.IDLE && bell.level.getGameTime() % 10L == 0L) {
                    spawnBellAoeBoundary(bell.level, bell.center);
                }
                if (bell.phase != BellPhase.FINISHED && bellWasUsed(bell)) {
                    ringBell(bell);
                }
            }
        }
        synchronized (ORBITALS) {
            Iterator<OrbitalCrit> it = ORBITALS.iterator();
            while (it.hasNext()) {
                if (it.next().step()) it.remove();
            }
        }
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

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        BellState bell = bellForTarget(event.getTarget());
        if (bell == null || !(event.getEntity() instanceof ServerPlayer)) return;
        // Never let a player destroy the invisible anchor or make the
        // Interaction entity fall through to normal damage handling.
        event.setCanceled(true);
        bell.suppressPollUntil = bell.level.getGameTime() + 1L;
        ringBell(bell);
    }

    /** Block right-click interaction on the Bell so only left-click attacks can ring it. */
    @SubscribeEvent
    public static void onInteractEntity(PlayerInteractEvent.EntityInteract event) {
        BellState bell = bellForTarget(event.getTarget());
        if (bell == null || !(event.getEntity() instanceof ServerPlayer)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        bell.suppressPollUntil = bell.level.getGameTime() + 6L;
    }

    @SubscribeEvent
    public static void onInteractEntitySpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        BellState bell = bellForTarget(event.getTarget());
        if (bell == null || !(event.getEntity() instanceof ServerPlayer)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        bell.suppressPollUntil = bell.level.getGameTime() + 6L;
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Long until = INVINCIBLE_UNTIL.get(player.getUUID());
        if (until != null && player.level().getGameTime() <= until) {
            event.setCanceled(true);
            if (player.level() instanceof ServerLevel sl) {
                emit(sl, DUST_SHIELD_GOLD, player.getX(), player.getY() + 1.0D, player.getZ(), 8, 0.35D, 0.45D, 0.35D, 0.0D);
            }
        }
    }
}
