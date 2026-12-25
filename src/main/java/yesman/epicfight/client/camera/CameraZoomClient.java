package yesman.epicfight.client.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import yesman.epicfight.main.EpicFightMod;

/**
 * Smooth mouse-wheel third-person camera zoom (45% close-up up to 400% distance).
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class CameraZoomClient {
    private static final float MIN_ZOOM = 0.45F;
    private static final float MAX_ZOOM = 4.00F; // 400% of default distance
    private static final float DEFAULT_ZOOM = 1.00F;

    private static float targetZoom = DEFAULT_ZOOM;
    private static float currentZoom = DEFAULT_ZOOM;
    private static long lastFrameNanos = System.nanoTime();

    private CameraZoomClient() {}

    public static float getTargetZoom() {
        return targetZoom;
    }

    public static void reset() {
        targetZoom = DEFAULT_ZOOM;
        currentZoom = DEFAULT_ZOOM;
    }

    /** Returns the smoothly interpolated zoom multiplier, advancing frame-rate-independently. */
    public static float getSmoothedMultiplier() {
        long now = System.nanoTime();
        float dt = Math.min(0.1F, Math.max(0.0F, (now - lastFrameNanos) / 1_000_000_000.0F));
        lastFrameNanos = now;

        // Smooth exponential approach toward targetZoom
        float factor = 1.0F - (float) Math.exp(-10.0F * dt);
        currentZoom = Mth.lerp(factor, currentZoom, targetZoom);
        if (Math.abs(currentZoom - targetZoom) < 0.001F) {
            currentZoom = targetZoom;
        }
        return currentZoom;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) return;
        if (mc.options.getCameraType().isFirstPerson()) return;

        double dy = event.getScrollDeltaY();
        if (Math.abs(dy) < 0.001D) return;

        // Scale step proportionally so zooming feels natural both close-up and at 400%
        float step = Math.max(0.12F, targetZoom * 0.14F);
        targetZoom = Mth.clamp(targetZoom - (float) dy * step, MIN_ZOOM, MAX_ZOOM);
        event.setCanceled(true);
    }
}
