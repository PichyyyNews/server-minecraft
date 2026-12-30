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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.client.renderer.shader.post.MmoShaderConfig;
import yesman.epicfight.config.ClientConfig;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPToggleHideHelmet;
import yesman.epicfight.world.character.PlayerCharacterData;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * Polished 4-tab MMORPG Settings Screen styled directly with the mod's
 * skill_research/* oak, brass, slate-tile, card, button, and ornate scrollbar textures.
 *
 * Includes:
 * - GRAPHICS : 4 one-click presets (Low / Medium / High / Ultra) + Fullscreen, VSync,
 *              Max FPS, Brightness, Render Distance, Vanilla GUI Scale, and live MMO UI Scale slider
 * - AUDIO    : 5 clean volume sliders (Master, Music, SFX combined, Weather, Voice)
 * - CONTROLS : Scrollable Mouse + Movement + MMO/Combat rebinds only (no Q/F/1-9/E/F3 clutter)
 * - GAMEPLAY : Language, Camera Mode, Skip Front Cam, Hide Helmet, View Bobbing, Toggle Sprint/Crouch, FOV
 */
public class MmoSettingsScreen extends Screen {
    private static ResourceLocation sr(String name) {
        return EpicFightMod.identifier("textures/gui/skill_research/" + name + ".png");
    }

    private static final ResourceLocation TEX_HEADER_WOOD = sr("header_wood");
    private static final ResourceLocation TEX_FRAME = sr("frame_9slice");
    private static final ResourceLocation TEX_TILE = sr("canvas_tile");
    private static final ResourceLocation TEX_TAB_ON = sr("tab_active");
    private static final ResourceLocation TEX_TAB_OFF = sr("tab_inactive");
    private static final ResourceLocation TEX_BTN_GOLD = sr("btn_upgrade");
    private static final ResourceLocation TEX_BTN_BRONZE = sr("btn_equip");
    private static final ResourceLocation TEX_BTN_DARK = sr("btn_disabled");
    private static final ResourceLocation TEX_CARD_GOLD = sr("card_unlocked");
    private static final ResourceLocation TEX_CARD_AVAIL = sr("card_available");
    private static final ResourceLocation TEX_CARD_DARK = sr("card_locked");
    private static final ResourceLocation TEX_DIVIDER = sr("rank_divider");
    private static final ResourceLocation TEX_SCROLL_TRACK = sr("scroll_track");
    private static final ResourceLocation TEX_SCROLL_THUMB = sr("scroll_thumb");

    private enum Tab {
        GRAPHICS("GRAPHICS"),
        AUDIO("AUDIO"),
        CONTROLS("CONTROLS"),
        GAMEPLAY("GAMEPLAY");

        final String label;
        Tab(String label) { this.label = label; }
    }

    private enum Preset {
        LOW("LOW", "6ch · Fast", 6, 6, GraphicsStatus.FAST, ParticleStatus.MINIMAL, false, CloudStatus.OFF, 0, false, 0, 0.75D, MmoShaderConfig.Quality.OFF),
        MEDIUM("MEDIUM", "8ch · Balanced", 8, 8, GraphicsStatus.FANCY, ParticleStatus.DECREASED, true, CloudStatus.FAST, 2, true, 3, 1.0D, MmoShaderConfig.Quality.MEDIUM),
        HIGH("HIGH", "12ch · Crisp", 12, 10, GraphicsStatus.FANCY, ParticleStatus.ALL, true, CloudStatus.FANCY, 4, true, 5, 1.0D, MmoShaderConfig.Quality.HIGH),
        ULTRA("ULTRA", "16ch · Max", 16, 12, GraphicsStatus.FABULOUS, ParticleStatus.ALL, true, CloudStatus.FANCY, 4, true, 7, 1.25D, MmoShaderConfig.Quality.HIGH);

        final String label;
        final String sub;
        final int rd, sim, mipmap, biome;
        final GraphicsStatus gfx;
        final ParticleStatus particles;
        final boolean shadows, ao;
        final CloudStatus clouds;
        final double entityDist;
        final MmoShaderConfig.Quality shaderQuality;

        Preset(String label, String sub, int rd, int sim, GraphicsStatus gfx, ParticleStatus particles,
               boolean shadows, CloudStatus clouds, int mipmap, boolean ao, int biome, double entityDist,
               MmoShaderConfig.Quality shaderQuality) {
            this.label = label;
            this.sub = sub;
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
            this.shaderQuality = shaderQuality;
        }
    }

    // Virtual layout dimensions (auto-scaled cleanly to fit any window / GUI scale)
    private static final int VW = 392;
    private static final int VH = 286;
    private static final int HEADER_H = 30;
    private static final int TAB_Y = 34;
    private static final int TAB_H = 21;
    private static final int VIEW_X = 12;
    private static final int VIEW_Y = 60;
    private static final int VIEW_W = VW - 34; // Leaves room for ornate vertical scrollbar
    private static final int VIEW_H = 186;
    private static final int SCROLL_X = VW - 18;
    private static final int SCROLL_W = 8;
    private static final int FOOTER_Y = VH - 32;

    private static final int COL_GOLD = 0xFFE6BE6A;
    private static final int COL_TITLE = 0xFFF2DCAA;
    private static final int COL_TEXT = 0xFFEBE2D3;
    private static final int COL_MUTED = 0xFF9C8D7C;
    private static final int COL_GOOD = 0xFF8BE28B;
    private static final int COL_BAD = 0xFFE07A5F;
    private static final int COL_TRACK = 0xEE0F0C09;
    private static final int COL_FILL = 0xFFA37E3C;
    private static final int COL_FILL_HI = 0xFFD9AE58;

