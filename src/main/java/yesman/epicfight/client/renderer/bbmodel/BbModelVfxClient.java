package yesman.epicfight.client.renderer.bbmodel;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import yesman.epicfight.main.EpicFightMod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Client-side manager that plays animated .bbmodel VFX in AFTER_ENTITIES (so particles render ON TOP of VFX):
 * - Scene-wide two-pass batching: ALL opaque cores first -> endBatch() -> ALL additive glow layers -> endBatch()
 * - True single-instance ModelEngine-style flipbooks (`prefix_1..N.bbmodel`): continuous bone animation + texture swap
 * - Timed `partvis` bone hiding (`hideBone` after `hideBoneAfterSec`)
 * - Smooth ModelEngine brightness fade (`15 -> 11 -> 7 -> 3`) over final 6 ticks (0.30s)
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class BbModelVfxClient {
    private static final List<Instance> ACTIVE = new ArrayList<>();

    private BbModelVfxClient() {}

    private static final class Instance {
        final ResourceLocation[] frameLocs;
        final String animation;
        double x, y, z;
        final double yOffset;
        float yaw;
        final float scale;
        final float durationSec;
        final float speed;
        final int followEntityId;
        final int frameCount;
        final int ticksPerFrame;
        final String hideBone;
        final float hideBoneAfterSec;
        final boolean fadeBrightness;
        final String effectKey;
        final float vx, vy, vz, accelPerTick;
        final long startMs;
        long posSyncMs;
        long stopMs = -1L;
        static final float STOP_FADE_SEC = 0.28F;

        Instance(ResourceLocation[] frameLocs, String animation, double x, double y, double z, double yOffset,
                 float yaw, float scale, float durationSec, float speed, int followEntityId,
                 int frameCount, int ticksPerFrame, String hideBone, float hideBoneAfterSec, boolean fadeBrightness,
                 String effectKey, float vx, float vy, float vz, float accelPerTick) {
            this.frameLocs = frameLocs;
            this.animation = animation;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yOffset = yOffset;
            this.yaw = yaw;
            this.scale = scale;
            this.durationSec = Math.max(0.05F, durationSec);
            this.speed = speed > 0.0F ? speed : 1.0F;
            this.followEntityId = followEntityId;
            this.frameCount = Math.max(1, frameCount);
            this.ticksPerFrame = Math.max(1, ticksPerFrame);
            this.hideBone = hideBone == null ? "" : hideBone;
            this.hideBoneAfterSec = hideBoneAfterSec;
            this.fadeBrightness = fadeBrightness;
            this.effectKey = effectKey == null ? "" : effectKey;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.accelPerTick = accelPerTick <= 0.0F ? 1.0F : accelPerTick;
            this.startMs = System.currentTimeMillis();
            this.posSyncMs = this.startMs;
        }

        double[] projectileOffset(float realElapsedSec) {
            if (this.vx == 0.0F && this.vy == 0.0F && this.vz == 0.0F) {
                return null;
            }
            float ticks = Math.max(0.0F, realElapsedSec * 20.0F);
            if (Math.abs(this.accelPerTick - 1.0F) < 1.0E-4F) {
                return new double[]{ this.vx * ticks, this.vy * ticks, this.vz * ticks };
            }
            // Exact tick-matched acceleration curve with fractional interpolation for 144Hz smoothness
            int whole = (int) Math.floor(ticks);
            float frac = ticks - whole;
            double ox = 0.0D, oy = 0.0D, oz = 0.0D;
            double cvx = this.vx, cvy = this.vy, cvz = this.vz;
            for (int i = 0; i < whole; i++) {
                if (cvx * cvx + cvy * cvy + cvz * cvz < 2.25D) {
                    cvx *= this.accelPerTick;
                    cvy *= this.accelPerTick;
                    cvz *= this.accelPerTick;
                }
                ox += cvx;
                oy += cvy;
                oz += cvz;
            }
            if (cvx * cvx + cvy * cvy + cvz * cvz < 2.25D) {
                cvx *= this.accelPerTick;
                cvy *= this.accelPerTick;
                cvz *= this.accelPerTick;
            }
            return new double[]{ ox + cvx * frac, oy + cvy * frac, oz + cvz * frac };
        }
    }

    public static void play(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId) {
        play(modelPath, animation, x, y, z, yOffset, yaw, scale, durationSec, speed, followEntityId,
                0, 1, "", -1.0F, false, "", 0.0F, 0.0F, 0.0F, 1.0F);
    }

    public static void play(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId,
                            int flipbookFrames, int ticksPerFrame, String hideBone, float hideBoneAfterSec,
                            boolean fadeBrightness, String effectKey) {
        play(modelPath, animation, x, y, z, yOffset, yaw, scale, durationSec, speed, followEntityId,
                flipbookFrames, ticksPerFrame, hideBone, hideBoneAfterSec, fadeBrightness, effectKey,
                0.0F, 0.0F, 0.0F, 1.0F);
    }

    public static void play(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId,
                            int flipbookFrames, int ticksPerFrame, String hideBone, float hideBoneAfterSec,
                            boolean fadeBrightness, String effectKey,
                            float vx, float vy, float vz, float accelPerTick) {
        if (modelPath != null && modelPath.startsWith("ma_vfx/photon_") && !modelPath.startsWith("ma_vfx/photon_tail_")) {
            PhotonVfxCompat.onVfxPlay(modelPath, animation, effectKey, x, y + yOffset, z, scale, durationSec, false, followEntityId);
            return;
        }
        ResourceLocation[] locs;
        if (modelPath != null && modelPath.startsWith("ma_vfx/")) {
            locs = new ResourceLocation[]{EpicFightMod.identifier(modelPath)};
        } else if (flipbookFrames > 1) {
            locs = new ResourceLocation[flipbookFrames];
            for (int f = 1; f <= flipbookFrames; f++) {
                locs[f - 1] = EpicFightMod.identifier(modelPath + "_" + f + ".bbmodel");
                BbModel.getOrLoad(locs[f - 1]);
            }
        } else {
            ResourceLocation loc = EpicFightMod.identifier(modelPath);
            BbModel.getOrLoad(loc);
            locs = new ResourceLocation[]{loc};
        }
        synchronized (ACTIVE) {
            if (effectKey != null && !effectKey.isEmpty()) {
                ACTIVE.removeIf(instance -> effectKey.equals(instance.effectKey));
            }
            ACTIVE.add(new Instance(locs, animation, x, y, z, yOffset, yaw, scale, durationSec, speed,
                    followEntityId, flipbookFrames, ticksPerFrame, hideBone, hideBoneAfterSec, fadeBrightness, effectKey,
                    vx, vy, vz, accelPerTick));
        }
        if (modelPath != null) {
            boolean hasVel = vx != 0.0F || vy != 0.0F || vz != 0.0F;
            PhotonVfxCompat.onVfxPlay(modelPath, animation, effectKey, x, y + yOffset, z, scale, durationSec, hasVel, followEntityId);
        }
    }

    public static void stop(String effectKey) {
        if (effectKey == null || effectKey.isEmpty()) return;
        PhotonVfxCompat.stopFireballFlight(effectKey);
        long now = System.currentTimeMillis();
        synchronized (ACTIVE) {
            Iterator<Instance> it = ACTIVE.iterator();
            while (it.hasNext()) {
                Instance instance = it.next();
                if (effectKey.equals(instance.effectKey)) {
                    // Remove projectiles immediately on impact so the model never overshoots past the explosion
                    if (instance.vx != 0.0F || instance.vy != 0.0F || instance.vz != 0.0F) {
                        it.remove();
                    } else if (instance.stopMs < 0L) {
                        instance.stopMs = now;
                    }
                }
            }
        }
    }

    /** Samples smooth interpolated world position of an active VFX instance (used by Photon trails/lights). */
    public static boolean getLivePosition(String effectKey, org.joml.Vector3d out) {
        if (effectKey == null || effectKey.isEmpty()) return false;
        long now = System.currentTimeMillis();
        synchronized (ACTIVE) {
            for (Instance inst : ACTIVE) {
                if (effectKey.equals(inst.effectKey)) {
                    float moveElapsed = (now - inst.posSyncMs) / 1000.0F;
                    double px = inst.x, py = inst.y + inst.yOffset, pz = inst.z;
                    double[] pOff = inst.projectileOffset(moveElapsed);
                    if (pOff != null) {
                        px += pOff[0];
                        py += pOff[1];
                        pz += pOff[2];
                    }
                    out.set(px, py, pz);
                    return true;
                }
            }
        }
        return false;
    }

    /** Move a live projectile VFX without recreating its model/animation. */
    public static void update(String effectKey, double x, double y, double z, float yaw) {
        if (effectKey == null || effectKey.isEmpty()) return;
        long now = System.currentTimeMillis();
        synchronized (ACTIVE) {
            for (Instance instance : ACTIVE) {
                if (effectKey.equals(instance.effectKey)) {
                    instance.x = x;
                    instance.y = y;
                    instance.z = z;
                    instance.yaw = yaw;
                    instance.posSyncMs = now;
                }
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        // Render BEFORE particles so Minecraft's particle engine & dust clouds always appear crisply on top!
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            synchronized (ACTIVE) {
                ACTIVE.clear();
            }
            return;
        }

        List<Instance> snapshot;
        long now = System.currentTimeMillis();
        synchronized (ACTIVE) {
            Iterator<Instance> it = ACTIVE.iterator();
            while (it.hasNext()) {
                Instance inst = it.next();
                float elapsed = (now - inst.startMs) / 1000.0F;
                boolean stopDone = inst.stopMs >= 0L && (now - inst.stopMs) / 1000.0F >= Instance.STOP_FADE_SEC;
                if (elapsed >= inst.durationSec || stopDone) {
                    it.remove();
                }
            }
            snapshot = new ArrayList<>(ACTIVE);
        }

        if (snapshot.isEmpty()) {
            // Still draw persistent scorch/frost/blood/holy after-glow decals even after models finish!
            GroundedLightPoolRenderer.renderPersistentDecals(event.getPoseStack(), mc.renderBuffers().bufferSource(), event.getCamera());
            mc.renderBuffers().bufferSource().endBatch();
            return;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);

        // Precompute transforms & frame indices once so both passes stay perfectly aligned
        int count = snapshot.size();
        boolean[] isVfxOnlyArr = new boolean[count];
        BbModel[] baseModels = new BbModel[count];
        BbModel[] texModels = new BbModel[count];
        double[] pxArr = new double[count];
        double[] pyArr = new double[count];
        double[] pzArr = new double[count];
        float[] yawArr = new float[count];
        float[] pitchArr = new float[count];
        float[] elapsedArr = new float[count];
        float[] brArr = new float[count];
        String[] hideArr = new String[count];

        for (int i = 0; i < count; i++) {
            Instance inst = snapshot.get(i);
            String firstPath = inst.frameLocs.length > 0 ? inst.frameLocs[0].getPath() : "";
            boolean isVfxOnly = firstPath.startsWith("ma_vfx/");
            isVfxOnlyArr[i] = isVfxOnly;
            BbModel base = isVfxOnly ? null : BbModel.getOrLoad(inst.frameLocs[0]);
            if (!isVfxOnly && base.isEmpty()) continue;

            float realElapsed = (now - inst.startMs) / 1000.0F;
            float animElapsed = realElapsed * inst.speed;
            BbModel texModel = base;
            if (!isVfxOnly && inst.frameLocs.length > 1) {
                int rawIdx = (int) (realElapsed * 20.0F / inst.ticksPerFrame);
                boolean loopTex = base.isLoopingAnimation(inst.animation)
                        || firstPath.contains("bbmodels/awakened_warrior/strike_of_fury/");
                int fIdx = loopTex
                        ? (rawIdx % inst.frameLocs.length)
                        : Math.min(inst.frameLocs.length - 1, rawIdx);
                texModel = BbModel.getOrLoad(inst.frameLocs[fIdx]);
            }

            double px = inst.x;
            double py = inst.y + inst.yOffset;
            double pz = inst.z;
            float yaw = inst.yaw;
            float pitch = 0.0F;
            if (inst.followEntityId >= 0) {
                Entity ent = mc.level.getEntity(inst.followEntityId);
                if (ent != null) {
                    px = ent.xo + (ent.getX() - ent.xo) * partial;
                    pz = ent.zo + (ent.getZ() - ent.zo) * partial;
                    // Skill VFX from the imported ground-skill packs snap to the floor while jumping,
                    // EXCEPT Awakened Warrior & Awakened Mage player-attached effects which follow true Y.
                    boolean isAwPlayerBound = inst.frameLocs.length > 0
                            && (inst.frameLocs[0].getPath().contains("bbmodels/awakened_warrior/")
                            || inst.frameLocs[0].getPath().contains("bbmodels/awakened_mage/")
                            || inst.frameLocs[0].getPath().contains("bbmodels/awakened_archer/"));
                    if (!isAwPlayerBound && ent instanceof Player && !ent.onGround()) {
                        int groundY = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                                Mth.floor(ent.getX()), Mth.floor(ent.getZ()));
                        py = groundY + inst.yOffset + 0.025D;
                    } else {
                        py = ent.yo + (ent.getY() - ent.yo) * partial + inst.yOffset;
                    }
                    if (ent instanceof LivingEntity living) {
                        yaw = Mth.rotLerp(partial, living.yBodyRotO, living.yBodyRot);
                    } else {
                        yaw = Mth.rotLerp(partial, ent.yRotO, ent.getYRot());
                    }
                    if (firstPath.contains("wings")) {
                        double rad = Math.toRadians(yaw);
                        px += Math.sin(rad) * 0.35D;
                        pz += -Math.cos(rad) * 0.35D;
                    }
                    if (firstPath.contains("vfx_bloodborne_scythe_spin")) {
                        // Add smooth 144Hz reaping spin (model's native skill1 holds a fixed tilt angle)
                        yaw += realElapsed * 900.0F;
                    }
                }
            } else {
                float moveElapsed = (now - inst.posSyncMs) / 1000.0F;
                double[] pOff = inst.projectileOffset(moveElapsed);
                if (pOff != null) {
                    px += pOff[0];
                    py += pOff[1];
                    pz += pOff[2];
                    if (firstPath.contains("bbmodels/awakened_mage/fireball")
                            || firstPath.contains("bbmodels/awakened_cleric/sacred_combo_vfx_5")
                            || firstPath.contains("bbmodels/awakened_cleric/cruciform_judgment_vfx")
                            || firstPath.contains("bbmodels/awakened_archer/vfx_awakened_arrow")
                            || firstPath.contains("bbmodels/awakened_archer/vfx_shot_of_destruction")) {
                        double horiz = Math.hypot(inst.vx, inst.vz);
                        if (horiz > 1.0E-4D || Math.abs(inst.vy) > 1.0E-4D) {
                            pitch = (float) Math.toDegrees(Math.atan2(inst.vy, horiz));
                        }
                    }
                }
            }

            // Smooth brightness/opacity fade over final 0.30s OR smooth 0.28s stop() fade-out
            float brightness = 1.0F;
            if (inst.fadeBrightness) {
                float rem = inst.durationSec - realElapsed;
                if (rem <= 0.30F) {
                    brightness = Math.min(brightness, Mth.clamp(rem / 0.30F, 0.0F, 1.0F));
                }
            }
            if (inst.stopMs >= 0L) {
                float stopRem = Instance.STOP_FADE_SEC - (now - inst.stopMs) / 1000.0F;
                brightness = Math.min(brightness, Mth.clamp(stopRem / Instance.STOP_FADE_SEC, 0.0F, 1.0F));
            }

            boolean showOnly = inst.hideBone.startsWith("@show_only:");
            String hideBone = showOnly
                    || (!inst.hideBone.isEmpty() && inst.hideBoneAfterSec >= 0.0F && realElapsed >= inst.hideBoneAfterSec)
                    ? inst.hideBone : null;

            baseModels[i] = base;
            texModels[i] = texModel;
            pxArr[i] = px;
            pyArr[i] = py;
            pzArr[i] = pz;
            yawArr[i] = yaw;
            pitchArr[i] = pitch;
            elapsedArr[i] = animElapsed;
            brArr[i] = brightness;
            hideArr[i] = hideBone;
        }

        RenderSystem.enableDepthTest();

        // Pass 1: ALL opaque cores (depthWrite=true)
        for (int i = 0; i < count; i++) {
            Instance inst = snapshot.get(i);
            if (baseModels[i] == null) continue;
            if (inst.frameLocs.length > 0
                    && inst.frameLocs[0].getPath().contains("bbmodels/awakened_cleric/bell_of_absolution_vfx_shield")) {
                // The shield's emissive pass is additive and would show through the player from behind.
                // Keep its opaque/depth-tested pass only.
                continue;
            }
            ps.pushPose();
            ps.translate(pxArr[i] - cam.x, pyArr[i] - cam.y, pzArr[i] - cam.z);
            baseModels[i].renderPass(ps, buf, inst.animation, elapsedArr[i], yawArr[i], pitchArr[i], inst.scale,
                    false, texModels[i], hideArr[i], brArr[i], 1.0F);
            ps.popPose();
        }
        buf.endBatch();

        // Pass 2: ALL additive glow halos (SRC_ALPHA, ONE, depthWrite=false)
        for (int i = 0; i < count; i++) {
            Instance inst = snapshot.get(i);
            if (baseModels[i] == null) continue;
            ps.pushPose();
            ps.translate(pxArr[i] - cam.x, pyArr[i] - cam.y, pzArr[i] - cam.z);
            float glowColorScale = 1.0F;
            if (inst.frameLocs.length > 0) {
                String path = inst.frameLocs[0].getPath();
                if (path.contains("bbmodels/awakened_cleric/")) {
                    glowColorScale = 0.62F;
                } else if (path.contains("bbmodels/awakened_mage/cryo_prison")
                        || path.contains("bbmodels/awakened_mage/glacial_spike")
                        || path.contains("bbmodels/awakened_mage/hailpiercer")) {
                    // Solid ice core is now in Pass 1; keep a delicate icy shimmer in Pass 2.
                    glowColorScale = 0.22F;
                }
            }
            baseModels[i].renderPass(ps, buf, inst.animation, elapsedArr[i], yawArr[i], pitchArr[i], inst.scale,
                    true, texModels[i], hideArr[i], brArr[i], glowColorScale);
            ps.popPose();
        }
        buf.endBatch();

        // Pass 3: Grounded light pools, contact shadows, mist, rings, persistent decals & bouncing sparks (all 5 packs!)
        GroundedLightPoolRenderer.renderPersistentDecals(ps, buf, event.getCamera());
        for (int i = 0; i < count; i++) {
            if (!isVfxOnlyArr[i] && baseModels[i] == null) continue;
            Instance inst = snapshot.get(i);
            if (inst.frameLocs.length == 0) continue;
            GroundedLightPoolRenderer.renderForInstance(
                    ps, buf, event.getCamera(),
                    inst.frameLocs[0].getPath(),
                    System.identityHashCode(inst),
                    pxArr[i], pyArr[i], pzArr[i],
                    elapsedArr[i], brArr[i]
            );
        }
        buf.endBatch();
    }
}
