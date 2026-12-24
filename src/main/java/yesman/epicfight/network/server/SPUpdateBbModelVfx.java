package yesman.epicfight.network.server;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.client.renderer.bbmodel.BbModelVfxClient;
import yesman.epicfight.network.ManagedCustomPacketPayload;

/** Updates an existing moving VFX instance without restarting its animation. */
public record SPUpdateBbModelVfx(String effectKey, double x, double y, double z, float yaw)
        implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, SPUpdateBbModelVfx> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SPUpdateBbModelVfx::effectKey,
            ByteBufCodecs.DOUBLE, SPUpdateBbModelVfx::x,
            ByteBufCodecs.DOUBLE, SPUpdateBbModelVfx::y,
            ByteBufCodecs.DOUBLE, SPUpdateBbModelVfx::z,
            ByteBufCodecs.FLOAT, SPUpdateBbModelVfx::yaw,
            SPUpdateBbModelVfx::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_UPDATE_BBMODEL_VFX;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> BbModelVfxClient.update(effectKey, x, y, z, yaw));
    }
}
