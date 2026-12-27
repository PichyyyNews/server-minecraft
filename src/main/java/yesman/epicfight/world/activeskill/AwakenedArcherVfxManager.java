package yesman.epicfight.world.activeskill;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.mmo.bow.EFBowAnimations;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.common.AbstractAnimatorControl;
import yesman.epicfight.network.server.SPAnimatorControl;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.network.server.SPStopBbModelVfx;
import yesman.epicfight.network.server.SPUpdateBbModelVfx;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Awakened Archer (samus2002) — all 7 skills tuned to match the original MythicMobs/ModelEngine pack:
 * - 144Hz client-side velocity + pitch-tilted projectile integration (zero ArmorStand teleporting)
 * - Exact .bbmodel animation names, proper yOffset on player-attached effects, and fade-out brightness
 * - Native Epic Fight bow recoil (SPAnimatorControl Action.SHOT) + SkillPhaseAnimator cleanup so
 *   normal bow attacks & walking/running are NEVER locked or stuck in BIPED_BOW_AIM
 * - Crisp, gentle camera shakes measured in SECONDS (never ticks!)
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class AwakenedArcherVfxManager {
    private static final String BASE = "bbmodels/awakened_archer/";
    private static final String VFX_TAG = "epicfight_vfx_anchor";
    private static final double SYNC_RADIUS_SQ = 72.0D * 72.0D;

    public static final long AMBUSH_DURATION_TICKS = 160L; // 8 seconds
    private static final DustColorTransitionOptions DUST_AMBUSH = dust(0xE4FF84, 0x49B800, 0.70F);
    private static final DustColorTransitionOptions DUST_AMBUSH_TRAIL = dust(0xD8FF6B, 0x2FA800, 0.52F);
    private static final DustColorTransitionOptions DUST_CHARGE_FIRE = dust(0xFFBA3B, 0xA80600, 0.72F);
    private static final DustColorTransitionOptions DUST_SOD_CHARGE = dust(0xDEFF6B, 0x2F9E00, 0.85F);

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<ActiveArrowProj> PROJECTILES = new ArrayList<>();

    private static final Map<UUID, Long> AMBUSH_READY_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> BLASTING_STAGE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> BLASTING_EXPIRE = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<UUID, Long>> FIRST_HIT_MARKED = new ConcurrentHashMap<>();
    private static long NEXT_KEY_ID = 1L;

    private static final class ScheduledTask {
        int ticksLeft;
        final Runnable action;

        ScheduledTask(int delayTicks, Runnable action) {
            this.ticksLeft = Math.max(0, delayTicks);
            this.action = action;
        }
    }

    private static final class ActiveArrowProj {
        final ServerLevel level;
        final ServerPlayer caster;
        Vec3 pos;
        final Vec3 velPerTick;
        final double hitRadius;
        final boolean pierce;
        int ticksLeft;
        final String effectKey;
        final Set<UUID> hitEntities = new HashSet<>();
        final Consumer<LivingEntity> onHitEntity;
        final Consumer<Vec3> onTick;
        final Consumer<Vec3> onBlockHit;

        ActiveArrowProj(ServerLevel level, ServerPlayer caster, Vec3 start, Vec3 velPerTick,
                        double hitRadius, boolean pierce, int maxTicks, String effectKey,
                        Consumer<LivingEntity> onHitEntity, Consumer<Vec3> onTick, Consumer<Vec3> onBlockHit) {
            this.level = level;
            this.caster = caster;
            this.pos = start;
            this.velPerTick = velPerTick;
            this.hitRadius = hitRadius;
            this.pierce = pierce;
            this.ticksLeft = maxTicks;
            this.effectKey = effectKey;
            this.onHitEntity = onHitEntity;
            this.onTick = onTick;
            this.onBlockHit = onBlockHit;
        }

        boolean step() {
            if (this.ticksLeft-- <= 0 || !this.caster.isAlive()) {
                stopVfx();
                return true;
            }
            Vec3 next = this.pos.add(this.velPerTick);

            BlockHitResult bhr = this.level.clip(new ClipContext(
                    this.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.caster));
            if (bhr.getType() == HitResult.Type.BLOCK) {
                Vec3 hitPos = bhr.getLocation();
                if (this.onBlockHit != null) this.onBlockHit.accept(hitPos);
                stopVfx();
                return true;
            }

            if (this.onTick != null) this.onTick.accept(next);
            if (this.effectKey != null && !this.effectKey.isEmpty()) {
                broadcastUpdate(this.level, next, this.effectKey, yawFromDir(this.velPerTick));
            }

            AABB sweep = new AABB(
                    Math.min(this.pos.x, next.x) - this.hitRadius,
                    Math.min(this.pos.y, next.y) - this.hitRadius,
                    Math.min(this.pos.z, next.z) - this.hitRadius,
                    Math.max(this.pos.x, next.x) + this.hitRadius,
                    Math.max(this.pos.y, next.y) + this.hitRadius,
                    Math.max(this.pos.z, next.z) + this.hitRadius
            );
            List<LivingEntity> hits = this.level.getEntitiesOfClass(LivingEntity.class, sweep,
                    e -> e != this.caster && e.isAlive() && !(e instanceof ArmorStand)
                            && !e.getTags().contains(VFX_TAG) && !this.hitEntities.contains(e.getUUID()));
            for (LivingEntity e : hits) {
                this.hitEntities.add(e.getUUID());
                if (this.onHitEntity != null) this.onHitEntity.accept(e);
                if (!this.pierce) {
                    stopVfx();
                    return true;
                }
            }

            this.pos = next;
            return false;
        }

        private void stopVfx() {
            if (this.effectKey != null && !this.effectKey.isEmpty()) {
                broadcastStop(this.level, this.pos, this.effectKey);
            }
        }
    }

    private AwakenedArcherVfxManager() {}

    public static void clearPlayer(UUID uuid) {
        AMBUSH_READY_UNTIL.remove(uuid);
        BLASTING_STAGE.remove(uuid);
        BLASTING_EXPIRE.remove(uuid);
        FIRST_HIT_MARKED.remove(uuid);
    }

    public static boolean isAmbushActive(ServerPlayer player) {
        if (player == null || !player.isAlive()) return false;
        Long until = AMBUSH_READY_UNTIL.get(player.getUUID());
        return until != null && until > player.level().getGameTime();
    }

    private static DustColorTransitionOptions dust(int c1, int c2, float size) {
        return new DustColorTransitionOptions(
                new Vector3f(((c1 >> 16) & 0xFF) / 255.0F, ((c1 >> 8) & 0xFF) / 255.0F, (c1 & 0xFF) / 255.0F),
                new Vector3f(((c2 >> 16) & 0xFF) / 255.0F, ((c2 >> 8) & 0xFF) / 255.0F, (c2 & 0xFF) / 255.0F),
                size
        );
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

    private static void playSound(ServerLevel level, double x, double y, double z, String name, float volume, float pitch) {
        ResourceLocation id = EpicFightMod.identifier("awakened_archer." + name);
        level.playSound(null, x, y, z, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, volume, pitch);
    }

    private static void emit(ServerLevel level, ParticleOptions p, double x, double y, double z,
                             int count, double dx, double dy, double dz, double speed) {
        level.sendParticles(p, x, y, z, count, dx, dy, dz, speed);
    }

    private static void broadcast(ServerLevel level, Vec3 pos, SPPlayBbModelVfx pkt) {
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void broadcastStop(ServerLevel level, Vec3 pos, String effectKey) {
        SPStopBbModelVfx pkt = new SPStopBbModelVfx(effectKey);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void broadcastUpdate(ServerLevel level, Vec3 pos, String effectKey, float yaw) {
        if (effectKey == null || effectKey.isEmpty()) return;
        SPUpdateBbModelVfx pkt = new SPUpdateBbModelVfx(effectKey, pos.x, pos.y, pos.z, yaw);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    /** Gentle camera shake in SECONDS (never ticks!). */
    private static void shake(ServerLevel level, Vec3 pos, float intensity, float durationSec) {
        float clampedInt = Math.min(0.22F, intensity);
        float clampedDur = Math.min(0.30F, durationSec);
        SPCameraShake pkt = new SPCameraShake(clampedInt, clampedDur);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 22.0D * 22.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void vfx(ServerLevel level, String model, String anim, Vec3 pos, float yaw,
                            float scale, float durationSec, float speed, boolean fadeBrightness) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                BASE + model + ".bbmodel", anim, pos.x, pos.y, pos.z, 0.0D,
                yaw, scale, durationSec, speed, -1,
                0, 1, "", -1.0F, fadeBrightness, ""
        ));
    }

    /** Spawns a player-attached VFX using explicit yOffset (BbModelVfxClient uses yOffset when followEntityId >= 0). */
    private static void vfxAttached(ServerLevel level, String model, String anim, ServerPlayer player, double yOffset,
                                    float scale, float durationSec, float speed, boolean fadeBrightness) {
        Vec3 p = player.position();
        broadcast(level, p, new SPPlayBbModelVfx(
                BASE + model + ".bbmodel", anim, p.x, p.y, p.z, yOffset,
                player.getYRot(), scale, durationSec, speed, player.getId(),
                0, 1, "", -1.0F, fadeBrightness, ""
        ));
    }

    private static void vfxFlipbook(ServerLevel level, String prefix, String anim, Vec3 pos, float yaw,
                                    float scale, float durationSec, float speed, int frames, int ticksPerFrame) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, 0.0D,
                yaw, scale, durationSec, speed, -1,
                frames, ticksPerFrame, "", -1.0F, true, ""
        ));
    }

    /** Triggers Epic Fight's native bow shot recoil (BIPED_BOW_SHOT) without firing stray vanilla arrows or locking state. */
    private static void playBowShotRecoil(ServerPlayer player) {
        EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(
                new SPAnimatorControl(AbstractAnimatorControl.Action.SHOT, Animations.EMPTY_ANIMATION, player.getId(), 0.0F, false),
                player
        );
    }

    /** Starts a brief draw/aim pose via SkillPhaseAnimator so it ALWAYS cleanly returns to idle/walk/bow. */
    private static long playBowAimCharge(ServerPlayer player, int maxDurationTicks) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_BOW_AIM, 0.08F);
        schedule(maxDurationTicks, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
        return token;
    }

    private static void alignBodyYaw(ServerPlayer player, Vec3 dir) {
        float yaw = yawFromDir(dir);
        player.setYBodyRot(yaw);
        player.yBodyRotO = yaw;
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch != null) {
            patch.setYRot(yaw);
        }
    }

    private static Vec3 aimOrBodyDir(ServerPlayer player) {
        float[] aim = EFBowAnimations.getBowAim(player.getUUID());
        if (aim != null) {
            return Vec3.directionFromRotation(aim[1], aim[0]).normalize();
        }
        // ServerPlayer.yBodyRot lags badly in TPS; player.getYRot() is reliably synced (matches AwakenedMageVfxManager).
        Vec3 f = Vec3.directionFromRotation(0.0F, player.getYRot());
        return new Vec3(f.x, 0.0D, f.z).normalize();
    }

    private static float yawFromDir(Vec3 dir) {
        return (float) (Math.atan2(-dir.x, dir.z) * (180.0D / Math.PI));
    }

    private static Vec3 snapFloor(ServerLevel level, ServerPlayer player, double x, double y, double z) {
        BlockHitResult hit = level.clip(new ClipContext(
                new Vec3(x, y + 3.0D, z), new Vec3(x, y - 8.0D, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return new Vec3(x, hit.getLocation().y + 0.05D, z);
        }
        return new Vec3(x, y, z);
    }

    private static void applyDamage(ServerLevel level, ServerPlayer caster, LivingEntity target, double ratio,
                                    double kbHoriz, double kbUp, Vec3 fromPos, boolean stunLong) {
        if (!target.isAlive()) return;
        long now = level.getGameTime();
        boolean ambushActive = AMBUSH_READY_UNTIL.getOrDefault(caster.getUUID(), 0L) > now;
        Map<UUID, Long> marked = FIRST_HIT_MARKED.computeIfAbsent(caster.getUUID(), k -> new HashMap<>());
        Long exp = marked.get(target.getUUID());
        boolean firstHitFresh = (exp == null || exp <= now);
        if (firstHitFresh) {
            marked.put(target.getUUID(), now + 600L); // 30s mark expiry matching MythicMobs
        }
        // Keep Ambush buff running for its full 8s duration (never consumed on hit!):
        // First hit deals +50%, subsequent hits during Ambush deal +25%.
        double mult = firstHitFresh ? 1.50D : (ambushActive ? 1.25D : 1.0D);

        float dmg = ActiveSkillDamage.ranged(caster, ratio * mult);
        target.invulnerableTime = 0;
        target.hurt(caster.damageSources().playerAttack(caster), dmg);

        if (firstHitFresh) {
            vfx(level, "vfx_first_hit_impact", "animation", target.position().add(0.0D, 0.25D, 0.0D),
                    yawFromDir(target.position().subtract(fromPos)), 0.88F, 0.65F, 1.2F, true);
            playSound(level, target.getX(), target.getY(), target.getZ(), "first_hit", 0.70F,
                    0.95F + level.random.nextFloat() * 0.15F);
            emit(level, DUST_AMBUSH, target.getX(), target.getY() + 1.1D, target.getZ(), 9, 0.32D, 0.40D, 0.32D, 0.02D);
        } else if (ambushActive) {
            emit(level, DUST_AMBUSH_TRAIL, target.getX(), target.getY() + 1.1D, target.getZ(), 6, 0.24D, 0.28D, 0.24D, 0.03D);
        } else {
            emit(level, ParticleTypes.CRIT, target.getX(), target.getY() + 1.1D, target.getZ(), 4, 0.22D, 0.26D, 0.22D, 0.05D);
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.60F, 1.1F);

        if (kbHoriz != 0.0D || kbUp != 0.0D) {
            Vec3 push = target.position().subtract(fromPos);
            Vec3 flat = new Vec3(push.x, 0.0D, push.z);
            if (flat.lengthSqr() > 1.0E-4D) {
                flat = flat.normalize();
            }
            target.push(flat.x * kbHoriz, kbUp, flat.z * kbHoriz);
            target.hurtMarked = true;
        }
        if (stunLong) {
            SkillCrowdControl.applyStun(target, StunType.KNOCKDOWN, 40);
        }
    }

    /** Spawns a sleek arrow VFX pushed forward along `dir` so its 4.7-block tail never clips behind the player camera. */
    private static void spawnArrowProjectile(ServerLevel level, ServerPlayer caster, Vec3 eye, Vec3 dir,
                                             double visualOffset, double speedPerTick, String animState, float scale,
                                             double hitRadius, boolean pierce, int maxTicks, boolean visible,
                                             Consumer<LivingEntity> onHit, Consumer<Vec3> onTick, Consumer<Vec3> onBlock) {
        Vec3 norm = dir.normalize();
        Vec3 vel = norm.scale(speedPerTick);
        Vec3 hitStart = eye.add(norm.scale(0.65D));
        String key = "";
        if (visible) {
            Vec3 visStart = eye.add(norm.scale(visualOffset));
            float yaw = yawFromDir(norm);
            key = "aa_proj_" + (NEXT_KEY_ID++);
            broadcast(level, visStart, new SPPlayBbModelVfx(
                    BASE + "vfx_awakened_arrow.bbmodel", animState,
                    visStart.x, visStart.y, visStart.z, 0.0D,
                    yaw, scale, maxTicks / 20.0F, 1.0F, -1,
                    0, 1, "", -1.0F, true, key,
                    (float) vel.x, (float) vel.y, (float) vel.z, 1.0F
            ));
        }
        synchronized (PROJECTILES) {
            PROJECTILES.add(new ActiveArrowProj(level, caster, hitStart, vel, hitRadius, pierce, maxTicks, key, onHit, onTick, onBlock));
        }
    }

    private static void spawnDustSphere(ServerLevel level, Vec3 center, double radius, int count, ParticleOptions p) {
        for (int i = 0; i < count; i++) {
            double theta = level.random.nextDouble() * Math.PI * 2.0D;
            double phi = Math.acos(2.0D * level.random.nextDouble() - 1.0D);
            double x = center.x + radius * Math.sin(phi) * Math.cos(theta);
            double y = center.y + radius * Math.cos(phi);
            double z = center.z + radius * Math.sin(phi) * Math.sin(theta);
            emit(level, p, x, y, z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    // ==================== 7 AWAKENED ARCHER SKILLS ====================

    /** 1. Ambush (Common) — 8s emerald gale stance: all bow shots fire Awakened Arrow models until duration expires. */
    public static void castAmbush(ServerPlayer player, ServerLevel level) {
        AMBUSH_READY_UNTIL.put(player.getUUID(), level.getGameTime() + AMBUSH_DURATION_TICKS);
        Vec3 pos = player.position();
        playSound(level, pos.x, pos.y, pos.z, "first_hit", 0.82F, 1.12F);
        playSound(level, pos.x, pos.y, pos.z, "arrow_shoot_whoosh", 0.55F, 1.25F);
        vfxAttached(level, "vfx_first_hit_impact", "animation", player, 1.05D, 0.90F, 0.65F, 1.15F, true);
        // Opening ground gale ring
        for (int i = 0; i < 20; i++) {
            double ang = (Math.PI * 2.0D * i) / 20.0D;
            emit(level, DUST_AMBUSH, pos.x + Math.cos(ang) * 1.15D, pos.y + 0.15D, pos.z + Math.sin(ang) * 1.15D,
                    1, 0.0D, 0.08D, 0.0D, 0.02D);
        }
        emit(level, ParticleTypes.END_ROD, pos.x, pos.y + 1.0D, pos.z, 8, 0.45D, 0.55D, 0.45D, 0.04D);
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal("✦ Ambush Active (8s)").withStyle(net.minecraft.ChatFormatting.GREEN), true);
    }

    /** Fires an Awakened Archer model arrow when the player shoots any bow while Ambush is active. */
    public static void fireAmbushArrow(ServerPlayer player, ServerLevel level, Vec3 eye, Vec3 dir, float power) {
        Vec3 norm = dir.normalize();
        float yaw = yawFromDir(norm);
        float p = Math.max(0.45F, Math.min(1.0F, power));
        playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.78F, 1.05F + level.random.nextFloat() * 0.15F);
        vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(norm.scale(1.45D)), yaw, 0.66F, 0.42F, 1.4F, true);
        final int[] ticks = {0};
        spawnArrowProjectile(level, player, eye, norm, 1.75D, 2.25D,
                "shoot", 0.64F, 0.85D, false, 30, true,
                t -> applyDamage(level, player, t, 0.85D * p, 0.22D, 0.08D, eye, false),
                pos -> {
                    ticks[0]++;
                    if (ticks[0] % 2 == 0) {
                        emit(level, DUST_AMBUSH_TRAIL, pos.x, pos.y, pos.z, 2, 0.08D, 0.08D, 0.08D, 0.0D);
                    }
                },
                hit -> emit(level, DUST_AMBUSH, hit.x, hit.y, hit.z, 6, 0.15D, 0.15D, 0.15D, 0.02D));
    }

    /** 2. Evasive Shot (Rare) — detached back-roll smoke & arrow burst + leap back + 3 crisp twin-arrow volleys. */
    public static void castEvasiveShot(ServerPlayer player, ServerLevel level) {
        Vec3 dir = aimOrBodyDir(player);
        alignBodyYaw(player, dir);
        float yaw = yawFromDir(dir);
        Vec3 start = player.position();
        Vec3 floor = snapFloor(level, player, start.x, start.y, start.z);

        // evasive_shot_1 has root offset y=-14u (-0.875 blocks) -> raise +0.90 so smoke sits flush on the floor.
        // evasive_shot_arrows has h_bone1 angled -30.1° downward -> spawn at chest/jump height (+1.35) detached from player.
        vfxFlipbook(level, "evasive_shot", "back_roll", floor.add(0.0D, 0.90D, 0.0D), yaw, 0.65F, 0.50F, 1.0F, 8, 1);
        vfx(level, "evasive_shot_arrows", "evasive_shot", start.add(0.0D, 1.35D, 0.0D), yaw, 0.72F, 1.45F, 1.15F, true);
        playSound(level, start.x, start.y, start.z, "arrow_shoot_whoosh", 0.80F, 1.05F);
        ServerPlayerPatch esPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (esPatch != null) {
            esPatch.playAnimationSynchronized(Animations.MORTIS_BOW_AUTO1, 0.05F);
        }

        player.setDeltaMovement(-dir.x * 0.92D, 0.30D, -dir.z * 0.92D);
        player.hurtMarked = true;

        for (int volley = 0; volley < 3; volley++) {
            int delay = 4 + volley * 4;
            schedule(delay, () -> {
                if (!player.isAlive()) return;
                Vec3 f = aimOrBodyDir(player);
                alignBodyYaw(player, f);
                Vec3 eye = player.position().add(0.0D, 1.32D, 0.0D);
                float vyaw = yawFromDir(f);
                playBowShotRecoil(player);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.45D)), vyaw, 0.65F, 0.42F, 1.4F, true);
                playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.70F, 0.95F + level.random.nextFloat() * 0.2F);

                for (int side : new int[]{-1, 1}) {
                    double deg = side * (2.5D + level.random.nextDouble() * 1.5D);
                    Vec3 sDir = f.yRot((float) Math.toRadians(deg));
                    spawnArrowProjectile(level, player, eye, sDir, 1.75D, 2.05D,
                            "shoot", 0.56F, 0.75D, false, 28, true,
                            t -> applyDamage(level, player, t, 0.35D, 0.12D, 0.08D, eye, false),
                            null, null);
                }
            });
        }
    }

    /** 3. Blasting Combo (Rare) — 3-charge combo: shots 1-3 roll-dash & fire; the 3rd press automatically chains into the leaping explosive arrow slam finisher! */
    public static void castBlastingCombo(ServerPlayer player, ServerLevel level) {
        long now = level.getGameTime();
        UUID id = player.getUUID();
        int stage = BLASTING_EXPIRE.getOrDefault(id, 0L) > now ? BLASTING_STAGE.getOrDefault(id, 0) : 0;
        if (stage > 2) stage = 0;
        BLASTING_EXPIRE.put(id, now + 200L);

        Vec3 dir = aimOrBodyDir(player);
        alignBodyYaw(player, dir);
        float yaw = yawFromDir(dir);
        Vec3 pos = player.position();
        Vec3 side = new Vec3(-dir.z, 0.0D, dir.x); // horizontal strafe left

        // Real roll-dash impulse matching each combo stage
        if (stage == 1) {
            player.setDeltaMovement(side.x * 0.52D, 0.14D, side.z * 0.52D);
        } else {
            player.setDeltaMovement(-dir.x * 0.46D, 0.14D, -dir.z * 0.46D);
        }
        player.hurtMarked = true;

        vfxFlipbook(level, "quick_dash_vfx", stage == 1 ? "side_roll" : "back_roll",
                snapFloor(level, player, pos.x, pos.y, pos.z), yaw, 0.85F, 0.45F, 1.0F, 8, 1);
        playSound(level, pos.x, pos.y, pos.z, "arrow_shoot_whoosh", 0.70F, 1.0F + stage * 0.08F);
        ServerPlayerPatch bcPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (bcPatch != null) {
            bcPatch.playAnimationSynchronized(stage == 0 ? Animations.MORTIS_BOW_AUTO1
                    : (stage == 1 ? Animations.MORTIS_BOW_AUTO2 : Animations.MORTIS_BOW_AUTO3), 0.05F);
        }

        // Fire roll-dash arrow (stage 0, 1, or 2)
        schedule(3, () -> {
            if (!player.isAlive()) return;
            Vec3 f = aimOrBodyDir(player);
            alignBodyYaw(player, f);
            Vec3 eye = player.position().add(0.0D, 1.32D, 0.0D);
            float vyaw = yawFromDir(f);
            playBowShotRecoil(player);
            vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.45D)), vyaw, 0.68F, 0.42F, 1.4F, true);
            playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.75F, 0.92F + level.random.nextFloat() * 0.18F);
            spawnArrowProjectile(level, player, eye, f, 1.75D, 2.15D,
                    "shoot", 0.64F, 0.85D, false, 30, true,
                    t -> applyDamage(level, player, t, 0.65D, 0.18D, 0.10D, eye, false),
                    null, null);
        });

        if (stage < 2) {
            BLASTING_STAGE.put(id, stage + 1);
        } else {
            // 3rd press automatically chains into Stage 4 Finisher: leap back + mid-air bow charge + explosive arrow slam!
            BLASTING_STAGE.put(id, 0);
            schedule(8, () -> {
                if (!player.isAlive()) return;
                Vec3 finDir = aimOrBodyDir(player);
                alignBodyYaw(player, finDir);
                float finYaw = yawFromDir(finDir);
                Vec3 finPos = player.position();
                vfxFlipbook(level, "quick_dash_vfx", "jump", snapFloor(level, player, finPos.x, finPos.y, finPos.z), finYaw, 0.90F, 0.50F, 1.0F, 8, 1);
                player.setDeltaMovement(-finDir.x * 0.44D, 0.40D, -finDir.z * 0.44D);
                player.hurtMarked = true;
                playSound(level, finPos.x, finPos.y, finPos.z, "charge", 0.80F, 1.0F);
                ServerPlayerPatch finPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
                if (finPatch != null) {
                    finPatch.playAnimationSynchronized(Animations.MORTIS_BOW_AUTO1, 0.05F);
                }

                schedule(4, () -> {
                    if (!player.isAlive()) return;
                    vfxAttached(level, "vfx_shot_charging", "charging_and_shoot", player, 0.15D, 0.85F, 0.88F, 1.5F, true);
                });
                schedule(12, () -> {
                    if (!player.isAlive()) return;
                    Vec3 f = aimOrBodyDir(player);
                    alignBodyYaw(player, f);
                    Vec3 eye = player.position().add(0.0D, 1.38D, 0.0D);
                    playSound(level, eye.x, eye.y, eye.z, "charge_shot", 0.88F, 1.0F);
                    playBowShotRecoil(player);
                    player.setDeltaMovement(-f.x * 0.45D, 0.08D, -f.z * 0.45D);
                    player.hurtMarked = true;
                    spawnArrowProjectile(level, player, eye, f, 1.95D, 2.25D,
                            "shoot_shaking", 0.82F, 1.1D, false, 32, true,
                            t -> explodeBlastingFinisher(level, player, t.position(), eye),
                            null,
                            hit -> explodeBlastingFinisher(level, player, hit, eye));
                });
            });
        }
    }

    private static void explodeBlastingFinisher(ServerLevel level, ServerPlayer player, Vec3 hit, Vec3 origin) {
        Vec3 floor = snapFloor(level, player, hit.x, hit.y, hit.z);
        vfx(level, "vfx_shot_charging", "shoot_impact", floor, player.getYRot(), 0.95F, 0.88F, 1.0F, true);
        vfx(level, "vfx_sod_rubble", "rub1", floor, level.random.nextFloat() * 360.0F, 0.85F, 1.5F, 1.0F, true);
        playSound(level, floor.x, floor.y, floor.z, "ground", 0.78F, 0.95F);
        shake(level, floor, 0.11F, 0.16F);
        AABB box = new AABB(floor.x - 4.8D, floor.y - 1.5D, floor.z - 4.8D, floor.x + 4.8D, floor.y + 3.0D, floor.z + 4.8D);
        for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.getTags().contains(VFX_TAG))) {
            t.igniteForSeconds(3.0F);
            applyDamage(level, player, t, 1.30D, 0.25D, 0.34D, origin, false);
        }
    }

    /** 4. Rapid Arrows (Epic) — 4 crisp rapid shots -> fiery charge sphere -> 3 piercing orange arrows! */
    public static void castRapidArrows(ServerPlayer player, ServerLevel level) {
        ServerPlayerPatch raPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (raPatch != null) {
            raPatch.playAnimationSynchronized(Animations.MORTIS_BOW_AUTO3, 0.06F);
        }
        for (int i = 0; i < 4; i++) {
            schedule(i * 3, () -> {
                if (!player.isAlive()) return;
                Vec3 f = aimOrBodyDir(player);
                alignBodyYaw(player, f);
                Vec3 eye = player.position().add(0.0D, 1.32D, 0.0D);
                float yaw = yawFromDir(f);
                playBowShotRecoil(player);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.45D)), yaw, 0.65F, 0.42F, 1.4F, true);
                playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.70F, 1.2F + level.random.nextFloat() * 0.12F);
                spawnArrowProjectile(level, player, eye, f, 1.75D, 2.10D,
                        "shoot", 0.58F, 0.85D, false, 30, true,
                        t -> applyDamage(level, player, t, 0.35D, 0.10D, 0.04D, eye, false),
                        null, null);
            });
        }

        // Compressing golden-crimson sphere charge (ticks 12..18)
        schedule(12, () -> {
            if (!player.isAlive()) return;
            playBowAimCharge(player, 10);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.65F, 0.85F);
            for (int r = 0; r < 6; r++) {
                double rad = 2.4D - r * 0.34D;
                schedule(r, () -> {
                    if (!player.isAlive()) return;
                    spawnDustSphere(level, player.position().add(0.0D, 1.1D, 0.0D), rad, 18, DUST_CHARGE_FIRE);
                });
            }
        });

        // 3 heavy piercing orange arrows (ticks 19, 24, 29)
        for (int p = 0; p < 3; p++) {
            schedule(19 + p * 5, () -> {
                if (!player.isAlive()) return;
                Vec3 f = aimOrBodyDir(player);
                alignBodyYaw(player, f);
                Vec3 eye = player.position().add(0.0D, 1.35D, 0.0D);
                float yaw = yawFromDir(f);
                playBowShotRecoil(player);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.50D)), yaw, 0.88F, 0.45F, 1.4F, true);
                playSound(level, eye.x, eye.y, eye.z, "rapid_fire", 0.82F, 0.95F + level.random.nextFloat() * 0.15F);
                shake(level, eye, 0.06F, 0.10F);
                spawnArrowProjectile(level, player, eye, f, 1.90D, 2.35D,
                        "shoot2", 0.78F, 1.05D, true, 30, true,
                        t -> {
                            t.igniteForSeconds(3.0F);
                            applyDamage(level, player, t, 0.75D, 0.40D, 0.10D, eye, false);
                        },
                        null, null);
            });
        }
    }

    /** 5. Volley of Arrows (Epic) — bow draw + rapid burst + exact straight-aligned 5-arrow fan (NO duplicate arrow models!). */
    public static void castVolleyOfArrows(ServerPlayer player, ServerLevel level) {
        Vec3 dir = aimOrBodyDir(player);
        // Flatten horizontally so animation2 & hitboxes stay locked straight ahead
        Vec3 flat = new Vec3(dir.x, 0.0D, dir.z);
        if (flat.lengthSqr() < 1.0E-4D) flat = new Vec3(0.0D, 0.0D, 1.0D);
        final Vec3 castDir = flat.normalize();
        alignBodyYaw(player, castDir);
        float yaw = yawFromDir(castDir);
        Vec3 pos = player.position();

        // Stationary charge VFX aligned cleanly at chest height (arrow_volley bones sit at +17u = +1.06 blocks)
        vfx(level, "vfx_volley_of_arrow", "animation3", pos.add(0.0D, 0.30D, 0.0D), yaw, 0.85F, 1.25F, 1.0F, true);
        ServerPlayerPatch voPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (voPatch != null) {
            voPatch.playAnimationSynchronized(Animations.MORTIS_BOW_AUTO2, 0.06F);
        }
        for (int i = 0; i < 3; i++) {
            schedule(2 + i * 2, () -> playSound(level, player.getX(), player.getY(), player.getZ(), "rapid_fire", 0.65F, 0.95F + level.random.nextFloat() * 0.15F));
        }

        // Short close burst (tick 7)
        schedule(7, () -> {
            if (!player.isAlive()) return;
            Vec3 center = player.position().add(castDir.scale(3.6D)).add(0.0D, 1.0D, 0.0D);
            AABB box = new AABB(center.x - 4.0D, center.y - 1.5D, center.z - 4.0D, center.x + 4.0D, center.y + 2.5D, center.z + 4.0D);
            for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.getTags().contains(VFX_TAG))) {
                applyDamage(level, player, t, 0.55D, 0.35D, 0.08D, player.position(), false);
            }
        });

        schedule(13, () -> playSound(level, player.getX(), player.getY(), player.getZ(), "charge", 0.72F, 1.05F));

        // 5-arrow fan blast (tick 25) — animation2 already renders ALL fanned arrows cleanly along castDir!
        schedule(25, () -> {
            if (!player.isAlive()) return;
            alignBodyYaw(player, castDir);
            Vec3 eye = player.position().add(0.0D, 1.32D, 0.0D);
            Vec3 fanOrigin = player.position().add(0.0D, 0.28D, 0.0D).subtract(castDir.scale(0.8D));
            vfx(level, "vfx_volley_of_arrow", "animation2", fanOrigin, yaw, 0.95F, 0.60F, 1.0F, true);
            playSound(level, eye.x, eye.y, eye.z, "arrow_fan", 0.92F, 0.95F + level.random.nextFloat() * 0.1F);
            playBowShotRecoil(player);
            shake(level, eye, 0.10F, 0.14F);

            for (int deg : new int[]{0, -20, 20, -40, 40}) {
                Vec3 sDir = castDir.yRot((float) Math.toRadians(deg));
                // Invisible swept hitboxes aligned 1:1 with animation2's built-in arrows (zero visual clutter!)
                spawnArrowProjectile(level, player, eye, sDir, 0.0D, 2.20D,
                        "shoot", 1.0F, 1.05D, true, 12, false,
                        t -> applyDamage(level, player, t, 0.70D, 0.85D, 0.15D, eye, true),
                        null, null);
            }
        });
    }

    /** 6. Piercing Skyfall (Legendary) — fire skyward volley, then crisp falling arrows with subtle grounded pools! */
    public static void castPiercingSkyfall(ServerPlayer player, ServerLevel level) {
        Vec3 rawDir = aimOrBodyDir(player);
        Vec3 flat = new Vec3(rawDir.x, 0.0D, rawDir.z);
        final Vec3 dir = flat.lengthSqr() > 1.0E-4D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        alignBodyYaw(player, dir);
        float yaw = yawFromDir(dir);
        Vec3 start = player.position();

        // firing_multiple_arrows has root y=-10u (-0.625) & scale 1.8 -> spawn at +1.15 with 0.72 scale
        vfx(level, "piercing_skyfall", "firing_multiple_arrows", start.add(0.0D, 1.15D, 0.0D), yaw, 0.72F, 1.1F, 1.0F, true);
        ServerPlayerPatch psPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (psPatch != null) {
            psPatch.playAnimationSynchronized(Animations.MORTIS_BOW_AUTO1, 0.06F);
        }
        for (int i = 0; i < 6; i++) {
            schedule(i * 2, () -> playSound(level, player.getX(), player.getY(), player.getZ(), "arrow_shoot", 0.60F, 0.95F + level.random.nextFloat() * 0.2F));
        }

        // Travelling skyfall bombardment (starts tick 20)
        for (int step = 0; step < 12; step++) {
            final int s = step;
            schedule(20 + step * 3, () -> {
                if (!player.isAlive()) return;
                Vec3 center = start.add(dir.scale(4.5D + s * 2.8D));
                Vec3 floor = snapFloor(level, player, center.x, center.y, center.z);
                playSound(level, floor.x, floor.y, floor.z, "arrow_shoot_whoosh", 0.62F, 0.9F + level.random.nextFloat() * 0.2F);

                for (int r = 0; r < 2; r++) {
                    double ox = (level.random.nextDouble() - 0.5D) * 6.8D;
                    double oz = (level.random.nextDouble() - 0.5D) * 6.8D;
                    Vec3 drop = snapFloor(level, player, floor.x + ox, floor.y, floor.z + oz);
                    String rainAnim = "arrow_rain_" + (1 + level.random.nextInt(10));
                    broadcast(level, drop, new SPPlayBbModelVfx(
                            BASE + "piercing_skyfall.bbmodel", rainAnim,
                            drop.x, drop.y, drop.z, 0.0D,
                            level.random.nextFloat() * 360.0F, 1.15F, 1.45F, 1.0F, -1,
                            0, 1, "trail", 0.25F, true, ""
                    ));
                }

                schedule(4, () -> {
                    playSound(level, floor.x, floor.y, floor.z, "ground", 0.40F, 0.85F + level.random.nextFloat() * 0.25F);
                    AABB box = new AABB(floor.x - 4.8D, floor.y - 1.5D, floor.z - 4.8D, floor.x + 4.8D, floor.y + 3.0D, floor.z + 4.8D);
                    for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                            e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.getTags().contains(VFX_TAG))) {
                        applyDamage(level, player, t, 0.55D, 0.14D, 0.10D, floor, false);
                    }
                });
            });
        }
    }

    /** 7. Shot of Destruction (Legendary) — clean draw charge + piercing beam arrow carving rubble trail + gentle shake! */
    public static void castShotOfDestruction(ServerPlayer player, ServerLevel level) {
        final Vec3 castDir = aimOrBodyDir(player);
        alignBodyYaw(player, castDir);
        Vec3 start = player.position();

        // Exact ModelEngine animation name typo "chrage" (2.35s); allef_partical sits at y=+21u (+1.31 blocks) already
        vfxAttached(level, "vfx_shot_of_destruction", "chrage", player, 0.05D, 0.78F, 1.95F, 1.20F, true);
        playSound(level, start.x, start.y, start.z, "charge", 0.85F, 0.72F);
        // Mixamo Shooting Arrow (synced so full draw releases at exact tick 30 / 1.50s!)
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch != null) {
            patch.playAnimationSynchronized(Animations.MIXAMO_SHOOTING_ARROW_SOD, 0.08F);
        }

        for (int i = 0; i < 6; i++) {
            double rad = 3.0D - i * 0.40D;
            schedule(i * 4, () -> {
                if (!player.isAlive()) return;
                spawnDustSphere(level, player.position().add(0.0D, 1.2D, 0.0D), rad, 18, DUST_SOD_CHARGE);
            });
        }

        // Fire destruction beam arrow at tick 30 along the EXACT initial castDir matching the animation!
        schedule(30, () -> {
            if (!player.isAlive()) return;
            Vec3 f = castDir;
            alignBodyYaw(player, f);
            Vec3 eye = player.position().add(0.0D, 1.35D, 0.0D);
            Vec3 visStart = eye.add(f.scale(1.95D));
            float vyaw = yawFromDir(f);
            playSound(level, eye.x, eye.y, eye.z, "strong_arrow", 0.92F, 0.95F);
            shake(level, eye, 0.14F, 0.20F);

            String key = "aa_sod_" + (NEXT_KEY_ID++);
            Vec3 vel = f.scale(2.25D);
            // Note: arrow_destruction already has an internal 1.7x scale keyframe, so 0.80F -> ~1.36x sleek beam
            // Hide `allef_stone` on the flying arrow so stones don't float attached to it (floor trail uses vfx_sod_rubble)
            broadcast(level, visStart, new SPPlayBbModelVfx(
                    BASE + "vfx_shot_of_destruction.bbmodel", "arrow_destruction",
                    visStart.x, visStart.y, visStart.z, 0.0D,
                    vyaw, 0.80F, 1.65F, 1.0F, -1,
                    0, 1, "allef_stone", 0.0F, true, key,
                    (float) vel.x, (float) vel.y, (float) vel.z, 1.0F
            ));

            final int[] tickCounter = {0};
            synchronized (PROJECTILES) {
                PROJECTILES.add(new ActiveArrowProj(level, player, eye.add(f.scale(0.8D)), vel, 2.2D, true, 24, key,
                        t -> applyDamage(level, player, t, 1.75D, 1.05D, 0.30D, eye, true),
                        pos -> {
                            tickCounter[0]++;
                            if (tickCounter[0] % 2 == 0) {
                                Vec3 floor = snapFloor(level, player, pos.x, pos.y, pos.z);
                                String rub = "rub" + (1 + level.random.nextInt(4));
                                vfx(level, "vfx_sod_rubble", rub, floor, level.random.nextFloat() * 360.0F, 0.88F, 2.0F, 1.0F, true);
                                schedule(32, () -> vfx(level, "vfx_sod_rubble", "remove", floor, 0.0F, 0.88F, 0.7F, 1.0F, true));
                                emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, floor.x, floor.y + 0.3D, floor.z, 3, 0.5D, 0.2D, 0.5D, 0.03D);
                                playSound(level, floor.x, floor.y, floor.z, "rubble_path", 0.48F, 0.65F + level.random.nextFloat() * 0.25F);
                            }
                        },
                        hit -> {
                            Vec3 floor = snapFloor(level, player, hit.x, hit.y, hit.z);
                            vfx(level, "vfx_sod_rubble", "rub1", floor, level.random.nextFloat() * 360.0F, 1.05F, 2.2F, 1.0F, true);
                            shake(level, floor, 0.14F, 0.20F);
                        }));
            }
        });
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        List<ScheduledTask> due = null;
        synchronized (TASKS) {
            if (!TASKS.isEmpty()) {
                Iterator<ScheduledTask> it = TASKS.iterator();
                while (it.hasNext()) {
                    ScheduledTask t = it.next();
                    if (--t.ticksLeft <= 0) {
                        if (due == null) due = new ArrayList<>();
                        due.add(t);
                        it.remove();
                    }
                }
            }
        }
        if (due != null) {
            for (ScheduledTask t : due) {
                t.action.run();
            }
        }
        synchronized (PROJECTILES) {
            PROJECTILES.removeIf(ActiveArrowProj::step);
        }

        // Maintain live emerald gale helix aura on players in Ambush state & emit clean fade-out on expiry
        if (!AMBUSH_READY_UNTIL.isEmpty()) {
            var playerList = event.getServer().getPlayerList();
            Iterator<Map.Entry<UUID, Long>> ait = AMBUSH_READY_UNTIL.entrySet().iterator();
            while (ait.hasNext()) {
                Map.Entry<UUID, Long> entry = ait.next();
                ServerPlayer sp = playerList.getPlayer(entry.getKey());
                if (sp == null || !sp.isAlive() || !(sp.level() instanceof ServerLevel sl)) {
                    ait.remove();
                    continue;
                }
                long now = sl.getGameTime();
                if (now >= entry.getValue()) {
                    ait.remove();
                    playSound(sl, sp.getX(), sp.getY() + 1.0D, sp.getZ(), "arrow_shoot_whoosh", 0.35F, 1.45F);
                    emit(sl, DUST_AMBUSH_TRAIL, sp.getX(), sp.getY() + 1.0D, sp.getZ(), 10, 0.45D, 0.55D, 0.45D, 0.03D);
                    sp.sendSystemMessage(net.minecraft.network.chat.Component.literal("Ambush ended").withStyle(net.minecraft.ChatFormatting.GRAY), true);
                    continue;
                }
                // Silky double-helix emerald wind ribbons swirling around the archer
                double angle = now * 0.38D;
                for (int strand = 0; strand < 2; strand++) {
                    double a = angle + strand * Math.PI;
                    double r = 0.68D;
                    double hy = 0.35D + ((now * 0.09D + strand * 0.85D) % 1.45D);
                    emit(sl, DUST_AMBUSH_TRAIL,
                            sp.getX() + Math.cos(a) * r,
                            sp.getY() + hy,
                            sp.getZ() + Math.sin(a) * r,
                            1, 0.0D, 0.02D, 0.0D, 0.0D);
                }
                if (now % 4 == 0) {
                    emit(sl, ParticleTypes.END_ROD, sp.getX() + (sl.random.nextDouble() - 0.5D) * 0.9D,
                            sp.getY() + 0.4D + sl.random.nextDouble() * 1.3D,
                            sp.getZ() + (sl.random.nextDouble() - 0.5D) * 0.9D,
                            1, 0.0D, 0.03D, 0.0D, 0.01D);
                }
                if (now % 16 == 0) {
                    for (int i = 0; i < 12; i++) {
                        double ang = (Math.PI * 2.0D * i) / 12.0D;
                        emit(sl, DUST_AMBUSH_TRAIL, sp.getX() + Math.cos(ang) * 0.95D, sp.getY() + 0.12D,
                                sp.getZ() + Math.sin(ang) * 0.95D, 1, 0.0D, 0.04D, 0.0D, 0.01D);
                    }
                }
            }
        }
    }
}
