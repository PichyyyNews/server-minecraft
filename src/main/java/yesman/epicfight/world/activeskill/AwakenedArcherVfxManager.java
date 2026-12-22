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
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.network.server.SPStopBbModelVfx;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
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
 * Awakened Archer (samus2002) — all 7 skills faithfully ported with:
 * - 144Hz client-side velocity integration (zero ArmorStand teleporting)
 * - Exact .bbmodel animation names & 8-frame flipbooks (quick_dash_vfx, evasive_shot)
 * - First-Hit Ambush bonus (+50% dmg + vfx_first_hit_impact + sound)
 * - Physical ATK scaling (scales cleanly with Starter Bow / Mortis / STR / Crit!)
 * - Proper bow animations (EFBowAnimations + BIPED_BOW_AIM / BIPED_BOW_SHOT)
 * - GroundedLightPoolRenderer emerald-lime gale light pools & bouncing sparks
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class AwakenedArcherVfxManager {
    private static final String BASE = "bbmodels/awakened_archer/";
    private static final String VFX_TAG = "epicfight_vfx_anchor";
    private static final double SYNC_RADIUS_SQ = 72.0D * 72.0D;

    private static final DustColorTransitionOptions DUST_AMBUSH = dust(0xE4FF84, 0x49B800, 0.70F);
    private static final DustColorTransitionOptions DUST_CHARGE_FIRE = dust(0xFFBA3B, 0xA80600, 0.85F);
    private static final DustColorTransitionOptions DUST_SOD_CHARGE = dust(0xDEFF6B, 0x2F9E00, 1.05F);

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<ActiveArrowProj> PROJECTILES = new ArrayList<>();

    private static final Map<UUID, Long> AMBUSH_READY_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> BLASTING_STAGE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> BLASTING_EXPIRE = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<UUID>> FIRST_HIT_MARKED = new ConcurrentHashMap<>();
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
        int tickCount = 0;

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
            this.tickCount++;
            Vec3 next = this.pos.add(this.velPerTick);

            // Check block collision
            BlockHitResult bhr = this.level.clip(new ClipContext(
                    this.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.caster));
            if (bhr.getType() == HitResult.Type.BLOCK) {
                Vec3 hitPos = bhr.getLocation();
                if (this.onBlockHit != null) this.onBlockHit.accept(hitPos);
                stopVfx();
                return true;
            }

            if (this.onTick != null) this.onTick.accept(next);

            // Check living entities along swept segment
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

    private static void shake(ServerLevel level, Vec3 pos, float intensity, int durationTicks) {
        SPCameraShake pkt = new SPCameraShake(intensity, durationTicks);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 24.0D * 24.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void vfx(ServerLevel level, String model, String anim, Vec3 pos, float yaw,
                            float scale, float durationSec, float speed, int followEntityId) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                BASE + model + ".bbmodel", anim, pos.x, pos.y, pos.z, 0.0D,
                yaw, scale, durationSec, speed, followEntityId
        ));
    }

    private static void vfxFlipbook(ServerLevel level, String prefix, String anim, Vec3 pos, float yaw,
                                    float scale, float durationSec, float speed, int frames, int ticksPerFrame) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, 0.0D,
                yaw, scale, durationSec, speed, -1,
                frames, ticksPerFrame, "", -1.0F, false, ""
        ));
    }

    private static void playBowAnim(ServerPlayer player, boolean shot) {
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch == null) return;
        if (shot && EFBowAnimations.BOW_AUTO1 != null) {
            patch.playAnimationSynchronized(EFBowAnimations.BOW_AUTO1, 0.08F);
        } else if (!shot && Animations.BIPED_BOW_AIM != null) {
            patch.playAnimationSynchronized(Animations.BIPED_BOW_AIM, 0.08F);
        }
    }

    private static Vec3 flatDir(ServerPlayer player) {
        float[] aim = EFBowAnimations.getBowAim(player.getUUID());
        if (aim != null) {
            return Vec3.directionFromRotation(aim[1], aim[0]).normalize();
        }
        Vec3 f = Vec3.directionFromRotation(0.0F, player.yBodyRot);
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
        boolean ambushBonus = AMBUSH_READY_UNTIL.getOrDefault(caster.getUUID(), 0L) > now;
        if (ambushBonus) {
            AMBUSH_READY_UNTIL.remove(caster.getUUID());
        }
        Set<UUID> marked = FIRST_HIT_MARKED.computeIfAbsent(caster.getUUID(), k -> new HashSet<>());
        boolean isFirstHit = ambushBonus || marked.add(target.getUUID());

        float dmg = ActiveSkillDamage.melee(caster, ratio * (isFirstHit ? 1.50D : 1.0D));
        target.invulnerableTime = 0;
        target.hurt(caster.damageSources().playerAttack(caster), dmg);

        if (isFirstHit) {
            vfx(level, "vfx_first_hit_impact", "animation", target.position().add(0.0D, 0.1D, 0.0D),
                    yawFromDir(target.position().subtract(fromPos)), 1.0F, 0.65F, 1.2F, -1);
            playSound(level, target.getX(), target.getY(), target.getZ(), "first_hit", 0.75F,
                    0.95F + level.random.nextFloat() * 0.15F);
            emit(level, DUST_AMBUSH, target.getX(), target.getY() + 1.1D, target.getZ(), 10, 0.35D, 0.45D, 0.35D, 0.02D);
        } else {
            emit(level, ParticleTypes.CRIT, target.getX(), target.getY() + 1.1D, target.getZ(), 5, 0.25D, 0.3D, 0.25D, 0.05D);
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.65F, 1.1F);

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
            LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
            if (ep != null) {
                ep.applyStun(StunType.LONG, 2.0F);
            }
        }
    }

    private static void spawnArrowProjectile(ServerLevel level, ServerPlayer caster, Vec3 start, Vec3 dir,
                                             double speedPerTick, String animState, float scale,
                                             double hitRadius, boolean pierce, int maxTicks,
                                             Consumer<LivingEntity> onHit, Consumer<Vec3> onTick, Consumer<Vec3> onBlock) {
        Vec3 norm = dir.normalize();
        Vec3 vel = norm.scale(speedPerTick);
        float yaw = yawFromDir(norm);
        String key = "aa_proj_" + (NEXT_KEY_ID++);
        broadcast(level, start, new SPPlayBbModelVfx(
                BASE + "vfx_awakened_arrow.bbmodel", animState,
                start.x, start.y, start.z, 0.0D,
                yaw, scale, maxTicks / 20.0F, 1.0F, -1,
                0, 1, "", -1.0F, false, key,
                (float) vel.x, (float) vel.y, (float) vel.z, 1.0F
        ));
        synchronized (PROJECTILES) {
            PROJECTILES.add(new ActiveArrowProj(level, caster, start, vel, hitRadius, pierce, maxTicks, key, onHit, onTick, onBlock));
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

    /** 1. Ambush (Common) — empowers next archer hit for +50% Ambush strike with green gale aura. */
    public static void castAmbush(ServerPlayer player, ServerLevel level) {
        AMBUSH_READY_UNTIL.put(player.getUUID(), level.getGameTime() + 140L); // 7s window
        Vec3 pos = player.position();
        playSound(level, pos.x, pos.y, pos.z, "first_hit", 0.85F, 1.15F);
        vfx(level, "vfx_first_hit_impact", "animation", pos.add(0.0D, 0.1D, 0.0D), player.yBodyRot, 1.15F, 0.65F, 1.1F, player.getId());
        for (int i = 0; i < 6; i++) {
            int delay = i * 2;
            schedule(delay, () -> {
                if (!player.isAlive()) return;
                emit(level, DUST_AMBUSH, player.getX(), player.getY() + 0.9D, player.getZ(), 8, 0.45D, 0.65D, 0.45D, 0.02D);
            });
        }
    }

    /** 2. Evasive Shot (Rare) — back-roll smoke flipbook + leap back + 3 rapid twin-arrow volleys (6 arrows). */
    public static void castEvasiveShot(ServerPlayer player, ServerLevel level) {
        Vec3 dir = flatDir(player);
        float yaw = yawFromDir(dir);
        Vec3 start = player.position();

        vfxFlipbook(level, "evasive_shot", "back_roll", snapFloor(level, player, start.x, start.y, start.z),
                yaw, 1.0F, 0.45F, 1.0F, 8, 1);
        vfx(level, "evasive_shot_arrows", "evasive_shot", start.add(0.0D, 0.85D, 0.0D), yaw, 1.0F, 1.2F, 1.1F, player.getId());
        playSound(level, start.x, start.y, start.z, "arrow_shoot_whoosh", 0.85F, 1.05F);

        player.setDeltaMovement(-dir.x * 0.95D, 0.34D, -dir.z * 0.95D);
        player.hurtMarked = true;
        playBowAnim(player, true);

        for (int volley = 0; volley < 3; volley++) {
            int delay = 4 + volley * 4;
            schedule(delay, () -> {
                if (!player.isAlive()) return;
                Vec3 f = flatDir(player);
                Vec3 eye = player.position().add(0.0D, 1.35D, 0.0D);
                float vyaw = yawFromDir(f);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.2D)), vyaw, 0.72F, 0.45F, 1.4F, -1);
                playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.75F, 0.95F + level.random.nextFloat() * 0.2F);

                for (int side : new int[]{-1, 1}) {
                    double deg = side * (2.0D + level.random.nextDouble() * 2.5D);
                    Vec3 sDir = f.yRot((float) Math.toRadians(deg));
                    spawnArrowProjectile(level, player, eye.add(sDir.scale(0.5D)), sDir, 1.95D,
                            "shoot", 1.0F, 0.75D, false, 30,
                            t -> applyDamage(level, player, t, 0.65D, 0.12D, 0.08D, eye, false),
                            null, null);
                }
            });
        }
    }

    /** 3. Blasting Combo (Rare) — 4-stage combo: stages 1-3 roll-dash & shoot; stage 4 leap, charge, explosive slam! */
    public static void castBlastingCombo(ServerPlayer player, ServerLevel level) {
        long now = level.getGameTime();
        UUID id = player.getUUID();
        int stage = BLASTING_EXPIRE.getOrDefault(id, 0L) > now ? BLASTING_STAGE.getOrDefault(id, 0) : 0;
        BLASTING_EXPIRE.put(id, now + 200L);

        Vec3 dir = flatDir(player);
        float yaw = yawFromDir(dir);
        Vec3 pos = player.position();

        if (stage < 3) {
            BLASTING_STAGE.put(id, stage + 1);
            vfxFlipbook(level, "quick_dash_vfx", stage == 1 ? "side_roll" : "back_roll",
                    snapFloor(level, player, pos.x, pos.y, pos.z), yaw, 1.0F, 0.45F, 1.0F, 8, 1);
            playSound(level, pos.x, pos.y, pos.z, "arrow_shoot_whoosh", 0.7F, 1.0F + stage * 0.08F);
            playBowAnim(player, true);

            schedule(4, () -> {
                if (!player.isAlive()) return;
                Vec3 f = flatDir(player);
                Vec3 eye = player.position().add(0.0D, 1.35D, 0.0D);
                float vyaw = yawFromDir(f);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.3D)), vyaw, 0.75F, 0.45F, 1.4F, -1);
                playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.8F, 0.92F + level.random.nextFloat() * 0.18F);
                spawnArrowProjectile(level, player, eye.add(f.scale(0.5D)), f, 2.05D,
                        "shoot", 1.05F, 0.85D, false, 32,
                        t -> applyDamage(level, player, t, 0.95D, 0.18D, 0.10D, eye, false),
                        null, null);
            });
        } else {
            // Stage 4 Finisher: Jump back + hover charge + explosive arrow + rubble impact
            BLASTING_STAGE.put(id, 0);
            vfxFlipbook(level, "quick_dash_vfx", "jump", snapFloor(level, player, pos.x, pos.y, pos.z), yaw, 1.05F, 0.5F, 1.0F, 8, 1);
            player.setDeltaMovement(-dir.x * 0.45D, 0.42D, -dir.z * 0.45D);
            player.hurtMarked = true;
            playSound(level, pos.x, pos.y, pos.z, "charge", 0.85F, 1.0F);
            playBowAnim(player, false);

            schedule(5, () -> {
                if (!player.isAlive()) return;
                Vec3 f = flatDir(player);
                Vec3 chargePos = player.position().add(0.0D, 1.45D, 0.0D).add(f.scale(1.1D));
                vfx(level, "vfx_shot_charging", "charging_and_shoot", chargePos, yawFromDir(f), 1.0F, 0.9F, 1.5F, player.getId());
            });
            schedule(12, () -> {
                if (!player.isAlive()) return;
                Vec3 f = flatDir(player);
                Vec3 eye = player.position().add(0.0D, 1.40D, 0.0D);
                playSound(level, eye.x, eye.y, eye.z, "charge_shot", 0.95F, 1.0F);
                playBowAnim(player, true);
                player.setDeltaMovement(-f.x * 0.55D, 0.08D, -f.z * 0.55D);
                player.hurtMarked = true;
                spawnArrowProjectile(level, player, eye.add(f.scale(0.6D)), f, 2.2D,
                        "shoot_shaking", 1.25F, 1.1D, false, 35,
                        t -> explodeBlastingFinisher(level, player, t.position(), eye),
                        null,
                        hit -> explodeBlastingFinisher(level, player, hit, eye));
            });
        }
    }

    private static void explodeBlastingFinisher(ServerLevel level, ServerPlayer player, Vec3 hit, Vec3 origin) {
        Vec3 floor = snapFloor(level, player, hit.x, hit.y, hit.z);
        vfx(level, "vfx_shot_charging", "shoot_impact", floor, player.yBodyRot, 1.1F, 0.9F, 1.0F, -1);
        vfx(level, "vfx_sod_rubble", "rub1", floor, level.random.nextFloat() * 360.0F, 0.9F, 1.5F, 1.0F, -1);
        playSound(level, floor.x, floor.y, floor.z, "ground", 0.85F, 0.95F);
        shake(level, floor, 0.35F, 7);
        AABB box = new AABB(floor.x - 4.8D, floor.y - 1.5D, floor.z - 4.8D, floor.x + 4.8D, floor.y + 3.0D, floor.z + 4.8D);
        for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.getTags().contains(VFX_TAG))) {
            applyDamage(level, player, t, 1.75D, 0.25D, 0.36D, origin, false);
        }
    }

    /** 4. Rapid Arrows (Epic) — 4 rapid shots -> fiery charge sphere -> 3 piercing orange arrows! */
    public static void castRapidArrows(ServerPlayer player, ServerLevel level) {
        playBowAnim(player, true);
        for (int i = 0; i < 4; i++) {
            schedule(i * 3, () -> {
                if (!player.isAlive()) return;
                Vec3 f = flatDir(player);
                Vec3 eye = player.position().add(0.0D, 1.35D, 0.0D);
                float yaw = yawFromDir(f);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.3D)), yaw, 0.72F, 0.45F, 1.4F, -1);
                playSound(level, eye.x, eye.y, eye.z, "arrow_shoot", 0.75F, 1.2F + level.random.nextFloat() * 0.12F);
                spawnArrowProjectile(level, player, eye.add(f.scale(0.5D)), f, 2.05D,
                        "shoot", 1.0F, 0.85D, false, 32,
                        t -> applyDamage(level, player, t, 0.58D, 0.10D, 0.04D, eye, false),
                        null, null);
            });
        }

        // Compressing golden-crimson sphere charge (ticks 12..19)
        schedule(12, () -> {
            if (!player.isAlive()) return;
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.75F, 0.85F);
            for (int r = 0; r < 6; r++) {
                double rad = 3.2D - r * 0.45D;
                schedule(r, () -> {
                    if (!player.isAlive()) return;
                    spawnDustSphere(level, player.position().add(0.0D, 1.1D, 0.0D), rad, 22, DUST_CHARGE_FIRE);
                });
            }
        });

        // 3 heavy piercing orange arrows (ticks 19, 24, 29)
        for (int p = 0; p < 3; p++) {
            schedule(19 + p * 5, () -> {
                if (!player.isAlive()) return;
                Vec3 f = flatDir(player);
                Vec3 eye = player.position().add(0.0D, 1.38D, 0.0D);
                float yaw = yawFromDir(f);
                vfx(level, "vfx_awakened_arrow_impact", "impact", eye.add(f.scale(1.35D)), yaw, 1.0F, 0.5F, 1.4F, -1);
                playSound(level, eye.x, eye.y, eye.z, "rapid_fire", 0.9F, 0.95F + level.random.nextFloat() * 0.15F);
                playBowAnim(player, true);
                shake(level, eye, 0.22F, 4);
                spawnArrowProjectile(level, player, eye.add(f.scale(0.55D)), f, 2.35D,
                        "shoot2", 1.2F, 1.05D, true, 32,
                        t -> applyDamage(level, player, t, 1.05D, 0.42D, 0.12D, eye, false),
                        null, null);
            });
        }
    }

    /** 5. Volley of Arrows (Epic) — bow draw + rapid burst + wide 5-arrow fan with Long Stun (2.0s)! */
    public static void castVolleyOfArrows(ServerPlayer player, ServerLevel level) {
        Vec3 dir = flatDir(player);
        float yaw = yawFromDir(dir);
        Vec3 pos = player.position();

        vfx(level, "vfx_volley_of_arrow", "animation3", pos.add(0.0D, 0.95D, 0.0D), yaw, 1.05F, 1.25F, 1.0F, player.getId());
        playBowAnim(player, false);
        for (int i = 0; i < 3; i++) {
            schedule(2 + i * 2, () -> playSound(level, player.getX(), player.getY(), player.getZ(), "rapid_fire", 0.7F, 0.95F + level.random.nextFloat() * 0.15F));
        }

        // Short close burst (tick 7)
        schedule(7, () -> {
            if (!player.isAlive()) return;
            Vec3 f = flatDir(player);
            Vec3 center = player.position().add(f.scale(3.6D)).add(0.0D, 1.0D, 0.0D);
            AABB box = new AABB(center.x - 4.0D, center.y - 1.5D, center.z - 4.0D, center.x + 4.0D, center.y + 2.5D, center.z + 4.0D);
            for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.getTags().contains(VFX_TAG))) {
                applyDamage(level, player, t, 0.85D, 0.35D, 0.08D, player.position(), false);
            }
        });

        schedule(13, () -> playSound(level, player.getX(), player.getY(), player.getZ(), "charge", 0.75F, 1.05F));

        // 5-arrow fan blast (tick 25)
        schedule(25, () -> {
            if (!player.isAlive()) return;
            Vec3 f = flatDir(player);
            Vec3 eye = player.position().add(0.0D, 1.35D, 0.0D);
            float vyaw = yawFromDir(f);
            vfx(level, "vfx_volley_of_arrow", "animation2", player.position().add(0.0D, 0.95D, 0.0D).subtract(f.scale(0.8D)), vyaw, 1.15F, 0.65F, 1.0F, -1);
            playSound(level, eye.x, eye.y, eye.z, "arrow_fan", 1.0F, 0.95F + level.random.nextFloat() * 0.1F);
            playBowAnim(player, true);
            shake(level, eye, 0.32F, 6);

            for (int deg : new int[]{0, -20, 20, -40, 40}) {
                Vec3 sDir = f.yRot((float) Math.toRadians(deg));
                spawnArrowProjectile(level, player, eye.add(sDir.scale(0.5D)), sDir, 2.15D,
                        "shoot", 1.1F, 1.05D, true, 12,
                        t -> applyDamage(level, player, t, 1.35D, 0.95D, 0.18D, eye, true),
                        null, null);
            }
        });
    }

    /** 6. Piercing Skyfall (Legendary) — fire skyward volley, then rain down 24 arrows along a 36-block path! */
    public static void castPiercingSkyfall(ServerPlayer player, ServerLevel level) {
        Vec3 dir = flatDir(player);
        float yaw = yawFromDir(dir);
        Vec3 start = player.position();

        vfx(level, "piercing_skyfall", "firing_multiple_arrows", start, yaw, 1.1F, 1.1F, 1.0F, player.getId());
        playBowAnim(player, true);
        for (int i = 0; i < 6; i++) {
            schedule(i * 2, () -> playSound(level, player.getX(), player.getY(), player.getZ(), "arrow_shoot", 0.65F, 0.95F + level.random.nextFloat() * 0.2F));
        }

        // Travelling skyfall bombardment (starts tick 20)
        for (int step = 0; step < 12; step++) {
            final int s = step;
            schedule(20 + step * 3, () -> {
                if (!player.isAlive()) return;
                Vec3 center = start.add(dir.scale(4.5D + s * 2.8D));
                Vec3 floor = snapFloor(level, player, center.x, center.y, center.z);
                playSound(level, floor.x, floor.y, floor.z, "arrow_shoot_whoosh", 0.72F, 0.9F + level.random.nextFloat() * 0.2F);

                for (int r = 0; r < 2; r++) {
                    double ox = (level.random.nextDouble() - 0.5D) * 6.5D;
                    double oz = (level.random.nextDouble() - 0.5D) * 6.5D;
                    Vec3 drop = snapFloor(level, player, floor.x + ox, floor.y, floor.z + oz);
                    String rainAnim = "arrow_rain_" + (1 + level.random.nextInt(10));
                    broadcast(level, drop, new SPPlayBbModelVfx(
                            BASE + "piercing_skyfall.bbmodel", rainAnim,
                            drop.x, drop.y, drop.z, 0.0D,
                            level.random.nextFloat() * 360.0F, 1.0F, 1.4F, 1.0F, -1,
                            0, 1, "trail", 0.28F, false, ""
                    ));
                }

                schedule(4, () -> {
                    playSound(level, floor.x, floor.y, floor.z, "ground", 0.45F, 0.85F + level.random.nextFloat() * 0.25F);
                    AABB box = new AABB(floor.x - 4.8D, floor.y - 1.5D, floor.z - 4.8D, floor.x + 4.8D, floor.y + 3.0D, floor.z + 4.8D);
                    for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                            e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.getTags().contains(VFX_TAG))) {
                        applyDamage(level, player, t, 0.90D, 0.14D, 0.10D, floor, false);
                    }
                });
            });
        }
    }

    /** 7. Shot of Destruction (Legendary) — colossal charge + piercing beam arrow carving erupting rubble trail! */
    public static void castShotOfDestruction(ServerPlayer player, ServerLevel level) {
        Vec3 dir = flatDir(player);
        float yaw = yawFromDir(dir);
        Vec3 start = player.position();

        // Exact modelEngine animation name typo "chrage" (2.35s)
        vfx(level, "vfx_shot_of_destruction", "chrage", start.add(0.0D, 1.3D, 0.0D), yaw, 1.25F, 2.05F, 1.15F, player.getId());
        playSound(level, start.x, start.y, start.z, "charge", 0.95F, 0.70F);
        playBowAnim(player, false);

        for (int i = 0; i < 6; i++) {
            double rad = 3.6D - i * 0.5D;
            schedule(i * 4, () -> {
                if (!player.isAlive()) return;
                spawnDustSphere(level, player.position().add(0.0D, 1.2D, 0.0D), rad, 24, DUST_SOD_CHARGE);
            });
        }

        // Fire massive destruction beam arrow at tick 30
        schedule(30, () -> {
            if (!player.isAlive()) return;
            Vec3 f = flatDir(player);
            Vec3 eye = player.position().add(0.0D, 1.38D, 0.0D);
            float vyaw = yawFromDir(f);
            playSound(level, eye.x, eye.y, eye.z, "strong_arrow", 1.0F, 0.95F);
            playBowAnim(player, true);
            shake(level, eye, 0.65F, 12);

            player.setDeltaMovement(-f.x * 1.15D, 0.12D, -f.z * 1.15D);
            player.hurtMarked = true;

            String key = "aa_sod_" + (NEXT_KEY_ID++);
            Vec3 vel = f.scale(2.25D);
            broadcast(level, eye, new SPPlayBbModelVfx(
                    BASE + "vfx_shot_of_destruction.bbmodel", "arrow_destruction",
                    eye.x, eye.y, eye.z, 0.0D,
                    vyaw, 1.45F, 1.8F, 1.0F, -1,
                    0, 1, "", -1.0F, false, key,
                    (float) vel.x, (float) vel.y, (float) vel.z, 1.0F
            ));

            final int[] tickCounter = {0};
            synchronized (PROJECTILES) {
                PROJECTILES.add(new ActiveArrowProj(level, player, eye, vel, 2.2D, true, 24, key,
                        t -> applyDamage(level, player, t, 2.65D, 1.15D, 0.35D, eye, true),
                        pos -> {
                            tickCounter[0]++;
                            if (tickCounter[0] % 2 == 0) {
                                Vec3 floor = snapFloor(level, player, pos.x, pos.y, pos.z);
                                String rub = "rub" + (1 + level.random.nextInt(4));
                                vfx(level, "vfx_sod_rubble", rub, floor, level.random.nextFloat() * 360.0F, 1.1F, 2.2F, 1.0F, -1);
                                schedule(32, () -> vfx(level, "vfx_sod_rubble", "remove", floor, 0.0F, 1.1F, 0.7F, 1.0F, -1));
                                emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, floor.x, floor.y + 0.3D, floor.z, 4, 0.6D, 0.2D, 0.6D, 0.03D);
                                playSound(level, floor.x, floor.y, floor.z, "rubble_path", 0.55F, 0.65F + level.random.nextFloat() * 0.25F);
                            }
                        },
                        hit -> {
                            Vec3 floor = snapFloor(level, player, hit.x, hit.y, hit.z);
                            vfx(level, "vfx_sod_rubble", "rub1", floor, level.random.nextFloat() * 360.0F, 1.35F, 2.5F, 1.0F, -1);
                            shake(level, floor, 0.5F, 10);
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
    }
}
