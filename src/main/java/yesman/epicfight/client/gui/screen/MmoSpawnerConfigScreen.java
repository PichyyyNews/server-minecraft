package yesman.epicfight.client.gui.screen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPMmoSpawnerAction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Admin-only dark-slate configuration panel for MMO Mob Spawner blocks.
 * Every numeric setting is directly typeable (+ stepper buttons), and each mob in the pool
 * supports an editable per-mob fixed Count/Qty (0 = auto weighted pool, 1+ = exact quota)
 * as well as an editable Weight.
 */
public class MmoSpawnerConfigScreen extends Screen {
    private static class PoolEntry {
        String entityId;
        int weight;
        int count; // 0 = auto weighted pool, 1..50 = exact quota for this mob
        PoolEntry(String entityId, int weight, int count) {
            this.entityId = entityId;
            this.weight = Math.max(1, weight);
            this.count = Math.max(0, count);
        }
    }

    private final BlockPos pos;
    private boolean enabled;
    private int spawnRadius;
    private int leashRadius;
    private int activationRange;
    private int respawnSeconds;
    private int maxAlive;
    private int minLevel;
    private int maxLevel;
    private int aliveCount;
    private int respawnTimerTicks;
    private final List<PoolEntry> entries = new ArrayList<>();

    // UI layout metrics
    private int px, py, pw, ph;
    private int poolScroll = 0;
    private boolean pickerOpen = false;
    private int pickerScroll = 0;
    private EditBox pickerSearch;
    private final List<String> allMonsterIds = new ArrayList<>();
    private final List<String> filteredMonsterIds = new ArrayList<>();

    // Directly editable numeric boxes on the left column
    private EditBox boxSpawnRadius, boxLeashRadius, boxActiveRange, boxRespawnSec, boxMaxAlive, boxMinLv, boxMaxLv;
    private boolean syncingBoxes = false;

    // Inline editing inside pool rows (row index + field: 0 = Qty/Count, 1 = Weight)
    private int editRow = -1;
    private int editField = -1;
    private String editBuffer = "";

    private int listX, listY, listW, listH;
    private static final int ROW_H = 22;

    public MmoSpawnerConfigScreen(BlockPos pos, CompoundTag data) {
        super(Component.literal("MMO Mob Spawner"));
        this.pos = pos;
        loadFromTag(data);
        buildMonsterCatalog();
    }

    private void loadFromTag(CompoundTag tag) {
        this.enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        this.spawnRadius = Mth.clamp((int) Math.round(tag.contains("SpawnRadius") ? tag.getDouble("SpawnRadius") : 6.0D), 1, 32);
        this.leashRadius = Mth.clamp((int) Math.round(tag.contains("LeashRadius") ? tag.getDouble("LeashRadius") : 20.0D), 4, 64);
        this.activationRange = Mth.clamp((int) Math.round(tag.contains("ActivationRange") ? tag.getDouble("ActivationRange") : 48.0D), 12, 96);
        this.respawnSeconds = Mth.clamp(tag.contains("RespawnSeconds") ? tag.getInt("RespawnSeconds") : 15, 1, 600);
        this.maxAlive = Mth.clamp(tag.contains("MaxAlive") ? tag.getInt("MaxAlive") : 3, 1, 50);
        this.minLevel = Mth.clamp(tag.contains("MinLevel") ? tag.getInt("MinLevel") : 1, 1, 100);
        this.maxLevel = Mth.clamp(tag.contains("MaxLevel") ? tag.getInt("MaxLevel") : 5, 1, 100);
        this.aliveCount = tag.getInt("AliveCount");
        this.respawnTimerTicks = tag.getInt("RespawnTimer");
        this.entries.clear();
        if (tag.contains("Entries", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Entries", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag et = list.getCompound(i);
                String id = et.getString("Id");
                int w = et.getInt("Weight");
                int c = et.contains("Count") ? et.getInt("Count") : 0;
                if (!id.isEmpty()) this.entries.add(new PoolEntry(id, Math.max(1, w), Math.max(0, c)));
            }
        }
    }

