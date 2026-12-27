package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.opengl.GL11;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPEquipActiveSkill;
import yesman.epicfight.network.client.CPUnlockActiveSkill;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog.Entry;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog.SkillLine;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

import java.util.ArrayList;
import java.util.List;

/**
 * War Thunder-style vertical Skill Research Tree UI built from modular dark-oak
 * and antique-bronze sprite pieces with true 9-slice borders, exact aspect-ratio
 * preservation (zero stretching), smooth scrolling Rank I-IV canvas, 6 class tabs,
 * Lv.1-5 upgrades (+10% DMG / -5% CD per lvl), Inspector sidebar, and Q/E/R/T/G dock.
 */
public class ActiveSkillScreen extends Screen {
    private static ResourceLocation tex(String name) {
        return EpicFightMod.identifier("textures/gui/skill_research/" + name + ".png");
    }

    private static final ResourceLocation TEX_HEADER = tex("header_bar");
    private static final ResourceLocation TEX_FRAME = tex("frame_9slice");
    private static final ResourceLocation TEX_TILE = tex("canvas_tile");
    private static final ResourceLocation TEX_TAB_OFF = tex("tab_inactive");
    private static final ResourceLocation TEX_TAB_ON = tex("tab_active");
    private static final ResourceLocation TEX_SHIELD = tex("rank_shield");
    private static final ResourceLocation TEX_DIVIDER = tex("rank_divider");
    private static final ResourceLocation TEX_SCROLL_TRACK = tex("scroll_track");
    private static final ResourceLocation TEX_SCROLL_THUMB = tex("scroll_thumb");
    private static final ResourceLocation TEX_INSPECTOR = tex("inspector_panel");
    private static final ResourceLocation TEX_DOCK = tex("hotkey_dock");
    private static final ResourceLocation TEX_SLOT_HL = tex("slot_highlight");
    private static final ResourceLocation TEX_BTN_UPGRADE = tex("btn_upgrade");
    private static final ResourceLocation TEX_BTN_EQUIP = tex("btn_equip");
    private static final ResourceLocation TEX_BTN_DISABLED = tex("btn_disabled");
    private static final ResourceLocation TEX_CONN_ON = tex("conn_active");
    private static final ResourceLocation TEX_CONN_OFF = tex("conn_inactive");
    private static final ResourceLocation TEX_CONN_ARROW = tex("conn_arrow");
    private static final ResourceLocation TEX_PIP_ON = tex("pip_on");
    private static final ResourceLocation TEX_PIP_OFF = tex("pip_off");
    private static final ResourceLocation TEX_LOCK = tex("icon_lock");
    private static final ResourceLocation TEX_CROWN = tex("icon_crown");
    private static final ResourceLocation TEX_CARD_LOCKED = tex("card_locked");
    private static final ResourceLocation TEX_CARD_AVAIL = tex("card_available");
    private static final ResourceLocation TEX_CARD_UNLOCKED = tex("card_unlocked");
    private static final ResourceLocation TEX_CARD_MAXED = tex("card_maxed");

    // Compact virtual coordinate system (zero stretching on all pieces!)
    private static final int VW = 540;
    private static final int VH = 318;
    private static final int HEADER_H = 34;

    private static final int LEFT_X = 8;
    private static final int LEFT_W = 360;
    private static final int TAB_Y = 41;
    private static final int TAB_H = 15;
    private static final int CANVAS_Y = 60;
    private static final int CANVAS_H = 187;
    private static final int FRAME_BORDER = 10;

    // Hotkey dock drawn at EXACT native aspect ratio (512x141 = 3.631 -> 218x60)
    private static final int DOCK_W = 218;
    private static final int DOCK_H = 60;
    private static final int DOCK_X = LEFT_X + (LEFT_W - DOCK_W) / 2;
    private static final int DOCK_Y = 252;
    private static final int DOCK_SLOT_SIZE = 24;
    private static final int DOCK_SLOT_Y = DOCK_Y + 18;
    private static final int[] DOCK_SLOT_CENTERS = { 31, 70, 109, 148, 187 };

    // Inspector drawn at EXACT native aspect ratio (393x640 = 0.614 -> 158x258)
    private static final int INSP_X = 374;
    private static final int INSP_Y = 40;
    private static final int INSP_W = 158;
    private static final int INSP_H = 258;

    private static final int CARD_W = 100;
    private static final int CARD_H = 32;
    private static final int CARD_GAP_X = 6;
    private static final int CARD_GAP_Y = 7;
    private static final int RANK_BAND_PAD_TOP = 16;
    private static final int RANK_BAND_PAD_BOT = 10;

    private static final String[] ROMAN = { "", "I", "II", "III", "IV" };

