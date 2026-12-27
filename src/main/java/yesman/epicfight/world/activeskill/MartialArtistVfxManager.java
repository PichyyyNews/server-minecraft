package yesman.epicfight.world.activeskill;

import net.minecraft.core.Rotations;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import yesman.epicfight.api.utils.LevelUtil;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPCameraShake;
import yesman.epicfight.network.server.SPPlayBbModelVfx;
import yesman.epicfight.registry.entries.EpicFightItems;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Exact 1:1 port of Martial Artist v1.4 MythicMobs skills & mobs:
 * - Invisible Marker ArmorStand slots (HEAD / MAINHAND / OFFHAND) with exact poses & locked yaw
 * - Exact frame sequences including Deadly Squash fade-in -> hold -> drop -> fade-out
 * - Orbital stun crit particles on Deadly Squash hits
 * - Multi Strike player invisibility + root + micro-lunge on every punch + shadow afterimages
 * - Uppercut -> Double Strike combo aura chaining into Diving Strike
 * - Evasion 0.9s dodge window & Uppercut/Diving Strike fall immunity
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class MartialArtistVfxManager {
    // Exact custom_model_data IDs matching assets/epicfight/models/item/martial_artist_vfx.json
    public static final int[] AGILE_STRIKE = { 1, 2, 3, 4 };
    public static final int[] BASIC_STRIKE = { 5, 6, 7, 8, 9, 10 };
    public static final int[] BLUE_BASIC_STRIKE = { 11, 12, 13, 14, 15, 16 };
    public static final int[] BLUE_STRIKE = { 17, 18, 19, 20, 21, 22 };
    public static final int[] BLUE_STRIKE_SLASH = { 23, 24, 25, 26, 27, 28 };
    public static final int[] BLUE_UPPERCUT = { 29, 30, 31, 32, 33, 34 };
    public static final int[] DEADLY_SQUASH = { 35, 36, 37, 38 };
    public static final int[] DIVING_STRIKE_RUPTURE = { 39, 40, 41, 42, 43, 44 };
    public static final int[] EVASION = { 45, 46, 47, 48 };
    public static final int[] MULTI_STRIKE_1 = { 49, 50, 51, 52 };
    public static final int[] MULTI_STRIKE_2 = { 53, 54, 55, 56 };
    public static final int[] MULTI_STRIKE_3 = { 57, 58, 59, 60 };
    public static final int[] MULTI_STRIKE_4 = { 61, 62, 63, 64 };
    public static final int[] STRIKE = { 65, 66, 67, 68, 69, 70 };
    public static final int[] STRIKE_SLASH = { 71, 72, 73, 74, 75, 76 };
    public static final int[] UPPERCUT = { 77, 78, 79, 80, 81, 82 };

    // Exact frame timings relative to visible start (tick 0 = frame 1)
    private static final int[] TIMING_FAST_6 = { 0, 1, 2, 3, 4, 5 };         // remove at 6
    private static final int[] TIMING_STEP2_4 = { 0, 2, 4, 6 };              // remove at 8
    private static final int[] TIMING_STEP3_4 = { 0, 3, 6, 9 };              // remove at 12
    private static final int[] TIMING_RUPTURE = { 0, 12, 14, 16, 18, 20 };   // remove at 22

    // Deadly Squash palm: fade-in (4->3->2->1), hold on drop & ground, fade-out (2->3->4), remove at 40
    private static final int[] PALM_FRAMES = { 38, 37, 36, 35, 36, 37, 38 };
    private static final int[] PALM_TIMING = { 0, 2, 4, 6, 34, 36, 38 };

    private static final List<ActiveVfx> ACTIVE_VFX = new ArrayList<>();
    private static final List<ScheduledTask> TASKS = new ArrayList<>();
    private static final List<OrbitalEffect> ORBITALS = new ArrayList<>();
    private static final Map<UUID, Long> EVASION_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FALL_IMMUNE_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> UPPERCUT_COMBO_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SKILL_LOCK_UNTIL = new ConcurrentHashMap<>();

    public static boolean isServerLocked(ServerPlayer player) {
        Long until = SKILL_LOCK_UNTIL.get(player.getUUID());
        if (until == null) return false;
        long now = player.level().getGameTime();
        if (now > until || (until - now) > 200L) {
            SKILL_LOCK_UNTIL.remove(player.getUUID());
            return false;
        }
        return true;
    }

    public static void clearPlayerLocks(UUID uuid) {
        SKILL_LOCK_UNTIL.remove(uuid);
        FALL_IMMUNE_UNTIL.remove(uuid);
        UPPERCUT_COMBO_UNTIL.remove(uuid);
    }

    private MartialArtistVfxManager() {}

    private static final class ActiveVfx {
        final ArmorStand entity;
        final EquipmentSlot slot;
        final float yaw;
        final int[] frames;
        final int[] frameTicks;
        final int removeAtTick;
        int tick = 0;

        ActiveVfx(ArmorStand entity, EquipmentSlot slot, float yaw, int[] frames, int[] frameTicks, int removeAtTick) {
            this.entity = entity;
            this.slot = slot;
            this.yaw = yaw;
            this.frames = frames;
            this.frameTicks = frameTicks;
            this.removeAtTick = removeAtTick;
        }

        boolean step() {
            if (this.entity.isRemoved() || !this.entity.isAlive()) {
                return true;
            }
            this.tick++;
            if (this.tick >= this.removeAtTick) {
                this.entity.discard();
                return true;
            }
            // Keep yaw strictly locked every tick so head/arms never drift
            this.entity.setYRot(this.yaw);
            this.entity.setYBodyRot(this.yaw);
            this.entity.yBodyRotO = this.yaw;
            this.entity.setYHeadRot(this.yaw);
            this.entity.yHeadRotO = this.yaw;

            for (int i = 0; i < this.frameTicks.length && i < this.frames.length; i++) {
                if (this.tick == this.frameTicks[i]) {
                    this.entity.setItemSlot(this.slot, makeVfxStack(this.frames[i]));
                }
            }
            return false;
        }
    }

    private static final class ScheduledTask {
        int ticksLeft;
        final Runnable action;

        ScheduledTask(int ticksLeft, Runnable action) {
            this.ticksLeft = ticksLeft;
            this.action = action;
        }
    }

    private static final class OrbitalEffect {
        final ServerLevel level;
        final LivingEntity target;
        int ticksLeft;
        int tick = 0;
        final double radius;
        final double yOffset;

        OrbitalEffect(ServerLevel level, LivingEntity target, int durationTicks, double radius, double yOffset) {
            this.level = level;
            this.target = target;
            this.ticksLeft = durationTicks;
            this.radius = radius;
            this.yOffset = yOffset;
        }

        boolean step() {
            if (!this.target.isAlive() || this.target.isRemoved() || this.ticksLeft <= 0) {
                return true;
            }
            this.tick++;
            this.ticksLeft--;
            double angle = (this.tick % 16) * (Math.PI * 2.0D / 16.0D);
            double px = this.target.getX() + Math.cos(angle) * this.radius;
            double py = this.target.getY() + this.yOffset;
            double pz = this.target.getZ() + Math.sin(angle) * this.radius;
            this.level.sendParticles(ParticleTypes.CRIT, px, py, pz, 2, 0.0D, 0.0D, 0.0D, 0.0D);
            return false;
        }
    }

    private static ItemStack makeVfxStack(int cmd) {
        ItemStack stack = new ItemStack(EpicFightItems.MARTIAL_ARTIST_VFX.get());
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(cmd));
        return stack;
    }

    public static void playSound(ServerLevel level, double x, double y, double z, String name, float volume, float pitch) {
        ResourceLocation id = EpicFightMod.identifier("martial_artist." + name);
        level.playSound(null, x, y, z, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, volume, pitch);
    }

    private static ArmorStand spawnStandVfx(
            ServerLevel level,
            Vec3 pos,
            float yaw,
            EquipmentSlot slot,
            float rightArmZ,
            float leftArmZ,
            int[] frames,
            int[] frameTicks,
            int removeAtTick
    ) {
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        if (stand == null) return null;

        stand.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
        stand.setHeadPose(new Rotations(0.0F, 0.0F, 0.0F));
        stand.setRightArmPose(new Rotations(0.0F, 0.0F, rightArmZ));
        stand.setLeftArmPose(new Rotations(0.0F, 0.0F, leftArmZ));
        CompoundTag nbt = new CompoundTag();
        stand.saveWithoutId(nbt);
        nbt.putBoolean("Marker", true);
        nbt.putBoolean("Invisible", true);
        nbt.putBoolean("Invulnerable", true);
        nbt.putBoolean("NoGravity", true);
        nbt.putBoolean("Silent", true);
        nbt.putBoolean("NoBasePlate", true);
        nbt.putBoolean("ShowArms", true);
        ListTag rot = new ListTag();
        rot.add(FloatTag.valueOf(yaw));
        rot.add(FloatTag.valueOf(0.0F));
        nbt.put("Rotation", rot);
        stand.load(nbt);

        stand.setYRot(yaw);
        stand.setYBodyRot(yaw);
        stand.yBodyRotO = yaw;
        stand.setYHeadRot(yaw);
        stand.yHeadRotO = yaw;
        stand.setInvisible(true);
        stand.setInvulnerable(true);
        stand.setNoGravity(true);
        stand.setSilent(true);
        stand.setNoBasePlate(true);
        stand.setShowArms(true);
        stand.setItemSlot(slot, makeVfxStack(frames[0]));
        level.addFreshEntity(stand);

        synchronized (ACTIVE_VFX) {
            ACTIVE_VFX.add(new ActiveVfx(stand, slot, yaw, frames, frameTicks, removeAtTick));
        }
        return stand;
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

    private static Vec3 flatLook(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0D, look.z);
        return flat.lengthSqr() > 1.0E-4D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static Vec3 rightVec(Vec3 flatLook, double sideOffset) {
        return new Vec3(-flatLook.z * sideOffset, 0.0D, flatLook.x * sideOffset);
    }

    private static Vec3 forwardPos(ServerPlayer player, double forward, double yOffset, double sideOffset) {
        Vec3 fwd = flatLook(player);
        Vec3 floor = SkillGrounding.playerFloor((ServerLevel) player.level(), player);
        return floor.add(fwd.scale(forward)).add(rightVec(fwd, sideOffset)).add(0.0D, yOffset, 0.0D);
    }

    private static void dealAreaDamage(ServerLevel level, ServerPlayer player, Vec3 center, double radiusH, double radiusV, float dmg, double kbH, double kbV) {
        dealAreaDamage(level, player, center, radiusH, radiusV, dmg, kbH, kbV, 0.0F);
    }

    private static void dealAreaDamage(ServerLevel level, ServerPlayer player, Vec3 center, double radiusH, double radiusV, float dmg, double kbH, double kbV, float burnSec) {
        AABB box = new AABB(center.x - radiusH, center.y - radiusV, center.z - radiusH, center.x + radiusH, center.y + radiusV, center.z + radiusH);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
            target.hurt(player.damageSources().playerAttack(player), dmg);
            if (burnSec > 0.0F) {
                target.igniteForSeconds(burnSec);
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

    private static void fracture(ServerLevel level, ServerPlayer player, Vec3 pos, double radius) {
        // Disabled per user request: no Epic Fight ground fracture blocks on imported pack skills.
    }

    private static void shake(ServerLevel level, Vec3 pos, double range, float intensity, float durationSec) {
        SPCameraShake.broadcast(level, pos, range, intensity, durationSec);
    }

    /** Triggers shader-safe GroundedLightPoolRenderer VFX + bouncing sparks (keeps original 3D MA models 100% untouched). */
    private static void sendGroundVfx(ServerLevel level, String tag, Vec3 pos, float yaw, float durationSec) {
        SPPlayBbModelVfx pkt = new SPPlayBbModelVfx(
                "ma_vfx/" + tag, "ground", pos.x, pos.y, pos.z, 0.0D,
                yaw, 1.0F, durationSec, 1.0F, -1, 0, 1, "", -1.0F, true, ""
        );
        double rSq = 64.0D * 64.0D;
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(pos.x, pos.y, pos.z) <= rSq) {
                EpicFightNetworkManager.sendToPlayer(pkt, viewer);
            }
        }
    }

    // ==================== 7 MARTIAL ARTIST SKILLS (1:1 from MythicMobs YAML) ====================

    public static void castEvasion(ServerPlayer player, ServerLevel level) {
        EVASION_UNTIL.put(player.getUUID(), level.getGameTime() + 18L);
        Vec3 fwd = flatLook(player);
        player.setDeltaMovement(-fwd.x * 0.65D, 0.14D, -fwd.z * 0.65D);
        player.hurtMarked = true;
        playSound(level, player.getX(), player.getY(), player.getZ(), "evasion", 1.0F, 1.0F);
        shake(level, player.position(), 8.0D, 0.40F, 0.12F);
        Vec3 evFloor = SkillGrounding.playerFloor(level, player);
        sendGroundVfx(level, "evasion", evFloor, player.getYRot(), 0.65F);
        spawnStandVfx(level, evFloor, player.getYRot(), EquipmentSlot.HEAD, 0.0F, 0.0F, EVASION, TIMING_STEP3_4, 12);
    }

    public static void castDoubleStrike(ServerPlayer player, ServerLevel level) {
        // Uppercut combo aura: chains directly into Diving Strike!
        Long comboUntil = UPPERCUT_COMBO_UNTIL.get(player.getUUID());
        if (comboUntil != null && level.getGameTime() <= comboUntil) {
            UPPERCUT_COMBO_UNTIL.remove(player.getUUID());
            castDivingStrike(player, level);
            return;
        }

        // Hit 1: Red slash (f=5, y=0.2, side=0.3) + Red hit (f=3) at delay 3
        float yaw1 = player.getYRot();
        playSound(level, player.getX(), player.getY(), player.getZ(), "small_swing", 1.0F, 1.0F);
        spawnStandVfx(level, forwardPos(player, 5.0D, 0.2D, 0.3D), yaw1, EquipmentSlot.MAINHAND, 0.0F, 0.0F, STRIKE_SLASH, TIMING_FAST_6, 6);
        schedule(3, () -> {
            if (!player.isAlive()) return;
            Vec3 hitPos = forwardPos(player, 3.0D, 0.0D, 0.0D);
            playSound(level, player.getX(), player.getY(), player.getZ(), "small_punch", 1.0F, 1.0F);
            spawnStandVfx(level, hitPos, player.getYRot(), EquipmentSlot.MAINHAND, 0.0F, 0.0F, BASIC_STRIKE, TIMING_FAST_6, 6);
            sendGroundVfx(level, "red_strike", hitPos, player.getYRot(), 0.55F);
            shake(level, hitPos, 10.0D, 0.45F, 0.10F);
            dealAreaDamage(level, player, hitPos.add(0.0D, 1.0D, 0.0D), 2.1D, 1.5D,
                    ActiveSkillDamage.melee(player, 0.45D), 0.25D, 0.08D, 2.5F);
        });

        // Hit 2 (delay 5): Blue slash (f=5, y=-0.2, side=-0.7, RightArm Z=180) + Blue hit (f=3) at +3
        schedule(5, () -> {
            if (!player.isAlive()) return;
            float yaw2 = player.getYRot();
            playSound(level, player.getX(), player.getY(), player.getZ(), "small_swing", 1.0F, 1.0F);
            spawnStandVfx(level, forwardPos(player, 5.0D, -0.2D, -0.7D), yaw2, EquipmentSlot.MAINHAND, 180.0F, 0.0F, BLUE_STRIKE_SLASH, TIMING_FAST_6, 6);
            schedule(3, () -> {
                if (!player.isAlive()) return;
                Vec3 hitPos = forwardPos(player, 3.0D, 0.0D, 0.0D);
                playSound(level, player.getX(), player.getY(), player.getZ(), "small_punch", 1.0F, 1.0F);
                spawnStandVfx(level, hitPos, player.getYRot(), EquipmentSlot.MAINHAND, 0.0F, 0.0F, BLUE_BASIC_STRIKE, TIMING_FAST_6, 6);
                sendGroundVfx(level, "blue_strike", hitPos, player.getYRot(), 0.55F);
                shake(level, hitPos, 10.0D, 0.60F, 0.12F);
                dealAreaDamage(level, player, hitPos.add(0.0D, 1.0D, 0.0D), 2.2D, 1.5D,
                        ActiveSkillDamage.melee(player, 0.75D), 0.35D, 0.12D);
            });
        });
    }

    public static void castAgileStrike(ServerPlayer player, ServerLevel level) {
        Vec3 fwd = flatLook(player);
        player.setDeltaMovement(fwd.x * 1.45D, 0.05D, fwd.z * 1.45D);
        player.hurtMarked = true;
        playSound(level, player.getX(), player.getY(), player.getZ(), "agile_strike_dash", 1.0F, 1.0F);
        schedule(4, () -> {
            if (!player.isAlive()) return;
            spawnStandVfx(level, SkillGrounding.playerFloor(level, player), player.getYRot(), EquipmentSlot.MAINHAND, 0.0F, 0.0F, AGILE_STRIKE, TIMING_STEP2_4, 8);
        });
        schedule(5, () -> {
            if (!player.isAlive()) return;
            Vec3 hitPos = forwardPos(player, 2.5D, 0.0D, 0.0D);
            playSound(level, player.getX(), player.getY(), player.getZ(), "big_punch", 1.0F, 1.0F);
            spawnStandVfx(level, hitPos, player.getYRot(), EquipmentSlot.MAINHAND, 0.0F, 0.0F, BLUE_STRIKE, TIMING_FAST_6, 6);
            sendGroundVfx(level, "agile_dash", hitPos, player.getYRot(), 0.65F);
            fracture(level, player, hitPos, 1.8D);
            shake(level, hitPos, 14.0D, 0.95F, 0.18F);
            dealAreaDamage(level, player, hitPos.add(0.0D, 1.0D, 0.0D), 2.3D, 2.5D,
                    ActiveSkillDamage.melee(player, 1.50D), 1.05D, 0.35D);
        });
    }

    public static void castUppercut(ServerPlayer player, ServerLevel level) {
        long now = level.getGameTime();
        UPPERCUT_COMBO_UNTIL.put(player.getUUID(), now + 40L);
        FALL_IMMUNE_UNTIL.put(player.getUUID(), now + 45L);
        Vec3 fwd = flatLook(player);
        player.setDeltaMovement(fwd.x * 0.25D, 0.72D, fwd.z * 0.25D);
        player.hurtMarked = true;
        playSound(level, player.getX(), player.getY(), player.getZ(), "uppercut_swing", 1.0F, 1.0F);
        spawnStandVfx(level, SkillGrounding.playerFloor(level, player), player.getYRot(), EquipmentSlot.MAINHAND, 0.0F, 0.0F, UPPERCUT, TIMING_FAST_6, 6);
        schedule(4, () -> {
            if (!player.isAlive()) return;
            playSound(level, player.getX(), player.getY(), player.getZ(), "small_punch", 1.0F, 1.0F);
            playSound(level, player.getX(), player.getY(), player.getZ(), "uppercut_punch", 1.5F, 1.0F);
            Vec3 hitPos = forwardPos(player, 1.0D, 2.0D, 0.0D);
            spawnStandVfx(level, hitPos, player.getYRot(), EquipmentSlot.HEAD, 0.0F, 0.0F, STRIKE, TIMING_FAST_6, 6);
            sendGroundVfx(level, "uppercut", forwardPos(player, 1.6D, 0.0D, 0.0D), player.getYRot(), 0.68F);
            fracture(level, player, forwardPos(player, 1.6D, 0.0D, 0.0D), 2.0D);
            shake(level, hitPos, 16.0D, 1.20F, 0.22F);
            dealAreaDamage(level, player, forwardPos(player, 2.0D, 1.0D, 0.0D), 2.2D, 2.2D,
                    ActiveSkillDamage.melee(player, 1.50D), 0.12D, 0.85D, 3.0F);
        });
    }

    /** Public helper used by CoreSkillVfxManager (Rising Rush) to spawn a fiery forward-tilted uppercut burst at an arbitrary world position. */
    public static void spawnUppercutBurst(ServerLevel level, ServerPlayer player, Vec3 groundPos, float yaw, double dmgRatio) {
        playSound(level, groundPos.x, groundPos.y, groundPos.z, "uppercut_punch", 1.1F, 1.05F);
        ArmorStand up = spawnStandVfx(level, groundPos.add(0.0D, 0.85D, 0.0D), yaw, EquipmentSlot.MAINHAND, 0.0F, 0.0F, UPPERCUT, TIMING_FAST_6, 6);
        if (up != null) {
            // Tilt forward horizontally so the uppercut wave shoots straight ahead!
            up.setRightArmPose(new Rotations(85.0F, 0.0F, 0.0F));
        }
        ArmorStand st = spawnStandVfx(level, groundPos.add(0.0D, 1.15D, 0.0D), yaw, EquipmentSlot.HEAD, 0.0F, 0.0F, STRIKE, TIMING_FAST_6, 6);
        if (st != null) {
            st.setHeadPose(new Rotations(75.0F, 0.0F, 0.0F));
        }
        sendGroundVfx(level, "uppercut", groundPos, yaw, 0.65F);
        dealAreaDamage(level, player, groundPos.add(0.0D, 1.0D, 0.0D), 2.3D, 2.4D,
                ActiveSkillDamage.melee(player, dmgRatio), 0.18D, 0.72D, 3.0F);
    }

    public static void castDivingStrike(ServerPlayer player, ServerLevel level) {
        FALL_IMMUNE_UNTIL.put(player.getUUID(), level.getGameTime() + 45L);
        Vec3 fwd = flatLook(player);
        player.setDeltaMovement(fwd.x * 0.90D, -0.95D, fwd.z * 0.90D);
        player.hurtMarked = true;
        schedule(2, () -> {
            if (!player.isAlive()) return;
            // Slam nearby enemies downward
            AABB pullBox = player.getBoundingBox().inflate(4.0D);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, pullBox, ent -> ent != player && ent.isAlive())) {
                e.push(0.0D, -0.55D, 0.0D);
                e.hurtMarked = true;
            }
            playSound(level, player.getX(), player.getY(), player.getZ(), "diving_strike_swing", 1.0F, 1.0F);
            spawnStandVfx(level, SkillGrounding.playerFloor(level, player), player.getYRot(), EquipmentSlot.MAINHAND, 0.0F, 0.0F, BLUE_UPPERCUT, TIMING_FAST_6, 6);
        });
        schedule(6, () -> {
            if (!player.isAlive()) return;
            Vec3 impact = SkillGrounding.playerFloor(level, player);
            float yaw = player.getYRot();
            playSound(level, impact.x, impact.y, impact.z, "diving_strike_smash", 1.5F, 1.0F);
            spawnStandVfx(level, impact, yaw, EquipmentSlot.OFFHAND, 0.0F, 0.0F, BLUE_STRIKE, TIMING_FAST_6, 6);
            spawnStandVfx(level, impact, yaw, EquipmentSlot.OFFHAND, 0.0F, 0.0F, DIVING_STRIKE_RUPTURE, TIMING_RUPTURE, 22);
            sendGroundVfx(level, "dive_slam", impact, yaw, 1.15F);
            fracture(level, player, impact, 3.8D);
            shake(level, impact, 24.0D, 1.85F, 0.32F);
            dealAreaDamage(level, player, impact, 4.0D, 2.5D,
                    ActiveSkillDamage.melee(player, 1.55D), 0.25D, -0.45D, 3.5F);
        });
    }

    public static void castDeadlySquash(ServerPlayer player, ServerLevel level) {
        Vec3 origin = forwardPos(player, 5.0D, 0.0D, 0.0D);
        float yaw = player.getYRot();
        schedule(10, () -> {
            if (!player.isAlive()) return;
            playSound(level, player.getX(), player.getY(), player.getZ(), "deadly_squash_swing", 1.0F, 1.0F);
        });
        // Giant palm: fade-in (4->3->2->1), hover at +5Y, drop fast at tick 13, hold on ground, fade-out (2->3->4)
        ArmorStand palm = spawnStandVfx(
                level,
                origin.add(0.0D, 5.0D, 0.0D),
                yaw,
                EquipmentSlot.MAINHAND,
                0.0F, 0.0F,
                PALM_FRAMES,
                PALM_TIMING,
                40
        );
        if (palm != null) {
            for (int t = 13; t <= 16; t++) {
                final double yTarget = origin.y + Math.max(0.0D, 5.0D - (t - 12) * 1.25D);
                schedule(t, () -> {
                    if (palm.isAlive()) {
                        palm.setPos(origin.x, yTarget, origin.z);
                    }
                });
            }
        }
        schedule(15, () -> {
            if (!player.isAlive()) return;
            spawnStandVfx(level, origin.add(0.0D, -1.0D, 0.0D), yaw, EquipmentSlot.OFFHAND, 0.0F, 0.0F, STRIKE, TIMING_FAST_6, 6);
        });
        schedule(20, () -> {
            if (!player.isAlive()) return;
            playSound(level, origin.x, origin.y, origin.z, "deadly_squash_punch", 1.0F, 1.0F);
        });
        schedule(22, () -> {
            if (!player.isAlive()) return;
            playSound(level, origin.x, origin.y, origin.z, "deadly_squash_smash", 1.0F, 1.0F);
            sendGroundVfx(level, "palm_slam", origin, yaw, 1.25F);
            fracture(level, player, origin, 5.0D);
            shake(level, origin, 30.0D, 2.40F, 0.42F);
            AABB area = new AABB(origin.x - 5.0D, origin.y - 2.0D, origin.z - 5.0D, origin.x + 5.0D, origin.y + 3.5D, origin.z + 5.0D);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, e -> e != player && e.isAlive())) {
                target.hurt(player.damageSources().playerAttack(player), ActiveSkillDamage.melee(player, 1.55D));
                target.igniteForSeconds(4.0F);
                SkillCrowdControl.applyStun(target, StunType.KNOCKDOWN, 40);
                target.push(0.0D, -0.5D, 0.0D);
                target.hurtMarked = true;
                synchronized (ORBITALS) {
                    ORBITALS.add(new OrbitalEffect(level, target, 60, 0.5D, 2.5D));
                }
            }
        });
    }

    public static void castMultiStrike(ServerPlayer player, ServerLevel level) {
        // Match MythicMobs: root player + hide player + lock other skills/attacks during Multi Strike!
        SKILL_LOCK_UNTIL.put(player.getUUID(), level.getGameTime() + 70L);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 70, 4, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 70, 0, false, false));

        int[] delays = { 0, 4, 4, 4, 3, 3, 3, 3, 3, 3, 2, 2, 2, 2 };
        int elapsed = 0;
        for (int i = 0; i < delays.length; i++) {
            elapsed += delays[i];
            final boolean isRed = (i % 2 == 0);
            final int tStart = elapsed;
            schedule(tStart, () -> {
                if (!player.isAlive()) return;
                Vec3 fwd = flatLook(player);
                player.setDeltaMovement(fwd.x * 0.15D, 0.0D, fwd.z * 0.15D);
                player.hurtMarked = true;
                float yaw = player.getYRot();
                if (isRed) {
                    spawnStandVfx(level, forwardPos(player, 4.0D, 0.2D, 0.3D), yaw, EquipmentSlot.OFFHAND, 0.0F, 0.0F, UPPERCUT, TIMING_FAST_6, 6);
                } else {
                    spawnStandVfx(level, forwardPos(player, 4.0D, -0.2D, -0.7D), yaw, EquipmentSlot.OFFHAND, 0.0F, 180.0F, BLUE_UPPERCUT, TIMING_FAST_6, 6);
                }
            });
            schedule(tStart + 3, () -> {
                if (!player.isAlive()) return;
                float yaw = player.getYRot();
                playSound(level, player.getX(), player.getY(), player.getZ(), "multi_strike_small", 0.8F, 1.0F);
                spawnStandVfx(level, forwardPos(player, 5.0D, 0.0D, 0.0D), yaw, EquipmentSlot.MAINHAND, 0.0F, 0.0F, isRed ? STRIKE : BLUE_STRIKE, TIMING_FAST_6, 6);
                sendGroundVfx(level, isRed ? "red_strike" : "blue_strike", forwardPos(player, 2.8D, 0.0D, 0.0D), yaw, 0.40F);
                spawnStandVfx(level, forwardPos(player, 1.2D, 0.0D, 0.0D), yaw, EquipmentSlot.HEAD, 0.0F, 0.0F, isRed ? MULTI_STRIKE_1 : MULTI_STRIKE_2, TIMING_STEP2_4, 8);
                shake(level, player.position(), 12.0D, 0.35F, 0.08F);
                dealAreaDamage(level, player, forwardPos(player, 3.0D, 1.0D, 0.0D), 2.2D, 1.8D,
                        ActiveSkillDamage.melee(player, 0.28D), 0.10D, 0.0D, isRed ? 2.5F : 0.0F);
            });
        }

        // Backstep shadow 3
        final int tBack = elapsed + 10;
        schedule(tBack, () -> {
            if (!player.isAlive()) return;
            Vec3 fwd = flatLook(player);
            player.setDeltaMovement(-fwd.x * 0.75D, 0.05D, -fwd.z * 0.75D);
            player.hurtMarked = true;
        });
        schedule(tBack + 3, () -> {
            if (!player.isAlive()) return;
            playSound(level, player.getX(), player.getY(), player.getZ(), "big_swing", 0.9F, 1.0F);
            spawnStandVfx(level, forwardPos(player, 1.2D, 0.0D, 0.0D), player.getYRot(), EquipmentSlot.HEAD, 0.0F, 0.0F, MULTI_STRIKE_3, TIMING_STEP2_4, 8);
        });

        // Final massive punch shadow 4
        final int tFin = tBack + 10;
        schedule(tFin, () -> {
            if (!player.isAlive()) return;
            Vec3 fwd = flatLook(player);
            float yaw = player.getYRot();
            player.setDeltaMovement(fwd.x * 0.85D, 0.05D, fwd.z * 0.85D);
            player.hurtMarked = true;
            spawnStandVfx(level, forwardPos(player, 4.0D, -0.2D, -0.7D), yaw, EquipmentSlot.OFFHAND, 0.0F, 180.0F, BLUE_UPPERCUT, TIMING_FAST_6, 6);
            spawnStandVfx(level, forwardPos(player, 4.0D, 0.2D, 0.3D), yaw, EquipmentSlot.OFFHAND, 0.0F, 0.0F, UPPERCUT, TIMING_FAST_6, 6);
        });
        schedule(tFin + 3, () -> {
            if (!player.isAlive()) return;
            float yaw = player.getYRot();
            playSound(level, player.getX(), player.getY(), player.getZ(), "multi_strike_final_punch", 1.1F, 1.0F);
            spawnStandVfx(level, forwardPos(player, 1.2D, 0.0D, 0.0D), yaw, EquipmentSlot.HEAD, 0.0F, 0.0F, MULTI_STRIKE_4, TIMING_STEP2_4, 8);
            spawnStandVfx(level, forwardPos(player, 5.0D, 0.0D, 0.0D), yaw, EquipmentSlot.MAINHAND, 0.0F, 0.0F, BLUE_STRIKE, TIMING_FAST_6, 6);
            spawnStandVfx(level, forwardPos(player, 6.0D, 0.0D, 0.0D), yaw, EquipmentSlot.MAINHAND, 0.0F, 0.0F, STRIKE, TIMING_FAST_6, 6);
            sendGroundVfx(level, "multi_fin", forwardPos(player, 3.0D, 0.0D, 0.0D), yaw, 1.15F);
            fracture(level, player, forwardPos(player, 3.0D, 0.0D, 0.0D), 3.6D);
            shake(level, player.position(), 26.0D, 2.20F, 0.38F);
            dealAreaDamage(level, player, forwardPos(player, 3.0D, 1.0D, 0.0D), 3.2D, 2.6D,
                    ActiveSkillDamage.melee(player, 1.40D), 1.2D, 0.25D, 4.0F);
        });
    }

    // ==================== EVENT HOOKS ====================

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        synchronized (ACTIVE_VFX) {
            Iterator<ActiveVfx> it = ACTIVE_VFX.iterator();
            while (it.hasNext()) {
                if (it.next().step()) {
                    it.remove();
                }
            }
        }
        synchronized (ORBITALS) {
            Iterator<OrbitalEffect> it = ORBITALS.iterator();
            while (it.hasNext()) {
                if (it.next().step()) {
                    it.remove();
                }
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
        long now = player.level().getGameTime();
        Long evadeUntil = EVASION_UNTIL.get(player.getUUID());
        if (evadeUntil != null && now <= evadeUntil) {
            event.setCanceled(true);
            EVASION_UNTIL.remove(player.getUUID());
            if (player.level() instanceof ServerLevel sl) {
                playSound(sl, player.getX(), player.getY(), player.getZ(), "evasion", 1.15F, 1.15F);
                spawnStandVfx(sl, player.position(), player.getYRot(), EquipmentSlot.HEAD, 0.0F, 0.0F, EVASION, TIMING_STEP3_4, 12);
            }
            return;
        }
        Long fallUntil = FALL_IMMUNE_UNTIL.get(player.getUUID());
        if (fallUntil != null && now <= fallUntil && event.getSource().is(DamageTypeTags.IS_FALL)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isServerLocked(player)) {
            event.setCanceled(true);
        }
    }
}
