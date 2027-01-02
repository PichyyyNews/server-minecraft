package yesman.epicfight.client.zone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.zone.MmoZone;

import java.util.List;

/**
 * Renders glowing polygon zone boundaries, corner pillars, spawn markers, and draft vertices
 * STRICTLY in Creative mode (hidden completely from Survival players, even OP accounts).
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class MmoZoneRenderer {
    private MmoZoneRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isCreative()) return;
        if (MmoZoneClientCache.ZONES.isEmpty() && MmoZoneClientCache.DRAFT_VERTICES.isEmpty()) return;

        Camera cam = event.getCamera();
        Vec3 camPos = cam.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Font font = mc.font;
        ResourceLocation curDim = mc.level.dimension().location();

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        // 1) Render saved zones in current dimension
        if (MmoZoneClientCache.showAllZones) {
            for (MmoZone z : MmoZoneClientCache.ZONES) {
                if (!z.dimension.equals(curDim) || z.vertices.size() < 2) continue;
                renderPolygon(poseStack, lines, z.vertices, z.type.r, z.type.g, z.type.b, 0.90F, true, 3.0F);
                // Render town spawn beacon if configured
                if (z.hasSpawnPoint) {
                    drawPillar(poseStack, lines, z.spawnX, z.spawnY, z.spawnZ, 3.5F, 0.25F, 0.85F, 1.0F, 1.0F);
                    drawDiamond(poseStack, lines, z.spawnX, z.spawnY + 1.0D, z.spawnZ, 0.45F, 0.35F, 0.95F, 1.0F, 1.0F);
                }
                // Floating zone label at centroid
                double[] c = z.getCentroidXZ();
                double ly = z.getDisplayY() + 2.8D;
                if (camPos.distanceToSqr(c[0], ly, c[1]) <= 96.0D * 96.0D) {
                    drawLabel(poseStack, cam, font, buffers, c[0], ly, c[1],
                            z.name + " [" + z.type.tag + "]" + (z.defaultRespawn ? " ★" : ""), z.type.argb);
                }
            }
        }

        // 2) Render admin's active draft polygon (bright cyan)
        List<BlockPos> draft = MmoZoneClientCache.DRAFT_VERTICES;
        if (!draft.isEmpty()) {
            renderPolygon(poseStack, lines, draft, 0.22F, 0.85F, 1.0F, 1.0F, draft.size() >= 3, 4.0F);
            for (int i = 0; i < draft.size(); i++) {
                BlockPos p = draft.get(i);
                drawLabel(poseStack, cam, font, buffers, p.getX() + 0.5D, p.getY() + 2.0D, p.getZ() + 0.5D,
                        "P" + (i + 1), 0xFF38BDF8);
            }
        }

        poseStack.popPose();
        RenderSystem.lineWidth(1.0F);
        buffers.endBatch(RenderType.lines());
        buffers.endBatch();
    }

    private static void renderPolygon(PoseStack ps, VertexConsumer vc, List<BlockPos> pts,
                                      float r, float g, float b, float a, boolean closed, float pillarH) {
        PoseStack.Pose pose = ps.last();
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            BlockPos p0 = pts.get(i);
            double x0 = p0.getX() + 0.5D;
            double y0 = p0.getY() + 1.05D;
            double z0 = p0.getZ() + 0.5D;
            // Vertical corner pillar
            drawPillar(ps, vc, x0, p0.getY() + 1.0D, z0, pillarH, r, g, b, a);

            // Connect to next corner (and back to start when closed)
            int nextIdx = i + 1;
            if (nextIdx >= n) {
                if (!closed || n < 3) break;
                nextIdx = 0;
            }
            BlockPos p1 = pts.get(nextIdx);
            double x1 = p1.getX() + 0.5D;
            double y1 = p1.getY() + 1.05D;
            double z1 = p1.getZ() + 0.5D;

            // Ground edge + upper rim edge (fence-like visibility around city walls!)
            drawLine(pose, vc, (float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1, r, g, b, a);
            drawLine(pose, vc, (float) x0, (float) (y0 + pillarH - 0.1F), (float) z0,
                    (float) x1, (float) (y1 + pillarH - 0.1F), (float) z1, r, g, b, a * 0.65F);
        }
    }

    private static void drawPillar(PoseStack ps, VertexConsumer vc, double x, double y, double z, float h,
                                   float r, float g, float b, float a) {
        PoseStack.Pose pose = ps.last();
        drawLine(pose, vc, (float) x, (float) y, (float) z, (float) x, (float) (y + h), (float) z, r, g, b, a);
    }

    private static void drawDiamond(PoseStack ps, VertexConsumer vc, double cx, double cy, double cz, float s,
                                    float r, float g, float b, float a) {
        PoseStack.Pose pose = ps.last();
        float x = (float) cx, y = (float) cy, z = (float) cz;
        drawLine(pose, vc, x, y + s, z, x + s, y, z, r, g, b, a);
        drawLine(pose, vc, x, y + s, z, x - s, y, z, r, g, b, a);
        drawLine(pose, vc, x, y + s, z, x, y, z + s, r, g, b, a);
        drawLine(pose, vc, x, y + s, z, x, y, z - s, r, g, b, a);
        drawLine(pose, vc, x, y - s, z, x + s, y, z, r, g, b, a);
        drawLine(pose, vc, x, y - s, z, x - s, y, z, r, g, b, a);
        drawLine(pose, vc, x, y - s, z, x, y, z + s, r, g, b, a);
        drawLine(pose, vc, x, y - s, z, x, y, z - s, r, g, b, a);
    }

    private static void drawLine(PoseStack.Pose pose, VertexConsumer vc,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 float r, float g, float b, float a) {
        float nx = x1 - x0, ny = y1 - y0, nz = z1 - z0;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-5F) len = 1.0F;
        nx /= len; ny /= len; nz /= len;
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }

    private static void drawLabel(PoseStack ps, Camera cam, Font font, MultiBufferSource buffers,
                                  double x, double y, double z, String text, int color) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(cam.rotation());
        float s = 0.032F;
        ps.scale(s, -s, s);
        Matrix4f mat = ps.last().pose();
        float tx = -font.width(text) / 2.0F;
        font.drawInBatch(text, tx + 0.9F, 0.9F, 0xCC000000, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        font.drawInBatch(text, tx, 0.0F, color, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }
}