    private SkillLine selectedLine = SkillLine.WARRIOR;
    private String selectedSkillId = "step";
    private float scrollY = 0.0F;
    private float maxScrollY = 0.0F;
    private boolean draggingScroll = false;
    private boolean equipMode = false;

    private record CardRect(Entry entry, int rank, float x, float y, float w, float h) {}
    private final List<CardRect> layoutCards = new ArrayList<>();
    private final float[] rankBandY = new float[5];
    private float contentTotalH = 0.0F;

    private float uiScale = 1.0F;
    private float ox = 0.0F;
    private float oy = 0.0F;

    public ActiveSkillScreen() {
        super(Component.literal("Skill Research"));
    }

    @Override
    protected void init() {
        super.init();
        rebuildLayout();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Override empty so Minecraft 1.21.1 super.render() NEVER applies Gaussian blur on top of our UI!
    }

    private void computeTransform() {
        float sx = (this.width - 36.0F) / VW;
        float sy = (this.height - 32.0F) / VH;
        // Keep a clean, compact RPG scale with comfortable margin around all 4 edges
        this.uiScale = Math.max(0.55F, Math.min(0.86F, Math.min(sx, sy)));
        this.ox = (this.width - VW * this.uiScale) * 0.5F;
        this.oy = (this.height - VH * this.uiScale) * 0.5F;
    }

    private void rebuildLayout() {
        layoutCards.clear();
        float curY = 12.0F;
        float usableX = 44.0F;
        float usableW = LEFT_W - usableX - 24.0F; // stays well clear of frame border & scrollbar

        // Band 0: Shared Step & Roll base (counts as Rank I)
        List<Entry> shared = List.of(ActiveSkillCatalog.get("step"), ActiveSkillCatalog.get("roll"));
        curY = placeGroup(shared, 0, curY, usableX, usableW, true);

        // Bands 1..4: Class line Ranks I..IV
        for (int rank = 1; rank <= 4; rank++) {
            rankBandY[rank] = curY;
            List<Entry> list = ActiveSkillCatalog.getSkillsInLine(this.selectedLine, rank);
            curY = placeGroup(list, rank, curY + RANK_BAND_PAD_TOP, usableX, usableW, false) + RANK_BAND_PAD_BOT;
        }
        contentTotalH = curY + 8.0F;
        float viewportH = CANVAS_H - FRAME_BORDER * 2;
        maxScrollY = Math.max(0.0F, contentTotalH - viewportH);
        scrollY = Mth.clamp(scrollY, 0.0F, maxScrollY);
    }

    private float placeGroup(List<Entry> entries, int rank, float startY, float usableX, float usableW, boolean isShared) {
        if (entries.isEmpty()) return startY + 26.0F;
        int cols = Math.max(1, Math.min(3, (int) ((usableW + CARD_GAP_X) / (CARD_W + CARD_GAP_X))));
        int rows = (entries.size() + cols - 1) / cols;
        float y = startY;
        for (int r = 0; r < rows; r++) {
            int start = r * cols;
            int end = Math.min(entries.size(), start + cols);
            int count = end - start;
            float rowW = count * CARD_W + (count - 1) * CARD_GAP_X;
            float x0 = usableX + (usableW - rowW) * 0.5F;
            for (int c = 0; c < count; c++) {
                Entry e = entries.get(start + c);
                if (e != null) {
                    layoutCards.add(new CardRect(e, isShared ? 0 : rank, x0 + c * (CARD_W + CARD_GAP_X), y, CARD_W, CARD_H));
                }
            }
            y += CARD_H + (r < rows - 1 ? CARD_GAP_Y : 0);
        }
        return y + (isShared ? 18.0F : 0.0F);
    }

    private static void setupLinear(ResourceLocation tex) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private static void blitSmooth(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h) {
        setupLinear(tex);
        g.blit(tex, x, y, w, h, 0, 0, 1, 1, 1, 1);
    }

    private static void blitRegion(GuiGraphics g, ResourceLocation tex, int dx, int dy, int dw, int dh,
                                   float sx, float sy, float sw, float sh, float tw, float th) {
        setupLinear(tex);
        g.blit(tex, dx, dy, dw, dh, sx, sy, (int) sw, (int) sh, (int) tw, (int) th);
    }

    /** Horizontal 3-slice so curved brass end-caps NEVER stretch horizontally. */
    private static void draw3SliceH(GuiGraphics g, ResourceLocation tex, int dx, int dy, int dw, int dh,
                                    int sx, int sy, int sw, int sh, int endSrc, int endDst, int tw, int th) {
        setupLinear(tex);
        int midSrc = sw - endSrc * 2;
        int midDst = Math.max(0, dw - endDst * 2);
        g.blit(tex, dx, dy, endDst, dh, sx, sy, endSrc, sh, tw, th);
        if (midDst > 0) {
            g.blit(tex, dx + endDst, dy, midDst, dh, sx + endSrc, sy, midSrc, sh, tw, th);
        }
        g.blit(tex, dx + dw - endDst, dy, endDst, dh, sx + sw - endSrc, sy, endSrc, sh, tw, th);
    }

