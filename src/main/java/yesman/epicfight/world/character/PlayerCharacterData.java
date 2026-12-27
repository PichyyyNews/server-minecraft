package yesman.epicfight.world.character;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import yesman.epicfight.main.EpicFightMod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerCharacterData {
    private static final String TAG_ROOT = "epicfight_character";
    private static final String TAG_SKIN_TONE = "skin_tone";
    private static final String TAG_FACE_STYLE = "face_style";
    private static final String TAG_EYE_COLOR = "eye_color";
    private static final String TAG_HAIR_STYLE = "hair_style";
    private static final String TAG_HAIR_COLOR = "hair_color";
    private static final String TAG_FACIAL_HAIR = "facial_hair";
    private static final String TAG_HEIGHT = "height";
    private static final String TAG_SHIRT_COLOR = "shirt_color";
    private static final String TAG_PANTS_COLOR = "pants_color";
    private static final String TAG_SHOES_COLOR = "shoes_color";
    private static final String TAG_CUSTOMIZED = "customized";
    private static final String TAG_HIDE_HELMET = "hide_helmet";
    private static final ResourceLocation MOD_SCALE = EpicFightMod.identifier("character_height_scale");

    private static final Map<UUID, SkinTone> CLIENT_SKIN_TONES = new ConcurrentHashMap<>();
    private static final Map<UUID, FaceStyle> CLIENT_FACE_STYLES = new ConcurrentHashMap<>();
    private static final Map<UUID, EyeColor> CLIENT_EYE_COLORS = new ConcurrentHashMap<>();
    private static final Map<UUID, HairStyle> CLIENT_HAIR_STYLES = new ConcurrentHashMap<>();
    private static final Map<UUID, HairColor> CLIENT_HAIR_COLORS = new ConcurrentHashMap<>();
    private static final Map<UUID, FacialHairStyle> CLIENT_FACIAL_HAIRS = new ConcurrentHashMap<>();
    private static final Map<UUID, CharacterHeight> CLIENT_HEIGHTS = new ConcurrentHashMap<>();
    private static final Map<UUID, OutfitColor> CLIENT_SHIRT_COLORS = new ConcurrentHashMap<>();
    private static final Map<UUID, OutfitColor> CLIENT_PANTS_COLORS = new ConcurrentHashMap<>();
    private static final Map<UUID, OutfitColor> CLIENT_SHOES_COLORS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> CLIENT_HIDE_HELMET = new ConcurrentHashMap<>();
    private static boolean clientCustomized = true;

    private PlayerCharacterData() {
    }

    private static CompoundTag getOrCreateTag(Player player) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(TAG_ROOT, Tag.TAG_COMPOUND)) {
            CompoundTag tag = new CompoundTag();
            tag.putString(TAG_SKIN_TONE, SkinTone.NORMAL.getId());
            tag.putString(TAG_FACE_STYLE, FaceStyle.FACE_01.getId());
            tag.putString(TAG_EYE_COLOR, EyeColor.BLACK.getId());
            tag.putString(TAG_HAIR_STYLE, HairStyle.MORNING.getId());
            tag.putString(TAG_HAIR_COLOR, HairColor.NATURAL.getId());
            tag.putString(TAG_FACIAL_HAIR, FacialHairStyle.NONE.getId());
            tag.putString(TAG_HEIGHT, CharacterHeight.MEDIUM.getId());
            tag.putString(TAG_SHIRT_COLOR, OutfitColor.LINEN.getId());
            tag.putString(TAG_PANTS_COLOR, OutfitColor.CHARCOAL.getId());
            tag.putString(TAG_SHOES_COLOR, OutfitColor.WARM_BROWN.getId());
            tag.putBoolean(TAG_CUSTOMIZED, false);
            tag.putBoolean(TAG_HIDE_HELMET, false);
            persistent.put(TAG_ROOT, tag);
        }
        return persistent.getCompound(TAG_ROOT);
    }

    public static SkinTone getSkinTone(Player player) {
        return SkinTone.byId(getOrCreateTag(player).getString(TAG_SKIN_TONE));
    }

    public static FaceStyle getFaceStyle(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_FACE_STYLE) ? FaceStyle.byId(tag.getString(TAG_FACE_STYLE)) : FaceStyle.FACE_01;
    }

    public static EyeColor getEyeColor(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_EYE_COLOR) ? EyeColor.byId(tag.getString(TAG_EYE_COLOR)) : EyeColor.BLACK;
    }

    public static HairStyle getHairStyle(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_HAIR_STYLE) ? HairStyle.byId(tag.getString(TAG_HAIR_STYLE)) : HairStyle.MORNING;
    }

    public static HairColor getHairColor(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_HAIR_COLOR) ? HairColor.byId(tag.getString(TAG_HAIR_COLOR)) : HairColor.NATURAL;
    }

    public static FacialHairStyle getFacialHairStyle(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_FACIAL_HAIR) ? FacialHairStyle.byId(tag.getString(TAG_FACIAL_HAIR)) : FacialHairStyle.NONE;
    }

    public static CharacterHeight getHeight(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_HEIGHT) ? CharacterHeight.byId(tag.getString(TAG_HEIGHT)) : CharacterHeight.MEDIUM;
    }

    public static OutfitColor getShirtColor(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_SHIRT_COLOR) ? OutfitColor.byId(tag.getString(TAG_SHIRT_COLOR), OutfitColor.LINEN) : OutfitColor.LINEN;
    }

    public static OutfitColor getPantsColor(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_PANTS_COLOR) ? OutfitColor.byId(tag.getString(TAG_PANTS_COLOR), OutfitColor.CHARCOAL) : OutfitColor.CHARCOAL;
    }

    public static OutfitColor getShoesColor(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return tag.contains(TAG_SHOES_COLOR) ? OutfitColor.byId(tag.getString(TAG_SHOES_COLOR), OutfitColor.WARM_BROWN) : OutfitColor.WARM_BROWN;
    }

    public static void applyHeight(Player player) {
        AttributeInstance instance = player.getAttribute(Attributes.SCALE);
        if (instance == null) return;
        instance.removeModifier(MOD_SCALE);
        double delta = getHeight(player).getScale() - 1.0D;
        if (Math.abs(delta) > 1.0E-4D) {
            instance.addPermanentModifier(new AttributeModifier(MOD_SCALE, delta, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    public static boolean isCustomized(Player player) {
        return getOrCreateTag(player).getBoolean(TAG_CUSTOMIZED);
    }

    public static boolean isHideHelmet(Player player) {
        return getOrCreateTag(player).getBoolean(TAG_HIDE_HELMET);
    }

    public static void setHideHelmet(Player player, boolean hide) {
        getOrCreateTag(player).putBoolean(TAG_HIDE_HELMET, hide);
    }

    /** Resets character appearance back to default uncustomized state (triggers CharacterCreationScreen). */
    public static void reset(Player player) {
        player.getPersistentData().remove(TAG_ROOT);
        getOrCreateTag(player);
        applyHeight(player);
    }

    public static void setAppearance(Player player, SkinTone tone, FaceStyle face, EyeColor eyeColor, HairStyle hair, HairColor hairColor, FacialHairStyle facialHair, CharacterHeight height, OutfitColor shirtColor, OutfitColor pantsColor, OutfitColor shoesColor) {
        CharacterHeight resolvedHeight = CharacterRace.fromSkinTone(tone).resolveHeight(height);
        CompoundTag tag = getOrCreateTag(player);
        tag.putString(TAG_SKIN_TONE, tone.getId());
        tag.putString(TAG_FACE_STYLE, face.getId());
        tag.putString(TAG_EYE_COLOR, eyeColor.getId());
        tag.putString(TAG_HAIR_STYLE, hair.getId());
        tag.putString(TAG_HAIR_COLOR, hairColor.getId());
        tag.putString(TAG_FACIAL_HAIR, facialHair.getId());
        tag.putString(TAG_HEIGHT, resolvedHeight.getId());
        tag.putString(TAG_SHIRT_COLOR, shirtColor.getId());
        tag.putString(TAG_PANTS_COLOR, pantsColor.getId());
        tag.putString(TAG_SHOES_COLOR, shoesColor.getId());
        tag.putBoolean(TAG_CUSTOMIZED, true);
        applyHeight(player);
    }

    public static void updateClient(UUID uuid, SkinTone tone, FaceStyle face, EyeColor eyeColor, HairStyle hair, HairColor hairColor, FacialHairStyle facialHair, CharacterHeight height, OutfitColor shirtColor, OutfitColor pantsColor, OutfitColor shoesColor, boolean customized, boolean isLocalPlayer) {
        updateClient(uuid, tone, face, eyeColor, hair, hairColor, facialHair, height, shirtColor, pantsColor, shoesColor, customized, isClientHideHelmet(uuid), isLocalPlayer);
    }

    public static void updateClient(UUID uuid, SkinTone tone, FaceStyle face, EyeColor eyeColor, HairStyle hair, HairColor hairColor, FacialHairStyle facialHair, CharacterHeight height, OutfitColor shirtColor, OutfitColor pantsColor, OutfitColor shoesColor, boolean customized, boolean hideHelmet, boolean isLocalPlayer) {
        CLIENT_SKIN_TONES.put(uuid, tone);
        CLIENT_FACE_STYLES.put(uuid, face);
        CLIENT_EYE_COLORS.put(uuid, eyeColor);
        CLIENT_HAIR_STYLES.put(uuid, hair);
        CLIENT_HAIR_COLORS.put(uuid, hairColor);
        CLIENT_FACIAL_HAIRS.put(uuid, facialHair);
        CLIENT_HEIGHTS.put(uuid, height);
        CLIENT_SHIRT_COLORS.put(uuid, shirtColor);
        CLIENT_PANTS_COLORS.put(uuid, pantsColor);
        CLIENT_SHOES_COLORS.put(uuid, shoesColor);
        CLIENT_HIDE_HELMET.put(uuid, hideHelmet);
        if (isLocalPlayer) {
            clientCustomized = customized;
        }
    }

    public static SkinTone getClientSkinTone(UUID uuid) {
        return CLIENT_SKIN_TONES.getOrDefault(uuid, SkinTone.NORMAL);
    }

    public static FaceStyle getClientFaceStyle(UUID uuid) {
        return CLIENT_FACE_STYLES.getOrDefault(uuid, FaceStyle.FACE_01);
    }

    public static EyeColor getClientEyeColor(UUID uuid) {
        return CLIENT_EYE_COLORS.getOrDefault(uuid, EyeColor.BLACK);
    }

    public static HairStyle getClientHairStyle(UUID uuid) {
        return CLIENT_HAIR_STYLES.getOrDefault(uuid, HairStyle.MORNING);
    }

    public static HairColor getClientHairColor(UUID uuid) {
        return CLIENT_HAIR_COLORS.getOrDefault(uuid, HairColor.NATURAL);
    }

    public static FacialHairStyle getClientFacialHairStyle(UUID uuid) {
        return CLIENT_FACIAL_HAIRS.getOrDefault(uuid, FacialHairStyle.NONE);
    }

    public static CharacterHeight getClientHeight(UUID uuid) {
        return CLIENT_HEIGHTS.getOrDefault(uuid, CharacterHeight.MEDIUM);
    }

    public static OutfitColor getClientShirtColor(UUID uuid) {
        return CLIENT_SHIRT_COLORS.getOrDefault(uuid, OutfitColor.LINEN);
    }

    public static OutfitColor getClientPantsColor(UUID uuid) {
        return CLIENT_PANTS_COLORS.getOrDefault(uuid, OutfitColor.CHARCOAL);
    }

    public static OutfitColor getClientShoesColor(UUID uuid) {
        return CLIENT_SHOES_COLORS.getOrDefault(uuid, OutfitColor.WARM_BROWN);
    }

    public static boolean isClientCustomized() {
        return clientCustomized;
    }

    public static boolean isClientHideHelmet(UUID uuid) {
        return Boolean.TRUE.equals(CLIENT_HIDE_HELMET.get(uuid));
    }
}
