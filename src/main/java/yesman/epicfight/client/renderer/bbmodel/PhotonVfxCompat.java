package yesman.epicfight.client.renderer.bbmodel;

import net.neoforged.fml.ModList;

/**
 * Safe optional bridge to Photon 2 VFX engine.
 * Dedicated servers and clients without Photon installed will never load Photon classes.
 */
public final class PhotonVfxCompat {
    private static Boolean available = null;

    private PhotonVfxCompat() {}

    public static boolean isAvailable() {
        if (available == null) {
            available = ModList.get().isLoaded("photon") && ModList.get().isLoaded("ldlib2");
        }
        return available;
    }

    public static void startFireballFlight(String effectKey, double x, double y, double z) {
        if (!isAvailable() || effectKey == null || effectKey.isEmpty()) return;
        PhotonFireballVfx.startFlight(effectKey, x, y, z);
    }

    public static void stopFireballFlight(String effectKey) {
        if (!isAvailable() || effectKey == null || effectKey.isEmpty()) return;
        PhotonFireballVfx.stopFlight(effectKey);
        PhotonSkillVfx.stopFlight(effectKey);
    }

    public static void spawnFireballExplosion(double x, double y, double z) {
        if (!isAvailable()) return;
        PhotonFireballVfx.spawnExplosion(x, y, z);
    }

    public static void onVfxPlay(String modelPath, String animation, String effectKey,
                                 double x, double y, double z, float scale, float durationSec,
                                 boolean hasVelocity, int followEntityId) {
        if (!isAvailable()) return;
        PhotonSkillVfx.onVfxPlay(modelPath, animation, effectKey, x, y, z, scale, durationSec, hasVelocity, followEntityId);
    }
}
