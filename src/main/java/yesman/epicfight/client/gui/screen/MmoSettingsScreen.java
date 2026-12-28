package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.config.ClientConfig;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPToggleHideHelmet;
import yesman.epicfight.world.character.PlayerCharacterData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * Clean, minimal 4-tab MMORPG Settings Screen replacing Minecraft's cluttered vanilla OptionsScreen.
 * Tabs:
 * - GRAPHICS : One-click presets (Low / Medium / High / Ultra) + Fullscreen, VSync, Max FPS, Brightness, GUI Scale, Render Distance
 * - AUDIO    : 5 clean sliders (Master, Music, SFX combined, Weather, Voice)
 * - CONTROLS : Mouse Sensitivity, Invert Y, and rebindable active MMO/movement keys only (no Q/F/1-9/E/F3/Toolbar clutter)
 * - GAMEPLAY : Language, Camera Mode, Skip Front Camera, Hide Helmet, View Bobbing, Toggle Sprint, Toggle Crouch, FOV (no Subtitles)
 */
public class MmoSettingsScreen extends Screen {
    private enum Tab {
        GRAPHICS("GRAPHICS"),
        AUDIO("AUDIO"),
        CONTROLS("CONTROLS"),
        GAMEPLAY("GAMEPLAY");

        final String label;
        Tab(String label) { this.label = label; }
    }

    private enum Preset {
        LOW("LOW", 6, 6, GraphicsStatus.FAST, ParticleStatus.MINIMAL, false, CloudStatus.OFF, 0, false, 0, 0.75D),
        MEDIUM("MEDIUM", 8, 8, GraphicsStatus.FANCY, ParticleStatus.DECREASED, true, CloudStatus.FAST, 2, true, 3, 1.0D),
        HIGH("HIGH", 12, 10, GraphicsStatus.FANCY, ParticleStatus.ALL, true, CloudStatus.FANCY, 4, true, 5, 1.0D),
        ULTRA("ULTRA", 16, 12, GraphicsStatus.FABULOUS, ParticleStatus.ALL, true, CloudStatus.FANCY, 4, true, 7, 1.25D);

        final String label;
        final int rd, sim, mipmap, biome;
        final GraphicsStatus gfx;
        final ParticleStatus particles;
        final boolean shadows, ao;
        final CloudStatus clouds;
        final double entityDist;

        Preset(String label, int rd, int sim, GraphicsStatus gfx, ParticleStatus particles,
               boolean shadows, CloudStatus clouds, int mipmap, boolean ao, int biome, double entityDist) {
            this.label = label;
            this.rd = rd;
            this.sim = sim;
            this.gfx = gfx;
            this.particles = particles;
            this.shadows = shadows;
            this.clouds = clouds;
            this.mipmap = mipmap;
            this.ao = ao;
            this.biome = biome;
            this.entityDist = entityDist;
        }
    }

    private static final int PANEL_W = 368;
    private static final int PANEL_H = 272;
    private static final int HEADER_H = 28;
    private static final int TAB_Y = 30;
    private static final int TAB_H = 19;
    private static final int CONTENT_Y = 56;

    // Color palette matched to the dark-espresso & brass RPG theme
    private static final int COL_BG_INNER = 0xFF1A1613;
    private static final int COL_ROW = 0xFF231D19;
    private static final int COL_ROW_HOVER = 0xFF2E2620;
    private static final int COL_BORDER = 0xFF4A3B2B;
    private static final int COL_GOLD = 0xFFF2C94C;
    private static final int COL_TITLE = 0xFFF2D69A;
    private static final int COL_TEXT = 0xFFE6D6C2;
    private static final int COL_MUTED = 0xFF9F8E7B;
    private static final int COL_GOOD = 0xFF8BE28B;
    private static final int COL_BAD = 0xFFE07A5F;
    private static final int COL_TRACK = 0xFF120F0D;
    private static final int COL_FILL = 0xFF9C7B3E;
    private static final int COL_FILL_HI = 0xFFD9AE5F;

    private static volatile boolean bypassReplacement = false;

