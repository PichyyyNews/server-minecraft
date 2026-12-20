package yesman.epicfight.world.activeskill;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;
import yesman.epicfight.api.utils.LevelUtil;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.network.server.SPStopBbModelVfx;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AWAKENED_WARRIOR (7 skills) — synced to real Epic Fight animation contact & recovery times:
 * - True multi-frame flipbooks for brutal_combo (8f), relentless_whirlwind (8f), strike_of_fury (13f),
 *   berserker_leap (13f), vicious_strike (13f), and vfx_earthquake_rupture (5f)
 * - Manual Action-MMO 5-stage chaining for Brutal Combo (1->2->3->4->5, 1/5 mana each, 4s window)
 * - Authentic bundled `awakened_warrior.*` OGG sounds, Epic Fight fractures, camera shake & SOF_PRO stun
 * - Player-attached aerial models track real player Y (no floor/roof snapping)
 * - Compact batched particle emissions (no 1-particle-per-packet spam)
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class AwakenedWarriorVfxManager {
    private static final String BASE = "bbmodels/awakened_warrior/";
    private static final double SYNC_RADIUS_SQ = 64.0D * 64.0D;
    private static final long BRUTAL_WINDOW_TICKS = 80L; // 4.0s to press next combo stage
    private static final int BRUTAL_STAGE_GATE_TICKS = 7; // 0.35s anti-spam between stages

    // Exact colors from RPG_Class_Awakened_Warrior_Skills_MMOCORE.yml
    private static final DustColorTransitionOptions DUST_BULWARK_INNER = dust(0xFF7F17, 0xFF2802, 0.70F);
    private static final DustColorTransitionOptions DUST_BULWARK_OUTER = dust(0xFF5E00, 0xC70000, 0.70F);
    private static final DustColorTransitionOptions DUST_BARRIER_RING = dust(0xFF1808, 0x6B0505, 0.65F);
    private static final DustColorTransitionOptions DUST_SLASH_RED = dust(0xFF6A00, 0x8A0000, 0.95F);
    private static final DustColorTransitionOptions DUST_GOLD_SPARK = dust(0xFFF6B2, 0xE96A00, 0.78F);
    private static final ParticleOptions DIRT_CRACK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState());

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<OrbitalCrit> ORBITAL_CRITS = new ArrayList<>();
    private static final Map<UUID, BarrierState> BARRIERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> BULWARK_COOLDOWNS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FALL_IMMUNE_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, BrutalComboState> BRUTAL_COMBOS = new ConcurrentHashMap<>();

    private AwakenedWarriorVfxManager() {}

    private static final class ScheduledTask {
        int ticksLeft;
        final Runnable action;

        ScheduledTask(int ticksLeft, Runnable action) {
            this.ticksLeft = ticksLeft;
            this.action = action;
        }
    }

    private static final class BrutalComboState {
        final ServerPlayer player;
        final ServerLevel level;
        final int slot;
        final int fullCooldownTicks;
        int nextStage; // 2..5
        long expiresAt;

        BrutalComboState(ServerPlayer player, ServerLevel level, int slot, int fullCooldownTicks, int nextStage, long expiresAt) {
            this.player = player;
            this.level = level;
            this.slot = slot;
            this.fullCooldownTicks = fullCooldownTicks;
            this.nextStage = nextStage;
            this.expiresAt = expiresAt;
        }
    }

    private static final class BarrierState {
        final ServerPlayer player;
        final ServerLevel level;
        final String key;
        final long expiresAt;
        int blocksLeft = 5;
        int hitSequence = 0;

        BarrierState(ServerPlayer player, ServerLevel level, String key, long expiresAt) {
            this.player = player;
            this.level = level;
            this.key = key;
            this.expiresAt = expiresAt;
        }
    }

    private static final class OrbitalCrit {
        final ServerLevel level;
        final LivingEntity target;
        int ticksLeft;
        int age;

        OrbitalCrit(ServerLevel level, LivingEntity target, int durationTicks) {
            this.level = level;
            this.target = target;
            this.ticksLeft = durationTicks;
        }
    }

    private static DustColorTransitionOptions dust(int first, int second, float size) {
        return new DustColorTransitionOptions(
                new Vector3f(((first >> 16) & 255) / 255.0F, ((first >> 8) & 255) / 255.0F, (first & 255) / 255.0F),
                new Vector3f(((second >> 16) & 255) / 255.0F, ((second >> 8) & 255) / 255.0F, (second & 255) / 255.0F),
                size
        );
    }

    private static void emit(ServerLevel level, ParticleOptions particle, Vec3 pos,
                             int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                level.sendParticles(viewer, particle, true, pos.x, pos.y, pos.z, count, dx, dy, dz, speed);
            }
        }
    }

    private static void playAwSound(ServerLevel level, Vec3 pos, String name, float volume, float pitch) {
        ResourceLocation id = EpicFightMod.identifier("awakened_warrior." + name);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, volume, pitch);
    }

    private static float randPitch(ServerLevel level, float min, float max) {
        return min + level.random.nextFloat() * (max - min);
    }

    private static void shake(ServerLevel level, Vec3 pos, double radius, float intensity, float durationSec) {
        double rSq = radius * radius;
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= rSq) {
                EpicFightNetworkManager.sendToPlayer(new SPCameraShake(intensity, durationSec), viewer);
            }
        }
    }

    private static void sendModel(ServerLevel level, String model, String state, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, int followId, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + model, state, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followId, 0, 1, "", -1.0F, true, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frames, String state, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame,
                                     float durationSec, int followId, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + prefix, state, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followId, frames, ticksPerFrame, "", -1.0F, true, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void stopModel(ServerLevel level, Vec3 pos, String key) {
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
        } else {
            synchronized (TASKS) {
                TASKS.add(new ScheduledTask(delayTicks, action));
            }
        }
    }

    private static void grantFallImmunity(ServerPlayer player, ServerLevel level, int ticks) {
        long until = level.getGameTime() + ticks;
        FALL_IMMUNE_UNTIL.merge(player.getUUID(), until, Math::max);
        player.fallDistance = 0.0F;
    }

    private static void scheduleLunge(ServerPlayer player, long token, Vec3 direction,
                                      double horizontal, double vertical, int ticks, int delay) {
        for (int i = 0; i < ticks; i++) {
            schedule(delay + i, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                player.setDeltaMovement(direction.x * horizontal, vertical, direction.z * horizontal);
                player.hurtMarked = true;
            });
        }
    }

    private static Vec3 look(ServerPlayer player) {
        Vec3 view = player.getLookAngle();
        Vec3 flat = new Vec3(view.x, 0.0D, view.z);
        return flat.lengthSqr() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.normalize();
    }

    private static Vec3 floor(ServerPlayer player, ServerLevel level) {
        return SkillGrounding.playerFloor(level, player);
    }

    private static Vec3 forward(ServerPlayer player, ServerLevel level, double dist, double y) {
        return floor(player, level).add(look(player).scale(dist)).add(0.0D, y, 0.0D);
    }

    private static void compactRing(ServerLevel level, Vec3 center, double radius, ParticleOptions particle,
                                    int segments, int perSegment, double vSpread) {
        for (int i = 0; i < segments; i++) {
            double a = Math.PI * 2.0D * i / segments;
            Vec3 p = center.add(Math.cos(a) * radius, 0.08D, Math.sin(a) * radius);
            emit(level, particle, p, perSegment, 0.08D, vSpread, 0.08D, 0.0D);
        }
    }

    private static void expandingRings(ServerLevel level, Vec3 center, ParticleOptions particle,
                                       int firstR, int lastR, int startDelay) {
        for (int r = firstR; r <= lastR; r++) {
            final int radius = r;
            schedule(startDelay + (r - firstR), () ->
                    compactRing(level, center, radius, particle, Math.min(18, 10 + radius), 4, 0.08D));
        }
    }

    private static void compactSphereShell(ServerLevel level, Vec3 center, double radius, int packets, int perPacket) {
        double spread = Math.min(0.45D, 0.08D + radius * 0.05D);
        for (int i = 0; i < packets; i++) {
            double u = (i + 0.5D) / packets;
            double y = 1.0D - 2.0D * u;
            double r = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
            double a = i * 2.3999632297D;
            Vec3 p = center.add(Math.cos(a) * r * radius, y * radius, Math.sin(a) * r * radius);
            emit(level, DUST_BULWARK_OUTER, p, perPacket, spread, spread, spread, 0.0D);
        }
    }

    private static void groundImpactFx(ServerLevel level, ServerPlayer player, Vec3 pos, double fractureRadius,
                                       int smokeCount, int dirtCount, float shakeIntensity, float shakeDur) {
        LevelUtil.circleSlamFracture(player, level, pos.subtract(0.0D, 0.45D, 0.0D), fractureRadius, true, false, false);
        emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.add(0.0D, 0.15D, 0.0D), smokeCount, 1.0D, 0.12D, 1.0D, 0.02D);
        emit(level, DIRT_CRACK, pos.add(0.0D, 0.15D, 0.0D), dirtCount, 1.0D, 0.25D, 1.0D, 0.08D);
        shake(level, pos, 20.0D, shakeIntensity, shakeDur);
    }

    private static List<LivingEntity> impact(ServerLevel level, ServerPlayer player, Vec3 center, double radius,
                                             double vRadius, float damage, double knockback, double yLaunch,
                                             int maxTargets) {
        AABB box = new AABB(center.x - radius, center.y - vRadius, center.z - radius,
                center.x + radius, center.y + vRadius + 1.0D, center.z + radius);
        List<LivingEntity> hit = new ArrayList<>();
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !e.getTags().contains("epicfight_vfx_anchor"));
        for (LivingEntity target : candidates) {
            if (hit.size() >= maxTargets) break;
            if (!target.hurt(player.damageSources().playerAttack(player), damage)) continue;
            hit.add(target);
            Vec3 delta = target.position().subtract(center);
            Vec3 flat = new Vec3(delta.x, 0.0D, delta.z);
            Vec3 dir = flat.lengthSqr() < 1.0E-4D ? look(player) : flat.normalize();
            if (Math.abs(knockback) > 0.001D || Math.abs(yLaunch) > 0.001D) {
                target.setDeltaMovement(dir.x * knockback, yLaunch, dir.z * knockback);
                target.hurtMarked = true;
            }
            emit(level, ParticleTypes.CRIT, target.position().add(0.0D, 1.1D, 0.0D), 6, 0.25D, 0.25D, 0.25D, 0.04D);
        }
        return hit;
    }

    private static void lineDamage(ServerLevel level, ServerPlayer player, Vec3 start, Vec3 direction,
                                   double length, double radius, float damage, double knockback, int maxTargets) {
        Set<UUID> alreadyHit = new HashSet<>();
        int steps = Math.max(2, (int) Math.ceil(length / Math.max(0.8D, radius)));
        double stepDist = length / steps;
        for (int i = 0; i <= steps && alreadyHit.size() < maxTargets; i++) {
            Vec3 p = start.add(direction.scale(i * stepDist));
            AABB box = new AABB(p.x - radius, p.y - 1.5D, p.z - radius,
                    p.x + radius, p.y + 2.5D, p.z + radius);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && e.isAlive() && !alreadyHit.contains(e.getUUID())
                            && !e.getTags().contains("epicfight_vfx_anchor"))) {
                if (alreadyHit.size() >= maxTargets) break;
                alreadyHit.add(target.getUUID());
                if (!target.hurt(player.damageSources().playerAttack(player), damage)) continue;
                if (Math.abs(knockback) > 0.001D) {
                    target.setDeltaMovement(direction.x * knockback, 0.18D, direction.z * knockback);
                    target.hurtMarked = true;
                }
                emit(level, ParticleTypes.CRIT, target.position().add(0.0D, 1.1D, 0.0D), 6, 0.25D, 0.25D, 0.25D, 0.04D);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. Bulwark Instinct (Common — passive proc & optional manual brace)
    // -------------------------------------------------------------------------
    public static void castBulwarkInstinct(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_BACKWARD, 0.05F);
        triggerBulwark(player, level, true);
        schedule(10, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    private static void triggerBulwark(ServerPlayer player, ServerLevel level, boolean force) {
        long now = level.getGameTime();
        if (!force && BULWARK_COOLDOWNS.getOrDefault(player.getUUID(), Long.MIN_VALUE) > now) return;
        BULWARK_COOLDOWNS.put(player.getUUID(), now + 200L);
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 2, false, true, true));
        Vec3 center = floor(player, level);
        playAwSound(level, center, "warrior_airdash", 0.7F, randPitch(level, 0.7F, 0.8F));
        compactRing(level, center, 0.7D, DUST_BULWARK_INNER, 10, 3, 0.25D);
        compactRing(level, center, 1.5D, DUST_BULWARK_OUTER, 14, 3, 0.08D);
    }

    // -------------------------------------------------------------------------
    // 2. Bloodbound Barrier (Rare — blocks 5 hits for 8s, idle state + hit pulse)
    // -------------------------------------------------------------------------
    public static void castBloodboundBarrier(ServerPlayer player, ServerLevel level) {
        clearBarrier(player);
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_GREATSWORD, 0.08F);

        Vec3 center = floor(player, level);
        String key = "aw_barrier:" + player.getUUID();
        BarrierState state = new BarrierState(player, level, key, level.getGameTime() + 160L);
        BARRIERS.put(player.getUUID(), state);

        playAwSound(level, center, "warrior_airdash", 0.75F, randPitch(level, 0.4F, 0.6F));
        sendModel(level, "bloodbound_barrier/bloodbound_barrier.bbmodel", "animation",
                center, 1.25D, player.getYRot(), 1.0F, 0.85F, player.getId(), key);
        expandingRings(level, center, DUST_BARRIER_RING, 1, 3, 0);

        schedule(16, () -> {
            BarrierState cur = BARRIERS.get(player.getUUID());
            if (cur == state && player.isAlive() && cur.blocksLeft > 0) {
                sendModel(level, "bloodbound_barrier/bloodbound_barrier.bbmodel", "idle_bloodbound_barrier",
                        floor(player, level), 1.25D, player.getYRot(), 1.0F, 7.2F, player.getId(), key);
            }
        });
        schedule(14, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
        schedule(160, () -> {
            if (BARRIERS.get(player.getUUID()) == state) {
                clearBarrier(player);
            }
        });
    }

    // -------------------------------------------------------------------------
    // 3. Brutal Combo (Epic — manual Action-MMO 1->2->3->4->5, 1/5 mana each, 4s window)
    // -------------------------------------------------------------------------
    public static boolean castBrutalComboStage(ServerPlayer player, ServerLevel level, int slot, ActiveSkillCatalog.Entry entry) {
        UUID uuid = player.getUUID();
        int[] cds = PlayerActiveSkillData.getServerCooldowns(uuid);
        int[] delays = PlayerActiveSkillData.getServerCastDelays(uuid);
        if (cds[slot] > 0 || delays[slot] > 0) return false;

        float stageMana = Math.max(1.0F, entry.manaCost() / 5.0F);
        float mana = PlayerActiveSkillData.getMana(player);
        if (mana < stageMana) {
            player.sendSystemMessage(Component.literal("Not enough Mana (" + Math.round(stageMana) + ")")
                    .withStyle(ChatFormatting.AQUA), true);
            return false;
        }

        long now = level.getGameTime();
        BrutalComboState prev = BRUTAL_COMBOS.get(uuid);
        int stage = (prev != null && prev.expiresAt > now) ? prev.nextStage : 1;

        double cdr = PlayerSkillTreeData.getCooldownReduction(player);
        int fullCd = entry.cooldownTicks(cdr);
        PlayerActiveSkillData.setMana(player, mana - stageMana);
        delays[slot] = BRUTAL_STAGE_GATE_TICKS;

        long token = SkillPhaseAnimator.begin(player);
        String key = "aw_brutal:" + uuid + ":" + now;

        switch (stage) {
            case 1 -> {
                // GREATSWORD_AUTO1: antic=3t, contact=5t, total=13t
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AUTO1, 0.05F);
                schedule(4, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    comboFlipbookSlash(level, player, "slash_left_diag", key + ":1", 0.25D, 3.0D, 0.58D, 0.22D, 0.10D);
                    playAwSound(level, player.position(), "warrior_slash", 0.75F, randPitch(level, 0.9F, 1.05F));
                });
                schedule(15, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            case 2 -> {
                // GREATSWORD_AUTO2: antic=10t, contact=13t, total=30t
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AUTO2, 0.05F);
                schedule(11, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    comboFlipbookSlash(level, player, "slash_right_diag", key + ":2", 0.25D, 3.2D, 0.65D, 0.28D, 0.12D);
                    playAwSound(level, player.position(), "warrior_slash", 0.80F, randPitch(level, 0.85F, 1.0F));
                });
                schedule(28, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            case 3 -> {
                // GREATSWORD_DASH: antic=4t, contact=7t, total=24t
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_DASH, 0.05F);
                Vec3 d = look(player);
                player.setDeltaMovement(d.x * 0.55D, -0.05D, d.z * 0.55D);
                player.hurtMarked = true;
                schedule(6, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    Vec3 p = forward(player, level, 0.25D, 1.25D);
                    sendFlipbook(level, "brutal_combo/brutal_combo", 8, "pierce",
                            p, 0.0D, player.getYRot(), 1.05F, 1, 0.65F, -1, key + ":3");
                    lineDamage(level, player, p, look(player), 5.5D, 1.35D, ActiveSkillDamage.melee(player, 0.72D), 0.40D, 6);
                    playAwSound(level, p, "warrior_pierce", 0.75F, randPitch(level, 0.9F, 1.1F));
                    emit(level, DUST_SLASH_RED, p, 12, 0.45D, 0.3D, 0.45D, 0.02D);
                    shake(level, p, 12.0D, 0.55F, 0.12F);
                });
                schedule(24, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            case 4 -> {
                // Rising double spin (follows player Y cleanly!)
                SkillPhaseAnimator.playPhase(player, token, Animations.STEEL_WHIRLWIND, 0.05F);
                Vec3 d = look(player);
                scheduleLunge(player, token, d, 0.48D, 0.44D, 5, 0);
                grantFallImmunity(player, level, 28);
                sendFlipbook(level, "brutal_combo/brutal_combo", 8, "spin",
                        floor(player, level), 1.35D, player.getYRot(), 1.05F, 1, 0.65F, player.getId(), key + ":spin1");
                impact(level, player, floor(player, level).add(0.0D, 1.0D, 0.0D), 3.2D, 2.5D,
                        ActiveSkillDamage.melee(player, 0.65D), 0.15D, 0.52D, 6);
                playAwSound(level, player.position(), "move", 0.7F, randPitch(level, 0.7F, 0.8F));
                playAwSound(level, player.position(), "warrior_wheel_spin", 0.75F, randPitch(level, 0.9F, 1.1F));

                schedule(7, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    sendFlipbook(level, "brutal_combo/brutal_combo", 8, "spin_loop",
                            floor(player, level), 1.35D, player.getYRot(), 1.05F, 1, 0.50F, player.getId(), key + ":spin2");
                    impact(level, player, floor(player, level).add(0.0D, 1.0D, 0.0D), 3.2D, 2.5D,
                            ActiveSkillDamage.melee(player, 0.65D), 0.15D, 0.52D, 6);
                    playAwSound(level, player.position(), "warrior_wheel_spin", 0.75F, randPitch(level, 0.9F, 1.1F));
                });
                schedule(22, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            default -> {
                // Stage 5 finisher: vertical slam + rupture + full cooldown
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AIR_SLASH, 0.05F);
                Vec3 d = look(player);
                grantFallImmunity(player, level, 25);
                scheduleLunge(player, token, d, 0.4D, -1.6D, 2, 0);
                playAwSound(level, player.position(), "move", 0.7F, randPitch(level, 0.7F, 0.8F));
                playAwSound(level, player.position(), "warrior_slash", 0.80F, randPitch(level, 0.85F, 1.0F));
                impact(level, player, forward(player, level, 1.2D, 0.5D), 3.0D, 2.0D,
                        ActiveSkillDamage.melee(player, 0.68D), 0.2D, -0.65D, 6);

                schedule(5, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    sendFlipbook(level, "brutal_combo/brutal_combo", 8, "strike",
                            forward(player, level, 0.2D, 1.35D), 0.0D, player.getYRot(), 1.1F, 1, 0.65F, -1, key + ":5");
                });
                schedule(9, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    float slamYaw = player.getYRot();
                    Vec3 hit = forward(player, level, 2.0D, 0.05D);
                    playAwSound(level, hit, "rupture_quick", 0.80F, randPitch(level, 0.75F, 0.9F));
                    sendFlipbook(level, "extras/vfx_earthquake_rupture", 5, "skill2",
                            hit, 0.0D, slamYaw, 1.15F, 4, 2.8F, -1, key + ":rupture");
                    sendModel(level, "extras/vfx_rubbles.bbmodel", "skill",
                            hit, 0.0D, slamYaw, 1.15F, 2.1F, -1, key + ":rubble");
                    groundImpactFx(level, player, hit, 3.8D, 14, 28, 1.35F, 0.24F);
                    impact(level, player, hit, 3.4D, 2.2D, ActiveSkillDamage.melee(player, 1.20D), 0.48D, 0.50D, 6);
                    emit(level, DUST_SLASH_RED, hit.add(0.0D, 0.3D, 0.0D), 16, 0.85D, 0.3D, 0.85D, 0.04D);
                });
                schedule(22, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
        }

        if (stage >= 5) {
            BRUTAL_COMBOS.remove(uuid);
            cds[slot] = fullCd;
            delays[slot] = 0;
        } else {
            BRUTAL_COMBOS.put(uuid, new BrutalComboState(player, level, slot, fullCd, stage + 1, now + BRUTAL_WINDOW_TICKS));
        }
        return true;
    }

    private static void comboFlipbookSlash(ServerLevel level, ServerPlayer player, String state, String key,
                                           double distance, double radius, double mult, double kb, double yLaunch) {
        Vec3 p = forward(player, level, distance, 1.35D);
        sendFlipbook(level, "brutal_combo/brutal_combo", 8, state,
                p, 0.0D, player.getYRot(), 1.05F, 1, 0.55F, -1, key);
        impact(level, player, forward(player, level, 1.2D, 0.8D), radius, 2.0D,
                ActiveSkillDamage.melee(player, mult), kb, yLaunch, 6);
        emit(level, DUST_SLASH_RED, p, 12, 0.45D, 0.25D, 0.45D, 0.02D);
        shake(level, p, 12.0D, 0.45F, 0.10F);
    }

    // -------------------------------------------------------------------------
    // 4. Berserker's Leap (Rare — synced to GREATSWORD_AUTO1 contact -> leap -> slam)
    // -------------------------------------------------------------------------
    public static void castBerserkersLeap(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        String key = "aw_berserker:" + player.getUUID() + ":" + level.getGameTime();

        // Start swing at t=0; blade contact at t=4 (GREATSWORD_AUTO1 contact=0.25s, total=0.65s/13t)
        SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AUTO1, 0.05F);
        schedule(4, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 d = look(player);
            float yaw = player.getYRot();
            Vec3 origin = floor(player, level);
            playAwSound(level, origin, "warrior_slash", 0.75F, randPitch(level, 0.9F, 1.1F));
            playAwSound(level, origin, "rupture_quick", 0.75F, randPitch(level, 0.9F, 1.1F));
            sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                    origin.add(d.scale(0.7D)), 0.0D, yaw, 1.0F, 2, 2.15F, -1, key + ":line");
            sendFlipbook(level, "brutal_combo/brutal_combo", 8, "slash_up",
                    origin.add(0.0D, 1.35D, 0.0D), 0.0D, yaw, 1.05F, 1, 0.55F, -1, key + ":up");
            lineDamage(level, player, origin.add(d.scale(0.7D)), d, 6.0D, 2.5D,
                    ActiveSkillDamage.melee(player, 0.70D), 0.65D, 6);
            shake(level, origin, 14.0D, 0.70F, 0.16F);
        });

        // Leap at t=14 (right after AUTO1 finishes cleanly!)
        schedule(14, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AIR_SLASH, 0.06F);
            Vec3 d = look(player);
            grantFallImmunity(player, level, 32);
            player.setDeltaMovement(d.x * 1.35D, 0.98D, d.z * 1.35D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "move", 0.75F, randPitch(level, 0.9F, 1.1F));
        });

        // Dive slam at t=24
        schedule(24, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 d = look(player);
            grantFallImmunity(player, level, 28);
            player.setDeltaMovement(d.x * 0.4D, -1.5D, d.z * 0.4D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "warrior_airdash", 0.75F, randPitch(level, 0.9F, 1.1F));
        });

        // Impact visuals at t=29, AoE damage at t=30
        schedule(29, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            float hitYaw = player.getYRot();
            Vec3 hit = forward(player, level, 0.2D, 0.0D);
            Vec3 rupture = forward(player, level, 2.0D, 0.05D);
            playAwSound(level, rupture, "rupture_quick", 0.9F, randPitch(level, 0.9F, 1.1F));
            sendFlipbook(level, "brutal_combo/brutal_combo", 8, "strike",
                    hit.add(0.0D, 1.35D, 0.0D), 0.0D, hitYaw, 1.1F, 1, 0.65F, -1, key + ":down");
            sendFlipbook(level, "extras/vfx_earthquake_rupture", 5, "skill2",
                    rupture, 0.0D, hitYaw, 1.15F, 4, 2.8F, -1, key + ":rupture");
            sendModel(level, "extras/vfx_rubbles.bbmodel", "skill",
                    rupture, 0.0D, hitYaw, 1.15F, 2.1F, -1, key + ":rubble");
            groundImpactFx(level, player, rupture, 3.8D, 14, 26, 1.40F, 0.25F);
            emit(level, DUST_SLASH_RED, rupture.add(0.0D, 0.3D, 0.0D), 18, 0.9D, 0.3D, 0.9D, 0.04D);
        });
        schedule(30, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            impact(level, player, forward(player, level, 1.5D, 0.2D), 3.4D, 2.2D,
                    ActiveSkillDamage.melee(player, 1.30D), 0.55D, 0.30D, 6);
        });

        // Smooth cutoff after full pull-up recovery
        schedule(42, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    // -------------------------------------------------------------------------
    // 5. Relentless Whirlwind (Epic — looping 8f spin2 -> backstep -> 2 synced 8f dash_pierces)
    // -------------------------------------------------------------------------
    public static void castRelentlessWhirlwind(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        Vec3 direction = look(player);
        String key = "aw_whirlwind:" + player.getUUID() + ":" + level.getGameTime();

        // Use TRUE 8-frame looping flipbook for spin2 at blade/waist height (yOffset=1.2D)
        SkillPhaseAnimator.playPhase(player, token, Animations.STEEL_WHIRLWIND, 0.05F);
        sendFlipbook(level, "relentless_whirlwind/relentless_whirlwind", 8, "spin2",
                floor(player, level), 1.2D, player.getYRot(), 1.05F, 1, 1.6F, player.getId(), key + ":spin");
        scheduleLunge(player, token, direction, 0.22D, 0.0D, 26, 0);

        for (int i = 0; i < 5; i++) {
            schedule(i * 5, () -> {
                if (SkillPhaseAnimator.isActive(player, token)) {
                    playAwSound(level, player.position(), "warrior_wheel_spin", 0.72F, randPitch(level, 0.85F, 1.1F));
                }
            });
        }
        for (int i = 0; i < 4; i++) {
            schedule(i * 7, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                Vec3 p = floor(player, level).add(0.0D, 0.6D, 0.0D);
                List<LivingEntity> hit = impact(level, player, p, 5.5D, 2.5D,
                        ActiveSkillDamage.melee(player, 0.45D), 0.12D, 0.36D, 8);
                schedule(3, () -> {
                    for (LivingEntity e : hit) {
                        if (e.isAlive()) {
                            e.setDeltaMovement(e.getDeltaMovement().x, -0.35D, e.getDeltaMovement().z);
                            e.hurtMarked = true;
                        }
                    }
                });
                compactRing(level, p, 2.2D, DUST_BARRIER_RING, 12, 2, 0.06D);
            });
        }

        // End spin cleanly at t=32 and backstep
        schedule(32, () -> {
            stopModel(level, player.position(), key + ":spin");
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_BACKWARD, 0.05F);
            Vec3 d = look(player);
            scheduleLunge(player, token, d.scale(-1.0D), 1.05D, -0.05D, 2, 0);
            playAwSound(level, player.position(), "move", 0.7F, randPitch(level, 0.7F, 0.8F));
        });

        // Pierce #1: GREATSWORD_DASH at t=40, contact at t=46 (+6t)
        schedule(40, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_DASH, 0.05F);
            Vec3 d = look(player);
            player.setDeltaMovement(d.x * 0.7D, -0.05D, d.z * 0.7D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "move", 0.7F, randPitch(level, 0.7F, 0.8F));
            schedule(6, () -> whirlwindPierce(player, level, token, look(player), key + ":pierce1"));
        });

        // Pierce #2: SPEAR_DASH at t=52, contact at t=57 (+5t)
        schedule(52, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.SPEAR_DASH, 0.05F);
            Vec3 d = look(player);
            player.setDeltaMovement(d.x * 0.55D, -0.05D, d.z * 0.55D);
            player.hurtMarked = true;
            schedule(5, () -> whirlwindPierce(player, level, token, look(player), key + ":pierce2"));
        });

        schedule(68, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    private static void whirlwindPierce(ServerPlayer player, ServerLevel level, long token, Vec3 dir, String key) {
        if (!SkillPhaseAnimator.isActive(player, token)) return;
        // dash_pierce already offsets brutal_combo by Z=-39 (2.4 blocks forward), so attach directly to player at waist height
        Vec3 hitOrigin = forward(player, level, 0.8D, 1.2D);
        sendFlipbook(level, "relentless_whirlwind/relentless_whirlwind", 8, "dash_pierce",
                floor(player, level), 1.2D, player.getYRot(), 1.0F, 1, 0.65F, player.getId(), key);
        lineDamage(level, player, hitOrigin, dir, 7.0D, 1.4D, ActiveSkillDamage.melee(player, 0.52D), 0.50D, 8);
        playAwSound(level, hitOrigin, "warrior_pierce", 0.75F, randPitch(level, 0.75F, 0.95F));
        emit(level, DUST_SLASH_RED, hitOrigin.add(dir.scale(1.5D)), 14, 0.6D, 0.25D, 0.6D, 0.03D);
        shake(level, hitOrigin, 14.0D, 0.65F, 0.14F);
    }

    // -------------------------------------------------------------------------
    // 6. Vicious Strike (Rare — blade slams EXACTLY at t=25 when ground cracks, full pull-up until t=43!)
    // -------------------------------------------------------------------------
    public static void castViciousStrike(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        Vec3 origin = floor(player, level);
        float yaw = player.getYRot();
        String key = "aw_vicious:" + player.getUUID() + ":" + level.getGameTime();

        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_GREATSWORD, 0.08F);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 26, 50, false, false, false));
        sendModel(level, "vicious_strike/vicious_strike_charge.bbmodel", "charge",
                origin, 2.4D, yaw, 1.0F, 1.45F, player.getId(), key + ":charge");
        playAwSound(level, origin, "warrior_stomp_charge", 0.75F, randPitch(level, 0.9F, 1.1F));

        // Lead the greatsword slam by 7 ticks (GREATSWORD_DASH contact = 0.35s = 7t!)
        schedule(18, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_DASH, 0.05F);
        });

        // EXACT impact tick (t=25): greatsword hits the ground simultaneously with the rupture & sound!
        schedule(25, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) {
                stopModel(level, player.position(), key + ":charge");
                return;
            }
            Vec3 d = look(player);
            float castYaw = player.getYRot();
            Vec3 base = floor(player, level);
            Vec3 start = base.add(d.scale(0.7D));
            stopModel(level, base, key + ":charge");
            sendFlipbook(level, "vicious_strike/vicious_strike", 13, "animation",
                    start, 0.0D, castYaw, 1.05F, 2, 2.2F, -1, key + ":line");
            sendFlipbook(level, "brutal_combo/brutal_combo", 8, "slash_up2",
                    base.add(0.0D, 1.35D, 0.0D), 0.0D, castYaw, 1.05F, 1, 0.55F, -1, key + ":up");
            lineDamage(level, player, start, d, 14.0D, 2.5D, ActiveSkillDamage.melee(player, 1.10D), 1.05D, 9);
            Vec3 mid = start.add(d.scale(4.5D));
            groundImpactFx(level, player, mid, 3.8D, 14, 28, 1.45F, 0.25F);
            emit(level, DUST_SLASH_RED, mid.add(0.0D, 0.35D, 0.0D), 18, 1.0D, 0.3D, 1.0D, 0.05D);
            playAwSound(level, start, "warrior_stomp", 0.80F, randPitch(level, 0.9F, 1.1F));
            schedule(2, () -> playAwSound(level, start, "rupture_big", 0.80F, randPitch(level, 0.9F, 1.1F)));
        });

        // Hold until t=43 (18 + 25t) so player finishes pulling the greatsword fully back up before idle!
        schedule(43, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    // -------------------------------------------------------------------------
    // 7. Strike of Fury (Legendary — 13f looping flipbooks, full sword_stomp 2.15s & floor_crack 3.6s,
    //    true airborne tracking, rhythmic 8t slashes, backflip, SOF_PRO 2x damage + 4s LONG stun!)
    // -------------------------------------------------------------------------
    public static void castStrikeOfFury(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        Vec3 origin = floor(player, level);
        float yaw = player.getYRot();
        String key = "aw_strike:" + player.getUUID() + ":" + level.getGameTime();
        String swordKey = key + ":sword";

        // Phase 1 (t=0..40): Levitate + charge with 13f looping flipbook (follows true player Y!)
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_GREATSWORD, 0.08F);
        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 40, 0, false, false, false));
        grantFallImmunity(player, level, 55);
        sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "charge_sword",
                origin, 1.9D, yaw, 1.0F, 1, 2.05F, player.getId(), swordKey);
        playAwSound(level, origin, "warrior_charge", 0.85F, 1.0F);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.8F, 0.7F);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.8F, 1.0F);

        // Exact IMPLODING orange-red sphere (radius 5.0 -> 0.5 over ticks 0..9)
        for (int i = 0; i < 10; i++) {
            final double radius = 5.0D - i * 0.5D;
            final int packets = Math.max(6, 14 - i);
            final int perPacket = Math.max(3, 5 - (i / 3));
            schedule(i, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                compactSphereShell(level, player.position().add(0.0D, 0.6D, 0.0D), radius, packets, perPacket);
            });
        }

        // Phase 2 (t=40, 48, 56, 64): Heavy rhythmic 4-slash barrage (13f flipbook, full 0.95s arcs!)
        schedule(40, () -> strikeSlash(level, player, token, swordKey, "sword_slash1", true, false));
        schedule(48, () -> strikeSlash(level, player, token, swordKey, "sword_slash2", false, false));
        schedule(56, () -> strikeSlash(level, player, token, swordKey, "sword_slash1", true, true));
        schedule(64, () -> strikeSlash(level, player, token, swordKey, "sword_slash2", false, true));

        // Phase 3 (t=74): Leap high with floating sword
        schedule(74, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AIR_SLASH, 0.05F);
            Vec3 d = look(player);
            grantFallImmunity(player, level, 35);
            sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "sword_jump",
                    floor(player, level), 1.9D, player.getYRot(), 1.0F, 1, 1.25F, player.getId(), swordKey);
            player.setDeltaMovement(d.x * 1.35D, 1.35D, d.z * 1.35D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "move", 0.75F, randPitch(level, 0.7F, 0.8F));
        });

        // Phase 4 (t=88): Giant sword stomp (full 2.15s animation!)
        schedule(88, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 d = look(player);
            grantFallImmunity(player, level, 38);
            sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "sword_stomp",
                    floor(player, level), 1.9D, player.getYRot(), 1.0F, 1, 2.15F, player.getId(), swordKey);
            player.setDeltaMovement(d.x * 0.4D, -2.0D, d.z * 0.4D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "warrior_airdash", 0.80F, randPitch(level, 0.9F, 1.1F));
        });

        // Phase 5 (t=96): Full 3.6s floor_crack eruption + schedule SOF_PRO delayed detonation (+20t -> t=116)
        schedule(96, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            final Vec3 hitPos = floor(player, level).add(0.0D, 0.08D, 0.0D);
            final float hitYaw = player.getYRot();
            sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "floor_crack",
                    hitPos, 0.0D, hitYaw, 1.15F, 2, 3.6F, -1, key + ":rupture");
            groundImpactFx(level, player, hitPos, 5.0D, 22, 38, 1.90F, 0.30F);
            emit(level, DUST_SLASH_RED, hitPos.add(0.0D, 0.35D, 0.0D), 22, 1.4D, 0.4D, 1.4D, 0.06D);
            impact(level, player, hitPos, 4.5D, 3.0D, ActiveSkillDamage.melee(player, 1.50D), 0.55D, 0.25D, 10);
            playAwSound(level, hitPos, "rupture_quick", 0.80F, randPitch(level, 0.6F, 0.7F));
            playAwSound(level, hitPos, "ult_stomp", 0.88F, randPitch(level, 0.9F, 1.1F));

            // SOF_PRO: delayed 2x damage + StunType.LONG (4.0s / 80t) + orbital crits
            schedule(20, () -> {
                if (!player.isAlive()) return;
                playAwSound(level, hitPos, "rupture_big", 0.95F, 0.85F);
                shake(level, hitPos, 26.0D, 2.2F, 0.38F);
                compactRing(level, hitPos, 3.8D, DUST_BARRIER_RING, 16, 4, 0.15D);
                emit(level, ParticleTypes.EXPLOSION, hitPos.add(0.0D, 0.6D, 0.0D), 4, 1.3D, 0.35D, 1.3D, 0.0D);
                List<LivingEntity> stunned = impact(level, player, hitPos, 6.0D, 4.0D,
                        ActiveSkillDamage.melee(player, 2.0D), 0.25D, 0.35D, 12);
                synchronized (ORBITAL_CRITS) {
                    for (LivingEntity target : stunned) {
                        LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
                        if (ep != null) {
                            ep.applyStun(StunType.LONG, 4.0F);
                        }
                        ORBITAL_CRITS.add(new OrbitalCrit(level, target, 80));
                    }
                }
            });
        });

        // Phase 6 (t=106 -> t=118): Authentic backflip leap up & back, then slam down
        schedule(106, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_BACKWARD, 0.06F);
            Vec3 back = look(player).scale(-1.0D);
            grantFallImmunity(player, level, 32);
            player.setDeltaMovement(back.x * 1.5D, 1.35D, back.z * 1.5D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "move", 0.72F, randPitch(level, 0.7F, 0.8F));
        });
        schedule(118, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 back = look(player).scale(-1.0D);
            grantFallImmunity(player, level, 30);
            player.setDeltaMovement(back.x * 0.4D, -2.0D, back.z * 0.4D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "warrior_airdash", 0.72F, randPitch(level, 0.9F, 1.1F));
        });

        schedule(130, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    private static void strikeSlash(ServerLevel level, ServerPlayer player, long token, String swordKey,
                                    String modelState, boolean firstSwing, boolean secondPair) {
        if (!SkillPhaseAnimator.isActive(player, token)) return;
        SkillPhaseAnimator.playPhase(player, token,
                firstSwing ? Animations.GREATSWORD_AUTO1 : Animations.GREATSWORD_AUTO2, 0.05F);
        Vec3 p = floor(player, level);
        sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, modelState,
                p, 1.9D, player.getYRot(), 1.0F, 1, 0.95F, player.getId(), swordKey);
        schedule(3, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            impact(level, player, forward(player, level, 1.8D, 1.0D), 4.2D, 2.2D,
                    ActiveSkillDamage.melee(player, 0.54D), 0.16D, 0.08D, 8);
            emit(level, DUST_GOLD_SPARK, floor(player, level).add(0.0D, 1.2D, 0.0D), 14, 0.85D, 0.4D, 0.85D, 0.03D);
            shake(level, floor(player, level), 14.0D, 0.65F, 0.12F);
        });
        if (secondPair) {
            playAwSound(level, p, "warrior_slash_ult_slash", 0.80F, randPitch(level, 0.9F, 1.1F));
        } else {
            playAwSound(level, p, "warrior_slash_ult", 0.80F, firstSwing ? randPitch(level, 0.6F, 0.7F) : randPitch(level, 0.8F, 0.9F));
        }
    }

    // -------------------------------------------------------------------------
    // Lifecycle, Barrier Hit, Fall Immunity & Ticking
    // -------------------------------------------------------------------------
    private static void clearBarrier(ServerPlayer player) {
        BarrierState state = BARRIERS.remove(player.getUUID());
        if (state != null) {
            stopModel(state.level, floor(player, state.level), state.key);
        }
    }

    public static void clearPlayer(UUID playerId) {
        FALL_IMMUNE_UNTIL.remove(playerId);
        BULWARK_COOLDOWNS.remove(playerId);
        BRUTAL_COMBOS.remove(playerId);
        BarrierState state = BARRIERS.remove(playerId);
        if (state != null) {
            stopModel(state.level, state.player.position(), state.key);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel level)) return;

        if (event.getSource().is(DamageTypeTags.IS_FALL)) {
            Long until = FALL_IMMUNE_UNTIL.get(player.getUUID());
            if (until != null && level.getGameTime() <= until) {
                event.setCanceled(true);
                player.fallDistance = 0.0F;
                return;
            }
        }

        BarrierState state = BARRIERS.get(player.getUUID());
        if (state == null) {
            if (PlayerActiveSkillData.getUnlocked(player).contains("aw_bulwark_instinct")) {
                triggerBulwark(player, level, false);
            }
            return;
        }
        if (state.expiresAt <= level.getGameTime() || state.blocksLeft <= 0) {
            clearBarrier(player);
            return;
        }

        event.setCanceled(true);
        state.blocksLeft--;
        int seq = ++state.hitSequence;
        Vec3 center = floor(player, level);

        level.playSound(null, center.x, center.y, center.z, SoundEvents.ELDER_GUARDIAN_HURT, SoundSource.PLAYERS, 0.8F, 1.2F);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F, 0.85F);
        expandingRings(level, center, DUST_BARRIER_RING, 1, 7, 0);
        impact(level, player, center, 5.5D, 2.5D, ActiveSkillDamage.melee(player, 0.50D), 0.55D, 0.15D, 8);
        shake(level, center, 16.0D, 0.75F, 0.16F);

        if (state.blocksLeft <= 0) {
            sendModel(level, "bloodbound_barrier/bloodbound_barrier.bbmodel", "hit",
                    center, 1.25D, player.getYRot(), 1.0F, 0.45F, player.getId(), state.key);
            schedule(9, () -> {
                if (BARRIERS.get(player.getUUID()) == state) {
                    clearBarrier(player);
                }
            });
        } else {
            sendModel(level, "bloodbound_barrier/bloodbound_barrier.bbmodel", "hit",
                    center, 1.25D, player.getYRot(), 1.0F, 0.5F, player.getId(), state.key);
            schedule(10, () -> {
                BarrierState cur = BARRIERS.get(player.getUUID());
                if (cur == state && cur.hitSequence == seq && cur.blocksLeft > 0 && player.isAlive()) {
                    float remaining = Math.max(0.2F, (cur.expiresAt - level.getGameTime()) / 20.0F);
                    sendModel(level, "bloodbound_barrier/bloodbound_barrier.bbmodel", "idle_bloodbound_barrier",
                            floor(player, level), 1.25D, player.getYRot(), 1.0F, remaining, player.getId(), state.key);
                }
            });
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        List<Runnable> ready = new ArrayList<>();
        synchronized (TASKS) {
            for (int i = TASKS.size() - 1; i >= 0; i--) {
                ScheduledTask task = TASKS.get(i);
                task.ticksLeft--;
                if (task.ticksLeft <= 0) {
                    ready.add(task.action);
                    TASKS.remove(i);
                }
            }
        }
        for (Runnable action : ready) {
            action.run();
        }

        // Expire unfinished Brutal Combo chains -> trigger full cooldown cleanly
        for (Map.Entry<UUID, BrutalComboState> e : BRUTAL_COMBOS.entrySet()) {
            BrutalComboState st = e.getValue();
            if (!st.player.isAlive() || st.level.getGameTime() >= st.expiresAt) {
                if (BRUTAL_COMBOS.remove(e.getKey(), st)) {
                    int[] cds = PlayerActiveSkillData.getServerCooldowns(e.getKey());
                    int[] delays = PlayerActiveSkillData.getServerCastDelays(e.getKey());
                    cds[st.slot] = st.fullCooldownTicks;
                    delays[st.slot] = 0;
                    if (st.player.isAlive()) {
                        ActiveSkillEvents.sync(st.player);
                    }
                }
            }
        }

        synchronized (ORBITAL_CRITS) {
            Iterator<OrbitalCrit> it = ORBITAL_CRITS.iterator();
            while (it.hasNext()) {
                OrbitalCrit oc = it.next();
                if (--oc.ticksLeft <= 0 || !oc.target.isAlive()) {
                    it.remove();
                    continue;
                }
                if (oc.age++ % 2 == 0) {
                    double angle = oc.age * 0.45D;
                    Vec3 head = oc.target.position().add(Math.cos(angle) * 0.5D, 2.3D, Math.sin(angle) * 0.5D);
                    Vec3 opp = oc.target.position().add(-Math.cos(angle) * 0.5D, 2.3D, -Math.sin(angle) * 0.5D);
                    emit(oc.level, ParticleTypes.CRIT, head, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                    emit(oc.level, ParticleTypes.CRIT, opp, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
            }
        }

        for (BarrierState state : BARRIERS.values()) {
            if (!state.player.isAlive() || state.expiresAt <= state.level.getGameTime()) {
                clearBarrier(state.player);
            }
        }
    }
}
