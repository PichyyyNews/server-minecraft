package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPDropCarriedItem;
import yesman.epicfight.network.client.CPToggleHideHelmet;
import yesman.epicfight.network.client.CPUseQuickSlot;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.inventory.MmoInventoryMenu;
import yesman.epicfight.world.inventory.WeaponSheatheManager;
import yesman.epicfight.world.item.AppearanceTicketItem;
import yesman.epicfight.world.item.PassiveResetScrollItem;

/**
 * PoE2-inspired MMORPG Equipment & Inventory screen featuring a live rotatable
 * 3D player display entity, split left/right armor columns, placeholder Ring /
 * Amulet / Bracelet accessory slots, Weapon & Off-Hand frames, Quick Slots (1-3),
 * and a 27-slot Backpack grid.
 */
public class MmoInventoryScreen extends AbstractContainerScreen<MmoInventoryMenu> {
    private static final ResourceLocation ICON_SWORD = EpicFightMod.identifier("textures/gui/slots/sword.png");
    private static final ResourceLocation ICON_SHIELD = EpicFightMod.identifier("textures/gui/slots/shield.png");
    private static final ResourceLocation ICON_HELMET = EpicFightMod.identifier("textures/gui/slots/helmet.png");
    private static final ResourceLocation ICON_CHESTPLATE = EpicFightMod.identifier("textures/gui/slots/chestplate.png");
    private static final ResourceLocation ICON_LEGGINGS = EpicFightMod.identifier("textures/gui/slots/leggings.png");
    private static final ResourceLocation ICON_BOOTS = EpicFightMod.identifier("textures/gui/slots/boots.png");
    private static final ResourceLocation ICON_POTION = EpicFightMod.identifier("textures/gui/slots/potion.png");
    private static final ResourceLocation ICON_RING = EpicFightMod.identifier("textures/gui/slots/ring.png");
    private static final ResourceLocation ICON_AMULET = EpicFightMod.identifier("textures/gui/slots/amulet.png");
    private static final ResourceLocation ICON_BRACELET = EpicFightMod.identifier("textures/gui/slots/bracelet.png");
    private static final ResourceLocation ICON_TRASH = EpicFightMod.identifier("textures/gui/slots/trash.png");

    private static final int CLOSE_SIZE = 12;
    private static final int COLOR_TITLE = 0xFFF2D69A;
    private static final int COLOR_LABEL = 0xFFD9C7B4;
    private static final int COLOR_MUTED = 0xFFB09E8B;
    private static final int COLOR_GOLD = 0xFFF2C94C;
    private static final int COLOR_DARK_LINE = 0xFF281E1A;

    private int closeBtnX;
    private int closeBtnY;
    private int helmToggleX;
    private int helmToggleY;
    private static final int HELM_TOGGLE_SIZE = 14;
    private float previewYaw = 180.0F;
    private boolean draggingPortrait = false;

