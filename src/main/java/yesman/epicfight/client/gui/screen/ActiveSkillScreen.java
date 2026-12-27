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
 * and antique-bronze sprite pieces. Supports 6 class tabs, scrollable Rank I-IV
 * canvas, shared Step/Roll base row, Lv.1-5 upgrades (+10% DMG / -5% CD per lvl),
 * Rank point gates (0 / 2 / 6 / 12), right-side Inspector, and Q/E/R/T/G dock.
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

    // Virtual layout coordinates (scaled cleanly to fit any window size)
    private static final int VW = 540;
    private static final int VH = 304;
    private static final int HEADER_H = 38;
    private static final int TAB_Y = 42;
    private static final int TAB_H = 19;
    private static final int LEFT_X = 8;
    private static final int LEFT_W = 362;
    private static final int CANVAS_Y = 64;
    private static final int CANVAS_H = 186;
    private static final int DOCK_Y = 254;
    private static final int DOCK_H = 44;
    private static final int INSP_X = 376;
    private static final int INSP_Y = 42;
    private static final int INSP_W = 156;
    private static final int INSP_H = 256;

    private static final int CARD_W = 104;
    private static final int CARD_H = 34;
    private static final int CARD_GAP_X = 8;
    private static final int CARD_GAP_Y = 8;
    private static final int RANK_BAND_PAD_TOP = 18;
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
    private final float[] rankBandH = new float[5];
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

    private void computeTransform() {
        float sx = (this.width - 20.0F) / VW;
        float sy = (this.height - 20.0F) / VH;
        this.uiScale = Math.max(0.55F, Math.min(1.35F, Math.min(sx, sy)));
        this.ox = (this.width - VW * this.uiScale) * 0.5F;
        this.oy = (this.height - VH * this.uiScale) * 0.5F;
    }

    private void rebuildLayout() {
        layoutCards.clear();
        float curY = 6.0F;
        float usableX = 48.0F;
        float usableW = LEFT_W - usableX - 18.0F; // room for scroll bar

        // Band 0: Shared Step & Roll base (counts as Rank I)
        List<Entry> shared = List.of(ActiveSkillCatalog.get("step"), ActiveSkillCatalog.get("roll"));
        curY = placeGroup(shared, 1, curY, usableX, usableW, true);

        // Bands 1..4: Class line Ranks I..IV
        for (int rank = 1; rank <= 4; rank++) {
            rankBandY[rank] = curY;
            List<Entry> list = ActiveSkillCatalog.getSkillsInLine(this.selectedLine, rank);
            float startY = curY;
            curY = placeGroup(list, rank, curY + RANK_BAND_PAD_TOP, usableX, usableW, false) + RANK_BAND_PAD_BOT;
            rankBandH[rank] = curY - startY;
        }
        contentTotalH = curY + 6.0F;
        maxScrollY = Math.max(0.0F, contentTotalH - (CANVAS_H - 12.0F));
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
        return y + (isShared ? 14.0F : 0.0F);
    }

    private static void blitSmooth(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        g.blit(tex, x, y, w, h, 0, 0, 1, 1, 1, 1);
    }

    private void drawTiledCanvas(GuiGraphics g, int x, int y, int w, int h) {
        int ts = 64;
        for (int ty = y; ty < y + h; ty += ts) {
            for (int tx = x; tx < x + w; tx += ts) {
                int dw = Math.min(ts, x + w - tx);
                int dh = Math.min(ts, y + h - ty);
                float u = dw / (float) ts;
                float v = dh / (float) ts;
                RenderSystem.setShaderTexture(0, TEX_TILE);
                g.blit(TEX_TILE, tx, ty, dw, dh, 0, 0, dw, dh, ts, ts);
            }
        }
        // Subtle dark vignette overlay inside canvas so bronze borders pop
        g.fill(x, y, x + w, y + h, 0x480A0806);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Override empty so Minecraft 1.21.1 super.render() NEVER applies Gaussian blur on top of our UI!
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Clean dark scrim behind window (NO full-screen blur!)
        g.fill(0, 0, this.width, this.height, 0x99000000);
        computeTransform();

        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(ox, oy, 0.0F);
        pose.scale(uiScale, uiScale, 1.0F);

        // 1. Header bar (exact measured plaque centers: title=125, pts=440, X=512)
        blitSmooth(g, TEX_HEADER, 0, 0, VW, HEADER_H);
        g.drawCenteredString(this.font, "SKILL RESEARCH", 125, 15, 0xFFFFE7B0);
        int pts = PlayerActiveSkillData.getClientPoints();
        g.drawCenteredString(this.font, "PTS: " + pts, 440, 15, pts > 0 ? 0xFFFFD166 : 0xFFBEB098);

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
            pose.translate(tx + tw * 0.5F, TAB_Y + 6.5F, 0.0F);
            pose.scale(0.80F, 0.80F, 1.0F);
            g.drawCenteredString(this.font, line.getDisplayName(), 0, 0, txtColor);
            pose.popPose();
            // Compact non-overlapping line-points badge in top-right corner
            if (linePts > 0) {
                String lp = String.valueOf(linePts);
                pose.pushPose();
                pose.translate(tx + tw - 5, TAB_Y + 2, 0.0F);
                pose.scale(0.55F, 0.55F, 1.0F);
                g.drawString(this.font, lp, -this.font.width(lp), 0, line.getColor(), true);
                pose.popPose();
            }
        }

        // 3. Scrollable Tree Canvas (clipped to exact viewport)
        int cx = LEFT_X + 5;
        int cy = CANVAS_Y + 5;
        int cw = LEFT_W - 10;
        int ch = CANVAS_H - 10;
        drawTiledCanvas(g, cx, cy, cw, ch);

        int sx0 = (int) Math.floor(ox + cx * uiScale);
        int sy0 = (int) Math.floor(oy + cy * uiScale);
        int sx1 = (int) Math.ceil(ox + (cx + cw) * uiScale);
        int sy1 = (int) Math.ceil(oy + (cy + ch) * uiScale);
        g.enableScissor(sx0, sy0, sx1, sy1);

        pose.pushPose();
        pose.translate(LEFT_X, CANVAS_Y + 5 - scrollY, 0.0F);

        // Shared base label
        g.drawCenteredString(this.font, "BASE (SHARED)", 210, 0, 0xFFD8C292);
        // Vertical connectors between Shared Base and Rank I
        boolean baseActive = PlayerActiveSkillData.isClientUnlocked("step") || PlayerActiveSkillData.isClientUnlocked("roll");
        float connY = 40.0F;
        blitSmooth(g, baseActive ? TEX_CONN_ON : TEX_CONN_OFF, 198, (int) connY, 6, 16);
        blitSmooth(g, TEX_CONN_ARROW, 194, (int) connY + 12, 14, 10);

        // Rank I..IV bands + shields + horizontal brass dividers
        int linePts = PlayerActiveSkillData.getClientLinePoints(this.selectedLine);
        for (int rank = 1; rank <= 4; rank++) {
            float ry = rankBandY[rank];
            boolean unlocked = PlayerActiveSkillData.isClientRankUnlocked(this.selectedLine, rank);
            int req = ActiveSkillCatalog.RANK_POINT_REQ[rank];

            // Divider bar
            blitSmooth(g, TEX_DIVIDER, 10, (int) ry + 2, LEFT_W - 28, 8);
            // Left vertical shield badge (cleanly inside outer frame border)
            blitSmooth(g, TEX_SHIELD, 13, (int) ry + 11, 24, 34);
            g.drawCenteredString(this.font, ROMAN[rank], 25, (int) ry + 20, unlocked ? 0xFFFFE7A3 : 0xFF8C8880);
            if (rank == 4) {
                blitSmooth(g, TEX_CROWN, 18, (int) ry + 9, 14, 11);
            }
            pose.pushPose();
            pose.translate(25, (int) ry + 47, 0.0F);
            pose.scale(0.62F, 0.62F, 1.0F);
            if (!unlocked) {
                blitSmooth(g, TEX_LOCK, -5, -22, 10, 12);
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

            // Highlight selected card
            if (e.id().equals(this.selectedSkillId)) {
                g.renderOutline(rx - 1, ry - 1, (int) cr.w + 2, (int) cr.h + 2, 0xFFFFE082);
            }

            // Icon inside left carved socket
            if (!rankOpen) RenderSystem.setShaderColor(0.50F, 0.50F, 0.56F, 0.85F);
            blitSmooth(g, e.icon(), rx + 5, ry + 5, 24, 24);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            if (!rankOpen && lvl == 0) {
                blitSmooth(g, TEX_LOCK, rx + 20, ry + 18, 9, 12);
            }

            // Skill Name (trimmed cleanly to fit right area)
            String shortName = trimName(e.displayName(), (int) cr.w - 36);
            int nameColor = maxed ? 0xFFB8FFD0 : (lvl > 0 ? 0xFFFFE9B0 : (avail ? 0xFFEAE2D2 : 0xFF8C8D92));
            pose.pushPose();
            pose.translate(rx + 33, ry + 6, 0.0F);
            pose.scale(0.68F, 0.68F, 1.0F);
            g.drawString(this.font, shortName, 0, 0, nameColor, true);
            pose.popPose();

            // 5 Diamond Level Pips
            for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
                blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, rx + 33 + p * 8, ry + 17, 7, 7);
            }

            // Level text + equipped key badge
            String lvlTxt = "Lv." + lvl;
            pose.pushPose();
            pose.translate(rx + 33, ry + 26, 0.0F);
            pose.scale(0.58F, 0.58F, 1.0F);
            g.drawString(this.font, lvlTxt, 0, 0, lvl > 0 ? 0xFFFFD87A : 0xFF88847E, false);
            pose.popPose();

            int eqSlot = PlayerActiveSkillData.findClientEquippedSlot(e.id());
            if (eqSlot >= 0) {
                String k = "[" + ActiveSkillCatalog.SLOT_KEYS[eqSlot] + "]";
                pose.pushPose();
                pose.translate(rx + cr.w - 17, ry + 25, 0.0F);
                pose.scale(0.62F, 0.62F, 1.0F);
                g.drawString(this.font, k, 0, 0, 0xFF9BE6A8, true);
                pose.popPose();
            }
        }

        pose.popPose();
        g.disableScissor();

        // Outer hollow bronze border around canvas
        blitSmooth(g, TEX_FRAME, LEFT_X, CANVAS_Y, LEFT_W, CANVAS_H);

        // Scrollbar inside right edge of canvas
        int sbX = LEFT_X + LEFT_W - 14;
        int sbY = CANVAS_Y + 10;
        int sbH = CANVAS_H - 20;
        blitSmooth(g, TEX_SCROLL_TRACK, sbX, sbY, 8, sbH);
        if (maxScrollY > 0.0F) {
            int thumbH = Math.max(20, Math.round(sbH * (CANVAS_H - 12.0F) / contentTotalH));
            int thumbY = sbY + Math.round((sbH - thumbH) * (scrollY / maxScrollY));
            blitSmooth(g, TEX_SCROLL_THUMB, sbX - 2, thumbY, 12, thumbH);
        }

        // 4. Bottom 5-slot Hotkey Dock (exact measured slot centers inside hotkey_dock.png)
        blitSmooth(g, TEX_DOCK, LEFT_X, DOCK_Y, LEFT_W, DOCK_H);
        int slotSize = 26;
        int[] slotCenters = { 52, 116, 181, 245, 310 };
        int slotY = DOCK_Y + 9;
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int sx = LEFT_X + slotCenters[i] - slotSize / 2;
            String eqId = PlayerActiveSkillData.getClientSlotSkill(i);
            Entry eq = ActiveSkillCatalog.get(eqId);
            boolean hoverSlot = vmx >= sx && vmx <= sx + slotSize && vmy >= slotY && vmy <= slotY + slotSize;
            if (equipMode || hoverSlot) {
                blitSmooth(g, TEX_SLOT_HL, sx - 3, slotY - 3, slotSize + 6, slotSize + 6);
            }
            if (eq != null) {
                blitSmooth(g, eq.icon(), sx + 1, slotY + 1, slotSize - 2, slotSize - 2);
            }
            pose.pushPose();
            pose.translate(sx + 2, slotY + 1, 0.0F);
            pose.scale(0.75F, 0.75F, 1.0F);
            g.drawString(this.font, ActiveSkillCatalog.SLOT_KEYS[i], 0, 0, 0xFFFFE59E, true);
            pose.popPose();
        }

        // 5. Right Inspector Sidebar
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

        // Top Icon inside Inspector square socket
        blitSmooth(g, sel.icon(), INSP_X + 60, INSP_Y + 23, 36, 36);

        var pose = g.pose();
        // Title & line/rank badge
        g.drawCenteredString(this.font, trimName(sel.displayName(), 130), INSP_X + INSP_W / 2, INSP_Y + 74, 0xFFFFE7A3);
        pose.pushPose();
        pose.translate(INSP_X + INSP_W / 2, INSP_Y + 86, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        g.drawCenteredString(this.font, line.getDisplayName().toUpperCase() + " • RANK " + ROMAN[rank], 0, 0, line.getColor());
        pose.popPose();

        // Level pips centered
        for (int p = 0; p < ActiveSkillCatalog.MAX_SKILL_LEVEL; p++) {
            blitSmooth(g, p < lvl ? TEX_PIP_ON : TEX_PIP_OFF, INSP_X + 54 + p * 10, INSP_Y + 96, 8, 8);
        }

        // Exact live stats
        double passiveCdr = PlayerSkillTreeData.getClientCooldownReduction();
        int curLvlEff = Math.max(1, lvl);
        int nextLvlEff = Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, curLvlEff + (lvl == 0 ? 0 : 1));
        float curCd = sel.cooldownTicks(passiveCdr, curLvlEff) / 20.0F;
        float nxtCd = sel.cooldownTicks(passiveCdr, nextLvlEff) / 20.0F;
        int curPct = (int) Math.round(sel.damageMult(curLvlEff) * 100.0D);
        int nxtPct = (int) Math.round(sel.damageMult(nextLvlEff) * 100.0D);

        int sy = INSP_Y + 111;
        pose.pushPose();
        pose.translate(INSP_X + 18, sy, 0.0F);
        pose.scale(0.68F, 0.68F, 1.0F);
        g.drawString(this.font, "Level: " + lvl + " / " + ActiveSkillCatalog.MAX_SKILL_LEVEL, 0, 0, 0xFFEAE0C8, false);
        if (!maxed && lvl > 0) {
            g.drawString(this.font, String.format("DMG/Heal: %d%% -> %d%%", curPct, nxtPct), 0, 13, 0xFF9BE6A8, false);
            g.drawString(this.font, String.format("Cooldown: %.1fs -> %.1fs", curCd, nxtCd), 0, 25, 0xFF7CC7FF, false);
        } else {
            g.drawString(this.font, String.format("DMG/Heal: %d%%", curPct), 0, 13, 0xFF9BE6A8, false);
            g.drawString(this.font, String.format("Cooldown: %.1fs", curCd), 0, 25, 0xFF7CC7FF, false);
        }
        String costStr = sel.id().startsWith("bv_") ? "HP Cost (Blood Pact)" : ("Mana: " + sel.manaCost());
        if (sel.maxCharges() > 1) costStr += " | x" + sel.maxCharges();
        g.drawString(this.font, costStr, 0, 37, sel.id().startsWith("bv_") ? 0xFFFF8888 : 0xFF8CD5FF, false);
        if (!rankOpen) {
            g.drawString(this.font, "Rank Locked: " + linePts + "/" + req + " pt", 0, 49, 0xFFFF8A80, false);
        }
        pose.popPose();

        // Description wrapped nicely
        List<FormattedCharSequence> lines = this.font.split(Component.literal(sel.description()), 168);
        pose.pushPose();
        pose.translate(INSP_X + 18, INSP_Y + 157, 0.0F);
        pose.scale(0.66F, 0.66F, 1.0F);
        int maxLines = Math.min(7, lines.size());
        for (int i = 0; i < maxLines; i++) {
            g.drawString(this.font, lines.get(i), 0, i * 10, 0xFFCDBFA8, false);
        }
        pose.popPose();

        // Bottom 2 Action Buttons inside Inspector sockets
        int b1x = INSP_X + 13;
        int b2x = INSP_X + 80;
        int by = INSP_Y + 225;
        int bw = 63;
        int bh = 21;

        boolean h1 = vmx >= b1x && vmx <= b1x + bw && vmy >= by && vmy <= by + bh;
        blitSmooth(g, canUp ? TEX_BTN_UPGRADE : TEX_BTN_DISABLED, b1x, by, bw, bh);
        if (h1 && canUp) g.fill(b1x + 2, by + 2, b1x + bw - 2, by + bh - 2, 0x22FFFFFF);
        String upLabel = maxed ? "MAXED" : (!rankOpen ? "LOCKED" : (lvl == 0 ? "UNLOCK 1" : "UPGRD 1"));
        pose.pushPose();
        pose.translate(b1x + bw * 0.5F, by + 7.5F, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        g.drawCenteredString(this.font, upLabel, 0, 0, canUp ? 0xFFFFF4D6 : 0xFF9A958E);
        pose.popPose();

        boolean canEquip = lvl > 0;
        boolean h2 = vmx >= b2x && vmx <= b2x + bw && vmy >= by && vmy <= by + bh;
        blitSmooth(g, canEquip ? (equipMode ? TEX_BTN_UPGRADE : TEX_BTN_EQUIP) : TEX_BTN_DISABLED, b2x, by, bw, bh);
        if (h2 && canEquip) g.fill(b2x + 2, by + 2, b2x + bw - 2, by + bh - 2, 0x22FFFFFF);
        pose.pushPose();
        pose.translate(b2x + bw * 0.5F, by + 7.5F, 0.0F);
        pose.scale(0.72F, 0.72F, 1.0F);
        g.drawCenteredString(this.font, equipMode ? "PICK KEY" : "EQUIP", 0, 0, canEquip ? 0xFFFFEED0 : 0xFF9A958E);
        pose.popPose();
    }

    private String trimName(String name, int maxPx) {
        if (this.font.width(name) * 0.68F <= maxPx) return name;
        String s = name;
        while (s.length() > 3 && this.font.width(s + "..") * 0.68F > maxPx) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        computeTransform();
        double vmx = (mouseX - ox) / uiScale;
        double vmy = (mouseY - oy) / uiScale;

        // Close X button (far top-right of header_bar)
        if (vmx >= VW - 32 && vmx <= VW - 4 && vmy >= 4 && vmy <= 32) {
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
        if (vmx >= LEFT_X + 5 && vmx <= LEFT_X + LEFT_W - 18 && vmy >= CANVAS_Y + 5 && vmy <= CANVAS_Y + CANVAS_H - 5) {
            double localX = vmx - LEFT_X;
            double localY = vmy - (CANVAS_Y + 5 - scrollY);
            for (CardRect cr : layoutCards) {
                if (localX >= cr.x && localX <= cr.x + cr.w && localY >= cr.y && localY <= cr.y + cr.h) {
                    this.selectedSkillId = cr.entry.id();
                    this.equipMode = false;
                    return true;
                }
            }
        }

        // Hotkey Dock Q/E/R/T/G (exact measured slot centers)
        int slotSize = 26;
        int[] slotCenters = { 52, 116, 181, 245, 310 };
        int slotY = DOCK_Y + 9;
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            int sx = LEFT_X + slotCenters[i] - slotSize / 2;
            if (vmx >= sx - 2 && vmx <= sx + slotSize + 2 && vmy >= slotY - 2 && vmy <= slotY + slotSize + 2) {
                if (button == 1) {
                    // Right-click unequips slot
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
        int b1x = INSP_X + 13;
        int b2x = INSP_X + 80;
        int by = INSP_Y + 225;
        int bw = 63;
        int bh = 21;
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
