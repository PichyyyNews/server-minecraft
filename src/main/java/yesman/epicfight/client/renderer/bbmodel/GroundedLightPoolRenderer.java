package yesman.epicfight.client.renderer.bbmodel;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;

/**
 * Zero-dependency grounded VFX enhancer for .bbmodel spells (100% shader-safe, zero chunk rebuild lag).
 *
 * Adds three real-time AAA cues so VFX feel physically anchored in the world instead of floating:
 *  1. Soft radial colored light pool hugging the exact floor surface directly beneath the spell
 *  2. Subtle dark contact shadow decal underneath stationary/ground spells to anchor their mass
 *  3. Delicate camera-facing air-glow halo (pseudo-bloom) around bright flying projectiles
 *
 * Currently enabled as a test showcase on: Fireball, Fireball Explosion, and Cryo Prison.
 */
public final class GroundedLightPoolRenderer {
    private static ResourceLocation glowTexLoc;
    private static ResourceLocation ringTexLoc;
    private static RenderType additiveGlowType;
    private static RenderType additiveRingType;

    private GroundedLightPoolRenderer() {}

    private static void ensureResources() {
        if (glowTexLoc != null) return;
        int size = 128;

        // 1. Buttery Gaussian radial glow (used for both colored light pools and soft contact shadows)
        NativeImage glowImg = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5F) / size * 2.0F - 1.0F;
                float dy = (y + 0.5F) / size * 2.0F - 1.0F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d >= 1.0F) {
                    glowImg.setPixelRGBA(x, y, 0);
                    continue;
                }
                // Smooth core + soft exponential tail reaching zero cleanly at the edge
                float falloff = (float) Math.exp(-3.4D * d * d) * (1.0F - d * d);
                int a = Mth.clamp((int) (falloff * 255.0F), 0, 255);
                glowImg.setPixelRGBA(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        glowTexLoc = EpicFightMod.identifier("vfx_ground_glow_radial");
        Minecraft.getInstance().getTextureManager().register(glowTexLoc, new DynamicTexture(glowImg));

        // 2. Crisp-yet-soft ground rim ring for magical surface anchoring
        NativeImage ringImg = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5F) / size * 2.0F - 1.0F;
                float dy = (y + 0.5F) / size * 2.0F - 1.0F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float distToRim = Math.abs(d - 0.78F);
                float band = (float) Math.exp(-Math.pow(distToRim / 0.11F, 2.0D));
                float fade = d < 0.99F ? 1.0F : 0.0F;
                int a = Mth.clamp((int) (band * fade * 255.0F), 0, 255);
                ringImg.setPixelRGBA(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        ringTexLoc = EpicFightMod.identifier("vfx_ground_ring_soft");
        Minecraft.getInstance().getTextureManager().register(ringTexLoc, new DynamicTexture(ringImg));

        additiveGlowType = createAdditiveType("vfx_ground_pool_additive", glowTexLoc);
        additiveRingType = createAdditiveType("vfx_ground_ring_additive", ringTexLoc);
    }

    private static RenderType createAdditiveType(String name, ResourceLocation tex) {
        RenderStateShard.TransparencyStateShard additive = new RenderStateShard.TransparencyStateShard(
                name + "_blend",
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
                EpicFightMod.prefix(name),
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                256,
                false,
                true,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new RenderStateShard.TextureStateShard(tex, false, false))
                        .setTransparencyState(additive)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setOverlayState(RenderStateShard.OVERLAY)
                        .createCompositeState(false)
        );
    }

    /** Finds the exact floor Y beneath (x, y, z) using a short vertical block clip (works indoors & outdoors). */
    private static double findGroundY(Minecraft mc, double x, double y, double z, double maxDrop) {
        if (mc.level == null || mc.player == null) return y;
        Vec3 from = new Vec3(x, y + 1.0D, z);
        Vec3 to = new Vec3(x, y - maxDrop, z);
        BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y;
        }
        return Double.NaN;
    }

    /** Renders grounded contact shadows, floor light pools, and subtle air bloom for supported test skills. */
    public static void renderForInstance(PoseStack ps, MultiBufferSource buf, Camera camera,
                                         String modelPath, double wx, double wy, double wz,
                                         float elapsedSec, float brightness) {
        if (brightness <= 0.02F) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 cam = camera.getPosition();

        if (modelPath.contains("bbmodels/awakened_mage/fireball_explosion")) {
            ensureResources();
            double gy = findGroundY(mc, wx, wy, wz, 10.0D);
            if (!Double.isNaN(gy)) {
                double h = Math.max(0.0D, wy - gy);
                float hFade = (float) (1.0D / (1.0D + h * 0.25D));
                float pulse = Mth.clamp(1.0F - elapsedSec / 0.72F, 0.0F, 1.0F);
                float alpha = pulse * brightness * hFade;
                // Dark scorch contact shadow beneath explosion
                drawGroundQuad(ps, buf, RenderType.entityTranslucent(glowTexLoc),
                        wx - cam.x, gy + 0.018D - cam.y, wz - cam.z,
                        3.4F, 18, 10, 6, (int) (alpha * 95));
                // Bright warm orange ground light flash
                drawGroundQuad(ps, buf, additiveGlowType,
                        wx - cam.x, gy + 0.030D - cam.y, wz - cam.z,
                        4.8F + elapsedSec * 1.8F, 255, 130, 38, (int) (alpha * 175));
                // Soft expanding shock rim
                drawGroundQuad(ps, buf, additiveRingType,
                        wx - cam.x, gy + 0.036D - cam.y, wz - cam.z,
                        2.0F + elapsedSec * 5.2F, 255, 195, 95, (int) (alpha * 130));
            }
            return;
        }

        if (modelPath.contains("bbmodels/awakened_mage/fireball.bbmodel")) {
            ensureResources();
            // 1. Subtle soft air-glow halo (pseudo-bloom) centered right on the flying fireball
            float flicker = 0.90F + 0.10F * Mth.sin(elapsedSec * 28.0F);
            drawBillboardHalo(ps, buf, camera.rotation(),
                    wx - cam.x, wy - cam.y, wz - cam.z,
                    1.75F * flicker, 255, 148, 42, (int) (brightness * 92));

            // 2. Moving colored light pool gliding across the floor directly underneath the fireball
            double gy = findGroundY(mc, wx, wy, wz, 12.0D);
            if (!Double.isNaN(gy)) {
                double h = Math.max(0.0D, wy - gy);
                float hFade = (float) (1.0D / (1.0D + h * 0.26D));
                float radius = (float) (2.35D + Math.min(2.2D, h * 0.30D));
                drawGroundQuad(ps, buf, additiveGlowType,
                        wx - cam.x, gy + 0.028D - cam.y, wz - cam.z,
                        radius * flicker, 255, 142, 36, (int) (brightness * hFade * 155));
                drawGroundQuad(ps, buf, additiveGlowType,
                        wx - cam.x, gy + 0.034D - cam.y, wz - cam.z,
                        radius * 0.48F, 255, 224, 140, (int) (brightness * hFade * 120));
            }
            return;
        }

        if (modelPath.contains("bbmodels/awakened_mage/cryo_prison.bbmodel")) {
            ensureResources();
            double gy = findGroundY(mc, wx, wy, wz, 6.0D);
            if (Double.isNaN(gy)) gy = wy;

            // Gentle breathing + bright flare at eruption (~1.2s) and shatter (~4.0s)
            float breath = 0.88F + 0.12F * Mth.sin(elapsedSec * 4.5F);
            float eruptFlare = 1.0F + 0.45F * (float) Math.exp(-Math.pow((elapsedSec - 1.25F) / 0.30F, 2.0D));
            float shatterFlare = 1.0F + 0.55F * (float) Math.exp(-Math.pow((elapsedSec - 4.00F) / 0.25F, 2.0D));
            float flare = Math.max(eruptFlare, shatterFlare);
            float fadeIn = Mth.clamp(elapsedSec / 0.35F, 0.0F, 1.0F);
            float alpha = fadeIn * brightness;

            // 1. Dark deep-frost contact shadow anchoring the massive ice dome onto the ground
            drawGroundQuad(ps, buf, RenderType.entityTranslucent(glowTexLoc),
                    wx - cam.x, gy + 0.018D - cam.y, wz - cam.z,
                    6.4F, 8, 22, 42, (int) (alpha * 110));
            // 2. Broad icy cyan ground reflection pool
            drawGroundQuad(ps, buf, additiveGlowType,
                    wx - cam.x, gy + 0.030D - cam.y, wz - cam.z,
                    6.8F * breath, 56, 198, 255, (int) Math.min(255, alpha * flare * 115));
            // 3. Soft glowing frost ring sealing the base edge
            drawGroundQuad(ps, buf, additiveRingType,
                    wx - cam.x, gy + 0.038D - cam.y, wz - cam.z,
                    5.8F + (flare - 1.0F) * 1.4F, 140, 232, 255, (int) Math.min(255, alpha * flare * 115));
        }
    }

    private static void drawGroundQuad(PoseStack ps, MultiBufferSource buf, RenderType rt,
                                       double rx, double ry, double rz, float radius,
                                       int r, int g, int b, int a) {
        if (a <= 2) return;
        ps.pushPose();
        ps.translate(rx, ry, rz);
        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();
        Vector3f n = pose.transformNormal(0.0F, 1.0F, 0.0F, new Vector3f());
        VertexConsumer vc = buf.getBuffer(rt);
        vc.addVertex(mat, -radius, 0.0F, -radius).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, 0.0F, -radius).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, 0.0F, radius).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, -radius, 0.0F, radius).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        ps.popPose();
    }

    private static void drawBillboardHalo(PoseStack ps, MultiBufferSource buf, Quaternionf camRot,
                                          double rx, double ry, double rz, float radius,
                                          int r, int g, int b, int a) {
        if (a <= 2) return;
        ps.pushPose();
        ps.translate(rx, ry, rz);
        ps.mulPose(camRot);
        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();
        Vector3f n = pose.transformNormal(0.0F, 0.0F, 1.0F, new Vector3f());
        VertexConsumer vc = buf.getBuffer(additiveGlowType);
        vc.addVertex(mat, -radius, radius, 0.0F).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, radius, 0.0F).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, -radius, 0.0F).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, -radius, -radius, 0.0F).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        ps.popPose();
    }
}
