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
 * Polished single-canvas War Thunder-style Skill Research Tree UI.
 * - Balanced RPG aspect ratio (~1.95:1) with compact unzoomed scale (uiScale <= 0.86F).
 * - Seamless dark-oak header wood & seamless 4-way symmetric canvas floor tile.
 * - Dedicated non-overlapping left Rank Rail (cards clip cleanly before the rail).
 * - Identical ornate vertical & horizontal scrollbars (same track/thumb sprites).
 * - Unified 4px metallic connector pipes connecting BASE (Step/Roll) -> 6 Class Lines -> Ranks I-IV.
 */
public class ActiveSkillScreen extends Screen {
    private static ResourceLocation tex(String name) {
        return EpicFightMod.identifier("textures/gui/skill_research/" + name + ".png");
    }

    private static final ResourceLocation TEX_HEADER = tex("header_bar");
    private static final ResourceLocation TEX_HEADER_WOOD = tex("header_wood");
    private static final ResourceLocation TEX_FRAME = tex("frame_9slice");
    private static final ResourceLocation TEX_TILE = tex("canvas_tile");
    private static final ResourceLocation TEX_TAB_OFF = tex("tab_inactive");
    private static final ResourceLocation TEX_TAB_ON = tex("tab_active");
    private static final ResourceLocation TEX_SHIELD = tex("rank_shield");
    private static final ResourceLocation TEX_DIVIDER = tex("rank_divider");
    private static final ResourceLocation TEX_SCROLL_TRACK = tex("scroll_track");
    private static final ResourceLocation TEX_SCROLL_THUMB = tex("scroll_thumb");
    private static final ResourceLocation TEX_SCROLL_TRACK_H = tex("scroll_track_h");
    private static final ResourceLocation TEX_SCROLL_THUMB_H = tex("scroll_thumb_h");
    private static final ResourceLocation TEX_INSPECTOR = tex("inspector_panel");
    private static final ResourceLocation TEX_DOCK = tex("hotkey_dock");
    private static final ResourceLocation TEX_SLOT_HL = tex("slot_highlight");
    private static final ResourceLocation TEX_BTN_UPGRADE = tex("btn_upgrade");
    private static final ResourceLocation TEX_BTN_EQUIP = tex("btn_equip");
    private static final ResourceLocation TEX_BTN_DISABLED = tex("btn_disabled");
    private static final ResourceLocation TEX_CONN_ON = tex("conn_active");
    private static final ResourceLocation TEX_CONN_OFF = tex("conn_inactive");
    private static final ResourceLocation TEX_CONN_ON_H = tex("conn_active_h");
    private static final ResourceLocation TEX_CONN_OFF_H = tex("conn_inactive_h");
    private static final ResourceLocation TEX_CONN_ARROW = tex("conn_arrow");
    private static final ResourceLocation TEX_PIP_ON = tex("pip_on");
    private static final ResourceLocation TEX_PIP_OFF = tex("pip_off");
    private static final ResourceLocation TEX_LOCK = tex("icon_lock");
    private static final ResourceLocation TEX_CROWN = tex("icon_crown");
    private static final ResourceLocation TEX_CARD_LOCKED = tex("card_locked");
    private static final ResourceLocation TEX_CARD_AVAIL = tex("card_available");
    private static final ResourceLocation TEX_CARD_UNLOCKED = tex("card_unlocked");
    private static final ResourceLocation TEX_CARD_MAXED = tex("card_maxed");

    // Taller balanced single-frame RPG layout (fits ~3 Ranks vertically without shrinking cards)
    private static final int VH = 436;
    private static final int HEADER_H = 29;
    private static final int LEFT_X = 4;
    private static final int CANVAS_Y = 31;
    private static final int CANVAS_H = 352;
    private static final int RANK_RAIL_W = 24;
    private static final int SCROLL_THICK = 7;

    // Compact Hotkey dock at EXACT native aspect ratio (512x141 = 3.631 -> 160x44 = 3.636)
    private static final int DOCK_W = 160;
    private static final int DOCK_H = 44;
    private static final int DOCK_Y = 387;
    private static final int DOCK_SLOT_SIZE = 18;
    private static final int DOCK_SLOT_Y = DOCK_Y + 13;
    private static final int[] DOCK_SLOT_CENTERS = { 23, 51, 80, 108, 137 };

    // Clean spacious single-column Inspector (no nested wood-in-slate borders!)
    private static final int INSP_W = 196;
    private static final int INSP_H = 276;
    private static final int INSP_Y = 31;
    private static final int INSP_BTN_Y = INSP_Y + INSP_H - 28;
    private static final int INSP_BTN_W = 84;
    private static final int INSP_BTN_H = 20;

    // Unified 2D tree world geometry (exact card aspect 264x84 = 3.143 -> 94x30 = 3.133)
    private static final int CARD_W = 94;
    private static final int CARD_H = 30;
    private static final int CARD_GAP_X = 8;
    private static final int CARD_GAP_Y = 8;
    private static final int COL_SUBCOLS = 2;
    private static final int COL_W = CARD_W * COL_SUBCOLS + CARD_GAP_X; // 196
    private static final int LINE_GAP_X = 24;
    private static final int WORLD_PAD_X = 22;
    private static final int BASE_TOP_Y = 20;
    private static final int BASE_TRUNK_Y = 62;
    private static final int COL_HEADER_Y = 78;
    private static final int COL_HEADER_H = 18;
    private static final int RANK_BAND_TOP_GAP = 16;
    private static final int RANK_BAND_BOT_GAP = 12;
    private static final int PIPE_W = 4;

    private static final String[] ROMAN = { "", "I", "II", "III", "IV" };

    // Dynamic window geometry (balanced ~1.95:1 max width, compact unzoomed scale)
    private int vw = 716;
    private int leftW = 536;
    private int inspX = 550;
    private int dockX = 167;
    private float uiScale = 0.86F;
    private float ox = 0.0F;
    private float oy = 0.0F;

    // Interactive state
    private String selectedSkillId = "step";
    private boolean equipMode = false;

    // 2D canvas camera
    private float panX = 0.0F;
    private float panY = 0.0F;
    private float canvasZoom = 1.0F;
    private boolean hasCenteredOnce = false;

    // Drag / scrollbar state
    private boolean panningCanvas = false;
    private boolean dragMoved = false;
    private double dragStartX = 0.0D;
    private double dragStartY = 0.0D;
    private float dragStartPanX = 0.0F;
    private float dragStartPanY = 0.0F;
    private boolean draggingVScroll = false;
    private boolean draggingHScroll = false;

    private record CardRect(Entry entry, SkillLine line, int rank, float x, float y, float w, float h) {}
    private record ColumnInfo(SkillLine line, int index, float x, float w, float cx, float bottomSpineY) {}

    private final List<CardRect> layoutCards = new ArrayList<>();
    private final List<ColumnInfo> columns = new ArrayList<>();
    private final float[] rankBandY = new float[5];
    private final float[] rankBandH = new float[5];
    private float worldW = 1340.0F;
    private float worldH = 460.0F;
    private float baseCenterX = 670.0F;

    public ActiveSkillScreen() {
        super(Component.literal("Skill Research"));
    }

