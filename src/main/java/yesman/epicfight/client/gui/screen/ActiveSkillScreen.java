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
 * Wide, single-canvas War Thunder-style Skill Research Tree UI.
 * - Keeps the crisp compact element scale (uiScale <= 0.86F) while widening the
 *   window dynamically to fill the screen horizontally.
 * - Displays ALL 6 class lines side-by-side branching from the shared Step / Roll
 *   base node inside a single smooth 2D pannable canvas (drag to pan, wheel to
 *   scroll, Shift+wheel horizontal, Ctrl+wheel optional canvas zoom).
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

    // Fixed compact heights & exact-aspect widget sizes (ONLY width expands!)
    private static final int VH = 318;
    private static final int HEADER_H = 34;
    private static final int LEFT_X = 8;
    private static final int CANVAS_Y = 40;
    private static final int CANVAS_H = 207;
    private static final int FRAME_BORDER = 10;

    // Hotkey dock EXACT native aspect ratio (512x141 = 3.631 -> 218x60)
    private static final int DOCK_W = 218;
    private static final int DOCK_H = 60;
    private static final int DOCK_Y = 252;
    private static final int DOCK_SLOT_SIZE = 24;
    private static final int DOCK_SLOT_Y = DOCK_Y + 18;
    private static final int[] DOCK_SLOT_CENTERS = { 31, 70, 109, 148, 187 };

    // Inspector EXACT native aspect ratio (393x640 = 0.614 -> 158x258)
    private static final int INSP_W = 158;
    private static final int INSP_H = 258;
    private static final int INSP_Y = 40;

    // Unified 2D tree world geometry (exact card aspect 264x84 = 3.143 -> 94x30 = 3.133)
    private static final int CARD_W = 94;
    private static final int CARD_H = 30;
    private static final int CARD_GAP_X = 6;
    private static final int CARD_GAP_Y = 6;
    private static final int COL_SUBCOLS = 2;
    private static final int COL_W = CARD_W * COL_SUBCOLS + CARD_GAP_X; // 194
    private static final int LINE_GAP_X = 18;
    private static final int WORLD_PAD_L = 42; // room for sticky Rank rail when panned left
    private static final int WORLD_PAD_R = 20;
    private static final int BASE_TOP_Y = 18;
    private static final int BASE_TRUNK_Y = 58;
    private static final int COL_HEADER_Y = 74;
    private static final int COL_HEADER_H = 18;
    private static final int RANK_BAND_TOP_GAP = 14;
    private static final int RANK_BAND_BOT_GAP = 10;

    private static final int RANK_RAIL_W = 30;
    private static final String[] ROMAN = { "", "I", "II", "III", "IV" };

    // Dynamic window geometry (computed from screen size while keeping compact uiScale!)
    private int vw = 760;
    private int leftW = 580;
    private int inspX = 594;
    private int dockX = 189;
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
    private record ColumnInfo(SkillLine line, int index, float x, float w, float cx) {}

    private final List<CardRect> layoutCards = new ArrayList<>();
    private final List<ColumnInfo> columns = new ArrayList<>();
    private final float[] rankBandY = new float[5];
    private final float[] rankBandH = new float[5];
    private float worldW = 1320.0F;
    private float worldH = 440.0F;
    private float baseCenterX = 660.0F;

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
        // Override empty so Minecraft 1.21.1 never applies Gaussian blur over our UI!
    }

    private void computeTransform() {
        // Anchor scale primarily to HEIGHT so icons, cards, Inspector & text stay the exact compact size!
        float sy = (this.height - 28.0F) / VH;
        this.uiScale = Math.max(0.55F, Math.min(0.86F, sy));
        // Expand virtual WIDTH freely to fill the monitor horizontally (never zooms elements up!)
        int maxVw = (int) Math.floor((this.width - 28.0F) / this.uiScale);
        this.vw = Mth.clamp(maxVw, 560, 1080);
        this.inspX = this.vw - INSP_W - 8;
        this.leftW = this.inspX - LEFT_X - 6;
        this.dockX = LEFT_X + (this.leftW - DOCK_W) / 2;
        this.ox = (this.width - this.vw * this.uiScale) * 0.5F;
        this.oy = (this.height - VH * this.uiScale) * 0.5F;
    }

    private void rebuildWorldLayout() {
        layoutCards.clear();
        columns.clear();

        SkillLine[] lines = ActiveSkillCatalog.CLASS_LINES;
        float x = WORLD_PAD_L;
        for (int i = 0; i < lines.length; i++) {
            float cx = x + COL_W * 0.5F;
            columns.add(new ColumnInfo(lines[i], i, x, COL_W, cx));
            x += COL_W + (i < lines.length - 1 ? LINE_GAP_X : 0);
        }
        this.worldW = x + WORLD_PAD_R;
        // Center shared Step/Roll base exactly over the 6 class columns
        float firstCx = columns.get(0).cx;
        float lastCx = columns.get(columns.size() - 1).cx;
        this.baseCenterX = (firstCx + lastCx) * 0.5F;

        // Shared base: Step & Roll centered horizontally at top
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

        // Ranks I..IV aligned across ALL 6 columns in uniform horizontal bands
        float curY = COL_HEADER_Y + COL_HEADER_H + 8;
        for (int rank = 1; rank <= 4; rank++) {
            rankBandY[rank] = curY;
            int maxRows = 1;
            for (ColumnInfo col : columns) {
                int count = ActiveSkillCatalog.getSkillsInLine(col.line, rank).size();
                int rows = Math.max(1, (count + COL_SUBCOLS - 1) / COL_SUBCOLS);
                if (rows > maxRows) maxRows = rows;
            }
            float bandInnerH = maxRows * CARD_H + (maxRows - 1) * CARD_GAP_Y;
            float bandTotalH = RANK_BAND_TOP_GAP + bandInnerH + RANK_BAND_BOT_GAP;
            rankBandH[rank] = bandTotalH;

            for (ColumnInfo col : columns) {
                List<Entry> list = ActiveSkillCatalog.getSkillsInLine(col.line, rank);
                int rows = (list.size() + COL_SUBCOLS - 1) / COL_SUBCOLS;
                float groupY = curY + RANK_BAND_TOP_GAP + (bandInnerH - (rows * CARD_H + Math.max(0, rows - 1) * CARD_GAP_Y)) * 0.5F;
                for (int r = 0; r < rows; r++) {
                    int start = r * COL_SUBCOLS;
                    int end = Math.min(list.size(), start + COL_SUBCOLS);
                    int cnt = end - start;
                    float rowW = cnt * CARD_W + (cnt - 1) * CARD_GAP_X;
                    float rx0 = col.cx - rowW * 0.5F;
                    float ry = groupY + r * (CARD_H + CARD_GAP_Y);
                    for (int c = 0; c < cnt; c++) {
                        Entry e = list.get(start + c);
                        if (e != null) {
                            layoutCards.add(new CardRect(e, col.line, rank, rx0 + c * (CARD_W + CARD_GAP_X), ry, CARD_W, CARD_H));
                        }
                    }
                }
            }
            curY += bandTotalH;
        }
        this.worldH = curY + 18.0F;
    }

    private float viewportInnerW() {
        return this.leftW - 14.0F; // inside 9-slice border & right scrollbar
    }

    private float viewportInnerH() {
        return CANVAS_H - 16.0F; // inside 9-slice border & bottom scrollbar
    }

    private float maxPanX() {
        return Math.max(0.0F, this.worldW * this.canvasZoom - viewportInnerW());
    }

    private float maxPanY() {
        return Math.max(0.0F, this.worldH * this.canvasZoom - viewportInnerH());
    }

    private void clampPan() {
        float mx = maxPanX();
        float my = maxPanY();
        this.panX = mx <= 0.0F ? -(viewportInnerW() - this.worldW * this.canvasZoom) * 0.5F : Mth.clamp(this.panX, 0.0F, mx);
        this.panY = my <= 0.0F ? 0.0F : Mth.clamp(this.panY, 0.0F, my);
    }

    private void centerCameraOnBase() {
        this.canvasZoom = 1.0F;
        this.panX = this.baseCenterX * this.canvasZoom - viewportInnerW() * 0.5F;
        this.panY = 0.0F;
        clampPan();
    }

    private void centerOnColumn(ColumnInfo col) {
        this.panX = col.cx * this.canvasZoom - viewportInnerW() * 0.5F;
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
                    RenderSystem.setShaderTexture(0, TEX_TILE);
                    g.blit(TEX_TILE, dx0, dy0, dw, dh, dx0 - tx, dy0 - ty, dw, dh, ts, ts);
                }
            }
        }
        g.fill(x, y, x + w, y + h, 0x52090705);
    }

    private static void drawPipeH(GuiGraphics g, int x0, int x1, int y, boolean active) {
        if (x1 < x0) { int t = x0; x0 = x1; x1 = t; }
        g.fill(x0, y - 2, x1, y + 3, 0xCC120D09);
        g.fill(x0, y - 1, x1, y + 2, active ? 0xFFB8893A : 0xFF473A2C);
        g.fill(x0, y, x1, y + 1, active ? 0xFFFFDF8A : 0xFF6B5946);
    }

    private static void drawPipeV(GuiGraphics g, int x, int y0, int y1, boolean active) {
        if (y1 < y0) { int t = y0; y0 = y1; y1 = t; }
        g.fill(x - 2, y0, x + 3, y1, 0xCC120D09);
        g.fill(x - 1, y0, x + 2, y1, active ? 0xFFB8893A : 0xFF473A2C);
        g.fill(x, y0, x + 1, y1, active ? 0xFFFFDF8A : 0xFF6B5946);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Clean dark scrim (NO blur!)
        g.fill(0, 0, this.width, this.height, 0xA8000000);
        computeTransform();
        clampPan();

        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(ox, oy, 0.0F);
        pose.scale(uiScale, uiScale, 1.0F);

        // Backing plate & outer 9-slice frame
        g.fill(0, 0, this.vw, VH, 0xCC120E0B);
        draw9Slice(g, TEX_FRAME, 0, 0, this.vw, VH, 256, 48, 12);

        // 1. Header bar — unstretched wood + 3-sliced plaques + exact square X button
        drawTiledCanvas(g, 4, 4, this.vw - 8, HEADER_H - 4, 0, 0);
        draw9Slice(g, TEX_FRAME, 2, 2, this.vw - 4, HEADER_H - 2, 256, 48, 9);
        draw3SliceH(g, TEX_HEADER, 14, 7, 130, 22, 50, 44, 355, 108, 95, 20, 960, 195);
        g.drawCenteredString(this.font, "SKILL RESEARCH", 79, 14, 0xFFFFE7B0);

        int pts = PlayerActiveSkillData.getClientPoints();
        draw3SliceH(g, TEX_HEADER, this.vw - 118, 7, 84, 22, 672, 46, 218, 100, 48, 11, 960, 195);
        g.drawCenteredString(this.font, "PTS: " + pts, this.vw - 76, 14, pts > 0 ? 0xFFFFD166 : 0xFFBEB098);

        boolean hoverClose = vmx >= this.vw - 28 && vmx <= this.vw - 8 && vmy >= 8 && vmy <= 28;
        blitRegion(g, TEX_HEADER, this.vw - 28, 8, 20, 20, 901, 0, 57, 56, 960, 195);
        if (hoverClose) g.fill(this.vw - 27, 9, this.vw - 9, 27, 0x33FFD166);

        // 2. Full-height wide 2D Pannable Skill Tree Canvas (NO tab bar!)
        int cx = LEFT_X + 4;
        int cy = CANVAS_Y + 4;
        int cw = this.leftW - 8;
        int ch = CANVAS_H - 8;
        int sx0 = (int) Math.floor(ox + (LEFT_X + 6) * uiScale);
        int sy0 = (int) Math.floor(oy + (CANVAS_Y + 6) * uiScale);
        int sx1 = (int) Math.ceil(ox + (LEFT_X + this.leftW - 6) * uiScale);
        int sy1 = (int) Math.ceil(oy + (CANVAS_Y + CANVAS_H - 6) * uiScale);
        g.enableScissor(sx0, sy0, sx1, sy1);

        drawTiledCanvas(g, cx, cy, cw, ch, this.panX, this.panY);

        pose.pushPose();
        pose.translate(LEFT_X + 6 - this.panX, CANVAS_Y + 6 - this.panY, 0.0F);
        pose.scale(this.canvasZoom, this.canvasZoom, 1.0F);

        renderTreeWorld(g, vmx, vmy);

        pose.popPose();

        // Sticky Left Rank Rail (moves vertically with panY, stays anchored to left edge!)
        renderStickyRankRail(g);

        g.disableScissor();

        // Crisp 9-slice bronze border around canvas
        draw9Slice(g, TEX_FRAME, LEFT_X, CANVAS_Y, this.leftW, CANVAS_H, 256, 48, FRAME_BORDER);

        // Right vertical scrollbar
        int vSbX = LEFT_X + this.leftW - 13;
        int vSbY = CANVAS_Y + 10;
        int vSbH = CANVAS_H - 24;
        float maxPY = maxPanY();
        if (maxPY > 1.0F) {
            blitSmooth(g, TEX_SCROLL_TRACK, vSbX, vSbY, 6, vSbH);
            int thumbH = 22;
            int thumbY = vSbY + Math.round((vSbH - thumbH) * Mth.clamp(this.panY / maxPY, 0.0F, 1.0F));
            blitSmooth(g, TEX_SCROLL_THUMB, vSbX - 2, thumbY, 10, thumbH);
        }

        // Bottom horizontal scrollbar
        int hSbX = LEFT_X + 38;
        int hSbY = CANVAS_Y + CANVAS_H - 12;
        int hSbW = this.leftW - 56;
        float maxPX = maxPanX();
        if (maxPX > 1.0F) {
            g.fill(hSbX, hSbY + 1, hSbX + hSbW, hSbY + 5, 0xCC120D09);
            g.fill(hSbX + 1, hSbY + 2, hSbX + hSbW - 1, hSbY + 4, 0xFF32281E);
            int thumbW = Math.max(28, Math.round(hSbW * (viewportInnerW() / Math.max(1.0F, this.worldW * this.canvasZoom))));
            int thumbX = hSbX + Math.round((hSbW - thumbW) * Mth.clamp(this.panX / maxPX, 0.0F, 1.0F));
            g.fill(thumbX, hSbY, thumbX + thumbW, hSbY + 6, 0xFF8C6B32);
            g.fill(thumbX + 1, hSbY + 1, thumbX + thumbW - 1, hSbY + 4, 0xFFD9B05B);
        }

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
            g.fill(slotX + 1, DOCK_SLOT_Y + 1, slotX + 9, DOCK_SLOT_Y + 9, 0xCC120D09);
            pose.pushPose();
            pose.translate(slotX + 5, DOCK_SLOT_Y + 2.2F, 0.0F);
            pose.scale(0.62F, 0.62F, 1.0F);
            g.drawCenteredString(this.font, ActiveSkillCatalog.SLOT_KEYS[i], 0, 0, 0xFFFFE59E);
            pose.popPose();
        }

        // Left hint beside dock
        int leftGapMid = LEFT_X + (this.dockX - LEFT_X) / 2;
        if (this.dockX - LEFT_X >= 68) {
            pose.pushPose();
            pose.translate(leftGapMid, DOCK_Y + 20, 0.0F);
            pose.scale(0.62F, 0.62F, 1.0F);
            g.drawCenteredString(this.font, "HOTBAR", 0, 0, 0xFFBFB094);
            g.drawCenteredString(this.font, "R-CLK: CLR", 0, 11, 0xFF8C806E);
            g.drawCenteredString(this.font, "DRAG: PAN", 0, 22, 0xFF8C806E);
            pose.popPose();
        }

        // Right RESET view button beside dock
        int resetX = resetBtnX();
        int resetY = DOCK_Y + 22;
        int resetW = 48;
        int resetH = 16;
        if (resetX + resetW <= LEFT_X + this.leftW - 4) {
            boolean hoverReset = vmx >= resetX && vmx <= resetX + resetW && vmy >= resetY && vmy <= resetY + resetH;
            blitSmooth(g, TEX_BTN_EQUIP, resetX, resetY, resetW, resetH);
            if (hoverReset) g.fill(resetX + 2, resetY + 2, resetX + resetW - 2, resetY + resetH - 2, 0x22FFD87A);
            pose.pushPose();
            pose.translate(resetX + resetW * 0.5F, resetY + 5.5F, 0.0F);
            pose.scale(0.60F, 0.60F, 1.0F);
            g.drawCenteredString(this.font, "CENTER", 0, 0, 0xFFFFE59E);
            pose.popPose();
            pose.pushPose();
            pose.translate(resetX + resetW * 0.5F, resetY + 20, 0.0F);
            pose.scale(0.55F, 0.55F, 1.0F);
            g.drawCenteredString(this.font, String.format("ZOOM %d%%", Math.round(this.canvasZoom * 100.0F)), 0, 0, 0xFF9C8E78);
            pose.popPose();
        }

        // 4. Right Inspector Sidebar (exact native 393x640 aspect!)
        renderInspector(g, vmx, vmy);

        pose.popPose();
        super.render(g, mouseX, mouseY, partialTick);
    }

    private int resetBtnX() {
        int rightGapStart = this.dockX + DOCK_W;
        int rightGapW = (LEFT_X + this.leftW) - rightGapStart;
        return rightGapStart + Math.max(8, (rightGapW - 48) / 2);
    }

    private void renderTreeWorld(GuiGraphics g, double vmx, double vmy) {
        var pose = g.pose();

        // Shared BASE label above Step & Roll
        pose.pushPose();
        pose.translate(this.baseCenterX, BASE_TOP_Y - 11, 0.0F);
        pose.scale(0.74F, 0.74F, 1.0F);
        g.drawCenteredString(this.font, "BASE (SHARED)", 0, 0, 0xFFE6CF9A);
        pose.popPose();

        // Connector trunk from Step/Roll branching out to ALL 6 class lines!
        boolean baseOpen = PlayerActiveSkillData.isClientUnlocked("step") || PlayerActiveSkillData.isClientUnlocked("roll");
        float lastCx = columns.get(columns.size() - 1).cx;
        int trunkY = BASE_TRUNK_Y;
        // Stem from bottom of Step+Roll row to horizontal bus
        drawPipeV(g, Math.round(this.baseCenterX), BASE_TOP_Y + CARD_H, trunkY, baseOpen);
        // Horizontal trunk spanning all 6 classes (each segment lights up if that class has points!)
        for (int i = 0; i < columns.size() - 1; i++) {
            ColumnInfo a = columns.get(i);
            ColumnInfo b = columns.get(i + 1);
            boolean segActive = baseOpen;
            drawPipeH(g, Math.round(a.cx), Math.round(b.cx), trunkY, segActive);
        }
        // Subtle glowing node joint right under Step/Roll
        g.fill(Math.round(this.baseCenterX) - 3, trunkY - 3, Math.round(this.baseCenterX) + 4, trunkY + 4, baseOpen ? 0xFFFFD87A : 0xFF6B5946);
        g.fill(Math.round(this.baseCenterX) - 2, trunkY - 2, Math.round(this.baseCenterX) + 3, trunkY + 3, baseOpen ? 0xFF8C5A18 : 0xFF2B2219);

        // Per-class vertical drops, banners, and subtle vertical column dividers
        for (ColumnInfo col : columns) {
            int linePts = PlayerActiveSkillData.getClientLinePoints(col.line);
            boolean activeLine = linePts > 0;
            drawPipeV(g, Math.round(col.cx), trunkY, COL_HEADER_Y, baseOpen);
            blitSmooth(g, TEX_CONN_ARROW, Math.round(col.cx) - 5, COL_HEADER_Y - 8, 10, 9);

            // Soft alternating column backdrop tint for clean visual grouping
            g.fill(Math.round(col.x) - 4, COL_HEADER_Y - 2, Math.round(col.x + col.w) + 4, Math.round(this.worldH - 12),
                    col.index % 2 == 0 ? 0x1A000000 : 0x0CFFFFFF);

            // Class banner (reusing tab_active / tab_inactive cleanly!)
            blitSmooth(g, activeLine ? TEX_TAB_ON : TEX_TAB_OFF, Math.round(col.cx) - 52, COL_HEADER_Y, 104, COL_HEADER_H);
            pose.pushPose();
            pose.translate(col.cx - 8, COL_HEADER_Y + 5.5F, 0.0F);
            pose.scale(0.76F, 0.76F, 1.0F);
            g.drawCenteredString(this.font, col.line.getDisplayName().toUpperCase(), 0, 0, col.line.getColor());
            pose.popPose();
            // Line points badge inside right side of banner
            String lp = linePts + "pt";
            pose.pushPose();
            pose.translate(col.cx + 38, COL_HEADER_Y + 6.5F, 0.0F);
            pose.scale(0.55F, 0.55F, 1.0F);
            g.drawCenteredString(this.font, lp, 0, 0, activeLine ? 0xFFFFE59E : 0xFF9E9484);
            pose.popPose();

            // Vertical progression line connecting Banner -> Rank I -> II -> III -> IV
            for (int rank = 1; rank <= 4; rank++) {
                boolean unlocked = PlayerActiveSkillData.isClientRankUnlocked(col.line, rank);
                int yStart = rank == 1 ? COL_HEADER_Y + COL_HEADER_H : Math.round(rankBandY[rank] - 8);
                int yEnd = Math.round(rankBandY[rank] + RANK_BAND_TOP_GAP);
                blitSmooth(g, unlocked ? TEX_CONN_ON : TEX_CONN_OFF, Math.round(col.cx) - 2, yStart, 4, Math.max(6, yEnd - yStart));
            }
        }

        // Rank I..IV horizontal brass dividers + per-class gate status badges
        for (int rank = 1; rank <= 4; rank++) {
            float ry = rankBandY[rank];
            int req = ActiveSkillCatalog.RANK_POINT_REQ[rank];
            draw3SliceH(g, TEX_DIVIDER, WORLD_PAD_L - 8, Math.round(ry), Math.round(lastCx + COL_W * 0.5F - WORLD_PAD_L + 16), 6, 0, 0, 512, 24, 24, 8, 512, 24);
            for (ColumnInfo col : columns) {
                int linePts = PlayerActiveSkillData.getClientLinePoints(col.line);
                boolean open = PlayerActiveSkillData.isClientRankUnlocked(col.line, rank);
                if (rank > 1) {
                    String badge = open ? (linePts + "/" + req) : (req + "pt");
                    int bw = Math.max(22, Math.round(this.font.width(badge) * 0.58F) + 8);
                    int bx = Math.round(col.cx) - bw / 2;
                    int by = Math.round(ry) - 2;
                    g.fill(bx, by, bx + bw, by + 9, 0xEE18120D);
                    g.renderOutline(bx, by, bw, 9, open ? 0xFF6B8E58 : 0xFF6E3B36);
                    pose.pushPose();
                    pose.translate(col.cx, by + 2.0F, 0.0F);
                    pose.scale(0.56F, 0.56F, 1.0F);
                    g.drawCenteredString(this.font, badge, 0, 0, open ? 0xFF9BE6A8 : 0xFFD67A6E);
                    pose.popPose();
                }
            }
        }

        // Skill Cards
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

    private void renderStickyRankRail(GuiGraphics g) {
        int railX = LEFT_X + 6;
        g.fill(railX, CANVAS_Y + 6, railX + RANK_RAIL_W, CANVAS_Y + CANVAS_H - 6, 0xB8100C09);
        g.fill(railX + RANK_RAIL_W, CANVAS_Y + 6, railX + RANK_RAIL_W + 1, CANVAS_Y + CANVAS_H - 6, 0x668C6B32);

        var pose = g.pose();
        for (int rank = 1; rank <= 4; rank++) {
            float screenY = CANVAS_Y + 6 - this.panY + (rankBandY[rank] + rankBandH[rank] * 0.5F) * this.canvasZoom;
            if (screenY < CANVAS_Y - 12 || screenY > CANVAS_Y + CANVAS_H + 12) continue;
            int shY = Math.round(screenY) - 16;
            blitSmooth(g, TEX_SHIELD, railX + 3, shY, 24, 32);
            if (rank == 4) {
                blitSmooth(g, TEX_CROWN, railX + 8, shY - 6, 14, 11);
            }
            pose.pushPose();
            pose.translate(railX + 15, shY + 11, 0.0F);
            pose.scale(0.90F, 0.90F, 1.0F);
            g.drawCenteredString(this.font, ROMAN[rank], 0, 0, 0xFFFFE7A3);
            pose.popPose();
        }
    }

    private void renderInspector(GuiGraphics g, double vmx, double vmy) {
        blitSmooth(g, TEX_INSPECTOR, this.inspX, INSP_Y, INSP_W, INSP_H);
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

        // Exact measured icon socket inside inspector_panel.png (center +79, +45)
        blitSmooth(g, sel.icon(), this.inspX + 64, INSP_Y + 30, 30, 30);

        var pose = g.pose();
        g.drawCenteredString(this.font, trimName(sel.displayName(), 126), this.inspX + INSP_W / 2, INSP_Y + 76, 0xFFFFE7A3);
        pose.pushPose();
        pose.translate(this.inspX + INSP_W / 2, INSP_Y + 87, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        g.drawCenteredString(this.font, line.getDisplayName().toUpperCase() + " • RANK " + ROMAN[rank], 0, 0, line.getColor());
        pose.popPose();

        for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
            blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, this.inspX + 55 + p * 10, INSP_Y + 97, 8, 8);
        }

        double passiveCdr = PlayerSkillTreeData.getClientCooldownReduction();
        int curLvlEff = Math.max(1, lvl);
        int nextLvlEff = Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, curLvlEff + (lvl == 0 ? 0 : 1));
        float curCd = sel.cooldownTicks(passiveCdr, curLvlEff) / 20.0F;
        float nxtCd = sel.cooldownTicks(passiveCdr, nextLvlEff) / 20.0F;
        int curPct = (int) Math.round(sel.damageMult(curLvlEff) * 100.0D);
        int nxtPct = (int) Math.round(sel.damageMult(nextLvlEff) * 100.0D);

        pose.pushPose();
        pose.translate(this.inspX + 20, INSP_Y + 112, 0.0F);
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
        pose.translate(this.inspX + 20, INSP_Y + 157, 0.0F);
        pose.scale(0.64F, 0.64F, 1.0F);
        int maxLines = Math.min(7, lines.size());
        for (int i = 0; i < maxLines; i++) {
            g.drawString(this.font, lines.get(i), 0, i * 10, 0xFFCDBFA8, false);
        }
        pose.popPose();

        int b1x = this.inspX + 21;
        int b2x = this.inspX + 86;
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
        if (this.font.width(name) * 0.60F <= maxPx) return name;
        String s = name;
        while (s.length() > 3 && this.font.width(s + "..") * 0.60F > maxPx) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    private boolean insideCanvas(double vmx, double vmy) {
        return vmx >= LEFT_X + 6 && vmx <= LEFT_X + this.leftW - 6 && vmy >= CANVAS_Y + 6 && vmy <= CANVAS_Y + CANVAS_H - 6;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        computeTransform();
        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        // Close square X button
        if (vmx >= this.vw - 30 && vmx <= this.vw - 6 && vmy >= 6 && vmy <= 30) {
            this.onClose();
            return true;
        }

        // Right CENTER/reset view button
        int resetX = resetBtnX();
        int resetY = DOCK_Y + 22;
        if (resetX + 48 <= LEFT_X + this.leftW - 4 && vmx >= resetX && vmx <= resetX + 48 && vmy >= resetY && vmy <= resetY + 16) {
            centerCameraOnBase();
            return true;
        }

        // Vertical scrollbar grab
        int vSbX = LEFT_X + this.leftW - 16;
        if (maxPanY() > 1.0F && vmx >= vSbX && vmx <= vSbX + 12 && vmy >= CANVAS_Y + 8 && vmy <= CANVAS_Y + CANVAS_H - 14) {
            draggingVScroll = true;
            updateVScroll(vmy);
            return true;
        }

        // Horizontal scrollbar grab
        int hSbX = LEFT_X + 38;
        int hSbY = CANVAS_Y + CANVAS_H - 14;
        int hSbW = this.leftW - 56;
        if (maxPanX() > 1.0F && vmx >= hSbX && vmx <= hSbX + hSbW && vmy >= hSbY && vmy <= hSbY + 10) {
            draggingHScroll = true;
            updateHScroll(vmx);
            return true;
        }

        // Inside 2D Canvas: start pan drag (if released without moving > 4px, selects card/banner)
        if (insideCanvas(vmx, vmy) && button == 0) {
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
        int b1x = this.inspX + 21;
        int b2x = this.inspX + 86;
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

    private void updateVScroll(double vmy) {
        int vSbY = CANVAS_Y + 10;
        int vSbH = CANVAS_H - 24;
        float ratio = Mth.clamp((float) ((vmy - vSbY) / Math.max(1, vSbH)), 0.0F, 1.0F);
        this.panY = ratio * maxPanY();
        clampPan();
    }

    private void updateHScroll(double vmx) {
        int hSbX = LEFT_X + 38;
        int hSbW = this.leftW - 56;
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
        // Ignore clicks on sticky rank rail
        if (vmx < LEFT_X + 6 + RANK_RAIL_W) return;

        double wx = (vmx - (LEFT_X + 6) + this.panX) / this.canvasZoom;
        double wy = (vmy - (CANVAS_Y + 6) + this.panY) / this.canvasZoom;

        // Check skill cards
        for (CardRect cr : layoutCards) {
            if (wx >= cr.x && wx <= cr.x + cr.w && wy >= cr.y && wy <= cr.y + cr.h) {
                this.selectedSkillId = cr.entry.id();
                this.equipMode = false;
                return;
            }
        }
        // Clicking any class column banner smoothly centers camera on that line
        for (ColumnInfo col : columns) {
            if (wx >= col.cx - 52 && wx <= col.cx + 52 && wy >= COL_HEADER_Y && wy <= COL_HEADER_Y + COL_HEADER_H) {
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
        if (!insideCanvas(vmx, vmy)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);

        if (hasControlDown()) {
            // Subtle optional canvas zoom centered on cursor (default stays crisp 100%)
            double wxBefore = (vmx - (LEFT_X + 6) + this.panX) / this.canvasZoom;
            double wyBefore = (vmy - (CANVAS_Y + 6) + this.panY) / this.canvasZoom;
            float newZoom = Mth.clamp(this.canvasZoom + (float) scrollYDelta * 0.10F, 0.55F, 1.15F);
            this.canvasZoom = newZoom;
            this.panX = (float) (wxBefore * this.canvasZoom - (vmx - (LEFT_X + 6)));
            this.panY = (float) (wyBefore * this.canvasZoom - (vmy - (CANVAS_Y + 6)));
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
}