    public MmoInventoryScreen(MmoInventoryMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, Component.literal("Inventory"));
        this.imageWidth = 220;
        this.imageHeight = 222;
    }

    @Override
    protected void init() {
        super.init();
    }

    private static Component getSheatheLabel() {
        return Component.literal(WeaponSheatheManager.isClientSheathed() ? "Draw (Z)" : "Sheathe (Z)");
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Disable Minecraft 1.21.1 full-screen menu blur, while STILL calling renderBg()!
        this.renderBg(g, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(0, 0, this.width, this.height, 0x990A0807);

        int x0 = this.leftPos;
        int y0 = this.topPos;

        // Drop shadow + main RPG panel
        g.fill(x0 + 3, y0 + 3, x0 + this.imageWidth + 3, y0 + this.imageHeight + 3, 0x88000000);
        RpgGuiTheme.drawPanel(g, x0, y0, this.imageWidth, this.imageHeight);

        // Header bar
        g.fill(x0 + 4, y0 + 4, x0 + this.imageWidth - 4, y0 + 19, 0x44000000);
        g.fill(x0 + 4, y0 + 19, x0 + this.imageWidth - 4, y0 + 20, COLOR_DARK_LINE);
        drawScaledLeft(g, "INVENTORY", x0 + 10, y0 + 8, COLOR_TITLE, 0.90F);

        this.closeBtnX = x0 + this.imageWidth - CLOSE_SIZE - 6;
        this.closeBtnY = y0 + 5;
        boolean closeHover = inside(mouseX, mouseY, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE);
        RpgGuiTheme.drawCloseIcon(g, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, closeHover);

        // --- CENTER: Live 3D Player Display Entity (drag to rotate 360°) ---
        int px = x0 + MmoInventoryMenu.PORTRAIT_X;
        int py = y0 + MmoInventoryMenu.PORTRAIT_Y;
        int pw = MmoInventoryMenu.PORTRAIT_W;
        int ph = MmoInventoryMenu.PORTRAIT_H;

        int wepFrameX = x0 + MmoInventoryMenu.WEAPON_X - 8;
        int wepFrameY = y0 + MmoInventoryMenu.WEAPON_Y - 12;
        int offFrameX = x0 + MmoInventoryMenu.OFFHAND_X - 8;
        int offFrameY = y0 + MmoInventoryMenu.OFFHAND_Y - 12;
        int sx = x0 + MmoInventoryMenu.SHEATHE_X;
        int sy = y0 + MmoInventoryMenu.SHEATHE_Y;
        int ss = MmoInventoryMenu.SHEATHE_SIZE;
        int dx = x0 + MmoInventoryMenu.DROP_X;
        int dy = y0 + MmoInventoryMenu.DROP_Y;
        int dw = MmoInventoryMenu.DROP_W;
        int dh = MmoInventoryMenu.DROP_H;
        this.helmToggleX = px + pw - HELM_TOGGLE_SIZE - 3;
        this.helmToggleY = py + 3;

        // Batch ALL static slot frames & grids into minimal GPU draw calls!
        java.util.List<int[]> slotBatch = new java.util.ArrayList<>(16);
        slotBatch.add(new int[]{ px, py, pw, ph });
        slotBatch.add(new int[]{ wepFrameX, wepFrameY, 32, 46 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.WEAPON_X - 1, y0 + MmoInventoryMenu.WEAPON_Y - 1, 18, 18 });
        slotBatch.add(new int[]{ offFrameX, offFrameY, 32, 46 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.OFFHAND_X - 1, y0 + MmoInventoryMenu.OFFHAND_Y - 1, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.HELMET_X - 1, y0 + MmoInventoryMenu.HELMET_Y - 1, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.LEGS_X - 1, y0 + MmoInventoryMenu.LEGS_Y - 1, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.CHEST_X - 1, y0 + MmoInventoryMenu.CHEST_Y - 1, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.BOOTS_X - 1, y0 + MmoInventoryMenu.BOOTS_Y - 1, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.RING1_X, y0 + MmoInventoryMenu.RING1_Y, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.AMULET_X, y0 + MmoInventoryMenu.AMULET_Y, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.RING2_X, y0 + MmoInventoryMenu.RING2_Y, 18, 18 });
        slotBatch.add(new int[]{ x0 + MmoInventoryMenu.BRACELET_X, y0 + MmoInventoryMenu.BRACELET_Y, 18, 18 });
        slotBatch.add(new int[]{ sx, sy, ss, ss });
        slotBatch.add(new int[]{ dx, dy, dw, dh });
        RpgGuiTheme.drawSlotsBatch(g, slotBatch);
        RpgGuiTheme.drawSlotGrid(g, x0 + MmoInventoryMenu.QUICK_X - 1, y0 + MmoInventoryMenu.QUICK_Y - 1, 3, 1, 20, 0, 18, 18);
        RpgGuiTheme.drawSlotGrid(g, x0 + MmoInventoryMenu.BAG_X - 1, y0 + MmoInventoryMenu.BAG_Y - 1, 9, 3, 18, 18, 18, 18);

        g.fill(px + 2, py + 2, px + pw - 2, py + ph - 2, 0x33000000);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            renderPlayerPortrait(g, px + 2, py + 2, pw - 4, ph - 4, this.previewYaw, player);
        }
        drawScaledCentered(g, "Drag", px + pw / 2, py + ph - 8, 0x88D9C7B4, 0.56F);

        // Helmet Show/Hide Toggle Button inside top-right corner of Portrait (drawn on top of portrait)
        boolean helmHidden = player != null && PlayerCharacterData.isClientHideHelmet(player.getUUID());
        boolean helmHover = inside(mouseX, mouseY, this.helmToggleX, this.helmToggleY, HELM_TOGGLE_SIZE, HELM_TOGGLE_SIZE);
        RpgGuiTheme.drawSlot(g, this.helmToggleX, this.helmToggleY, HELM_TOGGLE_SIZE, HELM_TOGGLE_SIZE);
        g.renderOutline(this.helmToggleX, this.helmToggleY, HELM_TOGGLE_SIZE, HELM_TOGGLE_SIZE,
                helmHover ? 0xFFF2C94C : (helmHidden ? 0xAAFF7777 : 0xAA8BE28B));
        drawTintedIcon(g, ICON_HELMET, this.helmToggleX + 1, this.helmToggleY + 1, 12, 12,
                helmHidden ? 0.55F : 0.95F,
                helmHidden ? 0.50F : 0.92F,
                helmHidden ? 0.50F : 0.85F,
                helmHidden ? 0.55F : 0.95F);
        if (helmHidden) {
            for (int d = 2; d < HELM_TOGGLE_SIZE - 2; d++) {
                g.fill(this.helmToggleX + d, this.helmToggleY + d, this.helmToggleX + d + 1, this.helmToggleY + d + 1, 0xFFFF5555);
            }
        }

        // --- INNER LEFT: Main Weapon Showcase Slot (locked hand slot 0) ---
        g.renderOutline(wepFrameX, wepFrameY, 32, 46, 0x99F2C94C);
        if (!this.menu.slots.get(MmoInventoryMenu.IDX_WEAPON).hasItem()) {
            drawGhostIcon(g, ICON_SWORD, x0 + MmoInventoryMenu.WEAPON_X, y0 + MmoInventoryMenu.WEAPON_Y, 0.48F);
        }
        drawScaledCentered(g, "WEAPON", wepFrameX + 16, wepFrameY + 3, COLOR_GOLD, 0.55F);
        drawScaledCentered(g, "MAIN", wepFrameX + 16, wepFrameY + 36, COLOR_MUTED, 0.52F);

        // --- INNER RIGHT: Off-Hand / Shield Showcase Slot (slot 40) ---
        ItemStack mainWep = this.menu.slots.get(MmoInventoryMenu.IDX_WEAPON).getItem();
        boolean offLocked2H = MmoInventoryMenu.isTwoHandedWeapon(mainWep);
        if (offLocked2H) {
            g.renderOutline(offFrameX, offFrameY, 32, 46, 0x88CC4444);
        }
        if (offLocked2H) {
            g.fill(x0 + MmoInventoryMenu.OFFHAND_X, y0 + MmoInventoryMenu.OFFHAND_Y,
                    x0 + MmoInventoryMenu.OFFHAND_X + 16, y0 + MmoInventoryMenu.OFFHAND_Y + 16, 0x66401515);
            drawScaledCentered(g, "2H", x0 + MmoInventoryMenu.OFFHAND_X + 8, y0 + MmoInventoryMenu.OFFHAND_Y + 5, 0xCCFF7777, 0.65F);
        } else if (!this.menu.slots.get(MmoInventoryMenu.IDX_OFFHAND).hasItem()) {
            drawGhostIcon(g, ICON_SHIELD, x0 + MmoInventoryMenu.OFFHAND_X, y0 + MmoInventoryMenu.OFFHAND_Y, 0.48F);
        }
        drawScaledCentered(g, "OFF-HAND", offFrameX + 16, offFrameY + 3, offLocked2H ? 0xCCFF8888 : COLOR_LABEL, 0.52F);
        drawScaledCentered(g, offLocked2H ? "LOCKED" : "SHIELD", offFrameX + 16, offFrameY + 36, offLocked2H ? 0xAAFF7777 : COLOR_MUTED, 0.52F);

        // --- SPLIT LEFT ARMOR (Helmet, Leggings) & RIGHT ARMOR (Chestplate, Boots) ---
        drawEquipSlotBg(g, x0 + MmoInventoryMenu.HELMET_X - 1, y0 + MmoInventoryMenu.HELMET_Y - 1, MmoInventoryMenu.IDX_HELMET, ICON_HELMET);
        drawEquipSlotBg(g, x0 + MmoInventoryMenu.LEGS_X - 1, y0 + MmoInventoryMenu.LEGS_Y - 1, MmoInventoryMenu.IDX_LEGS, ICON_LEGGINGS);
        drawEquipSlotBg(g, x0 + MmoInventoryMenu.CHEST_X - 1, y0 + MmoInventoryMenu.CHEST_Y - 1, MmoInventoryMenu.IDX_CHEST, ICON_CHESTPLATE);
        drawEquipSlotBg(g, x0 + MmoInventoryMenu.BOOTS_X - 1, y0 + MmoInventoryMenu.BOOTS_Y - 1, MmoInventoryMenu.IDX_BOOTS, ICON_BOOTS);

        // --- ACCESSORY PLACEHOLDER SLOTS (Ring 1, Amulet, Ring 2, Bracelet) ---
        drawAccessoryPlaceholder(g, x0 + MmoInventoryMenu.RING1_X, y0 + MmoInventoryMenu.RING1_Y, ICON_RING, mouseX, mouseY);
        drawAccessoryPlaceholder(g, x0 + MmoInventoryMenu.AMULET_X, y0 + MmoInventoryMenu.AMULET_Y, ICON_AMULET, mouseX, mouseY);
        drawAccessoryPlaceholder(g, x0 + MmoInventoryMenu.RING2_X, y0 + MmoInventoryMenu.RING2_Y, ICON_RING, mouseX, mouseY);
        drawAccessoryPlaceholder(g, x0 + MmoInventoryMenu.BRACELET_X, y0 + MmoInventoryMenu.BRACELET_Y, ICON_BRACELET, mouseX, mouseY);

        // --- COMPACT SHEATHE / DRAW ICON SLOT (left of Quick Slots) ---
        boolean sheatheHover = inside(mouseX, mouseY, sx, sy, ss, ss);
        boolean hasGear = WeaponSheatheManager.hasEquippedWeaponOrShield(player);
        boolean sheathed = WeaponSheatheManager.isClientSheathed();
        if (sheatheHover && hasGear) {
            g.renderOutline(sx, sy, ss, ss, sheathed ? 0xCCF2C94C : 0xAAD9C7B4);
        } else if (hasGear && !sheathed) {
            g.renderOutline(sx, sy, ss, ss, 0x66F2C94C);
        }
        drawTintedIcon(g, ICON_SWORD, sx + 1, sy + 1,
                hasGear ? (sheathed ? 0.65F : 0.95F) : 0.40F,
                hasGear ? (sheathed ? 0.60F : 0.85F) : 0.36F,
                hasGear ? (sheathed ? 0.55F : 0.55F) : 0.34F,
                hasGear ? (sheathed ? 0.60F : 0.90F) : 0.38F);
        drawScaledLeft(g, "Z", sx + 2, sy + 1, hasGear ? (sheathed ? 0xAA9E8C7A : 0xCCF2C94C) : 0x66807060, 0.56F);

        // --- QUICK FLASK / CONSUMABLE 3-SLOT ROW (keys 1, 2, 3) ---
        drawScaledCentered(g, "QUICK SLOTS (1-3)", x0 + this.imageWidth / 2, y0 + MmoInventoryMenu.QUICK_Y - 9, COLOR_LABEL, 0.62F);
        for (int i = 0; i < 3; i++) {
            int qx = x0 + MmoInventoryMenu.QUICK_X + i * 20 - 1;
            int qy = y0 + MmoInventoryMenu.QUICK_Y - 1;
            if (!this.menu.slots.get(MmoInventoryMenu.IDX_QUICK_START + i).hasItem()) {
                drawGhostIcon(g, ICON_POTION, qx + 1, qy + 1, 0.48F);
            }
            drawScaledLeft(g, String.valueOf(i + 1), qx + 2, qy + 1, 0xCCF2D69A, 0.56F);
        }

        // --- COMPACT DROP / TRASH ICON SLOT (right of Quick Slots) ---
        boolean dropHover = inside(mouseX, mouseY, dx, dy, dw, dh);
        boolean carrying = !this.menu.getCarried().isEmpty();
        if (carrying) {
            g.fill(dx + 1, dy + 1, dx + dw - 1, dy + dh - 1, dropHover ? 0x77A83232 : 0x33752828);
            g.renderOutline(dx, dy, dw, dh, dropHover ? 0xFFFF6B6B : 0x99CC4444);
        } else if (dropHover) {
            g.renderOutline(dx, dy, dw, dh, 0x88CC5555);
        }
        drawTintedIcon(g, ICON_TRASH, dx + 1, dy + 1,
                carrying ? 1.0F : (dropHover ? 0.85F : 0.14F),
                carrying ? (dropHover ? 0.42F : 0.52F) : (dropHover ? 0.46F : 0.10F),
                carrying ? (dropHover ? 0.42F : 0.50F) : (dropHover ? 0.42F : 0.09F),
                carrying ? 0.96F : (dropHover ? 0.88F : 0.65F));

        // --- DIVIDER & BACKPACK 9x3 GRID (27 slots) ---
        g.fill(x0 + 10, y0 + 151, x0 + this.imageWidth - 10, y0 + 152, COLOR_DARK_LINE);
        drawScaledLeft(g, "BAG", x0 + MmoInventoryMenu.BAG_X, y0 + 153, COLOR_MUTED, 0.60F);
    }

    private void drawEquipSlotBg(GuiGraphics g, int x, int y, int menuSlotIdx, ResourceLocation icon) {
        if (!this.menu.slots.get(menuSlotIdx).hasItem()) {
            drawGhostIcon(g, icon, x + 1, y + 1, 0.48F);
        }
    }

    private void drawAccessoryPlaceholder(GuiGraphics g, int x, int y, ResourceLocation icon, int mouseX, int mouseY) {
        drawGhostIcon(g, icon, x + 1, y + 1, 0.48F);
        if (inside(mouseX, mouseY, x, y, 18, 18)) {
            g.renderOutline(x, y, 18, 18, 0x88D9C7B4);
        }
    }

    private static void drawGhostIcon(GuiGraphics g, ResourceLocation icon, int x, int y, float alpha) {
        drawTintedIcon(g, icon, x, y, 0.88F, 0.80F, 0.72F, alpha);
    }

    private static void drawTintedIcon(GuiGraphics g, ResourceLocation icon, int x, int y, float r, float gr, float b, float alpha) {
        drawTintedIcon(g, icon, x, y, 16, 16, r, gr, b, alpha);
    }

    private static void drawTintedIcon(GuiGraphics g, ResourceLocation icon, int x, int y, int w, int h, float r, float gr, float b, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(r, gr, b, alpha);
        g.blit(icon, x, y, 0.0F, 0.0F, w, h, w, h);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    private static void renderPlayerPortrait(GuiGraphics g, int scLeft, int scTop, int scW, int scH, float yaw, LocalPlayer player) {
        float prevBody = player.yBodyRot, prevBodyO = player.yBodyRotO;
        float prevYaw = player.getYRot(), prevYawO = player.yRotO;
        float prevHead = player.yHeadRot, prevHeadO = player.yHeadRotO;
        float prevPitch = player.getXRot(), prevPitchO = player.xRotO;

        PlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(player, PlayerPatch.class);
        float prevPatchYaw = 0.0F, prevPatchYawO = 0.0F;
        if (patch != null) {
            prevPatchYaw = patch.getYRot();
            prevPatchYawO = patch.getYRotO();
            patch.setModelYRot(yaw, false);
            patch.setYRotO(yaw);
        }

        player.yBodyRot = yaw;
        player.yBodyRotO = yaw;
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.yHeadRot = yaw;
        player.yHeadRotO = yaw;
        player.setXRot(0.0F);
        player.xRotO = 0.0F;

        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf();
        float centerX = scLeft + scW / 2.0F;
        float anchorY = scTop + scH - 12.0F;

        g.enableScissor(scLeft, scTop, scLeft + scW, scTop + scH);
        InventoryScreen.renderEntityInInventory(g, centerX, anchorY, 34.0F, new Vector3f(0.0F, 0.0F, 0.0F), pose, cam, player);
        g.disableScissor();

        player.yBodyRot = prevBody;
        player.yBodyRotO = prevBodyO;
        player.setYRot(prevYaw);
        player.yRotO = prevYawO;
        player.yHeadRot = prevHead;
        player.yHeadRotO = prevHeadO;
        player.setXRot(prevPitch);
        player.xRotO = prevPitchO;
        if (patch != null) {
            patch.setModelYRot(prevPatchYaw, false);
            patch.setYRotO(prevPatchYawO);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // Labels are drawn cleanly inside renderBg
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        // Tooltip for placeholder accessory slots & compact Sheathe/Drop icon slots
        int x0 = this.leftPos;
        int y0 = this.topPos;
        if (inside(mouseX, mouseY, this.helmToggleX, this.helmToggleY, HELM_TOGGLE_SIZE, HELM_TOGGLE_SIZE)) {
            boolean hidden = this.minecraft != null && this.minecraft.player != null
                    && PlayerCharacterData.isClientHideHelmet(this.minecraft.player.getUUID());
            g.renderTooltip(this.font,
                    Component.literal(hidden ? "Helmet: Hidden (Click to Show)" : "Helmet: Visible (Click to Hide & Show Hair)"),
                    mouseX, mouseY);
        } else if (inside(mouseX, mouseY, x0 + MmoInventoryMenu.RING1_X, y0 + MmoInventoryMenu.RING1_Y, 18, 18)) {
            g.renderTooltip(this.font, Component.literal("Ring Slot (Coming Soon)"), mouseX, mouseY);
        } else if (inside(mouseX, mouseY, x0 + MmoInventoryMenu.RING2_X, y0 + MmoInventoryMenu.RING2_Y, 18, 18)) {
            g.renderTooltip(this.font, Component.literal("Ring Slot (Coming Soon)"), mouseX, mouseY);
        } else if (inside(mouseX, mouseY, x0 + MmoInventoryMenu.AMULET_X, y0 + MmoInventoryMenu.AMULET_Y, 18, 18)) {
            g.renderTooltip(this.font, Component.literal("Amulet Slot (Coming Soon)"), mouseX, mouseY);
        } else if (inside(mouseX, mouseY, x0 + MmoInventoryMenu.BRACELET_X, y0 + MmoInventoryMenu.BRACELET_Y, 18, 18)) {
            g.renderTooltip(this.font, Component.literal("Bracelet Slot (Coming Soon)"), mouseX, mouseY);
        } else if (inside(mouseX, mouseY, x0 + MmoInventoryMenu.SHEATHE_X, y0 + MmoInventoryMenu.SHEATHE_Y, MmoInventoryMenu.SHEATHE_SIZE, MmoInventoryMenu.SHEATHE_SIZE)) {
            g.renderTooltip(this.font, getSheatheLabel(), mouseX, mouseY);
        } else if (inside(mouseX, mouseY, x0 + MmoInventoryMenu.DROP_X, y0 + MmoInventoryMenu.DROP_Y, MmoInventoryMenu.DROP_W, MmoInventoryMenu.DROP_H)) {
            g.renderTooltip(this.font, Component.literal("Drop (LMB: All | RMB: 1)"), mouseX, mouseY);
        } else {
            this.renderTooltip(g, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Compact Sheathe / Draw icon slot (Z)
        if (button == 0 && inside(mouseX, mouseY,
                this.leftPos + MmoInventoryMenu.SHEATHE_X,
                this.topPos + MmoInventoryMenu.SHEATHE_Y,
                MmoInventoryMenu.SHEATHE_SIZE, MmoInventoryMenu.SHEATHE_SIZE)) {
            if (WeaponSheatheManager.hasEquippedWeaponOrShield(Minecraft.getInstance().player)) {
                WeaponSheatheManager.toggleSheathe();
            }
            return true;
        }

        // Compact DROP icon slot: Left-click drops full stack, Right-click drops 1 item
        int dx = this.leftPos + MmoInventoryMenu.DROP_X;
        int dy = this.topPos + MmoInventoryMenu.DROP_Y;
        if ((button == 0 || button == 1) && inside(mouseX, mouseY, dx, dy, MmoInventoryMenu.DROP_W, MmoInventoryMenu.DROP_H)) {
            if (!this.menu.getCarried().isEmpty()) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 0.85F, 0.5F));
                EpicFightNetworkManager.sendToServer(new CPDropCarriedItem(button == 0));
            }
            return true;
        }

        // Block clicking outside the Inventory frame to drop items in Survival
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && !p.isCreative() && !p.isSpectator()
                && (button == 0 || button == 1)
                && !this.menu.getCarried().isEmpty()
                && !inside(mouseX, mouseY, this.leftPos, this.topPos, this.imageWidth, this.imageHeight)) {
            return true;
        }

        if (button == 0) {
            if (inside(mouseX, mouseY, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                this.onClose();
                return true;
            }
            if (inside(mouseX, mouseY, this.helmToggleX, this.helmToggleY, HELM_TOGGLE_SIZE, HELM_TOGGLE_SIZE)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.05F, 0.55F));
                EpicFightNetworkManager.sendToServer(CPToggleHideHelmet.INSTANCE);
                return true;
            }
            if (inside(mouseX, mouseY, this.leftPos + MmoInventoryMenu.PORTRAIT_X, this.topPos + MmoInventoryMenu.PORTRAIT_Y, MmoInventoryMenu.PORTRAIT_W, MmoInventoryMenu.PORTRAIT_H)) {
                this.draggingPortrait = true;
                return true;
            }
        }

        if (button == 1 && this.menu.getCarried().isEmpty()) {
            Slot hovered = this.getSlotUnderMouse();
            if (hovered != null && hovered.hasItem()) {
                ItemStack stack = hovered.getItem();
                if (stack.getItem() instanceof AppearanceTicketItem) {
                    if (this.minecraft != null) {
                        this.minecraft.setScreen(new CharacterCreationScreen());
                    }
                    return true;
                }
                if (stack.getItem() instanceof PassiveResetScrollItem) {
                    if (this.minecraft != null) {
                        this.minecraft.setScreen(new PassiveResetConfirmScreen());
                    }
                    return true;
                }
                if (stack.getItem() instanceof PotionItem || stack.has(DataComponents.FOOD)) {
                    EpicFightNetworkManager.sendToServer(new CPUseQuickSlot(hovered.getContainerSlot(), CPUseQuickSlot.ACTION_INSTANT));
                    return true;
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            this.draggingPortrait = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingPortrait && button == 0) {
            this.previewYaw += (float) dragX * 1.5F;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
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
        // Disable Q dropping inside Inventory in Survival
        if (this.minecraft != null && this.minecraft.player != null
                && !this.minecraft.player.isCreative() && !this.minecraft.player.isSpectator()
                && this.minecraft.options.keyDrop.matches(keyCode, scanCode)) {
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
