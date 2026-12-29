package yesman.epicfight.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.inventory.WeaponSheatheManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders any equipped MMO Grimoire (starter_grimoire, t2_grimoire, t3_grimoire)
 * as a true 3D multi-part animated spellbook hovering smoothly on the player's RIGHT side.
 * - Sheathed: book closes gracefully and hovers calm.
 * - Drawn / Combat: book opens wide, revealing rune-inscribed pages with continuous 3D page-flip animations.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class FloatingGrimoireRenderer {
    private static final Map<UUID, Float> OPEN_STATE = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> FLIP_PHASE = new ConcurrentHashMap<>();
    private static final Map<String, BookTextures> TEXTURE_CACHE = new ConcurrentHashMap<>();
    private static long lastFrameNs = System.nanoTime();

    private record BookTextures(
            ResourceLocation coverBack,
            ResourceLocation spine,
            ResourceLocation coverFront,
            ResourceLocation pageLeft,
            ResourceLocation pageRight,
            ResourceLocation edges
    ) {}

    private FloatingGrimoireRenderer() {}

    private static BookTextures getTextures(String tier) {
        return TEXTURE_CACHE.computeIfAbsent(tier, t -> new BookTextures(
                EpicFightMod.identifier("textures/entity/grimoire/" + t + "_cover_back.png"),
                EpicFightMod.identifier("textures/entity/grimoire/" + t + "_spine.png"),
                EpicFightMod.identifier("textures/entity/grimoire/" + t + "_cover_front.png"),
                EpicFightMod.identifier("textures/entity/grimoire/" + t + "_page_left.png"),
                EpicFightMod.identifier("textures/entity/grimoire/" + t + "_page_right.png"),
                EpicFightMod.identifier("textures/entity/grimoire/" + t + "_edges.png")
        ));
    }

    private static String grimoireTier(ItemStack stack) {
        if (stack.isEmpty()) return null;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null || !id.getNamespace().equals(EpicFightMod.MODID)) return null;
        String p = id.getPath();
        if (p.equals("starter_grimoire")) return "starter";
        if (p.equals("t2_grimoire")) return "t2";
        if (p.equals("t3_grimoire")) return "t3";
        return null;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        long nowNs = System.nanoTime();
        float dt = Math.min(0.05F, Math.max(0.001F, (nowNs - lastFrameNs) / 1_000_000_000.0F));
        lastFrameNs = nowNs;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        double timeSec = nowNs / 1_000_000_000.0D;

        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isInvisible()) continue;

            String tier = grimoireTier(player.getMainHandItem());
            if (tier == null) {
                tier = grimoireTier(player.getOffhandItem());
            }
            if (tier == null) {
                OPEN_STATE.remove(player.getUUID());
                FLIP_PHASE.remove(player.getUUID());
                continue;
            }
            if (player == mc.player && mc.options.getCameraType().isFirstPerson()) continue;

            // Smooth open/close state driven by sheathed vs drawn combat stance
            boolean sheathed = (player == mc.player) && WeaponSheatheManager.isClientSheathed();
            float targetOpen = sheathed ? 0.0F : 1.0F;
            float open = OPEN_STATE.getOrDefault(player.getUUID(), targetOpen);
            open = Mth.lerp(Math.min(1.0F, dt * 4.5F), open, targetOpen);
            OPEN_STATE.put(player.getUUID(), open);

            float flipSpeed = sheathed ? 0.0F : (player.swinging ? 1.85F : 0.42F);
            float phase = FLIP_PHASE.getOrDefault(player.getUUID(), 0.0F) + dt * flipSpeed;
            if (phase > 1000.0F) phase -= 1000.0F;
            FLIP_PHASE.put(player.getUUID(), phase);

            double px = Mth.lerp(partial, player.xo, player.getX());
            double py = Mth.lerp(partial, player.yo, player.getY());
            double pz = Mth.lerp(partial, player.zo, player.getZ());

            // Always hover gracefully on the player's RIGHT side!
            float bodyYawDeg = Mth.lerp(partial, player.yBodyRotO, player.yBodyRot);
            float yawRad = bodyYawDeg * Mth.DEG_TO_RAD;
            double fwdX = -Math.sin(yawRad);
            double fwdZ = Math.cos(yawRad);
            double rightX = -fwdZ; // player's right-hand perpendicular vector
            double rightZ = fwdX;

            double sideDist = 0.72D;
            double fwdDist = 0.14D + open * 0.14D;
            double ox = px + rightX * sideDist + fwdX * fwdDist;
            double oz = pz + rightZ * sideDist + fwdZ * fwdDist;
            double bob = Math.sin(timeSec * 2.4D + player.getId()) * 0.06D;
            double oy = py + 1.38D + bob + open * 0.08D;

            BlockPos lightPos = BlockPos.containing(ox, oy, oz);
            int worldLight = LevelRenderer.getLightColor(mc.level, lightPos);
            int light = LightTexture.pack(
                    Math.max(10, LightTexture.block(worldLight)),
                    Math.max(10, LightTexture.sky(worldLight))
            );

            BookTextures tex = getTextures(tier);

            ps.pushPose();
            ps.translate(ox - cam.x, oy - cam.y, oz - cam.z);
            // Face outward along player's look/body yaw, angled slightly so the open pages face diagonally toward the player & camera
            ps.mulPose(Axis.YP.rotationDegrees(-bodyYawDeg + 180.0F - 18.0F));
            // Tilt upward gently so the open pages face UP toward the player's eyes like a hovering lectern!
            float tiltX = Mth.lerp(open, -8.0F, -24.0F) + (float) Math.sin(timeSec * 1.7D) * 3.0F;
            ps.mulPose(Axis.XP.rotationDegrees(tiltX));
            ps.mulPose(Axis.ZP.rotationDegrees((float) Math.cos(timeSec * 1.4D) * 3.5F));

            render3DBook(ps, buf, tex, open, phase, light);

            ps.popPose();
        }
        buf.endBatch();
    }

    /**
     * Renders the 3D multi-part book in local space:
     * +X = Right cover side, -X = Left cover side, +Y = Top of book, -Y = Bottom, +Z = Open pages face, -Z = Spine outer back.
     */
    private static void render3DBook(PoseStack ps, MultiBufferSource buf, BookTextures tex, float open, float phase, int light) {
        final float covW = 0.25F;
        final float covH = 0.34F;
        final float covT = 0.018F;
        final float spineW = 0.075F;
        final float pageW = 0.232F;
        final float pageH = 0.312F;
        final float pageT = 0.028F;

        // Hinge angle: 0 (closed) -> covers parallel (~86 deg from spine plane), 1 (open) -> spread wide (~12 deg)!
        float wingAngle = Mth.lerp(open, 84.0F, 14.0F);
        float halfSpine = spineW * 0.5F;

        // 1) Center Spine (always flat at Z=0, outer face points -Z)
        drawQuadZ(ps, buf, tex.spine(), -halfSpine, -covH * 0.5F, halfSpine, covH * 0.5F, -covT * 0.5F, false, light, 255, 255, 255);
        drawQuadZ(ps, buf, tex.edges(), -halfSpine, -covH * 0.5F, halfSpine, covH * 0.5F, covT * 0.5F, true, light, 220, 210, 195);

        // 2) LEFT WING (Back Cover + Left Page Stack) hinged at x = -halfSpine (+wingAngle folds -X forward toward +Z!)
        ps.pushPose();
        ps.translate(-halfSpine, 0.0F, 0.0F);
        ps.mulPose(Axis.YP.rotationDegrees(wingAngle));
        // Outer Back Cover (-Z)
        drawQuadZ(ps, buf, tex.coverBack(), -covW, -covH * 0.5F, 0.0F, covH * 0.5F, -covT, false, light, 255, 255, 255);
        // Inner Cover backing (+Z)
        drawQuadZ(ps, buf, tex.coverBack(), -covW, -covH * 0.5F, 0.0F, covH * 0.5F, 0.0F, true, light, 150, 130, 110);
        // Outer cover rim edges
        drawBoxEdges(ps, buf, tex.coverBack(), -covW, -covH * 0.5F, -covT, 0.0F, covH * 0.5F, 0.0F, light, 190, 175, 160);
        // Left Page Stack (top face = left open page texture, side edges = closed edges texture)
        drawQuadZ(ps, buf, tex.pageLeft(), -pageW, -pageH * 0.5F, -0.002F, pageH * 0.5F, pageT, true, light, 255, 255, 255);
        drawBoxEdges(ps, buf, tex.edges(), -pageW, -pageH * 0.5F, 0.0F, -0.002F, pageH * 0.5F, pageT, light, 235, 225, 210);
        ps.popPose();

        // 3) RIGHT WING (Front Cover with clasp/crest + Right Page Stack) hinged at x = +halfSpine (-wingAngle folds +X forward toward +Z!)
        ps.pushPose();
        ps.translate(halfSpine, 0.0F, 0.0F);
        ps.mulPose(Axis.YP.rotationDegrees(-wingAngle));
        // Outer Front Cover (-Z)
        drawQuadZ(ps, buf, tex.coverFront(), 0.0F, -covH * 0.5F, covW, covH * 0.5F, -covT, false, light, 255, 255, 255);
        // Inner Cover backing (+Z)
        drawQuadZ(ps, buf, tex.coverFront(), 0.0F, -covH * 0.5F, covW, covH * 0.5F, 0.0F, true, light, 150, 130, 110);
        drawBoxEdges(ps, buf, tex.coverFront(), 0.0F, -covH * 0.5F, -covT, covW, covH * 0.5F, 0.0F, light, 190, 175, 160);
        // Right Page Stack
        drawQuadZ(ps, buf, tex.pageRight(), 0.002F, -pageH * 0.5F, pageW, pageH * 0.5F, pageT, true, light, 255, 255, 255);
        drawBoxEdges(ps, buf, tex.edges(), 0.002F, -pageH * 0.5F, 0.0F, pageW, pageH * 0.5F, pageT, light, 235, 225, 210);
        ps.popPose();

        // 4) 2 Animated Flipping Pages gracefully arching from right stack to left stack when open!
        if (open > 0.35F) {
            float alphaVis = Mth.clamp((open - 0.35F) / 0.45F, 0.0F, 1.0F);
            for (int p = 0; p < 2; p++) {
                float t = (phase + p * 0.5F) % 1.0F;
                // Smooth cubic ease across the arc from right (+wingAngle) to left (180 - wingAngle)
                float ease = t * t * (3.0F - 2.0F * t);
                float flipDeg = Mth.lerp(ease, wingAngle, 180.0F - wingAngle);
                float liftZ = pageT + (float) Math.sin(ease * Math.PI) * 0.025F * alphaVis;

                ps.pushPose();
                ps.translate(0.0F, 0.0F, liftZ);
                ps.mulPose(Axis.YP.rotationDegrees(-flipDeg));
                // Page flips double-sided using right page on front, left page on back
                drawQuadZ(ps, buf, tex.pageRight(), 0.0F, -pageH * 0.5F, pageW * 0.96F, pageH * 0.5F, 0.002F, true, light, 255, 250, 240);
                drawQuadZ(ps, buf, tex.pageLeft(), 0.0F, -pageH * 0.5F, pageW * 0.96F, pageH * 0.5F, 0.001F, false, light, 245, 240, 230);
                ps.popPose();
            }
        }
    }

    /** Draws a quad lying on constant Z plane with clean 0..1 UVs. */
    private static void drawQuadZ(PoseStack ps, MultiBufferSource buf, ResourceLocation tex,
                                  float x0, float y0, float x1, float y1, float z,
                                  boolean facePlusZ, int light, int r, int g, int b) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(tex));
        Matrix4f m = ps.last().pose();
        float nz = facePlusZ ? 1.0F : -1.0F;
        if (facePlusZ) {
            vc.addVertex(m, x0, y1, z).setColor(r, g, b, 255).setUv(0.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
            vc.addVertex(m, x0, y0, z).setColor(r, g, b, 255).setUv(0.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
            vc.addVertex(m, x1, y0, z).setColor(r, g, b, 255).setUv(1.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
            vc.addVertex(m, x1, y1, z).setColor(r, g, b, 255).setUv(1.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
        } else {
            vc.addVertex(m, x1, y1, z).setColor(r, g, b, 255).setUv(0.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
            vc.addVertex(m, x1, y0, z).setColor(r, g, b, 255).setUv(0.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
            vc.addVertex(m, x0, y0, z).setColor(r, g, b, 255).setUv(1.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
            vc.addVertex(m, x0, y1, z).setColor(r, g, b, 255).setUv(1.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, nz);
        }
    }

    /** Draws the 4 side rim quads of an axis-aligned box (skipping front/back Z caps). */
    private static void drawBoxEdges(PoseStack ps, MultiBufferSource buf, ResourceLocation tex,
                                     float x0, float y0, float z0, float x1, float y1, float z1,
                                     int light, int r, int g, int b) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(tex));
        Matrix4f m = ps.last().pose();
        // Top (+Y)
        vc.addVertex(m, x0, y1, z0).setColor(r, g, b, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x0, y1, z1).setColor(r, g, b, 255).setUv(0, 0.15F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, 255).setUv(1, 0.15F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y1, z0).setColor(r, g, b, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        // Bottom (-Y)
        vc.addVertex(m, x0, y0, z1).setColor(r, g, b, 255).setUv(0, 0.85F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x1, y0, z0).setColor(r, g, b, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x1, y0, z1).setColor(r, g, b, 255).setUv(1, 0.85F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        // Left (-X)
        vc.addVertex(m, x0, y1, z0).setColor(r, g, b, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y0, z1).setColor(r, g, b, 255).setUv(0.25F, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y1, z1).setColor(r, g, b, 255).setUv(0.25F, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        // Right (+X)
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, 255).setUv(0.75F, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y0, z1).setColor(r, g, b, 255).setUv(0.75F, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y0, z0).setColor(r, g, b, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y1, z0).setColor(r, g, b, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
    }
}
