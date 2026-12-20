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
 * AWAKENED_WARRIOR (7 skills) — 100% pure AW assets, tier-balanced VFX:
 * - Zero cross-pack assets (no bloodmoon_vampire), zero Epic Fight blocky fractures
 * - Common/Rare (Bulwark, Barrier, Vicious Strike, Berserker's Leap): clean native models + shockwaves
 * - Epic (Brutal Combo, Relentless Whirlwind): boosted with AW's own `@show_only:` fiery vortex/impact slices
 * - Legendary (Strike of Fury): pure native 13f flipbooks + imploding sphere + SOF_PRO 4s LONG stun
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class AwakenedWarriorVfxManager {
    private static final String AW = "bbmodels/awakened_warrior/";
    private static final double SYNC_RADIUS_SQ = 64.0D * 64.0D;
    private static final long BRUTAL_WINDOW_TICKS = 90L;

    private static final DustColorTransitionOptions DUST_BULWARK_INNER = dust(0xFF8C1A, 0xFF2802, 0.82F);
    private static final DustColorTransitionOptions DUST_BULWARK_OUTER = dust(0xFF5E00, 0xC70000, 0.82F);
    private static final DustColorTransitionOptions DUST_BARRIER_RING = dust(0xFF2410, 0x6B0505, 0.80F);
    private static final DustColorTransitionOptions DUST_SLASH_RED = dust(0xFF7B10, 0x990000, 1.05F);
    private static final DustColorTransitionOptions DUST_GOLD_SPARK = dust(0xFFF6B2, 0xFF7A00, 0.90F);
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
        int nextStage;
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
        sendModel(level, model, state, pos, yOffset, yaw, scale, durationSec, followId, "", key);
    }

    private static void sendModel(ServerLevel level, String model, String state, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, int followId, String filter, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                AW + model, state, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followId, 0, 1, filter, 0.0F, true, key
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
        sendFlipbook(level, prefix, frames, state, pos, yOffset, yaw, scale, ticksPerFrame, durationSec, followId, "", key);
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frames, String state, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame,
                                     float durationSec, int followId, String filter, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                AW + prefix, state, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followId, frames, ticksPerFrame, filter, 0.0F, true, key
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
            Vec3 p = center.add(Math.cos(a) * radius, 0.10D, Math.sin(a) * radius);
            emit(level, particle, p, perSegment, 0.10D, vSpread, 0.10D, 0.01D);
        }
    }

    private static void particleLine(ServerLevel level, Vec3 start, Vec3 dir, double length, int steps,
                                     ParticleOptions p1, ParticleOptions p2, int count) {
        double stepDist = length / Math.max(1, steps - 1);
        for (int i = 0; i < steps; i++) {
            Vec3 pt = start.add(dir.scale(i * stepDist));
            emit(level, p1, pt, count, 0.35D, 0.25D, 0.35D, 0.03D);
            if (p2 != null && i % 2 == 0) {
                emit(level, p2, pt, Math.max(1, count / 2), 0.28D, 0.22D, 0.28D, 0.04D);
            }
        }
    }

    private static void expandingRings(ServerLevel level, Vec3 center, ParticleOptions particle,
                                       int firstR, int lastR, int startDelay) {
        for (int r = firstR; r <= lastR; r++) {
            final int radius = r;
            schedule(startDelay + (r - firstR), () ->
                    compactRing(level, center, radius, particle, Math.min(20, 12 + radius), 5, 0.10D));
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
            if (i % 3 == 0) {
                emit(level, ParticleTypes.FLAME, p, 2, spread * 0.5D, spread * 0.5D, spread * 0.5D, 0.02D);
            }
        }
    }

    private static void shockwaveImpactFx(ServerLevel level, Vec3 pos, double ringRadius,
                                          int smokeCount, int dirtCount, float shakeIntensity, float shakeDur) {
        emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.add(0.0D, 0.18D, 0.0D), smokeCount, 1.15D, 0.15D, 1.15D, 0.03D);
        emit(level, DIRT_CRACK, pos.add(0.0D, 0.18D, 0.0D), dirtCount, 1.10D, 0.30D, 1.10D, 0.10D);
        emit(level, ParticleTypes.FLAME, pos.add(0.0D, 0.25D, 0.0D), 22, 1.05D, 0.30D, 1.05D, 0.07D);
        emit(level, ParticleTypes.LAVA, pos.add(0.0D, 0.28D, 0.0D), 10, 0.80D, 0.30D, 0.80D, 0.05D);
        compactRing(level, pos, ringRadius * 0.6D, DUST_SLASH_RED, 14, 4, 0.16D);
        compactRing(level, pos, ringRadius, DUST_GOLD_SPARK, 16, 4, 0.12D);
        shake(level, pos, 22.0D, shakeIntensity, shakeDur);
    }

    private static void slashBurstFx(ServerLevel level, Vec3 center, Vec3 dir) {
        Vec3 right = new Vec3(-dir.z, 0.0D, dir.x);
        for (int i = -2; i <= 2; i++) {
            Vec3 arc = center.add(right.scale(i * 0.65D)).add(dir.scale(1.1D - Math.abs(i) * 0.22D));
            emit(level, DUST_SLASH_RED, arc, 4, 0.16D, 0.18D, 0.16D, 0.02D);
            emit(level, ParticleTypes.FLAME, arc, 2, 0.12D, 0.14D, 0.12D, 0.04D);
        }
        emit(level, ParticleTypes.SWEEP_ATTACK, center.add(dir.scale(1.4D)), 2, 0.55D, 0.2D, 0.55D, 0.0D);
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
            emit(level, ParticleTypes.CRIT, target.position().add(0.0D, 1.1D, 0.0D), 7, 0.25D, 0.26D, 0.25D, 0.05D);
            emit(level, ParticleTypes.FLAME, target.position().add(0.0D, 1.0D, 0.0D), 4, 0.22D, 0.22D, 0.22D, 0.04D);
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
                    target.setDeltaMovement(direction.x * knockback, 0.20D, direction.z * knockback);
                    target.hurtMarked = true;
                }
                emit(level, ParticleTypes.CRIT, target.position().add(0.0D, 1.1D, 0.0D), 7, 0.25D, 0.25D, 0.25D, 0.05D);
                emit(level, ParticleTypes.FLAME, target.position().add(0.0D, 1.0D, 0.0D), 4, 0.22D, 0.22D, 0.22D, 0.04D);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. Bulwark Instinct (Common — clean orange-red rings + light aura)
    // -------------------------------------------------------------------------
    public static void castBulwarkInstinct(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_BACKWARD, 0.05F);
        triggerBulwark(player, level, true);
        schedule(12, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    private static void triggerBulwark(ServerPlayer player, ServerLevel level, boolean force) {
        long now = level.getGameTime();
        if (!force && BULWARK_COOLDOWNS.getOrDefault(player.getUUID(), Long.MIN_VALUE) > now) return;
        BULWARK_COOLDOWNS.put(player.getUUID(), now + 200L);
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 2, false, true, true));
        Vec3 center = floor(player, level);
        playAwSound(level, center, "warrior_airdash", 0.72F, randPitch(level, 0.7F, 0.8F));
        compactRing(level, center, 0.75D, DUST_BULWARK_INNER, 12, 3, 0.28D);
        compactRing(level, center, 1.55D, DUST_BULWARK_OUTER, 14, 3, 0.10D);
        emit(level, ParticleTypes.FLAME, center.add(0.0D, 0.6D, 0.0D), 10, 0.45D, 0.40D, 0.45D, 0.03D);
    }

    // -------------------------------------------------------------------------
    // 2. Bloodbound Barrier (Rare — clean native barrier + AW impact ring on block)
    // -------------------------------------------------------------------------
    public static void castBloodboundBarrier(ServerPlayer player, ServerLevel level) {
        clearBarrier(player);
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_GREATSWORD, 0.08F);

        Vec3 center = floor(player, level);
        String key = "aw_barrier:" + player.getUUID();
        BarrierState state = new BarrierState(player, level, key, level.getGameTime() + 160L);
        BARRIERS.put(player.getUUID(), state);

        playAwSound(level, center, "warrior_airdash", 0.78F, randPitch(level, 0.4F, 0.6F));
        sendModel(level, "bloodbound_barrier/bloodbound_barrier.bbmodel", "animation",
                center, 1.25D, player.getYRot(), 1.0F, 0.85F, player.getId(), key);
        expandingRings(level, center, DUST_BARRIER_RING, 1, 3, 0);

        schedule(17, () -> {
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
    // 3. Brutal Combo (Epic — manual 5-stage + boosted with AW's OWN `@show_only:` slices!)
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

        long token = SkillPhaseAnimator.begin(player);
        String key = "aw_brutal:" + uuid + ":" + now;

        switch (stage) {
            case 1 -> {
                delays[slot] = 12;
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AUTO1, 0.05F);
                schedule(4, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    comboFlipbookSlash(level, player, "slash_left_diag", key + ":1", 1.25D, 1.15F, 3.2D, 0.62D, 0.24D, 0.10D);
                    // AW-native impact flash slice from berserker_leap!
                    sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                            forward(player, level, 1.4D, 0.0D), 0.15D, player.getYRot(), 0.90F, 1, 0.70F, -1,
                            "@show_only:allef_impact", key + ":1i");
                    playAwSound(level, player.position(), "warrior_slash", 0.82F, randPitch(level, 0.9F, 1.05F));
                });
                schedule(15, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            case 2 -> {
                delays[slot] = 18;
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AUTO2, 0.05F);
                schedule(11, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    comboFlipbookSlash(level, player, "slash_right_diag", key + ":2", 1.25D, 1.22F, 3.5D, 0.72D, 0.30D, 0.12D);
                    // AW-native impact flash slice from berserker_leap (active 0..0.45s + smooth fade)!
                    sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                            forward(player, level, 1.5D, 0.0D), 0.20D, player.getYRot(), 0.96F, 1, 0.68F, -1,
                            "@show_only:allef_impact", key + ":2i");
                    playAwSound(level, player.position(), "warrior_slash", 0.88F, randPitch(level, 0.82F, 0.98F));
                });
                schedule(28, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            case 3 -> {
                delays[slot] = 15;
                SkillPhaseAnimator.playPhase(player, token, Animations.SPEAR_DASH, 0.05F);
                Vec3 d = look(player);
                player.setDeltaMovement(d.x * 0.65D, -0.04D, d.z * 0.65D);
                player.hurtMarked = true;
                schedule(5, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    Vec3 dir = look(player);
                    Vec3 base = floor(player, level);
                    Vec3 p = forward(player, level, 0.3D, 1.2D);
                    sendFlipbook(level, "brutal_combo/brutal_combo", 8, "pierce",
                            base, 1.2D, player.getYRot(), 1.20F, 1, 0.65F, player.getId(), "allwarrior_efv1_1", key + ":3");
                    // AW-native fiery burst around player on lunge thrust!
                    sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                            base, 0.45D, player.getYRot(), 0.95F, 1, 0.70F, player.getId(), "@show_only:allef_fire_spin", key + ":3f");
                    lineDamage(level, player, p, dir, 6.2D, 1.5D, ActiveSkillDamage.melee(player, 0.82D), 0.45D, 6);
                    particleLine(level, p.add(dir.scale(0.8D)), dir, 5.4D, 6, DUST_SLASH_RED, ParticleTypes.FLAME, 5);
                    playAwSound(level, p, "warrior_pierce", 0.85F, randPitch(level, 0.9F, 1.1F));
                    shake(level, p, 14.0D, 0.68F, 0.14F);
                });
                schedule(19, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            case 4 -> {
                delays[slot] = 18;
                SkillPhaseAnimator.playPhase(player, token, Animations.STEEL_WHIRLWIND, 0.05F);
                Vec3 d = look(player);
                scheduleLunge(player, token, d, 0.48D, 0.42D, 5, 0);
                grantFallImmunity(player, level, 30);
                sendFlipbook(level, "brutal_combo/brutal_combo", 8, "spin",
                        floor(player, level), 1.2D, player.getYRot(), 1.18F, 1, 0.65F, player.getId(), "allwarrior_efv1_1", key + ":spin1");
                // AW-native fiery vortex from berserker_leap!
                sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                        floor(player, level), 0.55D, player.getYRot(), 1.15F, 1, 0.95F, player.getId(), "@show_only:allef_fire_spin", key + ":vortex");
                impact(level, player, floor(player, level).add(0.0D, 1.0D, 0.0D), 3.4D, 2.5D,
                        ActiveSkillDamage.melee(player, 0.70D), 0.15D, 0.54D, 6);
                compactRing(level, floor(player, level).add(0.0D, 0.8D, 0.0D), 2.5D, DUST_SLASH_RED, 16, 3, 0.25D);
                emit(level, ParticleTypes.FLAME, player.position().add(0.0D, 1.0D, 0.0D), 16, 1.2D, 0.4D, 1.2D, 0.05D);
                playAwSound(level, player.position(), "move", 0.75F, randPitch(level, 0.7F, 0.8F));
                playAwSound(level, player.position(), "warrior_wheel_spin", 0.82F, randPitch(level, 0.9F, 1.1F));

                schedule(7, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    sendFlipbook(level, "brutal_combo/brutal_combo", 8, "spin_loop",
                            floor(player, level), 1.2D, player.getYRot(), 1.18F, 1, 0.50F, player.getId(), "allwarrior_efv1_1", key + ":spin2");
                    impact(level, player, floor(player, level).add(0.0D, 1.0D, 0.0D), 3.4D, 2.5D,
                            ActiveSkillDamage.melee(player, 0.70D), 0.15D, 0.54D, 6);
                    compactRing(level, floor(player, level).add(0.0D, 1.0D, 0.0D), 2.8D, DUST_GOLD_SPARK, 16, 3, 0.25D);
                    playAwSound(level, player.position(), "warrior_wheel_spin", 0.82F, randPitch(level, 0.95F, 1.15F));
                });
                schedule(24, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
            }
            default -> {
                delays[slot] = 0;
                SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_DASH, 0.05F);
                Vec3 d = look(player);
                grantFallImmunity(player, level, 30);
                scheduleLunge(player, token, d, 0.45D, -1.5D, 2, 0);
                playAwSound(level, player.position(), "move", 0.75F, randPitch(level, 0.7F, 0.8F));
                playAwSound(level, player.position(), "warrior_slash", 0.88F, randPitch(level, 0.8F, 0.95F));

                schedule(6, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    sendFlipbook(level, "brutal_combo/brutal_combo", 8, "strike",
                            forward(player, level, 0.25D, 1.25D), 0.0D, player.getYRot(), 1.25F, 1, 0.65F, -1, "allwarrior_efv1_1", key + ":5");
                });
                schedule(7, () -> {
                    if (!SkillPhaseAnimator.isActive(player, token)) return;
                    float slamYaw = player.getYRot();
                    Vec3 hit = forward(player, level, 2.0D, 0.05D);
                    playAwSound(level, hit, "rupture_quick", 0.92F, randPitch(level, 0.75F, 0.9F));
                    sendFlipbook(level, "extras/vfx_earthquake_rupture", 5, "skill2",
                            hit, 0.0D, slamYaw, 1.25F, 4, 2.8F, -1, key + ":rupture");
                    sendModel(level, "extras/vfx_rubbles.bbmodel", "skill",
                            hit, 0.0D, slamYaw, 1.25F, 2.1F, -1, key + ":rubble");
                    // AW-native impact & stone burst slice (instant burst + full 2.4s SOF expanding shockwave!)
                    sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                            hit, 0.0D, slamYaw, 1.15F, 1, 0.68F, -1,
                            "@show_only:allef_impact", key + ":fin0");
                    sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "floor_crack",
                            hit, 0.0D, slamYaw, 1.12F, 1, 2.4F, -1,
                            "@show_only:allef_impact,allef_stone_impact", key + ":fin");
                    shockwaveImpactFx(level, hit, 4.0D, 18, 30, 1.60F, 0.28F);
                    impact(level, player, hit, 3.8D, 2.4D, ActiveSkillDamage.melee(player, 1.35D), 0.52D, 0.55D, 6);
                });
                schedule(25, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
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

    private static void comboFlipbookSlash(ServerLevel level, ServerPlayer player, String awState, String key,
                                           double yOffset, float scale, double radius, double mult, double kb, double yLaunch) {
        Vec3 dir = look(player);
        Vec3 base = floor(player, level);
        float yaw = player.getYRot();
        sendFlipbook(level, "brutal_combo/brutal_combo", 8, awState,
                base, yOffset, yaw, scale, 1, 0.55F, player.getId(), "allwarrior_efv1_1", key);
        slashBurstFx(level, base.add(0.0D, yOffset, 0.0D), dir);
        impact(level, player, forward(player, level, 1.4D, 0.9D), radius, 2.1D,
                ActiveSkillDamage.melee(player, mult), kb, yLaunch, 6);
        shake(level, player.position(), 13.0D, 0.60F, 0.12F);
    }

    // -------------------------------------------------------------------------
    // 4. Berserker's Leap (Rare — clean native VFX, no Strike of Fury borrow!)
    // -------------------------------------------------------------------------
    public static void castBerserkersLeap(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        String key = "aw_berserker:" + player.getUUID() + ":" + level.getGameTime();

        SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AUTO1, 0.05F);
        schedule(4, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 d = look(player);
            float yaw = player.getYRot();
            Vec3 origin = floor(player, level);
            playAwSound(level, origin, "warrior_slash", 0.80F, randPitch(level, 0.9F, 1.1F));
            playAwSound(level, origin, "rupture_quick", 0.80F, randPitch(level, 0.9F, 1.1F));
            sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                    origin.add(d.scale(0.7D)), 0.0D, yaw, 1.05F, 2, 2.15F, -1, key + ":line");
            sendFlipbook(level, "brutal_combo/brutal_combo", 8, "slash_up",
                    origin, 1.25D, yaw, 1.15F, 1, 0.55F, player.getId(), "allwarrior_efv1_1", key + ":up");
            particleLine(level, origin.add(d.scale(0.7D)).add(0.0D, 0.25D, 0.0D), d, 6.0D, 7, DUST_SLASH_RED, ParticleTypes.FLAME, 4);
            lineDamage(level, player, origin.add(d.scale(0.7D)), d, 6.0D, 2.5D,
                    ActiveSkillDamage.melee(player, 0.72D), 0.65D, 6);
            shake(level, origin, 15.0D, 0.75F, 0.16F);
        });

        schedule(14, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AIR_SLASH, 0.06F);
            Vec3 d = look(player);
            grantFallImmunity(player, level, 34);
            player.setDeltaMovement(d.x * 1.35D, 0.98D, d.z * 1.35D);
            player.hurtMarked = true;
            emit(level, ParticleTypes.FLAME, player.position().add(0.0D, 0.3D, 0.0D), 14, 0.55D, 0.25D, 0.55D, 0.05D);
            playAwSound(level, player.position(), "move", 0.78F, randPitch(level, 0.9F, 1.1F));
        });

        schedule(24, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 d = look(player);
            grantFallImmunity(player, level, 30);
            player.setDeltaMovement(d.x * 0.4D, -1.5D, d.z * 0.4D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "warrior_airdash", 0.78F, randPitch(level, 0.9F, 1.1F));
        });

        schedule(29, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            float hitYaw = player.getYRot();
            Vec3 hit = forward(player, level, 0.2D, 0.0D);
            Vec3 rupture = forward(player, level, 2.0D, 0.05D);
            playAwSound(level, rupture, "rupture_quick", 0.92F, randPitch(level, 0.9F, 1.1F));
            sendFlipbook(level, "brutal_combo/brutal_combo", 8, "strike",
                    hit.add(0.0D, 1.25D, 0.0D), 0.0D, hitYaw, 1.2F, 1, 0.65F, -1, "allwarrior_efv1_1", key + ":down");
            sendFlipbook(level, "extras/vfx_earthquake_rupture", 5, "skill2",
                    rupture, 0.0D, hitYaw, 1.20F, 4, 2.8F, -1, key + ":rupture");
            sendModel(level, "extras/vfx_rubbles.bbmodel", "skill",
                    rupture, 0.0D, hitYaw, 1.20F, 2.1F, -1, key + ":rubble");
            shockwaveImpactFx(level, rupture, 3.8D, 18, 28, 1.48F, 0.26F);
        });
        schedule(30, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            impact(level, player, forward(player, level, 1.5D, 0.2D), 3.6D, 2.2D,
                    ActiveSkillDamage.melee(player, 1.35D), 0.58D, 0.34D, 6);
        });

        schedule(42, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    // -------------------------------------------------------------------------
    // 5. Relentless Whirlwind (Epic — pure AW cyclone + fiery vortex/charge/impact slices!)
    // -------------------------------------------------------------------------
    public static void castRelentlessWhirlwind(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        Vec3 direction = look(player);
        String key = "aw_whirlwind:" + player.getUUID() + ":" + level.getGameTime();

        SkillPhaseAnimator.playPhase(player, token, Animations.STEEL_WHIRLWIND, 0.05F);
        // Layer 1: AW spin2 (allwarrior_efv1_1 hidden!)
        sendFlipbook(level, "relentless_whirlwind/relentless_whirlwind", 8, "spin2",
                floor(player, level), 1.15D, player.getYRot(), 1.15F, 1, 1.6F, player.getId(), "allwarrior_efv1_1", key + ":spin");
        // Layer 2: AW-native fire vortex from berserker_leap (re-pulsed cleanly so it never dies early!)
        sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                floor(player, level), 0.50D, player.getYRot(), 1.22F, 1, 0.72F, player.getId(), "@show_only:allef_fire_spin", key + ":fire1");
        schedule(14, () -> {
            if (SkillPhaseAnimator.isActive(player, token)) {
                sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                        floor(player, level), 0.50D, player.getYRot(), 1.22F, 1, 0.72F, player.getId(), "@show_only:allef_fire_spin", key + ":fire2");
            }
        });
        // Layer 3: AW-native swirling energy ring from strike_of_fury (natural 0..1.45s fade-out!)
        sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "charge_sword",
                floor(player, level), 0.35D, player.getYRot(), 1.12F, 1, 1.55F, player.getId(), "@show_only:allef_charge", key + ":charge");
        scheduleLunge(player, token, direction, 0.22D, 0.0D, 26, 0);

        for (int i = 0; i < 5; i++) {
            schedule(i * 5, () -> {
                if (SkillPhaseAnimator.isActive(player, token)) {
                    playAwSound(level, player.position(), "warrior_wheel_spin", 0.80F, randPitch(level, 0.85F, 1.1F));
                }
            });
        }
        for (int i = 0; i < 4; i++) {
            schedule(i * 7, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                Vec3 p = floor(player, level).add(0.0D, 0.7D, 0.0D);
                List<LivingEntity> hit = impact(level, player, p, 5.5D, 2.5D,
                        ActiveSkillDamage.melee(player, 0.48D), 0.14D, 0.36D, 8);
                schedule(3, () -> {
                    for (LivingEntity e : hit) {
                        if (e.isAlive()) {
                            e.setDeltaMovement(e.getDeltaMovement().x, -0.35D, e.getDeltaMovement().z);
                            e.hurtMarked = true;
                        }
                    }
                });
                compactRing(level, p, 2.8D, DUST_SLASH_RED, 16, 4, 0.14D);
                compactRing(level, p, 2.0D, ParticleTypes.FLAME, 12, 2, 0.10D);
                emit(level, ParticleTypes.SWEEP_ATTACK, p.add(0.0D, 0.35D, 0.0D), 3, 1.6D, 0.25D, 1.6D, 0.0D);
            });
        }

        schedule(32, () -> {
            stopModel(level, player.position(), key + ":spin");
            stopModel(level, player.position(), key + ":fire1");
            stopModel(level, player.position(), key + ":fire2");
            stopModel(level, player.position(), key + ":charge");
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_BACKWARD, 0.05F);
            Vec3 d = look(player);
            scheduleLunge(player, token, d.scale(-1.0D), 1.05D, -0.05D, 2, 0);
            emit(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, floor(player, level).add(0.0D, 0.2D, 0.0D), 8, 0.45D, 0.12D, 0.45D, 0.02D);
            playAwSound(level, player.position(), "move", 0.78F, randPitch(level, 0.7F, 0.8F));
        });

        schedule(40, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_DASH, 0.05F);
            Vec3 d = look(player);
            player.setDeltaMovement(d.x * 0.7D, -0.05D, d.z * 0.7D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "move", 0.78F, randPitch(level, 0.7F, 0.8F));
            schedule(6, () -> whirlwindPierce(player, level, token, look(player), key + ":pierce1"));
        });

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
        Vec3 base = floor(player, level);
        Vec3 hitOrigin = forward(player, level, 0.8D, 1.2D);
        float yaw = player.getYRot();
        sendFlipbook(level, "relentless_whirlwind/relentless_whirlwind", 8, "dash_pierce",
                base, 1.15D, yaw, 1.15F, 1, 0.65F, player.getId(), "allwarrior_efv1_1", key);
        // AW-native impact burst from berserker_leap!
        sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                hitOrigin.add(dir.scale(2.5D)), 0.0D, yaw, 1.05F, 1, 0.70F, -1, "@show_only:allef_impact", key + ":imp");
        lineDamage(level, player, hitOrigin, dir, 7.0D, 1.5D, ActiveSkillDamage.melee(player, 0.56D), 0.52D, 8);
        particleLine(level, hitOrigin, dir, 6.8D, 7, DUST_SLASH_RED, ParticleTypes.FLAME, 5);
        playAwSound(level, hitOrigin, "warrior_pierce", 0.82F, randPitch(level, 0.75F, 0.95F));
        shake(level, hitOrigin, 15.0D, 0.76F, 0.14F);
    }

    // -------------------------------------------------------------------------
    // 6. Vicious Strike (Rare — clean native version, blade slams EXACT at t=25!)
    // -------------------------------------------------------------------------
    public static void castViciousStrike(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        Vec3 origin = floor(player, level);
        float yaw = player.getYRot();
        String key = "aw_vicious:" + player.getUUID() + ":" + level.getGameTime();

        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_GREATSWORD, 0.08F);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 26, 50, false, false, false));
        sendModel(level, "vicious_strike/vicious_strike_charge.bbmodel", "charge",
                origin, 2.4D, yaw, 1.08F, 1.45F, player.getId(), key + ":charge");
        playAwSound(level, origin, "warrior_stomp_charge", 0.80F, randPitch(level, 0.9F, 1.1F));
        compactRing(level, origin, 1.5D, DUST_BULWARK_OUTER, 14, 4, 0.18D);
        schedule(10, () -> {
            if (SkillPhaseAnimator.isActive(player, token)) {
                compactRing(level, floor(player, level), 1.0D, DUST_GOLD_SPARK, 12, 4, 0.25D);
                emit(level, ParticleTypes.FLAME, player.position().add(0.0D, 1.0D, 0.0D), 14, 0.65D, 0.6D, 0.65D, 0.03D);
            }
        });

        schedule(18, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_DASH, 0.05F);
        });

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
                    start, 0.0D, castYaw, 1.08F, 2, 2.2F, -1, key + ":line");
            sendFlipbook(level, "brutal_combo/brutal_combo", 8, "slash_up2",
                    base, 1.25D, castYaw, 1.15F, 1, 0.55F, player.getId(), "allwarrior_efv1_1", key + ":up");
            lineDamage(level, player, start, d, 14.0D, 2.6D, ActiveSkillDamage.melee(player, 1.15D), 1.05D, 9);
            particleLine(level, start.add(0.0D, 0.35D, 0.0D), d, 12.5D, 10, DUST_SLASH_RED, ParticleTypes.FLAME, 5);
            shockwaveImpactFx(level, start.add(d.scale(4.5D)), 4.2D, 18, 30, 1.55F, 0.26F);
            playAwSound(level, start, "warrior_stomp", 0.85F, randPitch(level, 0.9F, 1.1F));
            schedule(2, () -> playAwSound(level, start, "rupture_big", 0.85F, randPitch(level, 0.9F, 1.1F)));
        });

        schedule(43, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    // -------------------------------------------------------------------------
    // 7. Strike of Fury (Legendary — pure native 13f flipbooks, balanced & iconic!)
    // -------------------------------------------------------------------------
    public static void castStrikeOfFury(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        Vec3 origin = floor(player, level);
        float yaw = player.getYRot();
        String key = "aw_strike:" + player.getUUID() + ":" + level.getGameTime();
        String swordKey = key + ":sword";

        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_GREATSWORD, 0.08F);
        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 40, 0, false, false, false));
        grantFallImmunity(player, level, 55);
        sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "charge_sword",
                origin, 1.15D, yaw, 1.0F, 1, 2.05F, player.getId(), swordKey);
        playAwSound(level, origin, "warrior_charge", 0.88F, 1.0F);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.85F, 0.7F);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.85F, 1.0F);

        for (int i = 0; i < 10; i++) {
            final double radius = 5.0D - i * 0.5D;
            final int packets = Math.max(7, 15 - i);
            final int perPacket = Math.max(3, 6 - (i / 3));
            schedule(i, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                compactSphereShell(level, player.position().add(0.0D, 0.7D, 0.0D), radius, packets, perPacket);
            });
        }
        for (int t = 12; t <= 36; t += 8) {
            schedule(t, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                compactRing(level, floor(player, level), 2.4D, DUST_GOLD_SPARK, 14, 3, 0.25D);
                emit(level, ParticleTypes.FLAME, player.position().add(0.0D, 0.9D, 0.0D), 12, 0.9D, 0.55D, 0.9D, 0.04D);
            });
        }

        schedule(40, () -> strikeSlash(level, player, token, swordKey + ":s1", "sword_slash1", true, false));
        schedule(48, () -> strikeSlash(level, player, token, swordKey + ":s2", "sword_slash2", false, false));
        schedule(56, () -> strikeSlash(level, player, token, swordKey + ":s3", "sword_slash1", true, true));
        schedule(64, () -> strikeSlash(level, player, token, swordKey + ":s4", "sword_slash2", false, true));

        schedule(74, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GREATSWORD_AIR_SLASH, 0.05F);
            Vec3 d = look(player);
            grantFallImmunity(player, level, 35);
            sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "sword_jump",
                    floor(player, level), 1.15D, player.getYRot(), 1.0F, 1, 1.25F, player.getId(), swordKey);
            player.setDeltaMovement(d.x * 1.35D, 1.35D, d.z * 1.35D);
            player.hurtMarked = true;
            emit(level, ParticleTypes.FLAME, player.position().add(0.0D, 0.5D, 0.0D), 16, 0.65D, 0.35D, 0.65D, 0.05D);
            playAwSound(level, player.position(), "move", 0.80F, randPitch(level, 0.7F, 0.8F));
        });

        schedule(88, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 d = look(player);
            grantFallImmunity(player, level, 38);
            sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "sword_stomp",
                    floor(player, level), 1.15D, player.getYRot(), 1.0F, 1, 2.15F, player.getId(), swordKey);
            player.setDeltaMovement(d.x * 0.4D, -2.0D, d.z * 0.4D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "warrior_airdash", 0.85F, randPitch(level, 0.9F, 1.1F));
        });

        schedule(96, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            final Vec3 hitPos = floor(player, level).add(0.0D, 0.08D, 0.0D);
            final float hitYaw = player.getYRot();
            sendFlipbook(level, "strike_of_fury/strike_of_fury", 13, "floor_crack",
                    hitPos, 0.0D, hitYaw, 1.2F, 2, 3.6F, -1, "sword", key + ":rupture");
            shockwaveImpactFx(level, hitPos, 5.2D, 24, 36, 2.0F, 0.32F);
            expandingRings(level, hitPos, DUST_SLASH_RED, 2, 6, 0);
            impact(level, player, hitPos, 4.8D, 3.0D, ActiveSkillDamage.melee(player, 1.55D), 0.58D, 0.28D, 10);
            playAwSound(level, hitPos, "rupture_quick", 0.86F, randPitch(level, 0.6F, 0.7F));
            playAwSound(level, hitPos, "ult_stomp", 0.92F, randPitch(level, 0.9F, 1.1F));

            // SOF_PRO delayed 2x detonation + StunType.LONG (4.0s / 80t) + orbital crits
            schedule(20, () -> {
                if (!player.isAlive()) return;
                playAwSound(level, hitPos, "rupture_big", 0.98F, 0.85F);
                shockwaveImpactFx(level, hitPos, 6.0D, 22, 30, 2.3F, 0.38F);
                emit(level, ParticleTypes.EXPLOSION, hitPos.add(0.0D, 0.8D, 0.0D), 4, 1.4D, 0.4D, 1.4D, 0.0D);
                List<LivingEntity> stunned = impact(level, player, hitPos, 6.2D, 4.0D,
                        ActiveSkillDamage.melee(player, 2.0D), 0.28D, 0.38D, 12);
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

        schedule(106, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_STEP_BACKWARD, 0.06F);
            Vec3 back = look(player).scale(-1.0D);
            grantFallImmunity(player, level, 32);
            player.setDeltaMovement(back.x * 1.5D, 1.35D, back.z * 1.5D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "move", 0.78F, randPitch(level, 0.7F, 0.8F));
        });
        schedule(118, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 back = look(player).scale(-1.0D);
            grantFallImmunity(player, level, 30);
            player.setDeltaMovement(back.x * 0.4D, -2.0D, back.z * 0.4D);
            player.hurtMarked = true;
            playAwSound(level, player.position(), "warrior_airdash", 0.78F, randPitch(level, 0.9F, 1.1F));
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
                p, 1.15D, player.getYRot(), 1.0F, 1, 0.58F, player.getId(), swordKey);
        schedule(2, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 dir = look(player);
            slashBurstFx(level, floor(player, level).add(0.0D, 1.2D, 0.0D), dir);
            emit(level, DUST_GOLD_SPARK, floor(player, level).add(0.0D, 1.2D, 0.0D), 14, 1.0D, 0.4D, 1.0D, 0.04D);
            impact(level, player, forward(player, level, 1.9D, 1.0D), 4.4D, 2.2D,
                    ActiveSkillDamage.melee(player, 0.56D), 0.16D, 0.08D, 8);
            shake(level, floor(player, level), 15.0D, 0.72F, 0.12F);
        });
        if (secondPair) {
            playAwSound(level, p, "warrior_slash_ult_slash", 0.85F, randPitch(level, 0.9F, 1.1F));
        } else {
            playAwSound(level, p, "warrior_slash_ult", 0.85F, firstSwing ? randPitch(level, 0.6F, 0.7F) : randPitch(level, 0.8F, 0.9F));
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
        sendFlipbook(level, "berserker_leap/berserker_leap", 13, "animation",
                center, 0.0D, player.getYRot(), 1.05F, 1, 0.70F, -1, "@show_only:allef_impact", state.key + ":imp:" + seq);
        expandingRings(level, center, DUST_BARRIER_RING, 1, 7, 0);
        emit(level, ParticleTypes.FLAME, center.add(0.0D, 1.0D, 0.0D), 16, 0.85D, 0.45D, 0.85D, 0.05D);
        impact(level, player, center, 5.5D, 2.5D, ActiveSkillDamage.melee(player, 0.50D), 0.55D, 0.15D, 8);
        shake(level, center, 16.0D, 0.82F, 0.16F);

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
                    Vec3 head = oc.target.position().add(Math.cos(angle) * 0.52D, 2.3D, Math.sin(angle) * 0.52D);
                    Vec3 opp = oc.target.position().add(-Math.cos(angle) * 0.52D, 2.3D, -Math.sin(angle) * 0.52D);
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
