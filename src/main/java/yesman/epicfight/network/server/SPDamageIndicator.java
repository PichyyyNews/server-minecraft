package yesman.epicfight.network.server;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.client.gui.DamageIndicatorRenderer;
import yesman.epicfight.network.ManagedCustomPacketPayload;

public record SPDamageIndicator(double x, double y, double z, float amount, byte indicatorType) implements ManagedCustomPacketPayload {
    public static final byte TYPE_NORMAL = 0;
    public static final byte TYPE_CRIT = 1;
    public static final byte TYPE_PLAYER_HURT = 2;
    public static final byte TYPE_HEAL = 3;
    public static final byte TYPE_MAGIC = 4;
    public static final byte TYPE_MAGIC_CRIT = 5;

    public static final StreamCodec<ByteBuf, SPDamageIndicator> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, SPDamageIndicator::x,
            ByteBufCodecs.DOUBLE, SPDamageIndicator::y,
            ByteBufCodecs.DOUBLE, SPDamageIndicator::z,
            ByteBufCodecs.FLOAT, SPDamageIndicator::amount,
            ByteBufCodecs.BYTE, SPDamageIndicator::indicatorType,
            SPDamageIndicator::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_DAMAGE_INDICATOR;
    }

    public void handle(IPayloadContext context) {
        DamageIndicatorRenderer.spawn(this.x, this.y, this.z, this.amount, this.indicatorType);
    }
}