    private int computeEffectiveMax() {
        int quotaSum = 0;
        boolean hasAuto = false;
        for (PoolEntry e : this.entries) {
            if (e.count > 0) quotaSum += e.count;
            else hasAuto = true;
        }
        if (hasAuto) return Math.max(this.maxAlive, quotaSum);
        return quotaSum > 0 ? quotaSum : this.maxAlive;
    }

    private CompoundTag toConfigTag() {
        commitInlineEdit();
        int loLv = Math.min(this.minLevel, this.maxLevel);
        int hiLv = Math.max(this.minLevel, this.maxLevel);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Enabled", this.enabled);
        tag.putDouble("SpawnRadius", this.spawnRadius);
        tag.putDouble("LeashRadius", Math.max(this.leashRadius, this.spawnRadius + 1));
        tag.putDouble("ActivationRange", this.activationRange);
        tag.putInt("RespawnSeconds", this.respawnSeconds);
        tag.putInt("MaxAlive", this.maxAlive);
        tag.putInt("MinLevel", loLv);
        tag.putInt("MaxLevel", hiLv);
        ListTag list = new ListTag();
        for (PoolEntry e : this.entries) {
            CompoundTag et = new CompoundTag();
            et.putString("Id", e.entityId);
            et.putInt("Weight", Math.max(1, e.weight));
            et.putInt("Count", Math.max(0, e.count));
            list.add(et);
        }
        tag.put("Entries", list);
        return tag;
    }

