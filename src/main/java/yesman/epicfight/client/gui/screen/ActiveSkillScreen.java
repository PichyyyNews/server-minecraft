package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPEquipActiveSkill;
import yesman.epicfight.network.client.CPUnlockActiveSkill;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Full, clean, responsive Tier-ordered Active Skill screen (Common -> Rare -> Epic -> Legendary)
 * with large borderless skill icons, unequal unlock point costs (1 / 2 / 3 / 4 pts),
 * varied Mana & Cooldown values, and Q/E/R/T/G hotbar binding.
 */
public class ActiveSkillScreen extends Screen {
    private static final int CLOSE_SIZE = 12;
    private static final int CELL_GAP_X = 6;
    private static final int CELL_GAP_Y = 6;
    private static final int CELL_H = 54;
    private static final int ICON_SIZE = 32;
    private static final int HOTBAR_SLOT = 32;
    private static final int HOTBAR_GAP = 8;

    private static final int COLOR_TITLE = 0xFFF2D69A;
    private static final int COLOR_LABEL = 0xFFEDE0D0;
    private static final int COLOR_MUTED = 0xFFB09E8B;
    private static final int COLOR_GOLD = 0xFFF2C94C;
    private static final int COLOR_MANA = 0xFF56DCFF;
    private static final int COLOR_GOOD = 0xFF8BE28B;
    private static final int COLOR_DARK_LINE = 0xFF281E1A;

    private String selectedSkillId = null;
    private float scrollY = 0.0F;
    private float maxScrollY = 0.0F;
    private int closeBtnX;
    private int closeBtnY;

