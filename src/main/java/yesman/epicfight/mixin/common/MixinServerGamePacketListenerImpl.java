package yesman.epicfight.mixin.common;

import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundRecipeBookChangeSettingsPacket;
import net.minecraft.network.protocol.game.ServerboundRecipeBookSeenRecipePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.world.mmo.MmoWorldProtection;

/**
 * Hard server-side enforcement of MMO control locks so modified/cheated clients
 * cannot bypass client-side blocks for Q-drop, F-offhand swap, 1-9 hotbar switching,
 * or the vanilla Recipe Book.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MixinServerGamePacketListenerImpl {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void epicfight$blockForbiddenPlayerActions(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (this.player == null || MmoWorldProtection.isExempt(this.player)) {
            return;
        }
        var action = packet.getAction();
        if (action == ServerboundPlayerActionPacket.Action.DROP_ITEM
                || action == ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS
                || action == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
            this.player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), cancellable = true)
    private void epicfight$lockMainHandSlotZero(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        if (this.player == null || MmoWorldProtection.isExempt(this.player)) {
            return;
        }
        if (packet.getSlot() != 0) {
            this.player.getInventory().selected = 0;
            this.player.connection.send(new ClientboundSetCarriedItemPacket(0));
            ci.cancel();
        }
    }

    @Inject(method = "handlePlaceRecipe", at = @At("HEAD"), cancellable = true)
    private void epicfight$blockPlaceRecipe(ServerboundPlaceRecipePacket packet, CallbackInfo ci) {
        if (this.player != null && !MmoWorldProtection.isExempt(this.player)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleRecipeBookChangeSettingsPacket", at = @At("HEAD"), cancellable = true)
    private void epicfight$blockRecipeBookSettings(ServerboundRecipeBookChangeSettingsPacket packet, CallbackInfo ci) {
        if (this.player != null && !MmoWorldProtection.isExempt(this.player)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleRecipeBookSeenRecipePacket", at = @At("HEAD"), cancellable = true)
    private void epicfight$blockRecipeBookSeen(ServerboundRecipeBookSeenRecipePacket packet, CallbackInfo ci) {
        if (this.player != null && !MmoWorldProtection.isExempt(this.player)) {
            ci.cancel();
        }
    }
}
