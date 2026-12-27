package yesman.epicfight.client.renderer.bbmodel;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Pure native 144Hz camera-facing 3D ribbon trail renderer for flying skill projectiles and arrows.
 * Zero external mod dependencies (no Photon / LDLib2 required) and fully compatible with both vanilla & shaders.
 *
 * - Skill projectiles use {@code textures/vfx/comet_ribbon_trail.png} (silky tapered luminous energy ribbon).
 * - Arrows (Awakened Archer skills + normal bow shots) use {@code textures/vfx/feathered_arrow_trail.png}
 *   (crisp central arrow slipstream with swept-back feather plumes).
 */
public final class ProjectileTrailRenderer {
    private static final ResourceLocation TEX_COMET = EpicFightMod.identifier("textures/vfx/comet_ribbon_trail.png");
    private static final ResourceLocation TEX_FEATHER = EpicFightMod.identifier("textures/vfx/feathered_arrow_trail.png");

    public enum TrailStyle {
        // Feathered arrow trails
        ARROW_EMERALD(TEX_FEATHER, 0.44F, 360L, 0x0A6838, 0x38EC88, 0xE2FFF4, 0.90F),
        ARROW_FIRE(TEX_FEATHER, 0.46F, 360L, 0x9C1E04, 0xFF6E16, 0xFFF2B8, 0.92F),
        ARROW_DESTRUCTION(TEX_FEATHER, 0.98F, 480L, 0x085A30, 0x2EFF8E, 0xECFFF6, 0.95F),
        ARROW_NORMAL(TEX_FEATHER, 0.30F, 260L, 0x76A8CC, 0xD2EEFF, 0xFFFFFF, 0.64F),

        // Sleek tapered comet ribbons matched 1:1 to each projectile's 3D .bbmodel width
        FIREBALL(TEX_COMET, 1.18F, 460L, 0xA81E00, 0xFF6614, 0xFFEC96, 0.92F),
        FIREBLAST(TEX_COMET, 1.65F, 480L, 0xB42400, 0xFF721A, 0xFFF6C4, 0.95F),
        METEOR(TEX_COMET, 2.80F, 580L, 0x921600, 0xFF5610, 0xFFE484, 0.94F),
        GLACIAL_SPIKE(TEX_COMET, 0.55F, 340L, 0x0E58A0, 0x48CCFF, 0xE8FAFF, 0.88F),
        HOLY_WAVE(TEX_COMET, 1.45F, 420L, 0xA4680A, 0xFFD654, 0xFFFDE4, 0.86F),
        CROSS_WAVE(TEX_COMET, 1.35F, 400L, 0xAE6E0E, 0xFFE26C, 0xFFFFF0, 0.88F),
        BLOOD_NEEDLE(TEX_COMET, 0.38F, 320L, 0x6C0614, 0xDC1A34, 0xFF9EAC, 0.88F);

        final ResourceLocation texture;
        final float headWidth;
        final long lifeMs;
        final int tailRgb;
        final int midRgb;
        final int headRgb;
        final float alpha;

        TrailStyle(ResourceLocation texture, float headWidth, long lifeMs,
                   int tailRgb, int midRgb, int headRgb, float alpha) {
            this.texture = texture;
            this.headWidth = headWidth;
            this.lifeMs = lifeMs;
            this.tailRgb = tailRgb;
            this.midRgb = midRgb;
            this.headRgb = headRgb;
            this.alpha = alpha;
        }
    }

    private static final class Sample {
        double x, y, z;
        long timeMs;

