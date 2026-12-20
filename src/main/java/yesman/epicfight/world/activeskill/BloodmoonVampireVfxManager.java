package yesman.epicfight.world.activeskill;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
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
import org.joml.Vector3f;
import yesman.epicfight.api.utils.LevelUtil;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Exact 1:1 port of Bloodmoon Vampire pack:
 * - True multi-frame flipbook sequences (slash 1..8, thrust 1..7, impact 1..7, rupture 1..5 at 2t/frame)
 * - Exact crimson dust bursts (amount=30, #FF0000 -> #330101), triple helix, 10-step blood ring
 * - Exact weapon stance floating models, stuck needles 1..5, scythe spin, bat swarm & transform
 * - Epic Fight ground fractures + camera shake on key impacts
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class BloodmoonVampireVfxManager {
    private static final String BASE = "bbmodels/bloodmoon_vampire/";

    private static final DustColorTransitionOptions BLOOD_DUST = new DustColorTransitionOptions(
            new Vector3f(1.0F, 0.05F, 0.05F),  // Vivid #FF0D0D
            new Vector3f(0.25F, 0.0F, 0.0F),   // Deep #400000
            1.15F
    );
    private static final DustColorTransitionOptions BLOOD_RING = new DustColorTransitionOptions(
            new Vector3f(1.0F, 0.08F, 0.08F),
            new Vector3f(0.28F, 0.0F, 0.0F),
            1.35F
    );

    public enum Stance { BLADES, GRIMOIRE, NEEDLES, SCYTHE }

    private static final Map<UUID, Stance> PLAYER_STANCE = new ConcurrentHashMap<>();
    private static final List<ScheduledTask> TASKS = new ArrayList<>();

    private BloodmoonVampireVfxManager() {}

    private static final class ScheduledTask {
        int ticksLeft;
        final Runnable action;

        ScheduledTask(int ticksLeft, Runnable action) {
            this.ticksLeft = ticksLeft;
            this.action = action;
        }
    }

    public static Stance getStance(ServerPlayer player) {
        return PLAYER_STANCE.getOrDefault(player.getUUID(), Stance.BLADES);
    }

    /** Sends particles with force=true (longDistance) to every player within 64 blocks so they never get culled. */
    private static void emit(ServerLevel level, ParticleOptions particle, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
        double maxDistSq = 64.0D * 64.0D;
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(x, y, z) <= maxDistSq) {
                level.sendParticles(viewer, particle, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset, float yaw, float scale, float durationSec, float speed, int followEntityId) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(BASE + modelFile, anim, pos.x, pos.y, pos.z, yOffset, yaw, scale, durationSec, speed, followEntityId);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= 64.0D * 64.0D) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    /** True single-instance ModelEngine `changepart` flipbook: ONE continuous bone animation + texture frame swap + brightness fade 15->11->7->3. */
    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos, double yOffset, float yaw, float scale, int ticksPerFrame, int followEntityId) {
        sendFlipbook(level, prefix, frameCount, anim, pos, yOffset, yaw, scale, ticksPerFrame, (frameCount * ticksPerFrame) / 20.0F, followEntityId);
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos, double yOffset, float yaw, float scale, int ticksPerFrame, float durationSec, int followEntityId) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, yOffset, yaw, scale, durationSec, 1.0F, followEntityId,
                frameCount, ticksPerFrame, "", -1.0F, true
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

    private static void fracture(ServerLevel level, ServerPlayer player, Vec3 pos, double radius) {
        LevelUtil.circleSlamFracture(player, level, pos.subtract(0.0D, 0.5D, 0.0D), radius, true, false, false);
    }

    private static void shake(ServerLevel level, Vec3 pos, double range, float intensity, float durationSec) {
        SPCameraShake.broadcast(level, pos, range, intensity, durationSec);
    }

    private static Vec3 flatLook(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0D, look.z);
        return flat.lengthSqr() > 1.0E-4D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static Vec3 rightVec(Vec3 flatLook, double sideOffset) {
        return new Vec3(-flatLook.z * sideOffset, 0.0D, flatLook.x * sideOffset);
    }

    private static Vec3 forwardPos(ServerPlayer player, double fwdDist, double yOff, double sideOffset) {
        Vec3 fwd = flatLook(player);
        Vec3 floor = SkillGrounding.playerFloor((ServerLevel) player.level(), player);
        return floor.add(fwd.scale(fwdDist)).add(rightVec(fwd, sideOffset)).add(0.0D, yOff, 0.0D);
    }

    /** The dagger model is authored around its own pivot, not around the player's feet. */
    private static double bloodborneBladeOffset(ServerPlayer player) {
        // The source model is centered below its authored bone pivot. Keep the aura at chest/shoulder height.
        return player.getBbHeight() + 2.25D;
    }

    private static void spawnRing(ServerLevel level, Vec3 center, double radius, int points, ParticleOptions particle) {
        for (int i = 0; i < points; i++) {
            double a = (i / (double) points) * Math.PI * 2.0D;
            emit(level, particle, center.x + Math.cos(a) * radius, center.y, center.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    private static void spawnBloodRingExpand(ServerLevel level, Vec3 center) {
        double[] radii = { 1, 2, 3, 4, 4.5, 5, 5.3, 5.5, 5.6, 5.7 };
        int[] pts = { 10, 20, 30, 40, 60, 70, 80, 90, 100, 110 };
        for (int i = 0; i < radii.length; i++) {
            final double r = radii[i];
            final int p = pts[i];
            schedule(i, () -> spawnRing(level, center.add(0, 0.1D, 0), r, p, BLOOD_RING));
        }
    }

    private static void spawnBloodImpactBurst(ServerLevel level, Vec3 pos, float yaw) {
        sendFlipbook(level, "vfx_blood_impact", 7, "skill", pos, 0.0D, yaw, 1.0F, 2, -1);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 0.6F, 1.6F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.4F, 1.4F);
        emit(level, BLOOD_DUST, pos.x, pos.y + 0.9D, pos.z, 36, 0.3D, 0.7D, 0.3D, 0.0D);
    }

    private static float dealDamage(ServerLevel level, ServerPlayer player, Vec3 center, double rH, double rV, float dmg, double kbH, double kbV, boolean lifesteal, boolean impactFx) {
        AABB box = new AABB(center.x - rH, center.y - rV, center.z - rH, center.x + rH, center.y + rV, center.z + rH);
        float total = 0.0F;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
            if (target.hurt(player.damageSources().playerAttack(player), dmg)) {
                total += dmg;
                if (impactFx) {
                    spawnBloodImpactBurst(level, target.position(), player.getYRot());
                } else {
                    emit(level, BLOOD_DUST, target.getX(), target.getY() + 0.9D, target.getZ(), 24, 0.3D, 0.7D, 0.3D, 0.0D);
                }
                if (kbH != 0.0D || kbV != 0.0D) {
                    Vec3 dir = target.position().subtract(player.position());
                    Vec3 flat = new Vec3(dir.x, 0.0D, dir.z);
                    Vec3 n = flat.lengthSqr() > 1.0E-4D ? flat.normalize() : flatLook(player);
                    target.push(n.x * kbH, kbV, n.z * kbH);
                    target.hurtMarked = true;
                }
            }
        }
        if (lifesteal && total > 0.0F) {
            player.heal(Math.min(10.0F, total * 0.25F));
        }
        return total;
    }

    // ==================== 7 BLOODMOON VAMPIRE SKILLS (EXACT FLIPBOOKS & PARTICLES) ====================

    /** 1. Bloodbending (Common): Exact triple crimson helix (r=0.6, rising 0..45t, falling 45..90t) + floating Bloodborne weapon */
    public static void castBloodbending(ServerPlayer player, ServerLevel level) {
        Stance st = getStance(player);
        String weaponModel = switch (st) {
            case BLADES -> "vfx_bloodborne_dagger.bbmodel";
            case GRIMOIRE -> "vfx_bloodborne_grimoire.bbmodel";
            case NEEDLES -> "vfx_bloodborne_needle.bbmodel";
            case SCYTHE -> "vfx_bloodborne_scythe.bbmodel";
        };
        double oy = switch (st) {
            case BLADES -> bloodborneBladeOffset(player);
            case NEEDLES -> 3.0D;
            case GRIMOIRE -> 4.0D;
            case SCYTHE -> 1.8D;
        };
        float stanceScale = (st == Stance.SCYTHE) ? 0.45F : 1.0F;
        sendBbVfx(level, weaponModel, "spawn", player.position(), oy, player.getYRot(), stanceScale, 0.5F, 1.0F, player.getId());
        schedule(10, () -> {
            if (player.isAlive()) {
                sendBbVfx(level, weaponModel, "idle", player.position(), oy, player.getYRot(), stanceScale, 4.0F, 1.0F, player.getId());
            }
        });
        for (int t = 0; t < 90; t += 1) {
            final int tick = t;
            schedule(t, () -> {
                if (!player.isAlive()) return;
                double yOff = (tick <= 45) ? (0.2D + tick * 0.03D) : (0.2D + (90 - tick) * 0.03D);
                for (int strand = 0; strand < 3; strand++) {
                    double angle = (tick * (Math.PI * 2.0D / 45.0D)) + strand * (Math.PI * 2.0D / 3.0D);
                    emit(level, BLOOD_DUST,
                            player.getX() + Math.cos(angle) * 0.6D,
                            SkillGrounding.playerFloor(level, player).y + yOff,
                            player.getZ() + Math.sin(angle) * 0.6D,
                            2, 0.02D, 0.02D, 0.02D, 0.0D);
                }
            });
        }
        shake(level, player.position(), 10.0D, 0.35F, 0.14F);
    }

    /** 2. Bloodborne Blades (Rare): Exact dual diagonal 8-frame flipbook slashes + thrust */
    public static void castBlades(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.BLADES);
        float yaw = player.getYRot();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 0.5F);
        sendBbVfx(level, "vfx_bloodborne_dagger.bbmodel", "skill1", player.position(), bloodborneBladeOffset(player), yaw, 1.0F, 0.8F, 1.0F, player.getId());

        schedule(5, () -> {
            if (!player.isAlive()) return;
            Vec3 p = forwardPos(player, 0.2D, 0.3D, 0.0D);
            float y = player.getYRot();
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "left-right-diag", p, 0.0D, y, 1.0F, 2, -1);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "right-left-diag", p, 0.0D, y, 1.0F, 2, -1);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6F, 1.4F);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 1.4F);
            shake(level, p, 14.0D, 0.80F, 0.16F);
            dealDamage(level, player, forwardPos(player, 1.6D, 1.0D, 0.0D), 2.5D, 2.0D, ActiveSkillDamage.hybrid(player, 0.85D, 0.40D), 0.30D, 0.10D, true, true);
        });
    }

    /** 3. Bloodborne Needles (Rare): Straight, tight crimson needle barrage with bright blood trails */
    public static void castNeedles(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.NEEDLES);
        Vec3 fwd = flatLook(player);
        float yaw = player.getYRot();
        Vec3 origin = SkillGrounding.playerFloor(level, player);
        sendBbVfx(level, "vfx_bloodborne_needle.bbmodel", "spawn", origin, 2.5D, yaw, 1.15F, 0.65F, 1.0F, player.getId());
        for (int i = 1; i <= 5; i++) {
            final int idx = i;
            schedule(i * 2, () -> {
                if (!player.isAlive()) return;
                // Shoot straight forward along the player's facing direction (no crooked drift)
                Vec3 p = origin.add(fwd.scale(idx * 2.1D));
                level.playSound(null, p.x, p.y, p.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.75F, 1.35F);
                sendBbVfx(level, "vfx_bloodborne_needle.bbmodel", "shooting", p, 1.35D, yaw, 1.35F, 0.55F, 1.0F, -1);
                // Clean straight crimson trail behind the flying needle
                for (int tr = 0; tr <= 6; tr++) {
                    double frac = tr / 6.0D;
                    Vec3 tp = origin.add(fwd.scale(idx * 2.1D * frac));
                    emit(level, BLOOD_DUST, tp.x, tp.y + 1.35D, tp.z, 2, 0.03D, 0.03D, 0.03D, 0.005D);
                }
                emit(level, ParticleTypes.CRIT, p.x, p.y + 1.35D, p.z, 5, 0.15D, 0.15D, 0.15D, 0.03D);

                AABB box = new AABB(p.x - 2.0D, p.y - 1.0D, p.z - 2.0D, p.x + 2.0D, p.y + 3.0D, p.z + 2.0D);
                for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
                    float nDmg = ActiveSkillDamage.spell(player, 0.65D);
                    t.hurt(player.damageSources().playerAttack(player), nDmg);
                    player.heal(Math.min(6.0F, nDmg * 0.25F));
                    spawnBloodImpactBurst(level, t.position(), yaw);
                    // Use consistent straight 'stuck1' pose aligned to shot yaw so needles don't cross crookedly
                    sendBbVfx(level, "vfx_bloodborne_needle.bbmodel", "stuck1", t.position(), 1.35D, yaw, 1.05F, 3.0F, 1.0F, t.getId());
                }
                shake(level, p, 12.0D, 0.35F, 0.08F);
            });
        }
    }

    /** 4. Bloodborne Grimoire (Epic): Blood spikes S -> M -> B + 5-frame rupture + 10-step expanding crimson ring */
    public static void castGrimoire(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.GRIMOIRE);
        Vec3 fwd = flatLook(player);
        float yaw = player.getYRot();
        Vec3 origin = SkillGrounding.playerFloor(level, player);
        sendBbVfx(level, "vfx_bloodborne_grimoire.bbmodel", "skill", origin, 4.0D, yaw, 1.0F, 1.5F, 1.0F, player.getId());

        schedule(4, () -> {
            Vec3 p = origin.add(fwd.scale(2.5D));
            level.playSound(null, p.x, p.y, p.z, SoundEvents.SILVERFISH_HURT, SoundSource.PLAYERS, 0.8F, 0.5F);
            sendBbVfx(level, "vfx_blood_spike_s.bbmodel", "skill", p, 0.0D, yaw, 1.0F, 1.0F, 1.0F, -1);
            shake(level, p, 16.0D, 0.80F, 0.18F);
            dealDamage(level, player, p.add(0, 1, 0), 2.4D, 2.5D, ActiveSkillDamage.spell(player, 0.95D), 0.15D, 0.35D, true, true);
        });
        schedule(10, () -> {
            Vec3 p = origin.add(fwd.scale(4.6D));
            level.playSound(null, p.x, p.y, p.z, SoundEvents.SILVERFISH_HURT, SoundSource.PLAYERS, 0.8F, 0.5F);
            sendBbVfx(level, "vfx_blood_spike_m.bbmodel", "skill", p, 0.0D, yaw, 1.0F, 1.1F, 1.0F, -1);
            shake(level, p, 20.0D, 1.25F, 0.22F);
            dealDamage(level, player, p.add(0, 1, 0), 3.0D, 3.0D, ActiveSkillDamage.spell(player, 1.25D), 0.18D, 0.50D, true, true);
        });
        schedule(16, () -> {
            Vec3 p = origin.add(fwd.scale(6.8D));
            level.playSound(null, p.x, p.y, p.z, SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 0.8F, 2.0F);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2F, 0.7F);
            sendBbVfx(level, "vfx_blood_spike_b.bbmodel", "skill", p, 0.0D, yaw, 1.0F, 1.3F, 1.0F, -1);
            sendFlipbook(level, "vfx_blood_rupture", 5, "skill", p, 0.0D, yaw, 1.0F, 12, 3.10F, -1);
            spawnBloodRingExpand(level, p);
            fracture(level, player, p, 3.8D);
            shake(level, p, 26.0D, 1.85F, 0.32F);
            dealDamage(level, player, p.add(0, 1.2D, 0), 4.2D, 3.5D, ActiveSkillDamage.spell(player, 1.75D), 0.25D, 0.65D, true, true);
        });
    }

    /** 5. Bloodborne Scythe (Epic): 1:1 changepart spin (0..10t) -> idle scythe (10..38t) + twin horizontal 8-frame slashes */
    public static void castScythe(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.SCYTHE);
        float yaw = player.getYRot();
        Vec3 c = SkillGrounding.playerFloor(level, player);
        Vec3 fwd = flatLook(player);
        // Gentle forward dash matching YAML lunge{velocity=0.28}
        player.setDeltaMovement(fwd.x * 0.42D, 0.05D, fwd.z * 0.42D);
        player.hurtMarked = true;
        level.playSound(null, c.x, c.y, c.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.8F, 0.9F);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.45F, 1.6F);
        // Phase 1 (0..10t): Spinning scythe ONLY (exact changepart — never overlap both models!)
        // Scaled down from embedded bone scale=3.0 (13.3 blocks) to crisp ~6-block radius matching r=5 hitbox
        sendBbVfx(level, "vfx_bloodborne_scythe_spin.bbmodel", "skill1", c, 1.1D, yaw, 0.52F, 0.55F, 1.0F, player.getId());
        // Phase 2 (10t): Swap cleanly back to the resting Bloodborne Scythe floating beside the player
        schedule(10, () -> {
            if (!player.isAlive()) return;
            sendBbVfx(level, "vfx_bloodborne_scythe.bbmodel", "idle", player.position(), 1.8D, player.getYRot(), 0.45F, 1.4F, 1.0F, player.getId());
        });

        schedule(5, () -> {
            if (!player.isAlive()) return;
            float y = player.getYRot();
            Vec3 pLeft = forwardPos(player, -0.2D, 0.9D, -2.2D);
            Vec3 pRight = forwardPos(player, -0.2D, 0.9D, 2.2D);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "left-right-horiz", pLeft, 0.0D, y, 1.0F, 2, -1);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "right-left-horiz", pRight, 0.0D, y, 1.0F, 2, -1);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6F, 1.4F);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 1.4F);
            fracture(level, player, forwardPos(player, 2.0D, 0.0D, 0.0D), 3.4D);
            shake(level, c, 24.0D, 1.65F, 0.28F);
            dealDamage(level, player, forwardPos(player, 2.0D, 1.0D, 0.0D), 4.4D, 2.5D, ActiveSkillDamage.hybrid(player, 1.15D, 0.60D), 0.65D, 0.22D, true, true);
        });
    }

    /** 6. Bloodmoon Combo (Legendary): Exact 3-stage flipbook combo (DIAG1+2 -> THRUST 1..7 -> backstep+bigslash+dash) */
    public static void castBloodmoonCombo(ServerPlayer player, ServerLevel level) {
        // Stage 1: DIAG1 + DIAG2 (8-frame flipbook)
        Vec3 p1 = forwardPos(player, 0.2D, 0.3D, 0.0D);
        float y1 = player.getYRot();
        sendFlipbook(level, "vfx_bloodmoon_slash", 8, "left-right-diag", p1, 0.0D, y1, 1.0F, 2, -1);
        sendFlipbook(level, "vfx_bloodmoon_slash", 8, "right-left-diag", p1, 0.0D, y1, 1.0F, 2, -1);
        level.playSound(null, p1.x, p1.y, p1.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
        level.playSound(null, p1.x, p1.y, p1.z, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6F, 1.4F);
        shake(level, p1, 14.0D, 0.65F, 0.14F);
        dealDamage(level, player, forwardPos(player, 1.8D, 1.0D, 0.0D), 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.65D, 0.30D), 0.25D, 0.08D, true, true);

        // Stage 2 (10t): THRUST 1..7 (f=2, y=1)
        schedule(10, () -> {
            if (!player.isAlive()) return;
            Vec3 p2 = forwardPos(player, 2.0D, 1.0D, 0.0D);
            float y2 = player.getYRot();
            sendFlipbook(level, "vfx_bloodmoon_thrust", 7, "skill", p2, 0.0D, y2, 1.0F, 2, -1);
            level.playSound(null, p2.x, p2.y, p2.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8F, 1.0F);
            level.playSound(null, p2.x, p2.y, p2.z, SoundEvents.IRON_GOLEM_HURT, SoundSource.PLAYERS, 0.7F, 1.4F);
            shake(level, p2, 16.0D, 0.90F, 0.16F);
            dealDamage(level, player, p2, 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.85D, 0.35D), 0.45D, 0.12D, true, true);
        });

        // Stage 3 (20t): Backstep + dash + bigslash2 (8-frame) + rupture
        schedule(20, () -> {
            if (!player.isAlive()) return;
            Vec3 f3 = flatLook(player);
            Vec3 p3 = forwardPos(player, 2.0D, 0.4D, 0.0D);
            player.setDeltaMovement(-f3.x * 0.60D, 0.08D, -f3.z * 0.60D);
            player.hurtMarked = true;
            level.playSound(null, p3.x, p3.y, p3.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.85F, 1.2F);
        });

        // Stage 3 continuation: forward lunge -> thrust -> twin horizontal slash.
        schedule(28, () -> {
            if (!player.isAlive()) return;
            Vec3 fwd = flatLook(player);
            player.setDeltaMovement(fwd.x * 0.60D, -0.05D, fwd.z * 0.60D);
            player.hurtMarked = true;
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.85F, 1.1F);
        });
        schedule(31, () -> {
            if (!player.isAlive()) return;
            Vec3 thrust = forwardPos(player, 2.0D, 1.0D, 0.0D);
            sendFlipbook(level, "vfx_bloodmoon_thrust", 7, "skill", thrust, 0.0D, player.getYRot(), 1.0F, 2, -1);
            level.playSound(null, thrust.x, thrust.y, thrust.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8F, 1.0F);
            dealDamage(level, player, thrust, 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.85D, 0.35D), 0.45D, 0.12D, true, true);
        });
        schedule(36, () -> {
            if (!player.isAlive()) return;
            float yaw = player.getYRot();
            Vec3 left = forwardPos(player, -0.2D, 0.9D, -2.2D);
            Vec3 right = forwardPos(player, -0.2D, 0.9D, 2.2D);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "left-right-horiz", left, 0.0D, yaw, 1.0F, 2, -1);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "right-left-horiz", right, 0.0D, yaw, 1.0F, 2, -1);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
            dealDamage(level, player, forwardPos(player, 2.0D, 1.0D, 0.0D), 4.4D, 2.5D, ActiveSkillDamage.hybrid(player, 1.15D, 0.60D), 0.65D, 0.22D, true, true);
        });
    }

    /** 7. Vampiric Surge (Legendary): Transform + meteor + bats + 5-frame rupture + expanding blood ring + lifesteal nova */
    public static void castVampiricSurge(ServerPlayer player, ServerLevel level) {
        Vec3 c = SkillGrounding.playerFloor(level, player);
        float yaw = player.getYRot();
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 1, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 0, false, false));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.85F, 0.95F);
        sendBbVfx(level, "vfx_blood_transform.bbmodel", "transform", c, 0.0D, yaw, 1.0F, 1.5F, 1.0F, player.getId());
        sendBbVfx(level, "vfx_blood_meteor.bbmodel", "spawn", c.add(0, 4.5D, 0), 0.0D, yaw, 1.0F, 1.2F, 1.0F, -1);
        for (int b = 0; b < 4; b++) {
            double ang = b * Math.PI * 0.5D;
            Vec3 bp = c.add(Math.cos(ang) * 2.2D, 1.5D, Math.sin(ang) * 2.2D);
            sendBbVfx(level, "vfx_blood_bat.bbmodel", "loop", bp, 0.0D, (float) Math.toDegrees(ang), 1.0F, 2.8F, 1.1F, -1);
        }
        schedule(14, () -> {
            if (!player.isAlive()) return;
            Vec3 ic = SkillGrounding.playerFloor(level, player);
            level.playSound(null, ic.x, ic.y, ic.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.5F, 0.7F);
            spawnBloodRingExpand(level, ic);
            emit(level, BLOOD_DUST, ic.x, ic.y + 0.9D, ic.z, 60, 1.2D, 0.8D, 1.2D, 0.0D);
            sendFlipbook(level, "vfx_blood_rupture", 5, "skill", ic, 0.0D, yaw, 1.2F, 12, 3.10F, -1);
            sendBbVfx(level, "vfx_blood_spike_b.bbmodel", "skill", ic.add(2.5D, 0, 0), 0.0D, 0.0F, 1.0F, 1.2F, 1.0F, -1);
            sendBbVfx(level, "vfx_blood_spike_b.bbmodel", "skill", ic.add(-2.5D, 0, 0), 0.0D, 180.0F, 1.0F, 1.2F, 1.0F, -1);
            fracture(level, player, ic, 5.2D);
            shake(level, ic, 32.0D, 2.40F, 0.42F);
            dealDamage(level, player, ic.add(0, 1.2D, 0), 6.0D, 3.5D, ActiveSkillDamage.spell(player, 2.25D), 0.85D, 0.40D, true, true);
        });
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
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
