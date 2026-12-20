package yesman.epicfight.mixin.client;

import com.mojang.blaze3d.audio.Listener;
import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Anchors the OpenAL sound listener position to the player's eye position while in third-person
 * (works on the async sound thread too), keeping stereo orientation synced to the camera.
 */
@Mixin(Listener.class)
public abstract class MixinListener {
    @ModifyVariable(method = "setTransform(Lcom/mojang/blaze3d/audio/ListenerTransform;)V", at = @At("HEAD"), argsOnly = true)
    private ListenerTransform epicfight$anchorListenerToPlayer(ListenerTransform transform) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return transform;
        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.getMainCamera() : null;
        if (camera == null || !camera.isDetached()) return transform;
        if (camera.getEntity() != mc.player) return transform;

        Vec3 playerEarPos = mc.player.getEyePosition(camera.getPartialTickTime());
        return new ListenerTransform(playerEarPos, transform.forward(), transform.up());
    }
}
