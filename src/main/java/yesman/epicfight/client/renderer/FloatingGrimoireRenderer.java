package yesman.epicfight.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightItems;

/**
 * Renders the open Starter Grimoire as a genuine 3D pixel-extruded Minecraft item model
 * floating & orbiting beside the player while always facing the player's camera.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class FloatingGrimoireRenderer {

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

            ItemStack grimoireStack = ItemStack.EMPTY;
            if (player.getMainHandItem().is(EpicFightItems.STARTER_GRIMOIRE.get())) {
                grimoireStack = player.getMainHandItem();
            } else if (player.getOffhandItem().is(EpicFightItems.STARTER_GRIMOIRE.get())) {
                grimoireStack = player.getOffhandItem();
            }
            if (grimoireStack.isEmpty()) continue;
            if (player == mc.player && mc.options.getCameraType().isFirstPerson()) continue;

            double px = Mth.lerp(partial, player.xo, player.getX());
            double py = Mth.lerp(partial, player.yo, player.getY());
            double pz = Mth.lerp(partial, player.zo, player.getZ());

            double orbitAngle = timeSec * 1.45D;
            double radius = 0.88D;
            double ox = px + Math.cos(orbitAngle) * radius;
            double oz = pz + Math.sin(orbitAngle) * radius;
            double oy = py + 1.32D + Math.sin(timeSec * 2.8D) * 0.09D;

            BlockPos lightPos = BlockPos.containing(ox, oy, oz);
            int worldLight = LevelRenderer.getLightColor(mc.level, lightPos);
            int light = LightTexture.pack(
                    Math.max(11, LightTexture.block(worldLight)),
                    Math.max(11, LightTexture.sky(worldLight))
            );

            ps.pushPose();
            ps.translate(ox - cam.x, oy - cam.y, oz - cam.z);
            // Billboard toward the player's camera so the open pages always face the screen
            ps.mulPose(event.getCamera().rotation());
            // Subtle 3D tilt & gentle sway so the extruded pixel thickness shows clearly like a held item
            float swayYaw = (float) (Math.sin(timeSec * 2.0D) * 11.0D);
            float swayPitch = -10.0F + (float) (Math.cos(timeSec * 1.6D) * 5.0D);
            ps.mulPose(Axis.YP.rotationDegrees(swayYaw));
            ps.mulPose(Axis.XP.rotationDegrees(swayPitch));
            // Scale XY and boost Z slightly for chunky 3D held-item book thickness
            ps.scale(0.66F, 0.66F, 1.35F);

            // HEAD perspective in starter_grimoire.json bakes starter_grimoire_open via minecraft:item/generated
            mc.getItemRenderer().renderStatic(
                    grimoireStack,
                    ItemDisplayContext.HEAD,
                    light,
                    OverlayTexture.NO_OVERLAY,
                    ps,
                    buf,
                    mc.level,
                    player.getId()
            );

            ps.popPose();
        }
        buf.endBatch();
    }
}