    /** True 9-slice draw so corners/rivets remain crisp and borders never stretch or bloat! */
    private static void draw9Slice(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h,
                                   int texSize, int srcCorner, int dstCorner) {
        setupLinear(tex);
        int sm = texSize - srcCorner * 2;
        int dm = Math.max(0, w - dstCorner * 2);
        int dh = Math.max(0, h - dstCorner * 2);
        // 4 corners
        g.blit(tex, x, y, dstCorner, dstCorner, 0, 0, srcCorner, srcCorner, texSize, texSize);
        g.blit(tex, x + w - dstCorner, y, dstCorner, dstCorner, texSize - srcCorner, 0, srcCorner, srcCorner, texSize, texSize);
        g.blit(tex, x, y + h - dstCorner, dstCorner, dstCorner, 0, texSize - srcCorner, srcCorner, srcCorner, texSize, texSize);
        g.blit(tex, x + w - dstCorner, y + h - dstCorner, dstCorner, dstCorner, texSize - srcCorner, texSize - srcCorner, srcCorner, srcCorner, texSize, texSize);
        // 4 edges (stretched along 1 axis only)
        if (dm > 0) {
            g.blit(tex, x + dstCorner, y, dm, dstCorner, srcCorner, 0, sm, srcCorner, texSize, texSize);
            g.blit(tex, x + dstCorner, y + h - dstCorner, dm, dstCorner, srcCorner, texSize - srcCorner, sm, srcCorner, texSize, texSize);
        }
        if (dh > 0) {
            g.blit(tex, x, y + dstCorner, dstCorner, dh, 0, srcCorner, srcCorner, sm, texSize, texSize);
            g.blit(tex, x + w - dstCorner, y + dstCorner, dstCorner, dh, texSize - srcCorner, srcCorner, srcCorner, sm, texSize, texSize);
        }
    }