    public ActiveSkillScreen() {
        super(Component.literal("Skills"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Disable 1.21.1 menu blur for razor-sharp borderless artwork
    }

    private int cardW() {
        return Math.min(this.width - 16, 560);
    }

    private int cardH() {
        return Math.min(this.height - 12, 332);
    }

    private int cols(int innerW) {
        return innerW >= 430 ? 6 : 5;
    }

    private int cellW(int innerW, int cols) {
        return (innerW - (cols - 1) * CELL_GAP_X) / cols;
    }

    private int viewTop(int y0) {
        return y0 + 28;
    }

    private int viewBottom(int y0, int cardH) {
        return y0 + cardH - 52;
    }

    private int slotStripY(int y0, int cardH) {
        return y0 + cardH - 38;
    }

    private int slotStripX(int x0, int cardW) {
        int totalW = ActiveSkillCatalog.SLOT_COUNT * HOTBAR_SLOT + (ActiveSkillCatalog.SLOT_COUNT - 1) * HOTBAR_GAP;
        return x0 + (cardW - totalW) / 2;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xAA090706);

        int cw = cardW();
        int ch = cardH();
        int x0 = (this.width - cw) / 2;
        int y0 = (this.height - ch) / 2;

        // Shadow + outer RPG panel
        g.fill(x0 + 3, y0 + 3, x0 + cw + 3, y0 + ch + 3, 0x99000000);
        RpgGuiTheme.drawPanel(g, x0, y0, cw, ch);

        // Header strip
        g.fill(x0 + 4, y0 + 4, x0 + cw - 4, y0 + 24, 0x55000000);
        g.fill(x0 + 4, y0 + 24, x0 + cw - 4, y0 + 25, COLOR_DARK_LINE);
        g.drawString(this.font, "ACTIVE SKILLS", x0 + 12, y0 + 10, COLOR_TITLE, true);

        int pts = PlayerActiveSkillData.getClientPoints();
        int mana = Math.round(PlayerActiveSkillData.getClientMana());
        int maxMana = Math.round(PlayerActiveSkillData.getClientMaxMana());

        // Header stat pills
        int pillRight = x0 + cw - CLOSE_SIZE - 14;
        String manaTxt = "Mana " + mana + "/" + maxMana;
        int manaW = Math.round(this.font.width(manaTxt) * 0.72F) + 12;
        int manaX = pillRight - manaW;
        drawPill(g, manaX, y0 + 7, manaW, 13, 0xFF0E1D26, 0xAA4FD8FF, manaTxt, COLOR_MANA, 0.72F);

        String ptsTxt = "Skill Pts: " + pts;
        int ptsW = Math.round(this.font.width(ptsTxt) * 0.72F) + 12;
        int ptsX = manaX - ptsW - 6;
        drawPill(g, ptsX, y0 + 7, ptsW, 13, pts > 0 ? 0xFF162414 : 0xFF1E1916, pts > 0 ? 0xAA8BE28B : 0xFF554A42, ptsTxt, pts > 0 ? COLOR_GOOD : COLOR_MUTED, 0.72F);

        this.closeBtnX = x0 + cw - CLOSE_SIZE - 6;
        this.closeBtnY = y0 + 6;
        RpgGuiTheme.drawCloseIcon(g, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, inside(mouseX, mouseY, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE));

        // Scrollable Tier-Ordered Grid
        List<ActiveSkillCatalog.Entry> list = ActiveSkillCatalog.allOrdered();
        int padX = 12;
        int innerW = cw - padX * 2 - 8; // leave room for scrollbar
        int cols = cols(innerW);
        int cellW = cellW(innerW, cols);
        int gx = x0 + padX;
        int vTop = viewTop(y0);
        int vBot = viewBottom(y0, ch);
        int vH = vBot - vTop;

        int cursorY = vTop + 2;
        ActiveSkillCatalog.Tier lastTier = null;
        int col = 0;
        ActiveSkillCatalog.Entry hoveredEntry = null;

        g.enableScissor(x0 + 6, vTop, x0 + cw - 6, vBot);

        // Precompute tier counts once per frame instead of nested O(N^2) loops
        java.util.EnumMap<ActiveSkillCatalog.Tier, int[]> tierCounts = new java.util.EnumMap<>(ActiveSkillCatalog.Tier.class);
        for (ActiveSkillCatalog.Entry e : list) {
            int[] c = tierCounts.computeIfAbsent(e.tier(), k -> new int[2]);
            c[1]++;
            if (PlayerActiveSkillData.isClientUnlocked(e.id())) c[0]++;
        }

        // First pass inside scissor: collect visible card rects & batch ALL slot backgrounds in 1 GPU draw call!
        record VisibleCard(ActiveSkillCatalog.Entry entry, int cx, int cy, boolean hovered) {}
        List<VisibleCard> visibleCards = new ArrayList<>(list.size());
        List<int[]> cardSlotRects = new ArrayList<>(list.size());

        for (ActiveSkillCatalog.Entry entry : list) {
            if (entry.tier() != lastTier) {
                if (col > 0) {
                    cursorY += CELL_H + CELL_GAP_Y;
                    col = 0;
                }
                if (lastTier != null) {
                    cursorY += 4;
                }
                lastTier = entry.tier();
                int headerY = cursorY - Math.round(this.scrollY);
                if (headerY + 15 >= vTop && headerY <= vBot) {
                    int tColor = entry.tier().getColor();
                    int[] tc = tierCounts.get(lastTier);
                    g.fill(gx, headerY + 1, gx + 3, headerY + 11, tColor);
                    String tierLabel = lastTier.getDisplayName().toUpperCase() + "  •  " + entry.pointCost() + (entry.pointCost() == 1 ? " pt" : " pts") + "   (" + tc[0] + "/" + tc[1] + ")";
                    drawScaledLeft(g, tierLabel, gx + 7, headerY + 3, tColor, 0.72F);
                    g.fill(gx, headerY + 13, gx + innerW, headerY + 14, (tColor & 0x00FFFFFF) | 0x44000000);
                }
                cursorY += 17;
            }

            int cx = gx + col * (cellW + CELL_GAP_X);
            int cy = cursorY - Math.round(this.scrollY);

            if (cy + CELL_H >= vTop && cy <= vBot) {
                boolean hovered = mouseY >= vTop && mouseY <= vBot && inside(mouseX, mouseY, cx, cy, cellW, CELL_H);
                if (hovered) hoveredEntry = entry;
                visibleCards.add(new VisibleCard(entry, cx, cy, hovered));
                cardSlotRects.add(new int[]{ cx, cy, cellW, CELL_H });
            }

            col++;
            if (col >= cols) {
                col = 0;
                cursorY += CELL_H + CELL_GAP_Y;
            }
        }
        if (col > 0) {
            cursorY += CELL_H + CELL_GAP_Y;
        }

        // Single batched draw call for ALL visible skill slot backgrounds!
        RpgGuiTheme.drawSlotsBatch(g, cardSlotRects);

        // Second pass: card overlays, icons, badges, labels
        for (VisibleCard vc : visibleCards) {
            ActiveSkillCatalog.Entry entry = vc.entry();
            int cx = vc.cx();
            int cy = vc.cy();
            boolean hovered = vc.hovered();

            boolean unlocked = PlayerActiveSkillData.isClientUnlocked(entry.id());
            boolean selected = entry.id().equals(this.selectedSkillId);
            boolean canAfford = pts >= entry.pointCost();
            int eqSlot = PlayerActiveSkillData.findClientEquippedSlot(entry.id());
            int tColor = entry.tier().getColor();

            if (selected) {
                g.fill(cx + 1, cy + 1, cx + cellW - 1, cy + CELL_H - 1, 0x33F2C94C);
            } else if (unlocked) {
                g.fill(cx + 1, cy + 1, cx + cellW - 1, cy + CELL_H - 1, (tColor & 0x00FFFFFF) | 0x16000000);
            } else if (hovered && canAfford) {
                g.fill(cx + 1, cy + 1, cx + cellW - 1, cy + CELL_H - 1, 0x1A8BE28B);
            }

            int outline = selected ? COLOR_GOLD
                    : (hovered ? (unlocked ? 0xFFFFFFFF : (canAfford ? COLOR_GOOD : 0xFF996666))
                    : (unlocked ? tColor : ((tColor & 0x00FFFFFF) | 0x66000000)));
            g.renderOutline(cx, cy, cellW, CELL_H, outline);

            int ix = cx + (cellW - ICON_SIZE) / 2;
            int iy = cy + 3;
            g.renderOutline(ix - 1, iy - 1, ICON_SIZE + 2, ICON_SIZE + 2, unlocked ? ((tColor & 0x00FFFFFF) | 0xAA000000) : 0x66222222);
            RenderSystem.enableBlend();
            if (!unlocked) {
                RenderSystem.setShaderColor(0.48F, 0.48F, 0.52F, 0.78F);
            }
            g.blit(entry.icon(), ix, iy, 0.0F, 0.0F, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();

            if (eqSlot >= 0) {
                drawMiniTag(g, ActiveSkillCatalog.SLOT_KEYS[eqSlot], cx + 2, cy + 2, 0xCC1C1408, COLOR_GOLD);
            } else if (!unlocked) {
                drawMiniTag(g, entry.pointCost() + "pt", cx + 2, cy + 2, 0xBB141210, canAfford ? COLOR_GOOD : COLOR_MUTED);
            }

            if (entry.maxCharges() > 1) {
                drawMiniTag(g, entry.maxCharges() + "c", cx + cellW - 14, cy + 2, 0xBB141210, COLOR_GOLD);
            } else if (entry.chain().size() > 1) {
                drawMiniTag(g, entry.chain().size() + "x", cx + cellW - 14, cy + 2, 0xBB141210, tColor);
            }

            drawScaledCentered(g, entry.displayName(), cx + cellW / 2, cy + 37, unlocked ? COLOR_LABEL : COLOR_MUTED, 0.56F);
            String cdStr = (entry.cooldownTicks() % 20 == 0) ? (entry.cooldownTicks() / 20) + "s" : String.format("%.1fs", entry.cooldownSeconds());
            drawScaledCentered(g, entry.manaCost() + "M  •  " + cdStr, cx + cellW / 2, cy + 45, COLOR_MANA, 0.50F);
        }
        g.disableScissor();

        int contentH = cursorY - vTop;
        this.maxScrollY = Math.max(0.0F, contentH - vH);
        this.scrollY = Mth.clamp(this.scrollY, 0.0F, this.maxScrollY);

        // Clean scrollbar on right edge
        if (this.maxScrollY > 0.0F) {
            int barX = x0 + cw - 9;
            g.fill(barX, vTop + 2, barX + 4, vBot - 2, 0x55000000);
            int trackH = vH - 4;
            int thumbH = Math.max(20, Math.round(trackH * (vH / (float) contentH)));
            int thumbY = vTop + 2 + Math.round((trackH - thumbH) * (this.scrollY / this.maxScrollY));
            g.fill(barX, thumbY, barX + 4, thumbY + thumbH, 0xDDCCB494);
        }

        // Bottom Hotbar Binding Strip (Q, E, R, T, G) with large borderless icons
        int stripY = slotStripY(y0, ch);
        int stripX = slotStripX(x0, cw);
        g.fill(x0 + 10, stripY - 12, x0 + cw - 10, stripY - 11, COLOR_DARK_LINE);
        String hint = (this.selectedSkillId != null)
                ? "Click a slot or press Q / E / R / T / G to bind: " + ActiveSkillCatalog.get(this.selectedSkillId).displayName()
                : "Click locked skill to unlock  •  Click unlocked skill to bind Q / E / R / T / G  •  Right-Click slot: Clear";
        drawScaledCentered(g, hint, x0 + cw / 2, stripY - 9, this.selectedSkillId != null ? COLOR_GOLD : COLOR_MUTED, 0.62F);

        RpgGuiTheme.drawSlotGrid(g, stripX, stripY, ActiveSkillCatalog.SLOT_COUNT, 1, HOTBAR_SLOT + HOTBAR_GAP, 0, HOTBAR_SLOT, HOTBAR_SLOT);
        for (int s = 0; s < ActiveSkillCatalog.SLOT_COUNT; s++) {
            int sx = stripX + s * (HOTBAR_SLOT + HOTBAR_GAP);
            boolean hov = inside(mouseX, mouseY, sx, stripY, HOTBAR_SLOT, HOTBAR_SLOT);
            ActiveSkillCatalog.Entry bound = ActiveSkillCatalog.get(PlayerActiveSkillData.getClientSlotSkill(s));
            if (bound != null) {
                RenderSystem.enableBlend();
                g.blit(bound.icon(), sx + 2, stripY + 2, 0.0F, 0.0F, HOTBAR_SLOT - 4, HOTBAR_SLOT - 4, HOTBAR_SLOT - 4, HOTBAR_SLOT - 4);
                RenderSystem.disableBlend();
            }
            int slotBorder = (this.selectedSkillId != null) ? (hov ? COLOR_GOLD : 0x99F2C94C)
                    : (hov ? 0xFFFFFFFF : (bound != null ? bound.tier().getColor() : 0x66586E8E));
            g.renderOutline(sx, stripY, HOTBAR_SLOT, HOTBAR_SLOT, slotBorder);
            drawMiniTag(g, ActiveSkillCatalog.SLOT_KEYS[s], sx + 2, stripY + 2, 0xCC1C1408, COLOR_GOLD);
        }

        super.render(g, mouseX, mouseY, partialTick);

        if (hoveredEntry != null) {
            boolean unlocked = PlayerActiveSkillData.isClientUnlocked(hoveredEntry.id());
            boolean canAfford = pts >= hoveredEntry.pointCost();
            yesman.epicfight.client.gui.ActiveSkillTooltip.renderCard(
                    g, this.font, this.width, this.height, mouseX, mouseY,
                    Minecraft.getInstance().player, hoveredEntry, unlocked, canAfford);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.scrollY = Mth.clamp(this.scrollY - (float) scrollY * 26.0F, 0.0F, this.maxScrollY);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int cw = cardW();
        int ch = cardH();
        int x0 = (this.width - cw) / 2;
        int y0 = (this.height - ch) / 2;

        if (button == 0 && inside(mouseX, mouseY, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE)) {
            playClick(1.0F);
            this.onClose();
            return true;
        }

        // Bottom hotbar strip clicks
        int stripY = slotStripY(y0, ch);
        int stripX = slotStripX(x0, cw);
        for (int s = 0; s < ActiveSkillCatalog.SLOT_COUNT; s++) {
            int sx = stripX + s * (HOTBAR_SLOT + HOTBAR_GAP);
            if (inside(mouseX, mouseY, sx, stripY, HOTBAR_SLOT, HOTBAR_SLOT)) {
                if (button == 1) {
                    EpicFightNetworkManager.sendToServer(new CPEquipActiveSkill(s, ""));
                    playClick(0.8F);
                    return true;
                }
                if (button == 0 && this.selectedSkillId != null) {
                    EpicFightNetworkManager.sendToServer(new CPEquipActiveSkill(s, this.selectedSkillId));
                    this.selectedSkillId = null;
                    playClick(1.1F);
                    return true;
                }
            }
        }

        // Tier-ordered scrollable grid clicks
        int vTop = viewTop(y0);
        int vBot = viewBottom(y0, ch);
        if (button == 0 && mouseY >= vTop && mouseY <= vBot) {
            List<ActiveSkillCatalog.Entry> list = ActiveSkillCatalog.allOrdered();
            int padX = 12;
            int innerW = cw - padX * 2 - 8;
            int cols = cols(innerW);
            int cellW = cellW(innerW, cols);
            int gx = x0 + padX;
            int cursorY = vTop + 2;
            ActiveSkillCatalog.Tier lastTier = null;
            int col = 0;
            int pts = PlayerActiveSkillData.getClientPoints();

            for (ActiveSkillCatalog.Entry entry : list) {
                if (entry.tier() != lastTier) {
                    if (col > 0) {
                        cursorY += CELL_H + CELL_GAP_Y;
                        col = 0;
                    }
                    if (lastTier != null) cursorY += 4;
                    lastTier = entry.tier();
                    cursorY += 17;
                }
                int cx = gx + col * (cellW + CELL_GAP_X);
                int cy = cursorY - Math.round(this.scrollY);
                if (inside(mouseX, mouseY, cx, cy, cellW, CELL_H)) {
                    if (PlayerActiveSkillData.isClientUnlocked(entry.id())) {
                        this.selectedSkillId = entry.id();
                        playClick(1.05F);
                    } else if (pts >= entry.pointCost()) {
                        EpicFightNetworkManager.sendToServer(new CPUnlockActiveSkill(entry.id()));
                        this.selectedSkillId = entry.id();
                        playClick(1.25F);
                    } else {
                        playClick(0.65F);
                    }
                    return true;
                }
                col++;
                if (col >= cols) {
                    col = 0;
                    cursorY += CELL_H + CELL_GAP_Y;
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.selectedSkillId != null) {
            int slot = switch (keyCode) {
                case GLFW.GLFW_KEY_Q -> 0;
                case GLFW.GLFW_KEY_E -> 1;
                case GLFW.GLFW_KEY_R -> 2;
                case GLFW.GLFW_KEY_T -> 3;
                case GLFW.GLFW_KEY_G -> 4;
                default -> -1;
            };
            if (slot >= 0) {
                EpicFightNetworkManager.sendToServer(new CPEquipActiveSkill(slot, this.selectedSkillId));
                this.selectedSkillId = null;
                playClick(1.1F);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void drawPill(GuiGraphics g, int x, int y, int w, int h, int bg, int border, String text, int color, float scale) {
        g.fill(x, y, x + w, y + h, bg);
        g.renderOutline(x, y, w, h, border);
        drawScaledCentered(g, text, x + w / 2, y + 4, color, scale);
    }

    private void drawMiniTag(GuiGraphics g, String text, int x, int y, int bg, int color) {
        int tw = Math.round(this.font.width(text) * 0.56F) + 4;
        g.fill(x, y, x + tw, y + 8, bg);
        drawScaledLeft(g, text, x + 2, y + 2, color, 0.56F);
    }

    private static void playClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.55F));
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
