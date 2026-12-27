package yesman.epicfight.client.gui.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPResetActiveSkills;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;

/**
 * Confirmation modal opened when right-clicking a Skill Reset Scroll.
 * Resets all unlocked Active Skills & levels, clears Q/E/R/T/G hotbar slots,
 * and refunds every spent Active Skill Point.
 */
public class SkillResetConfirmScreen extends Screen {
    private static final ResourceLocation SCROLL_ICON = EpicFightMod.identifier("textures/item/skill_reset_scroll.png");
    private static final int CARD_W = 248;
    private static final int CARD_H = 152;
    private static final int SLOT_SIZE = 44;

    private Button confirmButton;
    private int closeBtnX;
    private int closeBtnY;
    private static final int CLOSE_SIZE = 18;

    public SkillResetConfirmScreen() {
        super(Component.literal("Reset Active Skills"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int getRefundCount() {
        return PlayerActiveSkillData.getClientSpentPoints();
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int cy = this.height / 2;
        int y0 = cy - CARD_H / 2;
        int btnY = y0 + CARD_H - 30;
        int btnW = 104;
        int btnH = 20;

        boolean canConfirm = getRefundCount() > 0;
        this.confirmButton = this.addRenderableWidget(
                Button.builder(Component.literal("Confirm Reset"), btn -> {
                            if (getRefundCount() > 0) {
                                Minecraft.getInstance().getSoundManager().play(
                                        SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.9F, 1.05F)
                                );
                                EpicFightNetworkManager.sendToServer(CPResetActiveSkills.INSTANCE);
                            }
                            this.onClose();
                        })
                        .bounds(cx - btnW - 6, btnY, btnW, btnH)
                        .build()
        );
        this.confirmButton.active = canConfirm;

        this.addRenderableWidget(
                Button.builder(Component.literal("Cancel"), btn -> this.onClose())
                        .bounds(cx + 6, btnY, btnW, btnH)
                        .build()
        );
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Keep modal crisp without full-screen blur
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0x990A0807);

        int cx = this.width / 2;
        int cy = this.height / 2;
        int x0 = cx - CARD_W / 2;
        int y0 = cy - CARD_H / 2;

        g.fill(x0 + 2, y0 + 2, x0 + CARD_W + 3, y0 + CARD_H + 3, 0x88000000);
        RpgGuiTheme.drawPanel(g, x0, y0, CARD_W, CARD_H);

        this.closeBtnX = x0 + CARD_W - CLOSE_SIZE - 6;
        this.closeBtnY = y0 + 6;
        RpgGuiTheme.drawCloseIcon(g, this.closeBtnX, this.closeBtnY, CLOSE_SIZE);

        int slotX = cx - SLOT_SIZE / 2;
        int slotY = y0 + 16;
        RpgGuiTheme.drawSlot(g, slotX, slotY, SLOT_SIZE);
        g.blit(SCROLL_ICON, slotX + 4, slotY + 4, 0.0F, 0.0F, SLOT_SIZE - 8, SLOT_SIZE - 8, SLOT_SIZE - 8, SLOT_SIZE - 8);

        int refund = getRefundCount();
        if (this.confirmButton != null) {
            this.confirmButton.active = refund > 0;
        }
        boolean isCreative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();

        g.drawCenteredString(this.font, "RESET ACTIVE SKILLS", cx, y0 + 68, 0xFFFFD479);
        if (refund > 0) {
            g.drawCenteredString(this.font, "Refunds " + refund + " Active Skill Point" + (refund == 1 ? "" : "s"), cx, y0 + 84, 0xFF8BE28B);
            String costLine = isCreative ? "Cost: Free (Creative Mode)" : "Consumes 1 Skill Reset Scroll";
            g.drawCenteredString(this.font, costLine, cx, y0 + 98, 0xFFCDBBA9);
        } else {
            g.drawCenteredString(this.font, "No active skills are unlocked.", cx, y0 + 84, 0xFFF0C674);
            g.drawCenteredString(this.font, "Scroll will NOT be consumed.", cx, y0 + 98, 0xFFCDBBA9);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0
                && mouseX >= this.closeBtnX && mouseX <= this.closeBtnX + CLOSE_SIZE
                && mouseY >= this.closeBtnY && mouseY <= this.closeBtnY + CLOSE_SIZE) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
            this.onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
