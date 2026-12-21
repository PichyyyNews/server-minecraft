package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.character.CharacterRace;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.skilltree.PassiveNode;
import yesman.epicfight.world.skilltree.PassiveSkillTree;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;
import yesman.epicfight.world.skilltree.SkillTreeBranch;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * Character Status Screen displaying the player's live 3D model, combat totals,
 * and the 4 glowing Rune Stones showing Passive Skill Tree build progression.
 * Styled with {@link RpgGuiTheme} and vanilla Minecraft {@link Button} widgets.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public class PlayerStatusScreen extends Screen {
    private static final ResourceLocation RUNE_STR = EpicFightMod.identifier("textures/gui/status/rune_str.png");
    private static final ResourceLocation RUNE_VIT = EpicFightMod.identifier("textures/gui/status/rune_vit.png");
    private static final ResourceLocation RUNE_AGI = EpicFightMod.identifier("textures/gui/status/rune_agi.png");
    private static final ResourceLocation RUNE_INT = EpicFightMod.identifier("textures/gui/status/rune_int.png");

    private static final int WIN_W = 414;
    private static final int WIN_H = 252;
    private static final int CLOSE_SIZE = 18;

    private static final int COLOR_TITLE = 0xFFF2D69A;
    private static final int COLOR_LABEL = 0xFFD9C7B4;
    private static final int COLOR_MUTED = 0xFFB09E8B;
    private static final int COLOR_GOOD = 0xFF8BE28B;
    private static final int COLOR_DARK_LINE = 0xFF281E1A;

    private float previewYaw = 180.0F;
    private boolean draggingPortrait = false;
    private int portraitX, portraitY, portraitW, portraitH;
    private int closeBtnX, closeBtnY;
    private final long openTimeNanos = System.nanoTime();

    // Hitboxes for clicking Rune Stones to jump straight to that branch
    private final int[][] runeCardBounds = new int[4][4];
    private static final SkillTreeBranch[] RUNE_BRANCHES = {
            SkillTreeBranch.STR,
            SkillTreeBranch.VIT,
            SkillTreeBranch.AGI,
            SkillTreeBranch.INT
    };
    private static final ResourceLocation[] RUNE_TEXTURES = {
            RUNE_STR,
            RUNE_VIT,
            RUNE_AGI,
            RUNE_INT
    };

    public PlayerStatusScreen() {
        super(Component.literal("Character Status"));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null && EpicFightKeyMappings.OPEN_STATUS.consumeClick()) {
            mc.setScreen(new PlayerStatusScreen());
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Disable Minecraft 1.21.1 menu blur so text and rune stones stay sharp
    }

    @Override
    protected void init() {
        super.init();
        int x0 = (this.width - WIN_W) / 2;
        int y0 = (this.height - WIN_H) / 2;
        int btnY = y0 + WIN_H - 28;

        this.addRenderableWidget(
                Button.builder(Component.literal("Skill Tree (K)"), b -> {
                            if (this.minecraft != null) {
                                this.minecraft.setScreen(new PassiveSkillTreeScreen());
                            }
                        })
                        .bounds(x0 + WIN_W - 222, btnY, 126, 20)
                        .build()
        );

        this.addRenderableWidget(
                Button.builder(Component.literal("Close (C)"), b -> this.onClose())
                        .bounds(x0 + WIN_W - 90, btnY, 78, 20)
                        .build()
        );
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float time = (System.nanoTime() - this.openTimeNanos) / 1_000_000_000.0F;
        float pulse = 0.72F + 0.28F * Mth.sin(time * 3.0F);

        // Soft dim backdrop (no blur)
        g.fill(0, 0, this.width, this.height, 0x990A0807);

        int x0 = (this.width - WIN_W) / 2;
        int y0 = (this.height - WIN_H) / 2;

        // Main container panel using sliced resource-pack brown theme
        g.fill(x0 + 3, y0 + 3, x0 + WIN_W + 3, y0 + WIN_H + 3, 0x88000000);
        RpgGuiTheme.drawPanel(g, x0, y0, WIN_W, WIN_H);

        // Header strip
        g.fill(x0 + 4, y0 + 4, x0 + WIN_W - 4, y0 + 24, 0x44000000);
        g.fill(x0 + 4, y0 + 24, x0 + WIN_W - 4, y0 + 25, COLOR_DARK_LINE);
        g.drawString(this.font, "CHARACTER STATUS", x0 + 12, y0 + 10, COLOR_TITLE, true);

        this.closeBtnX = x0 + WIN_W - CLOSE_SIZE - 6;
        this.closeBtnY = y0 + 5;
        RpgGuiTheme.drawCloseIcon(g, this.closeBtnX, this.closeBtnY, CLOSE_SIZE);

        LocalPlayer player = Minecraft.getInstance().player;
        Set<String> allocated = PlayerSkillTreeData.getClientAllocatedNodes();
        int skillPoints = PlayerSkillTreeData.getClientSkillPoints();

        // Count nodes & bonuses per branch from Passive Skill Tree
        Map<SkillTreeBranch, Integer> branchCounts = new EnumMap<>(SkillTreeBranch.class);
        for (SkillTreeBranch b : RUNE_BRANCHES) branchCounts.put(b, 0);
        int totalInvested = 0;
        double bonusAtk = 0, bonusCritDmg = 0, bonusHp = 0, bonusArmor = 0, bonusCritRate = 0, bonusAtkSpd = 0, bonusSpell = 0, bonusManaCd = 0;

        for (String id : allocated) {
            if (PassiveSkillTree.START_NODE_ID.equals(id)) continue;
            PassiveNode node = PassiveSkillTree.getNode(id);
            if (node == null) continue;
            SkillTreeBranch br = node.getBranch();
            if (branchCounts.containsKey(br)) {
                branchCounts.put(br, branchCounts.get(br) + 1);
                totalInvested++;
            }
            switch (node.getStatType()) {
                case ATTACK_DAMAGE -> bonusAtk += node.getAmount();
                case CRIT_DAMAGE -> bonusCritDmg += node.getAmount();
                case MAX_HEALTH -> bonusHp += node.getAmount();
                case ARMOR -> bonusArmor += node.getAmount();
                case CRIT_RATE -> bonusCritRate += node.getAmount();
                case ATTACK_SPEED -> bonusAtkSpd += node.getAmount();
                case SPELL_POWER -> bonusSpell += node.getAmount();
                case MANA_COOLDOWN -> bonusManaCd += node.getAmount();
                default -> {}
            }
        }

        // --- LEFT COLUMN: Live 3D Player Display Entity + Identity ---
        int leftX = x0 + 12;
        int leftY = y0 + 32;
        int leftW = 128;
        this.portraitX = leftX + 6;
        this.portraitY = leftY + 6;
        this.portraitW = leftW - 12;
        this.portraitH = 140;

        RpgGuiTheme.drawSlot(g, leftX, leftY, leftW, WIN_H - 44);
        RpgGuiTheme.drawSlot(g, this.portraitX, this.portraitY, this.portraitW, this.portraitH);

        if (player != null) {
            renderPlayerPortrait(g, this.portraitX + 2, this.portraitY + 2, this.portraitW - 4, this.portraitH - 4, this.previewYaw, player);
        }

        String dragHint = "Drag to Rotate";
        drawScaledCentered(g, dragHint, leftX + leftW / 2, this.portraitY + this.portraitH - 10, 0xAAFFFFFF, 0.65F);

        if (player != null) {
            String name = player.getName().getString();
            CharacterRace race = CharacterRace.fromSkinTone(PlayerCharacterData.getClientSkinTone(player.getUUID()));
            g.drawCenteredString(this.font, name, leftX + leftW / 2, this.portraitY + this.portraitH + 7, COLOR_TITLE);
            drawScaledCentered(g, "Race: " + race.getDisplayName() + "  •  Lv. " + player.experienceLevel, leftX + leftW / 2, this.portraitY + this.portraitH + 20, COLOR_LABEL, 0.78F);
            drawScaledCentered(g, "Skill Points: " + skillPoints, leftX + leftW / 2, this.portraitY + this.portraitH + 32, skillPoints > 0 ? COLOR_GOOD : COLOR_MUTED, 0.80F);
            drawScaledCentered(g, "Build: " + resolveArchetype(branchCounts, totalInvested), leftX + leftW / 2, this.portraitY + this.portraitH + 44, COLOR_TITLE, 0.76F);
        }

        // --- RIGHT COLUMN: 2x2 Rune Stone Resonance Cards ---
        int rightX = leftX + leftW + 10;
        int rightW = WIN_W - 12 - (rightX - x0);
        int cardGap = 6;
        int cardW = (rightW - cardGap) / 2;
        int cardH = 62;

        g.drawString(this.font, "SKILL TREE AFFINITY", rightX, y0 + 31, COLOR_TITLE, true);
        String totalLabel = totalInvested + " node" + (totalInvested == 1 ? "" : "s") + " allocated";
        g.drawString(this.font, totalLabel, rightX + rightW - this.font.width(totalLabel), y0 + 31, COLOR_MUTED, true);

        SkillTreeBranch hoveredBranch = null;
        for (int i = 0; i < 4; i++) {
            SkillTreeBranch branch = RUNE_BRANCHES[i];
            int col = i % 2;
            int row = i / 2;
            int cx = rightX + col * (cardW + cardGap);
            int cy = y0 + 44 + row * (cardH + cardGap);
            this.runeCardBounds[i][0] = cx;
            this.runeCardBounds[i][1] = cy;
            this.runeCardBounds[i][2] = cardW;
            this.runeCardBounds[i][3] = cardH;

            int count = branchCounts.getOrDefault(branch, 0);
            float ratio = totalInvested > 0 ? (count / (float) totalInvested) : 0.0F;
            int pct = Math.round(ratio * 100.0F);
            boolean hovered = inside(mouseX, mouseY, cx, cy, cardW, cardH);
            if (hovered) hoveredBranch = branch;

            RpgGuiTheme.drawSlot(g, cx, cy, cardW, cardH);
            int brColor = branch.getColor();
            if (count > 0) {
                int tintA = Math.round((0x1E + 0x18 * pulse) * Math.max(0.35F, ratio));
                g.fillGradient(cx + 2, cy + 2, cx + cardW - 2, cy + cardH - 2, (tintA << 24) | (brColor & 0x00FFFFFF), 0x00000000);
            }
            if (hovered) {
                g.renderOutline(cx, cy, cardW, cardH, brColor);
            }

            // Rune Stone icon
            int runeSize = 42;
            int rx = cx + 6;
            int ry = cy + (cardH - runeSize) / 2;
            float bright = count > 0 ? (0.90F + 0.14F * pulse) : (hovered ? 0.72F : 0.44F);
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(bright, bright, bright, 1.0F);
            g.blit(RUNE_TEXTURES[i], rx, ry, 0.0F, 0.0F, runeSize, runeSize, runeSize, runeSize);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();

            // Branch name + count + affinity bar + stat bonus summary
            int tx = rx + runeSize + 5;
            g.drawString(this.font, branch.getDisplayName(), tx, cy + 8, brColor, true);
            String ptsText = count + " pt" + (count == 1 ? "" : "s");
            drawScaledLeft(g, ptsText + " (" + pct + "%)", tx, cy + 20, count > 0 ? COLOR_LABEL : COLOR_MUTED, 0.76F);

            // Affinity progress bar
            int barX = tx;
            int barY = cy + 31;
            int barW = cx + cardW - 8 - barX;
            g.fill(barX, barY, barX + barW, barY + 5, 0xFF1A1310);
            if (ratio > 0.0F) {
                int fillW = Math.max(2, Math.round(barW * ratio));
                g.fill(barX, barY, barX + fillW, barY + 5, brColor);
            }
            g.renderOutline(barX, barY, barW, 5, COLOR_DARK_LINE);

            // Short branch stat lines (hybrid Flat + % from SkillTreeTotals)
            yesman.epicfight.world.skilltree.SkillTreeTotals totals = PlayerSkillTreeData.getClientTotals();
            String line1, line2;
            switch (branch) {
                case STR -> {
                    line1 = "ATK +" + fmt(totals.flatAttackDamage()) + " (+" + fmtPct(totals.attackDamagePercent()) + ")";
                    line2 = "CDmg +" + fmtPct(totals.critDamageBonus());
                }
                case VIT -> {
                    line1 = "HP +" + fmt(totals.flatMaxHealth()) + " (+" + fmtPct(totals.maxHealthPercent()) + ")";
                    line2 = "ARM +" + fmt(totals.armorBonus());
                }
                case AGI -> {
                    line1 = "Crit +" + fmtPct(totals.critRate());
                    line2 = "ASpd +" + String.format("%.2f", totals.flatAttackSpeed()) + " (+" + fmtPct(totals.attackSpeedPercent()) + ")";
                }
                default -> {
                    line1 = "MAG +" + fmt(totals.flatMagicDamage()) + " (+" + fmtPct(totals.magicDamagePercent()) + ")";
                    line2 = "SP +" + fmtPct(totals.spellPower()) + " • CDR +" + fmtPct(totals.cooldownReduction()) + " • +" + Math.round(totals.flatMaxMana()) + " MP";
                }
            }
            drawScaledLeft(g, line1, tx, cy + 40, count > 0 ? 0xFFF0E4D4 : COLOR_MUTED, 0.70F);
            drawScaledLeft(g, line2, tx, cy + 49, count > 0 ? 0xFFF0E4D4 : COLOR_MUTED, 0.70F);
        }

        // --- BOTTOM RIGHT: Live Total Combat Stats ---
        int statY = y0 + 44 + 2 * (cardH + cardGap) + 4;
        int statH = 58;
        RpgGuiTheme.drawSlot(g, rightX, statY, rightW, statH);
        if (player != null) {
            double curHp = player.getHealth();
            double maxHp = player.getMaxHealth();
            double atk = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            double magBase = PlayerSkillTreeData.getMagicDamage(player);
            double spellPct = PlayerSkillTreeData.getSpellPower(player) * 100.0;
            double magEff = magBase * (1.0 + PlayerSkillTreeData.getSpellPower(player));
            double armor = player.getAttributeValue(Attributes.ARMOR);
            double dr = armor > 0.0 ? (armor / (armor + 100.0)) * 100.0 : 0.0;
            double atkSpd = player.getAttributeValue(Attributes.ATTACK_SPEED);
            double critRate = Math.min(100.0, PlayerSkillTreeData.getCritRate(player) * 100.0);
            double critDmg = PlayerSkillTreeData.getCritMultiplier(player) * 100.0;

            int col1 = rightX + 8;
            int col2 = rightX + rightW / 3 + 4;
            int col3 = rightX + (rightW * 2) / 3 + 2;

            drawScaledLeft(g, "HP: " + Math.round(curHp) + "/" + Math.round(maxHp), col1, statY + 8, 0xFFFF8787, 0.80F);
            drawScaledLeft(g, "ATK: " + String.format("%.1f", atk), col2, statY + 8, COLOR_TITLE, 0.80F);
            drawScaledLeft(g, "ARM: " + fmt(armor) + " (" + Math.round(dr) + "%)", col3, statY + 8, 0xFF8CE99A, 0.80F);

            drawScaledLeft(g, "CRIT: " + String.format("%.1f%%", critRate), col1, statY + 24, 0xFFFFE066, 0.80F);
            drawScaledLeft(g, "CRIT DMG: " + Math.round(critDmg) + "%", col2, statY + 24, 0xFFFFA94D, 0.80F);
            drawScaledLeft(g, "SPD: " + String.format("%.2f", atkSpd), col3, statY + 24, 0xFF7DD3FC, 0.80F);

            drawScaledLeft(g, "MAG: " + String.format("%.1f", magEff), col1, statY + 40, 0xFF5CC8FF, 0.80F);
            drawScaledLeft(g, "SPELL: +" + String.format("%.1f%%", spellPct), col2, statY + 40, 0xFFC084FC, 0.80F);
            drawScaledLeft(g, "CDR: " + Math.round(PlayerSkillTreeData.getCooldownReduction(player) * 100.0) + "%", col3, statY + 40, 0xFFA5D8FF, 0.80F);
        }

        // Render vanilla Minecraft Button widgets (auto-adapts to active resource pack!)
        super.render(g, mouseX, mouseY, partialTick);

        if (hoveredBranch != null) {
            int cnt = branchCounts.getOrDefault(hoveredBranch, 0);
            g.renderTooltip(this.font, Component.literal(hoveredBranch.getDisplayName() + " Branch — " + cnt + " node(s) • Click to open Skill Tree"), mouseX, mouseY);
        }
    }

    private static String resolveArchetype(Map<SkillTreeBranch, Integer> counts, int total) {
        if (total == 0) return "Novice";
        SkillTreeBranch first = null, second = null;
        int c1 = 0, c2 = 0;
        for (var e : counts.entrySet()) {
            int c = e.getValue();
            if (c > c1) {
                second = first; c2 = c1;
                first = e.getKey(); c1 = c;
            } else if (c > c2) {
                second = e.getKey(); c2 = c;
            }
        }
        if (first == null || c1 == 0) return "Novice";
        if (second != null && c2 >= Math.max(2, Math.round(c1 * 0.65F))) {
            return first.getDisplayName() + " / " + second.getDisplayName();
        }
        return switch (first) {
            case STR -> "Berserker (STR)";
            case VIT -> "Guardian (VIT)";
            case AGI -> "Assassin (AGI)";
            case INT -> "Arcanist (INT)";
            default -> "Balanced";
        };
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf(Math.round(v)) : String.format("%.1f", v);
    }

    private static String fmtPct(double v) {
        double p = v * 100.0;
        return (p == Math.rint(p) ? String.valueOf(Math.round(p)) : String.format("%.1f", p)) + "%";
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
        float anchorY = scTop + scH - 16.0F;

        g.enableScissor(scLeft, scTop, scLeft + scW, scTop + scH);
        InventoryScreen.renderEntityInInventory(g, centerX, anchorY, 48.0F, new Vector3f(0.0F, 0.0F, 0.0F), pose, cam, player);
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

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            if (inside(mouseX, mouseY, this.closeBtnX, this.closeBtnY, CLOSE_SIZE, CLOSE_SIZE)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                this.onClose();
                return true;
            }
            if (inside(mouseX, mouseY, this.portraitX, this.portraitY, this.portraitW, this.portraitH)) {
                this.draggingPortrait = true;
                return true;
            }
            for (int i = 0; i < 4; i++) {
                int[] b = this.runeCardBounds[i];
                if (inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.15F, 0.8F));
                    if (this.minecraft != null) {
                        this.minecraft.setScreen(new PassiveSkillTreeScreen(RUNE_BRANCHES[i]));
                    }
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) this.draggingPortrait = false;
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
            this.onClose();
            return true;
        }
        if (EpicFightKeyMappings.OPEN_SKILL_TREE.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new PassiveSkillTreeScreen());
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
