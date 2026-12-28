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
    private static final ResourceLocation STATUS_FRAME = EpicFightMod.identifier("textures/gui/status/status_frame.png");
    private static final ResourceLocation RUNE_STR = EpicFightMod.identifier("textures/gui/status/rune_str.png");
    private static final ResourceLocation RUNE_VIT = EpicFightMod.identifier("textures/gui/status/rune_vit.png");
    private static final ResourceLocation RUNE_AGI = EpicFightMod.identifier("textures/gui/status/rune_agi.png");
    private static final ResourceLocation RUNE_INT = EpicFightMod.identifier("textures/gui/status/rune_int.png");

    // Matched pixel-accurately to status_frame.png (840x480 -> 420x240) and displayed at compact UI_SCALE
    private static final float UI_SCALE = 0.80F;
    private static final int WIN_W = 420;
    private static final int WIN_H = 240;
    private static final int CLOSE_W = 16;
    private static final int CLOSE_H = 16;
    private static final int SKILL_BTN_X = 205;
    private static final int SKILL_BTN_Y = 210;
    private static final int SKILL_BTN_W = 81;
    private static final int SKILL_BTN_H = 16;
    private static final int CLOSE_BTN_BOTTOM_X = 299;
    private static final int CLOSE_BTN_BOTTOM_Y = 210;
    private static final int CLOSE_BTN_BOTTOM_W = 58;
    private static final int CLOSE_BTN_BOTTOM_H = 16;

    private static final int COLOR_TITLE = 0xFFF2D69A;
    private static final int COLOR_LABEL = 0xFFD9C7B4;
    private static final int COLOR_MUTED = 0xFFB09E8B;
    private static final int COLOR_GOOD = 0xFF8BE28B;
    private static final int COLOR_DARK_LINE = 0xFF281E1A;

    private float previewYaw = 180.0F;
    private boolean draggingPortrait = false;
    private int portraitX, portraitY, portraitW, portraitH;
    private int closeBtnX, closeBtnY;
    private int skillBtnX, skillBtnY;
    private int bottomCloseBtnX, bottomCloseBtnY;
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
        // Bottom Skill Tree (K) and Close (C) buttons are baked into status_frame.png
    }

    private double toLocalX(double mx) {
        float cx = this.width / 2.0F;
        return cx + (mx - cx) / UI_SCALE;
    }

    private double toLocalY(double my) {
        float cy = this.height / 2.0F;
        return cy + (my - cy) / UI_SCALE;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float time = (System.nanoTime() - this.openTimeNanos) / 1_000_000_000.0F;
        float pulse = 0.72F + 0.28F * Mth.sin(time * 3.0F);

        // Soft dim backdrop (no blur)
        g.fill(0, 0, this.width, this.height, 0x990A0807);

        double lmx = toLocalX(mouseX);
        double lmy = toLocalY(mouseY);
        int x0 = (this.width - WIN_W) / 2;
        int y0 = (this.height - WIN_H) / 2;

        g.pose().pushPose();
        g.pose().translate(this.width / 2.0F, this.height / 2.0F, 0.0F);
        g.pose().scale(UI_SCALE, UI_SCALE, 1.0F);
        g.pose().translate(-this.width / 2.0F, -this.height / 2.0F, 0.0F);

        // Drop shadow + ornate baked-in RPG Status frame (840x480 -> 420x240)
        g.fill(x0 + 4, y0 + 4, x0 + WIN_W + 4, y0 + WIN_H + 4, 0x88000000);
        RenderSystem.enableBlend();
        RenderSystem.setShaderTexture(0, STATUS_FRAME);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        g.blit(STATUS_FRAME, x0, y0, 0.0F, 0.0F, WIN_W, WIN_H, WIN_W, WIN_H);
        RenderSystem.disableBlend();

        // Title centered cleanly inside top-left ornate bronze banner (x=[30,112], y=[4,17])
        drawScaledCentered(g, "STATUS", x0 + 71, y0 + 8, COLOR_TITLE, 0.86F);

        // Hover hitbox aligned directly over baked-in top-right gold 'X' button (x=[402,418], y=[2,18])
        this.closeBtnX = x0 + 402;
        this.closeBtnY = y0 + 2;
        if (inside(lmx, lmy, this.closeBtnX, this.closeBtnY, CLOSE_W, CLOSE_H)) {
            g.renderOutline(this.closeBtnX, this.closeBtnY, CLOSE_W, CLOSE_H, 0xFFF2C94C);
        }

        LocalPlayer player = Minecraft.getInstance().player;
        Set<String> allocated = PlayerSkillTreeData.getClientAllocatedNodes();
        int skillPoints = PlayerSkillTreeData.getClientSkillPoints();

        // Count nodes per branch from Passive Skill Tree
        Map<SkillTreeBranch, Integer> branchCounts = new EnumMap<>(SkillTreeBranch.class);
        for (SkillTreeBranch b : RUNE_BRANCHES) branchCounts.put(b, 0);
        int totalInvested = 0;

        for (String id : allocated) {
            if (PassiveSkillTree.START_NODE_ID.equals(id)) continue;
            PassiveNode node = PassiveSkillTree.getNode(id);
            if (node == null) continue;
            SkillTreeBranch br = node.getBranch();
            if (branchCounts.containsKey(br)) {
                branchCounts.put(br, branchCounts.get(br) + 1);
                totalInvested++;
            }
        }

        // --- LEFT COLUMN: Live 3D Player Display Entity + Identity plaque ---
        this.portraitX = x0 + 21;
        this.portraitY = y0 + 38;
        this.portraitW = 101;
        this.portraitH = 152;

        if (player != null) {
            renderPlayerPortrait(g, this.portraitX + 2, this.portraitY + 2, this.portraitW - 4, this.portraitH - 4, this.previewYaw, player);
        }

        // Archetype badge tucked softly inside top edge of portrait cavity
        if (player != null) {
            drawScaledCentered(g, resolveArchetype(branchCounts, totalInvested), this.portraitX + this.portraitW / 2, this.portraitY + 5, 0xCCF2D69A, 0.62F);
        }
        drawScaledCentered(g, "Drag to Rotate", this.portraitX + this.portraitW / 2, this.portraitY + this.portraitH - 9, 0x88D9C7B4, 0.56F);

        // Identity nameplate (x=[20,123], y=[200,222])
        if (player != null) {
            int nameCx = x0 + 72;
            String name = player.getName().getString();
            CharacterRace race = CharacterRace.fromSkinTone(PlayerCharacterData.getClientSkinTone(player.getUUID()));
            drawScaledCentered(g, name, nameCx, y0 + 203, COLOR_TITLE, 0.78F);
            String meta = race.getDisplayName() + " • Lv." + player.experienceLevel + " • " + skillPoints + " pt";
            drawScaledCentered(g, meta, nameCx, y0 + 213, skillPoints > 0 ? COLOR_GOOD : COLOR_LABEL, 0.56F);
        }

        // Subtle total allocated count tucked cleanly above right affinity cards
        String totalLabel = totalInvested + " node" + (totalInvested == 1 ? "" : "s");
        drawScaledLeft(g, totalLabel, x0 + 404 - Math.round(this.font.width(totalLabel) * 0.62F), y0 + 24, COLOR_MUTED, 0.62F);

        // --- RIGHT COLUMN: 2x2 Rune Stone Resonance Cards (matched to red/green/gold/blue baked frames) ---
        int[] cardXs = { x0 + 155, x0 + 286, x0 + 155, x0 + 286 };
        int[] cardYs = { y0 + 32,  y0 + 32,  y0 + 90,  y0 + 90 };
        int[] cardWs = { 121,      119,      121,      119 };
        int cardH = 48;

        SkillTreeBranch hoveredBranch = null;
        yesman.epicfight.world.skilltree.SkillTreeTotals totals = PlayerSkillTreeData.getClientTotals();
        for (int i = 0; i < 4; i++) {
            SkillTreeBranch branch = RUNE_BRANCHES[i];
            int cx = cardXs[i];
            int cy = cardYs[i];
            int cw = cardWs[i];
            this.runeCardBounds[i][0] = cx;
            this.runeCardBounds[i][1] = cy;
            this.runeCardBounds[i][2] = cw;
            this.runeCardBounds[i][3] = cardH;

            int count = branchCounts.getOrDefault(branch, 0);
            float ratio = totalInvested > 0 ? (count / (float) totalInvested) : 0.0F;
            int pct = Math.round(ratio * 100.0F);
            boolean hovered = inside(lmx, lmy, cx, cy, cw, cardH);
            if (hovered) hoveredBranch = branch;

            int brColor = branch.getColor();
            if (hovered) {
                g.renderOutline(cx, cy, cw, cardH, brColor);
            }

            // Rune Stone icon centered cleanly inside baked-in square socket on left of card
            int runeSize = 26;
            int rx = cx + 12;
            int ry = cy + 11;
            float bright = count > 0 ? (0.92F + 0.14F * pulse) : (hovered ? 0.78F : 0.52F);
            RenderSystem.enableBlend();
            RenderSystem.setShaderTexture(0, RUNE_TEXTURES[i]);
            RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
            RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
            RenderSystem.setShaderColor(bright, bright, bright, 1.0F);
            g.blit(RUNE_TEXTURES[i], rx, ry, 0.0F, 0.0F, runeSize, runeSize, runeSize, runeSize);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();

            // Branch title + point count & affinity bar on right side
            int tx = cx + 48;
            drawScaledLeft(g, branch.getDisplayName(), tx, cy + 9, brColor, 0.72F);
            String ptsText = count + " (" + pct + "%)";
            drawScaledLeft(g, ptsText, cx + cw - 8 - Math.round(this.font.width(ptsText) * 0.58F), cy + 10, count > 0 ? COLOR_LABEL : COLOR_MUTED, 0.58F);

            // Affinity progress bar snugly inside upper baked-in horizontal track
            int barX = tx;
            int barY = cy + 19;
            int barW = cx + cw - 8 - barX;
            g.fill(barX, barY, barX + barW, barY + 4, 0xCC120D0B);
            if (ratio > 0.0F) {
                int fillW = Math.max(2, Math.round(barW * ratio));
                g.fill(barX, barY, barX + fillW, barY + 4, brColor);
            }

            // Short branch stat lines snugly inside lower baked-in track
            String line1, line2;
            switch (branch) {
                case STR -> {
                    line1 = "ATK +" + fmt(totals.flatAttackDamage()) + " (+" + fmtPct(totals.attackDamagePercent()) + ")";
                    line2 = "CDmg +" + fmtPct(totals.critDamageBonus());
                }
                case VIT -> {
                    line1 = "HP +" + fmt(totals.flatMaxHealth()) + " (+" + fmtPct(totals.maxHealthPercent()) + ")";
                    line2 = "MRes +" + fmtPct(totals.magicResistance()) + " Heal +" + fmtPct(totals.healingReceived());
                }
                case AGI -> {
                    line1 = "Crit +" + fmtPct(totals.critRate());
                    line2 = "ASpd +" + String.format("%.2f", totals.flatAttackSpeed()) + " (+" + fmtPct(totals.attackSpeedPercent()) + ")";
                }
                default -> {
                    line1 = "MAG +" + fmt(totals.flatMagicDamage()) + " (+" + fmtPct(totals.magicDamagePercent()) + ")";
                    line2 = "SP +" + fmtPct(totals.spellPower()) + " CDR +" + fmtPct(totals.cooldownReduction());
                }
            }
            drawScaledLeft(g, line1, tx, cy + 27, count > 0 ? 0xFFF0E4D4 : COLOR_MUTED, 0.56F);
            drawScaledLeft(g, line2, tx, cy + 35, count > 0 ? 0xFFF0E4D4 : COLOR_MUTED, 0.56F);
        }

        // --- BOTTOM RIGHT: 3x3 Live Total Combat Stats table (x=[155,240,324,407], y=[149,167,184,201]) ---
        if (player != null) {
            double curHp = player.getHealth();
            double maxHp = player.getMaxHealth();
            double atk = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            double atkSpd = player.getAttributeValue(Attributes.ATTACK_SPEED);
            double physP = yesman.epicfight.world.activeskill.ActiveSkillDamage.computePhysicalPower(atk, atkSpd);
            double rngR = yesman.epicfight.world.activeskill.ActiveSkillDamage.computeRangedPower(atk, totals.getBranchPoints(SkillTreeBranch.AGI));
            double magBase = PlayerSkillTreeData.getMagicDamage(player);
            double magEff = magBase * (1.0 + PlayerSkillTreeData.getSpellPower(player));
            double armor = player.getAttributeValue(Attributes.ARMOR);
            double dr = armor > 0.0 ? Math.min(80.0, armor * 4.0) : 0.0;
            double critRate = Math.min(100.0, PlayerSkillTreeData.getCritRate(player) * 100.0);
            double critDmg = PlayerSkillTreeData.getCritMultiplier(player) * 100.0;

            int c0 = x0 + 197;
            int c1 = x0 + 282;
            int c2 = x0 + 365;
            int r0 = y0 + 155;
            int r1 = y0 + 173;
            int r2 = y0 + 190;

            drawScaledCentered(g, "HP: " + Math.round(curHp) + "/" + Math.round(maxHp), c0, r0, 0xFFFF8787, 0.70F);
            drawScaledCentered(g, "P:" + String.format("%.1f", physP) + " (ATK " + String.format("%.1f", atk) + ")", c1, r0, COLOR_TITLE, 0.64F);
            drawScaledCentered(g, "ARM: " + fmt(armor) + " (" + Math.round(dr) + "%)", c2, r0, 0xFF8CE99A, 0.68F);

            drawScaledCentered(g, "CRIT: " + String.format("%.1f%%", critRate), c0, r1, 0xFFFFE066, 0.68F);
            drawScaledCentered(g, "CDMG: " + Math.round(critDmg) + "%", c1, r1, 0xFFFFA94D, 0.68F);
            drawScaledCentered(g, "SPD: " + String.format("%.2f", atkSpd), c2, r1, 0xFF7DD3FC, 0.68F);

            drawScaledCentered(g, "MAG: " + String.format("%.1f", magEff), c0, r2, 0xFF5CC8FF, 0.68F);
            drawScaledCentered(g, "RNG: " + String.format("%.1f", rngR), c1, r2, 0xFF52B788, 0.68F);
            drawScaledCentered(g, "CDR: " + Math.round(PlayerSkillTreeData.getCooldownReduction(player) * 100.0) + "%", c2, r2, 0xFFA5D8FF, 0.68F);
        }

        // --- BOTTOM BUTTONS overlaid directly on baked-in Gold & Iron buttons ---
        this.skillBtnX = x0 + SKILL_BTN_X;
        this.skillBtnY = y0 + SKILL_BTN_Y;
        boolean skillHover = inside(lmx, lmy, this.skillBtnX, this.skillBtnY, SKILL_BTN_W, SKILL_BTN_H);
        if (skillHover) {
            g.fill(this.skillBtnX + 1, this.skillBtnY + 1, this.skillBtnX + SKILL_BTN_W - 1, this.skillBtnY + SKILL_BTN_H - 1, 0x26FFE066);
            g.renderOutline(this.skillBtnX, this.skillBtnY, SKILL_BTN_W, SKILL_BTN_H, 0xFFF2C94C);
        }
        drawScaledCentered(g, "Skill Tree (K)", this.skillBtnX + SKILL_BTN_W / 2, this.skillBtnY + 5, skillHover ? 0xFFFFFFFF : 0xFF281A08, 0.72F);

        this.bottomCloseBtnX = x0 + CLOSE_BTN_BOTTOM_X;
        this.bottomCloseBtnY = y0 + CLOSE_BTN_BOTTOM_Y;
        boolean closeHover = inside(lmx, lmy, this.bottomCloseBtnX, this.bottomCloseBtnY, CLOSE_BTN_BOTTOM_W, CLOSE_BTN_BOTTOM_H);
        if (closeHover) {
            g.fill(this.bottomCloseBtnX + 1, this.bottomCloseBtnY + 1, this.bottomCloseBtnX + CLOSE_BTN_BOTTOM_W - 1, this.bottomCloseBtnY + CLOSE_BTN_BOTTOM_H - 1, 0x22FFFFFF);
            g.renderOutline(this.bottomCloseBtnX, this.bottomCloseBtnY, CLOSE_BTN_BOTTOM_W, CLOSE_BTN_BOTTOM_H, COLOR_TITLE);
        }
        drawScaledCentered(g, "Close (C)", this.bottomCloseBtnX + CLOSE_BTN_BOTTOM_W / 2, this.bottomCloseBtnY + 5, closeHover ? 0xFFF2D69A : COLOR_LABEL, 0.72F);

        g.pose().popPose();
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
        InventoryScreen.renderEntityInInventory(g, centerX, anchorY, 50.0F, new Vector3f(0.0F, 0.0F, 0.0F), pose, cam, player);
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
            double lmx = toLocalX(mouseX);
            double lmy = toLocalY(mouseY);
            if (inside(lmx, lmy, this.closeBtnX, this.closeBtnY, CLOSE_W, CLOSE_H)
                    || inside(lmx, lmy, this.bottomCloseBtnX, this.bottomCloseBtnY, CLOSE_BTN_BOTTOM_W, CLOSE_BTN_BOTTOM_H)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                this.onClose();
                return true;
            }
            if (inside(lmx, lmy, this.skillBtnX, this.skillBtnY, SKILL_BTN_W, SKILL_BTN_H)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                if (this.minecraft != null) {
                    this.minecraft.setScreen(new PassiveSkillTreeScreen());
                }
                return true;
            }
            if (inside(lmx, lmy, this.portraitX, this.portraitY, this.portraitW, this.portraitH)) {
                this.draggingPortrait = true;
                return true;
            }
            for (int i = 0; i < 4; i++) {
                int[] b = this.runeCardBounds[i];
                if (inside(lmx, lmy, b[0], b[1], b[2], b[3])) {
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
        if (EpicFightKeyMappings.SKILL_EDIT.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new ActiveSkillScreen());
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
