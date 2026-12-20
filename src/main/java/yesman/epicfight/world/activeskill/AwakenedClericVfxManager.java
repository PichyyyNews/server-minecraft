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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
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

    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<OrbitalCrit> ORBITALS = new ArrayList<>();
    private static final Map<UUID, Long> INVINCIBLE_UNTIL = new ConcurrentHashMap<>();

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

    private static void spawnRing(ServerLevel level, Vec3 center, double radius, int points, ParticleOptions particle) {
        for (int i = 0; i < points; i++) {
            double angle = (i / (double) points) * Math.PI * 2.0D;
            emit(level, particle, center.x + Math.cos(angle) * radius, center.y, center.z + Math.sin(angle) * radius, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static void spawnExpandingRing(ServerLevel level, Vec3 center, ParticleOptions particle) {
        for (int i = 0; i < BELL_RING_RADII.length; i++) {
            final double r = BELL_RING_RADII[i];
            schedule(BELL_RING_DELAYS[i], () -> spawnRing(level, center.add(0.0D, 0.1D, 0.0D), r, 64, particle));
        }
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
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != caster && e.isAlive())) {
            target.hurt(caster.damageSources().playerAttack(caster), dmg);
            playSound(level, target.getX(), target.getY(), target.getZ(), "hit_impact_thud", 0.75F, 0.85F);
            if (stunSlowTicks > 0) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stunSlowTicks, blueSlowFx ? 1 : 4, false, false));
                if (blueSlowFx) {
                    spawnSlowBlueTrail(level, target, stunSlowTicks);
                } else {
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

    // ==================== 7 AWAKENED CLERIC SKILLS (1:1 YAML TIMING & PARTICLES) ====================

    /** 1. Sacred Combo: ST1 (swing_left) -> ST2 (swing_right) -> ST3 (lunge + bash) -> ST4 (smash + rupture + smoke + heal) */
    public static void castSacredCombo(ServerPlayer player, ServerLevel level) {
        // ST1 (0t)
        schedule(0, () -> {
            if (!player.isAlive()) return;
            float yaw = player.getYRot();
            Vec3 pos = player.position().add(flatLook(player).scale(0.2D)).add(0, 1.4D, 0);
            playSound(level, player.getX(), player.getY(), player.getZ(), "mace_swing", 0.8F, 1.0F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "swing_left", pos, 0.0D, yaw, 1.0F, 1, 0.65F, "ef_mace_swing", 0.50F, true, -1);
            emit(level, DUST_REVELATION, pos.x + flatLook(player).x * 1.4D, pos.y, pos.z + flatLook(player).z * 1.4D, 16, 0.8D, 0.4D, 0.8D, 0.02D);
            shake(level, pos, 10.0D, 0.35F, 0.10F);
            damageEnemies(level, player, player.position().add(flatLook(player).scale(1.6D)).add(0, 1, 0), 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.65D, 0.25D), 0.08D, 0, false);
        });
        // ST2 (7t)
        schedule(7, () -> {
            if (!player.isAlive()) return;
            float yaw = player.getYRot();
            Vec3 pos = player.position().add(flatLook(player).scale(0.2D)).add(0, 1.4D, 0);
            playSound(level, player.getX(), player.getY(), player.getZ(), "mace_swing", 0.8F, 1.08F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "swing_right", pos, 0.0D, yaw, 1.0F, 1, 0.65F, "ef_mace_swing", 0.50F, true, -1);
            emit(level, DUST_REVELATION, pos.x + flatLook(player).x * 1.4D, pos.y, pos.z + flatLook(player).z * 1.4D, 16, 0.8D, 0.4D, 0.8D, 0.02D);
            shake(level, pos, 10.0D, 0.45F, 0.10F);
            damageEnemies(level, player, player.position().add(flatLook(player).scale(1.6D)).add(0, 1, 0), 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.75D, 0.30D), 0.08D, 0, false);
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
            Vec3 pos = player.position().add(fwd.scale(2.2D)).add(0, 1.1D, 0);
            playSound(level, pos.x, pos.y, pos.z, "bash", 0.85F, 1.0F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "holy_bash", pos, 0.0D, player.getYRot(), 1.0F, 1, 0.85F, "ef_mace_swing", 0.0F, true, -1);
            emit(level, DUST_RING_GOLD, pos.x, pos.y + 0.1D, pos.z, 22, 1.0D, 0.3D, 1.0D, 0.02D);
            shake(level, pos, 12.0D, 0.65F, 0.14F);
            damageEnemies(level, player, pos, 3.0D, 2.0D, ActiveSkillDamage.hybrid(player, 0.85D, 0.35D), 0.12D, 0, false);
        });
        // ST4 (24t smash + 26t smoke + rupture + 27t rupture_quick sound)
        schedule(24, () -> {
            if (!player.isAlive()) return;
            Vec3 pos = player.position().add(flatLook(player).scale(1.5D));
            playSound(level, pos.x, pos.y, pos.z, "holy_impact", 0.9F, 0.65F);
            sendFlipbook(level, "sacred_combo_vfx", 8, "holy_ground_smash", pos, 0.0D, player.getYRot(), 1.0F, 2, 1.15F, "ef_mace_swing", 0.0F, true, -1);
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

    /** 2. Divine Revelation: 2 golden rings + advancing slashing holy wave moving forward */
    public static void castDivineRevelation(ServerPlayer player, ServerLevel level) {
        Vec3 fwd = flatLook(player);
        float yaw = player.getYRot();
        Vec3 start = player.position();
        playSound(level, start.x, start.y, start.z, "holy_impact", 0.90F, 1.0F);
        playSound(level, start.x, start.y, start.z, "mace_swing", 0.85F, 1.15F);
        spawnRing(level, start.add(0, 0.15D, 0), 1.4D, 48, DUST_REVELATION);
        emit(level, ParticleTypes.END_ROD, start.x, start.y + 1.0D, start.z, 18, 0.6D, 0.5D, 0.6D, 0.08D);
        schedule(4, () -> spawnRing(level, player.position().add(0, 0.15D, 0), 2.2D, 56, DUST_RING_GOLD));
        sendBbVfx(level, "divine_revelation_vfx.bbmodel", "on", start, 0.0D, yaw, 1.1F, 1.3F, 1.0F, player.getId());
        shake(level, start, 18.0D, 1.05F, 0.22F);

        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        // Advancing golden slash wave: alternates tilted vertical/diagonal arcs like real sword/mace waves
        for (int i = 1; i <= 8; i++) {
            final int step = i;
            schedule(i * 2, () -> {
                if (!player.isAlive()) return;
                Vec3 p = start.add(0, 1.15D, 0).add(fwd.scale(step * 1.65D));
                // Moving wave model crest that pushes forward
                if (step == 1 || step == 3 || step == 5 || step == 7) {
                    float waveScale = 0.85F + step * 0.08F;
                    sendBbVfx(level, "sacred_combo_vfx_5.bbmodel", "holy_wave", p, 0.0D, yaw, waveScale, 0.45F, 1.35F, -1);
                }
                // Alternating tilted vertical/diagonal crescent arc (not flat on the ground!)
                double tiltRad = (step % 2 == 0) ? Math.toRadians(52.0D) : Math.toRadians(-52.0D);
                double cosT = Math.cos(tiltRad);
                double sinT = Math.sin(tiltRad);
                for (int arc = -5; arc <= 5; arc++) {
                    double t = arc * 0.34D;
                    double rOff = t * cosT;
                    double yOff = t * sinT;
                    // Curve backward at the tips so it reads as a sharp slicing crescent moving forward
                    double curveBack = -(arc * arc) * 0.045D;
                    Vec3 ap = p.add(right.scale(rOff)).add(0.0D, yOff, 0.0D).add(fwd.scale(curveBack));
                    emit(level, DUST_REVELATION, ap.x, ap.y, ap.z, 3, 0.06D, 0.06D, 0.06D, 0.01D);
                    if (arc % 2 == 0) {
                        emit(level, ParticleTypes.END_ROD, ap.x, ap.y, ap.z, 1, 0.03D, 0.03D, 0.03D, 0.025D);
                    }
                }
                emit(level, DUST_RING_GOLD, p.x, start.y + 0.15D, p.z, 8, 0.55D, 0.10D, 0.55D, 0.02D);
                damageEnemies(level, player, p, 3.2D, 2.2D, ActiveSkillDamage.spell(player, 0.90D), 0.12D, 40, false);
                healAllies(level, p, 3.2D, ActiveSkillDamage.heal(player, 0.10D), DUST_HEAL);
            });
        }
    }

    /** 3. Orbs of Benediction: divine_revelation_vfx at self + 5 orbs scattered within r=9 healing allies in r=4 */
    public static void castOrbsOfBenediction(ServerPlayer player, ServerLevel level) {
        Vec3 c = player.position();
        sendBbVfx(level, "divine_revelation_vfx.bbmodel", "on", c, 0.05D, player.getYRot(), 1.0F, 1.4F, 1.0F, -1);
        shake(level, c, 10.0D, 0.35F, 0.15F);
        for (int r = 0; r < 3; r++) {
            schedule(r * 2, () -> playSound(level, c.x, c.y, c.z, "orbs", 0.85F, 0.85F));
        }
        for (int i = 0; i < 5; i++) {
            double ang = (i * Math.PI * 2.0D / 5.0D) + level.random.nextDouble() * 0.4D;
            double dist = 2.8D + level.random.nextDouble() * 4.5D;
            Vec3 orbPos = c.add(Math.cos(ang) * dist, 0.2D, Math.sin(ang) * dist);
            sendBbVfx(level, "orbs_of_benediction_vfx.bbmodel", "loop", orbPos, 0.0D, player.getYRot(), 1.0F, 8.0F, 1.0F, -1);
            // Active heal trigger when player steps near
            for (int t = 10; t <= 160; t += 10) {
                schedule(t, () -> {
                    emit(level, DUST_HEAL, orbPos.x, orbPos.y + 0.6D, orbPos.z, 5, 0.25D, 0.25D, 0.25D, 0.0D);
                    healAllies(level, orbPos, 3.0D, ActiveSkillDamage.heal(player, 0.10D), DUST_HEAL);
                });
            }
        }
    }

    /** 4. Cruciform Judgement: x_shape_wave flying forward -> holy_explosion (r=5) + delay 10 stun & orbital */
    public static void castCruciformJudgement(ServerPlayer player, ServerLevel level) {
        Vec3 fwd = flatLook(player);
        float yaw = player.getYRot();
        Vec3 origin = player.position();
        playSound(level, origin.x, origin.y, origin.z, "holy_wave_x", 0.75F, 1.0F);
        sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "x_shape_wave", origin.add(fwd.scale(2.2D)).add(0, 1.1D, 0), 0.0D, yaw, 1.0F, 0.9F, 1.0F, -1);
        for (int s = 1; s <= 4; s++) {
            final int step = s;
            schedule(s * 2, () -> {
                if (!player.isAlive()) return;
                damageEnemies(level, player, origin.add(fwd.scale(step * 2.5D)).add(0, 1, 0), 3.0D, 2.2D, ActiveSkillDamage.spell(player, 0.90D), 0.12D, 0, false);
            });
        }
        schedule(10, () -> {
            if (!player.isAlive()) return;
            Vec3 impact = origin.add(fwd.scale(10.0D));
            playSound(level, impact.x, impact.y, impact.z, "holy_explosion", 0.95F, 1.0F);
            sendBbVfx(level, "cruciform_judgment_vfx.bbmodel", "holy_explosion", impact, 0.0D, yaw, 1.25F, 1.4F, 1.0F, -1);
            fracture(level, player, impact, 3.6D);
            shake(level, impact, 26.0D, 1.85F, 0.30F);
            damageEnemies(level, player, impact, 5.0D, 3.5D, ActiveSkillDamage.spell(player, 1.85D), 0.35D, 0, false);
            // Delayed stun + orbital crit (10 ticks later, exact YAML)
            schedule(10, () -> {
                AABB box = new AABB(impact.x - 5.0D, impact.y - 2.0D, impact.z - 5.0D, impact.x + 5.0D, impact.y + 3.5D, impact.z + 5.0D);
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 4, false, false));
                    synchronized (ORBITALS) {
                        ORBITALS.add(new OrbitalCrit(level, target, 40));
                    }
                }
            });
        });
    }

    /** 5. Bell of Absolution: bell_spawn -> 3 rings (13-step expanding gold heal / cyan cleanse+slow / shield+invincibility) */
    public static void castBellOfAbsolution(ServerPlayer player, ServerLevel level) {
        Vec3 c = player.position().add(flatLook(player).scale(2.5D));
        float yaw = player.getYRot();
        level.playSound(null, c.x, c.y, c.z, SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.65F, 1.15F);
        sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_spawn", c, 0.0D, yaw, 1.0F, 1.0F, 1.0F, -1);

        // Ring 1 (0t): Heal + 13-step expanding golden ring (r=3..10.1)
        schedule(10, () -> {
            if (!player.isAlive()) return;
            sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_hit", c, 0.0D, yaw, 1.0F, 1.2F, 1.0F, -1);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0F, 0.75F);
            spawnExpandingRing(level, c, DUST_RING_GOLD);
            healAllies(level, c, 10.0D, ActiveSkillDamage.heal(player, 0.22D), DUST_HEAL);
            shake(level, c, 16.0D, 0.55F, 0.16F);
        });

        // Ring 2 (34t): Cleanse 13 debuffs + Slow r=10 with blue trail + 13-step cyan ring
        schedule(34, () -> {
            if (!player.isAlive()) return;
            sendBbVfx(level, "bell_of_absolution_vfx.bbmodel", "bell_hit", c, 0.0D, yaw, 1.0F, 1.2F, 1.0F, -1);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0F, 0.75F);
            spawnExpandingRing(level, c, DUST_RING_CYAN);
            player.removeEffect(MobEffects.BAD_OMEN);
            player.removeEffect(MobEffects.BLINDNESS);
            player.removeEffect(MobEffects.DARKNESS);
            player.removeEffect(MobEffects.HUNGER);
            player.removeEffect(MobEffects.DIG_SLOWDOWN);
            player.removeEffect(MobEffects.CONFUSION);
            player.removeEffect(MobEffects.POISON);
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            player.removeEffect(MobEffects.UNLUCK);
            player.removeEffect(MobEffects.WEAKNESS);
            player.removeEffect(MobEffects.WITHER);
            damageEnemies(level, player, c, 10.0D, 3.0D, ActiveSkillDamage.spell(player, 0.95D), 0.0D, 80, true);
            shake(level, c, 18.0D, 0.75F, 0.18F);
        });

        // Ring 3 (58t): Homing golden dust + divine_shield + invincibility + ground fracture
        schedule(58, () -> {
            if (!player.isAlive()) return;
            INVINCIBLE_UNTIL.put(player.getUUID(), level.getGameTime() + 60L);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.45F, 1.25F);
            sendBbVfx(level, "bell_of_absolution_vfx_shield.bbmodel", "divine_shield", player.position(), 0.0D, yaw, 1.0F, 3.0F, 1.0F, player.getId());
            emit(level, DUST_SHIELD_GOLD, player.getX(), player.getY() + 0.7D, player.getZ(), 50, 0.45D, 0.7D, 0.45D, 0.0D);
            shake(level, c, 22.0D, 1.45F, 0.28F);
        });
    }

    /** 6. Sanctuary Beam: summon -> 32t windup -> 140t (7s) beam with outer rings r=9/10.1, heal+RESISTANCE, dmg+slow */
    public static void castSanctuaryBeam(ServerPlayer player, ServerLevel level) {
        Vec3 target = player.position().add(flatLook(player).scale(5.0D));
        playSound(level, target.x, target.y, target.z, "holy_summon", 0.9F, 1.0F);
        sendBbVfx(level, "sanctuary_beam_vfx.bbmodel", "on", target, 0.1D, player.getYRot(), 1.0F, 8.6F, 1.0F, -1);

        // Exact YAML 32-tick windup before eruption!
        schedule(32, () -> {
            if (!player.isAlive()) return;
            playSound(level, target.x, target.y, target.z, "holy_explosion", 0.95F, 1.0F);
            shake(level, target, 22.0D, 1.30F, 0.28F);
            spawnExpandingRing(level, target, DUST_RING_GOLD);
            for (int r = 0; r < 3; r++) {
                schedule(r * 10, () -> playSound(level, target.x, target.y, target.z, "stream_loop", 0.8F, 1.0F));
            }
            // Active rings for 140 ticks (7s) every 5 ticks
            for (int t = 17; t <= 140; t += 5) {
                schedule(t, () -> {
                    spawnRing(level, target.add(0, 0.1D, 0), 9.0D, 72, DUST_BEAM_INNER);
                    spawnRing(level, target.add(0, 0.1D, 0), 10.1D, 80, DUST_BEAM_OUTER);
                });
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
        });
    }

    /** 7. Divine Cathedral: grand wings -> launch -> sanctuary beam + giant cross + golden sky pillars + expanding halos */
    public static void castDivineCathedral(ServerPlayer player, ServerLevel level) {
        Vec3 c = player.position();
        float yaw = player.getYRot();
        sendBbVfx(level, "divine_cathedral_vfx_wings.bbmodel", "holy_wing_spawn", c, 0.0D, yaw, 1.25F, 10.0F, 1.0F, player.getId());
        level.playSound(null, c.x, c.y, c.z, SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.85F, 0.9F);
        emit(level, ParticleTypes.END_ROD, c.x, c.y + 1.0D, c.z, 26, 0.9D, 0.8D, 0.9D, 0.08D);

        // 10t: Launch up with golden wing burst
        schedule(10, () -> {
            if (!player.isAlive()) return;
            player.setDeltaMovement(0.0D, 1.15D, 0.0D);
            player.hurtMarked = true;
            playSound(level, player.getX(), player.getY(), player.getZ(), "move1", 0.90F, 1.0F);
            emit(level, DUST_CATHEDRAL_A, player.getX(), player.getY() + 0.5D, player.getZ(), 28, 0.9D, 0.4D, 0.9D, 0.04D);
            emit(level, ParticleTypes.END_ROD, player.getX(), player.getY() + 0.8D, player.getZ(), 18, 0.7D, 0.6D, 0.7D, 0.06D);
        });
        // 17t..46t: gentle hover with falling golden feathers/sparkles
        for (int t = 17; t <= 46; t++) {
            final int tick = t;
            schedule(t, () -> {
                if (player.isAlive()) {
                    player.setDeltaMovement(player.getDeltaMovement().x * 0.85D, 0.06D, player.getDeltaMovement().z * 0.85D);
                    player.hurtMarked = true;
                    if (tick % 3 == 0) {
                        emit(level, ParticleTypes.END_ROD, player.getX(), player.getY() + 0.6D, player.getZ(), 4, 0.8D, 0.3D, 0.8D, 0.02D);
                    }
                }
            });
        }
        // 20t: summon giant cathedral cross + radiant sky pillar at ground
        schedule(20, () -> {
            playSound(level, c.x, c.y, c.z, "holy_summon", 1.2F, 0.75F);
            playSound(level, c.x, c.y, c.z, "holy_explosion", 0.9F, 1.0F);
            sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "holy_spiritual_cross_spawn", c, 0.0D, yaw, 1.25F, 10.0F, 1.0F, -1);
            sendBbVfx(level, "sanctuary_beam_vfx.bbmodel", "on", c, 0.1D, yaw, 1.15F, 4.5F, 1.0F, -1);
            // Sky-high golden pillar sparkles
            for (int y = 0; y < 14; y++) {
                emit(level, ParticleTypes.END_ROD, c.x, c.y + y * 0.9D, c.z, 5, 0.75D, 0.3D, 0.75D, 0.02D);
                if (y % 2 == 0) {
                    emit(level, DUST_CATHEDRAL_A, c.x, c.y + y * 0.9D, c.z, 8, 1.2D, 0.4D, 1.2D, 0.01D);
                }
            }
            // Cross ring expand (r=2..19)
            for (int i = 0; i < 10; i++) {
                final double r = 2.0D + i * 1.9D;
                final ParticleOptions rp = i < 2 ? DUST_CATHEDRAL_A : DUST_CATHEDRAL_B;
                schedule(i, () -> spawnRing(level, c.add(0, 0.15D, 0), r, 64, rp));
            }
            // Dual rotated cross polygons (yaw=0 & yaw=45, scale=9)
            schedule(8, () -> {
                spawnSquareCrossPolygon(level, c, 9.5D, 0.0D, DUST_CATHEDRAL_B);
                spawnSquareCrossPolygon(level, c, 9.5D, 45.0D, DUST_CATHEDRAL_B);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI * 0.5D;
                    double px = c.x + Math.cos(a) * 9.5D;
                    double pz = c.z + Math.sin(a) * 9.5D;
                    emit(level, ParticleTypes.END_ROD, px, c.y + 1.5D, pz, 12, 0.3D, 1.6D, 0.3D, 0.04D);
                }
            });
            // Pulsing golden inner circles
            schedule(18, () -> spawnRing(level, c.add(0, 0.15D, 0), 3.0D, 36, DUST_CATHEDRAL_A));
            schedule(20, () -> spawnRing(level, c.add(0, 0.15D, 0), 5.0D, 48, DUST_CATHEDRAL_A));
            schedule(22, () -> spawnRing(level, c.add(0, 0.15D, 0), 7.5D, 56, DUST_CATHEDRAL_B));
            schedule(23, () -> emit(level, ParticleTypes.ENCHANTED_HIT, c.x, c.y + 0.2D, c.z, 40, 4.0D, 0.3D, 4.0D, 0.05D));
            schedule(45, () -> {
                spawnRing(level, c.add(0, 0.15D, 0), 19.0D, 96, DUST_CATHEDRAL_B);
                emit(level, ParticleTypes.END_ROD, c.x, c.y + 1.2D, c.z, 45, 5.0D, 1.5D, 5.0D, 0.08D);
                fracture(level, player, c, 5.5D);
                shake(level, c, 32.0D, 2.30F, 0.42F);
            });
        });
        // 190t..200t: Graceful Cathedral outro (dissolve burst, sound, expanding golden halo & wing feathers)
        schedule(190, () -> {
            playSound(level, c.x, c.y, c.z, "holy_explosion", 0.95F, 1.25F);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.85F);
            emit(level, ParticleTypes.END_ROD, c.x, c.y + 2.0D, c.z, 40, 2.8D, 2.6D, 2.8D, 0.09D);
            emit(level, DUST_CATHEDRAL_A, c.x, c.y + 1.2D, c.z, 36, 3.2D, 1.5D, 3.2D, 0.04D);
            spawnRing(level, c.add(0, 0.2D, 0), 12.0D, 72, DUST_CATHEDRAL_B);
            if (player.isAlive()) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.85F, 1.2F);
                emit(level, ParticleTypes.END_ROD, player.getX(), player.getY() + 1.1D, player.getZ(), 28, 0.9D, 0.7D, 0.9D, 0.07D);
                emit(level, DUST_CATHEDRAL_A, player.getX(), player.getY() + 1.0D, player.getZ(), 22, 0.8D, 0.6D, 0.8D, 0.03D);
            }
            shake(level, c, 24.0D, 0.85F, 0.22F);
        });
        schedule(198, () -> {
            spawnRing(level, c.add(0, 0.2D, 0), 6.0D, 48, DUST_CATHEDRAL_A);
            emit(level, ParticleTypes.FLASH, c.x, c.y + 2.2D, c.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        });
        // 37t: Slow Falling 200t (10s) + Speed/Strength to allies + Slow II/Weakness + divine_sigil to enemies in r=20
        schedule(37, () -> {
            if (!player.isAlive()) return;
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
            AABB r20 = new AABB(c.x - 20, c.y - 4, c.z - 20, c.x + 20, c.y + 8, c.z + 20);
            for (ServerPlayer ally : level.getEntitiesOfClass(ServerPlayer.class, r20, LivingEntity::isAlive)) {
                ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 0, false, true));
                ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 80, 0, false, true));
            }
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, r20, ent -> ent != player && ent.isAlive())) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1, false, false));
                e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0, false, false));
                sendBbVfx(level, "divine_cathedral_vfx.bbmodel", "divine_sigil", e.position(), 1.4D, 0.0F, 0.9F, 4.0F, 1.0F, e.getId());
            }
        });
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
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