    private void drawTiledCanvas(GuiGraphics g, int x, int y, int w, int h) {
        int ts = 64;
        for (int ty = y; ty < y + h; ty += ts) {
            for (int tx = x; tx < x + w; tx += ts) {
                int dw = Math.min(ts, x + w - tx);
                int dh = Math.min(ts, y + h - ty);
                RenderSystem.setShaderTexture(0, TEX_TILE);
                g.blit(TEX_TILE, tx, ty, dw, dh, 0, 0, dw, dh, ts, ts);
            }
        }
        g.fill(x, y, x + w, y + h, 0x52090705);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Clean dark scrim (NO blur!)
        g.fill(0, 0, this.width, this.height, 0xA8000000);
        computeTransform();

        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(ox, oy, 0.0F);
        pose.scale(uiScale, uiScale, 1.0F);

        // Subtle outer backing plate behind the whole window so nothing from the game world pokes through gaps
        g.fill(0, 0, VW, VH, 0xCC120E0B);
        draw9Slice(g, TEX_FRAME, 0, 0, VW, VH, 256, 48, 12);

        // 1. Header bar — unstretched wood + crisp 9-slice border + 3-sliced plaques & exact square X button!
        drawTiledCanvas(g, 4, 4, VW - 8, HEADER_H - 4);
        draw9Slice(g, TEX_FRAME, 2, 2, VW - 4, HEADER_H - 2, 256, 48, 9);
        // Left title plaque (3-sliced from header_bar.png [50..405, 44..152] so scrolls never stretch)
        draw3SliceH(g, TEX_HEADER, 14, 7, 130, 22, 50, 44, 355, 108, 95, 20, 960, 195);
        g.drawCenteredString(this.font, "SKILL RESEARCH", 79, 14, 0xFFFFE7B0);
        // Right points plaque (3-sliced from header_bar.png [672..890, 46..146])
        int pts = PlayerActiveSkillData.getClientPoints();
        draw3SliceH(g, TEX_HEADER, VW - 118, 7, 84, 22, 672, 46, 218, 100, 48, 11, 960, 195);
        g.drawCenteredString(this.font, "PTS: " + pts, VW - 76, 14, pts > 0 ? 0xFFFFD166 : 0xFFBEB098);
        // Far-right EXACT square X close button (cropped from header_bar.png [901..958, 0..56])
        boolean hoverClose = vmx >= VW - 28 && vmx <= VW - 8 && vmy >= 8 && vmy <= 28;
        blitRegion(g, TEX_HEADER, VW - 28, 8, 20, 20, 901, 0, 57, 56, 960, 195);
        if (hoverClose) g.fill(VW - 27, 9, VW - 9, 27, 0x33FFD166);

        // 2. 6 Class Tabs
        SkillLine[] lines = ActiveSkillCatalog.CLASS_LINES;
        float tabW = (LEFT_W - (lines.length - 1) * 3.0F) / lines.length;
        for (int i = 0; i < lines.length; i++) {
            SkillLine line = lines[i];
            int tx = Math.round(LEFT_X + i * (tabW + 3.0F));
            int tw = Math.round(tabW);
            boolean active = (line == this.selectedLine);
            boolean hover = vmx >= tx && vmx <= tx + tw && vmy >= TAB_Y && vmy <= TAB_Y + TAB_H;
            blitSmooth(g, active ? TEX_TAB_ON : TEX_TAB_OFF, tx, TAB_Y, tw, TAB_H);
            if (hover && !active) {
                g.fill(tx + 2, TAB_Y + 2, tx + tw - 2, TAB_Y + TAB_H - 2, 0x22FFD87A);
            }
            int linePts = PlayerActiveSkillData.getClientLinePoints(line);
            int txtColor = active ? 0xFFFFF0C4 : (hover ? 0xFFE6D6B8 : 0xFFAFA28E);
            pose.pushPose();
            pose.translate(tx + tw * 0.5F, TAB_Y + 4.5F, 0.0F);
            pose.scale(0.76F, 0.76F, 1.0F);
            g.drawCenteredString(this.font, line.getDisplayName(), 0, 0, txtColor);
            pose.popPose();
            if (linePts > 0) {
                String lp = String.valueOf(linePts);
                int pillW = Math.max(10, Math.round(this.font.width(lp) * 0.55F) + 4);
                int pillX1 = tx + tw - 1;
                int pillX0 = pillX1 - pillW;
                // Clean mini pill on top-right corner so number NEVER merges with tab text
                g.fill(pillX0, TAB_Y - 3, pillX1, TAB_Y + 5, 0xEE1A1410);
                pose.pushPose();
                pose.translate((pillX0 + pillX1) * 0.5F, TAB_Y - 1.2F, 0.0F);
                pose.scale(0.55F, 0.55F, 1.0F);
                g.drawCenteredString(this.font, lp, 0, 0, line.getColor());
                pose.popPose();
            }
        }

        // 3. Scrollable Tree Canvas (clipped strictly INSIDE true 9-slice border)
        int cx = LEFT_X + 4;
        int cy = CANVAS_Y + 4;
        int cw = LEFT_W - 8;
        int ch = CANVAS_H - 8;
        drawTiledCanvas(g, cx, cy, cw, ch);

        int sx0 = (int) Math.floor(ox + (LEFT_X + 6) * uiScale);
        int sy0 = (int) Math.floor(oy + (CANVAS_Y + 6) * uiScale);
        int sx1 = (int) Math.ceil(ox + (LEFT_X + LEFT_W - 6) * uiScale);
        int sy1 = (int) Math.ceil(oy + (CANVAS_Y + CANVAS_H - 6) * uiScale);
        g.enableScissor(sx0, sy0, sx1, sy1);

        pose.pushPose();
        pose.translate(LEFT_X, CANVAS_Y + 6 - scrollY, 0.0F);

        // Shared base label
        pose.pushPose();
        pose.translate(192, 2, 0.0F);
        pose.scale(0.76F, 0.76F, 1.0F);
        g.drawCenteredString(this.font, "BASE (SHARED)", 0, 0, 0xFFD8C292);
        pose.popPose();

        // Vertical connectors between Shared Base and Rank I
        boolean baseActive = PlayerActiveSkillData.isClientUnlocked("step") || PlayerActiveSkillData.isClientUnlocked("roll");
        blitSmooth(g, baseActive ? TEX_CONN_ON : TEX_CONN_OFF, 189, 45, 5, 13);
        blitSmooth(g, TEX_CONN_ARROW, 186, 53, 10, 10);

        // Rank I..IV bands + shields + horizontal brass dividers
        int linePts = PlayerActiveSkillData.getClientLinePoints(this.selectedLine);
        for (int rank = 1; rank <= 4; rank++) {
            float ry = rankBandY[rank];
            boolean unlocked = PlayerActiveSkillData.isClientRankUnlocked(this.selectedLine, rank);
            int req = ActiveSkillCatalog.RANK_POINT_REQ[rank];

            // 3-sliced divider bar so diamond end-tips stay sharp
            draw3SliceH(g, TEX_DIVIDER, 10, (int) ry + 1, LEFT_W - 30, 6, 0, 0, 512, 24, 24, 8, 512, 24);
            // Left vertical shield badge (cleanly inside border!)
            blitSmooth(g, TEX_SHIELD, 12, (int) ry + 9, 24, 34);
            g.drawCenteredString(this.font, ROMAN[rank], 24, (int) ry + 19, unlocked ? 0xFFFFE7A3 : 0xFF8C8880);
            if (rank == 4) {
                blitSmooth(g, TEX_CROWN, 17, (int) ry + 5, 14, 11);
            }
            pose.pushPose();
            pose.translate(24, (int) ry + 45, 0.0F);
            pose.scale(0.58F, 0.58F, 1.0F);
            if (!unlocked) {
                blitSmooth(g, TEX_LOCK, -5, -21, 10, 12);
                g.drawCenteredString(this.font, req + "pt", 0, 0, 0xFFD67A6E);
            } else if (rank > 1) {
                g.drawCenteredString(this.font, linePts + "/" + req, 0, 0, 0xFF9BE6A8);
            }
            pose.popPose();
        }

        // Skill Cards
        for (CardRect cr : layoutCards) {
            Entry e = cr.entry;
            int lvl = PlayerActiveSkillData.getClientSkillLevel(e.id());
            boolean rankOpen = cr.rank == 0 || PlayerActiveSkillData.isClientRankUnlocked(this.selectedLine, cr.rank);
            boolean maxed = lvl >= ActiveSkillCatalog.MAX_SKILL_LEVEL;
            boolean avail = rankOpen && lvl == 0 && PlayerActiveSkillData.getClientPoints() >= 1;
            ResourceLocation cardTex = maxed ? TEX_CARD_MAXED : (lvl > 0 ? TEX_CARD_UNLOCKED : (avail ? TEX_CARD_AVAIL : TEX_CARD_LOCKED));

            int rx = Math.round(cr.x);
            int ry = Math.round(cr.y);
            blitSmooth(g, cardTex, rx, ry, (int) cr.w, (int) cr.h);

            if (e.id().equals(this.selectedSkillId)) {
                g.renderOutline(rx - 1, ry - 1, (int) cr.w + 2, (int) cr.h + 2, 0xFFFFE082);
            }

            // Icon centered strictly inside card's carved left socket (24x24)
            if (!rankOpen) RenderSystem.setShaderColor(0.50F, 0.50F, 0.56F, 0.85F);
            blitSmooth(g, e.icon(), rx + 4, ry + 4, 24, 24);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (!rankOpen && lvl == 0) {
                blitSmooth(g, TEX_LOCK, rx + 19, ry + 17, 9, 11);
            }

            String shortName = trimName(e.displayName(), (int) cr.w - 34);
            int nameColor = maxed ? 0xFFB8FFD0 : (lvl > 0 ? 0xFFFFE9B0 : (avail ? 0xFFEAE2D2 : 0xFF8C8D92));
            pose.pushPose();
            pose.translate(rx + 31, ry + 5, 0.0F);
            pose.scale(0.64F, 0.64F, 1.0F);
            g.drawString(this.font, shortName, 0, 0, nameColor, true);
            pose.popPose();

            // 5 Diamond Level Pips
            for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
                blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, rx + 31 + p * 8, ry + 15, 7, 7);
            }

