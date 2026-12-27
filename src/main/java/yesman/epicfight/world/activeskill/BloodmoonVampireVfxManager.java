package yesman.epicfight.world.activeskill;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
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
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.network.server.SPStopBbModelVfx;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reworked Bloodmoon Vampire (7 skills) — Blood Pact HP-cost + Lifesteal identity:
 * - Every cast sacrifices a percentage of Max HP (never drops below 1 HP) instead of Mana
 * - Every hit siphons HP back to the caster with a crisp crimson drain trail + soft heal chime
 * - Uses SkillPhaseAnimator with exact EF animation contact/recovery timings & 0.15s idle cutoffs
 * - Proper chest-height VFX offsets, smooth flying needle volley, spellbook pose, single clean scythe spin,
 *   and synced 3-stage Bloodmoon Combo (RUSHING_TEMPO1 -> GRASPING_SPIRAL_FIRST -> THE_GUILLOTINE)
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class BloodmoonVampireVfxManager {
    private static final String BASE = "bbmodels/bloodmoon_vampire/";
    private static final double SYNC_RADIUS_SQ = 64.0D * 64.0D;

    private static final DustColorTransitionOptions BLOOD_DUST = new DustColorTransitionOptions(
            new Vector3f(1.0F, 0.05F, 0.05F),
            new Vector3f(0.25F, 0.0F, 0.0F),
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

    /** Pays the Blood Pact HP cost (percentage of max HP). Always leaves at least 1.0 HP alive. */
    public static boolean payBloodCost(ServerPlayer player, String skillId) {
        float pct = switch (skillId) {
            case "bv_bloodbending" -> 0.05F;
            case "bv_blades", "bv_needles" -> 0.08F;
            case "bv_grimoire", "bv_scythe" -> 0.12F;
            case "bv_bloodmoon_combo" -> 0.15F;
            case "bv_vampiric_surge" -> 0.18F;
            default -> 0.06F;
        };
        float cost = Math.max(1.0F, player.getMaxHealth() * pct);
        float hp = player.getHealth();
        if (hp <= 2.0F) {
            player.sendSystemMessage(Component.literal("Not enough HP for Blood Pact!").withStyle(ChatFormatting.RED), true);
            return false;
        }
        player.setHealth(Math.max(1.0F, hp - cost));
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.HONEY_DRINK, SoundSource.PLAYERS, 0.55F, 0.65F);
            sendPhoton(sl, "buff_blood", player.position(), player.getId());
        }
        return true;
    }

    private static void emit(ServerLevel level, ParticleOptions particle, double x, double y, double z,
                             int count, double dx, double dy, double dz, double speed) {
        // Replaced by Photon 2 VFX across all Bloodmoon Vampire skills (zero vanilla Minecraft particles).
    }

    private static void sendPhoton(ServerLevel level, String spec, Vec3 pos) {
        sendPhoton(level, spec, pos, -1);
    }

    private static void sendPhoton(ServerLevel level, String spec, Vec3 pos, int followEntityId) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                "ma_vfx/photon_" + spec, "photon",
                pos.x, pos.y, pos.z, 0.0D,
                0.0F, 1.0F, 0.2F, 1.0F, followEntityId
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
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
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId) {
        sendBbVfx(level, modelFile, anim, pos, yOffset, yaw, scale, durationSec, speed, followEntityId, true, "");
    }

    private static void sendBbVfx(ServerLevel level, String modelFile, String anim, Vec3 pos, double yOffset,
                                  float yaw, float scale, float durationSec, float speed, int followEntityId,
                                  boolean fadeBrightness, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + modelFile, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, speed, followEntityId, 0, 1, "", -1.0F, fadeBrightness, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendCrossPackVfx(ServerLevel level, String fullPath, String anim, Vec3 pos, double yOffset,
                                         float yaw, float scale, float durationSec, float speed, int followEntityId,
                                         boolean fadeBrightness, String key, String visibilitySelector) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                fullPath, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, speed, followEntityId, 0, 1, visibilitySelector, -1.0F, fadeBrightness, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendBbVfxProjectile(ServerLevel level, String modelFile, String anim, Vec3 pos,
                                            float yaw, float scale, float durationSec, String key, Vec3 velPerTick) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + modelFile, anim, pos.x, pos.y, pos.z, 0.0D, yaw, scale,
                durationSec, 1.0F, -1, 0, 1, "", -1.0F, true, key,
                (float) velPerTick.x, (float) velPerTick.y, (float) velPerTick.z, 1.0F
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void stopBbVfx(ServerLevel level, String key, Vec3 pos) {
        if (key == null || key.isEmpty()) return;
        SPStopBbModelVfx pkt = new SPStopBbModelVfx(key);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame, int followEntityId) {
        sendFlipbook(level, prefix, frameCount, anim, pos, yOffset, yaw, scale, ticksPerFrame,
                (frameCount * ticksPerFrame) / 20.0F, followEntityId, "");
    }

    private static void sendFlipbook(ServerLevel level, String prefix, int frameCount, String anim, Vec3 pos,
                                     double yOffset, float yaw, float scale, int ticksPerFrame,
                                     float durationSec, int followEntityId, String key) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                BASE + prefix, anim, pos.x, pos.y, pos.z, yOffset,
                yaw, scale, durationSec, 1.0F, followEntityId, frameCount, ticksPerFrame, "", -1.0F, true, key
        );
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= SYNC_RADIUS_SQ) {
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

    private static void shake(ServerLevel level, Vec3 pos, double range, float intensity, float durationSec) {
        SPCameraShake.broadcast(level, pos, range, intensity, durationSec);
    }

    private static Vec3 flatLook(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0D, look.z);
        return flat.lengthSqr() > 1.0E-4D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static Vec3 forwardPos(ServerPlayer player, double fwdDist, double yOff) {
        Vec3 fwd = flatLook(player);
        Vec3 floor = SkillGrounding.playerFloor((ServerLevel) player.level(), player);
        return floor.add(fwd.scale(fwdDist)).add(0.0D, yOff, 0.0D);
    }

    private static void spawnRing(ServerLevel level, Vec3 center, double radius, int segments, int perSeg, ParticleOptions particle) {
        // Retired Photon flat rings in favor of crimson-tinted 3D .bbmodel sigils & shockwaves.
    }

    private static void spawnBloodRingExpand(ServerLevel level, Vec3 center) {
        sendCrossPackVfx(level, "bbmodels/awakened_cleric/cruciform_judgment_vfx.bbmodel", "holy_explosion",
                center, 0.05D, 0.0F, 1.85F, 1.25F, 1.0F, -1, true, "",
                "@tint:D81830|@show_only:all_ef_circle_impact");
        sendPhoton(level, "light_blood", center);
    }

    /** Crisp crimson siphon trail from drained enemy straight back to the vampire caster. */
    private static void siphonTrail(ServerLevel level, LivingEntity from, ServerPlayer to) {
        Vec3 a = from.position().add(0.0D, 1.0D, 0.0D);
        Vec3 b = to.position().add(0.0D, 1.1D, 0.0D);
        for (int i = 1; i <= 5; i++) {
            double f = i / 6.0D;
            emit(level, BLOOD_DUST,
                    a.x + (b.x - a.x) * f,
                    a.y + (b.y - a.y) * f,
                    a.z + (b.z - a.z) * f,
                    1, 0.04D, 0.04D, 0.04D, 0.0D);
        }
    }

    private static void spawnBloodImpactBurst(ServerLevel level, Vec3 pos, float yaw) {
        sendFlipbook(level, "vfx_blood_impact", 7, "skill", pos.add(0.0D, 0.35D, 0.0D), 0.0D, yaw, 1.0F, 2, -1);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 0.55F, 1.6F);
        emit(level, BLOOD_DUST, pos.x, pos.y + 0.95D, pos.z, 20, 0.35D, 0.65D, 0.35D, 0.0D);
    }

    private static float dealDamage(ServerLevel level, ServerPlayer player, Vec3 center, double rH, double rV,
                                    float dmg, double kbH, double kbV, float lifestealPct, boolean impactFx) {
        AABB box = new AABB(center.x - rH, center.y - rV, center.z - rH,
                center.x + rH, center.y + rV, center.z + rH);
        float total = 0.0F;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !e.getTags().contains("epicfight_vfx_anchor"))) {
            if (target.hurt(player.damageSources().indirectMagic(player, player), dmg)) {
                total += dmg;
                siphonTrail(level, target, player);
                if (impactFx) {
                    spawnBloodImpactBurst(level, target.position(), player.getYRot());
                } else {
                    emit(level, BLOOD_DUST, target.getX(), target.getY() + 0.9D, target.getZ(), 14, 0.3D, 0.6D, 0.3D, 0.0D);
                }
                if (kbH != 0.0D || kbV != 0.0D) {
                    Vec3 dir = target.position().subtract(player.position());
                    Vec3 flat = new Vec3(dir.x, 0.0D, dir.z);
                    Vec3 n = flat.lengthSqr() > 1.0E-4D ? flat.normalize() : flatLook(player);
                    target.setDeltaMovement(n.x * kbH, kbV, n.z * kbH);
                    target.hurtMarked = true;
                }
            }
        }
        if (lifestealPct > 0.0F && total > 0.0F) {
            float heal = Math.min(player.getMaxHealth() * 0.35F, total * lifestealPct);
            player.heal(heal);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.45F, 1.35F);
        }
        return total;
    }

    // ==================== 7 BLOODMOON VAMPIRE SKILLS ====================

    /** 1. Bloodbending (Common): Blood-ritual kneel -> pulsing 4-tick crimson siphon aura around caster. */
    public static void castBloodbending(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_KNEEL, 0.10F);

        Stance st = getStance(player);
        String weaponModel = switch (st) {
            case BLADES -> "vfx_bloodborne_dagger.bbmodel";
            case GRIMOIRE -> "vfx_bloodborne_grimoire.bbmodel";
            case NEEDLES -> "vfx_bloodborne_needle.bbmodel";
            case SCYTHE -> "vfx_bloodborne_scythe.bbmodel";
        };
        double oy = switch (st) {
            case BLADES -> 1.35D;
            case NEEDLES -> 1.60D;
            case GRIMOIRE -> 1.65D;
            case SCYTHE -> 1.45D;
        };
        float stanceScale = (st == Stance.SCYTHE) ? 0.45F : 1.0F;
        String wKey = "bv_weapon:" + player.getUUID();
        sendBbVfx(level, weaponModel, "spawn", player.position(), oy, player.getYRot(), stanceScale, 0.45F, 1.0F, player.getId(), false, wKey);
        // Single crimson 3D blood magic circle (r=3.8 blocks, follows caster smoothly for 3s!)
        sendCrossPackVfx(level, "bbmodels/awakened_cleric/divine_cathedral_vfx.bbmodel", "divine_sigil",
                SkillGrounding.playerFloor(level, player), 0.04D, player.getYRot(), 2.15F, 3.0F, 1.0F, player.getId(),
                true, "bv_bloodbend_sigil:" + player.getUUID(), "@tint:C81428|@show_only:all_sigill");
        schedule(9, () -> {
            if (player.isAlive()) {
                sendBbVfx(level, weaponModel, "idle", player.position(), oy, player.getYRot(), stanceScale, 3.0F, 1.0F, player.getId(), true, wKey);
            }
        });

        // Clean triple crimson helix (every 2t across 60t = compact packets!)
        for (int t = 0; t < 60; t += 2) {
            final int tick = t;
            schedule(t, () -> {
                if (!player.isAlive()) return;
                double yOff = (tick <= 30) ? (0.2D + tick * 0.05D) : (0.2D + (60 - tick) * 0.05D);
                double r = 1.15D;
                for (int strand = 0; strand < 3; strand++) {
                    double angle = (tick * (Math.PI * 2.0D / 30.0D)) + strand * (Math.PI * 2.0D / 3.0D);
                    emit(level, BLOOD_DUST,
                            player.getX() + Math.cos(angle) * r,
                            SkillGrounding.playerFloor(level, player).y + yOff,
                            player.getZ() + Math.sin(angle) * r,
                            2, 0.04D, 0.04D, 0.04D, 0.0D);
                }
            });
        }

        // 4 Blood Siphon pulses (t=0, 15, 30, 45) draining enemies in r=3.8!
        for (int t = 0; t <= 45; t += 15) {
            schedule(t, () -> {
                if (!player.isAlive()) return;
                Vec3 c = SkillGrounding.playerFloor(level, player);
                spawnRing(level, c.add(0.0D, 0.15D, 0.0D), 3.6D, 16, 2, BLOOD_RING);
                dealDamage(level, player, c.add(0.0D, 1.0D, 0.0D), 3.8D, 2.5D,
                        ActiveSkillDamage.spell(player, 0.35D), -0.18D, 0.06D, 0.45F, false);
            });
        }
        shake(level, player.position(), 10.0D, 0.35F, 0.14F);
        schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    /** 2. Bloodborne Blades (Rare): Chest-high dual diagonal crimson slashes (35% lifesteal). */
    public static void castBlades(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.BLADES);
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.DAGGER_DUAL_DASH, 0.05F);
        float yaw = player.getYRot();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 0.55F);
        sendBbVfx(level, "vfx_bloodborne_dagger.bbmodel", "skill1", player.position(), 1.35D, yaw, 1.05F, 0.90F, 1.0F, player.getId());

        schedule(5, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            // Raised from ankle-height 0.3D -> chest-height 1.15D!
            Vec3 p = forwardPos(player, 0.4D, 1.15D);
            float y = player.getYRot();
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "left-right-diag", p, 0.0D, y, 1.05F, 2, -1);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "right-left-diag", p, 0.0D, y, 1.05F, 2, -1);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.85F, 0.72F);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.65F, 1.4F);
            shake(level, p, 14.0D, 0.80F, 0.16F);
            dealDamage(level, player, forwardPos(player, 1.7D, 1.1D), 2.8D, 2.2D,
                    ActiveSkillDamage.hybrid(player, 0.90D, 0.42D), 0.30D, 0.10D, 0.35F, true);
        });
        schedule(18, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    /** 3. Bloodborne Needles (Rare): Smooth flying needle volley (30% lifesteal + stick in enemies). */
    public static void castNeedles(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.NEEDLES);
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.DAGGER_AUTO1, 0.05F);
        Vec3 fwd = flatLook(player);
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        float yaw = player.getYRot();
        Vec3 origin = SkillGrounding.playerFloor(level, player);
        sendBbVfx(level, "vfx_bloodborne_needle.bbmodel", "spawn", origin, 1.65D, yaw, 1.1F, 0.60F, 1.0F, player.getId());

        // 5 needles fanning slightly out in a smooth advancing flight (no teleporting gaps!)
        double[] latOffsets = { -0.55D, -0.25D, 0.0D, 0.25D, 0.55D };
        for (int n = 0; n < latOffsets.length; n++) {
            final double lat = latOffsets[n];
            final int launchAt = 2 + n * 2;
            schedule(launchAt, () -> {
                if (!player.isAlive()) return;
                if (launchAt == 6) {
                    SkillPhaseAnimator.playPhase(player, token, Animations.DAGGER_AUTO1, 0.04F);
                }
                level.playSound(null, origin.x, origin.y + 1.3D, origin.z, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.55F, 1.45F);
                // Smooth 144Hz client-velocity needle + sleek Photon crimson ribbon tail!
                String needleKey = "bv_needle:" + player.getUUID() + ":" + level.getGameTime() + ":" + launchAt;
                Vec3 nStart = origin.add(0.0D, 1.25D, 0.0D).add(fwd.scale(1.2D)).add(right.scale(lat));
                Vec3 nVel = fwd.scale(1.45D).add(right.scale(lat * 0.06D));
                sendBbVfxProjectile(level, "vfx_bloodborne_needle.bbmodel", "shooting", nStart, yaw, 1.25F, 0.55F, needleKey, nVel);
                Set<UUID> hitOnce = new HashSet<>();
                for (int step = 1; step <= 8; step++) {
                    final int s = step;
                    schedule(step, () -> {
                        if (!player.isAlive()) return;
                        Vec3 p = origin.add(fwd.scale(s * 1.45D)).add(right.scale(lat * (1.0D + s * 0.06D)));

                        AABB box = new AABB(p.x - 1.2D, p.y - 0.5D, p.z - 1.2D, p.x + 1.2D, p.y + 2.4D, p.z + 1.2D);
                        for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box,
                                e -> e != player && e.isAlive() && !hitOnce.contains(e.getUUID())
                                        && !e.getTags().contains("epicfight_vfx_anchor"))) {
                            hitOnce.add(t.getUUID());
                            float nDmg = ActiveSkillDamage.spell(player, 0.65D);
                            if (t.hurt(player.damageSources().indirectMagic(player, player), nDmg)) {
                                siphonTrail(level, t, player);
                                player.heal(Math.min(player.getMaxHealth() * 0.25F, nDmg * 0.30F));
                                spawnBloodImpactBurst(level, t.position(), yaw);
                                sendBbVfx(level, "vfx_bloodborne_needle.bbmodel", "stuck1",
                                        t.position(), 1.25D, yaw, 1.0F, 3.0F, 1.0F, t.getId());
                            }
                        }
                    });
                }
            });
        }
        schedule(22, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    /** 4. Bloodborne Grimoire (Epic): Open hovering spellbook above right shoulder + crisp straight S/M/B blood spikes + 35% lifesteal. */
    public static void castGrimoire(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.GRIMOIRE);
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_HOLD_MAP_TWOHAND, 0.10F);

        Vec3 fwd = flatLook(player);
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        float yaw = player.getYRot();
        Vec3 origin = SkillGrounding.playerFloor(level, player);
        // Hover cleanly in front & above right shoulder so pages read crisply (never inside player's head!)
        Vec3 bookPos = origin.add(fwd.scale(1.15D)).add(right.scale(0.85D));
        sendBbVfx(level, "vfx_bloodborne_grimoire.bbmodel", "skill", bookPos, 1.85D, yaw, 1.15F, 1.45F, 1.0F, -1, true, "bv_grim:" + player.getUUID());
        emit(level, BLOOD_DUST, bookPos.x, bookPos.y + 1.85D, bookPos.z, 10, 0.35D, 0.30D, 0.35D, 0.02D);

        schedule(4, () -> {
            Vec3 p = origin.add(fwd.scale(2.6D));
            level.playSound(null, p.x, p.y, p.z, SoundEvents.SILVERFISH_HURT, SoundSource.PLAYERS, 0.8F, 0.5F);
            sendBbVfx(level, "vfx_blood_spike_s.bbmodel", "skill", p, 0.0D, yaw, 1.05F, 1.05F, 1.0F, -1);
            shake(level, p, 16.0D, 0.80F, 0.18F);
            dealDamage(level, player, p.add(0.0D, 1.0D, 0.0D), 2.4D, 2.5D,
                    ActiveSkillDamage.spell(player, 0.95D), 0.15D, 0.35D, 0.35F, true);
        });
        schedule(10, () -> {
            Vec3 p = origin.add(fwd.scale(5.0D));
            level.playSound(null, p.x, p.y, p.z, SoundEvents.SILVERFISH_HURT, SoundSource.PLAYERS, 0.8F, 0.5F);
            sendBbVfx(level, "vfx_blood_spike_m.bbmodel", "skill", p, 0.0D, yaw, 1.05F, 1.15F, 1.0F, -1);
            shake(level, p, 20.0D, 1.25F, 0.22F);
            dealDamage(level, player, p.add(0.0D, 1.0D, 0.0D), 3.0D, 3.0D,
                    ActiveSkillDamage.spell(player, 1.25D), 0.18D, 0.50D, 0.35F, true);
        });
        schedule(16, () -> {
            Vec3 p = origin.add(fwd.scale(7.6D));
            level.playSound(null, p.x, p.y, p.z, SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 0.8F, 2.0F);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.1F, 0.7F);
            sendBbVfx(level, "vfx_blood_spike_b.bbmodel", "skill", p, 0.0D, yaw, 1.08F, 1.35F, 1.0F, -1);
            sendFlipbook(level, "vfx_blood_rupture", 5, "skill", p, 0.0D, yaw, 1.0F, 12, 2.96F, -1, "");
            spawnBloodRingExpand(level, p);
            shake(level, p, 26.0D, 1.85F, 0.32F);
            dealDamage(level, player, p.add(0.0D, 1.2D, 0.0D), 4.2D, 3.5D,
                    ActiveSkillDamage.spell(player, 1.75D), 0.25D, 0.65D, 0.35F, true);
        });
        schedule(26, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    /** 5. Bloodborne Scythe (Epic): True 144Hz centered spinning scythe + clean forward bigslash1 (40% lifesteal). */
    public static void castScythe(ServerPlayer player, ServerLevel level) {
        PLAYER_STANCE.put(player.getUUID(), Stance.SCYTHE);
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.SWEEPING_EDGE, 0.05F);
        float yaw = player.getYRot();
        Vec3 c = SkillGrounding.playerFloor(level, player);
        Vec3 fwd = flatLook(player);
        player.setDeltaMovement(fwd.x * 0.45D, 0.05D, fwd.z * 0.45D);
        player.hurtMarked = true;

        String spinKey = "bv_scythe:" + player.getUUID();
        level.playSound(null, c.x, c.y, c.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.8F, 0.9F);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.45F, 1.6F);
        sendBbVfx(level, "vfx_bloodborne_scythe_spin.bbmodel", "skill1",
                c, 1.05D, yaw, 0.68F, 0.65F, 1.0F, player.getId(), false, spinKey);

        // Single centered sweeping crimson slash at exact SWEEPING_EDGE contact (+4t)!
        schedule(4, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 slashPos = forwardPos(player, 1.35D, 1.08D);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "bigslash1", slashPos, 0.0D, player.getYRot(), 1.22F, 2, -1);
            spawnRing(level, forwardPos(player, 0.4D, 0.2D), 3.6D, 16, 3, BLOOD_RING);
            level.playSound(null, slashPos.x, slashPos.y, slashPos.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 0.68F);
            level.playSound(null, slashPos.x, slashPos.y, slashPos.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 1.35F);
            shake(level, slashPos, 24.0D, 1.65F, 0.28F);
            dealDamage(level, player, forwardPos(player, 2.0D, 1.1D), 4.5D, 2.5D,
                    ActiveSkillDamage.hybrid(player, 1.25D, 0.65D), 0.60D, 0.24D, 0.40F, true);
        });

        // Swap smoothly to resting scythe after spin finishes (no overlap!)
        schedule(13, () -> {
            stopBbVfx(level, spinKey, player.position());
            if (player.isAlive()) {
                sendBbVfx(level, "vfx_bloodborne_scythe.bbmodel", "idle",
                        player.position(), 1.35D, player.getYRot(), 0.48F, 1.5F, 1.0F, player.getId(), true, spinKey);
            }
        });
        schedule(22, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    /** 6. Bloodmoon Combo (Legendary): Synced 3-stage combo (RUSHING_TEMPO1 -> GRASPING_SPIRAL_FIRST -> THE_GUILLOTINE). */
    public static void castBloodmoonCombo(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);

        // Stage 1 (t=0): RUSHING_TEMPO1 -> chest-height cross slash at +3t
        SkillPhaseAnimator.playPhase(player, token, Animations.RUSHING_TEMPO1, 0.05F);
        schedule(3, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 p1 = forwardPos(player, 0.5D, 1.12D);
            float y1 = player.getYRot();
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "left-right-diag", p1, 0.0D, y1, 1.08F, 2, -1);
            sendFlipbook(level, "vfx_bloodmoon_slash", 8, "right-left-diag", p1, 0.0D, y1, 1.08F, 2, -1);
            level.playSound(null, p1.x, p1.y, p1.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.85F, 0.72F);
            level.playSound(null, p1.x, p1.y, p1.z, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.65F, 1.4F);
            shake(level, p1, 14.0D, 0.70F, 0.14F);
            dealDamage(level, player, forwardPos(player, 1.8D, 1.1D), 3.2D, 2.2D,
                    ActiveSkillDamage.hybrid(player, 0.75D, 0.35D), 0.25D, 0.08D, 0.40F, true);
        });

        // Stage 2 (t=12): GRASPING_SPIRAL_FIRST -> forward lunge + crimson thrust at +6t (t=18)
        schedule(12, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.GRASPING_SPIRAL_FIRST, 0.05F);
            Vec3 fwd = flatLook(player);
            player.setDeltaMovement(fwd.x * 0.72D, -0.04D, fwd.z * 0.72D);
            player.hurtMarked = true;
            schedule(6, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                Vec3 p2 = forwardPos(player, 2.0D, 1.12D);
                sendFlipbook(level, "vfx_bloodmoon_thrust", 7, "skill", p2, 0.0D, player.getYRot(), 1.18F, 2, -1);
                level.playSound(null, p2.x, p2.y, p2.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.85F, 1.0F);
                shake(level, p2, 16.0D, 0.95F, 0.16F);
                dealDamage(level, player, p2, 3.2D, 2.2D,
                        ActiveSkillDamage.hybrid(player, 0.95D, 0.42D), 0.48D, 0.12D, 0.40F, true);
            });
        });

        // Stage 3 (t=26): THE_GUILLOTINE -> exact contact +14t (t=40) with centered bigslash2 + blood rupture!
        schedule(26, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.THE_GUILLOTINE, 0.06F);
            Vec3 fwd = flatLook(player);
            player.setDeltaMovement(fwd.x * 0.35D, 0.28D, fwd.z * 0.35D);
            player.hurtMarked = true;
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.85F, 1.1F);

            schedule(14, () -> {
                if (!SkillPhaseAnimator.isActive(player, token)) return;
                float yaw = player.getYRot();
                Vec3 slam = forwardPos(player, 2.0D, 0.0D);
                sendFlipbook(level, "vfx_bloodmoon_slash", 8, "bigslash2", slam.add(0.0D, 1.15D, 0.0D), 0.0D, yaw, 1.35F, 2, -1);
                sendFlipbook(level, "vfx_blood_rupture", 5, "skill", slam, 0.0D, yaw, 1.05F, 12, 2.96F, -1, "");
                spawnBloodRingExpand(level, slam);
                level.playSound(null, slam.x, slam.y, slam.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.1F, 0.72F);
                shake(level, slam, 24.0D, 1.85F, 0.32F);
                dealDamage(level, player, slam.add(0.0D, 1.1D, 0.0D), 4.6D, 2.6D,
                        ActiveSkillDamage.hybrid(player, 1.35D, 0.70D), 0.65D, 0.30D, 0.40F, true);
            });
        });

        schedule(50, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
    }

    /** 7. Vampiric Surge (Legendary): Blood Moon ritual (BIPED_KNEEL -> THE_GUILLOTINE) + 50% lifesteal nova. */
    public static void castVampiricSurge(ServerPlayer player, ServerLevel level) {
        long token = SkillPhaseAnimator.begin(player);
        SkillPhaseAnimator.playPhase(player, token, Animations.BIPED_KNEEL, 0.10F);

        Vec3 c = SkillGrounding.playerFloor(level, player);
        float yaw = player.getYRot();
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 1, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 0, false, false));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.85F, 0.95F);
        // Single 6-block crimson ritual 3D floor sigil during the Blood Moon invocation!
        sendCrossPackVfx(level, "bbmodels/awakened_cleric/divine_cathedral_vfx.bbmodel", "divine_sigil",
                c, 0.04D, yaw, 3.40F, 2.0F, 1.0F, -1, true,
                "bv_surge_sigil:" + player.getUUID(), "@tint:C81428|@show_only:all_sigill");
        sendBbVfx(level, "vfx_blood_transform.bbmodel", "transform", c, 0.0D, yaw, 1.0F, 1.5F, 1.0F, player.getId());
        sendBbVfx(level, "vfx_blood_meteor.bbmodel", "spawn", c.add(0.0D, 4.5D, 0.0D), 0.0D, yaw, 1.0F, 1.2F, 1.0F, -1);
        for (int b = 0; b < 4; b++) {
            double ang = b * Math.PI * 0.5D;
            Vec3 bp = c.add(Math.cos(ang) * 2.2D, 1.5D, Math.sin(ang) * 2.2D);
            sendBbVfx(level, "vfx_blood_bat.bbmodel", "loop", bp, 0.0D, (float) Math.toDegrees(ang), 1.0F, 2.8F, 1.1F, -1);
        }

        schedule(10, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            SkillPhaseAnimator.playPhase(player, token, Animations.THE_GUILLOTINE, 0.06F);
        });
        schedule(24, () -> {
            if (!SkillPhaseAnimator.isActive(player, token)) return;
            Vec3 ic = SkillGrounding.playerFloor(level, player);
            level.playSound(null, ic.x, ic.y, ic.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.4F, 0.7F);
            spawnBloodRingExpand(level, ic);
            emit(level, BLOOD_DUST, ic.x, ic.y + 0.9D, ic.z, 36, 1.3D, 0.8D, 1.3D, 0.0D);
            sendFlipbook(level, "vfx_blood_rupture", 5, "skill", ic, 0.0D, yaw, 1.2F, 12, 2.96F, -1, "");
            sendBbVfx(level, "vfx_blood_spike_b.bbmodel", "skill", ic.add(2.5D, 0.0D, 0.0D), 0.0D, 0.0F, 1.0F, 1.2F, 1.0F, -1);
            sendBbVfx(level, "vfx_blood_spike_b.bbmodel", "skill", ic.add(-2.5D, 0.0D, 0.0D), 0.0D, 180.0F, 1.0F, 1.2F, 1.0F, -1);
            shake(level, ic, 32.0D, 2.40F, 0.42F);
            dealDamage(level, player, ic.add(0.0D, 1.2D, 0.0D), 6.0D, 3.5D,
                    ActiveSkillDamage.spell(player, 2.25D), 0.85D, 0.40D, 0.50F, true);
        });
        schedule(36, () -> SkillPhaseAnimator.stopToIdle(player, token, SkillPhaseAnimator.IDLE_CUTOFF_TRANSITION));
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
