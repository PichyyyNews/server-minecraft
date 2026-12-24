package yesman.epicfight.network.server;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.character.CharacterHeight;
import yesman.epicfight.world.character.EyeColor;
import yesman.epicfight.world.character.FaceStyle;
import yesman.epicfight.world.character.FacialHairStyle;
import yesman.epicfight.world.character.HairColor;
import yesman.epicfight.world.character.HairStyle;
import yesman.epicfight.world.character.OutfitColor;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.character.SkinTone;

import java.util.UUID;

public record SPSkinToneSync(
        UUID playerUuid,
        String skinToneId,
        String faceStyleId,
        String eyeColorId,
        String hairStyleId,
        String hairColorId,
        String facialHairId,
        String heightId,
        String shirtColorId,
        String pantsColorId,
        String shoesColorId,
        boolean customized,
        boolean hideHelmet
) implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, SPSkinToneSync> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SPSkinToneSync decode(ByteBuf buf) {
            return new SPSkinToneSync(
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf)
            );
        }

        @Override
        public void encode(ByteBuf buf, SPSkinToneSync value) {
            UUIDUtil.STREAM_CODEC.encode(buf, value.playerUuid);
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
            ByteBufCodecs.BOOL.encode(buf, value.customized);
            ByteBufCodecs.BOOL.encode(buf, value.hideHelmet);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_SKIN_TONE_SYNC;
    }

    public void handle(IPayloadContext context) {
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = context.player() != null && context.player().getUUID().equals(this.playerUuid);
        PlayerCharacterData.updateClient(
                this.playerUuid,
                SkinTone.byId(this.skinToneId),
                FaceStyle.byId(this.faceStyleId),
                EyeColor.byId(this.eyeColorId),
                HairStyle.byId(this.hairStyleId),
                HairColor.byId(this.hairColorId),
                FacialHairStyle.byId(this.facialHairId),
                CharacterHeight.byId(this.heightId),
                OutfitColor.byId(this.shirtColorId, OutfitColor.LINEN),
                OutfitColor.byId(this.pantsColorId, OutfitColor.CHARCOAL),
                OutfitColor.byId(this.shoesColorId, OutfitColor.WARM_BROWN),
                this.customized,
                this.hideHelmet,
                isLocal
        );
        if (isLocal && !this.customized && mc.screen == null) {
            mc.setScreen(new yesman.epicfight.client.gui.screen.CharacterCreationScreen());
        }
    }
}