    private final Screen parent;
    private Tab activeTab = Tab.GRAPHICS;
    private KeyMapping listeningKey = null;

    // Dynamic widgets rebuilt on tab switch
    private record SliderDef(int x, int y, int w, int h, String label, DoubleSupplier getter, DoubleConsumer setter, Supplier<String> valueText, boolean integerSnap) {}
    private record ButtonDef(int x, int y, int w, int h, String label, Supplier<String> valueText, Supplier<Boolean> active, Runnable onClick) {}
    private record KeyDef(int x, int y, int w, int h, String label, KeyMapping mapping) {}

    private final List<SliderDef> sliders = new ArrayList<>();
    private final List<ButtonDef> buttons = new ArrayList<>();
    private final List<KeyDef> keyRows = new ArrayList<>();
    private SliderDef draggingSlider = null;

    private int px;
    private int py;

    public MmoSettingsScreen(Screen parent) {
        super(Component.literal("Settings"));
        this.parent = parent;
    }

    public static boolean consumeBypassReplacement() {
        if (bypassReplacement) {
            bypassReplacement = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Disable 1.21.1 blur so fonts and lines stay razor-sharp
    }

    @Override
    protected void init() {
        super.init();
        this.px = (this.width - PANEL_W) / 2;
        this.py = (this.height - PANEL_H) / 2;
        if (this.minecraft != null) {
            this.minecraft.options.showSubtitles().set(false);
        }
        rebuildTabWidgets();
    }

    private void switchTab(Tab tab) {
        if (this.activeTab == tab) return;
        playClick();
        this.activeTab = tab;
        this.listeningKey = null;
        this.draggingSlider = null;
        rebuildTabWidgets();
    }

    private void rebuildTabWidgets() {
        sliders.clear();
        buttons.clear();
        keyRows.clear();

        Minecraft mc = this.minecraft;
        if (mc == null) return;
        Options opts = mc.options;

        int lx = this.px + 14;
        int fullW = PANEL_W - 28;
        int halfW = (fullW - 10) / 2;
        int rx = lx + halfW + 10;
        int y = this.py + CONTENT_Y;

        switch (this.activeTab) {
            case GRAPHICS -> {
                // Quality Preset buttons (4 across)
                int gap = 6;
                int pw = (fullW - gap * 3) / 4;
                Preset[] presets = Preset.values();
                for (int i = 0; i < presets.length; i++) {
                    Preset preset = presets[i];
                    buttons.add(new ButtonDef(
                            lx + i * (pw + gap), y + 14, pw, 22,
                            preset.label, () -> "",
                            () -> isMatchingPreset(opts, preset),
                            () -> applyPreset(mc, preset)
                    ));
                }

                int rowY = y + 48;
                // Row 1: Fullscreen & VSync
                buttons.add(new ButtonDef(
                        lx, rowY, halfW, 20, "Fullscreen",
                        () -> opts.fullscreen().get() ? "ON" : "OFF",
                        () -> opts.fullscreen().get(),
                        () -> {
                            boolean next = !opts.fullscreen().get();
                            opts.fullscreen().set(next);
                            if (mc.getWindow().isFullscreen() != next) {
                                mc.getWindow().toggleFullScreen();
                            }
                            opts.save();
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, rowY, halfW, 20, "VSync",
                        () -> opts.enableVsync().get() ? "ON" : "OFF",
                        () -> opts.enableVsync().get(),
                        () -> {
                            opts.enableVsync().set(!opts.enableVsync().get());
                            opts.save();
                        }
                ));

                // Row 2: Max FPS & Brightness
                rowY += 28;
                sliders.add(new SliderDef(
                        lx, rowY, halfW, 20, "Max FPS",
                        () -> (opts.framerateLimit().get() - 30) / 230.0D,
                        t -> {
                            int fps = 30 + (int) Math.round(t * 23.0D) * 10;
                            opts.framerateLimit().set(Mth.clamp(fps, 30, 260));
                            mc.getWindow().setFramerateLimit(opts.framerateLimit().get());
                        },
                        () -> {
                            int fps = opts.framerateLimit().get();
                            return fps >= 260 ? "Unlimited" : fps + " FPS";
                        },
                        false
                ));
                sliders.add(new SliderDef(
                        rx, rowY, halfW, 20, "Brightness",
                        () -> opts.gamma().get(),
                        t -> opts.gamma().set(Mth.clamp(t, 0.0D, 1.0D)),
                        () -> Math.round(opts.gamma().get() * 100.0D) + "%",
                        false
                ));

                // Row 3: Render Distance & GUI Scale
                rowY += 28;
                sliders.add(new SliderDef(
                        lx, rowY, halfW, 20, "Render Distance",
                        () -> (opts.renderDistance().get() - 4) / 20.0D,
                        t -> {
                            int chunks = 4 + (int) Math.round(t * 20.0D);
                            opts.renderDistance().set(Mth.clamp(chunks, 4, 24));
                            if (mc.levelRenderer != null) mc.levelRenderer.needsUpdate();
                        },
                        () -> opts.renderDistance().get() + " ch",
                        true
                ));
                buttons.add(new ButtonDef(
                        rx, rowY, halfW, 20, "GUI Scale",
                        () -> {
                            int s = opts.guiScale().get();
                            return s == 0 ? "Auto" : String.valueOf(s);
                        },
                        () -> false,
                        () -> {
                            int cur = opts.guiScale().get();
                            int next = (cur + 1) % 5; // Auto, 1, 2, 3, 4
                            opts.guiScale().set(next);
                            opts.save();
                            mc.resizeDisplay();
                        }
                ));
            }
            case AUDIO -> {
                int rowY = y + 10;
                int step = 32;
                sliders.add(new SliderDef(
                        lx, rowY, fullW, 22, "Master Volume",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.MASTER).get(),
                        t -> setSound(opts, SoundSource.MASTER, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.MASTER).get()),
                        false
                ));
                rowY += step;
                sliders.add(new SliderDef(
                        lx, rowY, fullW, 22, "Music",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.MUSIC).get(),
                        t -> setSound(opts, SoundSource.MUSIC, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.MUSIC).get()),
                        false
                ));
                rowY += step;
                sliders.add(new SliderDef(
                        lx, rowY, fullW, 22, "SFX (Combat / Skills / World)",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.HOSTILE).get(),
                        t -> {
                            setSound(opts, SoundSource.HOSTILE, t);
                            setSound(opts, SoundSource.NEUTRAL, t);
                            setSound(opts, SoundSource.PLAYERS, t);
                            setSound(opts, SoundSource.BLOCKS, t);
                            setSound(opts, SoundSource.AMBIENT, t);
                            setSound(opts, SoundSource.RECORDS, t);
                        },
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.HOSTILE).get()),
                        false
                ));
                rowY += step;
                sliders.add(new SliderDef(
                        lx, rowY, fullW, 22, "Weather",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.WEATHER).get(),
                        t -> setSound(opts, SoundSource.WEATHER, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.WEATHER).get()),
                        false
                ));
                rowY += step;
                sliders.add(new SliderDef(
                        lx, rowY, fullW, 22, "Voice / Chat",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.VOICE).get(),
                        t -> setSound(opts, SoundSource.VOICE, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.VOICE).get()),
                        false
                ));
            }
            case CONTROLS -> {
                // Top row: Sensitivity & Invert Y
                sliders.add(new SliderDef(
                        lx, y, halfW, 18, "Mouse Sensitivity",
                        () -> opts.sensitivity().get(),
                        t -> opts.sensitivity().set(Mth.clamp(t, 0.05D, 1.0D)),
                        () -> Math.round(opts.sensitivity().get() * 200.0D) + "%",
                        false
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 18, "Invert Y-Axis",
                        () -> opts.invertYMouse().get() ? "ON" : "OFF",
                        () -> opts.invertYMouse().get(),
                        () -> {
                            opts.invertYMouse().set(!opts.invertYMouse().get());
                            opts.save();
                        }
                ));

                // Left column: Movement
                int ky = y + 32;
                int rh = 14;
                int rGap = 2;
                Object[][] moveKeys = {
                        { "Forward", opts.keyUp },
                        { "Back", opts.keyDown },
                        { "Left", opts.keyLeft },
                        { "Right", opts.keyRight },
                        { "Jump", opts.keyJump },
                        { "Sprint", opts.keySprint },
                        { "Crouch", opts.keyShift },
                        { "Perspective", opts.keyTogglePerspective }
                };
                for (int i = 0; i < moveKeys.length; i++) {
                    keyRows.add(new KeyDef(lx, ky + i * (rh + rGap), halfW, rh, (String) moveKeys[i][0], (KeyMapping) moveKeys[i][1]));
                }

                // Right column: MMO / Combat
                Object[][] mmoKeys = {
                        { "Attack", EpicFightKeyMappings.ATTACK },
                        { "Guard", EpicFightKeyMappings.GUARD },
                        { "Dodge", EpicFightKeyMappings.DODGE },
                        { "Lock-On", EpicFightKeyMappings.LOCK_ON },
                        { "Sheathe", EpicFightKeyMappings.TOGGLE_SHEATHE },
                        { "Status", EpicFightKeyMappings.OPEN_STATUS },
                        { "Passive Tree", EpicFightKeyMappings.OPEN_SKILL_TREE },
                        { "Skill", EpicFightKeyMappings.SKILL_EDIT },
                        { "Menu", EpicFightKeyMappings.OPEN_GAME_MENU },
                        { "Chat", opts.keyChat }
                };
                for (int i = 0; i < mmoKeys.length; i++) {
                    keyRows.add(new KeyDef(rx, ky + i * (rh + rGap), halfW, rh, (String) mmoKeys[i][0], (KeyMapping) mmoKeys[i][1]));
                }

                // Reset Defaults button on left bottom below movement column
                buttons.add(new ButtonDef(
                        lx, ky + 8 * (rh + rGap) + 6, halfW, 18, "Reset Keys to Default",
                        () -> "", () -> false,
                        () -> resetEssentialKeys(opts)
                ));
            }
            case GAMEPLAY -> {
                int rowY = y + 4;
                int step = 28;
                // Row 1: Language & Camera Mode
                buttons.add(new ButtonDef(
                        lx, rowY, halfW, 20, "Language",
                        () -> mc.getLanguageManager().getSelected().toUpperCase(Locale.ROOT),
                        () -> false,
                        () -> {
                            bypassReplacement = true;
                            mc.setScreen(new LanguageSelectScreen(this, opts, mc.getLanguageManager()));
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, rowY, halfW, 20, "Camera Mode",
                        () -> {
                            var mode = ClientConfig.TPS_TYPE.get();
                            return mode == null ? "ON_AIMING" : mode.name().replace('_', ' ');
                        },
                        () -> ClientConfig.TPS_TYPE.get() != ClientConfig.TPSActivationType.DISABLED,
                        () -> {
                            ClientConfig.TPSActivationType[] vals = ClientConfig.TPSActivationType.values();
                            ClientConfig.TPSActivationType cur = ClientConfig.TPS_TYPE.get();
                            int next = ((cur == null ? 0 : cur.ordinal()) + 1) % vals.length;
                            ClientConfig.TPS_TYPE.set(vals[next]);
                            ClientConfig.tpsType = vals[next];
                            saveClientConfig();
                        }
                ));

                // Row 2: Skip Front Camera (F5) & Hide Helmet
                rowY += step;
                buttons.add(new ButtonDef(
                        lx, rowY, halfW, 20, "Skip Front Cam",
                        () -> ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.get() == ClientConfig.CameraPerspectiveToggleMode.SKIP_THIRD_PERSON_FRONT ? "ON" : "OFF",
                        () -> ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.get() == ClientConfig.CameraPerspectiveToggleMode.SKIP_THIRD_PERSON_FRONT,
                        () -> {
                            var cur = ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.get();
                            var next = (cur == ClientConfig.CameraPerspectiveToggleMode.SKIP_THIRD_PERSON_FRONT)
                                    ? ClientConfig.CameraPerspectiveToggleMode.VANILLA
                                    : ClientConfig.CameraPerspectiveToggleMode.SKIP_THIRD_PERSON_FRONT;
                            ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.set(next);
                            ClientConfig.cameraPerspectiveToggleMode = next;
                            saveClientConfig();
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, rowY, halfW, 20, "Hide Helmet",
                        () -> {
                            if (mc.player == null) return "N/A";
                            return PlayerCharacterData.isClientHideHelmet(mc.player.getUUID()) ? "ON" : "OFF";
                        },
                        () -> mc.player != null && PlayerCharacterData.isClientHideHelmet(mc.player.getUUID()),
                        () -> {
                            if (mc.player != null) {
                                EpicFightNetworkManager.sendToServer(CPToggleHideHelmet.INSTANCE);
                            }
                        }
                ));

                // Row 3: View Bobbing & Toggle Sprint
                rowY += step;
                buttons.add(new ButtonDef(
                        lx, rowY, halfW, 20, "View Bobbing",
                        () -> opts.bobView().get() ? "ON" : "OFF",
                        () -> opts.bobView().get(),
                        () -> {
                            opts.bobView().set(!opts.bobView().get());
                            opts.save();
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, rowY, halfW, 20, "Toggle Sprint",
                        () -> opts.toggleSprint().get() ? "ON" : "OFF",
                        () -> opts.toggleSprint().get(),
                        () -> {
                            opts.toggleSprint().set(!opts.toggleSprint().get());
                            opts.save();
                        }
                ));

                // Row 4: Toggle Crouch & FOV
                rowY += step;
                buttons.add(new ButtonDef(
                        lx, rowY, halfW, 20, "Toggle Crouch",
                        () -> opts.toggleCrouch().get() ? "ON" : "OFF",
                        () -> opts.toggleCrouch().get(),
                        () -> {
                            opts.toggleCrouch().set(!opts.toggleCrouch().get());
                            opts.save();
                        }
                ));
                sliders.add(new SliderDef(
                        rx, rowY, halfW, 20, "FOV",
                        () -> (opts.fov().get() - 50) / 60.0D,
                        t -> opts.fov().set(Mth.clamp(50 + (int) Math.round(t * 60.0D), 50, 110)),
                        () -> String.valueOf(opts.fov().get()),
                        true
                ));
            }
        }
    }

    private static void setSound(Options opts, SoundSource src, double v) {
        opts.getSoundSourceOptionInstance(src).set(Mth.clamp(v, 0.0D, 1.0D));
    }

    private static String pct(double v) {
        return Math.round(Mth.clamp(v, 0.0D, 1.0D) * 100.0D) + "%";
    }

    private static boolean isMatchingPreset(Options opts, Preset p) {
        return opts.renderDistance().get() == p.rd
                && opts.graphicsMode().get() == p.gfx
                && opts.particles().get() == p.particles
                && opts.entityShadows().get() == p.shadows
                && opts.ambientOcclusion().get() == p.ao;
    }

    private void applyPreset(Minecraft mc, Preset p) {
        Options opts = mc.options;
        opts.renderDistance().set(p.rd);
        opts.simulationDistance().set(p.sim);
        opts.graphicsMode().set(p.gfx);
        opts.particles().set(p.particles);
        opts.entityShadows().set(p.shadows);
        opts.cloudStatus().set(p.clouds);
        opts.mipmapLevels().set(p.mipmap);
        opts.ambientOcclusion().set(p.ao);
        opts.biomeBlendRadius().set(p.biome);
        opts.entityDistanceScaling().set(p.entityDist);
        opts.save();
        if (mc.levelRenderer != null) {
            mc.levelRenderer.allChanged();
        }
        mc.updateMaxMipLevel(p.mipmap);
    }

    private void resetEssentialKeys(Options opts) {
        opts.keyUp.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_W));
        opts.keyDown.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_S));
        opts.keyLeft.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_A));
        opts.keyRight.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_D));
        opts.keyJump.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_SPACE));
        opts.keySprint.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_CONTROL));
        opts.keyShift.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_SHIFT));
        opts.keyTogglePerspective.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F5));
        opts.keyChat.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_ENTER));
        EpicFightKeyMappings.ATTACK.setKey(InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_LEFT));
        EpicFightKeyMappings.GUARD.setKey(InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_RIGHT));
        EpicFightKeyMappings.DODGE.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_ALT));
        EpicFightKeyMappings.LOCK_ON.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_V));
        EpicFightKeyMappings.TOGGLE_SHEATHE.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_Z));
        EpicFightKeyMappings.OPEN_STATUS.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_C));
        EpicFightKeyMappings.OPEN_SKILL_TREE.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_K));
        EpicFightKeyMappings.SKILL_EDIT.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_J));
        EpicFightKeyMappings.OPEN_GAME_MENU.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_I));
        KeyMapping.resetMapping();
        opts.save();
    }

    private static void saveClientConfig() {
        try {
            ClientConfig.SPEC.save();
        } catch (Exception ignored) {}
    }

    private boolean canOpenVanillaOptions() {
        Minecraft mc = this.minecraft;
        return mc != null && (mc.player == null || mc.player.isCreative() || mc.player.hasPermissions(2));
    }

    private void playClick() {
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0x88000000);
        RenderSystem.enableBlend();

        // Outer RPG panel
        RpgGuiTheme.drawPanel(g, this.px, this.py, PANEL_W, PANEL_H);
        g.fill(this.px + 6, this.py + HEADER_H, this.px + PANEL_W - 6, this.py + PANEL_H - 6, COL_BG_INNER);

        // Header title & close X
        String title = "SETTINGS";
        g.drawString(this.font, title, this.px + (PANEL_W - this.font.width(title)) / 2, this.py + 10, COL_TITLE, true);
        int closeX = this.px + PANEL_W - 18;
        int closeY = this.py + 8;
        boolean closeHover = inside(mouseX, mouseY, closeX, closeY, 12, 12);
        g.blit(closeHover ? RpgGuiTheme.CLOSE_HOVER_TEX : RpgGuiTheme.CLOSE_TEX, closeX, closeY, 0, 0, 12, 12, 12, 12);

        // Subtle tab bar
        Tab[] tabs = Tab.values();
        int tabGap = 4;
        int tabW = (PANEL_W - 28 - tabGap * (tabs.length - 1)) / tabs.length;
        int tabStartX = this.px + 14;
        int tabY = this.py + TAB_Y;
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            int tx = tabStartX + i * (tabW + tabGap);
            boolean active = (t == this.activeTab);
            boolean hover = inside(mouseX, mouseY, tx, tabY, tabW, TAB_H);
            g.fill(tx, tabY, tx + tabW, tabY + TAB_H, active ? 0xFF33281B : (hover ? 0xFF282019 : 0xFF1D1714));
            g.fill(tx, tabY + TAB_H - 2, tx + tabW, tabY + TAB_H, active ? COL_GOLD : 0xFF3A2F24);
            int tw = this.font.width(t.label);
            g.drawString(this.font, t.label, tx + (tabW - tw) / 2, tabY + 6, active ? COL_GOLD : (hover ? COL_TEXT : COL_MUTED), true);
        }

        // Section labels
        if (this.activeTab == Tab.GRAPHICS) {
            g.drawString(this.font, "Graphics Quality Preset", this.px + 14, this.py + CONTENT_Y + 2, COL_MUTED, false);
        } else if (this.activeTab == Tab.CONTROLS) {
            int ky = this.py + CONTENT_Y + 22;
            int rx = this.px + 14 + (PANEL_W - 28 - 10) / 2 + 10;
            g.drawString(this.font, "Movement", this.px + 14, ky, COL_TITLE, false);
            g.drawString(this.font, "MMO / Combat", rx, ky, COL_TITLE, false);
        } else if (this.activeTab == Tab.GAMEPLAY) {
            g.drawString(this.font, "Subtitles are disabled for clean MMO HUD.", this.px + 14, this.py + PANEL_H - 52, COL_MUTED, false);
        }

        // Buttons
        for (ButtonDef b : buttons) {
            boolean hover = inside(mouseX, mouseY, b.x, b.y, b.w, b.h);
            boolean active = b.active.get();
            g.fill(b.x, b.y, b.x + b.w, b.y + b.h, active ? 0xFF362B1D : (hover ? COL_ROW_HOVER : COL_ROW));
            g.renderOutline(b.x, b.y, b.w, b.h, active ? COL_GOLD : (hover ? 0xFF7B6448 : COL_BORDER));
            String val = b.valueText.get();
            if (val.isEmpty()) {
                drawScaledCentered(g, b.label, b.x + b.w / 2.0F, b.y + (b.h - 6) / 2.0F, active ? COL_GOLD : COL_TEXT, 0.78F);
            } else {
                drawScaled(g, b.label, b.x + 7, b.y + (b.h - 6) / 2.0F, COL_TEXT, 0.74F);
                int vCol = "ON".equals(val) ? COL_GOOD : ("OFF".equals(val) ? COL_BAD : COL_GOLD);
                float vs = 0.74F;
                int vw = Math.round(this.font.width(val) * vs);
                drawScaled(g, val, b.x + b.w - vw - 7, b.y + (b.h - 6) / 2.0F, vCol, vs);
            }
        }

        // Sliders
        for (SliderDef s : sliders) {
            double t = Mth.clamp(s.getter.getAsDouble(), 0.0D, 1.0D);
            boolean hover = inside(mouseX, mouseY, s.x, s.y, s.w, s.h) || draggingSlider == s;
            g.fill(s.x, s.y, s.x + s.w, s.y + s.h, COL_TRACK);
            int fillW = Math.round((s.w - 2) * (float) t);
            if (fillW > 0) {
                g.fill(s.x + 1, s.y + 1, s.x + 1 + fillW, s.y + s.h - 1, hover ? COL_FILL_HI : COL_FILL);
            }
            g.renderOutline(s.x, s.y, s.w, s.h, hover ? COL_GOLD : COL_BORDER);
            drawScaled(g, s.label, s.x + 7, s.y + (s.h - 6) / 2.0F, COL_TEXT, 0.74F);
            String val = s.valueText.get();
            float vs = 0.74F;
            int vw = Math.round(this.font.width(val) * vs);
            drawScaled(g, val, s.x + s.w - vw - 7, s.y + (s.h - 6) / 2.0F, 0xFFFFFFFF, vs);
        }

        // Keybind rows (Controls tab)
        for (KeyDef k : keyRows) {
            boolean listening = (this.listeningKey == k.mapping);
            boolean hover = inside(mouseX, mouseY, k.x, k.y, k.w, k.h);
            g.fill(k.x, k.y, k.x + k.w, k.y + k.h, listening ? 0xFF3E2D18 : (hover ? COL_ROW_HOVER : COL_ROW));
            drawScaled(g, k.label, k.x + 5, k.y + 4, COL_TEXT, 0.68F);
            String keyStr = listening ? "> Press Key <" : k.mapping.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
            float ks = 0.66F;
            int kw = Math.round(this.font.width(keyStr) * ks);
            drawScaled(g, keyStr, k.x + k.w - kw - 5, k.y + 4, listening ? COL_GOLD : COL_TITLE, ks);
        }

        // Footer bar: Done button + optional Vanilla... button (Creative/OP only)
        int doneW = 84;
        int doneH = 20;
        int doneX = this.px + (PANEL_W - doneW) / 2;
        int doneY = this.py + PANEL_H - 30;
        boolean doneHover = inside(mouseX, mouseY, doneX, doneY, doneW, doneH);
        g.fill(doneX, doneY, doneX + doneW, doneY + doneH, doneHover ? 0xFF3C2F1E : 0xFF2B2218);
        g.renderOutline(doneX, doneY, doneW, doneH, doneHover ? COL_GOLD : 0xFF7B6448);
        drawScaledCentered(g, "DONE", doneX + doneW / 2.0F, doneY + 7, COL_GOLD, 0.80F);

        if (canOpenVanillaOptions()) {
            int vx = this.px + PANEL_W - 64;
            int vy = doneY + 3;
            boolean vh = inside(mouseX, mouseY, vx, vy, 50, 14);
            g.drawString(this.font, "Vanilla...", vx + 4, vy + 3, vh ? COL_GOLD : COL_MUTED, false);
        }

        RenderSystem.disableBlend();
    }

    private void drawScaled(GuiGraphics g, String text, float x, float y, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(this.font, text, 0, 0, color, true);
        g.pose().popPose();
    }

    private void drawScaledCentered(GuiGraphics g, String text, float cx, float y, int color, float scale) {
        float w = this.font.width(text) * scale;
        drawScaled(g, text, cx - w / 2.0F, y, color, scale);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void updateSliderFromMouse(SliderDef s, double mouseX) {
        double t = Mth.clamp((mouseX - s.x) / (double) s.w, 0.0D, 1.0D);
        s.setter.accept(t);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Bind mouse button if currently waiting for a key
        if (this.listeningKey != null) {
            this.listeningKey.setKey(InputConstants.Type.MOUSE.getOrCreate(button));
            KeyMapping.resetMapping();
            if (this.minecraft != null) this.minecraft.options.save();
            this.listeningKey = null;
            playClick();
            return true;
        }
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);

        // Close X
        if (inside(mouseX, mouseY, this.px + PANEL_W - 18, this.py + 8, 12, 12)) {
            playClick();
            this.onClose();
            return true;
        }

        // Tabs
        Tab[] tabs = Tab.values();
        int tabGap = 4;
        int tabW = (PANEL_W - 28 - tabGap * (tabs.length - 1)) / tabs.length;
        int tabStartX = this.px + 14;
        int tabY = this.py + TAB_Y;
        for (int i = 0; i < tabs.length; i++) {
            if (inside(mouseX, mouseY, tabStartX + i * (tabW + tabGap), tabY, tabW, TAB_H)) {
                switchTab(tabs[i]);
                return true;
            }
        }

        // Footer Done
        int doneW = 84, doneH = 20;
        int doneX = this.px + (PANEL_W - doneW) / 2;
        int doneY = this.py + PANEL_H - 30;
        if (inside(mouseX, mouseY, doneX, doneY, doneW, doneH)) {
            playClick();
            this.onClose();
            return true;
        }

        // Admin/OP Vanilla Options link
        if (canOpenVanillaOptions() && inside(mouseX, mouseY, this.px + PANEL_W - 64, doneY + 3, 50, 14)) {
            playClick();
            if (this.minecraft != null) {
                bypassReplacement = true;
                this.minecraft.setScreen(new OptionsScreen(this, this.minecraft.options));
            }
            return true;
        }

        // Sliders
        for (SliderDef s : sliders) {
            if (inside(mouseX, mouseY, s.x, s.y, s.w, s.h)) {
                this.draggingSlider = s;
                updateSliderFromMouse(s, mouseX);
                return true;
            }
        }

        // Buttons
        for (ButtonDef b : buttons) {
            if (inside(mouseX, mouseY, b.x, b.y, b.w, b.h)) {
                playClick();
                b.onClick.run();
                return true;
            }
        }

        // Keybinds
        for (KeyDef k : keyRows) {
            if (inside(mouseX, mouseY, k.x, k.y, k.w, k.h)) {
                playClick();
                this.listeningKey = k.mapping;
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (this.draggingSlider != null && button == 0) {
            updateSliderFromMouse(this.draggingSlider, mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.draggingSlider != null) {
            this.draggingSlider = null;
            if (this.minecraft != null) this.minecraft.options.save();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.listeningKey != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.listeningKey = null;
            } else {
                this.listeningKey.setKey(InputConstants.Type.KEYSYM.getOrCreate(keyCode));
                KeyMapping.resetMapping();
                if (this.minecraft != null) this.minecraft.options.save();
                this.listeningKey = null;
            }
            playClick();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.options.showSubtitles().set(false);
            this.minecraft.options.save();
            this.minecraft.setScreen(this.parent);
        }
    }
}
