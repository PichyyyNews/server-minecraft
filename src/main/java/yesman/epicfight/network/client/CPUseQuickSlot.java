package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.inventory.MmoInventoryMenu;
import yesman.epicfight.world.inventory.QuickSlotUseManager;

/**
 * Handles Quick Slot (1-3) hold-to-eat/drink start/cancel and right-click instant bag consume
 * without ever switching away from the locked Main Hand weapon slot.
 */
public record CPUseQuickSlot(int containerSlot, byte action) implements ManagedCustomPacketPayload {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_CANCEL = 1;
    public static final byte ACTION_INSTANT = 2;

    public static final StreamCodec<ByteBuf, CPUseQuickSlot> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            CPUseQuickSlot::containerSlot,
            ByteBufCodecs.BYTE,
            CPUseQuickSlot::action,
            CPUseQuickSlot::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_USE_QUICK_SLOT;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (this.action == ACTION_CANCEL) {
                QuickSlotUseManager.cancelServerUse(player);
                return;
            }
            if (this.action == ACTION_START) {
                QuickSlotUseManager.startServerUse(player, this.containerSlot);
                return;
            }
            // ACTION_INSTANT (right-click consume directly inside bag/inventory)
            int slot = this.containerSlot;
            if (slot < 1 || (slot > 3 && (slot < 9 || slot > 35))) {
                return;
            }
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.isEmpty() || !MmoInventoryMenu.isAllowedInQuickSlot(stack)) {
                return;
            }
            if (QuickSlotUseManager.canHoldConsume(player, stack)) {
                ItemStack result = stack.finishUsingItem(player.level(), player);
                if (result.is(Items.GLASS_BOTTLE)) {
                    QuickSlotUseManager.routeEmptyBottleToBackpack(player, result);
                    result = ItemStack.EMPTY;
                }
                player.getInventory().setItem(slot, result);
                player.level().playSound(
                        null,
                        player.blockPosition(),
                        stack.getItem() instanceof PotionItem ? SoundEvents.GENERIC_DRINK : SoundEvents.GENERIC_EAT,
                        SoundSource.PLAYERS,
                        0.8F,
                        1.0F
                );
                player.inventoryMenu.broadcastChanges();
                if (player.containerMenu != player.inventoryMenu) {
                    player.containerMenu.broadcastChanges();
                }
            }
        });
    }
}
