package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import yesman.epicfight.api.utils.LevelUtil;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.registry.entries.EpicFightSounds;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pure single-theme, pack-grade 3D .bbmodel VFX and combat mechanics for all 11 kept
 * Core Epic Fight active skills (ZERO cross-pack VFX mixing!):
 * - Gale Runner (awakened_archer): step, roll, phantom_ascent
 * - Radiant Vanguard (awakened_cleric): sword_dash
 * - Earthshaker (awakened_mage earth): demolition_leap
 * - Bloodmoon Blade (bloodmoon_vampire): battojutsu, blade_rush, the_guillotine
 * - Frost Sovereign (awakened_mage frost): grasping_spire, tsunami
 * - Stormbringer (awakened_mage thunder): wrathful_lighting
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class CoreSkillVfxManager {
    private static final String ARCHER = "bbmodels/awakened_archer/";
    private static final String CLERIC = "bbmodels/awakened_cleric/";
    private static final String MAGE = "bbmodels/awakened_mage/";
    private static final String VAMPIRE = "bbmodels/bloodmoon_vampire/";

    private static final class ScheduledTask {
        int ticksLeft;
        final Runnable action;

        ScheduledTask(int ticksLeft, Runnable action) {
            this.ticksLeft = ticksLeft;
            this.action = action;
        }
    }

    private static final class GroundSlamTracker {
        final ServerPlayer player;
        final ServerLevel level;
        final float yaw;
        int age = 0;

        GroundSlamTracker(ServerPlayer player, ServerLevel level, float yaw) {
            this.player = player;
            this.level = level;
            this.yaw = yaw;
        }
    }

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<GroundSlamTracker> SLAM_TRACKERS = new ArrayList<>();

    private CoreSkillVfxManager() {}

    private static void schedule(int ticks, Runnable action) {
        TASKS.add(new ScheduledTask(Math.max(1, ticks), action));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!TASKS.isEmpty()) {
            List<Runnable> ready = null;
            Iterator<ScheduledTask> it = TASKS.iterator();
            while (it.hasNext()) {
                ScheduledTask t = it.next();
                t.ticksLeft--;
                if (t.ticksLeft <= 0) {
                    if (ready == null) ready = new ArrayList<>();
                    ready.add(t.action);
                    it.remove();
                }
            }
            if (ready != null) {
                for (Runnable r : ready) {
                    r.run();
                }
            }
        }

        if (!SLAM_TRACKERS.isEmpty()) {
            Iterator<GroundSlamTracker> it = SLAM_TRACKERS.iterator();
            while (it.hasNext()) {
                GroundSlamTracker tr = it.next();
                tr.age++;
                tr.player.fallDistance = 0.0F;
                if (!tr.player.isAlive() || tr.player.level() != tr.level) {
                    it.remove();
                    continue;
                }
                if ((tr.age >= 7 && tr.player.onGround()) || tr.age >= 34) {
                    it.remove();
                    triggerDemolitionImpact(tr.player, tr.level, tr.yaw);
                }
            }
        }
    }

    private static void broadcast(ServerLevel level, Vec3 pos, SPPlayBbModelVfx pkt) {
        for (ServerPlayer sp : level.players()) {
            if (sp.distanceToSqr(pos) <= 96.0D * 96.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, sp);
            }
        }
    }

    private static void playSingle(ServerLevel level, String path, String anim, Vec3 pos, double yOffset,
                                   float yaw, float scale, float durationSec, float speed, int followId) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                path, anim, pos.x, pos.y, pos.z, yOffset, yaw, scale, durationSec, speed, followId,
                0, 1, "", -1.0F, true, "", 0.0F, 0.0F, 0.0F, 1.0F
        ));
    }

    private static void playFlipbook(ServerLevel level, String prefix, int frames, String anim, Vec3 pos, double yOffset,
                                     float yaw, float scale, float durationSec, float speed, int ticksPerFrame, int followId) {
        broadcast(level, pos, new SPPlayBbModelVfx(
                prefix, anim, pos.x, pos.y, pos.z, yOffset, yaw, scale, durationSec, speed, followId,
                frames, ticksPerFrame, "", -1.0F, true, "", 0.0F, 0.0F, 0.0F, 1.0F
        ));
    }

    private static Vec3 horizontalForward(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        return new Vec3(-Math.sin(rad), 0.0D, Math.cos(rad)).normalize();
    }

    private static Vec3 horizontalRight(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        return new Vec3(-Math.cos(rad), 0.0D, -Math.sin(rad)).normalize();
    }

    private static void launchPlayer(ServerPlayer player, Vec3 vel) {
        player.fallDistance = 0.0F;
        player.setDeltaMovement(vel);
        player.hurtMarked = true;
    }

    private static List<LivingEntity> findNearestEnemies(ServerLevel level, ServerPlayer caster, double radius, int maxCount) {
        AABB box = caster.getBoundingBox().inflate(radius, 6.0D, radius);
        List<LivingEntity> list = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !e.isSpectator() && e.distanceToSqr(caster) <= radius * radius);
        list.sort(Comparator.comparingDouble(e -> e.distanceToSqr(caster)));
        return list.size() > maxCount ? list.subList(0, maxCount) : list;
    }

    // ==================== 1. COMMON ====================

    /** Step — Gale Runner theme (awakened_archer wind). */
    public static void castStep(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        player.invulnerableTime = Math.max(player.invulnerableTime, 7);
        playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "side_roll", floor, 0.05D, yaw, 0.78F, 0.48F, 1.0F, 1, player.getId());
    }

    /** Roll — Gale Runner theme (awakened_archer smoke tumble). */
    public static void castRoll(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        player.invulnerableTime = Math.max(player.invulnerableTime, 9);
        playFlipbook(level, ARCHER + "evasive_shot", 8, "back_roll", floor.add(0.0D, 0.90D, 0.0D), 0.0D, yaw, 0.70F, 0.52F, 1.0F, 1, -1);
    }

    /** Lunge Slash (sword_dash) — PURE Radiant Vanguard theme (awakened_cleric golden slashes). */
    public static void castSwordDash(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        launchPlayer(player, new Vec3(fwd.x * 0.65D, 0.10D, fwd.z * 0.65D));
        playFlipbook(level, CLERIC + "sacred_combo_vfx", 8, "swing_right", SkillGrounding.playerFloor(level, player), 0.05D, yaw, 0.92F, 0.55F, 1.15F, 1, player.getId());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95F, 1.15F);

        schedule(4, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 hitPos = player.position().add(fwd.scale(2.3D));
            Vec3 floor = SkillGrounding.floor(level, hitPos);
            playFlipbook(level, CLERIC + "sacred_combo_vfx", 8, "holy_wave", floor.add(0.0D, 0.15D, 0.0D), 0.0D, yaw, 0.85F, 0.65F, 1.1F, 1, -1);
            level.playSound(null, hitPos.x, hitPos.y, hitPos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.35F);

            AABB box = new AABB(hitPos.x - 2.6D, hitPos.y - 1.2D, hitPos.z - 2.6D, hitPos.x + 2.6D, hitPos.y + 2.4D, hitPos.z + 2.6D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.hybrid(player, 1.05D, 0.35D));
                Vec3 push = e.position().subtract(player.position()).normalize();
                e.push(push.x * 0.32D, 0.14D, push.z * 0.32D);
                e.hurtMarked = true;
            }
        });
    }

    // ==================== 2. RARE ====================

    /** Phantom Ascent — PURE Gale Runner theme (awakened_archer jump wind ring) + REAL high double-jump! */
    public static void castPhantomAscent(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        Vec3 cur = player.getDeltaMovement();
        Vec3 impulse = new Vec3(cur.x + fwd.x * 0.38D, 0.72D + player.getJumpBoostPower(), cur.z + fwd.z * 0.38D);
        // Apply immediately AND 1 tick later so Epic Fight's action-animation start cannot swallow the jump impulse!
        launchPlayer(player, impulse);
        schedule(1, () -> {
            if (player.isAlive() && player.level() == level) {
                launchPlayer(player, impulse);
            }
        });
        playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "jump", floor, 0.05D, yaw, 0.96F, 0.55F, 1.0F, 1, -1);
        schedule(4, () -> {
            if (player.isAlive() && player.level() == level) {
                playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "side_roll", player.position(), 0.05D, yaw, 0.78F, 0.45F, 1.0F, 1, player.getId());
            }
        });
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.7F, 1.45F);
    }

    /** Demolition Leap — PURE Earthshaker theme (awakened_mage earth) + REAL rocket jump & ground-detected slam! */
    public static void castDemolitionLeap(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 takeoff = SkillGrounding.playerFloor(level, player);

        // Takeoff fracture + rubbles + ROCKET_JUMP sound (authentic DemolitionLeapSkill feel!)
        LevelUtil.circleSlamFracture(null, level, takeoff.subtract(0, 1, 0), 2.2D, true, false, false);
        playSingle(level, MAGE + "vfx_rubbles.bbmodel", "skill", takeoff, 0.0D, level.random.nextFloat() * 360.0F, 0.85F, 1.6F, 1.0F, -1);
        level.playSound(null, takeoff.x, takeoff.y, takeoff.z, EpicFightSounds.ROCKET_JUMP.get(), SoundSource.PLAYERS, 1.0F, 1.0F);

        Vec3 launch = new Vec3(fwd.x * 0.72D, 0.86D + player.getJumpBoostPower(), fwd.z * 0.72D);
        launchPlayer(player, launch);
        schedule(1, () -> {
            if (player.isAlive() && player.level() == level) {
                launchPlayer(player, launch);
            }
        });

        // Track actual ground landing so slam triggers RIGHT when boots hit the floor!
        SLAM_TRACKERS.removeIf(t -> t.player.getUUID().equals(player.getUUID()));
        SLAM_TRACKERS.add(new GroundSlamTracker(player, level, yaw));
    }

    private static void triggerDemolitionImpact(ServerPlayer player, ServerLevel level, float yaw) {
        player.fallDistance = 0.0F;
        Vec3 impact = SkillGrounding.playerFloor(level, player);
        LevelUtil.circleSlamFracture(null, level, impact.subtract(0, 1, 0), 3.6D, true, false, false);
        playSingle(level, MAGE + "vfx_earthquake_rupture_1.bbmodel", "skill2", impact, 0.03D, yaw, 1.18F, 2.4F, 1.0F, -1);
        playSingle(level, MAGE + "vfx_rubbles.bbmodel", "skill", impact, 0.0D, level.random.nextFloat() * 360.0F, 1.18F, 2.2F, 1.0F, -1);
        level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.05F, 0.75F);

        AABB area = new AABB(impact.x - 4.0D, impact.y - 1.5D, impact.z - 4.0D, impact.x + 4.0D, impact.y + 2.8D, impact.z + 4.0D);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, t -> t != player && t.isAlive())) {
            e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.45D));
            Vec3 push = e.position().subtract(impact.x, impact.y, impact.z).normalize();
            e.push(push.x * 0.50D, 0.45D, push.z * 0.50D);
            e.hurtMarked = true;
            SkillCrowdControl.applyStun(e, StunType.SHORT, 18);
        }
    }

    // ==================== 3. EPIC ====================

    /** Battojutsu — PURE Bloodmoon Blade theme (crimson flash-draw + delayed crimson echoes). */
    public static void castBattojutsu(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 start = player.position();
        playSingle(level, VAMPIRE + "vfx_bloodmoon_dash.bbmodel", "skill", start, 0.2D, yaw, 1.05F, 0.55F, 1.2F, player.getId());
        level.playSound(null, start.x, start.y, start.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.95F, 1.45F);

        schedule(4, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 mid = player.position().add(fwd.scale(3.4D));
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, "left-right-horiz", mid.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, 1.32F, 0.75F, 1.05F, 1, -1);
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, "bigslash1", mid.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, 1.15F, 0.70F, 1.15F, 1, -1);
            level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.20F);

            Set<UUID> hitIds = new HashSet<>();
            for (double d = 0.8D; d <= 7.0D; d += 1.4D) {
                Vec3 pt = player.position().add(fwd.scale(d));
                AABB box = new AABB(pt.x - 1.9D, pt.y - 1.0D, pt.z - 1.9D, pt.x + 1.9D, pt.y + 2.5D, pt.z + 1.9D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    if (hitIds.add(e.getUUID())) {
                        e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.85D));
                    }
                }
            }

            if (!hitIds.isEmpty()) {
                schedule(7, () -> {
                    if (!player.isAlive() || player.level() != level) return;
                    for (UUID id : hitIds) {
                        if (level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
                            playFlipbook(level, VAMPIRE + "vfx_blood_impact", 7, "skill", target.position().add(0.0D, 1.0D, 0.0D), 0.0D, yaw, 0.95F, 0.65F, 1.1F, 1, -1);
                            target.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 0.65D));
                        }
                    }
                    level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.75F, 1.65F);
                });
            }
        });
    }

    /** Grasping Spire — PURE Frost Sovereign theme (awakened_mage frost pull + triple ice lance). */
    public static void castGraspingSpire(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 baseFloor = SkillGrounding.playerFloor(level, player);
        playSingle(level, MAGE + "hailpiercer_inhale_breath.bbmodel", "animation", baseFloor, 0.05D, yaw, 1.08F, 1.35F, 1.0F, -1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.1F, 0.65F);

        // Stage 1: pull enemies up to 8 blocks ahead inward toward caster
        Set<UUID> pulled = new HashSet<>();
        for (double d = 1.5D; d <= 8.0D; d += 1.5D) {
            Vec3 pt = player.position().add(fwd.scale(d));
            AABB box = new AABB(pt.x - 2.6D, pt.y - 1.2D, pt.z - 2.6D, pt.x + 2.6D, pt.y + 2.6D, pt.z + 2.6D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                if (pulled.add(e.getUUID())) {
                    e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 0.70D));
                    Vec3 toPlayer = player.position().add(fwd.scale(1.8D)).subtract(e.position());
                    e.setDeltaMovement(toPlayer.x * 0.45D, 0.20D, toPlayer.z * 0.45D);
                    e.hurtMarked = true;
                }
            }
        }

        // Stage 2: triple erupting hailpiercer frost lances!
        schedule(10, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 floor = SkillGrounding.playerFloor(level, player);
            playSingle(level, MAGE + "hailpiercer.bbmodel", "ice_spike_o", floor, 0.05D, yaw, 1.08F, 2.2F, 1.0F, -1);
            schedule(2, () -> playSingle(level, MAGE + "hailpiercer.bbmodel", "ice_spike", floor.add(fwd.scale(2.8D)), 0.05D, yaw, 1.08F, 2.2F, 1.0F, -1));
            schedule(4, () -> playSingle(level, MAGE + "hailpiercer.bbmodel", "ice_spike2", floor.add(fwd.scale(5.4D)), 0.05D, yaw, 1.12F, 2.2F, 1.0F, -1));
            level.playSound(null, floor.x, floor.y, floor.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.05F, 0.75F);

            Set<UUID> hit = new HashSet<>();
            for (double d = 1.2D; d <= 8.5D; d += 1.6D) {
                Vec3 pt = floor.add(fwd.scale(d));
                AABB box = new AABB(pt.x - 2.3D, pt.y - 1.2D, pt.z - 2.3D, pt.x + 2.3D, pt.y + 2.8D, pt.z + 2.3D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    if (hit.add(e.getUUID())) {
                        e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.hybrid(player, 1.10D, 0.75D));
                        SkillCrowdControl.applyFreeze(e, 20);
                    }
                }
            }
        });
    }

    /** Blade Rush — PURE Bloodmoon Blade theme (3-stage crimson dashing slash flurry + impacts). */
    public static void castBladeRush(ServerPlayer player, ServerLevel level) {
        String[] slashAnims = { "left-right-diag", "right-left-diag", "bigslash2" };
        double[] ratios = { 0.80D, 0.80D, 1.35D };
        int[] delays = { 0, 8, 16 };

        for (int i = 0; i < 3; i++) {
            final int stage = i;
            Runnable step = () -> {
                if (!player.isAlive() || player.level() != level) return;
                float yaw = player.getYRot();
                Vec3 fwd = horizontalForward(yaw);
                launchPlayer(player, new Vec3(fwd.x * (stage == 2 ? 0.58D : 0.82D), 0.08D, fwd.z * (stage == 2 ? 0.58D : 0.82D)));
                player.invulnerableTime = Math.max(player.invulnerableTime, 6);

                Vec3 p = player.position().add(fwd.scale(2.0D));
                playSingle(level, VAMPIRE + "vfx_bloodmoon_dash.bbmodel", "skill", player.position(), 0.2D, yaw, 0.92F, 0.50F, 1.15F, player.getId());
                playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, slashAnims[stage], p.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, stage == 2 ? 1.38F : 1.12F, 0.65F, 1.15F, 1, -1);
                level.playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95F, 0.95F + stage * 0.15F);

                AABB box = new AABB(p.x - 2.8D, p.y - 1.2D, p.z - 2.8D, p.x + 2.8D, p.y + 2.6D, p.z + 2.8D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, ratios[stage]));
                    playFlipbook(level, VAMPIRE + "vfx_blood_impact", 7, "skill", e.position().add(0.0D, 1.0D, 0.0D), 0.0D, yaw, 0.85F, 0.55F, 1.15F, 1, -1);
                }
            };
            if (delays[i] == 0) {
                step.run();
            } else {
                schedule(delays[i], step);
            }
        }
    }

    // ==================== 4. LEGENDARY ====================

    /** The Guillotine — PURE Bloodmoon Execution theme (transform aura + vertical chop + rupture + giant spike). */
    public static void castTheGuillotine(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        playSingle(level, VAMPIRE + "vfx_blood_transform.bbmodel", "transform", SkillGrounding.playerFloor(level, player), 0.0D, yaw, 1.0F, 1.1F, 1.1F, player.getId());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.65F, 0.60F);

        schedule(8, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 impact = SkillGrounding.floor(level, player.position().add(fwd.scale(2.8D)));
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, "up-down-vert", impact.add(0.0D, 1.35D, 0.0D), 0.0D, yaw, 1.48F, 0.80F, 1.05F, 1, -1);
            playFlipbook(level, VAMPIRE + "vfx_blood_rupture", 5, "skill", impact, 0.0D, yaw, 1.25F, 2.96F, 1.0F, 12, -1);
            playSingle(level, VAMPIRE + "vfx_blood_spike_b.bbmodel", "skill", impact, 0.0D, yaw, 1.25F, 1.8F, 1.0F, -1);
            level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.15F, 0.62F);

            AABB area = new AABB(impact.x - 3.6D, impact.y - 1.5D, impact.z - 3.6D, impact.x + 3.6D, impact.y + 3.2D, impact.z + 3.6D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, t -> t != player && t.isAlive())) {
                double ratio = (e.getHealth() / Math.max(1.0F, e.getMaxHealth()) < 0.35F) ? 2.65D * 1.35D : 2.65D;
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, ratio));
                SkillCrowdControl.applyStun(e, StunType.LONG, 30);
            }
        });
    }

    /** Tsunami — PURE Glacial Frost Wall theme (awakened_mage frost: wide 3-lane rolling ice wave across 12 blocks!). */
    public static void castTsunami(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 right = horizontalRight(yaw);
        Vec3 origin = SkillGrounding.playerFloor(level, player);
        double bonus = player.isInWaterOrRain() ? 1.30D : 1.0D;

        playSingle(level, MAGE + "hailpiercer_inhale_breath.bbmodel", "animation", origin, 0.08D, yaw, 1.35F, 1.6F, 0.95F, -1);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.2F, 0.68F);

        Set<UUID> hitIds = new HashSet<>();
        String[] iceAnims = { "ice_spike_o", "ice_spike", "ice_spike2" };

        for (int step = 0; step < 5; step++) {
            final int s = step;
            Runnable wave = () -> {
                if (!player.isAlive() || player.level() != level) return;
                double dist = 2.0D + s * 2.2D;
                Vec3 rowCenter = SkillGrounding.floor(level, origin.add(fwd.scale(dist)));
                float scaleWave = 0.95F + s * 0.08F;

                // Wide 3-lane rolling glacial crest!
                for (int lane = -1; lane <= 1; lane++) {
                    Vec3 lanePos = SkillGrounding.floor(level, rowCenter.add(right.scale(lane * 2.05D)));
                    playSingle(level, MAGE + "glacial_spike.bbmodel", "animation", lanePos, 0.0D, yaw, scaleWave * 1.15F, 1.25F, 1.05F, -1);
                    if (lane == 0 || s % 2 == 1) {
                        playSingle(level, MAGE + "hailpiercer.bbmodel", iceAnims[(s + Math.abs(lane)) % 3], lanePos, 0.05D, yaw, scaleWave, 2.0F, 1.05F, -1);
                    }
                }
                level.playSound(null, rowCenter.x, rowCenter.y, rowCenter.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.75F, 0.85F + s * 0.08F);

                AABB box = new AABB(rowCenter.x - 4.0D, rowCenter.y - 1.2D, rowCenter.z - 4.0D, rowCenter.x + 4.0D, rowCenter.y + 3.2D, rowCenter.z + 4.0D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    if (hitIds.add(e.getUUID())) {
                        float dmg = ActiveSkillDamage.hybrid(player, 1.15D * bonus, 1.05D * bonus);
                        e.hurt(player.damageSources().playerAttack(player), dmg);
                        e.push(fwd.x * 1.20D, 0.38D, fwd.z * 1.20D);
                        e.hurtMarked = true;
                        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1));
                    }
                }
            };
            if (step == 0) {
                wave.run();
            } else {
                schedule(step * 3, wave);
            }
        }
    }

    /** Wrathful Lightning — PURE Stormbringer theme (awakened_mage thunder): drops triple-layer bolts straight onto the 3 nearest enemies! */
    public static void castWrathfulLightning(ServerPlayer player, ServerLevel level) {
        float baseYaw = player.getYRot();
        Vec3 fwd = horizontalForward(baseYaw);
        List<LivingEntity> targets = findNearestEnemies(level, player, 14.0D, 3);

        // Build exact 3 strike spots: real nearest enemy heads first, fallback ahead if fewer than 3 enemies exist
        List<Vec3> spots = new ArrayList<>(3);
        for (LivingEntity t : targets) {
            spots.add(SkillGrounding.floor(level, t.position()));
        }
        int fallbackIdx = 0;
        while (spots.size() < 3) {
            double ang = Math.toRadians(baseYaw + (fallbackIdx - 1) * 32.0D);
            Vec3 dir = new Vec3(-Math.sin(ang), 0.0D, Math.cos(ang));
            spots.add(SkillGrounding.floor(level, player.position().add(dir.scale(4.5D + fallbackIdx * 1.2D))));
            fallbackIdx++;
        }

        playFlipbook(level, MAGE + "thunder_teleport", 10, "animation", player.position(), 0.0D, baseYaw, 1.15F, 0.85F, 1.0F, 1, player.getId());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.15F, 1.0F);

        for (int i = 0; i < spots.size(); i++) {
            final Vec3 boltPos = spots.get(i);
            final LivingEntity primary = i < targets.size() ? targets.get(i) : null;
            final float boltYaw = baseYaw + i * 45.0F;
            int delay = i * 4;

            Runnable strike = () -> {
                if (!player.isAlive() || player.level() != level) return;
                // Track moving target position at moment of bolt drop!
                Vec3 livePos = (primary != null && primary.isAlive()) ? SkillGrounding.floor(level, primary.position()) : boltPos;

                // Full triple-layered Awakened Mage thunder strike + explosion + crater + rubbles!
                playFlipbook(level, MAGE + "thunder_strike", 8, "animation2", livePos, 0.0D, boltYaw, 1.38F, 1.05F, 1.0F, 1, -1);
                playFlipbook(level, MAGE + "thunder_strike", 8, "animation4", livePos, 0.0D, boltYaw + 45.0F, 1.28F, 1.0F, 1.0F, 1, -1);
                playFlipbook(level, MAGE + "thunder_strike", 8, "animation3", livePos, 0.0D, boltYaw + 90.0F, 1.22F, 0.95F, 1.0F, 1, -1);
                playFlipbook(level, MAGE + "thunder_explosion", 10, "animation", livePos.add(0.0D, 0.45D, 0.0D), 0.0D, boltYaw, 1.25F, 1.05F, 1.0F, 2, -1);
                playSingle(level, MAGE + "vfx_earthquake_rupture_1.bbmodel", "skill2", livePos, 0.03D, boltYaw, 1.08F, 2.2F, 1.0F, -1);
                playSingle(level, MAGE + "vfx_rubbles.bbmodel", "skill", livePos, 0.0D, level.random.nextFloat() * 360.0F, 1.02F, 2.0F, 1.0F, -1);
                level.playSound(null, livePos.x, livePos.y, livePos.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0F, 0.95F);

                AABB hitBox = new AABB(livePos.x - 2.6D, livePos.y - 1.5D, livePos.z - 2.6D, livePos.x + 2.6D, livePos.y + 3.5D, livePos.z + 2.6D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, hitBox, t -> t != player && t.isAlive())) {
                    e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.hybrid(player, 1.10D, 1.65D));
                    SkillCrowdControl.applyStun(e, StunType.LONG, 30);
                }
            };
            if (delay == 0) {
                strike.run();
            } else {
                schedule(delay, strike);
            }
        }
    }
}
