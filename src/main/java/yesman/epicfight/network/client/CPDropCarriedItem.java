package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.inventory.MmoInventoryMenu;

/**
 * Drops the item stack currently carried on the cursor in MmoInventoryScreen
 * when placed onto the dedicated DROP slot (left-click = full stack, right-click = 1 item).
 */
public record CPDropCarriedItem(boolean dropAll) implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, CPDropCarriedItem> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            CPDropCarriedItem::dropAll,
            CPDropCarriedItem::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_DROP_CARRIED_ITEM;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof MmoInventoryMenu menu)) {
                return;
            }
            ItemStack carried = menu.getCarried();
            if (carried.isEmpty()) {
                return;
            }

            ItemStack toDrop;
            if (this.dropAll || carried.getCount() <= 1) {
                toDrop = carried.copy();
                menu.setCarried(ItemStack.EMPTY);
            } else {
                toDrop = carried.split(1);
                menu.setCarried(carried);
            }

            yesman.epicfight.world.mmo.MmoWorldProtection.runWithAllowedDrop(() -> player.drop(toDrop, true));
            player.level().playSound(
                    null,
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUNDLE_DROP_CONTENTS,
                    SoundSource.PLAYERS,
                    0.65F,
                    0.95F + player.getRandom().nextFloat() * 0.1F
            );
            menu.broadcastChanges();
        });
    }
}
