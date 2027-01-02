package yesman.epicfight.network.client;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.network.server.SPOpenMmoSpawner;
import yesman.epicfight.world.level.block.MmoSpawnerBlock;
import yesman.epicfight.world.level.block.entity.MmoSpawnerBlockEntity;

public record CPMmoSpawnerAction(BlockPos pos, int action, CompoundTag data) implements ManagedCustomPacketPayload {
    public static final int ACTION_SAVE = 0;
    public static final int ACTION_RECALL = 1;
    public static final int ACTION_CLEAR = 2;
    public static final int ACTION_FORCE_SPAWN = 3;
    public static final int ACTION_DELETE = 4;

    public static final StreamCodec<FriendlyByteBuf, CPMmoSpawnerAction> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CPMmoSpawnerAction decode(FriendlyByteBuf buf) {
            BlockPos p = buf.readBlockPos();
            int act = buf.readVarInt();
            CompoundTag tag = buf.readNbt();
            return new CPMmoSpawnerAction(p, act, tag == null ? new CompoundTag() : tag);
        }

        @Override
        public void encode(FriendlyByteBuf buf, CPMmoSpawnerAction value) {
            buf.writeBlockPos(value.pos);
            buf.writeVarInt(value.action);
            buf.writeNbt(value.data == null ? new CompoundTag() : value.data);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_MMO_SPAWNER_ACTION;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            if (!MmoSpawnerBlock.isAdmin(sp)) {
                sp.displayClientMessage(Component.literal("Admin permission required.").withStyle(ChatFormatting.RED), true);
                return;
            }
            if (!sp.level().isLoaded(this.pos)) return;
            if (!(sp.level().getBlockEntity(this.pos) instanceof MmoSpawnerBlockEntity be)) return;

            switch (this.action) {
                case ACTION_SAVE -> {
                    be.applyConfigTag(this.data);
                    sp.displayClientMessage(Component.literal("Spawner saved.").withStyle(ChatFormatting.GREEN), true);
                }
                case ACTION_RECALL -> {
                    int n = be.recallAllMobs();
                    sp.displayClientMessage(Component.literal("Recalled " + n + " mob(s) home.").withStyle(ChatFormatting.AQUA), true);
                    EpicFightNetworkManager.sendToPlayer(new SPOpenMmoSpawner(this.pos, be.buildSyncTag()), sp);
                }
                case ACTION_CLEAR -> {
                    int n = be.clearSpawnedMobs();
                    sp.displayClientMessage(Component.literal("Cleared " + n + " mob(s).").withStyle(ChatFormatting.YELLOW), true);
                    EpicFightNetworkManager.sendToPlayer(new SPOpenMmoSpawner(this.pos, be.buildSyncTag()), sp);
                }
                case ACTION_FORCE_SPAWN -> {
                    boolean ok = be.forceSpawnOne();
                    sp.displayClientMessage(
                            Component.literal(ok ? "Spawned 1 mob." : "Failed to spawn (empty or invalid pool).")
                                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED),
                            true
                    );
                    EpicFightNetworkManager.sendToPlayer(new SPOpenMmoSpawner(this.pos, be.buildSyncTag()), sp);
                }
                case ACTION_DELETE -> {
                    int n = be.clearSpawnedMobs();
                    sp.level().removeBlock(this.pos, false);
                    sp.displayClientMessage(
                            Component.literal("Spawner deleted (" + n + " mob(s) cleared).").withStyle(ChatFormatting.RED),
                            true
                    );
                }
                default -> {}
            }
        });
    }
}