    @Override
    protected void init() {
        super.init();
        computeTransform();
        rebuildWorldLayout();
        if (!hasCenteredOnce) {
            centerCameraOnBase();
            hasCenteredOnce = true;
        } else {
            clampPan();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Empty so Minecraft 1.21.1 never blurs our crisp UI!
    }

    private void computeTransform() {
        // Keep exact crisp compact scale based on height (never bloats elements!)
        float sy = (this.height - 24.0F) / VH;
        this.uiScale = Math.max(0.50F, Math.min(0.86F, sy));
        // Balanced ~1.95:1 RPG aspect ratio: taller canvas + spacious Inspector
        int availVw = (int) Math.floor((this.width - 28.0F) / this.uiScale);
        this.vw = Mth.clamp(availVw, 590, 846);
        this.inspX = this.vw - INSP_W - 5;
        this.leftW = this.inspX - LEFT_X - 2;
        this.dockX = LEFT_X + (this.leftW - DOCK_W) / 2;
        this.ox = (this.width - this.vw * this.uiScale) * 0.5F;
        this.oy = (this.height - VH * this.uiScale) * 0.5F;
    }

    // Tree viewport cleanly inside left column, right of Rank Rail & clear of scrollbars
    private int viewX() { return LEFT_X + RANK_RAIL_W + 3; }
    private int viewY() { return CANVAS_Y + 1; }
    private int viewW() { return this.leftW - RANK_RAIL_W - 3 - SCROLL_THICK - 5; }
    private int viewH() { return CANVAS_H - SCROLL_THICK - 5; }

    private void rebuildWorldLayout() {
        layoutCards.clear();
        columns.clear();

        SkillLine[] lines = ActiveSkillCatalog.CLASS_LINES;
        float[] colX = new float[lines.length];
        float[] colCx = new float[lines.length];
        float[] colLastY = new float[lines.length];

        float x = WORLD_PAD_X;
        for (int i = 0; i < lines.length; i++) {
            colX[i] = x;
            colCx[i] = x + COL_W * 0.5F;
            colLastY[i] = COL_HEADER_Y + COL_HEADER_H;
            x += COL_W + (i < lines.length - 1 ? LINE_GAP_X : 0);
        }
        this.worldW = x + WORLD_PAD_X;
        this.baseCenterX = (colCx[0] + colCx[lines.length - 1]) * 0.5F;

        // Shared base: Step & Roll centered over all 6 class lines
        Entry stepEntry = ActiveSkillCatalog.get("step");
        Entry rollEntry = ActiveSkillCatalog.get("roll");
        float baseRowW = CARD_W * 2 + CARD_GAP_X;
        float baseX0 = this.baseCenterX - baseRowW * 0.5F;
        if (stepEntry != null) {
            layoutCards.add(new CardRect(stepEntry, SkillLine.SHARED, 0, baseX0, BASE_TOP_Y, CARD_W, CARD_H));
        }
        if (rollEntry != null) {
            layoutCards.add(new CardRect(rollEntry, SkillLine.SHARED, 0, baseX0 + CARD_W + CARD_GAP_X, BASE_TOP_Y, CARD_W, CARD_H));
        }

        // Ranks I..IV — top-aligned rows inside uniform horizontal bands (clean War Thunder grid!)
        float curY = COL_HEADER_Y + COL_HEADER_H + 10;
        for (int rank = 1; rank <= 4; rank++) {
            rankBandY[rank] = curY;
            int maxRows = 1;
            for (SkillLine line : lines) {
                int count = ActiveSkillCatalog.getSkillsInLine(line, rank).size();
                int rows = Math.max(1, (count + COL_SUBCOLS - 1) / COL_SUBCOLS);
                if (rows > maxRows) maxRows = rows;
            }
            float bandInnerH = maxRows * CARD_H + (maxRows - 1) * CARD_GAP_Y;
            float bandTotalH = RANK_BAND_TOP_GAP + bandInnerH + RANK_BAND_BOT_GAP;
            rankBandH[rank] = bandTotalH;

            for (int i = 0; i < lines.length; i++) {
                SkillLine line = lines[i];
                List<Entry> list = ActiveSkillCatalog.getSkillsInLine(line, rank);
                int rows = (list.size() + COL_SUBCOLS - 1) / COL_SUBCOLS;
                float groupY = curY + RANK_BAND_TOP_GAP;
                for (int r = 0; r < rows; r++) {
                    int start = r * COL_SUBCOLS;
                    int end = Math.min(list.size(), start + COL_SUBCOLS);
                    int cnt = end - start;
                    float rowW = cnt * CARD_W + (cnt - 1) * CARD_GAP_X;
                    float rx0 = colCx[i] - rowW * 0.5F;
                    float ry = groupY + r * (CARD_H + CARD_GAP_Y);
                    for (int c = 0; c < cnt; c++) {
                        Entry e = list.get(start + c);
                        if (e != null) {
                            layoutCards.add(new CardRect(e, line, rank, rx0 + c * (CARD_W + CARD_GAP_X), ry, CARD_W, CARD_H));
                            colLastY[i] = Math.max(colLastY[i], ry + CARD_H * 0.5F);
                        }
                    }
                }
            }
            curY += bandTotalH;
        }
        for (int i = 0; i < lines.length; i++) {
            columns.add(new ColumnInfo(lines[i], i, colX[i], COL_W, colCx[i], colLastY[i]));
        }
        this.worldH = curY + 18.0F;
    }

    private float maxPanX() {
        return Math.max(0.0F, this.worldW * this.canvasZoom - viewW());
    }

    private float maxPanY() {
        return Math.max(0.0F, this.worldH * this.canvasZoom - viewH());
    }

    private void clampPan() {
        float mx = maxPanX();
        float my = maxPanY();
        this.panX = mx <= 0.0F ? -(viewW() - this.worldW * this.canvasZoom) * 0.5F : Mth.clamp(this.panX, 0.0F, mx);
        this.panY = my <= 0.0F ? 0.0F : Mth.clamp(this.panY, 0.0F, my);
    }

    private void centerCameraOnBase() {
        this.canvasZoom = 1.0F;
        this.panX = this.baseCenterX * this.canvasZoom - viewW() * 0.5F;
        this.panY = 0.0F;
        clampPan();
    }

    private void centerOnColumn(ColumnInfo col) {
        this.panX = col.cx * this.canvasZoom - viewW() * 0.5F;
        clampPan();
    }

    private static void setupLinear(ResourceLocation tex) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private static void blitSmooth(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        setupLinear(tex);
        g.blit(tex, x, y, w, h, 0, 0, 1, 1, 1, 1);
    }

    private static void blitRegion(GuiGraphics g, ResourceLocation tex, int dx, int dy, int dw, int dh,
                                   float sx, float sy, float sw, float sh, float tw, float th) {
        setupLinear(tex);
        g.blit(tex, dx, dy, dw, dh, sx, sy, (int) sw, (int) sh, (int) tw, (int) th);
    }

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

    /** Vertical 3-slice so ornate scrollbar end-caps & rivets NEVER stretch vertically! */
    private static void draw3SliceV(GuiGraphics g, ResourceLocation tex, int dx, int dy, int dw, int dh,
                                    int sx, int sy, int sw, int sh, int endSrc, int endDst, int tw, int th) {
        setupLinear(tex);
        int midSrc = sh - endSrc * 2;
        int midDst = Math.max(0, dh - endDst * 2);
        g.blit(tex, dx, dy, dw, endDst, sx, sy, sw, endSrc, tw, th);
        if (midDst > 0) {
            g.blit(tex, dx, dy + endDst, dw, midDst, sx, sy + endSrc, sw, midSrc, tw, th);
        }
        g.blit(tex, dx, dy + dh - endDst, dw, endDst, sx, sy + sh - endSrc, sw, endSrc, tw, th);
    }

    private static void draw9Slice(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h,
                                   int texSize, int srcCorner, int dstCorner) {
        setupLinear(tex);
        int sm = texSize - srcCorner * 2;
        int dm = Math.max(0, w - dstCorner * 2);
        int dh = Math.max(0, h - dstCorner * 2);
        g.blit(tex, x, y, dstCorner, dstCorner, 0, 0, srcCorner, srcCorner, texSize, texSize);
        g.blit(tex, x + w - dstCorner, y, dstCorner, dstCorner, texSize - srcCorner, 0, srcCorner, srcCorner, texSize, texSize);
        g.blit(tex, x, y + h - dstCorner, dstCorner, dstCorner, 0, texSize - srcCorner, srcCorner, srcCorner, texSize, texSize);
        g.blit(tex, x + w - dstCorner, y + h - dstCorner, dstCorner, dstCorner, texSize - srcCorner, texSize - srcCorner, srcCorner, srcCorner, texSize, texSize);
        if (dm > 0) {
            g.blit(tex, x + dstCorner, y, dm, dstCorner, srcCorner, 0, sm, srcCorner, texSize, texSize);
            g.blit(tex, x + dstCorner, y + h - dstCorner, dm, dstCorner, srcCorner, texSize - srcCorner, sm, srcCorner, texSize, texSize);
        }
        if (dh > 0) {
            g.blit(tex, x, y + dstCorner, dstCorner, dh, 0, srcCorner, srcCorner, sm, texSize, texSize);
            g.blit(tex, x + w - dstCorner, y + dstCorner, dstCorner, dh, texSize - srcCorner, srcCorner, srcCorner, sm, texSize, texSize);
        }
    }

    /** Seamless mirror-tiled oak plank matching header_bar.png plaques with 1:1 aspect ratio. */
    private void drawSeamlessHeaderWood(GuiGraphics g, int x, int y, int w, int h) {
        int tileW = Math.max(16, Math.round(h * (420.0F / 126.0F)));
        for (int tx = x; tx < x + w; tx += tileW) {
            int dw = Math.min(tileW, x + w - tx);
            float uRatio = dw / (float) tileW;
            blitRegion(g, TEX_HEADER_WOOD, tx, y, dw, h, 0, 0, Math.max(1, Math.round(420 * uRatio)), 126, 420, 126);
        }
    }

    /** Seamless 4-way symmetric tiled floor background moving smoothly with panX/panY. */
    private void drawTiledCanvas(GuiGraphics g, int x, int y, int w, int h, float offX, float offY) {
        int ts = 64;
        int startOffX = ((int) Math.floor(offX)) % ts;
        int startOffY = ((int) Math.floor(offY)) % ts;
        if (startOffX < 0) startOffX += ts;
        if (startOffY < 0) startOffY += ts;
        for (int ty = y - startOffY; ty < y + h; ty += ts) {
            for (int tx = x - startOffX; tx < x + w; tx += ts) {
                int dx0 = Math.max(x, tx);
                int dy0 = Math.max(y, ty);
                int dx1 = Math.min(x + w, tx + ts);
                int dy1 = Math.min(y + h, ty + ts);
                int dw = dx1 - dx0;
                int dh = dy1 - dy0;
                if (dw > 0 && dh > 0) {
                    setupLinear(TEX_TILE);
                    g.blit(TEX_TILE, dx0, dy0, dw, dh, dx0 - tx, dy0 - ty, dw, dh, ts, ts);
                }
            }
        }
        g.fill(x, y, x + w, y + h, 0x44080604);
    }

    private static void drawConnectorV(GuiGraphics g, int cx, int y0, int y1, boolean active) {
        if (y1 <= y0) return;
        blitSmooth(g, active ? TEX_CONN_ON : TEX_CONN_OFF, cx - PIPE_W / 2, y0, PIPE_W, y1 - y0);
    }

    private static void drawConnectorH(GuiGraphics g, int x0, int x1, int cy, boolean active) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        if (x1 <= x0) return;
        blitSmooth(g, active ? TEX_CONN_ON_H : TEX_CONN_OFF_H, x0, cy - PIPE_W / 2, x1 - x0, PIPE_W);
    }

