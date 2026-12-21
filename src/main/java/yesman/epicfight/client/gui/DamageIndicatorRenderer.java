package yesman.epicfight.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.server.SPDamageIndicator;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class DamageIndicatorRenderer {
    private static final List<FloatingText> ACTIVE = new CopyOnWriteArrayList<>();
    private static final Random RNG = new Random();

    private static final class FloatingText {
        double x, y, z;
        double vx, vy, vz;
        final String text;
        final int rgb;
        final byte type;
        final long spawnNanos;
        final float duration;

        FloatingText(double x, double y, double z, double vx, double vy, double vz, String text, int rgb, byte type, float duration) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.text = text;
            this.rgb = rgb;
            this.type = type;
            this.spawnNanos = System.nanoTime();
            this.duration = duration;
        }
    }

    private DamageIndicatorRenderer() {
    }

    public static void spawn(double x, double y, double z, float amount, byte type) {
        if (amount <= 0.01F) {
            return;
        }
        String numStr;
        if (amount >= 10.0F || Math.abs(amount - Math.round(amount)) < 0.05F) {
            numStr = String.valueOf(Math.max(1, Math.round(amount)));
        } else {
            numStr = String.format(Locale.ROOT, "%.1f", amount);
        }

        String label;
        int rgb;
        float duration;
        switch (type) {
            case SPDamageIndicator.TYPE_CRIT -> {
                label = numStr + "!";
                rgb = 0xFFB020;
                duration = 1.25F;
            }
            case SPDamageIndicator.TYPE_PLAYER_HURT -> {
                label = "-" + numStr;
                rgb = 0xFF4F4F;
                duration = 1.10F;
            }
            case SPDamageIndicator.TYPE_HEAL -> {
                label = "+" + numStr;
                rgb = 0x4ADE80;
                duration = 1.05F;
            }
            case SPDamageIndicator.TYPE_MAGIC -> {
                label = numStr;
                rgb = 0x5CC8FF;
                duration = 1.05F;
            }
            case SPDamageIndicator.TYPE_MAGIC_CRIT -> {
                label = numStr + "!";
                rgb = 0xC084FC;
                duration = 1.28F;
            }
            default -> {
                label = numStr;
                rgb = 0xFFFFFF;
                duration = 1.00F;
            }
        }

        // Slight random horizontal scatter so fast combos never overlap identically
        double ox = (RNG.nextDouble() - 0.5D) * 0.45D;
        double oz = (RNG.nextDouble() - 0.5D) * 0.45D;
        double vx = (RNG.nextDouble() - 0.5D) * 0.85D;
        double vz = (RNG.nextDouble() - 0.5D) * 0.85D;
        boolean isCrit = (type == SPDamageIndicator.TYPE_CRIT || type == SPDamageIndicator.TYPE_MAGIC_CRIT);
        double vy = isCrit ? 2.15D : 1.75D;

        ACTIVE.add(new FloatingText(x + ox, y, z + oz, vx, vy, vz, label, rgb, type, duration));
        if (ACTIVE.size() > 140) {
            ACTIVE.remove(0);
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            ACTIVE.clear();
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        Font font = mc.font;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        long now = System.nanoTime();

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        for (Iterator<FloatingText> it = ACTIVE.iterator(); it.hasNext(); ) {
            FloatingText ft = it.next();
            float age = (now - ft.spawnNanos) / 1_000_000_000.0F;
            if (age >= ft.duration) {
                ACTIVE.remove(ft);
                continue;
            }

            float progress = age / ft.duration;
            // Smooth parabolic float-up arc with gentle gravity
            double curX = ft.x + ft.vx * age * 0.7D;
            double curY = ft.y + ft.vy * age - 1.35D * age * age;
            double curZ = ft.z + ft.vz * age * 0.7D;

            // Fade out cleanly in the last 35% of lifetime
            float alphaF = progress < 0.65F ? 1.0F : 1.0F - (progress - 0.65F) / 0.35F;
            int alpha = Mth.clamp(Math.round(alphaF * 255.0F), 6, 255);
            int argb = (alpha << 24) | ft.rgb;
            int shadowArgb = (alpha << 24) | 0x0A0A0E;

            // Crisp scale pop-in (crits pop bigger!)
            boolean isCritPop = (ft.type == SPDamageIndicator.TYPE_CRIT || ft.type == SPDamageIndicator.TYPE_MAGIC_CRIT);
            float baseScale = isCritPop ? 0.036F : 0.025F;
            float pop;
            if (age < 0.12F) {
                float p = age / 0.12F;
                pop = isCritPop
                        ? Mth.lerp(p, 0.4F, 1.48F)
                        : Mth.lerp(p, 0.55F, 1.15F);
            } else if (age < 0.24F) {
                float p = (age - 0.12F) / 0.12F;
                pop = isCritPop
                        ? Mth.lerp(p, 1.48F, 1.05F)
                        : Mth.lerp(p, 1.15F, 0.95F);
            } else {
                pop = isCritPop ? 1.05F : 0.95F;
            }

            double dist = Math.sqrt(camPos.distanceToSqr(curX, curY, curZ));
            if (dist > 48.0D) continue;
            float scale = baseScale * pop;

            poseStack.pushPose();
            poseStack.translate(curX - camPos.x, curY - camPos.y, curZ - camPos.z);
            poseStack.mulPose(camera.rotation());
            poseStack.scale(scale, -scale, scale);

            Matrix4f mat = poseStack.last().pose();
            float tx = -font.width(ft.text) / 2.0F;
            // Draw crisp dark outline/shadow behind number for instant legibility anywhere
            font.drawInBatch(ft.text, tx + 0.9F, 0.9F, shadowArgb, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
            font.drawInBatch(ft.text, tx, 0.0F, argb, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }

        buffers.endBatch();
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }
}
