package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.network.server.SPSkinToneSync;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.world.character.CharacterHeight;
import yesman.epicfight.world.character.CharacterRace;
import yesman.epicfight.world.character.EyeColor;
import yesman.epicfight.world.character.FaceStyle;
import yesman.epicfight.world.character.FacialHairStyle;
import yesman.epicfight.world.character.HairColor;
import yesman.epicfight.world.character.HairStyle;
import yesman.epicfight.world.character.OutfitColor;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.character.SkinTone;

public record CPSetSkinTone(
        String skinToneId,
        String faceStyleId,
        String eyeColorId,
        String hairStyleId,
        String hairColorId,
        String facialHairId,
        String heightId,
        String shirtColorId,
        String pantsColorId,
        String shoesColorId
) implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, CPSetSkinTone> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CPSetSkinTone decode(ByteBuf buf) {
            return new CPSetSkinTone(
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)
            );
        }

        @Override
        public void encode(ByteBuf buf, CPSetSkinTone value) {
            ByteBufCodecs.STRING_UTF8.encode(buf, value.skinToneId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.faceStyleId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.eyeColorId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.hairStyleId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.hairColorId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.facialHairId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.heightId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.shirtColorId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.pantsColorId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.shoesColorId);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_SET_SKIN_TONE;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer serverPlayer)) {
                return;
            }
            boolean alreadyCustomized = PlayerCharacterData.isCustomized(serverPlayer);
            if (alreadyCustomized && !serverPlayer.isCreative()) {
                if (!consumeAppearanceTicket(serverPlayer)) {
                    serverPlayer.sendSystemMessage(
                            Component.literal("You need an Appearance Ticket.").withStyle(ChatFormatting.RED),
                            true
                    );
                    // Re-sync client back to server's saved appearance
                    resyncCurrent(serverPlayer);
                    return;
                }
                serverPlayer.level().playSound(
                        null,
                        serverPlayer.blockPosition(),
                        SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS,
                        0.9F,
                        1.15F
                );
                serverPlayer.sendSystemMessage(
                        Component.literal("Appearance updated! Ticket consumed.").withStyle(ChatFormatting.GOLD),
                        true
                );
            }

            SkinTone tone = SkinTone.byId(this.skinToneId);
            FaceStyle face = FaceStyle.byId(this.faceStyleId);
            EyeColor eyeColor = EyeColor.byId(this.eyeColorId);
            HairStyle hair = HairStyle.byId(this.hairStyleId);
            HairColor hairColor = HairColor.byId(this.hairColorId);
            FacialHairStyle facialHair = FacialHairStyle.byId(this.facialHairId);
            CharacterHeight height = CharacterRace.fromSkinTone(tone).resolveHeight(CharacterHeight.byId(this.heightId));
            OutfitColor shirtColor = OutfitColor.byId(this.shirtColorId, OutfitColor.LINEN);
            OutfitColor pantsColor = OutfitColor.byId(this.pantsColorId, OutfitColor.CHARCOAL);
            OutfitColor shoesColor = OutfitColor.byId(this.shoesColorId, OutfitColor.WARM_BROWN);
            PlayerCharacterData.setAppearance(serverPlayer, tone, face, eyeColor, hair, hairColor, facialHair, height, shirtColor, pantsColor, shoesColor);
            EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(
                    new SPSkinToneSync(serverPlayer.getUUID(), tone.getId(), face.getId(), eyeColor.getId(), hair.getId(), hairColor.getId(), facialHair.getId(), height.getId(), shirtColor.getId(), pantsColor.getId(), shoesColor.getId(), true, PlayerCharacterData.isHideHelmet(serverPlayer)),
                    serverPlayer
            );
        });
    }

    private static boolean consumeAppearanceTicket(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(EpicFightItems.APPEARANCE_TICKET.get())) {
                stack.shrink(1);
                player.inventoryMenu.broadcastChanges();
                if (player.containerMenu != player.inventoryMenu) {
                    player.containerMenu.broadcastChanges();
                }
                return true;
            }
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(EpicFightItems.APPEARANCE_TICKET.get())) {
                stack.shrink(1);
                player.inventoryMenu.broadcastChanges();
                if (player.containerMenu != player.inventoryMenu) {
                    player.containerMenu.broadcastChanges();
                }
                return true;
            }
        }
        return false;
    }

    private static void resyncCurrent(ServerPlayer p) {
        EpicFightNetworkManager.sendToPlayer(
                new SPSkinToneSync(
                        p.getUUID(),
                        PlayerCharacterData.getSkinTone(p).getId(),
                        PlayerCharacterData.getFaceStyle(p).getId(),
                        PlayerCharacterData.getEyeColor(p).getId(),
                        PlayerCharacterData.getHairStyle(p).getId(),
                        PlayerCharacterData.getHairColor(p).getId(),
                        PlayerCharacterData.getFacialHairStyle(p).getId(),
                        PlayerCharacterData.getHeight(p).getId(),
                        PlayerCharacterData.getShirtColor(p).getId(),
                        PlayerCharacterData.getPantsColor(p).getId(),
                        PlayerCharacterData.getShoesColor(p).getId(),
                        PlayerCharacterData.isCustomized(p),
                        PlayerCharacterData.isHideHelmet(p)
                ),
                p
        );
    }
}
