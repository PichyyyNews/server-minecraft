package yesman.epicfight.world.activeskill;

import net.minecraft.core.particles.ParticleTypes;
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
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.registry.entries.EpicFightSounds;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure single-theme 3D VFX and combat mechanics for all 11 kept Core Epic Fight skills.
 * - step / roll: clean dodge with i-frames (no 3D VFX)
 * - sword_dash (Lunge Slash): fiery dash-in then fireball explosion
 * - phantom_ascent: real double-jump with centered floor wind ring
 * - demolition_leap: rocket leap + falling slam pose + ground-detected earthquake
 * - battojutsu: waits for swing start (14t) before firing crimson slash & delayed echoes
 * - grasping_spire (Rising Rush): advancing 4-wave fiery Martial Artist uppercut barrage
 * - blade_rush: 3-stage crimson dashing slash flurry
 * - the_guillotine: crimson overhead execute cleave with Long Stun
 * - tsunami (Glacial Domain): 20-block cryo-prison frost floor with snow, Slow/DoT, and 10s deep Freeze
 * - wrathful_lighting: clean thunder_strike pillars on up to 3 distinct nearest enemies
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
        boolean playedFallAnim = false;

        GroundSlamTracker(ServerPlayer player, ServerLevel level, float yaw) {
            this.player = player;
            this.level = level;
            this.yaw = yaw;
        }
    }

    private static final class GlacialDomain {
        final ServerPlayer owner;
        final ServerLevel level;
        final Vec3 center;
        final double radius = 10.0D; // 20-block diameter
        int ticksLeft = 280;         // 14 seconds total
        int age = 0;
        final Map<UUID, Integer> exposureTicks = new HashMap<>();
        final Set<UUID> frozenOnce = new HashSet<>();

        GlacialDomain(ServerPlayer owner, ServerLevel level, Vec3 center) {
            this.owner = owner;
            this.level = level;
            this.center = center;
        }
    }

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<GroundSlamTracker> SLAM_TRACKERS = new ArrayList<>();
    private static final List<GlacialDomain> DOMAINS = new ArrayList<>();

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
                // Phase 2: falling dive pose right as the player tips downward!
                if (!tr.playedFallAnim && tr.age >= 4 && tr.player.getDeltaMovement().y < -0.05D) {
                    tr.playedFallAnim = true;
                    ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(tr.player, ServerPlayerPatch.class);
                    if (patch != null) {
                        patch.playAnimationSynchronized(Animations.GREATSWORD_AIR_SLASH, 0.0F);
                    }
                }
                if ((tr.age >= 7 && tr.player.onGround()) || tr.age >= 34) {
                    it.remove();
                    // Phase 3: crisp heavy landing impact pose!
                    ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(tr.player, ServerPlayerPatch.class);
                    if (patch != null) {
                        patch.playAnimationSynchronized(Animations.METEOR_SLAM, 0.0F);
                    }
                    triggerDemolitionImpact(tr.player, tr.level, tr.yaw);
                }
            }
        }

        if (!DOMAINS.isEmpty()) {
            Iterator<GlacialDomain> it = DOMAINS.iterator();
            while (it.hasNext()) {
                GlacialDomain dom = it.next();
                dom.ticksLeft--;
                dom.age++;
                if (dom.ticksLeft <= 0 || !dom.owner.isAlive() || dom.owner.level() != dom.level) {
                    it.remove();
                    continue;
                }
                // Dense blizzard snow + low rolling frost mist across the entire 20-block arena
                if (dom.age % 2 == 0) {
                    for (int i = 0; i < 16; i++) {
                        double ang = dom.level.random.nextDouble() * Math.PI * 2.0D;
                        double dist = Math.sqrt(dom.level.random.nextDouble()) * dom.radius;
                        double px = dom.center.x + Math.cos(ang) * dist;
                        double pz = dom.center.z + Math.sin(ang) * dist;
                        double py = dom.center.y + 1.2D + dom.level.random.nextDouble() * 5.0D;
                        dom.level.sendParticles(ParticleTypes.SNOWFLAKE, px, py, pz, 1, 0.14D, -0.09D, 0.14D, 0.02D);
                    }
                    for (int i = 0; i < 4; i++) {
                        double ang = dom.level.random.nextDouble() * Math.PI * 2.0D;
                        double dist = Math.sqrt(dom.level.random.nextDouble()) * dom.radius;
                        double px = dom.center.x + Math.cos(ang) * dist;
                        double pz = dom.center.z + Math.sin(ang) * dist;
                        dom.level.sendParticles(ParticleTypes.CLOUD, px, dom.center.y + 0.18D, pz, 1, 0.35D, 0.04D, 0.35D, 0.005D);
                    }
                }
                // Swirling frost mist burst every 3 seconds
                if (dom.age % 60 == 0) {
                    float spinYaw = (dom.age * 3.0F) % 360.0F;
                    playSingle(dom.level, MAGE + "hailpiercer_inhale_breath.bbmodel", "animation", dom.center, 0.06D, spinYaw, 1.35F, 1.4F, 0.9F, -1);
                }
                // Every 1s (20 ticks): slow & frost-damage every entity inside EXCEPT owner; freeze after 10s (200 ticks)
                if (dom.age % 20 == 0) {
                    AABB box = new AABB(
                            dom.center.x - dom.radius, dom.center.y - 2.0D, dom.center.z - dom.radius,
                            dom.center.x + dom.radius, dom.center.y + 5.0D, dom.center.z + dom.radius
                    );
                    Set<UUID> presentNow = new HashSet<>();
                    for (LivingEntity e : dom.level.getEntitiesOfClass(LivingEntity.class, box, t -> t != dom.owner && t.isAlive())) {
                        double dx = e.getX() - dom.center.x;
                        double dz = e.getZ() - dom.center.z;
                        if (dx * dx + dz * dz > dom.radius * dom.radius) continue;
                        presentNow.add(e.getUUID());

                        e.hurt(dom.owner.damageSources().magic(), ActiveSkillDamage.spell(dom.owner, 0.45D));
                        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1));
                        e.setTicksFrozen(Math.max(e.getTicksFrozen(), 60));

                        int total = dom.exposureTicks.getOrDefault(e.getUUID(), 0) + 20;
                        dom.exposureTicks.put(e.getUUID(), total);
                        if (total >= 200 && dom.frozenOnce.add(e.getUUID())) {
                            // Exposed for 10+ seconds -> solid crystal freeze (3s)!
                            SkillCrowdControl.applyFreeze(e, 60);
                            playSingle(dom.level, MAGE + "cryo_prison_cage.bbmodel", "crystal_the_enemy", e.position(), 0.0D, 0.0F, 1.0F, 3.2F, 1.0F, -1);
                            dom.level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 0.72F);
                        }
                    }
                    dom.exposureTicks.keySet().retainAll(presentNow);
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

    /** Step — clean directional dodge with brief i-frame (0.35s), no 3D VFX. */
    public static void castStep(ServerPlayer player, ServerLevel level) {
        player.invulnerableTime = Math.max(player.invulnerableTime, 7);
    }

    /** Roll — clean tumble dodge with extended i-frame (0.45s), no 3D VFX. */
    public static void castRoll(ServerPlayer player, ServerLevel level) {
        player.invulnerableTime = Math.max(player.invulnerableTime, 9);
    }

    /** Lunge Slash (sword_dash) — Dash forward cleanly, THEN detonate in a fiery explosion! */
    public static void castSwordDash(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        launchPlayer(player, new Vec3(fwd.x * 0.78D, 0.10D, fwd.z * 0.78D));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 1.1F);

        // Detonate into fire AFTER dash finishes (~6 ticks)
        schedule(6, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 hitPos = SkillGrounding.floor(level, player.position().add(fwd.scale(1.8D)));
            playFlipbook(level, MAGE + "fireball_explosion", 8, "animation", hitPos.add(0.0D, 0.55D, 0.0D), 0.0D, yaw, 0.92F, 0.75F, 1.0F, 1, -1);
            playFlipbook(level, MAGE + "fireball_explosion", 8, "animation2", hitPos.add(0.0D, 0.55D, 0.0D), 0.0D, yaw + 45.0F, 0.85F, 0.75F, 1.0F, 1, -1);
            level.playSound(null, hitPos.x, hitPos.y, hitPos.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9F, 1.05F);

            AABB box = new AABB(hitPos.x - 2.8D, hitPos.y - 1.2D, hitPos.z - 2.8D, hitPos.x + 2.8D, hitPos.y + 2.6D, hitPos.z + 2.8D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.hybrid(player, 1.05D, 0.55D));
                e.igniteForSeconds(3.0F);
                Vec3 push = e.position().subtract(player.position()).normalize();
                e.push(push.x * 0.35D, 0.18D, push.z * 0.35D);
                e.hurtMarked = true;
            }
        });
    }

    // ==================== 2. RARE ====================

    /** Phantom Ascent — real high double-jump with single floor-centered wind ring (aligned flat, no crooked air trail!). */
    public static void castPhantomAscent(ServerPlayer player, ServerLevel level) {
        Vec3 fwd = horizontalForward(player.getYRot());
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        Vec3 cur = player.getDeltaMovement();
        Vec3 impulse = new Vec3(cur.x + fwd.x * 0.38D, 0.74D + player.getJumpBoostPower(), cur.z + fwd.z * 0.38D);
        launchPlayer(player, impulse);
        schedule(1, () -> {
            if (player.isAlive() && player.level() == level) {
                launchPlayer(player, impulse);
            }
        });
        // Neutral yaw = 0 keeps the circular radial jump ring perfectly level beneath feet
        playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "jump", floor, 0.05D, 0.0F, 0.95F, 0.50F, 1.0F, 1, -1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.7F, 1.45F);
    }

    /** Demolition Leap — rocket leap + mid-air falling slam pose + ground-detected earthquake impact! */
    public static void castDemolitionLeap(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 takeoff = SkillGrounding.playerFloor(level, player);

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

    /** Battojutsu — waits until exact sword-draw frame (14t, matching battojutsu.json start_time=0.7166s) THEN fires crimson slash VFX! */
    public static void castBattojutsu(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);

        schedule(14, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 start = player.position();
            Vec3 mid = start.add(fwd.scale(3.4D));
            playSingle(level, VAMPIRE + "vfx_bloodmoon_dash.bbmodel", "skill", start, 0.2D, yaw, 1.05F, 0.55F, 1.2F, player.getId());
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, "left-right-horiz", mid.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, 1.32F, 0.75F, 1.05F, 1, -1);
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, "bigslash1", mid.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, 1.15F, 0.70F, 1.15F, 1, -1);
            level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.20F);

            Set<UUID> hitIds = new HashSet<>();
            for (double d = 0.8D; d <= 7.0D; d += 1.4D) {
                Vec3 pt = start.add(fwd.scale(d));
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

    /** Rising Rush (formerly grasping_spire) — rapid advancing 4-wave fiery Martial Artist uppercut barrage straight ahead! */
    public static void castGraspingSpire(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 origin = player.position();
        launchPlayer(player, new Vec3(fwd.x * 0.45D, 0.12D, fwd.z * 0.45D));

        for (int i = 0; i < 4; i++) {
            final int wave = i;
            Runnable burst = () -> {
                if (!player.isAlive() || player.level() != level) return;
                Vec3 pos = SkillGrounding.floor(level, origin.add(fwd.scale(2.0D + wave * 2.1D)));
                MartialArtistVfxManager.spawnUppercutBurst(level, player, pos, yaw, wave == 3 ? 1.15D : 0.72D);
            };
            if (wave == 0) {
                burst.run();
            } else {
                schedule(wave * 4, burst);
            }
        }
    }

    /** Vanguard Charge (formerly blade_rush) — Tank shield-dash: golden dome shield + Resistance II + Absorption + knockback/Stun! */
    public static void castBladeRush(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);

        // Tank defensive aura: Resistance II (5s) + Absorption II (+8 HP shield for 5s) + orbiting divine shield dome!
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 1));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
        playSingle(level, CLERIC + "bell_of_absolution_vfx_shield.bbmodel", "divine_shield", player.position(), 0.0D, yaw, 1.05F, 5.0F, 1.0F, player.getId());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.1F, 0.85F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.45F, 1.25F);

        launchPlayer(player, new Vec3(fwd.x * 0.96D, 0.10D, fwd.z * 0.96D));

        Set<UUID> hit = new HashSet<>();
        for (int t = 1; t <= 8; t += 2) {
            final boolean isEnd = (t == 7);
            schedule(t, () -> {
                if (!player.isAlive() || player.level() != level) return;
                Vec3 pos = player.position().add(fwd.scale(1.1D));
                AABB box = new AABB(pos.x - 2.3D, pos.y - 1.0D, pos.z - 2.3D, pos.x + 2.3D, pos.y + 2.5D, pos.z + 2.3D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, en -> en != player && en.isAlive())) {
                    if (hit.add(e.getUUID())) {
                        e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.15D));
                        e.push(fwd.x * 0.85D, 0.30D, fwd.z * 0.85D);
                        e.hurtMarked = true;
                        SkillCrowdControl.applyStun(e, StunType.SHORT, 20);
                    }
                }
                if (isEnd) {
                    Vec3 floor = SkillGrounding.playerFloor(level, player);
                    playFlipbook(level, CLERIC + "sacred_combo_vfx", 8, "holy_ground_smash", floor, 0.05D, yaw, 0.95F, 0.85F, 1.0F, 1, -1);
                    level.playSound(null, floor.x, floor.y, floor.z, SoundEvents.IRON_GOLEM_ATTACK, SoundSource.PLAYERS, 0.9F, 0.85F);
                }
            });
        }
    }

    // ==================== 4. LEGENDARY ====================

    /** The Guillotine — pure Bloodmoon crimson overhead execute cleave (+35% below 35% HP, Long Stun 1.5s). */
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

    /** Glacial Domain (formerly tsunami) — full rework: crisp center sigil + 12 outer glacial ice pillars forming a 20-block Blizzard Arena! */
    public static void castTsunami(ServerPlayer player, ServerLevel level) {
        Vec3 center = SkillGrounding.playerFloor(level, player);
        float baseYaw = player.getYRot();

        // Crisp natural-scale center frost sigil (NOT stretched blurry 5x!) + swirling mist
        playSingle(level, MAGE + "glacial_domain_floor.bbmodel", "domain", center.add(0.0D, 0.04D, 0.0D), 0.0D, baseYaw, 2.0F, 14.0F, 1.0F, -1);
        playSingle(level, MAGE + "hailpiercer_inhale_breath.bbmodel", "animation", center, 0.06D, baseYaw, 1.45F, 1.5F, 0.9F, -1);

        // 12 outer crystalline ice pillars ringing the 10-block radius (20-block diameter arena!)
        for (int i = 0; i < 12; i++) {
            final int idx = i;
            double ang = Math.toRadians(i * 30.0D);
            float faceYaw = (float) Math.toDegrees(-ang) + 90.0F;
            Vec3 pillarPos = SkillGrounding.floor(level, center.add(Math.cos(ang) * 9.8D, 0.0D, Math.sin(ang) * 9.8D));
            int d = 1 + (idx % 4);
            schedule(d, () -> playSingle(level, MAGE + "glacial_spike.bbmodel", "animation", pillarPos, 0.0D, faceYaw, 1.35F, 13.5F, 0.14F, -1));
        }

        // 4 inner cardinal hailpiercer crystal accents (r = 5.2 blocks)
        String[] iceAnims = { "ice_spike_o", "ice_spike", "ice_spike2" };
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            double ang = Math.toRadians(45.0D + i * 90.0D);
            float faceYaw = (float) Math.toDegrees(-ang);
            Vec3 innerPos = SkillGrounding.floor(level, center.add(Math.cos(ang) * 5.2D, 0.0D, Math.sin(ang) * 5.2D));
            schedule(2 + idx, () -> playSingle(level, MAGE + "hailpiercer.bbmodel", iceAnims[idx % 3], innerPos, 0.04D, faceYaw, 0.92F, 13.0F, 0.15F, -1));
        }

        level.playSound(null, center.x, center.y, center.z, SoundEvents.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.2F, 0.58F);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.72F);
        DOMAINS.add(new GlacialDomain(player, level, center));
    }

    /** Wrathful Lightning — clean thunder_strike ONLY on up to 3 DISTINCT nearest enemies (never strikes the same target twice!). */
    public static void castWrathfulLightning(ServerPlayer player, ServerLevel level) {
        float baseYaw = player.getYRot();
        List<LivingEntity> targets = findNearestEnemies(level, player, 14.0D, 3);

        // If zero enemies nearby, drop 1 single preview bolt straight ahead instead of spamming 3 empty spots
        if (targets.isEmpty()) {
            Vec3 fwd = horizontalForward(baseYaw);
            Vec3 spot = SkillGrounding.floor(level, player.position().add(fwd.scale(5.5D)));
            playFlipbook(level, MAGE + "thunder_strike", 8, "animation2", spot, 0.0D, baseYaw, 1.15F, 0.90F, 1.0F, 1, -1);
            level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.05F);
            return;
        }

        // Distinct UUID set so overlapping AoEs never hit the same enemy twice
        Set<UUID> struckIds = new HashSet<>();
        for (int i = 0; i < targets.size(); i++) {
            final LivingEntity target = targets.get(i);
            final float boltYaw = baseYaw + i * 30.0F;
            int delay = i * 4;

            Runnable strike = () -> {
                if (!player.isAlive() || player.level() != level || !target.isAlive()) return;
                if (!struckIds.add(target.getUUID())) return;
                Vec3 livePos = SkillGrounding.floor(level, target.position());

                // Clean thunder_strike pillar only (matching Mage's Thunder Strike!)
                playFlipbook(level, MAGE + "thunder_strike", 8, "animation2", livePos, 0.0D, boltYaw, 1.12F, 0.90F, 1.0F, 1, -1);
                playFlipbook(level, MAGE + "thunder_strike", 8, "animation4", livePos, 0.0D, boltYaw + 45.0F, 1.05F, 0.88F, 1.0F, 1, -1);
                level.playSound(null, livePos.x, livePos.y, livePos.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.95F, 1.0F);

                target.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.hybrid(player, 1.10D, 1.65D));
                SkillCrowdControl.applyStun(target, StunType.LONG, 30);
            };
            if (delay == 0) {
                strike.run();
            } else {
                schedule(delay, strike);
            }
        }
    }
}
