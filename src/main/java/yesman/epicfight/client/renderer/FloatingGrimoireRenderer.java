package yesman.epicfight.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightItems;

/**
 * Renders the open Starter Grimoire floating & gently orbiting around the player,
 * always facing the camera (billboarded) with subtle 3D thickness.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class FloatingGrimoireRenderer {
    private static final ResourceLocation OPEN_TEX = EpicFightMod.identifier("textures/item/starter_grimoire_open.png");

    private FloatingGrimoireRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        double timeSec = System.currentTimeMillis() / 1000.0D;

        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isInvisible()) continue;
            boolean holding = player.getMainHandItem().is(EpicFightItems.STARTER_GRIMOIRE.get())
                    || player.getOffhandItem().is(EpicFightItems.STARTER_GRIMOIRE.get());
            if (!holding) continue;
            if (player == mc.player && mc.options.getCameraType().isFirstPerson()) continue;

            double px = Mth.lerp(partial, player.xo, player.getX());
            double py = Mth.lerp(partial, player.yo, player.getY());
            double pz = Mth.lerp(partial, player.zo, player.getZ());

            double orbitAngle = timeSec * 1.45D;
            double radius = 0.88D;
            double ox = px + Math.cos(orbitAngle) * radius;
            double oz = pz + Math.sin(orbitAngle) * radius;
            double oy = py + 1.32D + Math.sin(timeSec * 2.8D) * 0.09D;

            ps.pushPose();
            ps.translate(ox - cam.x, oy - cam.y, oz - cam.z);
            // Always face the player's camera (billboard)
            ps.mulPose(event.getCamera().rotation());
            float s = 0.56F;
            ps.scale(s, s, s);

            VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(OPEN_TEX));
            Matrix4f mat = ps.last().pose();
            int light = LightTexture.FULL_BRIGHT;
            float hz = 0.045F; // subtle 3D thickness

            // Front face (+hz)
            quad(vc, mat, -0.5F, -0.5F, hz, 0.5F, -0.5F, hz, 0.5F, 0.5F, hz, -0.5F, 0.5F, hz, 0, 1, 1, 0, light);
            // Back face (-hz)
            quad(vc, mat, 0.5F, -0.5F, -hz, -0.5F, -0.5F, -hz, -0.5F, 0.5F, -hz, 0.5F, 0.5F, -hz, 0, 1, 1, 0, light);
            // 4 thickness edges (sampling center edge texel)
            quad(vc, mat, -0.5F, 0.5F, hz, 0.5F, 0.5F, hz, 0.5F, 0.5F, -hz, -0.5F, 0.5F, -hz, 0.45F, 0.25F, 0.55F, 0.30F, light);
            quad(vc, mat, -0.5F, -0.5F, -hz, 0.5F, -0.5F, -hz, 0.5F, -0.5F, hz, -0.5F, -0.5F, hz, 0.45F, 0.70F, 0.55F, 0.75F, light);
            quad(vc, mat, -0.5F, -0.5F, -hz, -0.5F, -0.5F, hz, -0.5F, 0.5F, hz, -0.5F, 0.5F, -hz, 0.15F, 0.45F, 0.20F, 0.55F, light);
            quad(vc, mat, 0.5F, -0.5F, hz, 0.5F, -0.5F, -hz, 0.5F, 0.5F, -hz, 0.5F, 0.5F, hz, 0.80F, 0.45F, 0.85F, 0.55F, light);

            ps.popPose();
        }
        buf.endBatch();
    }

    private static void quad(VertexConsumer vc, Matrix4f mat,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float u0, float v0, float u1, float v1, int light) {
        vc.addVertex(mat, x0, y0, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(mat, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(mat, x2, y2, z2).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(mat, x3, y3, z3).setColor(255, 255, 255, 255).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
    }
}
