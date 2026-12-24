package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.network.server.SPSkinToneSync;
import yesman.epicfight.world.character.PlayerCharacterData;

/**
 * Toggles whether the player's equipped head armor is hidden visually to reveal their 3D hair.
 */
public record CPToggleHideHelmet() implements ManagedCustomPacketPayload {
    public static final CPToggleHideHelmet INSTANCE = new CPToggleHideHelmet();
    public static final StreamCodec<ByteBuf, CPToggleHideHelmet> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_TOGGLE_HIDE_HELMET;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                boolean next = !PlayerCharacterData.isHideHelmet(sp);
                PlayerCharacterData.setHideHelmet(sp, next);
                EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(
                        new SPSkinToneSync(
                                sp.getUUID(),
                                PlayerCharacterData.getSkinTone(sp).getId(),
                                PlayerCharacterData.getFaceStyle(sp).getId(),
                                PlayerCharacterData.getEyeColor(sp).getId(),
                                PlayerCharacterData.getHairStyle(sp).getId(),
                                PlayerCharacterData.getHairColor(sp).getId(),
                                PlayerCharacterData.getFacialHairStyle(sp).getId(),
                                PlayerCharacterData.getHeight(sp).getId(),
                                PlayerCharacterData.getShirtColor(sp).getId(),
                                PlayerCharacterData.getPantsColor(sp).getId(),
                                PlayerCharacterData.getShoesColor(sp).getId(),
                                PlayerCharacterData.isCustomized(sp),
                                next
                        ),
                        sp
                );
            }
        });
    }
}
