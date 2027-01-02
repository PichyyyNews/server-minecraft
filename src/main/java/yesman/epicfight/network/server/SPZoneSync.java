package yesman.epicfight.network.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;

public record SPZoneSync(CompoundTag data) implements ManagedCustomPacketPayload {
    public static final StreamCodec<FriendlyByteBuf, SPZoneSync> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SPZoneSync decode(FriendlyByteBuf buf) {
            CompoundTag t = buf.readNbt();
            return new SPZoneSync(t == null ? new CompoundTag() : t);
        }

        @Override
        public void encode(FriendlyByteBuf buf, SPZoneSync value) {
            buf.writeNbt(value.data == null ? new CompoundTag() : value.data);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_ZONE_SYNC;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> yesman.epicfight.client.zone.MmoZoneClientCache.applySyncTag(this.data));
    }
}
