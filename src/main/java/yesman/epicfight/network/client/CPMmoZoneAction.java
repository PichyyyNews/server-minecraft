package yesman.epicfight.network.client;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.zone.MmoZone;
import yesman.epicfight.world.zone.MmoZoneSavedData;

public record CPMmoZoneAction(int action, CompoundTag data) implements ManagedCustomPacketPayload {
    public static final int ACTION_SAVE = 0;
    public static final int ACTION_DELETE = 1;
    public static final int ACTION_TP = 2;

    public static final StreamCodec<FriendlyByteBuf, CPMmoZoneAction> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CPMmoZoneAction decode(FriendlyByteBuf buf) {
            int act = buf.readVarInt();
            CompoundTag tag = buf.readNbt();
            return new CPMmoZoneAction(act, tag == null ? new CompoundTag() : tag);
        }

        @Override
        public void encode(FriendlyByteBuf buf, CPMmoZoneAction value) {
            buf.writeVarInt(value.action);
            buf.writeNbt(value.data == null ? new CompoundTag() : value.data);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_MMO_ZONE_ACTION;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp) || sp.getServer() == null) return;
            if (!sp.isCreative() && !sp.hasPermissions(2)) {
                sp.displayClientMessage(Component.literal("Admin permission required.").withStyle(ChatFormatting.RED), true);
                return;
            }
            MmoZoneSavedData store = MmoZoneSavedData.get(sp.getServer());

            switch (this.action) {
                case ACTION_SAVE -> {
                    MmoZone zone = MmoZone.fromTag(this.data);
                    if (zone.vertices.size() < 3) {
                        sp.displayClientMessage(Component.literal("Need at least 3 corner points!").withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    store.putZone(zone);
                    MmoZoneSavedData.syncToAllAdmins(sp.getServer());
                    sp.displayClientMessage(Component.literal("Saved zone: " + zone.name + " [" + zone.type.tag + "]").withStyle(ChatFormatting.GREEN), true);
                }
                case ACTION_DELETE -> {
                    String id = this.data.getString("Id");
                    if (store.removeZone(id)) {
                        MmoZoneSavedData.syncToAllAdmins(sp.getServer());
                        sp.displayClientMessage(Component.literal("Zone deleted.").withStyle(ChatFormatting.YELLOW), true);
                    }
                }
                case ACTION_TP -> {
                    String id = this.data.getString("Id");
                    MmoZone z = store.getZone(id);
                    if (z != null) {
                        double[] c = z.getCentroidXZ();
                        double tx = z.hasSpawnPoint ? z.spawnX : c[0];
                        double ty = z.hasSpawnPoint ? z.spawnY : z.getDisplayY() + 1.0D;
                        double tz = z.hasSpawnPoint ? z.spawnZ : c[1];
                        sp.teleportTo(tx, ty, tz);
                    }
                }
                default -> {}
            }
        });
    }
}
