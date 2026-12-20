package yesman.epicfight.network.server;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.client.renderer.bbmodel.BbModelVfxClient;
import yesman.epicfight.network.ManagedCustomPacketPayload;

/** Removes all client-side native VFX instances belonging to one lifecycle key. */
public record SPStopBbModelVfx(String effectKey) implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, SPStopBbModelVfx> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,
            SPStopBbModelVfx::effectKey,
            SPStopBbModelVfx::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_STOP_BBMODEL_VFX;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> BbModelVfxClient.stop(this.effectKey));
    }
}
