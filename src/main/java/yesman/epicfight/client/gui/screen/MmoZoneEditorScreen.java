package yesman.epicfight.client.gui.screen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import yesman.epicfight.client.zone.MmoZoneClientCache;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPMmoZoneAction;
import yesman.epicfight.world.zone.MmoZone;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Crisp dark-slate Admin Polygon Zone Editor (no MC 1.21.1 blur shader).
 * Lets admins create/edit concave multi-corner zones (cities, quest hubs, PK arenas),
 * toggle SAFE rules (No Skills, No Weapons, No PvP, No Mobs), and configure Town Respawn Points.
 */
public class MmoZoneEditorScreen extends Screen {
    private MmoZone editing;
    private int px, py, pw, ph;
    private int listScroll = 0;

    private EditBox nameBox, minYBox, maxYBox;
    private Button typeBtn, noSkillsBtn, noWeaponsBtn, noPvpBtn, noMobsBtn, defRespawnBtn;

    private int listX, listY, listW, listH;
    private static final int ROW_H = 22;

    public MmoZoneEditorScreen() {
        super(Component.literal("MMO Zone Editor"));
        startNewDraftZone();
    }

    private void startNewDraftZone() {
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation dim = mc.level != null ? mc.level.dimension().location() : ResourceLocation.withDefaultNamespace("overworld");
        MmoZone z = new MmoZone(UUID.randomUUID().toString().substring(0, 8), "Starting Town", dim);
        z.applyTypeDefaults(MmoZone.ZoneType.SAFE);
        z.vertices = new ArrayList<>(MmoZoneClientCache.DRAFT_VERTICES);
        if (!z.vertices.isEmpty()) {
            int minPy = z.vertices.stream().mapToInt(BlockPos::getY).min().orElse(60);
            int maxPy = z.vertices.stream().mapToInt(BlockPos::getY).max().orElse(100);
            z.minY = Math.max(-64, minPy - 6);
            z.maxY = Math.min(320, maxPy + 24);
        }
        this.editing = z;
    }

    private void loadZoneForEdit(MmoZone src) {
        this.editing = MmoZone.fromTag(src.toTag());
        syncFormFromEditing();
    }

    private void syncFormFromEditing() {
        if (this.nameBox != null) this.nameBox.setValue(this.editing.name);
        if (this.minYBox != null) this.minYBox.setValue(String.valueOf(this.editing.minY));
        if (this.maxYBox != null) this.maxYBox.setValue(String.valueOf(this.editing.maxY));
        refreshToggleLabels();
    }

    private void refreshToggleLabels() {
        if (this.typeBtn != null) this.typeBtn.setMessage(Component.literal("Type: " + this.editing.type.tag).withStyle(this.editing.type.chatColor));
        if (this.noSkillsBtn != null) this.noSkillsBtn.setMessage(toggleLabel("No Skills", this.editing.noSkills));
        if (this.noWeaponsBtn != null) this.noWeaponsBtn.setMessage(toggleLabel("No Weapons", this.editing.noWeapons));
        if (this.noPvpBtn != null) this.noPvpBtn.setMessage(toggleLabel("No PvP", this.editing.noPvp));
        if (this.noMobsBtn != null) this.noMobsBtn.setMessage(toggleLabel("No Mobs", this.editing.noMobs));
        if (this.defRespawnBtn != null) this.defRespawnBtn.setMessage(toggleLabel("Default Respawn", this.editing.defaultRespawn));
    }

