package yesman.epicfight.client.renderer.bbmodel;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 144Hz shader-safe 3D oriented/billboard flipbook renderer for upscaled (256x256)
 * Martial Artist v1.4 VFX textures + emissive `_e.png` additive glow masks.
 *
 * Triggered directly via existing SPPlayBbModelVfx packets with prefix `ma_sprite/<seq>`.
 * Orientation modes (passed in `animation`):
 *  - "billboard"          : camera-facing quad (impacts, bursts)
 *  - "flat_ground"        : ground-hugging horizontal quad (ruptures, rings)
 *  - "forward_slash"      : horizontal sweeping slash arc aligned to player yaw
 *  - "forward_slash_inv"  : mirrored horizontal slash arc (second hit of Double Strike)
 *  - "vertical_arc"       : vertical uppercut / dive arc aligned to player yaw
 *  - "vertical_arc_inv"   : mirrored vertical arc
 *  - "impact_burst"       : crossed 3D starburst planes + subtle billboard punch
 *  - "ground_anchor"      : invisible visual-only carrier that fires GroundedLightPoolRenderer + sparks
 */
public final class MartialArtistSpriteVfxClient {
    public static final String PREFIX = "ma_sprite/";

    private static final Map<ResourceLocation, RenderType> ADDITIVE_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Boolean> EXISTS_CACHE = new ConcurrentHashMap<>();

    private MartialArtistSpriteVfxClient() {}

    public static boolean isSpriteModel(String path) {
        return path != null && path.startsWith(PREFIX);
    }

    private static boolean texExists(ResourceLocation loc) {
        return EXISTS_CACHE.computeIfAbsent(loc, rl ->
                Minecraft.getInstance().getResourceManager().getResource(rl).isPresent());
    }

