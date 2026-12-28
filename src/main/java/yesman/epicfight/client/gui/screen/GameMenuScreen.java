package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPOpenMmoInventory;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

/**
 * Unified RPG hub menu opened with {@code I} or {@code Esc} in Survival mode.
 * {@code E} is reserved for Skill Slot 2 in Survival.
 * Styled as a 2x3 icon-card grid with {@link RpgGuiTheme}.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public class GameMenuScreen extends Screen {
    private static final ResourceLocation MENU_FRAME = EpicFightMod.identifier("textures/gui/menu/menu_frame.png");
    private static final ResourceLocation ICON_INVENTORY = EpicFightMod.identifier("textures/gui/menu/inventory.png");
    private static final ResourceLocation ICON_STATUS = EpicFightMod.identifier("textures/gui/menu/status.png");
    private static final ResourceLocation ICON_SKILL = EpicFightMod.identifier("textures/gui/menu/skill.png");
    private static final ResourceLocation ICON_PASSIVE_TREE = EpicFightMod.identifier("textures/gui/menu/passive_tree.png");
    private static final ResourceLocation ICON_OPTIONS = EpicFightMod.identifier("textures/gui/menu/options.png");
    private static final ResourceLocation ICON_QUIT = EpicFightMod.identifier("textures/gui/menu/quit.png");

    // Matched pixel-accurately to menu_frame.png (600x466 -> 260x202) and displayed at compact UI_SCALE
    private static final float UI_SCALE = 0.80F;
    private static final int CARD_W = 260;
    private static final int CARD_H = 202;
    private static final int[] TILE_COL_X = { 12, 93, 174 };
    private static final int[] TILE_ROW_Y = { 37, 118 };
    private static final int TILE_W = 74;
    private static final int TILE_H = 74;
    private static final int ICON_SIZE = 34;
    private static final int CLOSE_SIZE = 12;

    private static final int COLOR_TITLE = 0xFFF2D69A;
    private static final int COLOR_LABEL = 0xFFE6D6C2;
    private static final int COLOR_MUTED = 0xFFB09E8B;
    private static final int COLOR_GOOD = 0xFF8BE28B;
    private static final int COLOR_SELECTED = 0xFFF2C94C;
    private static final int COLOR_DARK_LINE = 0xFF281E1A;

    private record MenuTile(String label, String keyHint, ResourceLocation icon, boolean enabled, Runnable action) {}

    private int closeBtnX;
    private int closeBtnY;
    private MenuTile[] tiles;

    public GameMenuScreen() {
        super(Component.literal("Menu"));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null && EpicFightKeyMappings.OPEN_GAME_MENU.consumeClick()) {
            mc.setScreen(new GameMenuScreen());
        }
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        // Replace vanilla OptionsScreen globally (Title Screen + In-Game), unless admin clicked "Vanilla..."
        if (event.getNewScreen() instanceof OptionsScreen && !MmoSettingsScreen.consumeBypassReplacement()) {
            event.setNewScreen(new MmoSettingsScreen(mc.screen));
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || player.isCreative() || player.isSpectator()) {
            return;
        }
        // Reserve E for Skill Slot 2 in Survival (do not pop open InventoryScreen)
        if (event.getNewScreen() instanceof InventoryScreen) {
            event.setCanceled(true);
            return;
        }
        // Replace Esc PauseScreen with our unified RPG Menu
        if (event.getNewScreen() instanceof PauseScreen) {
            event.setNewScreen(new GameMenuScreen());
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Disable Minecraft 1.21.1 menu blur so panels and icons stay razor-sharp
    }

    @Override
    protected void init() {
        super.init();
        this.tiles = new MenuTile[] {
                new MenuTile("Inventory", "I", ICON_INVENTORY, true, this::openMmoInventory),
                new MenuTile("Status", "C", ICON_STATUS, true, () -> {
                    if (this.minecraft != null) this.minecraft.setScreen(new PlayerStatusScreen());
                }),
                new MenuTile("Skill", "J", ICON_SKILL, true, () -> {
                    if (this.minecraft != null) this.minecraft.setScreen(new ActiveSkillScreen());
                }),
                new MenuTile("Passive Tree", "K", ICON_PASSIVE_TREE, true, () -> {
                    if (this.minecraft != null) this.minecraft.setScreen(new PassiveSkillTreeScreen());
                }),
                new MenuTile("Options", "", ICON_OPTIONS, true, () -> {
                    if (this.minecraft != null) this.minecraft.setScreen(new MmoSettingsScreen(this));
                }),
                new MenuTile("Save & Quit", "", ICON_QUIT, true, this::saveAndQuit)
        };
    }

    private void openMmoInventory() {
        EpicFightMod.LOGGER.info("[MMO Inventory] Requesting open from GameMenuScreen");
        EpicFightNetworkManager.sendToServer(CPOpenMmoInventory.INSTANCE);
    }

    private void saveAndQuit() {
        Minecraft mc = this.minecraft;
        if (mc == null) return;
        boolean local = mc.isLocalServer();
        if (mc.level != null) {
            mc.level.disconnect();
        }
        if (local) {
            mc.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        } else {
            mc.disconnect();
        }
        mc.setScreen(new TitleScreen());
    }

    private int tileX(int x0, int col) {
        return x0 + TILE_COL_X[col];
    }

    private int tileY(int y0, int row) {
        return y0 + TILE_ROW_Y[row];
    }

    private double toLocalX(double mx) {
        float cx = this.width / 2.0F;
        return cx + (mx - cx) / UI_SCALE;
    }

    private double toLocalY(double my) {
        float cy = this.height / 2.0F;
        return cy + (my - cy) / UI_SCALE;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0x990A0807);

        double lmx = toLocalX(mouseX);
        double lmy = toLocalY(mouseY);
        int x0 = (this.width - CARD_W) / 2;
        int y0 = (this.height - CARD_H) / 2;

        g.pose().pushPose();
        g.pose().translate(this.width / 2.0F, this.height / 2.0F, 0.0F);
        g.pose().scale(UI_SCALE, UI_SCALE, 1.0F);
        g.pose().translate(-this.width / 2.0F, -this.height / 2.0F, 0.0F);

        g.fill(x0 + 4, y0 + 4, x0 + CARD_W + 4, y0 + CARD_H + 4, 0x77000000);
        RenderSystem.enableBlend();
        RenderSystem.setShaderTexture(0, MENU_FRAME);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        g.blit(MENU_FRAME, x0, y0, 0.0F, 0.0F, CARD_W, CARD_H, CARD_W, CARD_H);
        RenderSystem.disableBlend();

        // Title centered inside top-left ornate banner (x=[12,78], y=[10,20])
        drawScaledCentered(g, "MENU", x0 + 45, y0 + 12, COLOR_TITLE, 0.90F);

        // Hover hitbox aligned directly over baked-in gold 'X' button (x=[239,249], y=[10,20])
        this.closeBtnX = x0 + 238;
        this.closeBtnY = y0 + 9;
        if (inside(lmx, lmy, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE)) {
            g.renderOutline(this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE, COLOR_SELECTED);
        }

        // Subtitle inside slim recessed bar below header
        Minecraft mc = this.minecraft;
        if (mc != null && mc.player != null) {
            int pts = PlayerSkillTreeData.getClientSkillPoints();
            String sub = "Lv. " + mc.player.experienceLevel + "  •  Skill Pts: " + pts;
            drawScaledCentered(g, sub, this.width / 2, y0 + 27, pts > 0 ? COLOR_GOOD : COLOR_MUTED, 0.78F);
        }

        // 2x3 RPG Icon-Card Grid layered neatly inside menu_frame.png recesses
        if (this.tiles != null) {
            for (int i = 0; i < this.tiles.length; i++) {
                MenuTile tile = this.tiles[i];
                int col = i % 3;
                int row = i / 3;
                int tx = tileX(x0, col);
                int ty = tileY(y0, row);
                boolean hovered = tile.enabled && inside(lmx, lmy, tx, ty, TILE_W, TILE_H);

                if (hovered) {
                    g.fill(tx + 1, ty + 1, tx + TILE_W - 1, ty + TILE_H - 1, 0x1CF2C94C);
                    g.renderOutline(tx - 1, ty - 1, TILE_W + 2, TILE_H + 2, COLOR_SELECTED);
                }

                // Icon centered inside dark upper recess (cavity mid ≈ ty + 25)
                int ix = tx + (TILE_W - ICON_SIZE) / 2;
                int iy = ty + 8;
                RenderSystem.enableBlend();
                if (!tile.enabled) {
                    RenderSystem.setShaderColor(0.55F, 0.55F, 0.58F, 0.58F);
                } else if (hovered) {
                    RenderSystem.setShaderColor(1.08F, 1.05F, 1.0F, 1.0F);
                } else {
                    RenderSystem.setShaderColor(0.95F, 0.93F, 0.90F, 0.96F);
                }
                g.blit(tile.icon, ix, iy, 0.0F, 0.0F, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                RenderSystem.disableBlend();

                // Hotkey badge at top-right corner
                if (!tile.keyHint.isEmpty()) {
                    float bs = 0.62F;
                    int bw = Math.round(this.font.width(tile.keyHint) * bs);
                    drawScaledLeft(g, tile.keyHint, tx + TILE_W - bw - 4, ty + 4, hovered ? COLOR_SELECTED : COLOR_MUTED, bs);
                }

                // Label centered cleanly inside lower wood plate strip (plaque mid ≈ ty + 62)
                int textColor = !tile.enabled ? 0xFF8A7D72 : (hovered ? COLOR_TITLE : COLOR_LABEL);
                drawScaledCentered(g, tile.label, tx + TILE_W / 2, ty + 59, textColor, 0.78F);
            }
        }

        g.pose().popPose();
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            double lmx = toLocalX(mouseX);
            double lmy = toLocalY(mouseY);
            if (inside(lmx, lmy, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                this.onClose();
                return true;
            }
            if (this.tiles != null) {
                int x0 = (this.width - CARD_W) / 2;
                int y0 = (this.height - CARD_H) / 2;
                for (int i = 0; i < this.tiles.length; i++) {
                    MenuTile tile = this.tiles[i];
                    if (!tile.enabled) continue;
                    int col = i % 3;
                    int row = i / 3;
                    int tx = tileX(x0, col);
                    int ty = tileY(y0, row);
                    if (inside(lmx, lmy, tx, ty, TILE_W, TILE_H)) {
                        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                        tile.action.run();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (EpicFightKeyMappings.OPEN_GAME_MENU.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        if (EpicFightKeyMappings.OPEN_STATUS.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new PlayerStatusScreen());
            }
            return true;
        }
        if (EpicFightKeyMappings.OPEN_SKILL_TREE.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new PassiveSkillTreeScreen());
            }
            return true;
        }
        if (EpicFightKeyMappings.SKILL_EDIT.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new ActiveSkillScreen());
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawScaledCentered(GuiGraphics g, String text, int cx, int y, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(this.font, text, -this.font.width(text) / 2, 0, color, true);
        g.pose().popPose();
    }

    private void drawScaledLeft(GuiGraphics g, String text, int x, int y, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(this.font, text, 0, 0, color, true);
        g.pose().popPose();
    }
}
