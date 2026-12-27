package yesman.epicfight.mixin.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.config.ClientConfig;
import yesman.epicfight.config.MmoFirstRunDefaults;

import java.io.File;

@Mixin(Options.class)
public class MixinOptions {
    @Shadow
    @Final
    private File optionsFile;

    @Inject(method = "load", at = @At("HEAD"))
    private void epicfight$applyFirstRunDefaultOptions(CallbackInfo ci) {
        MmoFirstRunDefaults.applyDefaultOptionsIfNeeded(this.optionsFile);
    }

    // This mixin is used instead of a NeoForge/mod loader event to ensure that
    // any call to setCameraType(), from vanilla or other mods (e.g., Controlify),
    // automatically respects the user's camera perspective preference.
    // Doing this in core avoids relying on external events and keeps behavior consistent.
    @Inject(method = "setCameraType", at = @At("HEAD"), cancellable = true)
    private void onSetCameraType(CameraType requested, CallbackInfo ci) {
        final ClientConfig.CameraPerspectiveToggleMode preference = ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.get();
        final Options options = Minecraft.getInstance().options;

        switch (preference) {
            case VANILLA -> {
                // No-op
            }
            case SKIP_THIRD_PERSON_FRONT -> {
                if (requested == CameraType.THIRD_PERSON_FRONT) {
                    final CameraType current = options.getCameraType();
                    final CameraType replacement = (current == CameraType.FIRST_PERSON)
                            ? CameraType.THIRD_PERSON_BACK
                            : CameraType.FIRST_PERSON;

                    options.setCameraType(replacement);
                    ci.cancel();
                }
            }
        }
    }
}
