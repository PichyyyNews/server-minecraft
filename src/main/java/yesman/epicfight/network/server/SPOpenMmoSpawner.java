package yesman.epicfight.network.server;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;

public record SPOpenMmoSpawner(BlockPos pos, CompoundTag data) implements ManagedCustomPacketPayload {
    public static final StreamCodec<FriendlyByteBuf, SPOpenMmoSpawner> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SPOpenMmoSpawner decode(FriendlyByteBuf buf) {
            return new SPOpenMmoSpawner(buf.readBlockPos(), buf.readNbt());
        }

        @Override
        public void encode(FriendlyByteBuf buf, SPOpenMmoSpawner value) {
            buf.writeBlockPos(value.pos);
            buf.writeNbt(value.data);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_OPEN_MMO_SPAWNER;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (this.data == null) return;
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null && (mc.player.isCreative() || mc.player.hasPermissions(2))) {
                mc.setScreen(new yesman.epicfight.client.gui.screen.MmoSpawnerConfigScreen(this.pos, this.data));
            }
        });
    }
}
