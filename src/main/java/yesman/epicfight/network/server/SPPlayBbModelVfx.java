package yesman.epicfight.network.server;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.client.renderer.bbmodel.BbModelVfxClient;
import yesman.epicfight.network.ManagedCustomPacketPayload;

/**
 * Plays a native .bbmodel VFX on clients.
 * When `flipbookFrames > 1`, `modelPath` is treated as a prefix (e.g. `bbmodels/bloodmoon_vampire/vfx_bloodmoon_slash`)
 * and the client runs ONE continuous bone animation from `_1.bbmodel` while swapping textures from `_1.._N.bbmodel`
 * every `ticksPerFrame` ticks — matching ModelEngine's `remapmodel` / `changepart` 1:1 with zero flicker.
 */
public record SPPlayBbModelVfx(
        String modelPath,
        String animation,
        double x,
        double y,
        double z,
        double yOffset,
        float yaw,
        float scale,
        float durationSec,
        float speed,
        int followEntityId,
        int flipbookFrames,
        int ticksPerFrame,
        String hideBone,
        float hideBoneAfterSec,
        boolean fadeBrightness,
        String effectKey,
        float vx,
        float vy,
        float vz,
        float accelPerTick
) implements ManagedCustomPacketPayload {

    /** Convenience constructor for single non-flipbook models. */
    public SPPlayBbModelVfx(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId) {
        this(modelPath, animation, x, y, z, yOffset, yaw, scale, durationSec, speed, followEntityId,
                0, 1, "", -1.0F, false, "", 0.0F, 0.0F, 0.0F, 1.0F);
    }

    public SPPlayBbModelVfx(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId,
                            int flipbookFrames, int ticksPerFrame, String hideBone, float hideBoneAfterSec,
                            boolean fadeBrightness, String effectKey) {
        this(modelPath, animation, x, y, z, yOffset, yaw, scale, durationSec, speed, followEntityId,
                flipbookFrames, ticksPerFrame, hideBone, hideBoneAfterSec, fadeBrightness, effectKey,
                0.0F, 0.0F, 0.0F, 1.0F);
    }

    public SPPlayBbModelVfx(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId,
                            int flipbookFrames, int ticksPerFrame, String hideBone, float hideBoneAfterSec,
                            boolean fadeBrightness, String effectKey,
                            float vx, float vy, float vz, float accelPerTick) {
        this.modelPath = modelPath;
        this.animation = animation;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yOffset = yOffset;
        this.yaw = yaw;
        this.scale = scale;
        this.durationSec = durationSec;
        this.speed = speed;
        this.followEntityId = followEntityId;
        this.flipbookFrames = flipbookFrames;
        this.ticksPerFrame = ticksPerFrame;
        this.hideBone = hideBone;
        this.hideBoneAfterSec = hideBoneAfterSec;
        this.fadeBrightness = fadeBrightness;
        this.effectKey = effectKey == null ? "" : effectKey;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.accelPerTick = accelPerTick;
    }

    public SPPlayBbModelVfx(String modelPath, String animation, double x, double y, double z, double yOffset,
                            float yaw, float scale, float durationSec, float speed, int followEntityId,
                            int flipbookFrames, int ticksPerFrame, String hideBone, float hideBoneAfterSec,
                            boolean fadeBrightness) {
        this(modelPath, animation, x, y, z, yOffset, yaw, scale, durationSec, speed, followEntityId,
                flipbookFrames, ticksPerFrame, hideBone, hideBoneAfterSec, fadeBrightness, "",
                0.0F, 0.0F, 0.0F, 1.0F);
    }

    public static final StreamCodec<ByteBuf, SPPlayBbModelVfx> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SPPlayBbModelVfx decode(ByteBuf buf) {
            return new SPPlayBbModelVfx(
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf)
            );
        }

        @Override
        public void encode(ByteBuf buf, SPPlayBbModelVfx v) {
            ByteBufCodecs.STRING_UTF8.encode(buf, v.modelPath);
            ByteBufCodecs.STRING_UTF8.encode(buf, v.animation);
            ByteBufCodecs.DOUBLE.encode(buf, v.x);
            ByteBufCodecs.DOUBLE.encode(buf, v.y);
            ByteBufCodecs.DOUBLE.encode(buf, v.z);
            ByteBufCodecs.DOUBLE.encode(buf, v.yOffset);
            ByteBufCodecs.FLOAT.encode(buf, v.yaw);
            ByteBufCodecs.FLOAT.encode(buf, v.scale);
            ByteBufCodecs.FLOAT.encode(buf, v.durationSec);
            ByteBufCodecs.FLOAT.encode(buf, v.speed);
            ByteBufCodecs.VAR_INT.encode(buf, v.followEntityId);
            ByteBufCodecs.VAR_INT.encode(buf, v.flipbookFrames);
            ByteBufCodecs.VAR_INT.encode(buf, v.ticksPerFrame);
            ByteBufCodecs.STRING_UTF8.encode(buf, v.hideBone == null ? "" : v.hideBone);
            ByteBufCodecs.FLOAT.encode(buf, v.hideBoneAfterSec);
            ByteBufCodecs.BOOL.encode(buf, v.fadeBrightness);
            ByteBufCodecs.STRING_UTF8.encode(buf, v.effectKey == null ? "" : v.effectKey);
            ByteBufCodecs.FLOAT.encode(buf, v.vx);
            ByteBufCodecs.FLOAT.encode(buf, v.vy);
            ByteBufCodecs.FLOAT.encode(buf, v.vz);
            ByteBufCodecs.FLOAT.encode(buf, v.accelPerTick);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_PLAY_BBMODEL_VFX;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() ->
                BbModelVfxClient.play(
                        this.modelPath,
                        this.animation,
                        this.x,
                        this.y,
                        this.z,
                        this.yOffset,
                        this.yaw,
                        this.scale,
                        this.durationSec,
                        this.speed,
                        this.followEntityId,
                        this.flipbookFrames,
                        this.ticksPerFrame,
                        this.hideBone,
                        this.hideBoneAfterSec,
                        this.fadeBrightness,
                        this.effectKey,
                        this.vx,
                        this.vy,
                        this.vz,
                        this.accelPerTick
                )
        );
    }
}
