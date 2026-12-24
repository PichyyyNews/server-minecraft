package yesman.epicfight.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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
 * Renders the open Starter Grimoire floating & gently orbiting around the player
 * whenever they hold it (while the hand item itself is hidden).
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

            // Orbit gently around the caster at chest/shoulder height
            double orbitAngle = timeSec * 1.45D;
            double radius = 0.88D;
            double ox = px + Math.cos(orbitAngle) * radius;
            double oz = pz + Math.sin(orbitAngle) * radius;
            double oy = py + 1.32D + Math.sin(timeSec * 2.8D) * 0.09D;

            ps.pushPose();
            ps.translate(ox - cam.x, oy - cam.y, oz - cam.z);
            float faceYaw = (float) (-Math.toDegrees(orbitAngle) + 90.0D);
            ps.mulPose(Axis.YP.rotationDegrees(faceYaw));
            ps.mulPose(Axis.XP.rotationDegrees(22.0F));
            float s = 0.56F;
            ps.scale(s, s, s);

            VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(OPEN_TEX));
            Matrix4f mat = ps.last().pose();
            int light = LightTexture.FULL_BRIGHT;
            vc.addVertex(mat, -0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
            vc.addVertex(mat, 0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
            vc.addVertex(mat, 0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
            vc.addVertex(mat, -0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);

            ps.popPose();
        }
        buf.endBatch();
    }
}
