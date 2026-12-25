package yesman.epicfight.client.gui;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.client.gui.screen.CharacterCreationScreen;
import yesman.epicfight.network.server.SPSkinToneSync;
import yesman.epicfight.world.character.CharacterHeight;
import yesman.epicfight.world.character.EyeColor;
import yesman.epicfight.world.character.FaceStyle;
import yesman.epicfight.world.character.FacialHairStyle;
import yesman.epicfight.world.character.HairColor;
import yesman.epicfight.world.character.HairStyle;
import yesman.epicfight.world.character.OutfitColor;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.character.SkinTone;

/**
 * Client-only handler for {@link SPSkinToneSync} so dedicated servers never load client Screen classes.
 */
public final class CharacterAppearanceClientHandler {
    private CharacterAppearanceClientHandler() {}

    public static void handleSkinToneSync(SPSkinToneSync msg, IPayloadContext context) {
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = context.player() != null && context.player().getUUID().equals(msg.playerUuid());
        PlayerCharacterData.updateClient(
                msg.playerUuid(),
                SkinTone.byId(msg.skinToneId()),
                FaceStyle.byId(msg.faceStyleId()),
                EyeColor.byId(msg.eyeColorId()),
                HairStyle.byId(msg.hairStyleId()),
                HairColor.byId(msg.hairColorId()),
                FacialHairStyle.byId(msg.facialHairId()),
                CharacterHeight.byId(msg.heightId()),
                OutfitColor.byId(msg.shirtColorId(), OutfitColor.LINEN),
                OutfitColor.byId(msg.pantsColorId(), OutfitColor.CHARCOAL),
                OutfitColor.byId(msg.shoesColorId(), OutfitColor.WARM_BROWN),
                msg.customized(),
                msg.hideHelmet(),
                isLocal
        );
        if (isLocal && !msg.customized() && mc.screen == null) {
            mc.setScreen(new CharacterCreationScreen());
        }
    }
}