    private static final String UI_SCALE_FILE = "epicfight/mmo_ui_scale.txt";
    private static float uiScaleMultiplier = -1.0F;
    private static volatile boolean bypassReplacement = false;

    public static float getUiScaleMultiplier() {
        if (uiScaleMultiplier < 0.0F) {
            uiScaleMultiplier = loadUiScaleMultiplier();
        }
        return uiScaleMultiplier;
    }

    public static void setUiScaleMultiplier(float value) {
        uiScaleMultiplier = Mth.clamp(value, 0.70F, 1.30F);
        saveUiScaleMultiplier(uiScaleMultiplier);
    }

    private static float loadUiScaleMultiplier() {
        try {
            Path p = FMLPaths.CONFIGDIR.get().resolve(UI_SCALE_FILE);
            if (Files.exists(p)) {
                float parsed = Float.parseFloat(Files.readString(p, StandardCharsets.UTF_8).trim());
                return Mth.clamp(parsed, 0.70F, 1.30F);
            }
        } catch (Exception ignored) {}
        return 1.0F;
    }

    private static void saveUiScaleMultiplier(float val) {
        try {
            Path p = FMLPaths.CONFIGDIR.get().resolve(UI_SCALE_FILE);
            Files.createDirectories(p.getParent());
            Files.writeString(p, String.format(Locale.ROOT, "%.2f", val), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    public static boolean consumeBypassReplacement() {
        if (bypassReplacement) {
            bypassReplacement = false;
            return true;
        }
        return false;
    }

    private record SectionDef(int x, int y, int w, String label, boolean withDivider) {}
    private record SliderDef(int x, int y, int w, int h, String label, DoubleSupplier getter, DoubleConsumer setter, Supplier<String> valueText) {}
    private record ButtonDef(int x, int y, int w, int h, String label, String sub, Supplier<String> valueText, Supplier<Boolean> active, boolean isPreset, Runnable onClick) {}
    private record KeyDef(int x, int y, int w, int h, String label, KeyMapping mapping) {}

    private final Screen parent;
    private Tab activeTab = Tab.GRAPHICS;
    private KeyMapping listeningKey = null;

    private final List<SectionDef> sections = new ArrayList<>();
    private final List<SliderDef> sliders = new ArrayList<>();
    private final List<ButtonDef> buttons = new ArrayList<>();
    private final List<KeyDef> keyRows = new ArrayList<>();
    private SliderDef draggingSlider = null;

    private float scrollY = 0.0F;
    private int contentHeight = VIEW_H;
    private boolean draggingScrollThumb = false;
    private float scrollDragStartMouseY = 0.0F;
    private float scrollDragStartY = 0.0F;

    private float winScale = 1.0F;
    private int ox = 0;
    private int oy = 0;

    public MmoSettingsScreen(Screen parent) {
        super(Component.literal("Settings"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Disable 1.21.1 menu blur so text and sliced UI stay razor-sharp
    }

    @Override
    protected void init() {
        super.init();
        if (this.minecraft != null) {
            this.minecraft.options.showSubtitles().set(false);
        }
        computeTransform();
        rebuildTabWidgets();
    }

    private void computeTransform() {
        // Keep a refined compact window snapped nicely so fonts & borders render crisp
        float maxW = Math.max(160.0F, this.width * 0.78F);
        float maxH = Math.max(140.0F, this.height * 0.80F);
        float base = Math.min(maxW / VW, maxH / VH);
        this.winScale = Mth.clamp(Math.round(base * 20.0F) / 20.0F, 0.50F, 0.85F);
        this.ox = Math.round((this.width - VW * this.winScale) / 2.0F);
        this.oy = Math.round((this.height - VH * this.winScale) / 2.0F);
    }

    private void switchTab(Tab tab) {
        if (this.activeTab == tab) return;
        playClick();
        this.activeTab = tab;
        this.scrollY = 0.0F;
        this.listeningKey = null;
        this.draggingSlider = null;
        this.draggingScrollThumb = false;
        rebuildTabWidgets();
    }

    private float maxScroll() {
        return Math.max(0.0F, this.contentHeight - VIEW_H);
    }

    private void clampScroll() {
        this.scrollY = Mth.clamp(this.scrollY, 0.0F, maxScroll());
    }

    private void rebuildTabWidgets() {
        sections.clear();
        sliders.clear();
        buttons.clear();
        keyRows.clear();

        Minecraft mc = this.minecraft;
        if (mc == null) return;
        Options opts = mc.options;

        int lx = 8;
        int fullW = VIEW_W - 16;
        int gap = 8;
        int halfW = (fullW - gap) / 2;
        int rx = lx + halfW + gap;
        int y = 6;

        switch (this.activeTab) {
            case GRAPHICS -> {
                sections.add(new SectionDef(lx, y, fullW, "QUALITY PRESET", true));
                y += 18;

                int pGap = 6;
                int pw = (fullW - pGap * 3) / 4;
                Preset[] presets = Preset.values();
                for (int i = 0; i < presets.length; i++) {
                    Preset preset = presets[i];
                    buttons.add(new ButtonDef(
                            lx + i * (pw + pGap), y, pw, 28,
                            preset.label, preset.sub, () -> "",
                            () -> isMatchingPreset(opts, preset),
                            true,
                            () -> applyPreset(mc, preset)
                    ));
                }
                y += 38;

                sections.add(new SectionDef(lx, y, fullW, "DISPLAY & SCALE", true));
                y += 18;

                // Row 1: Fullscreen & VSync
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Fullscreen", "",
                        () -> opts.fullscreen().get() ? "ON" : "OFF",
                        () -> opts.fullscreen().get(), false,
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
                        rx, y, halfW, 22, "VSync", "",
                        () -> opts.enableVsync().get() ? "ON" : "OFF",
                        () -> opts.enableVsync().get(), false,
                        () -> {
                            opts.enableVsync().set(!opts.enableVsync().get());
                            opts.save();
                        }
                ));
                y += 28;

                // Row 2: Max FPS & Brightness
                sliders.add(new SliderDef(
                        lx, y, halfW, 22, "Max FPS",
                        () -> (opts.framerateLimit().get() - 30) / 230.0D,
                        t -> {
                            int fps = 30 + (int) Math.round(t * 23.0D) * 10;
                            opts.framerateLimit().set(Mth.clamp(fps, 30, 260));
                            mc.getWindow().setFramerateLimit(opts.framerateLimit().get());
                        },
                        () -> {
                            int fps = opts.framerateLimit().get();
                            return fps >= 260 ? "Unlimited" : fps + " FPS";
                        }
                ));
                sliders.add(new SliderDef(
                        rx, y, halfW, 22, "Brightness",
                        () -> opts.gamma().get(),
                        t -> opts.gamma().set(Mth.clamp(t, 0.0D, 1.0D)),
                        () -> Math.round(opts.gamma().get() * 100.0D) + "%"
                ));
                y += 28;

                // Row 3: Render Distance & GUI Scale (Vanilla integer)
                sliders.add(new SliderDef(
                        lx, y, halfW, 22, "Render Dist",
                        () -> (opts.renderDistance().get() - 4) / 20.0D,
                        t -> {
                            int chunks = 4 + (int) Math.round(t * 20.0D);
                            opts.renderDistance().set(Mth.clamp(chunks, 4, 24));
                            if (mc.levelRenderer != null) mc.levelRenderer.needsUpdate();
                        },
                        () -> opts.renderDistance().get() + " ch"
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "GUI Scale", "",
                        () -> {
                            int s = opts.guiScale().get();
                            return s == 0 ? "Auto" : String.valueOf(s);
                        },
                        () -> false, false,
                        () -> {
                            int cur = opts.guiScale().get();
                            int next = (cur + 1) % 5; // Auto, 1, 2, 3, 4
                            opts.guiScale().set(next);
                            opts.save();
                            mc.resizeDisplay();
                            computeTransform();
                        }
                ));
                y += 28;

                // Row 4: MMO UI Scale slider (live HUD scaling) & Reset Scale
                sliders.add(new SliderDef(
                        lx, y, halfW, 22, "MMO UI Scale",
                        () -> (getUiScaleMultiplier() - 0.70F) / 0.60F,
                        t -> setUiScaleMultiplier(0.70F + (float) Math.round(t * 12.0D) * 0.05F),
                        () -> Math.round(getUiScaleMultiplier() * 100.0F) + "%"
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "Reset UI Scale", "",
                        () -> "100%", () -> false, false,
                        () -> setUiScaleMultiplier(1.0F)
                ));
                // Extra padding before Details so nothing peeks at the bottom edge of the viewport
                y += 38;

                // Row 5: Built-in Dark Fantasy Shader controls
                sections.add(new SectionDef(lx, y, fullW, "SHADER", true));
                y += 18;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Shader Quality", "",
                        () -> MmoShaderConfig.getQuality().label,
                        () -> MmoShaderConfig.getQuality() != MmoShaderConfig.Quality.OFF, false,
                        () -> MmoShaderConfig.setQuality(MmoShaderConfig.getQuality().next())
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "SSAO Shadows", "",
                        () -> MmoShaderConfig.isSsaoEnabled() ? "ON" : "OFF",
                        () -> MmoShaderConfig.isSsaoEnabled() && MmoShaderConfig.getQuality().ssaoSamples > 0, false,
                        () -> MmoShaderConfig.setSsaoEnabled(!MmoShaderConfig.isSsaoEnabled())
                ));
                y += 28;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Bloom Glow", "",
                        () -> MmoShaderConfig.isBloomEnabled() ? "ON" : "OFF",
                        () -> MmoShaderConfig.isBloomEnabled() && MmoShaderConfig.getQuality().bloomPasses > 0, false,
                        () -> MmoShaderConfig.setBloomEnabled(!MmoShaderConfig.isBloomEnabled())
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "Atmos Fog", "",
                        () -> MmoShaderConfig.isFogEnabled() ? "ON" : "OFF",
                        () -> MmoShaderConfig.isFogEnabled() && MmoShaderConfig.getQuality() != MmoShaderConfig.Quality.OFF, false,
                        () -> MmoShaderConfig.setFogEnabled(!MmoShaderConfig.isFogEnabled())
                ));
                y += 32;

                // Row 6: Quick Graphics Detail toggles (cleanly below fold)
                sections.add(new SectionDef(lx, y, fullW, "DETAILS", true));
                y += 18;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Clouds", "",
                        () -> opts.cloudStatus().get().name(),
                        () -> opts.cloudStatus().get() != CloudStatus.OFF, false,
                        () -> {
                            CloudStatus[] vals = CloudStatus.values();
                            int next = (opts.cloudStatus().get().ordinal() + 1) % vals.length;
                            opts.cloudStatus().set(vals[next]);
                            opts.save();
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "Entity Shadows", "",
                        () -> opts.entityShadows().get() ? "ON" : "OFF",
                        () -> opts.entityShadows().get(), false,
                        () -> {
                            opts.entityShadows().set(!opts.entityShadows().get());
                            opts.save();
                        }
                ));
                y += 30;
                this.contentHeight = y;
            }
            case AUDIO -> {
                sections.add(new SectionDef(lx, y, fullW, "VOLUME", true));
                y += 18;
                int step = 30;
                sliders.add(new SliderDef(
                        lx, y, fullW, 24, "Master Volume",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.MASTER).get(),
                        t -> setSound(opts, SoundSource.MASTER, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.MASTER).get())
                ));
                y += step;
                sliders.add(new SliderDef(
                        lx, y, fullW, 24, "Music",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.MUSIC).get(),
                        t -> setSound(opts, SoundSource.MUSIC, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.MUSIC).get())
                ));
                y += step;
                sliders.add(new SliderDef(
                        lx, y, fullW, 24, "SFX (Combat / Skills / World)",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.HOSTILE).get(),
                        t -> {
                            setSound(opts, SoundSource.HOSTILE, t);
                            setSound(opts, SoundSource.NEUTRAL, t);
                            setSound(opts, SoundSource.PLAYERS, t);
                            setSound(opts, SoundSource.BLOCKS, t);
                            setSound(opts, SoundSource.AMBIENT, t);
                            setSound(opts, SoundSource.RECORDS, t);
                        },
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.HOSTILE).get())
                ));
                y += step;
                sliders.add(new SliderDef(
                        lx, y, fullW, 24, "Weather",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.WEATHER).get(),
                        t -> setSound(opts, SoundSource.WEATHER, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.WEATHER).get())
                ));
                y += step;
                sliders.add(new SliderDef(
                        lx, y, fullW, 24, "Voice / Chat",
                        () -> opts.getSoundSourceOptionInstance(SoundSource.VOICE).get(),
                        t -> setSound(opts, SoundSource.VOICE, t),
                        () -> pct(opts.getSoundSourceOptionInstance(SoundSource.VOICE).get())
                ));
                y += 32;
                this.contentHeight = y;
            }
            case CONTROLS -> {
                sections.add(new SectionDef(lx, y, fullW, "MOUSE", true));
                y += 18;
                sliders.add(new SliderDef(
                        lx, y, halfW, 22, "Sensitivity",
                        () -> opts.sensitivity().get(),
                        t -> opts.sensitivity().set(Mth.clamp(t, 0.05D, 1.0D)),
                        () -> Math.round(opts.sensitivity().get() * 200.0D) + "%"
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "Invert Y-Axis", "",
                        () -> opts.invertYMouse().get() ? "ON" : "OFF",
                        () -> opts.invertYMouse().get(), false,
                        () -> {
                            opts.invertYMouse().set(!opts.invertYMouse().get());
                            opts.save();
                        }
                ));
                y += 30;

                sections.add(new SectionDef(lx, y, halfW, "MOVEMENT", true));
                sections.add(new SectionDef(rx, y, halfW, "MMO / COMBAT", true));
                y += 18;

                int rh = 19;
                int rGap = 4;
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
                    keyRows.add(new KeyDef(lx, y + i * (rh + rGap), halfW, rh, (String) moveKeys[i][0], (KeyMapping) moveKeys[i][1]));
                }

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
                    keyRows.add(new KeyDef(rx, y + i * (rh + rGap), halfW, rh, (String) mmoKeys[i][0], (KeyMapping) mmoKeys[i][1]));
                }

                int bottomY = y + mmoKeys.length * (rh + rGap) + 6;
                buttons.add(new ButtonDef(
                        lx, y + moveKeys.length * (rh + rGap) + 6, halfW, 22,
                        "Reset Keys to Default", "", () -> "", () -> false, false,
                        () -> resetEssentialKeys(opts)
                ));
                this.contentHeight = bottomY + 8;
            }
            case GAMEPLAY -> {
                sections.add(new SectionDef(lx, y, fullW, "CAMERA & CHARACTER", true));
                y += 18;
                int step = 28;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Language", "",
                        () -> mc.getLanguageManager().getSelected().toUpperCase(Locale.ROOT),
                        () -> false, false,
                        () -> {
                            bypassReplacement = true;
                            mc.setScreen(new LanguageSelectScreen(this, opts, mc.getLanguageManager()));
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "Camera Mode", "",
                        () -> {
                            var mode = ClientConfig.TPS_TYPE.get();
                            return mode == null ? "ON AIMING" : mode.name().replace('_', ' ');
                        },
                        () -> ClientConfig.TPS_TYPE.get() != ClientConfig.TPSActivationType.DISABLED, false,
                        () -> {
                            ClientConfig.TPSActivationType[] vals = ClientConfig.TPSActivationType.values();
                            ClientConfig.TPSActivationType cur = ClientConfig.TPS_TYPE.get();
                            int next = ((cur == null ? 0 : cur.ordinal()) + 1) % vals.length;
                            ClientConfig.TPS_TYPE.set(vals[next]);
                            ClientConfig.tpsType = vals[next];
                            saveClientConfig();
                        }
                ));
                y += step;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Skip Front Cam", "",
                        () -> ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.get() == ClientConfig.CameraPerspectiveToggleMode.SKIP_THIRD_PERSON_FRONT ? "ON" : "OFF",
                        () -> ClientConfig.CAMERA_PERSPECTIVE_TOGGLE_MODE.get() == ClientConfig.CameraPerspectiveToggleMode.SKIP_THIRD_PERSON_FRONT, false,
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
                        rx, y, halfW, 22, "Hide Helmet", "",
                        () -> mc.player == null ? "N/A" : (PlayerCharacterData.isClientHideHelmet(mc.player.getUUID()) ? "ON" : "OFF"),
                        () -> mc.player != null && PlayerCharacterData.isClientHideHelmet(mc.player.getUUID()), false,
                        () -> {
                            if (mc.player != null) {
                                EpicFightNetworkManager.sendToServer(CPToggleHideHelmet.INSTANCE);
                            }
                        }
                ));
                y += step + 4;

                sections.add(new SectionDef(lx, y, fullW, "MOVEMENT & VIEW", true));
                y += 18;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "View Bobbing", "",
                        () -> opts.bobView().get() ? "ON" : "OFF",
                        () -> opts.bobView().get(), false,
                        () -> {
                            opts.bobView().set(!opts.bobView().get());
                            opts.save();
                        }
                ));
                buttons.add(new ButtonDef(
                        rx, y, halfW, 22, "Toggle Sprint", "",
                        () -> opts.toggleSprint().get() ? "ON" : "OFF",
                        () -> opts.toggleSprint().get(), false,
                        () -> {
                            opts.toggleSprint().set(!opts.toggleSprint().get());
                            opts.save();
                        }
                ));
                y += step;
                buttons.add(new ButtonDef(
                        lx, y, halfW, 22, "Toggle Crouch", "",
                        () -> opts.toggleCrouch().get() ? "ON" : "OFF",
                        () -> opts.toggleCrouch().get(), false,
                        () -> {
                            opts.toggleCrouch().set(!opts.toggleCrouch().get());
                            opts.save();
                        }
                ));
                sliders.add(new SliderDef(
                        rx, y, halfW, 22, "FOV",
                        () -> (opts.fov().get() - 50) / 60.0D,
                        t -> opts.fov().set(Mth.clamp(50 + (int) Math.round(t * 60.0D), 50, 110)),
                        () -> String.valueOf(opts.fov().get())
                ));
                y += 30;
                this.contentHeight = y;
            }
        }
        clampScroll();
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
                && opts.ambientOcclusion().get() == p.ao
                && MmoShaderConfig.getQuality() == p.shaderQuality;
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
        boolean shaderOn = p.shaderQuality != MmoShaderConfig.Quality.OFF;
        MmoShaderConfig.applyPreset(p.shaderQuality, shaderOn, shaderOn, shaderOn);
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

    private static void setupLinear(ResourceLocation tex) {
        RenderSystem.bindTexture(Minecraft.getInstance().getTextureManager().getTexture(tex).getId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private static void blitSmooth(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h) {
        setupLinear(tex);
        g.blit(tex, x, y, 0.0F, 0.0F, w, h, w, h);
    }

    private static void drawTiledCanvas(GuiGraphics g, int x, int y, int w, int h) {
        int ts = 64;
        for (int ty = y; ty < y + h; ty += ts) {
            for (int tx = x; tx < x + w; tx += ts) {
                int dw = Math.min(ts, x + w - tx);
                int dh = Math.min(ts, y + h - ty);
                setupLinear(TEX_TILE);
                g.blit(TEX_TILE, tx, ty, dw, dh, 0, 0, dw, dh, ts, ts);
            }
        }
        g.fill(x, y, x + w, y + h, 0x4A080604);
    }

    private static void drawSeamlessHeaderWood(GuiGraphics g, int x, int y, int w, int h) {
        int tileW = Math.max(24, Math.round(h * (420.0F / 126.0F)));
        for (int tx = x; tx < x + w; tx += tileW) {
            int dw = Math.min(tileW, x + w - tx);
            setupLinear(TEX_HEADER_WOOD);
            g.blit(TEX_HEADER_WOOD, tx, y, dw, h, 0, 0, Math.max(1, Math.round(420 * (dw / (float) tileW))), 126, 420, 126);
        }
    }

    private static void drawFrameNineSlice(GuiGraphics g, int x, int y, int w, int h, int corner) {
        setupLinear(TEX_FRAME);
        int ts = 256;
        int sc = 48;
        int sm = ts - sc * 2;
        int dw = Math.max(0, w - corner * 2);
        int dh = Math.max(0, h - corner * 2);
        g.blit(TEX_FRAME, x, y, corner, corner, 0, 0, sc, sc, ts, ts);
        g.blit(TEX_FRAME, x + w - corner, y, corner, corner, ts - sc, 0, sc, sc, ts, ts);
        g.blit(TEX_FRAME, x, y + h - corner, corner, corner, 0, ts - sc, sc, sc, ts, ts);
        g.blit(TEX_FRAME, x + w - corner, y + h - corner, corner, corner, ts - sc, ts - sc, sc, sc, ts, ts);
        if (dw > 0) {
            g.blit(TEX_FRAME, x + corner, y, dw, corner, sc, 0, sm, sc, ts, ts);
            g.blit(TEX_FRAME, x + corner, y + h - corner, dw, corner, sc, ts - sc, sm, sc, ts, ts);
        }
        if (dh > 0) {
            g.blit(TEX_FRAME, x, y + corner, corner, dh, 0, sc, sc, sm, ts, ts);
            g.blit(TEX_FRAME, x + w - corner, y + corner, corner, dh, ts - sc, sc, sc, sm, ts, ts);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        computeTransform();
        g.fill(0, 0, this.width, this.height, 0x99000000);

        double vmx = (mouseX - this.ox) / this.winScale;
        double vmy = (mouseY - this.oy) / this.winScale;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        g.pose().pushPose();
        g.pose().translate(this.ox, this.oy, 0.0F);
        g.pose().scale(this.winScale, this.winScale, 1.0F);

        // 1. Unified dark-slate stone canvas + carved dark bronze header + crisp brass 9-slice border (no rough tiled wood seam!)
        drawTiledCanvas(g, 2, 2, VW - 4, VH - 4);
        g.fillGradient(4, 4, VW - 4, HEADER_H + 1, 0xEE221C16, 0xEE130F0C);
        g.fill(4, HEADER_H, VW - 4, HEADER_H + 1, 0xFF6B5335);
        g.fill(4, HEADER_H + 1, VW - 4, HEADER_H + 2, 0xAA080604);
        drawFrameNineSlice(g, 0, 0, VW, VH, 16);

        // Title & clean crisp close button
        String title = "SETTINGS";
        drawScaledCentered(g, title, VW / 2.0F, 11.5F, COL_TITLE, 1.0F);
        int closeX = VW - 22;
        int closeY = 10;
        boolean closeHover = inside(vmx, vmy, closeX, closeY, 12, 12);
        g.fill(closeX, closeY, closeX + 12, closeY + 12, closeHover ? 0xFF5A2520 : 0xFF1F1813);
        g.renderOutline(closeX, closeY, 12, 12, closeHover ? COL_GOLD : 0xFF6E573B);
        drawScaledCentered(g, "x", closeX + 6.0F, closeY + 2.5F, closeHover ? 0xFFFFFFFF : COL_TITLE, 0.75F);

        // Subtle recessed strip behind tabs so they sit grounded
        g.fill(8, TAB_Y - 2, VW - 8, TAB_Y + TAB_H + 2, 0x550A0806);
        Tab[] tabs = Tab.values();
        int tabGap = 6;
        int tabW = (VW - 24 - tabGap * (tabs.length - 1)) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            int tx = 12 + i * (tabW + tabGap);
            boolean active = (t == this.activeTab);
            boolean hover = inside(vmx, vmy, tx, TAB_Y, tabW, TAB_H);
            blitSmooth(g, active ? TEX_TAB_ON : TEX_TAB_OFF, tx, TAB_Y, tabW, TAB_H);
            drawScaledCentered(g, t.label, tx + tabW / 2.0F, TAB_Y + (active ? 6.5F : 7.0F),
                    active ? COL_GOLD : (hover ? COL_TEXT : COL_MUTED), 0.75F);
        }

        // Recessed crisp viewport (dark inner bevel framing the scroll area)
        g.fill(VIEW_X - 2, VIEW_Y - 2, VIEW_X + VIEW_W + 2, VIEW_Y + VIEW_H + 2, 0x66060403);
        g.renderOutline(VIEW_X - 1, VIEW_Y - 1, VIEW_W + 2, VIEW_H + 2, 0x554E3E2C);
        double sx0 = this.ox + VIEW_X * this.winScale;
        double sy0 = this.oy + VIEW_Y * this.winScale;
        double sx1 = this.ox + (VIEW_X + VIEW_W) * this.winScale;
        double sy1 = this.oy + (VIEW_Y + VIEW_H) * this.winScale;
        boolean inView = inside(vmx, vmy, VIEW_X, VIEW_Y, VIEW_W, VIEW_H);

        g.enableScissor((int) Math.floor(sx0), (int) Math.floor(sy0), (int) Math.ceil(sx1), (int) Math.ceil(sy1));
        g.pose().pushPose();
        g.pose().translate(VIEW_X, VIEW_Y - this.scrollY, 0.0F);
        double cmy = vmy - VIEW_Y + this.scrollY;
        double cmx = vmx - VIEW_X;

        // Section dividers
        for (SectionDef sec : sections) {
            drawScaled(g, sec.label, sec.x, sec.y + 1, COL_TITLE, 0.75F);
            if (sec.withDivider) {
                int lw = Math.round(this.font.width(sec.label) * 0.75F) + 8;
                int dx = sec.x + lw;
                int dw = Math.max(12, sec.w - lw);
                blitSmooth(g, TEX_DIVIDER, dx, sec.y + 2, dw, 5);
            }
        }

        // Refined beveled antique-brass buttons & presets (soft warm glow instead of harsh neon borders)
        for (ButtonDef b : buttons) {
            boolean hover = inView && inside(cmx, cmy, b.x, b.y, b.w, b.h);
            boolean active = b.active.get();
            g.fill(b.x - 1, b.y - 1, b.x + b.w + 1, b.y + b.h + 1, 0x77090705);
            if (active) {
                g.fillGradient(b.x, b.y, b.x + b.w, b.y + b.h, 0xEE3C2E1B, 0xEE241B11);
            } else if (hover) {
                g.fillGradient(b.x, b.y, b.x + b.w, b.y + b.h, 0xEE2F261D, 0xEE1F1913);
            } else {
                g.fillGradient(b.x, b.y, b.x + b.w, b.y + b.h, 0xDD1F1915, 0xDD15110E);
            }
            int brd = active ? COL_GOLD : (hover ? 0xFF8C704A : 0xFF3E3224);
            g.renderOutline(b.x, b.y, b.w, b.h, brd);
            g.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + 2, active ? 0x44FFE5A0 : 0x18FFFFFF);

            if (b.isPreset) {
                drawScaledCentered(g, b.label, b.x + b.w / 2.0F, b.y + 6.0F, active ? COL_GOLD : COL_TEXT, 0.75F);
                drawScaledCentered(g, b.sub, b.x + b.w / 2.0F, b.y + 17.5F, active ? 0xFFF2DCAA : COL_MUTED, 0.50F);
            } else {
                String val = b.valueText.get();
                if (val.isEmpty()) {
                    drawScaledCentered(g, b.label, b.x + b.w / 2.0F, b.y + (b.h - 6.0F) / 2.0F, hover ? COL_GOLD : COL_TEXT, 0.75F);
                } else {
                    drawScaled(g, b.label, b.x + 8, b.y + (b.h - 6.0F) / 2.0F, COL_TEXT, 0.75F);
                    int vCol = "ON".equals(val) ? COL_GOOD : ("OFF".equals(val) ? COL_BAD : COL_GOLD);
                    float vs = 0.75F;
                    int vw = Math.round(this.font.width(val) * vs);
                    drawScaled(g, val, b.x + b.w - vw - 8, b.y + (b.h - 6.0F) / 2.0F, vCol, vs);
                }
            }
        }

        // Sleek recessed RPG sliders with crisp 0.75F labels and antique brass handle
        for (SliderDef s : sliders) {
            double t = Mth.clamp(s.getter.getAsDouble(), 0.0D, 1.0D);
            boolean hover = (inView && inside(cmx, cmy, s.x, s.y, s.w, s.h)) || draggingSlider == s;
            g.fill(s.x - 1, s.y - 1, s.x + s.w + 1, s.y + s.h + 1, 0x77090705);
            g.fillGradient(s.x, s.y, s.x + s.w, s.y + s.h, hover ? 0xEE2A221B : 0xDD1E1915, hover ? 0xEE1D1712 : 0xDD14100D);
            g.renderOutline(s.x, s.y, s.w, s.h, hover ? 0xFF8C704A : 0xFF3E3224);
            drawScaled(g, s.label, s.x + 8, s.y + 3.5F, COL_TEXT, 0.75F);
            String val = s.valueText.get();
            float vs = 0.75F;
            int vw = Math.round(this.font.width(val) * vs);
            drawScaled(g, val, s.x + s.w - vw - 8, s.y + 3.5F, hover ? COL_GOLD : 0xFFEAE0D0, vs);

            int tx = s.x + 8;
            int ty = s.y + s.h - 6;
            int tw = s.w - 16;
            int th = 2;
            g.fill(tx, ty, tx + tw, ty + th, COL_TRACK);
            g.renderOutline(tx - 1, ty - 1, tw + 2, th + 2, 0x883A2F22);
            int fillW = Math.round(tw * (float) t);
            if (fillW > 0) {
                g.fill(tx, ty, tx + fillW, ty + th, hover ? COL_FILL_HI : COL_FILL);
            }
            int kx = tx + fillW;
            g.fill(kx - 2, ty - 2, kx + 2, ty + th + 2, 0xFF1A140F);
            g.fill(kx - 1, ty - 1, kx + 1, ty + th + 1, hover ? 0xFFFFEAAC : COL_GOLD);
        }

        // Crisp keybind rows with clean 0.75F / 0.50F text
        for (KeyDef k : keyRows) {
            boolean listening = (this.listeningKey == k.mapping);
            boolean hover = inView && inside(cmx, cmy, k.x, k.y, k.w, k.h);
            g.fill(k.x, k.y, k.x + k.w, k.y + k.h, listening ? 0xEE3C2C18 : (hover ? 0xEE2B231C : 0xDD1A1511));
            g.renderOutline(k.x, k.y, k.w, k.h, listening ? COL_GOLD : (hover ? 0xFF8C704A : 0xFF3A2F22));
            drawScaled(g, k.label, k.x + 7, k.y + 6.5F, COL_TEXT, 0.75F);
            String keyStr = listening ? "Press Key..." : k.mapping.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
            float ks = 0.65F;
            int kw = Math.round(this.font.width(keyStr) * ks);
            drawScaled(g, keyStr, k.x + k.w - kw - 7, k.y + 6.8F, listening ? COL_GOLD : COL_TITLE, ks);
        }

        g.pose().popPose();
        g.disableScissor();

        // Subtle bottom scroll fade so content exits smoothly inside the viewport
        if (maxScroll() > 0.0F && this.scrollY < maxScroll() - 1.0F) {
            g.fillGradient(VIEW_X, VIEW_Y + VIEW_H - 12, VIEW_X + VIEW_W, VIEW_Y + VIEW_H, 0x000A0806, 0xCC0A0806);
        }

        // 4. Clean inset scrollbar sitting cleanly inside the brass border (no cap clipping)
        float maxS = maxScroll();
        int sbX = SCROLL_X - 2;
        g.fill(sbX + 1, VIEW_Y + 2, sbX + SCROLL_W - 1, VIEW_Y + VIEW_H - 2, 0xAA100C09);
        g.renderOutline(sbX + 1, VIEW_Y + 2, SCROLL_W - 2, VIEW_H - 4, 0xFF3A2E21);
        if (maxS > 0.0F) {
            int thumbW = SCROLL_W; // 8px wide -> native 49x96 ratio is ~16px tall
            int thumbH = 16;
            int thumbTravel = Math.max(1, VIEW_H - thumbH - 6);
            int thumbY = VIEW_Y + 3 + Math.round((this.scrollY / maxS) * thumbTravel);
            blitSmooth(g, TEX_SCROLL_THUMB, sbX, thumbY, thumbW, thumbH);
        }

        // 5. Footer divider + Done button + admin Vanilla... link
        blitSmooth(g, TEX_DIVIDER, 12, FOOTER_Y - 5, VW - 24, 5);
        int doneW = 92;
        int doneH = 22;
        int doneX = (VW - doneW) / 2;
        int doneY = FOOTER_Y + 2;
        boolean doneHover = inside(vmx, vmy, doneX, doneY, doneW, doneH);
        blitSmooth(g, doneHover ? TEX_BTN_GOLD : TEX_BTN_BRONZE, doneX, doneY, doneW, doneH);
        drawScaledCentered(g, "DONE", doneX + doneW / 2.0F, doneY + 8.0F, doneHover ? 0xFFFFFFFF : COL_GOLD, 0.78F);

        if (canOpenVanillaOptions()) {
            int vx = VW - 66;
            int vy = doneY + 6;
            boolean vh = inside(vmx, vmy, vx, vy - 2, 54, 14);
            drawScaled(g, "Vanilla...", vx + 6, vy, vh ? COL_GOLD : COL_MUTED, 0.68F);
        }

        g.pose().popPose();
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

    private void updateSliderFromLocal(SliderDef s, double cmx) {
        double t = Mth.clamp((cmx - (s.x + 8)) / (double) Math.max(1, s.w - 16), 0.0D, 1.0D);
        s.setter.accept(t);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.listeningKey != null) {
            this.listeningKey.setKey(InputConstants.Type.MOUSE.getOrCreate(button));
            KeyMapping.resetMapping();
            if (this.minecraft != null) this.minecraft.options.save();
            this.listeningKey = null;
            playClick();
            return true;
        }
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);

        computeTransform();
        double vmx = (mouseX - this.ox) / this.winScale;
        double vmy = (mouseY - this.oy) / this.winScale;

        // Close X
        if (inside(vmx, vmy, VW - 22, 10, 12, 12)) {
            playClick();
            this.onClose();
            return true;
        }

        // Tabs
        Tab[] tabs = Tab.values();
        int tabGap = 6;
        int tabW = (VW - 24 - tabGap * (tabs.length - 1)) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            if (inside(vmx, vmy, 12 + i * (tabW + tabGap), TAB_Y, tabW, TAB_H)) {
                switchTab(tabs[i]);
                return true;
            }
        }

        // Scrollbar thumb/track click (matches inset 16px thumb)
        float maxS = maxScroll();
        if (maxS > 0.0F && inside(vmx, vmy, SCROLL_X - 4, VIEW_Y, SCROLL_W + 4, VIEW_H)) {
            int thumbH = 16;
            int thumbTravel = Math.max(1, VIEW_H - thumbH - 6);
            int thumbY = VIEW_Y + 3 + Math.round((this.scrollY / maxS) * thumbTravel);
            if (vmy >= thumbY && vmy <= thumbY + thumbH) {
                this.draggingScrollThumb = true;
                this.scrollDragStartMouseY = (float) vmy;
                this.scrollDragStartY = this.scrollY;
            } else {
                float frac = Mth.clamp((float) ((vmy - VIEW_Y - 3 - thumbH / 2.0F) / thumbTravel), 0.0F, 1.0F);
                this.scrollY = frac * maxS;
            }
            return true;
        }

        // Done button
        int doneW = 92, doneH = 22;
        int doneX = (VW - doneW) / 2;
        int doneY = FOOTER_Y + 2;
        if (inside(vmx, vmy, doneX, doneY, doneW, doneH)) {
            playClick();
            this.onClose();
            return true;
        }

        // OP/Creative Vanilla... button
        if (canOpenVanillaOptions() && inside(vmx, vmy, VW - 66, doneY + 4, 54, 14)) {
            playClick();
            if (this.minecraft != null) {
                bypassReplacement = true;
                this.minecraft.setScreen(new OptionsScreen(this, this.minecraft.options));
            }
            return true;
        }

        // Inside scrollable viewport
        if (inside(vmx, vmy, VIEW_X, VIEW_Y, VIEW_W, VIEW_H)) {
            double cmx = vmx - VIEW_X;
            double cmy = vmy - VIEW_Y + this.scrollY;

            for (SliderDef s : sliders) {
                if (inside(cmx, cmy, s.x, s.y, s.w, s.h)) {
                    this.draggingSlider = s;
                    updateSliderFromLocal(s, cmx);
                    return true;
                }
            }
            for (ButtonDef b : buttons) {
                if (inside(cmx, cmy, b.x, b.y, b.w, b.h)) {
                    playClick();
                    b.onClick.run();
                    return true;
                }
            }
            for (KeyDef k : keyRows) {
                if (inside(cmx, cmy, k.x, k.y, k.w, k.h)) {
                    playClick();
                    this.listeningKey = k.mapping;
                    return true;
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button != 0) return super.mouseDragged(mouseX, mouseY, button, dx, dy);
        computeTransform();
        double vmx = (mouseX - this.ox) / this.winScale;
        double vmy = (mouseY - this.oy) / this.winScale;

        if (this.draggingScrollThumb) {
            float maxS = maxScroll();
            if (maxS > 0.0F) {
                int thumbH = 16;
                int thumbTravel = Math.max(1, VIEW_H - thumbH - 6);
                float delta = (float) vmy - this.scrollDragStartMouseY;
                this.scrollY = Mth.clamp(this.scrollDragStartY + (delta / thumbTravel) * maxS, 0.0F, maxS);
            }
            return true;
        }
        if (this.draggingSlider != null) {
            updateSliderFromLocal(this.draggingSlider, vmx - VIEW_X);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.draggingScrollThumb = false;
        if (this.draggingSlider != null) {
            this.draggingSlider = null;
            if (this.minecraft != null) this.minecraft.options.save();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
        if (maxScroll() > 0.0F) {
            this.scrollY = Mth.clamp(this.scrollY - (float) scrollYDelta * 22.0F, 0.0F, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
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