        Sample(double x, double y, double z, long timeMs) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.timeMs = timeMs;
        }
    }

    private static final class ActiveTrail {
        final TrailStyle style;
        final List<Sample> points = new ArrayList<>(28);
        Sample liveHead;
        long lastTouchMs;

        ActiveTrail(TrailStyle style, long nowMs) {
            this.style = style;
            this.lastTouchMs = nowMs;
        }

        void push(double x, double y, double z, long nowMs) {
            this.lastTouchMs = nowMs;
            if (this.points.isEmpty()) {
                this.points.add(new Sample(x, y, z, nowMs));
                this.liveHead = new Sample(x, y, z, nowMs);
                return;
            }
            Sample last = this.points.get(this.points.size() - 1);
            double dx = x - last.x;
            double dy = y - last.y;
            double dz = z - last.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            // Ignore huge teleport jumps (> 12 blocks in one frame) so trail never stretches across map
            if (distSq > 144.0D) {
                this.points.clear();
                this.points.add(new Sample(x, y, z, nowMs));
                this.liveHead = new Sample(x, y, z, nowMs);
                return;
            }
            // Commit a permanent spine vertex every >= 0.14 blocks or >= 14ms
            if (distSq >= 0.0196D || (nowMs - last.timeMs) >= 14L) {
                this.points.add(new Sample(x, y, z, nowMs));
                if (this.points.size() > 48) {
                    this.points.remove(0);
                }
            }
            if (this.liveHead == null) {
                this.liveHead = new Sample(x, y, z, nowMs);
            } else {
                this.liveHead.x = x;
                this.liveHead.y = y;
                this.liveHead.z = z;
                this.liveHead.timeMs = nowMs;
            }
        }
    }

    private static final Map<String, ActiveTrail> TRAILS = new ConcurrentHashMap<>();

    private ProjectileTrailRenderer() {}

    /** Resolves which ribbon trail style (if any) belongs to a flying BbModel VFX instance. */
    public static TrailStyle resolveForBbModel(String modelPath, String animation, boolean hasVelocity) {
        if (modelPath == null || modelPath.isEmpty()) return null;
        if (modelPath.equals("ma_vfx/trail_glacial_spike")) return TrailStyle.GLACIAL_SPIKE;
        if (modelPath.equals("ma_vfx/trail_fireblast")) return TrailStyle.FIREBLAST;
        if (modelPath.contains("awakened_archer/vfx_shot_of_destruction")) {
            return "arrow_destruction".equals(animation) ? TrailStyle.ARROW_DESTRUCTION : null;
        }
        if (modelPath.contains("awakened_archer/vfx_awakened_arrow.bbmodel")) {
            return "shoot2".equals(animation) ? TrailStyle.ARROW_FIRE : TrailStyle.ARROW_EMERALD;
        }
        if (modelPath.contains("awakened_mage/fireball.bbmodel")) {
            return TrailStyle.FIREBALL;
        }
        if (modelPath.contains("awakened_mage/meteor_of_doom.bbmodel") && hasVelocity) {
            return TrailStyle.METEOR;
        }
        if (modelPath.contains("awakened_cleric/sacred_combo_vfx_5") && "holy_wave".equals(animation)) {
            return TrailStyle.HOLY_WAVE;
        }
        if (modelPath.contains("awakened_cleric/cruciform_judgment_vfx") && "x_shape_wave".equals(animation)) {
            return TrailStyle.CROSS_WAVE;
        }
        if (modelPath.contains("bloodmoon_vampire/vfx_bloodborne_needle") && "shooting".equals(animation)) {
            return TrailStyle.BLOOD_NEEDLE;
        }
        return null;
    }

    public static void recordSample(String key, TrailStyle style, double x, double y, double z, long nowMs) {
        if (key == null || key.isEmpty() || style == null) return;
        ActiveTrail trail = TRAILS.computeIfAbsent(key, k -> new ActiveTrail(style, nowMs));
        trail.push(x, y, z, nowMs);
    }

    /** Tracks normal flying bow arrows in the client level so every bow shot gets a crisp feathered wind trail. */
    public static void trackVanillaArrows(Minecraft mc, float partialTick, Vec3 cam, long nowMs) {
        if (mc.level == null) return;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof AbstractArrow arrow)) continue;
            if (arrow.isRemoved() || arrow.onGround()) continue;
            Vec3 dm = arrow.getDeltaMovement();
            if (dm.lengthSqr() < 0.04D) continue;
            if (arrow.distanceToSqr(cam.x, cam.y, cam.z) > 64.0D * 64.0D) continue;

            double ax = Mth.lerp(partialTick, arrow.xo, arrow.getX());
            double ay = Mth.lerp(partialTick, arrow.yo, arrow.getY());
            double az = Mth.lerp(partialTick, arrow.zo, arrow.getZ());
            recordSample("mc_arrow:" + arrow.getId(), TrailStyle.ARROW_NORMAL, ax, ay, az, nowMs);
        }
    }

    public static void clear() {
        TRAILS.clear();
    }

    public static void renderAll(PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, long nowMs) {
        if (TRAILS.isEmpty()) return;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();
        Vector3f normal = new Vector3f(0.0F, 1.0F, 0.0F);

        Iterator<Map.Entry<String, ActiveTrail>> it = TRAILS.entrySet().iterator();
        while (it.hasNext()) {
            ActiveTrail trail = it.next().getValue();
            long life = trail.style.lifeMs;

            // Expire old tail points
            while (!trail.points.isEmpty() && (nowMs - trail.points.get(0).timeMs) > life) {
                trail.points.remove(0);
            }
            if (trail.points.isEmpty() && (nowMs - trail.lastTouchMs) > life) {
                it.remove();
                continue;
            }

            // Build contiguous render list (committed points + live 144Hz head if distinct)
            List<Sample> renderPts = trail.points;
            boolean appendHead = false;
            if (trail.liveHead != null && (nowMs - trail.liveHead.timeMs) <= life) {
                if (renderPts.isEmpty()) {
                    continue;
                }
                Sample last = renderPts.get(renderPts.size() - 1);
                double dx = trail.liveHead.x - last.x;
                double dy = trail.liveHead.y - last.y;
                double dz = trail.liveHead.z - last.z;
                if (dx * dx + dy * dy + dz * dz > 1.0E-4D) {
                    appendHead = true;
                }
            }

            int n = renderPts.size() + (appendHead ? 1 : 0);
            if (n < 2) continue;

            VertexConsumer vc = buf.getBuffer(TrailRenderTypes.additiveRibbon(trail.style.texture));
            renderRibbonStrip(vc, mat, normal, renderPts, appendHead ? trail.liveHead : null, n, trail.style, cam, nowMs);
        }

        ps.popPose();
    }

    private static Sample getPt(List<Sample> pts, Sample extraHead, int idx) {
        return idx < pts.size() ? pts.get(idx) : extraHead;
    }

    private static void renderRibbonStrip(VertexConsumer vc, Matrix4f mat, Vector3f n,
                                          List<Sample> pts, Sample extraHead, int count,
                                          TrailStyle style, Vec3 cam, long nowMs) {
        float lifeF = (float) style.lifeMs;
        double prevLx = 0, prevLy = 0, prevLz = 0;
        double prevRx = 0, prevRy = 0, prevRz = 0;
        float prevU = 0;
        int prevR = 255, prevG = 255, prevB = 255, prevA = 0;
        boolean hasPrev = false;

        for (int i = 0; i < count; i++) {
            Sample cur = getPt(pts, extraHead, i);
            Sample prev = i > 0 ? getPt(pts, extraHead, i - 1) : cur;
            Sample next = i + 1 < count ? getPt(pts, extraHead, i + 1) : cur;

            // Tangent vector along flight direction
            double tx = next.x - prev.x;
            double ty = next.y - prev.y;
            double tz = next.z - prev.z;
            double tLen = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tLen < 1.0E-5D) continue;
            tx /= tLen;
            ty /= tLen;
            tz /= tLen;

            // View vector from point to camera
            double vx = cam.x - cur.x;
            double vy = cam.y - cur.y;
            double vz = cam.z - cur.z;
            double vLen = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (vLen < 1.0E-5D) {
                vx = 0.0D; vy = 1.0D; vz = 0.0D;
            } else {
                vx /= vLen; vy /= vLen; vz /= vLen;
            }

            // Camera-facing ribbon side vector S = normalize(T x V)
            double sx = ty * vz - tz * vy;
            double sy = tz * vx - tx * vz;
            double sz = tx * vy - ty * vx;
            double sLen = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sLen < 1.0E-4D) {
                // Fallback perpendicular when looking straight down the bolt axis
                sx = -tz; sy = 0.0D; sz = tx;
                sLen = Math.sqrt(sx * sx + sz * sz);
                if (sLen < 1.0E-4D) { sx = 1.0D; sy = 0.0D; sz = 0.0D; sLen = 1.0D; }
            }
            sx /= sLen;
            sy /= sLen;
            sz /= sLen;

            // Normalized progress along trail: 0.0 = oldest tail tip, 1.0 = newest head
            float ageFrac = Mth.clamp((nowMs - cur.timeMs) / lifeF, 0.0F, 1.0F);
            float u = 1.0F - ageFrac;

            // Smooth tapered width curve from pointed tail to full head width
            float widthFactor = 0.10F + 0.90F * (float) Math.pow(u, 0.72D);
            double halfW = (style.headWidth * 0.5D) * widthFactor;

            double lx = cur.x + sx * halfW;
            double ly = cur.y + sy * halfW;
            double lz = cur.z + sz * halfW;
            double rx = cur.x - sx * halfW;
            double ry = cur.y - sy * halfW;
            double rz = cur.z - sz * halfW;

            // 3-stop color gradient: tailRgb (u=0) -> midRgb (u=0.55) -> headRgb (u=1.0)
            int rgb;
            if (u < 0.55F) {
                rgb = lerpRgb(style.tailRgb, style.midRgb, u / 0.55F);
            } else {
                rgb = lerpRgb(style.midRgb, style.headRgb, (u - 0.55F) / 0.45F);
            }
            int cr = (rgb >>> 16) & 0xFF;
            int cg = (rgb >>> 8) & 0xFF;
            int cb = rgb & 0xFF;
            int ca = (int) (255.0F * style.alpha * (float) Math.pow(u, 0.80D));

            if (hasPrev) {
                vc.addVertex(mat, (float) prevLx, (float) prevLy, (float) prevLz)
                        .setColor(prevR, prevG, prevB, prevA)
                        .setUv(prevU, 0.0F)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(n.x, n.y, n.z);
                vc.addVertex(mat, (float) prevRx, (float) prevRy, (float) prevRz)
                        .setColor(prevR, prevG, prevB, prevA)
                        .setUv(prevU, 1.0F)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(n.x, n.y, n.z);
                vc.addVertex(mat, (float) rx, (float) ry, (float) rz)
                        .setColor(cr, cg, cb, ca)
                        .setUv(u, 1.0F)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(n.x, n.y, n.z);
                vc.addVertex(mat, (float) lx, (float) ly, (float) lz)
                        .setColor(cr, cg, cb, ca)
                        .setUv(u, 0.0F)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(n.x, n.y, n.z);
            }

            prevLx = lx; prevLy = ly; prevLz = lz;
            prevRx = rx; prevRy = ry; prevRz = rz;
            prevU = u;
            prevR = cr; prevG = cg; prevB = cb; prevA = ca;
            hasPrev = true;
        }
    }

    private static int lerpRgb(int c0, int c1, float t) {
        float f = Mth.clamp(t, 0.0F, 1.0F);
        int r0 = (c0 >>> 16) & 0xFF, g0 = (c0 >>> 8) & 0xFF, b0 = c0 & 0xFF;
        int r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int r = (int) (r0 + (r1 - r0) * f);
        int g = (int) (g0 + (g1 - g0) * f);
        int b = (int) (b0 + (b1 - b0) * f);
        return (r << 16) | (g << 8) | b;
    }

    private static final class TrailRenderTypes extends RenderType {
        private TrailRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                                 boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
            super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
        }

        private static final TransparencyStateShard ADDITIVE = new TransparencyStateShard(
                "projectile_trail_additive",
                () -> {
                    RenderSystem.enableBlend();
                    RenderSystem.blendFuncSeparate(
                            GlStateManager.SourceFactor.SRC_ALPHA,
                            GlStateManager.DestFactor.ONE,
                            GlStateManager.SourceFactor.ONE,
                            GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
                    );
                },
                () -> {
                    RenderSystem.disableBlend();
                    RenderSystem.defaultBlendFunc();
                }
        );

        private static final Function<ResourceLocation, RenderType> ADDITIVE_RIBBON = Util.memoize(loc ->
                RenderType.create(
                        EpicFightMod.prefix("projectile_trail_ribbon"),
                        DefaultVertexFormat.NEW_ENTITY,
                        VertexFormat.Mode.QUADS,
                        512,
                        false,
                        true,
                        CompositeState.builder()
                                .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                                .setTextureState(new TextureStateShard(loc, true, false))
                                .setTransparencyState(ADDITIVE)
                                .setWriteMaskState(COLOR_WRITE)
                                .setCullState(NO_CULL)
                                .setDepthTestState(LEQUAL_DEPTH_TEST)
                                .setLightmapState(LIGHTMAP)
                                .setOverlayState(OVERLAY)
                                .createCompositeState(false)
                )
        );

        static RenderType additiveRibbon(ResourceLocation loc) {
            return ADDITIVE_RIBBON.apply(loc);
        }
    }
}
