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
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Adds rich 3D .bbmodel VFX and distinct MMORPG combat mechanics to all 11 kept
 * Core Epic Fight active skills (reusing verified models from existing packs).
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

    private static final List<ScheduledTask> TASKS = new ArrayList<>();

    private CoreSkillVfxManager() {}

    private static void schedule(int ticks, Runnable action) {
        TASKS.add(new ScheduledTask(Math.max(1, ticks), action));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (TASKS.isEmpty()) return;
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

    // ==================== 1. COMMON ====================

    /** Step: quick directional dodge with wind trail and brief i-frame (0.35s). */
    public static void castStep(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        player.invulnerableTime = Math.max(player.invulnerableTime, 7);
        playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "side_roll", floor, 0.05D, yaw, 0.72F, 0.45F, 1.0F, 1, player.getId());
    }

    /** Roll: full tumble dodge with ground smoke flipbook and extended i-frame (0.45s). */
    public static void castRoll(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        player.invulnerableTime = Math.max(player.invulnerableTime, 9);
        playFlipbook(level, ARCHER + "evasive_shot", 8, "back_roll", floor.add(0.0D, 0.90D, 0.0D), 0.0D, yaw, 0.65F, 0.50F, 1.0F, 1, -1);
    }

    /** Sword Dash (unified melee lunge): dash forward + horizontal cleave + dust trail. */
    public static void castSwordDash(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "side_roll", floor, 0.05D, yaw, 0.80F, 0.45F, 1.0F, 1, player.getId());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 1.1F);

        schedule(4, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 hitPos = player.position().add(fwd.scale(2.1D));
            Vec3 hitFloor = SkillGrounding.floor(level, hitPos);
            playFlipbook(level, CLERIC + "sacred_combo_vfx", 8, "swing_right", hitFloor.add(0.0D, 0.2D, 0.0D), 0.0D, yaw, 0.82F, 0.55F, 1.2F, 1, -1);
            AABB box = new AABB(hitPos.x - 2.4D, hitPos.y - 1.2D, hitPos.z - 2.4D, hitPos.x + 2.4D, hitPos.y + 2.4D, hitPos.z + 2.4D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.05D));
                Vec3 push = e.position().subtract(player.position()).normalize();
                e.push(push.x * 0.30D, 0.12D, push.z * 0.30D);
                e.hurtMarked = true;
            }
        });
    }

    // ==================== 2. RARE ====================

    /** Phantom Ascent: agile double-jump vault with wind ring beneath feet. */
    public static void castPhantomAscent(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 floor = SkillGrounding.playerFloor(level, player);
        player.fallDistance = 0.0F;
        playFlipbook(level, ARCHER + "quick_dash_vfx", 8, "jump", floor, 0.05D, yaw, 0.88F, 0.50F, 1.0F, 1, -1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.55F, 1.55F);
    }

    /** Demolition Leap: rocket forward and crash down with earthquake rupture, rubbles, knockup & stun. */
    public static void castDemolitionLeap(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        player.fallDistance = 0.0F;
        player.setDeltaMovement(fwd.x * 0.62D, 0.62D, fwd.z * 0.62D);
        player.hurtMarked = true;
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.85F, 0.85F);

        schedule(10, () -> {
            if (!player.isAlive() || player.level() != level) return;
            player.fallDistance = 0.0F;
            Vec3 impact = SkillGrounding.floor(level, player.position().add(fwd.scale(1.4D)));
            playSingle(level, MAGE + "vfx_earthquake_rupture_1.bbmodel", "skill2", impact, 0.03D, yaw, 1.05F, 2.2F, 1.0F, -1);
            playSingle(level, MAGE + "vfx_rubbles.bbmodel", "skill", impact, 0.0D, level.random.nextFloat() * 360.0F, 1.0F, 2.0F, 1.0F, -1);
            level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9F, 0.80F);

            AABB area = new AABB(impact.x - 3.6D, impact.y - 1.5D, impact.z - 3.6D, impact.x + 3.6D, impact.y + 2.6D, impact.z + 3.6D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, t -> t != player && t.isAlive())) {
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.35D));
                Vec3 push = e.position().subtract(impact.x, impact.y, impact.z).normalize();
                e.push(push.x * 0.45D, 0.42D, push.z * 0.45D);
                e.hurtMarked = true;
                SkillCrowdControl.applyStun(e, StunType.SHORT, 16);
            }
        });
    }

    // ==================== 3. EPIC ====================

    /** Battojutsu: flash-draw piercing iaijutsu cut with delayed secondary slash echo. */
    public static void castBattojutsu(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 start = player.position();
        playFlipbook(level, MAGE + "thunder_teleport", 10, "animation", start, 0.0D, yaw, 0.88F, 0.65F, 1.0F, 1, player.getId());
        level.playSound(null, start.x, start.y, start.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.95F, 1.45F);

        schedule(4, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 mid = player.position().add(fwd.scale(3.2D));
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, "left-right-horiz", mid.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, 1.22F, 0.70F, 1.1F, 1, -1);
            level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.25F);

            Set<UUID> hitIds = new HashSet<>();
            for (double d = 0.8D; d <= 6.5D; d += 1.4D) {
                Vec3 pt = player.position().add(fwd.scale(d));
                AABB box = new AABB(pt.x - 1.7D, pt.y - 1.0D, pt.z - 1.7D, pt.x + 1.7D, pt.y + 2.5D, pt.z + 1.7D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    if (hitIds.add(e.getUUID())) {
                        e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.85D));
                    }
                }
            }

            // Delayed razor echo slash
            if (!hitIds.isEmpty()) {
                schedule(7, () -> {
                    if (!player.isAlive() || player.level() != level) return;
                    for (UUID id : hitIds) {
                        if (level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
                            target.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 0.60D));
                        }
                    }
                    level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.65F, 1.75F);
                });
            }
        });
    }

    /** Grasping Spire: Stage 1 pulls enemies ahead inward, Stage 2 delivers piercing thrust + Slow. */
    public static void castGraspingSpire(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 baseFloor = SkillGrounding.playerFloor(level, player);
        playSingle(level, MAGE + "hailpiercer_inhale_breath.bbmodel", "animation", baseFloor, 0.05D, yaw, 1.0F, 1.25F, 1.0F, -1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1.0F, 0.70F);

        // Stage 1: pull cone 7 blocks forward toward player
        Set<UUID> pulled = new HashSet<>();
        for (double d = 1.5D; d <= 7.0D; d += 1.5D) {
            Vec3 pt = player.position().add(fwd.scale(d));
            AABB box = new AABB(pt.x - 2.3D, pt.y - 1.2D, pt.z - 2.3D, pt.x + 2.3D, pt.y + 2.6D, pt.z + 2.3D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                if (pulled.add(e.getUUID())) {
                    e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 0.70D));
                    Vec3 toPlayer = player.position().add(fwd.scale(1.6D)).subtract(e.position());
                    e.setDeltaMovement(toPlayer.x * 0.42D, 0.18D, toPlayer.z * 0.42D);
                    e.hurtMarked = true;
                }
            }
        }

        // Stage 2: deep piercing thrust
        schedule(10, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 tp = player.position().add(fwd.scale(2.4D));
            playFlipbook(level, VAMPIRE + "vfx_bloodmoon_thrust", 7, "skill", tp.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, 1.18F, 0.75F, 1.0F, 2, -1);
            level.playSound(null, tp.x, tp.y, tp.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.95F, 0.90F);

            AABB box = new AABB(tp.x - 2.5D, tp.y - 1.2D, tp.z - 2.5D, tp.x + 2.5D, tp.y + 2.6D, tp.z + 2.5D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.45D));
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1));
            }
        });
    }

    /** Blade Rush: 3-stage dashing barrage slashing left-diag, right-diag, then wide finisher. */
    public static void castBladeRush(ServerPlayer player, ServerLevel level) {
        String[] slashAnims = { "left-right-diag", "right-left-diag", "bigslash1" };
        double[] ratios = { 0.75D, 0.75D, 1.30D };
        int[] delays = { 0, 8, 16 };

        for (int i = 0; i < 3; i++) {
            final int stage = i;
            Runnable step = () -> {
                if (!player.isAlive() || player.level() != level) return;
                float yaw = player.getYRot();
                Vec3 fwd = horizontalForward(yaw);
                player.setDeltaMovement(fwd.x * (stage == 2 ? 0.55D : 0.78D), 0.05D, fwd.z * (stage == 2 ? 0.55D : 0.78D));
                player.hurtMarked = true;
                player.invulnerableTime = Math.max(player.invulnerableTime, 5);

                Vec3 p = player.position().add(fwd.scale(1.8D));
                playSingle(level, VAMPIRE + "vfx_bloodmoon_dash.bbmodel", "skill", player.position(), 0.2D, yaw, 0.85F, 0.45F, 1.2F, player.getId());
                playFlipbook(level, VAMPIRE + "vfx_bloodmoon_slash", 8, slashAnims[stage], p.add(0.0D, 1.05D, 0.0D), 0.0D, yaw, stage == 2 ? 1.28F : 1.05F, 0.60F, 1.15F, 1, -1);
                level.playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 1.0F + stage * 0.15F);

                AABB box = new AABB(p.x - 2.6D, p.y - 1.2D, p.z - 2.6D, p.x + 2.6D, p.y + 2.5D, p.z + 2.6D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, ratios[stage]));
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

    /** The Guillotine: devastating overhead execute cleave (+30% below 35% HP) with Long Stun (1.5s). */
    public static void castTheGuillotine(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 0.65F);

        schedule(8, () -> {
            if (!player.isAlive() || player.level() != level) return;
            Vec3 impact = SkillGrounding.floor(level, player.position().add(fwd.scale(2.6D)));
            playSingle(level, MAGE + "vfx_earthquake_rupture_1.bbmodel", "skill2", impact, 0.03D, yaw, 1.22F, 2.5F, 1.0F, -1);
            playSingle(level, ARCHER + "vfx_sod_rubble.bbmodel", "rub1", impact, 0.0D, level.random.nextFloat() * 360.0F, 1.05F, 2.2F, 1.0F, -1);
            playFlipbook(level, VAMPIRE + "vfx_blood_rupture", 5, "skill", impact, 0.0D, yaw, 1.05F, 2.96F, 1.0F, 12, -1);
            level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.1F, 0.65F);

            AABB area = new AABB(impact.x - 3.2D, impact.y - 1.5D, impact.z - 3.2D, impact.x + 3.2D, impact.y + 3.0D, impact.z + 3.2D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, t -> t != player && t.isAlive())) {
                double ratio = (e.getHealth() / Math.max(1.0F, e.getMaxHealth()) < 0.35F) ? 2.65D * 1.30D : 2.65D;
                e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, ratio));
                SkillCrowdControl.applyStun(e, StunType.LONG, 30);
            }
        });
    }

    /** Tsunami: sweeping forward wave knocking enemies back & slowing (+30% in water/rain). */
    public static void castTsunami(ServerPlayer player, ServerLevel level) {
        float yaw = player.getYRot();
        Vec3 fwd = horizontalForward(yaw);
        Vec3 origin = player.position();
        double bonus = player.isInWaterOrRain() ? 1.30D : 1.0D;
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.1F, 0.70F);

        Set<UUID> hitIds = new HashSet<>();
        for (int step = 0; step < 4; step++) {
            final int s = step;
            Runnable wave = () -> {
                if (!player.isAlive() || player.level() != level) return;
                double dist = 2.0D + s * 2.4D;
                Vec3 center = SkillGrounding.floor(level, origin.add(fwd.scale(dist)));
                playSingle(level, CLERIC + "divine_revelation_vfx.bbmodel", "on", center, 0.05D, yaw, 0.92F + s * 0.08F, 1.1F, 1.1F, -1);
                playSingle(level, MAGE + "glacial_spike.bbmodel", "animation", center, 0.0D, yaw, 1.05F, 1.15F, 1.0F, -1);

                AABB box = new AABB(center.x - 2.8D, center.y - 1.2D, center.z - 2.8D, center.x + 2.8D, center.y + 3.0D, center.z + 2.8D);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, t -> t != player && t.isAlive())) {
                    if (hitIds.add(e.getUUID())) {
                        float dmg = ActiveSkillDamage.hybrid(player, 1.10D * bonus, 0.90D * bonus);
                        e.hurt(player.damageSources().playerAttack(player), dmg);
                        e.push(fwd.x * 1.15D, 0.36D, fwd.z * 1.15D);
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

    /** Wrathful Lightning: melee-centered storm calling 5 lightning pillars in a ring around caster. */
    public static void castWrathfulLightning(ServerPlayer player, ServerLevel level) {
        Vec3 center = SkillGrounding.playerFloor(level, player);
        float baseYaw = player.getYRot();
        playFlipbook(level, MAGE + "thunder_explosion", 10, "animation", center.add(0.0D, 0.45D, 0.0D), 0.0D, baseYaw, 1.35F, 1.15F, 1.0F, 2, -1);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.1F, 1.05F);

        for (int i = 0; i < 5; i++) {
            double ang = Math.toRadians(baseYaw + i * 72.0D);
            Vec3 boltPos = SkillGrounding.floor(level, center.add(Math.cos(ang) * 3.8D, 0.0D, Math.sin(ang) * 3.8D));
            int delay = 1 + i * 2;
            schedule(delay, () -> playFlipbook(level, MAGE + "thunder_strike", 8, "animation2", boltPos, 0.0D, baseYaw + 35.0F, 1.18F, 0.90F, 1.0F, 1, -1));
        }

        AABB area = new AABB(center.x - 5.2D, center.y - 1.5D, center.z - 5.2D, center.x + 5.2D, center.y + 3.5D, center.z + 5.2D);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, t -> t != player && t.isAlive())) {
            e.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.hybrid(player, 1.00D, 1.50D));
            SkillCrowdControl.applyStun(e, StunType.LONG, 30);
        }
    }
}