    private static RenderType additiveType(ResourceLocation tex) {
        return ADDITIVE_CACHE.computeIfAbsent(tex, rl -> {
            RenderStateShard.TransparencyStateShard additive = new RenderStateShard.TransparencyStateShard(
                    "ma_sprite_add_blend",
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
            return RenderType.create(
                    EpicFightMod.prefix("ma_sprite_add_" + rl.getPath().replace('/', '_').replace('.', '_')),
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    256,
                    false,
                    true,
                    RenderType.CompositeState.builder()
                            .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                            .setTextureState(new RenderStateShard.TextureStateShard(rl, false, false))
                            .setTransparencyState(additive)
                            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                            .setCullState(RenderStateShard.NO_CULL)
                            .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                            .setLightmapState(RenderStateShard.LIGHTMAP)
                            .setOverlayState(RenderStateShard.OVERLAY)
                            .createCompositeState(false)
            );
        });
    }

    /** Renders either Pass 1 (base RGBA) or Pass 2 (emissive additive glow) for a single MA sprite flipbook. */
    public static void renderPass(PoseStack ps, MultiBufferSource buf, Camera camera,
                                  String modelPath, String mode,
                                  int frameCount, int ticksPerFrame,
                                  double wx, double wy, double wz,
                                  float yawDeg, float scale,
                                  float realElapsedSec, float durationSec,
                                  float brightness, boolean glowPass, String secondarySeq) {
        if ("ground_anchor".equals(mode) || brightness <= 0.02F) return;

        String seq = modelPath.substring(PREFIX.length());
        int frames = Math.max(1, frameCount);
        int tpf = Math.max(1, ticksPerFrame);
        int frameIdx = Math.min(frames - 1, Math.max(0, (int) (realElapsedSec * 20.0F / tpf)));
        int frameNum = frameIdx + 1;

        float progress = Mth.clamp(realElapsedSec / Math.max(0.05F, durationSec), 0.0F, 1.0F);
        float scalePunch = 1.0F + 0.14F * Mth.sin(progress * Mth.PI);
        float fadeOut = progress > 0.72F ? Mth.clamp((1.0F - progress) / 0.28F, 0.0F, 1.0F) : 1.0F;
        float alphaF = Mth.clamp(brightness * fadeOut, 0.0F, 1.0F);
        if (alphaF <= 0.02F) return;

        Vec3 cam = camera.getPosition();
        double rx = wx - cam.x;
        double ry = wy - cam.y;
        double rz = wz - cam.z;
        float halfSize = scale * scalePunch;

        renderSeq(ps, buf, camera, seq, frameNum, mode, rx, ry, rz, yawDeg, halfSize, alphaF, glowPass);
        if (secondarySeq != null && !secondarySeq.isEmpty() && !secondarySeq.startsWith("@")) {
            renderSeq(ps, buf, camera, secondarySeq, frameNum, "impact_burst", rx, ry, rz, yawDeg, halfSize * 0.92F, alphaF, glowPass);
        }
    }

    private static void renderSeq(PoseStack ps, MultiBufferSource buf, Camera camera,
                                  String seq, int frameNum, String mode,
                                  double rx, double ry, double rz,
                                  float yawDeg, float halfSize, float alphaF, boolean glowPass) {
        String suffix = glowPass ? "_e.png" : ".png";
        ResourceLocation tex = EpicFightMod.identifier("textures/vfx/martial_artist/" + seq + "_" + frameNum + suffix);
        if (!texExists(tex)) {
            if (glowPass) {
                tex = EpicFightMod.identifier("textures/vfx/martial_artist/" + seq + "_" + frameNum + ".png");
                if (!texExists(tex)) return;
            } else {
                return;
            }
        }

        RenderType rt = glowPass ? additiveType(tex) : RenderType.entityTranslucent(tex);
        int rgb = glowPass ? (int) (235.0F * alphaF) : 255;
        int alpha = (int) ((glowPass ? 225.0F : 245.0F) * alphaF);
        if (alpha <= 2) return;

        ps.pushPose();
        ps.translate(rx, ry, rz);

        switch (mode) {
            case "flat_ground" -> {
                ps.mulPose(Axis.YP.rotationDegrees(180.0F - yawDeg));
                ps.mulPose(Axis.XP.rotationDegrees(90.0F));
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, false);
            }
            case "forward_slash" -> {
                ps.mulPose(Axis.YP.rotationDegrees(180.0F - yawDeg));
                ps.mulPose(Axis.XP.rotationDegrees(78.0F));
                ps.mulPose(Axis.ZP.rotationDegrees(-12.0F));
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, false);
            }
            case "forward_slash_inv" -> {
                ps.mulPose(Axis.YP.rotationDegrees(180.0F - yawDeg));
                ps.mulPose(Axis.XP.rotationDegrees(102.0F));
                ps.mulPose(Axis.ZP.rotationDegrees(168.0F));
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, true);
            }
            case "vertical_arc" -> {
                ps.mulPose(Axis.YP.rotationDegrees(90.0F - yawDeg));
                ps.mulPose(Axis.ZP.rotationDegrees(-8.0F));
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, false);
            }
            case "vertical_arc_inv" -> {
                ps.mulPose(Axis.YP.rotationDegrees(90.0F - yawDeg));
                ps.mulPose(Axis.ZP.rotationDegrees(172.0F));
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, true);
            }
            case "impact_burst" -> {
                // Crossed 3D starburst planes (visible crisply from every angle in TPS!)
                ps.pushPose();
                ps.mulPose(camera.rotation());
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, false);
                ps.popPose();

                ps.pushPose();
                ps.mulPose(Axis.YP.rotationDegrees(180.0F - yawDeg));
                ps.mulPose(Axis.XP.rotationDegrees(72.0F));
                emitQuad(ps, buf.getBuffer(rt), halfSize * 0.90F, rgb, (int) (alpha * 0.72F), false);
                ps.popPose();
            }
            default -> {
                // "billboard"
                ps.mulPose(camera.rotation());
                emitQuad(ps, buf.getBuffer(rt), halfSize, rgb, alpha, false);
            }
        }

        ps.popPose();
    }

    private static void emitQuad(PoseStack ps, VertexConsumer vc, float r, int rgb, int alpha, boolean flipU) {
        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();
        Vector3f n = pose.transformNormal(0.0F, 0.0F, 1.0F, new Vector3f());
        float u0 = flipU ? 1.0F : 0.0F;
        float u1 = flipU ? 0.0F : 1.0F;
        // Front face
        vc.addVertex(mat, -r, -r, 0.0F).setColor(rgb, rgb, rgb, alpha).setUv(u0, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, r, -r, 0.0F).setColor(rgb, rgb, rgb, alpha).setUv(u1, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, r, r, 0.0F).setColor(rgb, rgb, rgb, alpha).setUv(u1, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, -r, r, 0.0F).setColor(rgb, rgb, rgb, alpha).setUv(u0, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
    }
}