    private static void drawJointNode(GuiGraphics g, int cx, int cy, boolean active) {
        g.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xEE140E0A);
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, active ? 0xFFD9AE58 : 0xFF5C4B3B);
        g.fill(cx - 1, cy - 1, cx + 1, cy + 1, active ? 0xFFFFEAAC : 0xFF7B6753);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xA8000000);
        computeTransform();
        clampPan();

        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(ox, oy, 0.0F);
        pose.scale(uiScale, uiScale, 1.0F);

        // Single dark-oak backing plate behind the entire window
        g.fill(3, 3, this.vw - 3, VH - 3, 0xF5120E0B);

        // 1. Header Bar — flush inside outer frame with ONE clean brass bottom divider (NO nested frame!)
        int hdrWoodY = 4;
        int hdrWoodH = HEADER_H - 6; // 23px
        drawSeamlessHeaderWood(g, 4, hdrWoodY, this.vw - 8, hdrWoodH);
        drawBrassSeamH(g, 4, this.vw - 4, HEADER_H - 2);
        // Left title plaque (exact 1:1 height & proportional curls)
        draw3SliceH(g, TEX_HEADER, 10, hdrWoodY, 114, hdrWoodH, 50, 34, 355, 126, 95, 17, 960, 195);
        pose.pushPose();
        pose.translate(67, hdrWoodY + 8.0F, 0.0F);
        pose.scale(0.82F, 0.82F, 1.0F);
        g.drawCenteredString(this.font, "SKILL RESEARCH", 0, 0, 0xFFFFE7B0);
        pose.popPose();
        // Right PTS plaque
        int pts = PlayerActiveSkillData.getClientPoints();
        draw3SliceH(g, TEX_HEADER, this.vw - 103, hdrWoodY, 76, hdrWoodH, 672, 34, 218, 126, 48, 9, 960, 195);
        pose.pushPose();
        pose.translate(this.vw - 65, hdrWoodY + 8.0F, 0.0F);
        pose.scale(0.82F, 0.82F, 1.0F);
        g.drawCenteredString(this.font, "PTS: " + pts, 0, 0, pts > 0 ? 0xFFFFD166 : 0xFFBEB098);
        pose.popPose();
        // Far-right EXACT square X close button (17x17)
        boolean hoverClose = vmx >= this.vw - 24 && vmx <= this.vw - 7 && vmy >= 7 && vmy <= 24;
        blitRegion(g, TEX_HEADER, this.vw - 24, 7, 17, 17, 901, 0, 57, 56, 960, 195);
        if (hoverClose) g.fill(this.vw - 23, 8, this.vw - 8, 23, 0x33FFD166);

        // 2. Canvas Container interior (flush to single outer frame & right column seam!)
        int railX = LEFT_X + 1;
        int vx = viewX();
        int vy = viewY();
        int vwIn = viewW();
        int vhIn = viewH();
        g.fill(LEFT_X, CANVAS_Y, LEFT_X + this.leftW, CANVAS_Y + CANVAS_H, 0xFF0E0B08);

        // 2a. Tree Viewport Scissor
        int scX0 = (int) Math.floor(ox + vx * uiScale);
        int scY0 = (int) Math.floor(oy + vy * uiScale);
        int scX1 = (int) Math.ceil(ox + (vx + vwIn) * uiScale);
        int scY1 = (int) Math.ceil(oy + (vy + vhIn) * uiScale);
        g.enableScissor(scX0, scY0, scX1, scY1);

        drawTiledCanvas(g, vx, vy, vwIn, vhIn, this.panX, this.panY);

        pose.pushPose();
        pose.translate(vx - this.panX, vy - this.panY, 0.0F);
        pose.scale(this.canvasZoom, this.canvasZoom, 1.0F);
        renderTreeWorld(g);
        pose.popPose();

        g.disableScissor();

        // 2b. Dedicated Left Rank Rail
        int rScX0 = (int) Math.floor(ox + railX * uiScale);
        int rScY0 = (int) Math.floor(oy + vy * uiScale);
        int rScX1 = (int) Math.ceil(ox + (railX + RANK_RAIL_W + 2) * uiScale);
        int rScY1 = (int) Math.ceil(oy + (vy + vhIn) * uiScale);
        g.enableScissor(rScX0, rScY0, rScX1, rScY1);
        renderRankRail(g, railX, vy, vhIn);
        g.disableScissor();

        // Clean 2px divider between Rank Rail & Canvas
        drawBrassSeamV(g, railX + RANK_RAIL_W, vy, vy + vhIn);

        // 2c. Identical 3-SLICED Vertical & Horizontal Scrollbars
        int vSbX = vx + vwIn + 2;
        int vSbY = vy + 2;
        int vSbH = vhIn - 4;
        draw3SliceV(g, TEX_SCROLL_TRACK, vSbX, vSbY, SCROLL_THICK, vSbH, 0, 0, 33, 256, 36, 8, 33, 256);
        float maxPY = maxPanY();
        if (maxPY > 1.0F) {
            int thumbW = 9;
            int thumbH = 18;
            int thumbY = vSbY + 8 + Math.round((vSbH - thumbH - 16) * Mth.clamp(this.panY / maxPY, 0.0F, 1.0F));
            blitSmooth(g, TEX_SCROLL_THUMB, vSbX - 1, thumbY, thumbW, thumbH);
        }

        int hSbX = vx + 2;
        int hSbY = vy + vhIn + 2;
        int hSbW = vwIn - 4;
        draw3SliceH(g, TEX_SCROLL_TRACK_H, hSbX, hSbY, hSbW, SCROLL_THICK, 0, 0, 256, 33, 36, 8, 256, 33);
        float maxPX = maxPanX();
        if (maxPX > 1.0F) {
            int thumbW = 18;
            int thumbH = 9;
            int thumbX = hSbX + 8 + Math.round((hSbW - thumbW - 16) * Mth.clamp(this.panX / maxPX, 0.0F, 1.0F));
            blitSmooth(g, TEX_SCROLL_THUMB_H, thumbX, hSbY - 1, thumbW, thumbH);
        }

        // Subtle dark corner joint
        g.fill(railX, vy + vhIn, railX + RANK_RAIL_W + 2, CANVAS_Y + CANVAS_H, 0xFF14100C);
        g.fill(vSbX, hSbY, vSbX + SCROLL_THICK, hSbY + SCROLL_THICK, 0xFF2B2219);
        g.fill(vSbX + 2, hSbY + 2, vSbX + SCROLL_THICK - 2, hSbY + SCROLL_THICK - 2, 0xFF8C6B32);

        // Clean horizontal brass seam between Canvas and Bottom Hotbar Tray
        drawBrassSeamH(g, LEFT_X, LEFT_X + this.leftW, CANVAS_Y + CANVAS_H);
        // Dark matte stone slate behind Hotbar Dock (less wood — lets oak dock pop!)
        int trayY = CANVAS_Y + CANVAS_H + 2;
        g.fill(LEFT_X, trayY, LEFT_X + this.leftW, VH - 4, 0xFF12100E);
        g.fill(LEFT_X, trayY, LEFT_X + this.leftW, trayY + 2, 0x44000000);

        // Clean vertical brass seam dividing Canvas+Dock from Right Inspector Sidebar
        drawBrassSeamV(g, LEFT_X + this.leftW, HEADER_H, VH - 4);

        // 3. Bottom 5-slot Hotkey Dock (exact native 512x141 aspect!)
        blitSmooth(g, TEX_DOCK, this.dockX, DOCK_Y, DOCK_W, DOCK_H);
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int slotX = this.dockX + DOCK_SLOT_CENTERS[i] - DOCK_SLOT_SIZE / 2;
            String eqId = PlayerActiveSkillData.getClientSlotSkill(i);
            Entry eq = ActiveSkillCatalog.get(eqId);
            boolean hoverSlot = vmx >= slotX && vmx <= slotX + DOCK_SLOT_SIZE && vmy >= DOCK_SLOT_Y && vmy <= DOCK_SLOT_Y + DOCK_SLOT_SIZE;
            if (equipMode || hoverSlot) {
                blitSmooth(g, TEX_SLOT_HL, slotX - 3, DOCK_SLOT_Y - 3, DOCK_SLOT_SIZE + 6, DOCK_SLOT_SIZE + 6);
            }
            if (eq != null) {
                blitSmooth(g, eq.icon(), slotX + 1, DOCK_SLOT_Y + 1, DOCK_SLOT_SIZE - 2, DOCK_SLOT_SIZE - 2);
            }
            g.fill(slotX + 1, DOCK_SLOT_Y + 1, slotX + 8, DOCK_SLOT_Y + 8, 0xCC120D09);
            pose.pushPose();
            pose.translate(slotX + 4.5F, DOCK_SLOT_Y + 2.0F, 0.0F);
            pose.scale(0.54F, 0.54F, 1.0F);
            g.drawCenteredString(this.font, ActiveSkillCatalog.SLOT_KEYS[i], 0, 0, 0xFFFFE59E);
            pose.popPose();
        }

        // Left compact hint beside dock
        int leftGap = this.dockX - LEFT_X;
        if (leftGap >= 64) {
            pose.pushPose();
            pose.translate(LEFT_X + leftGap * 0.5F, DOCK_Y + 13, 0.0F);
            pose.scale(0.56F, 0.56F, 1.0F);
            g.drawCenteredString(this.font, "HOTBAR  •  R-CLK: CLR", 0, 0, 0xFFBFB094);
            g.drawCenteredString(this.font, "L-DRAG: PAN  •  WHEEL: SCROLL", 0, 12, 0xFF8C806E);
            pose.popPose();
        }

        // 4. Right Column: Inspector Sidebar + flush View Controls underneath (NO extra 9-slice!)
        renderInspector(g, vmx, vmy);
        renderViewControlBox(g, vmx, vmy);

        // ONE crisp outer bronze 9-slice border wrapping the entire window cleanly!
        draw9Slice(g, TEX_FRAME, 0, 0, this.vw, VH, 256, 48, 10);

        pose.popPose();
        super.render(g, mouseX, mouseY, partialTick);

        // 5. League-of-Legends style rich floating tooltip on Card/Dock hover or [Shift]
        Entry tipEntry = findHoveredSkill(vmx, vmy);
        if (tipEntry == null && Screen.hasShiftDown()) {
            tipEntry = ActiveSkillCatalog.get(this.selectedSkillId);
        }
        if (tipEntry != null && !panningCanvas && !draggingVScroll && !draggingHScroll) {
            renderLolSkillTooltip(g, tipEntry, mouseX, mouseY);
        }
    }

    private static void drawBrassSeamH(GuiGraphics g, int x0, int x1, int y) {
        g.fill(x0, y, x1, y + 1, 0xFF6B532C);
        g.fill(x0, y + 1, x1, y + 2, 0xFF1A130D);
    }

    private static void drawBrassSeamV(GuiGraphics g, int x, int y0, int y1) {
        g.fill(x, y0, x + 1, y1, 0xFF6B532C);
        g.fill(x + 1, y0, x + 2, y1, 0xFF1A130D);
    }

    private void renderViewControlBox(GuiGraphics g, double vmx, double vmy) {
        int bx = this.inspX;
        int by = INSP_Y + INSP_H + 3;
        int bw = INSP_W;
        int bh = (VH - 4) - by;
        // Dark matte slate footer matching left hotbar tray
        drawBrassSeamH(g, bx, bx + bw, by - 2);
        g.fill(bx, by, bx + bw, by + bh, 0xFF12100E);
        g.fill(bx, by, bx + bw, by + 2, 0x44000000);

        var pose = g.pose();

        // Quick-Jump Class Buttons (2 columns x 3 rows) filling upper footer purposefully!
        pose.pushPose();
        pose.translate(bx + bw * 0.5F, by + 7, 0.0F);
        pose.scale(0.58F, 0.58F, 1.0F);
        g.drawCenteredString(this.font, "JUMP TO CLASS", 0, 0, 0xFFBFB094);
        pose.popPose();

        int jGap = 5;
        int jW = (bw - 20 - jGap) / 2;
        int jH = 16;
        int jX0 = bx + 10;
        int jY0 = by + 16;
        for (int i = 0; i < columns.size(); i++) {
            ColumnInfo col = columns.get(i);
            int colIdx = i % 2;
            int rowIdx = i / 2;
            int jx = jX0 + colIdx * (jW + jGap);
            int jy = jY0 + rowIdx * (jH + 4);
            boolean hoverJ = vmx >= jx && vmx <= jx + jW && vmy >= jy && vmy <= jy + jH;
            int linePts = PlayerActiveSkillData.getClientLinePoints(col.line);
            g.fill(jx, jy, jx + jW, jy + jH, hoverJ ? 0xFF282018 : (linePts > 0 ? 0xFF1D1813 : 0xFF161310));
            g.renderOutline(jx, jy, jW, jH, hoverJ ? 0xFFFFD87A : (linePts > 0 ? 0xFF7B6135 : 0xFF3E3327));
            pose.pushPose();
            pose.translate(jx + jW * 0.5F, jy + 5.5F, 0.0F);
            pose.scale(0.58F, 0.58F, 1.0F);
            String label = col.line.getDisplayName().toUpperCase() + (linePts > 0 ? " " + linePts : "");
            g.drawCenteredString(this.font, label, 0, 0, col.line.getColor());
            pose.popPose();
        }

        // View Controls (CENTER & - / % / +) in lower footer aligned cleanly with Hotkey Dock
        int btnY = by + bh - 40;
        int btnH = 18;
        int cX = bx + 10;
        int cW = 78;
        boolean hCenter = vmx >= cX && vmx <= cX + cW && vmy >= btnY && vmy <= btnY + btnH;
        blitSmooth(g, TEX_BTN_EQUIP, cX, btnY, cW, btnH);
        if (hCenter) g.fill(cX + 2, btnY + 2, cX + cW - 2, btnY + btnH - 2, 0x22FFD87A);
        pose.pushPose();
        pose.translate(cX + cW * 0.5F, btnY + 6.2F, 0.0F);
        pose.scale(0.62F, 0.62F, 1.0F);
        g.drawCenteredString(this.font, "CENTER", 0, 0, 0xFFFFE59E);
        pose.popPose();

        int zBtnW = 20;
        int zMinusX = bx + 98;
        int zPlusX = bx + bw - 10 - zBtnW;
        boolean hMinus = vmx >= zMinusX && vmx <= zMinusX + zBtnW && vmy >= btnY && vmy <= btnY + btnH;
        boolean hPlus = vmx >= zPlusX && vmx <= zPlusX + zBtnW && vmy >= btnY && vmy <= btnY + btnH;
        blitSmooth(g, TEX_BTN_EQUIP, zMinusX, btnY, zBtnW, btnH);
        if (hMinus) g.fill(zMinusX + 2, btnY + 2, zMinusX + zBtnW - 2, btnY + btnH - 2, 0x22FFD87A);
        g.drawCenteredString(this.font, "-", zMinusX + zBtnW / 2, btnY + 5, 0xFFFFE59E);

        blitSmooth(g, TEX_BTN_EQUIP, zPlusX, btnY, zBtnW, btnH);
        if (hPlus) g.fill(zPlusX + 2, btnY + 2, zPlusX + zBtnW - 2, btnY + btnH - 2, 0x22FFD87A);
        g.drawCenteredString(this.font, "+", zPlusX + zBtnW / 2, btnY + 5, 0xFFFFE59E);

        pose.pushPose();
        pose.translate((zMinusX + zBtnW + zPlusX) * 0.5F, btnY + 6.2F, 0.0F);
        pose.scale(0.60F, 0.60F, 1.0F);
        g.drawCenteredString(this.font, Math.round(this.canvasZoom * 100.0F) + "%", 0, 0, 0xFFD9C59E);
        pose.popPose();

        pose.pushPose();
        pose.translate(bx + bw * 0.5F, by + bh - 13, 0.0F);
        pose.scale(0.56F, 0.56F, 1.0F);
        g.drawCenteredString(this.font, "WHEEL: SCROLL  •  CTRL+WHEEL: ZOOM", 0, 0, 0xFF8F8370);
        pose.popPose();
    }

    private void renderTreeWorld(GuiGraphics g) {
        var pose = g.pose();

        // Subtle etched column separator hairlines (ZERO grey rectangular stripes!)
        for (int i = 0; i < columns.size() - 1; i++) {
            int sepX = Math.round(columns.get(i).x + COL_W + LINE_GAP_X * 0.5F);
            g.fill(sepX, COL_HEADER_Y - 4, sepX + 1, Math.round(this.worldH - 14), 0x28A8854C);
        }

        // Shared BASE label above Step & Roll
        pose.pushPose();
        pose.translate(this.baseCenterX, BASE_TOP_Y - 12, 0.0F);
        pose.scale(0.74F, 0.74F, 1.0F);
        g.drawCenteredString(this.font, "BASE (SHARED)", 0, 0, 0xFFE6CF9A);
        pose.popPose();

        // Unified 4px metallic connector trunk from Step/Roll -> all 6 class banners
        boolean baseOpen = PlayerActiveSkillData.isClientUnlocked("step") || PlayerActiveSkillData.isClientUnlocked("roll");
        float firstCx = columns.get(0).cx;
        float lastCx = columns.get(columns.size() - 1).cx;
        int trunkY = BASE_TRUNK_Y;

        // Horizontal bar between Step & Roll cards
        drawConnectorH(g, Math.round(this.baseCenterX) - 10, Math.round(this.baseCenterX) + 10, BASE_TOP_Y + CARD_H / 2, baseOpen);
        // Vertical stem down from Step/Roll midpoint to trunk bus
        drawConnectorV(g, Math.round(this.baseCenterX), BASE_TOP_Y + CARD_H / 2, trunkY, baseOpen);
        // Horizontal trunk spanning all 6 class columns (EXACT same 4px pipe!)
        drawConnectorH(g, Math.round(firstCx), Math.round(lastCx), trunkY, baseOpen);
        drawJointNode(g, Math.round(this.baseCenterX), trunkY, baseOpen);

        // Per-class vertical drops + continuous clean column spine BEHIND cards & dividers
        for (ColumnInfo col : columns) {
            int cx = Math.round(col.cx);
            drawConnectorV(g, cx, trunkY, COL_HEADER_Y - 4, baseOpen);
            drawJointNode(g, cx, trunkY, baseOpen);
            blitSmooth(g, TEX_CONN_ARROW, cx - 5, COL_HEADER_Y - 9, 10, 9);

            // Continuous vertical backbone from Banner down to bottom-most card center (ZERO floating stubs!)
            int spineStart = COL_HEADER_Y + COL_HEADER_H;
            for (int rank = 1; rank <= 4; rank++) {
                boolean open = PlayerActiveSkillData.isClientRankUnlocked(col.line, rank);
                int segTop = rank == 1 ? spineStart : Math.round(rankBandY[rank]);
                int segBot = rank < 4 ? Math.round(rankBandY[rank + 1]) : Math.round(col.bottomSpineY);
                if (segBot > segTop) {
                    drawConnectorV(g, cx, segTop, segBot, open);
                }
            }
        }

        // Horizontal 4px branch bars linking paired side-by-side cards cleanly to their column spine!
        for (CardRect cr : layoutCards) {
            if (cr.rank == 0) continue;
            int colIdx = cr.line.ordinal() - 1;
            if (colIdx < 0 || colIdx >= columns.size()) continue;
            ColumnInfo col = columns.get(colIdx);
            boolean open = PlayerActiveSkillData.isClientRankUnlocked(cr.line, cr.rank);
            int cardMidY = Math.round(cr.y + cr.h * 0.5F);
            int cardMidX = Math.round(cr.x + cr.w * 0.5F);
            if (Math.abs(cardMidX - col.cx) > 6.0F) {
                drawConnectorH(g, Math.round(col.cx), cardMidX, cardMidY, open);
            }
        }

        // Rank I..IV horizontal brass dividers + clean gate badges (NO sticking-out stubs!)
        int divX = Math.round(columns.get(0).x - 8);
        int divW = Math.round((columns.get(columns.size() - 1).x + COL_W + 8) - divX);
        for (int rank = 1; rank <= 4; rank++) {
            float ry = rankBandY[rank];
            int req = ActiveSkillCatalog.RANK_POINT_REQ[rank];
            draw3SliceH(g, TEX_DIVIDER, divX, Math.round(ry) - 2, divW, 6, 0, 0, 512, 24, 24, 6, 512, 24);
            if (rank > 1) {
                for (ColumnInfo col : columns) {
                    int prevPts = PlayerActiveSkillData.getClientLinePointsBelowRank(col.line, rank);
                    boolean open = PlayerActiveSkillData.isClientRankUnlocked(col.line, rank);
                    String badge = prevPts + "/" + req;
                    int bw = Math.max(24, Math.round(this.font.width(badge) * 0.58F) + 8);
                    int bx = Math.round(col.cx) - bw / 2;
                    int by = Math.round(ry) - 4;
                    g.fill(bx, by, bx + bw, by + 10, 0xF015100C);
                    g.renderOutline(bx, by, bw, 10, open ? 0xFF6B8E58 : 0xFF7D3F39);
                    pose.pushPose();
                    pose.translate(col.cx, by + 2.5F, 0.0F);
                    pose.scale(0.56F, 0.56F, 1.0F);
                    g.drawCenteredString(this.font, badge, 0, 0, open ? 0xFF9BE6A8 : 0xFFE08074);
                    pose.popPose();
                }
            }
        }

        // Class Column Header Banners (3-sliced so pointed ends stay crisp at any width!)
        for (ColumnInfo col : columns) {
            int linePts = PlayerActiveSkillData.getClientLinePoints(col.line);
            boolean activeLine = linePts > 0;
            if (activeLine) {
                draw3SliceH(g, TEX_TAB_ON, Math.round(col.cx) - 54, COL_HEADER_Y, 108, COL_HEADER_H, 0, 0, 280, 70, 36, 9, 280, 70);
            } else {
                draw3SliceH(g, TEX_TAB_OFF, Math.round(col.cx) - 54, COL_HEADER_Y, 108, COL_HEADER_H, 0, 0, 280, 61, 36, 10, 280, 61);
            }
            pose.pushPose();
            pose.translate(col.cx - 9, COL_HEADER_Y + 5.5F, 0.0F);
            pose.scale(0.76F, 0.76F, 1.0F);
            g.drawCenteredString(this.font, col.line.getDisplayName().toUpperCase(), 0, 0, col.line.getColor());
            pose.popPose();
            pose.pushPose();
            pose.translate(col.cx + 38, COL_HEADER_Y + 6.5F, 0.0F);
            pose.scale(0.56F, 0.56F, 1.0F);
            g.drawCenteredString(this.font, linePts + "pt", 0, 0, activeLine ? 0xFFFFE59E : 0xFF9E9484);
            pose.popPose();
        }

        // Skill Cards (drawn cleanly ON TOP of all connectors!)
        for (CardRect cr : layoutCards) {
            Entry e = cr.entry;
            int lvl = PlayerActiveSkillData.getClientSkillLevel(e.id());
            boolean rankOpen = cr.rank == 0 || PlayerActiveSkillData.isClientRankUnlocked(cr.line, cr.rank);
            boolean maxed = lvl >= ActiveSkillCatalog.MAX_SKILL_LEVEL;
            boolean avail = rankOpen && lvl == 0 && PlayerActiveSkillData.getClientPoints() >= 1;
            ResourceLocation cardTex = maxed ? TEX_CARD_MAXED : (lvl > 0 ? TEX_CARD_UNLOCKED : (avail ? TEX_CARD_AVAIL : TEX_CARD_LOCKED));

            int rx = Math.round(cr.x);
            int ry = Math.round(cr.y);
            blitSmooth(g, cardTex, rx, ry, (int) cr.w, (int) cr.h);

            if (e.id().equals(this.selectedSkillId)) {
                g.renderOutline(rx - 1, ry - 1, (int) cr.w + 2, (int) cr.h + 2, 0xFFFFE082);
            }

            if (!rankOpen) RenderSystem.setShaderColor(0.50F, 0.50F, 0.56F, 0.85F);
            blitSmooth(g, e.icon(), rx + 4, ry + 4, 22, 22);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (!rankOpen && lvl == 0) {
                blitSmooth(g, TEX_LOCK, rx + 17, ry + 15, 9, 11);
            }

            String shortName = trimName(e.displayName(), (int) cr.w - 32);
            int nameColor = maxed ? 0xFFB8FFD0 : (lvl > 0 ? 0xFFFFE9B0 : (avail ? 0xFFEAE2D2 : 0xFF8C8D92));
            pose.pushPose();
            pose.translate(rx + 29, ry + 4.5F, 0.0F);
            pose.scale(0.60F, 0.60F, 1.0F);
            g.drawString(this.font, shortName, 0, 0, nameColor, true);
            pose.popPose();

            for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
                blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, rx + 29 + p * 7, ry + 14, 6, 6);
            }

            pose.pushPose();
            pose.translate(rx + 29, ry + 22, 0.0F);
            pose.scale(0.52F, 0.52F, 1.0F);
            g.drawString(this.font, "Lv." + lvl, 0, 0, lvl > 0 ? 0xFFFFD87A : 0xFF88847E, false);
            pose.popPose();

            int eqSlot = PlayerActiveSkillData.findClientEquippedSlot(e.id());
            if (eqSlot >= 0) {
                String k = "[" + ActiveSkillCatalog.SLOT_KEYS[eqSlot] + "]";
                pose.pushPose();
                pose.translate(rx + cr.w - 15, ry + 21.5F, 0.0F);
                pose.scale(0.55F, 0.55F, 1.0F);
                g.drawString(this.font, k, 0, 0, 0xFF9BE6A8, true);
                pose.popPose();
            }
        }
    }

    private void renderRankRail(GuiGraphics g, int railX, int vy, int vhIn) {
        g.fill(railX, vy, railX + RANK_RAIL_W, vy + vhIn, 0xFF14100C);
        var pose = g.pose();
        for (int rank = 1; rank <= 4; rank++) {
            float screenY = vy - this.panY + (rankBandY[rank] + rankBandH[rank] * 0.5F) * this.canvasZoom;
            if (screenY < vy - 20 || screenY > vy + vhIn + 20) continue;
            int shY = Math.round(screenY) - 13;
            blitSmooth(g, TEX_SHIELD, railX + 3, shY, 18, 26);
            if (rank == 4) {
                blitSmooth(g, TEX_CROWN, railX + 6, shY - 5, 11, 9);
            }
            pose.pushPose();
            pose.translate(railX + 12, shY + 9.5F, 0.0F);
            pose.scale(0.72F, 0.72F, 1.0F);
            g.drawCenteredString(this.font, ROMAN[rank], 0, 0, 0xFFFFE7A3);
            pose.popPose();
        }
    }

    private void renderInspector(GuiGraphics g, double vmx, double vmy) {
        // Clean flat matte obsidian sidebar — NO nested wood/slate double frames!
        g.fill(this.inspX, INSP_Y, this.inspX + INSP_W, INSP_Y + INSP_H, 0xFF14110E);
        g.fill(this.inspX, INSP_Y, this.inspX + INSP_W, INSP_Y + 46, 0xFF191511);

        Entry sel = ActiveSkillCatalog.get(this.selectedSkillId);
        if (sel == null) sel = ActiveSkillCatalog.get("step");
        if (sel == null) return;

        int lvl = PlayerActiveSkillData.getClientSkillLevel(sel.id());
        SkillLine line = ActiveSkillCatalog.lineOf(sel.id());
        int rank = ActiveSkillCatalog.rankOf(sel.id());
        boolean rankOpen = PlayerActiveSkillData.isClientRankUnlocked(line, rank);
        int req = ActiveSkillCatalog.RANK_POINT_REQ[Math.min(4, Math.max(1, rank))];
        int linePts = PlayerActiveSkillData.getClientLinePointsBelowRank(line, rank);
        boolean maxed = lvl >= ActiveSkillCatalog.MAX_SKILL_LEVEL;
        boolean canUp = PlayerActiveSkillData.canClientUpgrade(sel.id());

        ActiveSkillTooltipData.SkillSpec spec = ActiveSkillTooltipData.get(sel.id());
        ActiveSkillTooltipData.PlayerStats stats = ActiveSkillTooltipData.PlayerStats.capture();

        final int pad = 10;
        final int contentX = this.inspX + pad;
        final int contentW = INSP_W - pad * 2; // 176px full readable width!
        var pose = g.pose();

        // Compact LoL-style Header: 32x32 icon left + Name / Class / Pips right
        int iconX = contentX;
        int iconY = INSP_Y + 7;
        g.fill(iconX - 1, iconY - 1, iconX + 33, iconY + 33, 0xFF0C0A08);
        g.renderOutline(iconX - 1, iconY - 1, 34, 34, 0xFF7D6335);
        blitSmooth(g, sel.icon(), iconX, iconY, 32, 32);

        int titleX = iconX + 39;
        int titleMaxW = contentW - 39;
        pose.pushPose();
        pose.translate(titleX, INSP_Y + 8, 0.0F);
        pose.scale(0.86F, 0.86F, 1.0F);
        g.drawString(this.font, trimNameScaled(sel.displayName(), titleMaxW, 0.86F), 0, 0, 0xFFFFE7A3, true);
        pose.popPose();

        pose.pushPose();
        pose.translate(titleX, INSP_Y + 20, 0.0F);
        pose.scale(0.64F, 0.64F, 1.0F);
        g.drawString(this.font, line.getDisplayName().toUpperCase() + " • RANK " + ROMAN[rank] + " • Lv." + lvl + "/5", 0, 0, line.getColor(), false);
        pose.popPose();

        for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
            blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, titleX + p * 10, INSP_Y + 30, 8, 8);
        }

        // Subtle header divider
        g.fill(this.inspX, INSP_Y + 46, this.inspX + INSP_W, INSP_Y + 47, 0xFF3A2F20);

        // Clean Type Tag Chip (subtle fill, NO noisy bright border) + Delivery Type
        int y = INSP_Y + 52;
        String kindLabel = spec.kind().label;
        int kindW = Math.round(this.font.width(kindLabel) * 0.60F) + 8;
        g.fill(contentX, y, contentX + kindW, y + 10, spec.kind().bg);
        pose.pushPose();
        pose.translate(contentX + kindW * 0.5F, y + 2.4F, 0.0F);
        pose.scale(0.60F, 0.60F, 1.0F);
        g.drawCenteredString(this.font, kindLabel, 0, 0, spec.kind().color);
        pose.popPose();

        pose.pushPose();
        pose.translate(contentX + kindW + 6, y + 2.4F, 0.0F);
        pose.scale(0.62F, 0.62F, 1.0F);
        g.drawString(this.font, trimNameScaled(spec.delivery(), contentW - kindW - 6, 0.62F), 0, 0, 0xFFEFE6D5, false);
        pose.popPose();

        // Compact Stat Strip: Cooldown • Cost + Range/Lock
        double passiveCdr = PlayerSkillTreeData.getClientCooldownReduction();
        int curLvlEff = Math.max(1, lvl);
        int nextLvlEff = Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, curLvlEff + (lvl == 0 ? 0 : 1));
        float curCd = sel.cooldownTicks(passiveCdr, curLvlEff) / 20.0F;
        float nxtCd = sel.cooldownTicks(passiveCdr, nextLvlEff) / 20.0F;

        y += 15;
        pose.pushPose();
        pose.translate(contentX, y, 0.0F);
        pose.scale(0.65F, 0.65F, 1.0F);
        String cdStr = (!maxed && lvl > 0) ? String.format("CD %.1fs -> %.1fs", curCd, nxtCd) : String.format("CD %.1fs", curCd);
        String costStr = ActiveSkillTooltipData.formatCostShort(sel.manaCost(), spec.hpCostPct(), sel.maxCharges());
        g.drawString(this.font, cdStr, 0, 0, 0xFF7CC7FF, false);
        int cdPx = this.font.width(cdStr);
        g.drawString(this.font, "  •  ", cdPx, 0, 0xFF5D564C, false);
        g.drawString(this.font, costStr, cdPx + this.font.width("  •  "), 0, ActiveSkillTooltipData.costColor(spec.hpCostPct()), false);

        if (!rankOpen) {
            String priorRange = rank == 2 ? "Rank I" : ("Rank I-" + ROMAN[rank - 1]);
            g.drawString(this.font, "Locked: " + linePts + "/" + req + " pt in " + line.getDisplayName() + " (" + priorRange + ")", 0, 11, 0xFFFF8A80, false);
        } else {
            String rangeLine = spec.rangeText() + (spec.aimable() ? "  •  Hold to Aim" : "");
            g.drawString(this.font, rangeLine, 0, 11, 0xFFCDBB96, false);
        }
        pose.popPose();

        // Thin divider strictly inside padding
        y += 19;
        g.fill(contentX, y, contentX + contentW, y + 1, 0xFF3A2F20);
        y += 5;

        // Spacious, crisp color-coded LoL description (0.68F scale across full 176px width!)
        final float bodyScale = 0.68F;
        final int bodyWrapW = Math.round(contentW / bodyScale);
        Component richBody = ActiveSkillTooltipData.formatBody(spec.bodyTemplate(), stats, sel.damageMult(curLvlEff), Screen.hasShiftDown());
        List<FormattedCharSequence> lines = this.font.split(richBody, bodyWrapW);

        int maxBodyBottom = INSP_Y + 204;
        int lineStep = 8; // 11 * 0.68 = 7.48px -> 8px crisp rhythm
        int drawnY = y;
        pose.pushPose();
        pose.translate(contentX, y, 0.0F);
        pose.scale(bodyScale, bodyScale, 1.0F);
        for (int i = 0; i < lines.size(); i++) {
            if (drawnY + lineStep > maxBodyBottom) break;
            g.drawString(this.font, lines.get(i), 0, Math.round((drawnY - y) / bodyScale), ActiveSkillTooltipData.COL_BODY, false);
            drawnY += lineStep;
        }
        pose.popPose();

        // Italic Mechanics Note right below body when room permits
        if (!spec.mechanicsNote().isEmpty() && drawnY + 12 <= maxBodyBottom) {
            int noteStart = drawnY + 4;
            List<FormattedCharSequence> noteLines = this.font.split(ActiveSkillTooltipData.italicNote(spec.mechanicsNote()), Math.round(contentW / 0.62F));
            pose.pushPose();
            pose.translate(contentX, noteStart, 0.0F);
            pose.scale(0.62F, 0.62F, 1.0F);
            for (int i = 0; i < noteLines.size(); i++) {
                if (noteStart + (i + 1) * 7 > maxBodyBottom) break;
                g.drawString(this.font, noteLines.get(i), 0, i * 11, 0xFF9C9488, false);
            }
            pose.popPose();
        }

        // LoL Level Progression Bracket Footer directly inside Inspector!
        int scaleDivY = INSP_Y + 208;
        g.fill(contentX, scaleDivY, contentX + contentW, scaleDivY + 1, 0xFF332A1E);

        String[] pwrVals = new String[ActiveSkillCatalog.MAX_SKILL_LEVEL];
        String[] cdVals = new String[ActiveSkillCatalog.MAX_SKILL_LEVEL];
        for (int i = 0; i < ActiveSkillCatalog.MAX_SKILL_LEVEL; i++) {
            pwrVals[i] = Math.round(sel.damageMult(i + 1) * 100.0D) + "%";
            cdVals[i] = String.format("%.1fs", sel.cooldownTicks(passiveCdr, i + 1) / 20.0F);
        }
        pose.pushPose();
        pose.translate(contentX, scaleDivY + 5, 0.0F);
        pose.scale(0.60F, 0.60F, 1.0F);
        g.drawString(this.font, ActiveSkillTooltipData.buildLevelBracketLine("Power:", curLvlEff, pwrVals), 0, 0, 0xFFDAD2C2, false);
        g.drawString(this.font, ActiveSkillTooltipData.buildLevelBracketLine("CD:", curLvlEff, cdVals), 0, 11, 0xFFDAD2C2, false);
        g.drawString(this.font, Screen.hasShiftDown() ? "Showing formulas [Shift]" : "Hold [Shift] or Hover Card for formulas", 0, 23, Screen.hasShiftDown() ? 0xFFFFE59E : 0xFF7B7366, false);
        pose.popPose();

        // Bottom 2 clean symmetric buttons (84x20 each)
        int b1x = contentX;
        int b2x = contentX + INSP_BTN_W + 8;
        int by = INSP_BTN_Y;

        boolean h1 = vmx >= b1x && vmx <= b1x + INSP_BTN_W && vmy >= by && vmy <= by + INSP_BTN_H;
        blitSmooth(g, canUp ? TEX_BTN_UPGRADE : TEX_BTN_DISABLED, b1x, by, INSP_BTN_W, INSP_BTN_H);
        if (h1 && canUp) g.fill(b1x + 2, by + 2, b1x + INSP_BTN_W - 2, by + INSP_BTN_H - 2, 0x22FFFFFF);
        String upLabel = maxed ? "MAXED" : (!rankOpen ? "LOCKED" : (lvl == 0 ? "UNLOCK" : "UPGRADE"));
        pose.pushPose();
        pose.translate(b1x + INSP_BTN_W * 0.5F, by + 6.8F, 0.0F);
        pose.scale(0.66F, 0.66F, 1.0F);
        g.drawCenteredString(this.font, upLabel, 0, 0, canUp ? 0xFFFFF4D6 : 0xFF9A958E);
        pose.popPose();

        boolean canEquip = lvl > 0;
        boolean h2 = vmx >= b2x && vmx <= b2x + INSP_BTN_W && vmy >= by && vmy <= by + INSP_BTN_H;
        blitSmooth(g, canEquip ? (equipMode ? TEX_BTN_UPGRADE : TEX_BTN_EQUIP) : TEX_BTN_DISABLED, b2x, by, INSP_BTN_W, INSP_BTN_H);
        if (h2 && canEquip) g.fill(b2x + 2, by + 2, b2x + INSP_BTN_W - 2, by + INSP_BTN_H - 2, 0x22FFFFFF);
        pose.pushPose();
        pose.translate(b2x + INSP_BTN_W * 0.5F, by + 6.8F, 0.0F);
        pose.scale(0.66F, 0.66F, 1.0F);
        g.drawCenteredString(this.font, equipMode ? "PICK KEY" : "EQUIP", 0, 0, canEquip ? 0xFFFFEED0 : 0xFF9A958E);
        pose.popPose();
    }

    private String trimNameScaled(String name, int maxPx, float scale) {
        if (this.font.width(name) * scale <= maxPx) return name;
        String s = name;
        while (s.length() > 3 && this.font.width(s + "..") * scale > maxPx) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    private Entry findHoveredSkill(double vmx, double vmy) {
        if (insideTreeView(vmx, vmy)) {
            double wx = (vmx - viewX() + this.panX) / this.canvasZoom;
            double wy = (vmy - viewY() + this.panY) / this.canvasZoom;
            for (CardRect cr : layoutCards) {
                if (wx >= cr.x && wx <= cr.x + cr.w && wy >= cr.y && wy <= cr.y + cr.h) {
                    return cr.entry;
                }
            }
        }
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int slotX = this.dockX + DOCK_SLOT_CENTERS[i] - DOCK_SLOT_SIZE / 2;
            if (vmx >= slotX && vmx <= slotX + DOCK_SLOT_SIZE && vmy >= DOCK_SLOT_Y && vmy <= DOCK_SLOT_Y + DOCK_SLOT_SIZE) {
                String eqId = PlayerActiveSkillData.getClientSlotSkill(i);
                return ActiveSkillCatalog.get(eqId);
            }
        }
        return null;
    }

    /**
     * Renders a League-of-Legends-inspired floating ability tooltip with:
     * - Icon, Title, Key/Rank, Cooldown & Cost right-aligned
     * - Color-coded Damage Kind, Delivery Type, Range & Effect badges
     * - Live calculated damage/heal numbers WITH exact scaling formulas (P / R / M / Target HP)
     * - Italic mechanics note + [Lv.1 / Lv.2 / Lv.3 / Lv.4 / Lv.5] progression brackets.
     */
    private void renderLolSkillTooltip(GuiGraphics g, Entry entry, int mouseX, int mouseY) {
        ActiveSkillTooltipData.SkillSpec spec = ActiveSkillTooltipData.get(entry.id());
        ActiveSkillTooltipData.PlayerStats stats = ActiveSkillTooltipData.PlayerStats.capture();

        int lvl = PlayerActiveSkillData.getClientSkillLevel(entry.id());
        int effLvl = Math.max(1, lvl);
        SkillLine line = ActiveSkillCatalog.lineOf(entry.id());
        int rank = ActiveSkillCatalog.rankOf(entry.id());
        boolean rankOpen = PlayerActiveSkillData.isClientRankUnlocked(line, rank);
        int req = ActiveSkillCatalog.RANK_POINT_REQ[Math.min(4, Math.max(1, rank))];
        int linePts = PlayerActiveSkillData.getClientLinePointsBelowRank(line, rank);
        double passiveCdr = PlayerSkillTreeData.getClientCooldownReduction();
        int eqSlot = PlayerActiveSkillData.findClientEquippedSlot(entry.id());

        final int boxW = 276;
        final int pad = 9;
        final int innerW = boxW - pad * 2;
        final float bodyScale = 0.80F;
        final int bodyWrapW = Math.round(innerW / bodyScale);

        Component richBody = ActiveSkillTooltipData.formatBody(spec.bodyTemplate(), stats, entry.damageMult(effLvl), true);
        List<FormattedCharSequence> bodyLines = this.font.split(richBody, bodyWrapW);
        List<FormattedCharSequence> noteLines = spec.mechanicsNote().isEmpty()
                ? List.of()
                : this.font.split(ActiveSkillTooltipData.italicNote(spec.mechanicsNote()), bodyWrapW);

        // Compute badge strip height (wrapping badges cleanly across innerW)
        List<String> allPills = new ArrayList<>();
        allPills.add(spec.kind().label);
        allPills.add(spec.delivery());
        allPills.addAll(spec.badges());
        int pillRows = 1;
        int curPillX = 0;
        for (String pill : allPills) {
            int pw = Math.round(this.font.width(pill) * 0.68F) + 8;
            if (curPillX > 0 && curPillX + pw > innerW) {
                pillRows++;
                curPillX = 0;
            }
            curPillX += pw + 4;
        }

        String[] pwrVals = new String[ActiveSkillCatalog.MAX_SKILL_LEVEL];
        String[] cdVals = new String[ActiveSkillCatalog.MAX_SKILL_LEVEL];
        for (int i = 0; i < ActiveSkillCatalog.MAX_SKILL_LEVEL; i++) {
            pwrVals[i] = Math.round(entry.damageMult(i + 1) * 100.0D) + "%";
            cdVals[i] = String.format("%.1fs", entry.cooldownTicks(passiveCdr, i + 1) / 20.0F);
        }
        Component pwrLine = ActiveSkillTooltipData.buildLevelBracketLine("Scaling:", effLvl, pwrVals);
        Component cdLine = ActiveSkillTooltipData.buildLevelBracketLine("Cooldown:", effLvl, cdVals);

        int headerH = 26;
        int pillsH = pillRows * 12 + 2;
        int rangeH = 11;
        int bodyH = bodyLines.size() * 9 + 4;
        int noteH = noteLines.isEmpty() ? 0 : (noteLines.size() * 9 + 5);
        int footerH = 22 + (rankOpen ? 0 : 10);
        int boxH = pad + headerH + 4 + pillsH + rangeH + 6 + bodyH + noteH + 6 + footerH + pad;

        int bx = mouseX + 14;
        if (bx + boxW > this.width - 6) {
            bx = mouseX - boxW - 14;
        }
        bx = Math.max(6, Math.min(this.width - boxW - 6, bx));
        int by = mouseY - 12;
        if (by + boxH > this.height - 6) {
            by = this.height - boxH - 6;
        }
        by = Math.max(6, by);

        var pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 350.0F);

        // Drop shadow + single crisp LoL dark obsidian frame (no double borders)
        g.fill(bx + 3, by + 3, bx + boxW + 3, by + boxH + 3, 0x99000000);
        g.fill(bx, by, bx + boxW, by + boxH, 0xF50B0F14);
        g.renderOutline(bx, by, boxW, boxH, 0xFF8C6B32);

        int y = by + pad;
        // Header left: Icon + Title + Class/Rank/Level
        blitSmooth(g, entry.icon(), bx + pad, y, 22, 22);

        String titlePrefix = eqSlot >= 0 ? ("[" + ActiveSkillCatalog.SLOT_KEYS[eqSlot] + "] ") : "";
        g.drawString(this.font, titlePrefix + entry.displayName(), bx + pad + 28, y + 1, 0xFFFFE7A3, true);

        pose.pushPose();
        pose.translate(bx + pad + 28, y + 13, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        String sub = line.getDisplayName().toUpperCase() + " • RANK " + ROMAN[rank] + " • Level " + lvl + " / 5";
        g.drawString(this.font, sub, 0, 0, line.getColor(), false);
        pose.popPose();

        // Header right: Cooldown + Cost
        String cdTop = String.format("%.1fs CD", entry.cooldownTicks(passiveCdr, effLvl) / 20.0F);
        String costTop = ActiveSkillTooltipData.formatCostShort(entry.manaCost(), spec.hpCostPct(), entry.maxCharges());
        pose.pushPose();
        pose.translate(bx + boxW - pad, y + 2, 0.0F);
        pose.scale(0.76F, 0.76F, 1.0F);
        g.drawString(this.font, cdTop, -this.font.width(cdTop), 0, 0xFFEAE2D2, false);
        g.drawString(this.font, costTop, -this.font.width(costTop), 12, ActiveSkillTooltipData.costColor(spec.hpCostPct()), false);
        pose.popPose();

        y += headerH + 4;

        // Pill Strip: Damage Kind + Delivery + Effect Tags
        int px = bx + pad;
        for (int idx = 0; idx < allPills.size(); idx++) {
            String pill = allPills.get(idx);
            int pw = Math.round(this.font.width(pill) * 0.68F) + 8;
            if (px > bx + pad && px + pw > bx + boxW - pad) {
                px = bx + pad;
                y += 12;
            }
            int bgCol;
            int bdCol;
            int txCol;
            if (idx == 0) {
                bgCol = spec.kind().bg;
                bdCol = spec.kind().color;
                txCol = spec.kind().color;
            } else if (idx == 1) {
                bgCol = 0xFF1D1A16;
                bdCol = 0xFF7D6B4E;
                txCol = 0xFFF2E6CE;
            } else if (pill.contains("STUN") || pill.contains("FREEZE") || pill.contains("HOLD")) {
                bgCol = 0xFF2B2210;
                bdCol = 0xFFB8923A;
                txCol = 0xFFFFD97D;
            } else if (pill.contains("BURN")) {
                bgCol = 0xFF2E1610;
                bdCol = 0xFFB85432;
                txCol = 0xFFFF8C66;
            } else if (pill.contains("FROST") || pill.contains("SLOW")) {
                bgCol = 0xFF102530;
                bdCol = 0xFF4298B5;
                txCol = 0xFF8BE8FF;
            } else if (pill.contains("HP COST") || pill.contains("LIFESTEAL") || pill.contains("EXECUTE")) {
                bgCol = 0xFF2D1218;
                bdCol = 0xFFB84054;
                txCol = 0xFFFF7A8C;
            } else if (pill.contains("HEAL") || pill.contains("RESIST") || pill.contains("ABSORB") || pill.contains("SHIELD") || pill.contains("BLOCK")) {
                bgCol = 0xFF12291A;
                bdCol = 0xFF4B9E68;
                txCol = 0xFF8BE8A8;
            } else {
                bgCol = 0xFF181C22;
                bdCol = 0xFF4C5664;
                txCol = 0xFFC8D2DC;
            }
            g.fill(px, y, px + pw, y + 10, bgCol);
            pose.pushPose();
            pose.translate(px + pw * 0.5F, y + 2.2F, 0.0F);
            pose.scale(0.68F, 0.68F, 1.0F);
            g.drawCenteredString(this.font, pill, 0, 0, txCol);
            pose.popPose();
            px += pw + 4;
        }
        y += 14;

        // Range / Area line
        pose.pushPose();
        pose.translate(bx + pad, y, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        g.drawString(this.font, "Range / Area: ", 0, 0, 0xFF8F887D, false);
        g.drawString(this.font, spec.rangeText(), this.font.width("Range / Area: "), 0, 0xFFD9C7A3, false);
        pose.popPose();
        y += rangeH;

        // Gold divider
        g.fill(bx + pad, y, bx + boxW - pad, y + 1, 0xFF544329);
        y += 5;

        // Rich body with live damage + scaling formulas
        pose.pushPose();
        pose.translate(bx + pad, y, 0.0F);
        pose.scale(bodyScale, bodyScale, 1.0F);
        for (int i = 0; i < bodyLines.size(); i++) {
            g.drawString(this.font, bodyLines.get(i), 0, i * 11, ActiveSkillTooltipData.COL_BODY, false);
        }
        pose.popPose();
        y += bodyH;

        // Italic mechanics note
        if (!noteLines.isEmpty()) {
            y += 2;
            pose.pushPose();
            pose.translate(bx + pad, y, 0.0F);
            pose.scale(bodyScale, bodyScale, 1.0F);
            for (int i = 0; i < noteLines.size(); i++) {
                g.drawString(this.font, noteLines.get(i), 0, i * 11, 0xFF9C9488, false);
            }
            pose.popPose();
            y += noteH - 2;
        }

        // Bottom divider + LoL Level Progression Brackets
        g.fill(bx + pad, y, bx + boxW - pad, y + 1, 0xFF423726);
        y += 5;

        pose.pushPose();
        pose.translate(bx + pad, y, 0.0F);
        pose.scale(0.75F, 0.75F, 1.0F);
        g.drawString(this.font, pwrLine, 0, 0, 0xFFDAD2C2, false);
        g.drawString(this.font, cdLine, 0, 12, 0xFFDAD2C2, false);
        if (!rankOpen) {
            String priorRange = rank == 2 ? "Rank I" : ("Rank I-" + ROMAN[rank - 1]);
            g.drawString(this.font, "Rank Locked: requires " + req + " pts in " + line.getDisplayName() + " " + priorRange + " (" + linePts + "/" + req + ")", 0, 24, 0xFFFF8A80, false);
        }
        pose.popPose();

        pose.popPose();
    }

    private String trimName(String name, int maxPx) {
        if (this.font.width(name) * 0.60F <= maxPx) return name;
        String s = name;
        while (s.length() > 3 && this.font.width(s + "..") * 0.60F > maxPx) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    private boolean insideTreeView(double vmx, double vmy) {
        int vx = viewX(), vy = viewY();
        return vmx >= vx && vmx <= vx + viewW() && vmy >= vy && vmy <= vy + viewH();
    }

    private void adjustZoomAtCenter(float delta) {
        float oldZoom = this.canvasZoom;
        float newZoom = Mth.clamp(oldZoom + delta, 0.55F, 1.15F);
        float midW = viewW() * 0.5F;
        float midH = viewH() * 0.5F;
        float wx = (midW + this.panX) / oldZoom;
        float wy = (midH + this.panY) / oldZoom;
        this.canvasZoom = newZoom;
        this.panX = wx * newZoom - midW;
        this.panY = wy * newZoom - midH;
        clampPan();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        computeTransform();
        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        // Close square X button (16x16 at vw-24, 6)
        if (vmx >= this.vw - 26 && vmx <= this.vw - 6 && vmy >= 4 && vmy <= 24) {
            this.onClose();
            return true;
        }

        // View Control Box & Quick-Jump Class buttons under Inspector
        int bx = this.inspX;
        int by = INSP_Y + INSP_H + 3;
        int bw = INSP_W;
        int bh = (VH - 4) - by;
        int jGap = 5;
        int jW = (bw - 20 - jGap) / 2;
        int jH = 16;
        int jX0 = bx + 10;
        int jY0 = by + 16;
        for (int i = 0; i < columns.size(); i++) {
            int colIdx = i % 2;
            int rowIdx = i / 2;
            int jx = jX0 + colIdx * (jW + jGap);
            int jy = jY0 + rowIdx * (jH + 4);
            if (vmx >= jx && vmx <= jx + jW && vmy >= jy && vmy <= jy + jH) {
                centerOnColumn(columns.get(i));
                return true;
            }
        }
        int btnY = by + bh - 40;
        if (vmx >= bx + 10 && vmx <= bx + 88 && vmy >= btnY && vmy <= btnY + 18) {
            centerCameraOnBase();
            return true;
        }
        int zBtnW = 20;
        int zMinusX = bx + 98;
        int zPlusX = bx + bw - 10 - zBtnW;
        if (vmx >= zMinusX && vmx <= zMinusX + zBtnW && vmy >= btnY && vmy <= btnY + 18) {
            adjustZoomAtCenter(-0.15F);
            return true;
        }
        if (vmx >= zPlusX && vmx <= zPlusX + zBtnW && vmy >= btnY && vmy <= btnY + 18) {
            adjustZoomAtCenter(0.15F);
            return true;
        }

        // Vertical scrollbar grab
        int vSbX = viewX() + viewW() + 2;
        int vSbY = viewY() + 2;
        int vSbH = viewH() - 4;
        if (maxPanY() > 1.0F && vmx >= vSbX - 2 && vmx <= vSbX + SCROLL_THICK + 2 && vmy >= vSbY && vmy <= vSbY + vSbH) {
            draggingVScroll = true;
            updateVScroll(vmy);
            return true;
        }

        // Horizontal scrollbar grab
        int hSbX = viewX() + 2;
        int hSbY = viewY() + viewH() + 2;
        int hSbW = viewW() - 4;
        if (maxPanX() > 1.0F && vmx >= hSbX && vmx <= hSbX + hSbW && vmy >= hSbY - 2 && vmy <= hSbY + SCROLL_THICK + 2) {
            draggingHScroll = true;
            updateHScroll(vmx);
            return true;
        }

        // Inside 2D Tree Viewport: pan drag or click
        if (insideTreeView(vmx, vmy) && button == 0) {
            panningCanvas = true;
            dragMoved = false;
            dragStartX = vmx;
            dragStartY = vmy;
            dragStartPanX = this.panX;
            dragStartPanY = this.panY;
            return true;
        }

        // Hotkey Dock Q/E/R/T/G
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int sx = this.dockX + DOCK_SLOT_CENTERS[i] - DOCK_SLOT_SIZE / 2;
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
        int b1x = this.inspX + 10;
        int b2x = this.inspX + 10 + INSP_BTN_W + 8;
        int insBy = INSP_BTN_Y;
        int insBw = INSP_BTN_W;
        int insBh = INSP_BTN_H;
        if (vmx >= b1x && vmx <= b1x + insBw && vmy >= insBy && vmy <= insBy + insBh) {
            if (PlayerActiveSkillData.canClientUpgrade(this.selectedSkillId)) {
                EpicFightNetworkManager.sendToServer(new CPUnlockActiveSkill(this.selectedSkillId));
            }
            return true;
        }
        if (vmx >= b2x && vmx <= b2x + insBw && vmy >= insBy && vmy <= insBy + insBh) {
            if (PlayerActiveSkillData.isClientUnlocked(this.selectedSkillId)) {
                this.equipMode = !this.equipMode;
            }
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void updateVScroll(double vmy) {
        int vSbY = viewY() + 2;
        int vSbH = viewH() - 4;
        float ratio = Mth.clamp((float) ((vmy - vSbY) / Math.max(1, vSbH)), 0.0F, 1.0F);
        this.panY = ratio * maxPanY();
        clampPan();
    }

    private void updateHScroll(double vmx) {
        int hSbX = viewX() + 2;
        int hSbW = viewW() - 4;
        float ratio = Mth.clamp((float) ((vmx - hSbX) / Math.max(1, hSbW)), 0.0F, 1.0F);
        this.panX = ratio * maxPanX();
        clampPan();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;
        if (draggingVScroll) {
            updateVScroll(vmy);
            return true;
        }
        if (draggingHScroll) {
            updateHScroll(vmx);
            return true;
        }
        if (panningCanvas) {
            double mx = vmx - dragStartX;
            double my = vmy - dragStartY;
            if (Math.abs(mx) > 4.0D || Math.abs(my) > 4.0D) {
                dragMoved = true;
            }
            this.panX = dragStartPanX - (float) mx;
            this.panY = dragStartPanY - (float) my;
            clampPan();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (panningCanvas) {
            if (!dragMoved) {
                double vmx = (mouseX - ox) / uiScale;
                double vmy = (mouseY - oy) / uiScale;
                handleCanvasClick(vmx, vmy);
            }
            panningCanvas = false;
            dragMoved = false;
            return true;
        }
        draggingVScroll = false;
        draggingHScroll = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void handleCanvasClick(double vmx, double vmy) {
        if (!insideTreeView(vmx, vmy)) return;

        double wx = (vmx - viewX() + this.panX) / this.canvasZoom;
        double wy = (vmy - viewY() + this.panY) / this.canvasZoom;

        for (CardRect cr : layoutCards) {
            if (wx >= cr.x && wx <= cr.x + cr.w && wy >= cr.y && wy <= cr.y + cr.h) {
                this.selectedSkillId = cr.entry.id();
                this.equipMode = false;
                return;
            }
        }
        for (ColumnInfo col : columns) {
            if (wx >= col.cx - 54 && wx <= col.cx + 54 && wy >= COL_HEADER_Y && wy <= COL_HEADER_Y + COL_HEADER_H) {
                centerOnColumn(col);
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
        computeTransform();
        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;
        if (!insideTreeView(vmx, vmy)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);

        if (hasControlDown()) {
            double wxBefore = (vmx - viewX() + this.panX) / this.canvasZoom;
            double wyBefore = (vmy - viewY() + this.panY) / this.canvasZoom;
            this.canvasZoom = Mth.clamp(this.canvasZoom + (float) scrollYDelta * 0.10F, 0.55F, 1.15F);
            this.panX = (float) (wxBefore * this.canvasZoom - (vmx - viewX()));
            this.panY = (float) (wyBefore * this.canvasZoom - (vmy - viewY()));
            clampPan();
            return true;
        }
        if (hasShiftDown()) {
            this.panX -= (float) scrollYDelta * 40.0F;
        } else {
            this.panY -= (float) scrollYDelta * 28.0F;
            this.panX -= (float) scrollX * 36.0F;
        }
        clampPan();
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (yesman.epicfight.client.input.EpicFightKeyMappings.SKILL_EDIT.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        if (yesman.epicfight.client.input.EpicFightKeyMappings.OPEN_STATUS.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new PlayerStatusScreen());
            }
            return true;
        }
        if (yesman.epicfight.client.input.EpicFightKeyMappings.OPEN_SKILL_TREE.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new PassiveSkillTreeScreen());
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
