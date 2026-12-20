package yesman.epicfight.client.gui.screen;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPSetSkinTone;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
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

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public class CharacterCreationScreen extends Screen {
    private static final int LEFT_PANEL_W = 122;
    private static final int RIGHT_PANEL_W = 156;
    private static final int PANEL_MARGIN = 12;

    private static final int RACE_CELL_W = 40;
    private static final int RACE_CELL_H = 32;
    private static final int RACE_GAP = 6;
    private static final int HUMAN_SWATCH = 20;
    private static final int HUMAN_SWATCH_GAP = 6;
    private static final int HEAD_BOX_W = 48;
    private static final int HEAD_BOX_H = 38;
    private static final int SWATCH_SIZE = 15;
    private static final int SWATCH_GAP = 3;
    private static final int OUTFIT_SWATCH = 9;
    private static final int OUTFIT_GAP = 2;
    private static final int CLOSE_SIZE = 18;
    private static final int MIN_UI_W = 560;
    private static final int MIN_UI_H = 368;

    private float uiScale = 1.0F;

    private static final int COLOR_TITLE = 0xFFF2D69A;
    private static final int COLOR_LABEL = 0xFFD9C7B4;
    private static final int COLOR_MUTED = 0xFFB09E8B;
    private static final int COLOR_SELECTED = 0xFFF2C94C;
    private static final int COLOR_BORDER_DARK = 0xFF281E1A;

    private SkinTone selectedTone = SkinTone.NORMAL;
    private FaceStyle selectedFace = FaceStyle.FACE_01;
    private HairStyle selectedHair = HairStyle.MORNING;
    private HairColor selectedHairColor = HairColor.NATURAL;
    private FacialHairStyle selectedFacialHair = FacialHairStyle.NONE;
    private CharacterHeight selectedHeight = CharacterHeight.MEDIUM;
    private OutfitColor selectedShirtColor = OutfitColor.LINEN;
    private OutfitColor selectedPantsColor = OutfitColor.CHARCOAL;
    private OutfitColor selectedShoesColor = OutfitColor.WARM_BROWN;
    private final Random random = new Random();

    // Interactive center camera (drag to rotate hero in place, scroll to smoothly zoom camera to face)
    private float previewYaw = 180.0F;
    private float previewPitch = 0.0F;
    private float previewZoom = 1.0F;
    private float smoothZoom = 1.0F;
    private boolean draggingPreview = false;

    private final CampfireSceneRenderer campfireScene = new CampfireSceneRenderer();

    private final Map<CharacterRace, RemotePlayer> racePreviewEntities = new EnumMap<>(CharacterRace.class);
    private RemotePlayer heroEntity;
    private RemotePlayer facePreviewEntity;
    private RemotePlayer hairPreviewEntity;
    private RemotePlayer beardPreviewEntity;

    private final Button[] heightButtons = new Button[CharacterHeight.values().length];
    private int closeBtnX;
    private int closeBtnY;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null && !PlayerCharacterData.isClientCustomized()) {
            mc.setScreen(new CharacterCreationScreen());
        }
    }

    public CharacterCreationScreen() {
        super(Component.literal("Character Customization"));
    }

    @Override
    protected void init() {
        super.init();
        this.uiScale = Math.min(1.0F, Math.min(this.width / (float) MIN_UI_W, this.height / (float) MIN_UI_H));
        Minecraft mc = this.minecraft;
        if (mc != null && mc.player != null) {
            UUID uuid = mc.player.getUUID();
            this.selectedTone = PlayerCharacterData.getClientSkinTone(uuid);
            this.selectedFace = PlayerCharacterData.getClientFaceStyle(uuid);
            this.selectedHair = PlayerCharacterData.getClientHairStyle(uuid);
            this.selectedHairColor = PlayerCharacterData.getClientHairColor(uuid);
            this.selectedFacialHair = PlayerCharacterData.getClientFacialHairStyle(uuid);
            this.selectedHeight = CharacterRace.fromSkinTone(this.selectedTone).resolveHeight(PlayerCharacterData.getClientHeight(uuid));
            this.selectedShirtColor = PlayerCharacterData.getClientShirtColor(uuid);
            this.selectedPantsColor = PlayerCharacterData.getClientPantsColor(uuid);
            this.selectedShoesColor = PlayerCharacterData.getClientShoesColor(uuid);
            if (this.selectedFace == FaceStyle.NONE) this.selectedFace = FaceStyle.FACE_01;
            if (this.selectedHair == HairStyle.NONE) this.selectedHair = HairStyle.MORNING;
        }

        if (mc != null && mc.level != null) {
            this.racePreviewEntities.clear();
            for (CharacterRace race : CharacterRace.values()) {
                this.racePreviewEntities.put(race, makeDummy(mc, "epicfight_race_" + race.getId()));
            }
            this.heroEntity = makeDummy(mc, "epicfight_hero_preview");
            this.facePreviewEntity = makeDummy(mc, "epicfight_face_preview");
            this.hairPreviewEntity = makeDummy(mc, "epicfight_hair_preview");
            this.beardPreviewEntity = makeDummy(mc, "epicfight_beard_preview");
            this.syncPreviewAppearances();
        }

        this.buildVanillaButtons();
    }

    private void buildVanillaButtons() {
        int lpX = leftPanelX();
        int rpX = rightPanelX();
        int pTop = panelTop();
        int rCenter = rpX + RIGHT_PANEL_W / 2;

        // Left panel: Height vanilla Minecraft Buttons
        int raceGridY = pTop + 31;
        int toneBarY = raceGridY + 4 * (RACE_CELL_H + RACE_GAP) + 14;
        int heightY = toneBarY + HUMAN_SWATCH + 10;
        CharacterHeight[] heights = CharacterHeight.values();
        for (int i = 0; i < heights.length; i++) {
            final CharacterHeight h = heights[i];
            int bx = lpX + 10;
            int by = heightY + 12 + i * 22;
            int bw = LEFT_PANEL_W - 20;
            String label = h.getDisplayName() + " (" + Math.round(h.getScale() * 100) + "%)";
            Button btn = this.addRenderableWidget(
                    Button.builder(Component.literal(label), b -> {
                                this.selectedHeight = h;
                                this.syncPreviewAppearances();
                                this.updateHeightButtonStates();
                            })
                            .bounds(bx, by, bw, 20)
                            .build()
            );
            this.heightButtons[i] = btn;
        }
        this.updateHeightButtonStates();

        // Right panel: < > vanilla arrow Buttons for Face, Hair, Beard
        int faceRowY = pTop + 24;
        int hairRowY = pTop + 82;
        int beardRowY = pTop + 140;

        this.addRenderableWidget(Button.builder(Component.literal("<"), b -> { this.selectedFace = this.selectedFace.prev(); this.syncPreviewAppearances(); }).bounds(rCenter - 52, faceRowY + 18, 20, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(">"), b -> { this.selectedFace = this.selectedFace.next(); this.syncPreviewAppearances(); }).bounds(rCenter + 32, faceRowY + 18, 20, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("<"), b -> { this.selectedHair = this.selectedHair.prev(); this.syncPreviewAppearances(); }).bounds(rCenter - 52, hairRowY + 18, 20, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(">"), b -> { this.selectedHair = this.selectedHair.next(); this.syncPreviewAppearances(); }).bounds(rCenter + 32, hairRowY + 18, 20, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("<"), b -> { this.selectedFacialHair = this.selectedFacialHair.prev(); this.syncPreviewAppearances(); }).bounds(rCenter - 52, beardRowY + 18, 20, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(">"), b -> { this.selectedFacialHair = this.selectedFacialHair.next(); this.syncPreviewAppearances(); }).bounds(rCenter + 32, beardRowY + 18, 20, 20).build());

        // Bottom center: Random, Confirm, Reset Camera vanilla Buttons
        int stageLeft = lpX + LEFT_PANEL_W;
        int stageRight = rpX;
        int stageCenter = (stageLeft + stageRight) / 2;
        int randomW = 72;
        int confirmW = 104;
        int resetW = 24;
        int btnGap = 6;
        int totalW = randomW + btnGap + confirmW + btnGap + resetW;
        int startX = stageCenter - totalW / 2;
        int confirmY = vH() - 32;

        this.addRenderableWidget(Button.builder(Component.literal("Random"), b -> this.randomizeAppearance()).bounds(startX, confirmY, randomW, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Confirm"), b -> this.confirmAndClose()).bounds(startX + randomW + btnGap, confirmY, confirmW, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("R"), b -> {
            this.previewYaw = 180.0F;
            this.previewPitch = 0.0F;
            this.previewZoom = 1.0F;
        }).bounds(startX + randomW + btnGap + confirmW + btnGap, confirmY, resetW, 20).build());
    }

    private void updateHeightButtonStates() {
        CharacterRace activeRace = CharacterRace.fromSkinTone(this.selectedTone);
        CharacterHeight lockedH = activeRace.getLockedHeight();
        CharacterHeight[] heights = CharacterHeight.values();
        for (int i = 0; i < heights.length; i++) {
            Button btn = this.heightButtons[i];
            if (btn == null) continue;
            CharacterHeight h = heights[i];
            boolean disabled = lockedH != null && h != lockedH;
            btn.active = !disabled;
            String base = h.getDisplayName() + " (" + Math.round(h.getScale() * 100) + "%)";
            btn.setMessage(Component.literal(h == this.selectedHeight ? "▸ " + base : base));
        }
    }

    private static RemotePlayer makeDummy(Minecraft mc, String key) {
        UUID uuid = UUID.nameUUIDFromBytes(key.getBytes());
        RemotePlayer dummy = new RemotePlayer(mc.level, new GameProfile(uuid, ""));
        dummy.setCustomNameVisible(false);
        return dummy;
    }

    private void syncPreviewAppearances() {
        CharacterRace activeRace = CharacterRace.fromSkinTone(this.selectedTone);
        for (CharacterRace race : CharacterRace.values()) {
            RemotePlayer dummy = this.racePreviewEntities.get(race);
            if (dummy != null) {
                SkinTone cardTone = (race == activeRace) ? this.selectedTone : race.getDefaultTone();
                PlayerCharacterData.updateClient(dummy.getUUID(), cardTone, this.selectedFace, EyeColor.BLACK, this.selectedHair, this.selectedHairColor, this.selectedFacialHair, CharacterHeight.MEDIUM, this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor, true, false);
            }
        }
        if (this.heroEntity != null) {
            PlayerCharacterData.updateClient(this.heroEntity.getUUID(), this.selectedTone, this.selectedFace, EyeColor.BLACK, this.selectedHair, this.selectedHairColor, this.selectedFacialHair, this.selectedHeight, this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor, true, false);
        }
        if (this.facePreviewEntity != null) {
            PlayerCharacterData.updateClient(this.facePreviewEntity.getUUID(), this.selectedTone, this.selectedFace, EyeColor.BLACK, HairStyle.NONE, this.selectedHairColor, FacialHairStyle.NONE, CharacterHeight.MEDIUM, this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor, true, false);
        }
        if (this.hairPreviewEntity != null) {
            PlayerCharacterData.updateClient(this.hairPreviewEntity.getUUID(), this.selectedTone, FaceStyle.NONE, EyeColor.BLACK, this.selectedHair, this.selectedHairColor, FacialHairStyle.NONE, CharacterHeight.MEDIUM, this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor, true, false);
        }
        if (this.beardPreviewEntity != null) {
            PlayerCharacterData.updateClient(this.beardPreviewEntity.getUUID(), this.selectedTone, this.selectedFace, EyeColor.BLACK, HairStyle.NONE, this.selectedHairColor, this.selectedFacialHair, CharacterHeight.MEDIUM, this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor, true, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return PlayerCharacterData.isClientCustomized();
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    private int vW() {
        return Math.round(this.width / this.uiScale);
    }

    private int vH() {
        return Math.round(this.height / this.uiScale);
    }

    private int leftPanelX() {
        return PANEL_MARGIN;
    }

    private int rightPanelX() {
        return vW() - RIGHT_PANEL_W - PANEL_MARGIN;
    }

    private int panelTop() {
        return 30;
    }

    private int panelBottom() {
        return vH() - 14;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double smx = mouseX / this.uiScale;
        double smy = mouseY / this.uiScale;
        // Let vanilla Minecraft Button widgets handle clicks first!
        if (super.mouseClicked(smx, smy, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        mouseX = smx;
        mouseY = smy;

        // Top-right close icon (only shown when re-customizing via Appearance Ticket)
        if (PlayerCharacterData.isClientCustomized() && inside(mouseX, mouseY, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE)) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
            this.onClose();
            return true;
        }

        int lpX = leftPanelX();
        int rpX = rightPanelX();
        int pTop = panelTop();

        // --- LEFT PANEL: Race 2x4 ---
        CharacterRace activeRace = CharacterRace.fromSkinTone(this.selectedTone);
        int raceGridW = 2 * RACE_CELL_W + RACE_GAP;
        int raceGridX = lpX + (LEFT_PANEL_W - raceGridW) / 2;
        int raceGridY = pTop + 31;
        CharacterRace[] races = CharacterRace.values();
        for (int i = 0; i < races.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int bx = raceGridX + col * (RACE_CELL_W + RACE_GAP);
            int by = raceGridY + row * (RACE_CELL_H + RACE_GAP);
            if (inside(mouseX, mouseY, bx, by, RACE_CELL_W, RACE_CELL_H)) {
                CharacterRace clicked = races[i];
                if (!clicked.getSkinTones().contains(this.selectedTone)) {
                    this.selectedTone = clicked.getDefaultTone();
                }
                this.selectedHeight = clicked.resolveHeight(this.selectedHeight);
                this.syncPreviewAppearances();
                this.updateHeightButtonStates();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.55F));
                return true;
            }
        }

        // --- LEFT PANEL: Human Base Skin Tones ---
        int toneBarY = raceGridY + 4 * (RACE_CELL_H + RACE_GAP) + 14;
        if (activeRace.hasMultipleTones()) {
            List<SkinTone> humanTones = activeRace.getSkinTones();
            int totalSwW = humanTones.size() * HUMAN_SWATCH + (humanTones.size() - 1) * HUMAN_SWATCH_GAP;
            int swStartX = lpX + (LEFT_PANEL_W - totalSwW) / 2;
            for (int i = 0; i < humanTones.size(); i++) {
                int sx = swStartX + i * (HUMAN_SWATCH + HUMAN_SWATCH_GAP);
                if (inside(mouseX, mouseY, sx, toneBarY, HUMAN_SWATCH, HUMAN_SWATCH)) {
                    this.selectedTone = humanTones.get(i);
                    this.syncPreviewAppearances();
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.05F, 0.5F));
                    return true;
                }
            }
        }

        // --- RIGHT PANEL: Hair / Beard Color 2x7 Swatches ---
        int rCenter = rpX + RIGHT_PANEL_W / 2;
        HairColor[] colors = HairColor.values();
        int swW = 7 * SWATCH_SIZE + 6 * SWATCH_GAP;
        int swX = rCenter - swW / 2;
        int swY = pTop + 206;
        for (int i = 0; i < colors.length; i++) {
            int col = i % 7;
            int row = i / 7;
            int sx = swX + col * (SWATCH_SIZE + SWATCH_GAP);
            int sy = swY + row * (SWATCH_SIZE + SWATCH_GAP);
            if (inside(mouseX, mouseY, sx, sy, SWATCH_SIZE, SWATCH_SIZE)) {
                this.selectedHairColor = colors[i];
                this.syncPreviewAppearances();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.05F, 0.5F));
                return true;
            }
        }

        // --- RIGHT PANEL: Outfit Base-Tone Color Swatches (Shirt, Pants, Shoes) ---
        OutfitColor[] outfitColors = OutfitColor.values();
        int osRowW = outfitColors.length * OUTFIT_SWATCH + (outfitColors.length - 1) * OUTFIT_GAP;
        int osX = rpX + RIGHT_PANEL_W - 8 - osRowW;
        int[] rowYs = { pTop + 259, pTop + 272, pTop + 285 };
        for (int r = 0; r < 3; r++) {
            int ry = rowYs[r];
            for (int i = 0; i < outfitColors.length; i++) {
                int sx = osX + i * (OUTFIT_SWATCH + OUTFIT_GAP);
                if (inside(mouseX, mouseY, sx, ry, OUTFIT_SWATCH, OUTFIT_SWATCH)) {
                    OutfitColor picked = outfitColors[i];
                    if (r == 0) this.selectedShirtColor = picked;
                    else if (r == 1) this.selectedPantsColor = picked;
                    else this.selectedShoesColor = picked;
                    this.syncPreviewAppearances();
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.05F, 0.5F));
                    return true;
                }
            }
        }

        // --- CENTER STAGE: Start drag to rotate ---
        int stageLeft = lpX + LEFT_PANEL_W;
        int stageRight = rpX;
        if (mouseX > stageLeft && mouseX < stageRight) {
            this.draggingPreview = true;
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            this.draggingPreview = false;
        }
        return super.mouseReleased(mouseX / this.uiScale, mouseY / this.uiScale, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingPreview && button == 0) {
            this.previewYaw += (float) dragX * 1.4F;
            this.previewPitch = Mth.clamp(this.previewPitch - (float) dragY * 0.5F, -25.0F, 25.0F);
            return true;
        }
        return super.mouseDragged(mouseX / this.uiScale, mouseY / this.uiScale, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.previewZoom = Mth.clamp(this.previewZoom + (float) scrollY * 0.14F, 0.6F, 2.5F);
        return true;
    }

    private void randomizeAppearance() {
        CharacterRace[] races = CharacterRace.values();
        CharacterRace race = races[this.random.nextInt(races.length)];
        List<SkinTone> raceTones = race.getSkinTones();
        List<FaceStyle> faces = FaceStyle.values();
        List<HairStyle> hairs = HairStyle.values();
        List<FacialHairStyle> beards = FacialHairStyle.values();
        HairColor[] colors = HairColor.values();
        CharacterHeight[] heights = CharacterHeight.values();
        OutfitColor[] outfitColors = OutfitColor.values();

        this.selectedTone = raceTones.get(this.random.nextInt(raceTones.size()));
        this.selectedFace = faces.get(this.random.nextInt(faces.size()));
        this.selectedHair = hairs.get(this.random.nextInt(hairs.size()));
        this.selectedFacialHair = beards.get(this.random.nextInt(beards.size()));
        this.selectedHairColor = colors[this.random.nextInt(colors.length)];
        this.selectedHeight = race.resolveHeight(heights[this.random.nextInt(heights.length)]);
        this.selectedShirtColor = outfitColors[this.random.nextInt(outfitColors.length)];
        this.selectedPantsColor = outfitColors[this.random.nextInt(outfitColors.length)];
        this.selectedShoesColor = outfitColors[this.random.nextInt(outfitColors.length)];
        this.syncPreviewAppearances();
        this.updateHeightButtonStates();
    }

    private void confirmAndClose() {
        if (this.minecraft != null && this.minecraft.player != null) {
            UUID uuid = this.minecraft.player.getUUID();
            PlayerCharacterData.updateClient(uuid, this.selectedTone, this.selectedFace, EyeColor.BLACK, this.selectedHair, this.selectedHairColor, this.selectedFacialHair, this.selectedHeight, this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor, true, true);
            EpicFightNetworkManager.sendToServer(new CPSetSkinTone(
                    this.selectedTone.getId(),
                    this.selectedFace.getId(),
                    EyeColor.BLACK.getId(),
                    this.selectedHair.getId(),
                    this.selectedHairColor.getId(),
                    this.selectedFacialHair.getId(),
                    this.selectedHeight.getId(),
                    this.selectedShirtColor.getId(),
                    this.selectedPantsColor.getId(),
                    this.selectedShoesColor.getId()
            ));
        }
        this.onClose();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.heroEntity != null) {
            this.heroEntity.tickCount++;
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.smoothZoom = Mth.lerp(0.14F, this.smoothZoom, this.previewZoom);
        float zoomProgress = Mth.clamp((this.smoothZoom - 1.0F) / 1.5F, -0.26F, 1.0F);
        float heightScale = (float) this.selectedHeight.getScale();

        // 1. Render isolated 3D campfire diorama behind the RPG panels
        float sceneYaw = this.previewYaw - 180.0F;
        this.campfireScene.render(guiGraphics, this.width, this.height, this.heroEntity, sceneYaw, this.previewPitch, heightScale, zoomProgress);

        guiGraphics.pose().pushPose();
        guiGraphics.pose().scale(this.uiScale, this.uiScale, 1.0F);
        mouseX = Math.round(mouseX / this.uiScale);
        mouseY = Math.round(mouseY / this.uiScale);

        int lpX = leftPanelX();
        int rpX = rightPanelX();
        int pTop = panelTop();
        int pBot = panelBottom();
        int stageLeft = lpX + LEFT_PANEL_W;
        int stageRight = rpX;
        int stageCenter = (stageLeft + stageRight) / 2;

        // 2. Top bar using the sliced resource-pack espresso panel
        RpgGuiTheme.drawPanel(guiGraphics, -2, -2, vW() + 4, 26);
        guiGraphics.drawCenteredString(this.font, "CHARACTER CREATION", vW() / 2, 8, COLOR_TITLE);

        if (PlayerCharacterData.isClientCustomized()) {
            this.closeBtnX = vW() - CLOSE_SIZE - 4;
            this.closeBtnY = 3;
            RpgGuiTheme.drawCloseIcon(guiGraphics, this.closeBtnX, this.closeBtnY, CLOSE_SIZE);
        }

        // 3. LEFT PANEL: Race (2x4) + Human Skin Tone + Height
        drawRpgPanel(guiGraphics, lpX, pTop, LEFT_PANEL_W, pBot - pTop, "RACE & BODY");
        CharacterRace activeRace = CharacterRace.fromSkinTone(this.selectedTone);

        guiGraphics.drawCenteredString(this.font, "RACE: " + activeRace.getDisplayName().toUpperCase(), lpX + LEFT_PANEL_W / 2, pTop + 19, COLOR_TITLE);
        int raceGridW = 2 * RACE_CELL_W + RACE_GAP;
        int raceGridX = lpX + (LEFT_PANEL_W - raceGridW) / 2;
        int raceGridY = pTop + 31;
        CharacterRace hoveredRace = null;
        SkinTone hoveredHumanTone = null;
        CharacterRace[] races = CharacterRace.values();
        for (int i = 0; i < races.length; i++) {
            CharacterRace race = races[i];
            int col = i % 2;
            int row = i / 2;
            int bx = raceGridX + col * (RACE_CELL_W + RACE_GAP);
            int by = raceGridY + row * (RACE_CELL_H + RACE_GAP);
            boolean hovered = inside(mouseX, mouseY, bx, by, RACE_CELL_W, RACE_CELL_H);
            if (hovered) hoveredRace = race;

            boolean selected = race == activeRace;
            RpgGuiTheme.drawSlot(guiGraphics, bx, by, RACE_CELL_W, RACE_CELL_H);
            if (selected || hovered) {
                guiGraphics.renderOutline(bx, by, RACE_CELL_W, RACE_CELL_H, selected ? COLOR_SELECTED : 0xFFFFFFFF);
            }

            RemotePlayer dummy = this.racePreviewEntities.get(race);
            if (dummy != null) {
                renderHeadPreview(guiGraphics, bx + 2, by + 2, RACE_CELL_W - 4, RACE_CELL_H - 4, 18.0F, dummy);
            }
        }

        int toneBarLabelY = raceGridY + 4 * (RACE_CELL_H + RACE_GAP) + 3;
        int toneBarY = toneBarLabelY + 11;
        if (activeRace.hasMultipleTones()) {
            drawScaledCenteredString(guiGraphics, "BASE SKIN TONE", lpX + LEFT_PANEL_W / 2, toneBarLabelY, COLOR_LABEL, 0.72F);
            List<SkinTone> humanTones = activeRace.getSkinTones();
            int totalSwW = humanTones.size() * HUMAN_SWATCH + (humanTones.size() - 1) * HUMAN_SWATCH_GAP;
            int swStartX = lpX + (LEFT_PANEL_W - totalSwW) / 2;
            for (int i = 0; i < humanTones.size(); i++) {
                SkinTone ht = humanTones.get(i);
                int sx = swStartX + i * (HUMAN_SWATCH + HUMAN_SWATCH_GAP);
                boolean hovered = inside(mouseX, mouseY, sx, toneBarY, HUMAN_SWATCH, HUMAN_SWATCH);
                if (hovered) hoveredHumanTone = ht;
                int rgb = (0xFF << 24) | (ht.getTargetR() << 16) | (ht.getTargetG() << 8) | ht.getTargetB();
                RpgGuiTheme.drawSlot(guiGraphics, sx - 1, toneBarY - 1, HUMAN_SWATCH + 2);
                guiGraphics.fill(sx + 1, toneBarY + 1, sx + HUMAN_SWATCH - 1, toneBarY + HUMAN_SWATCH - 1, rgb);
                if (ht == this.selectedTone || hovered) {
                    guiGraphics.renderOutline(sx - 1, toneBarY - 1, HUMAN_SWATCH + 2, HUMAN_SWATCH + 2, ht == this.selectedTone ? COLOR_SELECTED : 0xFFFFFFFF);
                }
            }
        } else {
            drawScaledCenteredString(guiGraphics, "RACIAL TRAIT (LOCKED)", lpX + LEFT_PANEL_W / 2, toneBarLabelY, COLOR_MUTED, 0.68F);
            String trait = activeRace.getHornsModel() != null ? "Demon Horns" : "Pointed Ears";
            drawScaledCenteredString(guiGraphics, trait + " • " + this.selectedTone.getDisplayName(), lpX + LEFT_PANEL_W / 2, toneBarY + 5, COLOR_LABEL, 0.70F);
        }

        int heightY = toneBarY + HUMAN_SWATCH + 10;
        CharacterHeight lockedH = activeRace.getLockedHeight();
        guiGraphics.drawCenteredString(this.font, lockedH != null ? "HEIGHT (LOCKED)" : "HEIGHT", lpX + LEFT_PANEL_W / 2, heightY, lockedH != null ? COLOR_MUTED : COLOR_LABEL);

        // 4. RIGHT PANEL: Visual Head Previews for Face, Hair, Beard + Hair Color
        drawRpgPanel(guiGraphics, rpX, pTop, RIGHT_PANEL_W, pBot - pTop, "HEAD & STYLE");
        int rCenter = rpX + RIGHT_PANEL_W / 2;

        Component hoveredTooltip = null;
        if (hoveredRace != null) {
            String extra = hoveredRace.getHornsModel() != null ? " (Horns)" : (hoveredRace.getEarsModel() != null ? " (Ears)" : "");
            hoveredTooltip = Component.literal("Race: " + hoveredRace.getDisplayName() + extra);
        } else if (hoveredHumanTone != null) {
            hoveredTooltip = Component.literal("Skin: " + hoveredHumanTone.getDisplayName());
        }

        hoveredTooltip = drawHeadSelector(guiGraphics, rCenter, pTop + 24, "FACE",
                (this.selectedFace.getDisplayIndex() + 1) + "/" + FaceStyle.count(),
                this.selectedFace.getDisplayName(), this.facePreviewEntity, mouseX, mouseY, hoveredTooltip);

        hoveredTooltip = drawHeadSelector(guiGraphics, rCenter, pTop + 82, "HAIR",
                (this.selectedHair.getDisplayIndex() + 1) + "/" + HairStyle.count(),
                this.selectedHair.getDisplayName(), this.hairPreviewEntity, mouseX, mouseY, hoveredTooltip);

        hoveredTooltip = drawHeadSelector(guiGraphics, rCenter, pTop + 140, "BEARD",
                (this.selectedFacialHair.getDisplayIndex() + 1) + "/" + FacialHairStyle.count(),
                this.selectedFacialHair.getDisplayName(), this.beardPreviewEntity, mouseX, mouseY, hoveredTooltip);

        // Hair/Beard Color Swatches (2x7)
        guiGraphics.drawCenteredString(this.font, "HAIR COLOR", rCenter, pTop + 195, COLOR_LABEL);
        HairColor[] colors = HairColor.values();
        int swW = 7 * SWATCH_SIZE + 6 * SWATCH_GAP;
        int swX = rCenter - swW / 2;
        int swY = pTop + 206;
        for (int i = 0; i < colors.length; i++) {
            HairColor c = colors[i];
            int col = i % 7;
            int row = i / 7;
            int sx = swX + col * (SWATCH_SIZE + SWATCH_GAP);
            int sy = swY + row * (SWATCH_SIZE + SWATCH_GAP);
            boolean hovered = inside(mouseX, mouseY, sx, sy, SWATCH_SIZE, SWATCH_SIZE);
            if (hovered) {
                hoveredTooltip = Component.literal("Color: " + c.getDisplayName());
            }
            guiGraphics.fill(sx, sy, sx + SWATCH_SIZE, sy + SWATCH_SIZE, c.getArgb());
            guiGraphics.renderOutline(sx, sy, SWATCH_SIZE, SWATCH_SIZE, c == this.selectedHairColor ? COLOR_SELECTED : (hovered ? 0xFFFFFFFF : COLOR_BORDER_DARK));
        }

        // Outfit Color Swatches (Base/Earthy Tones: Shirt+Sleeves, Pants, Shoes)
        guiGraphics.fill(rpX + 8, pTop + 244, rpX + RIGHT_PANEL_W - 8, pTop + 245, COLOR_BORDER_DARK);
        drawScaledCenteredString(guiGraphics, "OUTFIT COLOR", rCenter, pTop + 248, COLOR_LABEL, 0.72F);
        OutfitColor[] outfitColors = OutfitColor.values();
        int osRowW = outfitColors.length * OUTFIT_SWATCH + (outfitColors.length - 1) * OUTFIT_GAP;
        int osX = rpX + RIGHT_PANEL_W - 8 - osRowW;
        String[] rowLabels = { "SHIRT", "PANTS", "SHOES" };
        OutfitColor[] selectedOutfits = { this.selectedShirtColor, this.selectedPantsColor, this.selectedShoesColor };
        int[] rowYs = { pTop + 259, pTop + 272, pTop + 285 };
        for (int r = 0; r < 3; r++) {
            int ry = rowYs[r];
            drawScaledLeftString(guiGraphics, rowLabels[r], rpX + 8, ry + 2, COLOR_MUTED, 0.65F);
            for (int i = 0; i < outfitColors.length; i++) {
                OutfitColor oc = outfitColors[i];
                int sx = osX + i * (OUTFIT_SWATCH + OUTFIT_GAP);
                boolean hovered = inside(mouseX, mouseY, sx, ry, OUTFIT_SWATCH, OUTFIT_SWATCH);
                if (hovered) {
                    hoveredTooltip = Component.literal(rowLabels[r] + ": " + oc.getDisplayName());
                }
                guiGraphics.fill(sx, ry, sx + OUTFIT_SWATCH, ry + OUTFIT_SWATCH, oc.getArgb());
                guiGraphics.renderOutline(sx, ry, OUTFIT_SWATCH, OUTFIT_SWATCH, oc == selectedOutfits[r] ? COLOR_SELECTED : (hovered ? 0xFFFFFFFF : COLOR_BORDER_DARK));
            }
        }

        // Control hint above vanilla bottom buttons
        drawScaledCenteredString(guiGraphics, "Drag: Rotate  |  Scroll: Zoom (" + Math.round(this.previewZoom * 100) + "%)", stageCenter, vH() - 44, COLOR_LABEL, 0.75F);

        // 5. Render vanilla Minecraft Button widgets (auto-adapts to active resource pack!)
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        if (hoveredTooltip != null) {
            guiGraphics.renderTooltip(this.font, hoveredTooltip, mouseX, mouseY);
        }
        guiGraphics.pose().popPose();
    }

    private Component drawHeadSelector(GuiGraphics guiGraphics, int rCenter, int topY, String title, String countLabel, String fullName, RemotePlayer entity, int mouseX, int mouseY, Component currentTooltip) {
        drawScaledCenteredString(guiGraphics, title, rCenter, topY, COLOR_LABEL, 0.78F);

        int boxLeft = rCenter - HEAD_BOX_W / 2;
        int boxTop = topY + 9;
        boolean boxHovered = inside(mouseX, mouseY, boxLeft, boxTop, HEAD_BOX_W, HEAD_BOX_H);
        // Draw recessed inventory slot box using resource-pack slot texture
        RpgGuiTheme.drawSlot(guiGraphics, boxLeft, boxTop, HEAD_BOX_W, HEAD_BOX_H);
        if (boxHovered) {
            guiGraphics.renderOutline(boxLeft, boxTop, HEAD_BOX_W, HEAD_BOX_H, COLOR_SELECTED);
        }

        if (entity != null) {
            renderHeadPreview(guiGraphics, boxLeft + 2, boxTop + 2, HEAD_BOX_W - 4, HEAD_BOX_H - 4, 30.0F, entity);
        }

        drawScaledCenteredString(guiGraphics, countLabel, rCenter, boxTop + HEAD_BOX_H + 2, COLOR_MUTED, 0.68F);

        if (boxHovered) {
            return Component.literal(title + ": " + fullName);
        }
        return currentTooltip;
    }

    private void drawRpgPanel(GuiGraphics guiGraphics, int x, int y, int w, int h, String header) {
        guiGraphics.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x77000000);
        RpgGuiTheme.drawPanel(guiGraphics, x, y, w, h);
        // Subtle recessed header strip inside the brown panel
        guiGraphics.fill(x + 4, y + 4, x + w - 4, y + 14, 0x44000000);
        guiGraphics.fill(x + 4, y + 14, x + w - 4, y + 15, COLOR_BORDER_DARK);
        drawScaledCenteredString(guiGraphics, header, x + w / 2, y + 6, COLOR_TITLE, 0.72F);
    }

    private void renderHeadPreview(GuiGraphics guiGraphics, int x, int y, int w, int h, float scale, RemotePlayer entity) {
        float centerX = x + w / 2.0F;
        float anchorY = y + h * 0.78F + scale * 1.48F;
        renderStaticEntity(guiGraphics, x, y, x + w, y + h, centerX, anchorY, scale, 180.0F, 0.0F, entity);
    }

    private void renderStaticEntity(GuiGraphics guiGraphics, int scLeft, int scTop, int scRight, int scBottom, float centerX, float anchorY, float scale, float yaw, float pitch, RemotePlayer entity) {
        PlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(entity, PlayerPatch.class);
        if (patch != null) {
            patch.setModelYRot(yaw, false);
            patch.setYRotO(yaw);
        }

        entity.yBodyRot = yaw;
        entity.yBodyRotO = yaw;
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.yHeadRot = yaw;
        entity.yHeadRotO = yaw;
        entity.setXRot(pitch);
        entity.xRotO = pitch;

        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf().rotateX(pitch * ((float) Math.PI / 180.0F));
        pose.mul(cam);

        int sLeft = (int) Math.floor(scLeft * this.uiScale);
        int sTop = (int) Math.floor(scTop * this.uiScale);
        int sRight = (int) Math.ceil(scRight * this.uiScale);
        int sBottom = (int) Math.ceil(scBottom * this.uiScale);

        guiGraphics.enableScissor(sLeft, sTop, sRight, sBottom);
        InventoryScreen.renderEntityInInventory(
                guiGraphics,
                centerX,
                anchorY,
                scale,
                new Vector3f(0.0F, 0.0F, 0.0F),
                pose,
                cam,
                entity
        );
        guiGraphics.disableScissor();
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawScaledCenteredString(GuiGraphics guiGraphics, String text, int centerX, int y, int color, float scale) {
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(centerX, y, 0.0F);
        guiGraphics.pose().scale(scale, scale, 1.0F);
        int w = this.font.width(text);
        guiGraphics.drawString(this.font, text, -w / 2, 0, color, true);
        guiGraphics.pose().popPose();
    }

    private void drawScaledLeftString(GuiGraphics guiGraphics, String text, int x, int y, int color, float scale) {
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(x, y, 0.0F);
        guiGraphics.pose().scale(scale, scale, 1.0F);
        guiGraphics.drawString(this.font, text, 0, 0, color, true);
        guiGraphics.pose().popPose();
    }
}
