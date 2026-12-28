package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.mmo.MmoWorldProtection;

/**
 * Sent when a player presses F while looking at an allowed interactive map block
 * (wooden Doors, Fence Gates, Buttons, or Levers).
 */
public record CPInteractBlock(BlockPos pos) implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, CPInteractBlock> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            CPInteractBlock::pos,
            CPInteractBlock::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_INTERACT_BLOCK;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) {
                return;
            }
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            if (!level.isLoaded(this.pos) || !MmoWorldProtection.isWithinInteractRange(player, this.pos)) {
                return;
            }
            BlockState state = level.getBlockState(this.pos);
            if (!MmoWorldProtection.isAllowedInteractBlock(state)) {
                return;
            }
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(this.pos), Direction.UP, this.pos, false);
            state.useWithoutItem(level, player, hit);
        });
    }
}