            pose.pushPose();
            pose.translate(rx + 31, ry + 24, 0.0F);
            pose.scale(0.54F, 0.54F, 1.0F);
            g.drawString(this.font, "Lv." + lvl, 0, 0, lvl > 0 ? 0xFFFFD87A : 0xFF88847E, false);
            pose.popPose();

            int eqSlot = PlayerActiveSkillData.findClientEquippedSlot(e.id());
            if (eqSlot >= 0) {
                String k = "[" + ActiveSkillCatalog.SLOT_KEYS[eqSlot] + "]";
                pose.pushPose();
                pose.translate(rx + cr.w - 16, ry + 23, 0.0F);
                pose.scale(0.58F, 0.58F, 1.0F);
                g.drawString(this.font, k, 0, 0, 0xFF9BE6A8, true);
                pose.popPose();
            }
        }

        pose.popPose();
        g.disableScissor();

        // Thin true 9-slice bronze border around canvas (zero bloated rivets!)
        draw9Slice(g, TEX_FRAME, LEFT_X, CANVAS_Y, LEFT_W, CANVAS_H, 256, 48, FRAME_BORDER);

        // Scrollbar tucked neatly inside canvas right edge (fixed brass thumb aspect ratio!)
        int sbX = LEFT_X + LEFT_W - 14;
        int sbY = CANVAS_Y + 10;
        int sbH = CANVAS_H - 20;
        blitSmooth(g, TEX_SCROLL_TRACK, sbX, sbY, 7, sbH);
        if (maxScrollY > 0.0F) {
            int thumbH = 22;
            int thumbY = sbY + Math.round((sbH - thumbH) * (scrollY / maxScrollY));
            blitSmooth(g, TEX_SCROLL_THUMB, sbX - 2, thumbY, 11, thumbH);
        }

        // 4. Bottom 5-slot Hotkey Dock at EXACT native 512x141 aspect ratio (ZERO distortion!)
        blitSmooth(g, TEX_DOCK, DOCK_X, DOCK_Y, DOCK_W, DOCK_H);
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int sx = DOCK_X + DOCK_SLOT_CENTERS[i] - DOCK_SLOT_SIZE / 2;
            String eqId = PlayerActiveSkillData.getClientSlotSkill(i);
            Entry eq = ActiveSkillCatalog.get(eqId);
            boolean hoverSlot = vmx >= sx && vmx <= sx + DOCK_SLOT_SIZE && vmy >= DOCK_SLOT_Y && vmy <= DOCK_SLOT_Y + DOCK_SLOT_SIZE;
            if (equipMode || hoverSlot) {
                blitSmooth(g, TEX_SLOT_HL, sx - 3, DOCK_SLOT_Y - 3, DOCK_SLOT_SIZE + 6, DOCK_SLOT_SIZE + 6);
            }
            if (eq != null) {
                blitSmooth(g, eq.icon(), sx + 1, DOCK_SLOT_Y + 1, DOCK_SLOT_SIZE - 2, DOCK_SLOT_SIZE - 2);
            }
            // Crisp dark keycap pill inside top-left corner of slot so gold bezels stay 100% clean
            g.fill(sx + 1, DOCK_SLOT_Y + 1, sx + 9, DOCK_SLOT_Y + 9, 0xCC120D09);
            pose.pushPose();
            pose.translate(sx + 5, DOCK_SLOT_Y + 2.2F, 0.0F);
            pose.scale(0.62F, 0.62F, 1.0F);
            g.drawCenteredString(this.font, ActiveSkillCatalog.SLOT_KEYS[i], 0, 0, 0xFFFFE59E);
            pose.popPose();
        }
        // Subtle hint label to the left/right of centered dock
        pose.pushPose();
        pose.translate(LEFT_X + 38, DOCK_Y + 26, 0.0F);
        pose.scale(0.62F, 0.62F, 1.0F);
        g.drawCenteredString(this.font, "HOTBAR", 0, 0, 0xFFBFB094);
        g.drawCenteredString(this.font, "R-CLK: CLR", 0, 11, 0xFF8C806E);
        pose.popPose();

        // 5. Right Inspector Sidebar (exact native 393x640 aspect ratio!)
        renderInspector(g, vmx, vmy);

        pose.popPose();
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderInspector(GuiGraphics g, double vmx, double vmy) {
        blitSmooth(g, TEX_INSPECTOR, INSP_X, INSP_Y, INSP_W, INSP_H);
        Entry sel = ActiveSkillCatalog.get(this.selectedSkillId);
        if (sel == null) sel = ActiveSkillCatalog.get("step");
        if (sel == null) return;

        int lvl = PlayerActiveSkillData.getClientSkillLevel(sel.id());
        SkillLine line = ActiveSkillCatalog.lineOf(sel.id());
        int rank = ActiveSkillCatalog.rankOf(sel.id());
        boolean rankOpen = PlayerActiveSkillData.isClientRankUnlocked(line, rank);
        int req = ActiveSkillCatalog.RANK_POINT_REQ[Math.min(4, Math.max(1, rank))];
        int linePts = PlayerActiveSkillData.getClientLinePoints(line);
        boolean maxed = lvl >= ActiveSkillCatalog.MAX_SKILL_LEVEL;
        boolean canUp = PlayerActiveSkillData.canClientUpgrade(sel.id());

        // Exact measured icon socket inside inspector_panel.png (center 196.5, 112 -> virtual +79, +45)
        blitSmooth(g, sel.icon(), INSP_X + 64, INSP_Y + 30, 30, 30);

        var pose = g.pose();
        g.drawCenteredString(this.font, trimName(sel.displayName(), 126), INSP_X + INSP_W / 2, INSP_Y + 76, 0xFFFFE7A3);
        pose.pushPose();
        pose.translate(INSP_X + INSP_W / 2, INSP_Y + 87, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        g.drawCenteredString(this.font, line.getDisplayName().toUpperCase() + " • RANK " + ROMAN[rank], 0, 0, line.getColor());
        pose.popPose();

        for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
            blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, INSP_X + 55 + p * 10, INSP_Y + 97, 8, 8);
        }

        double passiveCdr = PlayerSkillTreeData.getClientCooldownReduction();
        int curLvlEff = Math.max(1, lvl);
        int nextLvlEff = Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, curLvlEff + (lvl == 0 ? 0 : 1));
        float curCd = sel.cooldownTicks(passiveCdr, curLvlEff) / 20.0F;
        float nxtCd = sel.cooldownTicks(passiveCdr, nextLvlEff) / 20.0F;
        int curPct = (int) Math.round(sel.damageMult(curLvlEff) * 100.0D);
        int nxtPct = (int) Math.round(sel.damageMult(nextLvlEff) * 100.0D);

        pose.pushPose();
        pose.translate(INSP_X + 20, INSP_Y + 112, 0.0F);
        pose.scale(0.66F, 0.66F, 1.0F);
        g.drawString(this.font, "Level: " + lvl + " / " + ActiveSkillCatalog.MAX_SKILL_LEVEL, 0, 0, 0xFFEAE0C8, false);
        if (!maxed && lvl > 0) {
            g.drawString(this.font, String.format("DMG/Heal: %d%% -> %d%%", curPct, nxtPct), 0, 12, 0xFF9BE6A8, false);
            g.drawString(this.font, String.format("Cooldown: %.1fs -> %.1fs", curCd, nxtCd), 0, 24, 0xFF7CC7FF, false);
        } else {
            g.drawString(this.font, String.format("DMG/Heal: %d%%", curPct), 0, 12, 0xFF9BE6A8, false);
            g.drawString(this.font, String.format("Cooldown: %.1fs", curCd), 0, 24, 0xFF7CC7FF, false);
        }
        String costStr = sel.id().startsWith("bv_") ? "HP Cost (Blood Pact)" : ("Mana: " + sel.manaCost());
        if (sel.maxCharges() > 1) costStr += " | x" + sel.maxCharges();
        g.drawString(this.font, costStr, 0, 36, sel.id().startsWith("bv_") ? 0xFFFF8888 : 0xFF8CD5FF, false);
        if (!rankOpen) {
            g.drawString(this.font, "Rank Locked: " + linePts + "/" + req + " pt", 0, 48, 0xFFFF8A80, false);
        }
        pose.popPose();

        List<FormattedCharSequence> lines = this.font.split(Component.literal(sel.description()), 172);
        pose.pushPose();
        pose.translate(INSP_X + 20, INSP_Y + 157, 0.0F);
        pose.scale(0.64F, 0.64F, 1.0F);
        int maxLines = Math.min(7, lines.size());
        for (int i = 0; i < maxLines; i++) {
            g.drawString(this.font, lines.get(i), 0, i * 10, 0xFFCDBFA8, false);
        }
        pose.popPose();

        // Exact measured bottom 2 button sockets inside inspector_panel.png (x=[46..184] & [208..346], y=[550..607])
        int b1x = INSP_X + 21;
        int b2x = INSP_X + 86;
        int by = INSP_Y + 223;
        int bw = 51;
        int bh = 19;

        boolean h1 = vmx >= b1x && vmx <= b1x + bw && vmy >= by && vmy <= by + bh;
        blitSmooth(g, canUp ? TEX_BTN_UPGRADE : TEX_BTN_DISABLED, b1x, by, bw, bh);
        if (h1 && canUp) g.fill(b1x + 2, by + 2, b1x + bw - 2, by + bh - 2, 0x22FFFFFF);
        String upLabel = maxed ? "MAXED" : (!rankOpen ? "LOCKED" : (lvl == 0 ? "UNLOCK" : "UPGRADE"));
        pose.pushPose();
        pose.translate(b1x + bw * 0.5F, by + 6.5F, 0.0F);
        pose.scale(0.62F, 0.62F, 1.0F);
        g.drawCenteredString(this.font, upLabel, 0, 0, canUp ? 0xFFFFF4D6 : 0xFF9A958E);
        pose.popPose();

        boolean canEquip = lvl > 0;
        boolean h2 = vmx >= b2x && vmx <= b2x + bw && vmy >= by && vmy <= by + bh;
        blitSmooth(g, canEquip ? (equipMode ? TEX_BTN_UPGRADE : TEX_BTN_EQUIP) : TEX_BTN_DISABLED, b2x, by, bw, bh);
        if (h2 && canEquip) g.fill(b2x + 2, by + 2, b2x + bw - 2, by + bh - 2, 0x22FFFFFF);
        pose.pushPose();
        pose.translate(b2x + bw * 0.5F, by + 6.5F, 0.0F);
        pose.scale(0.62F, 0.62F, 1.0F);
        g.drawCenteredString(this.font, equipMode ? "PICK KEY" : "EQUIP", 0, 0, canEquip ? 0xFFFFEED0 : 0xFF9A958E);
        pose.popPose();
    }

    private String trimName(String name, int maxPx) {
        if (this.font.width(name) * 0.64F <= maxPx) return name;
        String s = name;
        while (s.length() > 3 && this.font.width(s + "..") * 0.64F > maxPx) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        computeTransform();
        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        // Close square X button
        if (vmx >= VW - 30 && vmx <= VW - 6 && vmy >= 6 && vmy <= 30) {
            this.onClose();
            return true;
        }

        // 6 Class Tabs
        SkillLine[] lines = ActiveSkillCatalog.CLASS_LINES;
        float tabW = (LEFT_W - (lines.length - 1) * 3.0F) / lines.length;
        for (int i = 0; i < lines.length; i++) {
            float tx = LEFT_X + i * (tabW + 3.0F);
            if (vmx >= tx && vmx <= tx + tabW && vmy >= TAB_Y && vmy <= TAB_Y + TAB_H) {
                this.selectedLine = lines[i];
                this.scrollY = 0.0F;
                this.equipMode = false;
                rebuildLayout();
                List<Entry> r1 = ActiveSkillCatalog.getSkillsInLine(this.selectedLine, 1);
                if (!r1.isEmpty()) this.selectedSkillId = r1.get(0).id();
                return true;
            }
        }

        // Scrollbar drag
        int sbX = LEFT_X + LEFT_W - 18;
        if (maxScrollY > 0.0F && vmx >= sbX && vmx <= sbX + 16 && vmy >= CANVAS_Y + 6 && vmy <= CANVAS_Y + CANVAS_H - 6) {
            draggingScroll = true;
            updateScrollFromMouse(vmy);
            return true;
        }

        // Tree Cards inside canvas viewport
        if (vmx >= LEFT_X + 6 && vmx <= LEFT_X + LEFT_W - 18 && vmy >= CANVAS_Y + 6 && vmy <= CANVAS_Y + CANVAS_H - 6) {
            double localX = vmx - LEFT_X;
            double localY = vmy - (CANVAS_Y + 6 - scrollY);
            for (CardRect cr : layoutCards) {
                if (localX >= cr.x && localX <= cr.x + cr.w && localY >= cr.y && localY <= cr.y + cr.h) {
                    this.selectedSkillId = cr.entry.id();
                    this.equipMode = false;
                    return true;
                }
            }
        }

        // Hotkey Dock Q/E/R/T/G (exact aspect-locked slots)
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int sx = DOCK_X + DOCK_SLOT_CENTERS[i] - DOCK_SLOT_SIZE / 2;
            if (vmx >= sx - 2 && vmx <= sx + DOCK_SLOT_SIZE + 2 && vmy >= DOCK_SLOT_Y - 2 && vmy <= DOCK_SLOT_Y + DOCK_SLOT_SIZE + 2) {
                if (button == 1) {
                    EpicFightNetworkManager.sendToServer(new CPEquipActiveSkill(i, ""));
                    return true;
                }
                if (PlayerActiveSkillData.isClientUnlocked(this.selectedSkillId)) {
                    EpicFightNetworkManager.sendToServer(new CPEquipActiveSkill(i, this.selectedSkillId));
                    this.equipMode = false;
                    return true;
                }
            }
        }

        // Inspector Buttons
        int b1x = INSP_X + 21;
        int b2x = INSP_X + 86;
        int by = INSP_Y + 223;
        int bw = 51;
        int bh = 19;
        if (vmx >= b1x && vmx <= b1x + bw && vmy >= by && vmy <= by + bh) {
            if (PlayerActiveSkillData.canClientUpgrade(this.selectedSkillId)) {
                EpicFightNetworkManager.sendToServer(new CPUnlockActiveSkill(this.selectedSkillId));
            }
            return true;
        }
        if (vmx >= b2x && vmx <= b2x + bw && vmy >= by && vmy <= by + bh) {
            if (PlayerActiveSkillData.isClientUnlocked(this.selectedSkillId)) {
                this.equipMode = !this.equipMode;
            }
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void updateScrollFromMouse(double vmy) {
        int sbY = CANVAS_Y + 10;
        int sbH = CANVAS_H - 20;
        float ratio = Mth.clamp((float) ((vmy - sbY) / Math.max(1, sbH)), 0.0F, 1.0F);
        this.scrollY = ratio * maxScrollY;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (draggingScroll && maxScrollY > 0.0F) {
            double vmy = (mouseY - oy) / uiScale;
            updateScrollFromMouse(vmy);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScroll = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
        if (maxScrollY > 0.0F) {
            this.scrollY = Mth.clamp(this.scrollY - (float) scrollYDelta * 26.0F, 0.0F, maxScrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
    }
}
