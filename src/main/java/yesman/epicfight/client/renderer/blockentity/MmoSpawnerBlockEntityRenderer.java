package yesman.epicfight.client.renderer.blockentity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import yesman.epicfight.world.level.block.MmoSpawnerBlock;
import yesman.epicfight.world.level.block.entity.MmoSpawnerBlockEntity;

/**
 * Renders the MMO Spawner core, ground Spawn/Leash radius circles, and status label
 * strictly for admins (OP >= 2 or Creative). Completely invisible to regular players.
 */
public class MmoSpawnerBlockEntityRenderer implements BlockEntityRenderer<MmoSpawnerBlockEntity> {
    private final Font font;

    public MmoSpawnerBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public AABB getRenderBoundingBox(MmoSpawnerBlockEntity be) {
        double r = Math.max(be.getLeashRadius(), be.getSpawnRadius()) + 2.0D;
        return new AABB(be.getBlockPos()).inflate(r, 6.0D, r);
    }

    @Override
    public void render(MmoSpawnerBlockEntity be, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        if (!MmoSpawnerBlock.isAdmin(mc.player)) {
            return;
        }

        boolean enabled = be.isEnabled();
        int alive = be.getSyncedAliveCount();
        int maxAlive = be.getEffectiveMaxAlive();
        int nextSec = Math.max(0, (be.getSyncedRespawnTicks() + 19) / 20);

        float cr, cg, cb;
        if (!enabled) {
            cr = 0.58F; cg = 0.62F; cb = 0.68F; // Gray when disabled
        } else if (alive >= maxAlive) {
            cr = 0.20F; cg = 0.85F; cb = 0.60F; // Emerald when full
        } else {
            cr = 0.98F; cg = 0.75F; cb = 0.18F; // Gold when spawning
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        // 1) Subtle outer block bounding wireframe (shows exact clickable block hitbox for admins)
        LevelRenderer.renderLineBox(poseStack, lines, 0.08D, 0.08D, 0.08D, 0.92D, 0.92D, 0.92D,
                cr, cg, cb, 0.72F);

        // 2) Rotating inner core octahedron / diamond
        float spin = (be.getLevel() != null ? (be.getLevel().getGameTime() + partialTicks) : 0.0F) * 2.2F;
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.5D, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(spin));
        poseStack.mulPose(Axis.XP.rotationDegrees(35.264F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(45.0F));
        LevelRenderer.renderLineBox(poseStack, lines, -0.22D, -0.22D, -0.22D, 0.22D, 0.22D, 0.22D,
                enabled ? 0.35F : 0.6F, enabled ? 0.95F : 0.6F, enabled ? 1.0F : 0.6F, 0.95F);
        poseStack.popPose();

        // 3) Spawn Radius ring (cyan/emerald) on ground
        drawCircle(poseStack, lines, 0.5D, 0.07D, 0.5D, (float) be.getSpawnRadius(), 48,
                enabled ? 0.15F : 0.5F, enabled ? 0.92F : 0.5F, enabled ? 0.85F : 0.5F, 0.85F);

        // 4) Leash / Follow Radius ring (soft amber/orange) on ground
        drawCircle(poseStack, lines, 0.5D, 0.05D, 0.5D, (float) be.getLeashRadius(), 64,
                enabled ? 0.98F : 0.45F, enabled ? 0.52F : 0.45F, enabled ? 0.18F : 0.45F, 0.65F);

        // 5) Floating billboard text label (admin-only, within 24 blocks, zero Z-fighting)
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double distSq = cam.distanceToSqr(be.getBlockPos().getX() + 0.5D, be.getBlockPos().getY() + 0.5D, be.getBlockPos().getZ() + 0.5D);
        if (distSq <= 24.0D * 24.0D) {
            poseStack.pushPose();
            poseStack.translate(0.5D, 1.65D, 0.5D);
            poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float s = 0.024F;
            poseStack.scale(s, -s, s);
            Matrix4f mat = poseStack.last().pose();

            String line1 = (enabled ? "" : "[OFF] ") + "Spawner  Lv." + be.getMinLevel() + "-" + be.getMaxLevel();
            String line2 = alive >= maxAlive
                    ? ("Alive " + alive + "/" + maxAlive + "  |  FULL")
                    : ("Alive " + alive + "/" + maxAlive + "  |  Next " + nextSec + "s");
            String line3 = "R:" + (int) be.getSpawnRadius() + "  Leash:" + (int) be.getLeashRadius() + "  Pool:" + be.getEntries().size();

            int c1 = enabled ? 0xFFFDE68A : 0xFFA1A1AA;
            int c2 = alive >= maxAlive ? 0xFF6EE7B7 : 0xFFFBBF24;
            int c3 = 0xFFCBD5E1;

            drawCenteredText(line1, -11, c1, mat, buffers);
            drawCenteredText(line2, 0, c2, mat, buffers);
            drawCenteredText(line3, 11, c3, mat, buffers);
            poseStack.popPose();
        }
    }

    private void drawCenteredText(String text, int y, int color, Matrix4f mat, MultiBufferSource buffers) {
        float x = -this.font.width(text) / 2.0F;
        // Shadow + foreground using SEE_THROUGH (same technique as DamageIndicatorRenderer) to eliminate Z-fighting completely
        this.font.drawInBatch(text, x + 0.9F, y + 0.9F, 0xCC000000, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
        this.font.drawInBatch(text, x, y, color, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
    }

    private static void drawCircle(PoseStack poseStack, VertexConsumer vc,
                                   double cx, double cy, double cz, float radius, int segs,
                                   float r, float g, float b, float a) {
        PoseStack.Pose pose = poseStack.last();
        double step = Math.PI * 2.0D / segs;
        for (int i = 0; i < segs; i++) {
            double a0 = i * step;
            double a1 = (i + 1) * step;
            float x0 = (float) (cx + Math.cos(a0) * radius);
            float z0 = (float) (cz + Math.sin(a0) * radius);
            float x1 = (float) (cx + Math.cos(a1) * radius);
            float z1 = (float) (cz + Math.sin(a1) * radius);
            float nx = x1 - x0;
            float nz = z1 - z0;
            float len = (float) Math.sqrt(nx * nx + nz * nz);
            if (len < 1e-5F) len = 1.0F;
            nx /= len;
            nz /= len;
            vc.addVertex(pose, x0, (float) cy, z0).setColor(r, g, b, a).setNormal(pose, nx, 0.0F, nz);
            vc.addVertex(pose, x1, (float) cy, z1).setColor(r, g, b, a).setNormal(pose, nx, 0.0F, nz);
        }
    }
}
