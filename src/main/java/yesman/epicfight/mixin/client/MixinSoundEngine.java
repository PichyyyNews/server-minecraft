package yesman.epicfight.mixin.client;

import com.mojang.blaze3d.audio.Listener;
import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Anchors the OpenAL sound listener at the player's eye position while zoomed out in third-person,
 * keeping stereo orientation synced to the camera so sounds near the player stay loud and clear.
 */
@Mixin(SoundEngine.class)
public abstract class MixinSoundEngine {
    @Shadow
    @Final
    private Listener listener;

    @Inject(method = "updateSource(Lnet/minecraft/client/Camera;)V", at = @At("TAIL"))
    private void epicfight$anchorListenerToPlayer(Camera camera, CallbackInfo ci) {
        if (!camera.isDetached()) return;
        Minecraft mc = Minecraft.getInstance();
        Entity focus = camera.getEntity();
        if (mc.player == null || focus != mc.player) return;

        ListenerTransform current = this.listener.getTransform();
        Vec3 playerEarPos = mc.player.getEyePosition(camera.getPartialTickTime());
        this.listener.setTransform(new ListenerTransform(playerEarPos, current.forward(), current.up()));
    }
}