    private static Component toggleLabel(String label, boolean on) {
        return Component.literal(label + ": " + (on ? "ON" : "OFF"))
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY);
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.pw = Math.min(500, this.width - 16);
        this.ph = Math.min(280, this.height - 16);
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - this.ph) / 2;

        // Left column: saved zones list
        this.listX = this.px + 10;
        this.listY = this.py + 46;
        this.listW = 172;
        this.listH = this.ph - 84;

        this.addRenderableWidget(Button.builder(Component.literal("+ New Zone"), b -> {
            startNewDraftZone();
            syncFormFromEditing();
        }).bounds(this.listX, this.listY + this.listH + 4, 84, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal(MmoZoneClientCache.showAllZones ? "Hide" : "Show"), b -> {
            MmoZoneClientCache.showAllZones = !MmoZoneClientCache.showAllZones;
            b.setMessage(Component.literal(MmoZoneClientCache.showAllZones ? "Hide" : "Show"));
        }).bounds(this.listX + 88, this.listY + this.listH + 4, 84, 18).build());

        // Right column: editor form
        int fx = this.listX + this.listW + 14;
        int fw = this.px + this.pw - 10 - fx;
        int fy = this.py + 38;

        this.nameBox = new EditBox(this.font, fx + 44, fy, fw - 44, 16, Component.literal("Name"));
        this.nameBox.setMaxLength(32);
        this.nameBox.setValue(this.editing.name);
        this.nameBox.setResponder(s -> this.editing.name = s);
        this.addRenderableWidget(this.nameBox);

        this.typeBtn = Button.builder(Component.literal("Type"), b -> {
            this.editing.applyTypeDefaults(this.editing.type.next());
            refreshToggleLabels();
        }).bounds(fx, fy + 22, 102, 18).build();
        this.addRenderableWidget(this.typeBtn);

        this.minYBox = new EditBox(this.font, fx + 138, fy + 23, 44, 16, Component.literal("MinY"));
        this.minYBox.setValue(String.valueOf(this.editing.minY));
        this.minYBox.setResponder(s -> { try { this.editing.minY = Mth.clamp(Integer.parseInt(s), -64, 320); } catch (Exception ignored) {} });
        this.addRenderableWidget(this.minYBox);

        this.maxYBox = new EditBox(this.font, fx + 220, fy + 23, 44, 16, Component.literal("MaxY"));
        this.maxYBox.setValue(String.valueOf(this.editing.maxY));
        this.maxYBox.setResponder(s -> { try { this.editing.maxY = Mth.clamp(Integer.parseInt(s), -64, 320); } catch (Exception ignored) {} });
        this.addRenderableWidget(this.maxYBox);

        // Rule toggles (2x2 grid)
        int bw = (fw - 6) / 2;
        this.noSkillsBtn = Button.builder(Component.empty(), b -> { this.editing.noSkills = !this.editing.noSkills; refreshToggleLabels(); })
                .bounds(fx, fy + 48, bw, 18).build();
        this.noWeaponsBtn = Button.builder(Component.empty(), b -> { this.editing.noWeapons = !this.editing.noWeapons; refreshToggleLabels(); })
                .bounds(fx + bw + 6, fy + 48, bw, 18).build();
        this.noPvpBtn = Button.builder(Component.empty(), b -> { this.editing.noPvp = !this.editing.noPvp; refreshToggleLabels(); })
                .bounds(fx, fy + 70, bw, 18).build();
        this.noMobsBtn = Button.builder(Component.empty(), b -> { this.editing.noMobs = !this.editing.noMobs; refreshToggleLabels(); })
                .bounds(fx + bw + 6, fy + 70, bw, 18).build();
        this.addRenderableWidget(this.noSkillsBtn);
        this.addRenderableWidget(this.noWeaponsBtn);
        this.addRenderableWidget(this.noPvpBtn);
        this.addRenderableWidget(this.noMobsBtn);

        // Spawn point controls
        this.addRenderableWidget(Button.builder(Component.literal("Set Spawn Here"), b -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                this.editing.hasSpawnPoint = true;
                this.editing.spawnX = mc.player.getX();
                this.editing.spawnY = mc.player.getY();
                this.editing.spawnZ = mc.player.getZ();
                this.editing.spawnYaw = mc.player.getYRot();
                mc.player.displayClientMessage(Component.literal("Spawn point captured! Click Save.").withStyle(ChatFormatting.AQUA), true);
            }
        }).bounds(fx, fy + 98, bw, 18).build());

        this.defRespawnBtn = Button.builder(Component.empty(), b -> {
            this.editing.defaultRespawn = !this.editing.defaultRespawn;
            refreshToggleLabels();
        }).bounds(fx + bw + 6, fy + 98, bw, 18).build();
        this.addRenderableWidget(this.defRespawnBtn);

        // Draft corner controls
        int vbw = (fw - 8) / 3;
        this.addRenderableWidget(Button.builder(Component.literal("+ Here"), b -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                BlockPos here = mc.player.blockPosition().below();
                this.editing.vertices.add(here);
                MmoZoneClientCache.DRAFT_VERTICES.add(here);
            }
        }).bounds(fx, fy + 136, vbw, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("Undo Pt"), b -> {
            if (!this.editing.vertices.isEmpty()) this.editing.vertices.remove(this.editing.vertices.size() - 1);
            MmoZoneClientCache.undoDraftVertex();
        }).bounds(fx + vbw + 4, fy + 136, vbw, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("Clear Pts"), b -> {
            this.editing.vertices.clear();
            MmoZoneClientCache.clearDraft();
        }).bounds(fx + (vbw + 4) * 2, fy + 136, vbw, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("Use Draft"), b -> {
            this.editing.vertices = new ArrayList<>(MmoZoneClientCache.DRAFT_VERTICES);
        }).bounds(fx, fy + 158, bw, 18).build());

        // Footer actions
        int footY = this.py + this.ph - 26;
        this.addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), b -> {
            CompoundTag t = new CompoundTag();
            t.putString("Id", this.editing.id);
            EpicFightNetworkManager.sendToServer(new CPMmoZoneAction(CPMmoZoneAction.ACTION_DELETE, t));
            startNewDraftZone();
            syncFormFromEditing();
        }).bounds(fx, footY, 64, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("Close"), b -> this.onClose())
                .bounds(this.px + this.pw - 130, footY, 56, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("Save").withStyle(ChatFormatting.GREEN), b -> {
            if (this.editing.vertices.size() < 3) {
                if (this.minecraft != null && this.minecraft.player != null) {
                    this.minecraft.player.displayClientMessage(Component.literal("Add at least 3 corner points first!").withStyle(ChatFormatting.RED), true);
                }
                return;
            }
            EpicFightNetworkManager.sendToServer(new CPMmoZoneAction(CPMmoZoneAction.ACTION_SAVE, this.editing.toTag()));
            MmoZoneClientCache.clearDraft();
            this.onClose();
        }).bounds(this.px + this.pw - 68, footY, 58, 18).build());

        refreshToggleLabels();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        // No-op: prevent MC 1.21.1 blur shader
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        g.fill(0, 0, this.width, this.height, 0x66000000);

        // Main panel
        g.fill(this.px, this.py, this.px + this.pw, this.py + this.ph, 0xF2151821);
        g.renderOutline(this.px, this.py, this.pw, this.ph, this.editing.type.argb);

        // Header
        g.fill(this.px + 1, this.py + 1, this.px + this.pw - 1, this.py + 28, 0xFF1F2433);
        g.drawString(this.font, "MMO Polygon Zone Editor", this.px + 10, this.py + 10, 0xFFFDE68A, true);
        g.drawString(this.font, "Saved: " + MmoZoneClientCache.ZONES.size() + "  |  Draft pts: " + MmoZoneClientCache.DRAFT_VERTICES.size(),
                this.px + this.pw - 175, this.py + 10, 0xFF94A3B8, false);

        // Left list
        g.drawString(this.font, "Zones", this.listX, this.py + 35, 0xFFCBD5E1, false);
        g.fill(this.listX, this.listY, this.listX + this.listW, this.listY + this.listH, 0xFF0E1118);
        g.renderOutline(this.listX, this.listY, this.listW, this.listH, 0xFF334155);

        int visible = Math.max(1, this.listH / ROW_H);
        int maxScroll = Math.max(0, MmoZoneClientCache.ZONES.size() - visible);
        this.listScroll = Mth.clamp(this.listScroll, 0, maxScroll);
        for (int i = 0; i < visible && (i + this.listScroll) < MmoZoneClientCache.ZONES.size(); i++) {
            MmoZone z = MmoZoneClientCache.ZONES.get(i + this.listScroll);
            int ry = this.listY + 2 + i * ROW_H;
            boolean sel = z.id.equals(this.editing.id);
            g.fill(this.listX + 2, ry, this.listX + this.listW - 2, ry + ROW_H - 2, sel ? 0xFF28344B : 0xFF161B26);
            String label = z.name;
            if (this.font.width(label) > 106) label = this.font.plainSubstrByWidth(label, 100) + "..";
            g.drawString(this.font, label, this.listX + 5, ry + 6, z.type.argb, false);
            drawMiniBtn(g, this.listX + this.listW - 38, ry + 3, 20, 14, "TP", 0xFF1E3A5F, mouseX, mouseY);
            drawMiniBtn(g, this.listX + this.listW - 16, ry + 3, 13, 14, "x", 0xFF7F1D1D, mouseX, mouseY);
        }

        // Divider + right labels
        int fx = this.listX + this.listW + 14;
        int fy = this.py + 38;
        g.fill(fx - 7, this.py + 32, fx - 6, this.py + this.ph - 10, 0xFF2E3548);
        g.drawString(this.font, "Name:", fx, fy + 4, 0xFFE2E8F0, false);
        g.drawString(this.font, "MinY:", fx + 108, fy + 27, 0xFFCBD5E1, false);
        g.drawString(this.font, "MaxY:", fx + 188, fy + 27, 0xFFCBD5E1, false);

        String spInfo = this.editing.hasSpawnPoint
                ? String.format("Spawn: %.1f, %.1f, %.1f", this.editing.spawnX, this.editing.spawnY, this.editing.spawnZ)
                : "Spawn: (not set)";
        g.drawString(this.font, spInfo, fx, fy + 121, 0xFF38BDF8, false);
        g.drawString(this.font, "Corners: " + this.editing.vertices.size() + " (min 3)", fx + 148, fy + 163, 0xFFFDE68A, false);

        super.render(g, mouseX, mouseY, partialTicks);
    }

    private void drawMiniBtn(GuiGraphics g, int x, int y, int w, int h, String txt, int color, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hov ? 0xFF475569 : color);
        g.renderOutline(x, y, w, h, 0xFF64748B);
        g.drawCenteredString(this.font, txt, x + w / 2, y + 3, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (mx >= this.listX && mx <= this.listX + this.listW && my >= this.listY && my <= this.listY + this.listH) {
            int visible = Math.max(1, this.listH / ROW_H);
            for (int i = 0; i < visible && (i + this.listScroll) < MmoZoneClientCache.ZONES.size(); i++) {
                MmoZone z = MmoZoneClientCache.ZONES.get(i + this.listScroll);
                int ry = this.listY + 2 + i * ROW_H;
                if (mx >= this.listX + this.listW - 38 && mx < this.listX + this.listW - 18 && my >= ry + 3 && my < ry + 17) {
                    CompoundTag t = new CompoundTag();
                    t.putString("Id", z.id);
                    EpicFightNetworkManager.sendToServer(new CPMmoZoneAction(CPMmoZoneAction.ACTION_TP, t));
                    this.onClose();
                    return true;
                }
                if (mx >= this.listX + this.listW - 16 && mx < this.listX + this.listW - 3 && my >= ry + 3 && my < ry + 17) {
                    CompoundTag t = new CompoundTag();
                    t.putString("Id", z.id);
                    EpicFightNetworkManager.sendToServer(new CPMmoZoneAction(CPMmoZoneAction.ACTION_DELETE, t));
                    return true;
                }
                if (my >= ry && my < ry + ROW_H) {
                    loadZoneForEdit(z);
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, btn);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (mx >= this.listX && mx <= this.listX + this.listW && my >= this.listY && my <= this.listY + this.listH) {
            this.listScroll = Math.max(0, this.listScroll + (sy > 0 ? -1 : 1));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