    private void buildMonsterCatalog() {
        this.allMonsterIds.clear();
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            EntityType<?> t = entry.getValue();
            ResourceLocation id = entry.getKey().location();
            if (t.getCategory() == MobCategory.MONSTER || id.getNamespace().equals("epicfight")) {
                String path = id.getPath();
                if (path.contains("dummy") || path.contains("breath") || path.contains("orb")
                        || path.contains("indicator") || path.contains("collision")
                        || path.contains("star") || path.contains("ghost")) {
                    continue;
                }
                this.allMonsterIds.add(id.toString());
            }
        }
        this.allMonsterIds.sort(Comparator.comparing((String s) -> !s.startsWith("epicfight:"))
                .thenComparing(s -> !s.contains("skeleton"))
                .thenComparing(s -> s));
        applyPickerFilter("");
    }

    private void applyPickerFilter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        this.filteredMonsterIds.clear();
        for (String id : this.allMonsterIds) {
            String pretty = prettyMobName(id).toLowerCase(Locale.ROOT);
            if (q.isEmpty() || id.toLowerCase(Locale.ROOT).contains(q) || pretty.contains(q)) {
                this.filteredMonsterIds.add(id);
            }
        }
        this.pickerScroll = 0;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.pw = Math.min(520, this.width - 16);
        this.ph = Math.min(282, this.height - 16);
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - this.ph) / 2;

        int leftW = 198;
        int leftX = this.px + 10;
        int startY = this.py + 36;
        int rowStep = 24;

        // ON / OFF header button
        this.addRenderableWidget(Button.builder(Component.literal(this.enabled ? "ON" : "OFF"), b -> {
            this.enabled = !this.enabled;
            b.setMessage(Component.literal(this.enabled ? "ON" : "OFF"));
        }).bounds(this.px + this.pw - 56, this.py + 8, 46, 18).build());

        // Left column editable numeric boxes + steppers
        this.boxSpawnRadius = addNumericRow(leftX, startY + rowStep * 0, leftW, this.spawnRadius, 1, 32, 1, v -> this.spawnRadius = v);
        this.boxLeashRadius = addNumericRow(leftX, startY + rowStep * 1, leftW, this.leashRadius, 4, 64, 2, v -> this.leashRadius = v);
        this.boxActiveRange = addNumericRow(leftX, startY + rowStep * 2, leftW, this.activationRange, 12, 96, 4, v -> this.activationRange = v);
        this.boxRespawnSec  = addNumericRow(leftX, startY + rowStep * 3, leftW, this.respawnSeconds, 1, 600, 1, v -> this.respawnSeconds = v);
        this.boxMaxAlive    = addNumericRow(leftX, startY + rowStep * 4, leftW, this.maxAlive, 1, 50, 1, v -> this.maxAlive = v);
        this.boxMinLv       = addNumericRow(leftX, startY + rowStep * 5, leftW, this.minLevel, 1, 100, 1, v -> this.minLevel = v);
        this.boxMaxLv       = addNumericRow(leftX, startY + rowStep * 6, leftW, this.maxLevel, 1, 100, 1, v -> this.maxLevel = v);

        // Preset button under steppers
        this.addRenderableWidget(Button.builder(Component.literal("Preset: Skeleton 1-5"), b -> {
            commitInlineEdit();
            this.entries.clear();
            this.entries.add(new PoolEntry("epicfight:hytale_skeleton_zombie", 30, 0));
            this.entries.add(new PoolEntry("epicfight:skeleton_fighter", 25, 0));
            this.entries.add(new PoolEntry("epicfight:skeleton_greatsword", 12, 0));
            this.entries.add(new PoolEntry("epicfight:skeleton_shield", 15, 0));
            this.entries.add(new PoolEntry("epicfight:skeleton_archer", 15, 0));
            this.entries.add(new PoolEntry("epicfight:skeleton_mage", 8, 0));
            this.minLevel = 1;
            this.maxLevel = 5;
            setBoxValue(this.boxMinLv, 1);
            setBoxValue(this.boxMaxLv, 5);
            this.poolScroll = 0;
        }).bounds(leftX, startY + rowStep * 7 + 4, leftW, 18).build());

        // Right column pool list bounds
        this.listX = leftX + leftW + 14;
        this.listY = startY + 14;
        this.listW = this.px + this.pw - 10 - this.listX;
        this.listH = this.ph - 88 - 14;

        // Add mob picker toggle
        this.addRenderableWidget(Button.builder(Component.literal("+ Add Mob"), b -> {
            commitInlineEdit();
            this.pickerOpen = !this.pickerOpen;
            if (this.pickerSearch != null) {
                this.pickerSearch.visible = this.pickerOpen;
                this.pickerSearch.setFocused(this.pickerOpen);
            }
        }).bounds(this.listX, this.listY + this.listH + 4, 80, 18).build());

        // Search box inside picker overlay
        this.pickerSearch = new EditBox(this.font, this.listX + 4, this.listY + 4, this.listW - 8, 16, Component.literal("Search"));
        this.pickerSearch.setHint(Component.literal("Search mob..."));
        this.pickerSearch.setResponder(this::applyPickerFilter);
        this.pickerSearch.visible = this.pickerOpen;
        this.addRenderableWidget(this.pickerSearch);

        // Footer buttons
        int footY = this.py + this.ph - 26;
        this.addRenderableWidget(Button.builder(Component.literal("Recall"), b -> sendAction(CPMmoSpawnerAction.ACTION_RECALL))
                .bounds(this.px + 10, footY, 50, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("Clear"), b -> sendAction(CPMmoSpawnerAction.ACTION_CLEAR))
                .bounds(this.px + 64, footY, 44, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("Spawn +1"), b -> sendAction(CPMmoSpawnerAction.ACTION_FORCE_SPAWN))
                .bounds(this.px + 112, footY, 60, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), b -> {
            EpicFightNetworkManager.sendToServer(new CPMmoSpawnerAction(this.pos, CPMmoSpawnerAction.ACTION_DELETE, new CompoundTag()));
            this.onClose();
        }).bounds(this.px + 176, footY, 50, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
                .bounds(this.px + this.pw - 122, footY, 52, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            EpicFightNetworkManager.sendToServer(new CPMmoSpawnerAction(this.pos, CPMmoSpawnerAction.ACTION_SAVE, toConfigTag()));
            this.onClose();
        }).bounds(this.px + this.pw - 66, footY, 56, 18).build());
    }

    private EditBox addNumericRow(int x, int y, int w, int initial, int min, int max, int step, java.util.function.IntConsumer setter) {
        int boxW = 36;
        int boxX = x + w - 42 - boxW - 2;
        EditBox box = new EditBox(this.font, boxX, y + 1, boxW, 16, Component.empty());
        box.setMaxLength(4);
        box.setFilter(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        box.setValue(String.valueOf(initial));
        box.setResponder(s -> {
            if (this.syncingBoxes || s.isEmpty()) return;
            try {
                int val = Mth.clamp(Integer.parseInt(s), min, max);
                setter.accept(val);
            } catch (NumberFormatException ignored) {}
        });
        this.addRenderableWidget(box);

        this.addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            int cur = parseBoxOr(box, initial);
            int next = Mth.clamp(cur - (hasShiftDown() ? step * 5 : step), min, max);
            setter.accept(next);
            setBoxValue(box, next);
        }).bounds(x + w - 40, y, 18, 18).build());

        this.addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            int cur = parseBoxOr(box, initial);
            int next = Mth.clamp(cur + (hasShiftDown() ? step * 5 : step), min, max);
            setter.accept(next);
            setBoxValue(box, next);
        }).bounds(x + w - 20, y, 18, 18).build());

        return box;
    }

    private void setBoxValue(EditBox box, int value) {
        if (box == null) return;
        this.syncingBoxes = true;
        box.setValue(String.valueOf(value));
        this.syncingBoxes = false;
    }

    private static int parseBoxOr(EditBox box, int fallback) {
        try {
            return Integer.parseInt(box.getValue());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void sendAction(int action) {
        EpicFightNetworkManager.sendToServer(new CPMmoSpawnerAction(this.pos, action, toConfigTag()));
    }

    private void commitInlineEdit() {
        if (this.editRow >= 0 && this.editRow < this.entries.size()) {
            PoolEntry e = this.entries.get(this.editRow);
            if (!this.editBuffer.isEmpty()) {
                try {
                    int val = Integer.parseInt(this.editBuffer);
                    if (this.editField == 0) {
                        e.count = Mth.clamp(val, 0, 50);
                    } else if (this.editField == 1) {
                        e.weight = Mth.clamp(val, 1, 1000);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        this.editRow = -1;
        this.editField = -1;
        this.editBuffer = "";
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        // No-op: backdrop is drawn once at top of render() without MC 1.21.1 blur shader
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        g.fill(0, 0, this.width, this.height, 0x66000000);

        // Main panel
        g.fill(this.px, this.py, this.px + this.pw, this.py + this.ph, 0xF2151821);
        g.renderOutline(this.px, this.py, this.pw, this.ph, this.enabled ? 0xFF2DD4BF : 0xFF64748B);

        // Header bar
        g.fill(this.px + 1, this.py + 1, this.px + this.pw - 1, this.py + 30, 0xFF1F2433);
        g.drawString(this.font, "MMO Mob Spawner", this.px + 10, this.py + 8, 0xFFFDE68A, true);
        int effMax = computeEffectiveMax();
        int nextSec = Math.max(0, (this.respawnTimerTicks + 19) / 20);
        String sub = this.pos.toShortString() + "  |  Alive " + this.aliveCount + "/" + effMax
                + (this.aliveCount < effMax ? "  |  Next " + nextSec + "s" : "  |  FULL");
        g.drawString(this.font, sub, this.px + 10, this.py + 19, 0xFF94A3B8, false);

        // Left column labels
        int leftX = this.px + 10;
        int startY = this.py + 36;
        int rowStep = 24;
        g.drawString(this.font, "Spawn Radius (m)", leftX, startY + rowStep * 0 + 5, 0xFFE2E8F0, false);
        g.drawString(this.font, "Leash / Follow (m)", leftX, startY + rowStep * 1 + 5, 0xFFE2E8F0, false);
        g.drawString(this.font, "Active Range (m)", leftX, startY + rowStep * 2 + 5, 0xFFE2E8F0, false);
        g.drawString(this.font, "Respawn (s/mob)", leftX, startY + rowStep * 3 + 5, 0xFFE2E8F0, false);
        g.drawString(this.font, "Max Alive (auto)", leftX, startY + rowStep * 4 + 5, 0xFFE2E8F0, false);
        g.drawString(this.font, "Level Min", leftX, startY + rowStep * 5 + 5, 0xFFE2E8F0, false);
        g.drawString(this.font, "Level Max", leftX, startY + rowStep * 6 + 5, 0xFFE2E8F0, false);

        // Divider line
        g.fill(this.listX - 7, this.py + 34, this.listX - 6, this.py + this.ph - 32, 0xFF2E3548);

        // Column headers for pool list
        int bxDel = this.listX + this.listW - 18;
        int pctX = bxDel - 32;
        int wtX = pctX - 36;
        int qtyX = wtX - 34;

        g.drawString(this.font, "Monster Pool (" + this.entries.size() + ")", this.listX, startY + 2, 0xFFCBD5E1, false);
        g.drawString(this.font, "Qty", qtyX + 4, startY + 2, 0xFF34D399, false);
        g.drawString(this.font, "Wt", wtX + 8, startY + 2, 0xFFFDE68A, false);
        g.drawString(this.font, "%", pctX + 10, startY + 2, 0xFF94A3B8, false);

        // Pool container box
        g.fill(this.listX, this.listY, this.listX + this.listW, this.listY + this.listH, 0xFF0E1118);
        g.renderOutline(this.listX, this.listY, this.listW, this.listH, 0xFF334155);

        if (!this.pickerOpen) {
            renderPoolRows(g, mouseX, mouseY, qtyX, wtX, pctX, bxDel);
        } else {
            renderPickerOverlay(g, mouseX, mouseY);
        }

        // Tiny help hint next to + Add Mob
        g.drawString(this.font, "Qty: 0=Auto, 1+=Exact • Click to type", this.listX + 86, this.listY + this.listH + 9, 0xFF64748B, false);

        super.render(g, mouseX, mouseY, partialTicks);
    }

    private void renderPoolRows(GuiGraphics g, int mouseX, int mouseY, int qtyX, int wtX, int pctX, int bxDel) {
        int visible = Math.max(1, this.listH / ROW_H);
        int maxScroll = Math.max(0, this.entries.size() - visible);
        this.poolScroll = Mth.clamp(this.poolScroll, 0, maxScroll);

        int autoTotalWeight = 0;
        for (PoolEntry e : this.entries) {
            if (e.count == 0) autoTotalWeight += Math.max(1, e.weight);
        }

        if (this.entries.isEmpty()) {
            g.drawCenteredString(this.font, "(Empty — click + Add Mob)", this.listX + this.listW / 2, this.listY + this.listH / 2 - 4, 0xFF64748B);
            return;
        }

        boolean blink = (System.currentTimeMillis() / 450L) % 2L == 0L;

        for (int i = 0; i < visible && (i + this.poolScroll) < this.entries.size(); i++) {
            int idx = i + this.poolScroll;
            PoolEntry e = this.entries.get(idx);
            int ry = this.listY + 2 + i * ROW_H;
            int bg = (i % 2 == 0) ? 0xFF171C28 : 0xFF131722;
            g.fill(this.listX + 2, ry, this.listX + this.listW - 2, ry + ROW_H - 2, bg);

            // Mob name
            String name = prettyMobName(e.entityId);
            int maxNameW = Math.max(40, qtyX - (this.listX + 6) - 6);
            if (this.font.width(name) > maxNameW) {
                name = this.font.plainSubstrByWidth(name, maxNameW - 6) + "..";
            }
            g.drawString(this.font, name, this.listX + 6, ry + 6, 0xFFF1F5F9, false);

            // Inline editable Qty box
            boolean editingQty = (this.editRow == idx && this.editField == 0);
            String qtyStr = editingQty ? (this.editBuffer + (blink ? "_" : "")) : String.valueOf(e.count);
            drawInlineBox(g, qtyX, ry + 3, 28, 14, qtyStr, editingQty, e.count > 0 ? 0xFF34D399 : 0xFF64748B);

            // Inline editable Weight box
            boolean editingWt = (this.editRow == idx && this.editField == 1);
            String wtStr = editingWt ? (this.editBuffer + (blink ? "_" : "")) : String.valueOf(e.weight);
            drawInlineBox(g, wtX, ry + 3, 30, 14, wtStr, editingWt, e.count > 0 ? 0xFF64748B : 0xFFFDE68A);

            // Share % or FIX badge
            if (e.count > 0) {
                g.drawCenteredString(this.font, "FIX", pctX + 14, ry + 6, 0xFF34D399);
            } else {
                int pct = autoTotalWeight > 0 ? Math.round(e.weight * 100.0F / autoTotalWeight) : 0;
                g.drawCenteredString(this.font, pct + "%", pctX + 14, ry + 6, 0xFFCBD5E1);
            }

            // Delete row button
            drawMiniBtn(g, bxDel, ry + 3, 14, 14, "x", 0xFF7F1D1D, mouseX, mouseY);
        }

        if (maxScroll > 0) {
            int barH = Math.max(18, (int) (this.listH * (visible / (float) this.entries.size())));
            int barY = this.listY + (int) ((this.listH - barH) * (this.poolScroll / (float) maxScroll));
            g.fill(this.listX + this.listW - 3, barY, this.listX + this.listW - 1, barY + barH, 0xFF475569);
        }
    }

    private void drawInlineBox(GuiGraphics g, int x, int y, int w, int h, String txt, boolean focused, int textColor) {
        g.fill(x, y, x + w, y + h, focused ? 0xFF0A0D14 : 0xFF10141E);
        g.renderOutline(x, y, w, h, focused ? 0xFF38BDF8 : 0xFF334155);
        g.drawCenteredString(this.font, txt, x + w / 2, y + 3, focused ? 0xFFFFFFFF : textColor);
    }

    private void renderPickerOverlay(GuiGraphics g, int mouseX, int mouseY) {
        int top = this.listY + 24;
        int availH = this.listH - 26;
        int rowH = 18;
        int visible = Math.max(1, availH / rowH);
        int maxScroll = Math.max(0, this.filteredMonsterIds.size() - visible);
        this.pickerScroll = Mth.clamp(this.pickerScroll, 0, maxScroll);

        for (int i = 0; i < visible && (i + this.pickerScroll) < this.filteredMonsterIds.size(); i++) {
            String id = this.filteredMonsterIds.get(i + this.pickerScroll);
            int ry = top + i * rowH;
            boolean hovered = mouseX >= this.listX + 2 && mouseX <= this.listX + this.listW - 2
                    && mouseY >= ry && mouseY < ry + rowH;
            g.fill(this.listX + 2, ry, this.listX + this.listW - 2, ry + rowH - 1, hovered ? 0xFF28344B : 0xFF141925);
            String label = prettyMobName(id);
            int color = id.startsWith("epicfight:") ? 0xFF5EEAD4 : 0xFFCBD5E1;
            g.drawString(this.font, label, this.listX + 6, ry + 5, color, false);
        }
    }

    private void drawMiniBtn(GuiGraphics g, int x, int y, int w, int h, String txt, int baseColor, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hov ? 0xFF991B1B : baseColor);
        g.renderOutline(x, y, w, h, 0xFF64748B);
        g.drawCenteredString(this.font, txt, x + w / 2, y + 3, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.pickerOpen) {
            int top = this.listY + 24;
            int availH = this.listH - 26;
            int rowH = 18;
            if (mouseX >= this.listX + 2 && mouseX <= this.listX + this.listW - 2 && mouseY >= top && mouseY < top + availH) {
                int row = (int) ((mouseY - top) / rowH);
                int idx = row + this.pickerScroll;
                if (idx >= 0 && idx < this.filteredMonsterIds.size()) {
                    String id = this.filteredMonsterIds.get(idx);
                    this.entries.add(new PoolEntry(id, 15, 0));
                    this.pickerOpen = false;
                    if (this.pickerSearch != null) this.pickerSearch.visible = false;
                    return true;
                }
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        // Check clicks inside pool rows (Qty box, Weight box, Delete x)
        int bxDel = this.listX + this.listW - 18;
        int pctX = bxDel - 32;
        int wtX = pctX - 36;
        int qtyX = wtX - 34;

        if (mouseX >= this.listX && mouseX <= this.listX + this.listW && mouseY >= this.listY && mouseY <= this.listY + this.listH) {
            int visible = Math.max(1, this.listH / ROW_H);
            for (int i = 0; i < visible && (i + this.poolScroll) < this.entries.size(); i++) {
                int idx = i + this.poolScroll;
                PoolEntry e = this.entries.get(idx);
                int ry = this.listY + 2 + i * ROW_H;

                if (inBox(mouseX, mouseY, qtyX, ry + 3, 28, 14)) {
                    commitInlineEdit();
                    this.setFocused(null);
                    this.editRow = idx;
                    this.editField = 0;
                    this.editBuffer = String.valueOf(e.count);
                    return true;
                }
                if (inBox(mouseX, mouseY, wtX, ry + 3, 30, 14)) {
                    commitInlineEdit();
                    this.setFocused(null);
                    this.editRow = idx;
                    this.editField = 1;
                    this.editBuffer = String.valueOf(e.weight);
                    return true;
                }
                if (inBox(mouseX, mouseY, bxDel, ry + 3, 14, 14)) {
                    commitInlineEdit();
                    this.entries.remove(idx);
                    return true;
                }
            }
        }

        commitInlineEdit();
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.editRow >= 0 && Character.isDigit(codePoint)) {
            int maxLen = (this.editField == 0) ? 2 : 3;
            if (this.editBuffer.equals("0") && this.editField == 0) {
                this.editBuffer = String.valueOf(codePoint);
            } else if (this.editBuffer.length() < maxLen) {
                this.editBuffer += codePoint;
            }
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.editRow >= 0) {
            if (keyCode == 259) { // Backspace
                if (!this.editBuffer.isEmpty()) {
                    this.editBuffer = this.editBuffer.substring(0, this.editBuffer.length() - 1);
                }
                return true;
            }
            if (keyCode == 257 || keyCode == 335 || keyCode == 256) { // Enter / NumEnter / Escape
                commitInlineEdit();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= this.listX && mouseX <= this.listX + this.listW && mouseY >= this.listY && mouseY <= this.listY + this.listH) {
            int delta = scrollY > 0 ? -1 : 1;
            commitInlineEdit();
            if (this.pickerOpen) {
                this.pickerScroll = Math.max(0, this.pickerScroll + delta);
            } else {
                this.poolScroll = Math.max(0, this.poolScroll + delta);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static boolean inBox(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static String prettyMobName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null) {
            EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getOptional(rl).orElse(null);
            if (t != null) {
                return t.getDescription().getString();
            }
        }
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1).replace('_', ' ') : id;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
