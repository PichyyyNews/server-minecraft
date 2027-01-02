package yesman.epicfight.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class CustomHudOverlay {
    // Custom cut HD RPG HUD sprites (assets/epicfight/textures/gui/hud/*.png)
    private static final ResourceLocation TEX_ACTION_BAR = EpicFightMod.identifier("textures/gui/hud/action_bar_bg.png");
    private static final ResourceLocation TEX_SLOT_GOLD = EpicFightMod.identifier("textures/gui/hud/slot_gold.png");
    private static final ResourceLocation TEX_SLOT_WOOD = EpicFightMod.identifier("textures/gui/hud/slot_wood.png");
    private static final ResourceLocation TEX_SLOT_STEEL = EpicFightMod.identifier("textures/gui/hud/slot_steel.png");
    private static final ResourceLocation TEX_SLOT_MANA = EpicFightMod.identifier("textures/gui/hud/slot_mana.png");
    private static final ResourceLocation TEX_DIVIDER = EpicFightMod.identifier("textures/gui/hud/divider_vert.png");
    private static final ResourceLocation TEX_PILL = EpicFightMod.identifier("textures/gui/hud/pill_frame.png");

    private static final ResourceLocation TEX_BAR_FRAME_HP = EpicFightMod.identifier("textures/gui/hud/bar_frame_hp.png");
    private static final ResourceLocation TEX_BAR_FILL_HP = EpicFightMod.identifier("textures/gui/hud/bar_fill_hp.png");
    private static final ResourceLocation TEX_BAR_FRAME_MED = EpicFightMod.identifier("textures/gui/hud/bar_frame_med.png");
    private static final ResourceLocation TEX_BAR_FILL_FOOD = EpicFightMod.identifier("textures/gui/hud/bar_fill_food.png");
    private static final ResourceLocation TEX_BAR_FILL_MANA = EpicFightMod.identifier("textures/gui/hud/bar_fill_mana.png");
    private static final ResourceLocation TEX_BAR_FILL_XP = EpicFightMod.identifier("textures/gui/hud/bar_fill_xp.png");

    private static final ResourceLocation TEX_ICON_HEART = EpicFightMod.identifier("textures/gui/hud/icon_heart.png");
    private static final ResourceLocation TEX_ICON_FOOD = EpicFightMod.identifier("textures/gui/hud/icon_food.png");
    private static final ResourceLocation TEX_ICON_MANA = EpicFightMod.identifier("textures/gui/hud/icon_mana.png");
    private static final ResourceLocation TEX_ICON_ARMOR = EpicFightMod.identifier("textures/gui/hud/icon_armor.png");
    private static final ResourceLocation TEX_ICON_LEVEL = EpicFightMod.identifier("textures/gui/hud/icon_level_frame.png");
    private static final ResourceLocation TEX_TARGET_CARD = EpicFightMod.identifier("textures/gui/hud/target_card.png");

    // Bottom-right quick-menu icons (Status / Passive Tree / Skill)
    private static final ResourceLocation TEX_MENU_STATUS = EpicFightMod.identifier("textures/gui/menu/status.png");
    private static final ResourceLocation TEX_MENU_PASSIVE = EpicFightMod.identifier("textures/gui/menu/passive_tree.png");
    private static final ResourceLocation TEX_MENU_SKILL = EpicFightMod.identifier("textures/gui/menu/skill.png");

    private static final float HUD_SCALE = 0.78F;
    private static final float TARGET_SCALE = 0.72F;
    private static final float ACTION_BAR_SCALE = 0.78F;
    private static final float QUICK_DOCK_SCALE = 0.78F;
    private static final int HUD_X = 0;
    private static final int HUD_Y = 0;

    private static float displayedHealthRatio = 1.0F;
    private static float displayedFoodRatio = 1.0F;
    private static float displayedManaRatio = 1.0F;

    // Point-gain notification tracking (initialized on first sync per session/player)
    private static java.util.UUID trackedPlayerUuid = null;
    private static int trackedPlayerTicks = 0;
    private static int lastSeenPassivePts = -1;
    private static int lastSeenSkillPts = -1;
    private static String pointToastText = "";
    private static int pointToastColor = 0xFFFFE066;
    private static long pointToastUntilMs = 0L;
    private static final long POINT_TOAST_DURATION_MS = 3800L;

    // Target monster frame state
    private static LivingEntity lastTarget = null;
    private static long lastTargetSeenMs = 0L;
    private static float displayedTargetRatio = 1.0F;

    // Low-HP red vignette + heartbeat warning state
    private static long nextHeartbeatMs = 0L;
    private static long nextDubMs = 0L;

    private CustomHudOverlay() {}

    @SubscribeEvent
    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        ResourceLocation name = event.getName();
        if (name.equals(VanillaGuiLayers.PLAYER_HEALTH)
                || name.equals(VanillaGuiLayers.FOOD_LEVEL)
                || name.equals(VanillaGuiLayers.ARMOR_LEVEL)
                || name.equals(VanillaGuiLayers.EXPERIENCE_BAR)
                || name.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)
                || name.equals(VanillaGuiLayers.SUBTITLE_OVERLAY)) {
            event.setCanceled(true);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && !mc.player.isCreative() && !mc.player.isSpectator()) {
            if (name.equals(VanillaGuiLayers.HOTBAR) || name.equals(VanillaGuiLayers.SELECTED_ITEM_NAME)) {
                event.setCanceled(true);
            }
        }
    }

    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator()) {
            return;
        }

        Player player = mc.player;
        float targetHp = Mth.clamp(player.getHealth() / Math.max(player.getMaxHealth(), 1.0F), 0.0F, 1.0F);
        float targetFood = Mth.clamp(player.getFoodData().getFoodLevel() / 20.0F, 0.0F, 1.0F);
        float curMana = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMana();
        float maxMana = Math.max(yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMaxMana(), 1.0F);
        float targetMana = Mth.clamp(curMana / maxMana, 0.0F, 1.0F);

        float dt = Math.min(deltaTracker.getGameTimeDeltaTicks(), 2.0F);
        float ease = 1.0F - (float) Math.pow(0.82, dt);
        displayedHealthRatio = Mth.lerp(ease, displayedHealthRatio, targetHp);
        displayedFoodRatio = Mth.lerp(ease, displayedFoodRatio, targetFood);
        displayedManaRatio = Mth.lerp(ease, displayedManaRatio, targetMana);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // Full-screen low-HP warning vignette (<10% soft red edges, <5% intense red + heartbeat)
        renderLowHealthWarning(g, mc, player, targetHp);

        float uiMult = yesman.epicfight.client.gui.screen.MmoSettingsScreen.getUiScaleMultiplier();

        // Top-left compact HUD cluster (HP / Food / Mana / XP / Armor)
        g.pose().pushPose();
        g.pose().translate(6.0F, 6.0F, 0.0F);
        g.pose().scale(HUD_SCALE * uiMult, HUD_SCALE * uiMult, 1.0F);

        int barX = HUD_X + 18;

        // 1. Health Bar (Wide ornate iron/bronze frame + glossy red fill)
        int hpY = HUD_Y;
        int hpW = 148;
        int hpH = 14;
        g.blit(TEX_ICON_HEART, HUD_X, hpY, 0, 0, 15, 15, 15, 15);
        drawTexturedBar(g, TEX_BAR_FRAME_HP, TEX_BAR_FILL_HP, barX, hpY + 1, hpW, hpH, 6, 3, displayedHealthRatio);
        int shownHp = Math.round(displayedHealthRatio * player.getMaxHealth());
        int maxHp = Math.round(player.getMaxHealth());
        drawBarText(g, mc, shownHp + " / " + maxHp, barX + hpW / 2, hpY + 5, 0.64F);

        // 2. Food Bar (Medium frame + warm orange fill)
        int foodY = hpY + 17;
        int medW = 112;
        int medH = 12;
        g.blit(TEX_ICON_FOOD, HUD_X + 1, foodY, 0, 0, 13, 13, 13, 13);
        drawTexturedBar(g, TEX_BAR_FRAME_MED, TEX_BAR_FILL_FOOD, barX, foodY + 1, medW, medH, 5, 3, displayedFoodRatio);
        drawBarText(g, mc, Math.round(displayedFoodRatio * 20.0F) + " / 20", barX + medW / 2, foodY + 4, 0.56F);

        // 3. Mana Bar (Medium frame + glossy cyan fill)
        int manaY = foodY + 15;
        g.blit(TEX_ICON_MANA, HUD_X + 1, manaY, 0, 0, 13, 13, 13, 13);
        drawTexturedBar(g, TEX_BAR_FRAME_MED, TEX_BAR_FILL_MANA, barX, manaY + 1, medW, medH, 5, 3, displayedManaRatio);
        drawBarText(g, mc, Math.round(curMana) + " / " + Math.round(maxMana), barX + medW / 2, manaY + 4, 0.56F);

        // 4. XP Bar + Ornate Level Emblem
        int xpY = manaY + 15;
        float xpRatio = Mth.clamp(player.experienceProgress, 0.0F, 1.0F);
        g.blit(TEX_ICON_LEVEL, HUD_X, xpY - 1, 0, 0, 15, 15, 15, 15);
        String lvStr = String.valueOf(player.experienceLevel);
        drawBarText(g, mc, lvStr, HUD_X + 8, xpY + 4, 0.56F, 0xFFB9F664);
        drawTexturedBar(g, TEX_BAR_FRAME_MED, TEX_BAR_FILL_XP, barX, xpY + 2, medW, 9, 5, 2, xpRatio);
        drawBarText(g, mc, "Lv." + player.experienceLevel + "  " + Math.round(xpRatio * 100.0F) + "%", barX + medW / 2, xpY + 4, 0.48F);

        // 5. Armor & Hyperbolic Damage Reduction Pill Badge
        int armorY = xpY + 16;
        double armor = Math.max(0.0D, player.getAttributeValue(Attributes.ARMOR));
        int drPct = (int) Math.round((armor / (armor + 100.0D)) * 100.0D);
        g.blit(TEX_ICON_ARMOR, HUD_X + 1, armorY, 0, 0, 13, 13, 13, 13);
        String armorLabel = Math.round(armor) + " (" + drPct + "% DR)";
        int pillW = Math.max(66, Math.round(mc.font.width(armorLabel) * 0.64F) + 18);
        g.blit(TEX_PILL, barX, armorY, 0, 0, pillW, 13, pillW, 13);
        drawBarText(g, mc, armorLabel, barX + pillW / 2, armorY + 4, 0.60F, 0xFF9AC5FF);

        g.pose().popPose();

        // 6. Target Monster Card (compact nameplate moved to TOP-CENTER of screen)
        renderTargetFrame(g, mc, player, ease);

        // 7. Bottom Ornate MMORPG Action Bar: [Z] Weapon + [1][2][3] Flasks + [Q][E][R][T][G] Skills
        if (!player.isCreative() && !player.isSpectator()) {
            renderSurvivalActionBar(g, mc, player);
        }

        // 8. Bottom-Right Quick Menu Icons: [C] Status, [K] Passive Tree, [J] Skill + Point Badges & Gain Toast
        renderBottomRightMenuDock(g, mc, player);

        RenderSystem.disableBlend();
    }

    private static void renderBottomRightMenuDock(GuiGraphics g, Minecraft mc, Player player) {
        int passivePts = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getClientSkillPoints();
        int skillPts = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientPoints();
        long nowMs = System.currentTimeMillis();

        // Reset baseline on player switch / early login ticks so initial server sync doesn't trigger a fake toast
        if (trackedPlayerUuid == null || !trackedPlayerUuid.equals(player.getUUID())) {
            trackedPlayerUuid = player.getUUID();
            trackedPlayerTicks = 0;
            lastSeenPassivePts = passivePts;
            lastSeenSkillPts = skillPts;
            pointToastUntilMs = 0L;
        } else if (trackedPlayerTicks < 40) {
            trackedPlayerTicks++;
            lastSeenPassivePts = passivePts;
            lastSeenSkillPts = skillPts;
        } else {
            int pDelta = passivePts - lastSeenPassivePts;
            int sDelta = skillPts - lastSeenSkillPts;
            if (pDelta > 0 && sDelta > 0) {
                pointToastText = "+" + pDelta + " Passive  +" + sDelta + " Skill Pt!";
                pointToastColor = 0xFFFFE57F;
                pointToastUntilMs = nowMs + POINT_TOAST_DURATION_MS;
            } else if (pDelta > 0) {
                pointToastText = "+" + pDelta + " Passive Point!";
                pointToastColor = 0xFF7BE88C;
                pointToastUntilMs = nowMs + POINT_TOAST_DURATION_MS;
            } else if (sDelta > 0) {
                pointToastText = "+" + sDelta + " Skill Point!";
                pointToastColor = 0xFF7AD7FF;
                pointToastUntilMs = nowMs + POINT_TOAST_DURATION_MS;
            }
            lastSeenPassivePts = passivePts;
            lastSeenSkillPts = skillPts;
        }

        int slotSize = 22;
        int gap = 7;
        int totalW = slotSize * 3 + gap * 2;
        int x0 = -totalW;
        int y0 = -slotSize - 6;

        String kStatus = shortKeyLabel(yesman.epicfight.client.input.EpicFightKeyMappings.OPEN_STATUS, "C");
        String kPassive = shortKeyLabel(yesman.epicfight.client.input.EpicFightKeyMappings.OPEN_SKILL_TREE, "K");
        String kSkill = shortKeyLabel(yesman.epicfight.client.input.EpicFightKeyMappings.SKILL_EDIT, "J");

        g.pose().pushPose();
        g.pose().translate(g.guiWidth() - 8.0F, g.guiHeight() - 5.0F, 0.0F);
        float dockScale = QUICK_DOCK_SCALE * yesman.epicfight.client.gui.screen.MmoSettingsScreen.getUiScaleMultiplier();
        g.pose().scale(dockScale, dockScale, 1.0F);

        drawMenuDockSlot(g, mc, x0, y0, slotSize, TEX_MENU_STATUS, kStatus, 0);
        drawMenuDockSlot(g, mc, x0 + (slotSize + gap), y0, slotSize, TEX_MENU_PASSIVE, kPassive, passivePts);
        drawMenuDockSlot(g, mc, x0 + (slotSize + gap) * 2, y0, slotSize, TEX_MENU_SKILL, kSkill, skillPts);

        // Lightweight floating text notification above the icons when new points are earned
        if (nowMs < pointToastUntilMs && !pointToastText.isEmpty()) {
            long rem = pointToastUntilMs - nowMs;
            float alpha = rem < 650L ? Mth.clamp(rem / 650.0F, 0.0F, 1.0F) : 1.0F;
            float rise = Math.min(1.0F, (POINT_TOAST_DURATION_MS - rem) / 220.0F);
            int ty = y0 - 11 - Math.round(rise * 3.0F);
            float tScale = 0.68F;
            int textW = Math.round(mc.font.width(pointToastText) * tScale);
            int rgb = (pointToastColor & 0x00FFFFFF) | (Math.round(alpha * 255.0F) << 24);
            g.pose().pushPose();
            g.pose().translate(-textW, ty, 210.0F);
            g.pose().scale(tScale, tScale, 1.0F);
            g.drawString(mc.font, pointToastText, 0, 0, rgb, true);
            g.pose().popPose();
        }

        g.pose().popPose();
    }

    private static void drawMenuDockSlot(GuiGraphics g, Minecraft mc, int x, int y, int size,
                                         ResourceLocation icon, String keyLabel, int badgePoints) {
        boolean hasPts = badgePoints > 0;

        // Clean borderless icon only
        RenderSystem.enableBlend();
        g.blit(icon, x, y, 0.0F, 0.0F, size, size, size, size);

        // Plain shadowed keybind label underneath (no box/border)
        float kScale = 0.62F;
        int kw = Math.round(mc.font.width(keyLabel) * kScale);
        g.pose().pushPose();
        g.pose().translate(x + (size - kw) / 2.0F, y + size + 1.0F, 195.0F);
        g.pose().scale(kScale, kScale, 1.0F);
        g.drawString(mc.font, keyLabel, 0, 0, hasPts ? 0xFFFFE57F : 0xFFE6D6C2, true);
        g.pose().popPose();

        // Clean red point count number (no background box) at top-right corner when points are available
        if (hasPts) {
            String bTxt = badgePoints > 99 ? "99+" : String.valueOf(badgePoints);
            float bScale = 0.62F;
            int btw = Math.round(mc.font.width(bTxt) * bScale);
            g.pose().pushPose();
            g.pose().translate(x + size - btw + 3.0F, y - 2.0F, 210.0F);
            g.pose().scale(bScale, bScale, 1.0F);
            g.drawString(mc.font, bTxt, 0, 0, 0xFFFF5252, true);
            g.pose().popPose();
        }
    }

    private static String shortKeyLabel(net.minecraft.client.KeyMapping mapping, String fallback) {
        if (mapping == null || mapping.isUnbound()) return fallback;
        String s = mapping.getTranslatedKeyMessage().getString().trim().toUpperCase(java.util.Locale.ROOT);
        if (s.isEmpty()) return fallback;
        if (s.length() > 3) return s.substring(0, 3);
        return s;
    }

    private static void renderSurvivalActionBar(GuiGraphics g, Minecraft mc, Player player) {
        int wepSize = 26;
        int slotSize = 23;
        int gap = 3;
        int divW = 6;
        int padX = 13;
        int contentW = wepSize + (4 + divW + 4) + (3 * slotSize + 2 * gap) + (4 + divW + 4) + (5 * slotSize + 4 * gap);
        int barW = contentW + padX * 2;
        int barH = 40;
        int bx = -barW / 2;
        int by = -barH;

        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2.0F, g.guiHeight() - 4.0F, 0.0F);
        float barScale = ACTION_BAR_SCALE * yesman.epicfight.client.gui.screen.MmoSettingsScreen.getUiScaleMultiplier();
        g.pose().scale(barScale, barScale, 1.0F);

        // Ornate metal/bronze action bar frame
        g.blit(TEX_ACTION_BAR, bx, by, 0, 0, barW, barH, barW, barH);

        // Main Weapon slot (locked slot 0, Z to sheathe/draw)
        int wx = bx + padX;
        int wy = by + (barH - wepSize) / 2;
        boolean sheathed = yesman.epicfight.world.inventory.WeaponSheatheManager.isClientSheathed();
        g.blit(TEX_SLOT_GOLD, wx, wy, 0, 0, wepSize, wepSize, wepSize, wepSize);
        var weapon = player.getInventory().getItem(0);
        if (!weapon.isEmpty()) {
            g.renderItem(weapon, wx + 5, wy + 5);
            g.renderItemDecorations(mc.font, weapon, wx + 5, wy + 5);
            if (sheathed) {
                g.fill(wx + 4, wy + 4, wx + wepSize - 4, wy + wepSize - 4, 0x66000000);
            }
        }
        drawMiniKey(g, mc, "Z", wx + 4, wy + 3, sheathed ? 0xFFB09E8B : 0xFFF2C94C);

        // Divider 1
        int d1x = wx + wepSize + 4;
        g.blit(TEX_DIVIDER, d1x, by + 5, 0, 0, divW, barH - 10, divW, barH - 10);

        // 3 Quick Flask slots (slots 1, 2, 3) with warm wooden RPG frames
        int qStartX = d1x + divW + 4;
        int qy = by + (barH - slotSize) / 2;
        for (int i = 0; i < 3; i++) {
            int invSlot = 1 + i;
            int qx = qStartX + i * (slotSize + gap);
            g.blit(TEX_SLOT_WOOD, qx, qy, 0, 0, slotSize, slotSize, slotSize, slotSize);
            var stack = player.getInventory().getItem(invSlot);
            if (!stack.isEmpty()) {
                g.renderItem(stack, qx + 4, qy + 4);
                g.renderItemDecorations(mc.font, stack, qx + 4, qy + 4);
            }
            float holdProg = yesman.epicfight.world.inventory.QuickSlotUseManager.getClientHoldProgress(invSlot);
            if (holdProg > 0.0F) {
                int inner = slotSize - 6;
                int fillH = Math.round(inner * holdProg);
                g.pose().pushPose();
                g.pose().translate(0.0F, 0.0F, 190.0F);
                g.fill(qx + 3, qy + slotSize - 3 - fillH, qx + slotSize - 3, qy + slotSize - 3, 0x668BE28B);
                g.renderOutline(qx + 1, qy + 1, slotSize - 2, slotSize - 2, 0xFF8BE28B);
                g.pose().popPose();
            }
            drawMiniKey(g, mc, String.valueOf(i + 1), qx + 4, qy + 3, holdProg > 0.0F ? 0xFF8BE28B : 0xFFF2D69A);
        }

        // Divider 2
        int d2x = qStartX + 3 * slotSize + 2 * gap + 4;
        g.blit(TEX_DIVIDER, d2x, by + 5, 0, 0, divW, barH - 10, divW, barH - 10);

        // 5 Skill Slots (Q, E, R, T, G) with steel frames (glowing ice-blue frame when low mana!)
        String[] skillKeys = yesman.epicfight.world.activeskill.ActiveSkillCatalog.SLOT_KEYS;
        int sStartX = d2x + divW + 4;
        float clientMana = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMana();
        for (int i = 0; i < skillKeys.length; i++) {
            int sx = sStartX + i * (slotSize + gap);
            String sid = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotSkill(i);
            var entry = yesman.epicfight.world.activeskill.ActiveSkillCatalog.get(sid);
            boolean lowMana = entry != null && clientMana < entry.manaCost();
            g.blit(lowMana ? TEX_SLOT_MANA : TEX_SLOT_STEEL, sx, qy, 0, 0, slotSize, slotSize, slotSize, slotSize);

            if (entry != null) {
                int cdTicks = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotCooldown(i);
                int maxCd = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotMaxCooldown(i);
                int charges = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotCharges(i);
                int castDelay = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotCastDelay(i);
                boolean isCharged = entry.maxCharges() > 1;
                boolean onLockout = isCharged ? (charges <= 0 && cdTicks > 0) : (cdTicks > 0);
                RenderSystem.enableBlend();
                if (onLockout || lowMana) {
                    RenderSystem.setShaderColor(0.55F, 0.55F, 0.62F, 0.85F);
                } else if (isCharged && castDelay > 0) {
                    RenderSystem.setShaderColor(0.70F, 0.70F, 0.74F, 0.92F);
                }
                g.blit(entry.icon(), sx + 4, qy + 4, 0.0F, 0.0F, slotSize - 8, slotSize - 8, slotSize - 8, slotSize - 8);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

                if (onLockout) {
                    float ratio = Mth.clamp(cdTicks / (float) Math.max(1, maxCd), 0.0F, 1.0F);
                    int fillH = Math.round((slotSize - 6) * ratio);
                    g.pose().pushPose();
                    g.pose().translate(0.0F, 0.0F, 190.0F);
                    g.fill(sx + 3, qy + slotSize - 3 - fillH, sx + slotSize - 3, qy + slotSize - 3, 0x99000000);
                    String cdTxt = String.format("%.1f", cdTicks / 20.0F);
                    g.pose().translate(sx + slotSize / 2.0F, qy + 9.0F, 10.0F);
                    g.pose().scale(0.58F, 0.58F, 1.0F);
                    g.drawString(mc.font, cdTxt, -mc.font.width(cdTxt) / 2, 0, 0xFFFFFFFF, true);
                    g.pose().popPose();
                } else {
                    if (isCharged && cdTicks > 0 && charges < entry.maxCharges()) {
                        float regenProg = 1.0F - Mth.clamp(cdTicks / (float) Math.max(1, entry.cooldownTicks()), 0.0F, 1.0F);
                        int innerW = slotSize - 8;
                        int barWFill = Math.round(innerW * regenProg);
                        g.pose().pushPose();
                        g.pose().translate(0.0F, 0.0F, 190.0F);
                        g.fill(sx + 4, qy + slotSize - 5, sx + slotSize - 4, qy + slotSize - 3, 0x88000000);
                        if (barWFill > 0) {
                            g.fill(sx + 4, qy + slotSize - 5, sx + 4 + barWFill, qy + slotSize - 3, 0xEEFFE066);
                        }
                        g.pose().popPose();
                    }
                    if (lowMana) {
                        g.pose().pushPose();
                        g.pose().translate(0.0F, 0.0F, 195.0F);
                        g.fill(sx + 3, qy + 3, sx + slotSize - 3, qy + slotSize - 3, 0x550B1829);
                        drawNoManaIcon(g, sx + slotSize / 2, qy + slotSize / 2);
                        g.pose().popPose();
                    }
                }
                if (isCharged) {
                    String cTxt = String.valueOf(charges);
                    g.pose().pushPose();
                    g.pose().translate(sx + slotSize - 4.0F, qy + slotSize - 8.5F, 210.0F);
                    g.pose().scale(0.54F, 0.54F, 1.0F);
                    g.drawString(mc.font, cTxt, -mc.font.width(cTxt), 0, charges > 0 ? 0xFFFFFFFF : 0xFFFF7777, true);
                    g.pose().popPose();
                }
            }
            drawMiniKey(g, mc, skillKeys[i], sx + 4, qy + 3, entry != null ? 0xFFF2D69A : 0xFF9AC5FF);
        }

        // Manual pickup prompt using ornate pill banner right above action bar
        if (mc.screen == null) {
            var nearest = yesman.epicfight.world.inventory.MmoInventoryEvents.getClientNearestGroundItem();
            if (nearest != null && nearest.isAlive() && !nearest.getItem().isEmpty()) {
                var itemStack = nearest.getItem();
                String name = itemStack.getHoverName().getString();
                if (name.length() > 24) {
                    name = name.substring(0, 23) + "…";
                }
                String qty = itemStack.getCount() > 1 ? " x" + itemStack.getCount() : "";
                String keyPrefix = "[F] ";
                float scale = 0.72F;
                int textW = Math.round(mc.font.width(keyPrefix + name + qty) * scale);
                int pillW = Math.max(84, textW + 24);
                int pillH = 18;
                int px = -pillW / 2;
                int py = by - pillH - 4;

                RenderSystem.enableBlend();
                g.blit(TEX_PILL, px, py, 0, 0, pillW, pillH, pillW, pillH);
                g.pose().pushPose();
                g.pose().translate(px + (pillW - textW) / 2.0F, py + 6.0F, 200.0F);
                g.pose().scale(scale, scale, 1.0F);
                int keyW = mc.font.width(keyPrefix);
                g.drawString(mc.font, keyPrefix, 0, 0, 0xFFF2C94C, true);
                g.drawString(mc.font, name + qty, keyW, 0, 0xFFFFFFFF, true);
                g.pose().popPose();
            }
        }

        g.pose().popPose();
    }

    private static void renderTargetFrame(GuiGraphics g, Minecraft mc, Player player, float easeFactor) {
        LivingEntity hovered = findCrosshairLivingEntity(mc, player, 24.0D);
        long now = System.currentTimeMillis();
        if (hovered != null) {
            if (hovered != lastTarget) {
                displayedTargetRatio = Mth.clamp(hovered.getHealth() / Math.max(hovered.getMaxHealth(), 1.0F), 0.0F, 1.0F);
            }
            lastTarget = hovered;
            lastTargetSeenMs = now;
        } else if (lastTarget != null && (!lastTarget.isAlive() || lastTarget.isRemoved() || now - lastTargetSeenMs > 1000L)) {
            lastTarget = null;
        }
        if (lastTarget == null) return;

        LivingEntity target = lastTarget;
        float maxHp = Math.max(target.getMaxHealth(), 1.0F);
        float hp = Mth.clamp(target.getHealth(), 0.0F, maxHp);
        displayedTargetRatio = Mth.lerp(easeFactor, displayedTargetRatio, hp / maxHp);

        int cardW = 156;
        int cardH = 34;
        int x = -cardW / 2;
        int y = 0;

        float originX = g.guiWidth() / 2.0F;
        float originY = 5.0F;
        float tgtScale = TARGET_SCALE * yesman.epicfight.client.gui.screen.MmoSettingsScreen.getUiScaleMultiplier();

        // Exact pixel wells measured from assets/epicfight/textures/gui/hud/target_card.png (280 x 62)
        float sx = cardW / 280.0F;
        float sy = cardH / 62.0F;

        float portX = x + 14.0F * sx;
        float portY = y + 13.0F * sy;
        float portW = 35.0F * sx;
        float portH = 36.0F * sy;

        float nameWellX = x + 58.0F * sx;
        float nameWellY = y + 13.0F * sy;
        float nameWellW = 141.0F * sx;
        float nameWellH = 12.0F * sy;
        float nameCenterY = nameWellY + nameWellH * 0.5F;

        float hpX = x + 58.0F * sx;
        float hpY = y + 31.0F * sy;
        float hpW = 208.0F * sx;
        float hpH = 18.0F * sy;

        g.pose().pushPose();
        g.pose().translate(originX, originY, 0.0F);
        g.pose().scale(tgtScale, tgtScale, 1.0F);

        g.blit(TEX_TARGET_CARD, x, y, 0, 0, cardW, cardH, cardW, cardH);

        // Left portrait well: live 3D entity preview fitted & scissored cleanly inside the frame
        renderTargetPortrait(g, target, originX, originY, tgtScale, portX, portY, portW, portH);

        // Name (centered straight inside the top-right recessed well)
        float nameScale = 0.54F;
        float maxNameW = nameWellW - 6.0F;
        String mobName = trimToScaledWidth(mc, target.getDisplayName().getString(), maxNameW, nameScale);
        drawScaledStringF(g, mc, mobName, nameWellX + 3.0F, nameCenterY - 3.5F * nameScale, 0xFFFFE57F, nameScale);

        // Optional DR % badge cleanly aligned in the open strip to the right of the name well
        double mobArmor = Math.max(0.0D, target.getAttributeValue(Attributes.ARMOR));
        int mobDr = (int) Math.round((mobArmor / (mobArmor + 100.0D)) * 100.0D);
        if (mobDr > 0) {
            float drScale = 0.48F;
            String drText = mobDr + "% DR";
            float drW = mc.font.width(drText) * drScale;
            drawScaledStringF(g, mc, drText, hpX + hpW - 1.0F - drW, nameCenterY - 3.5F * drScale, 0xFF9AC5FF, drScale);
        }

        // Bottom track inside target card: glossy HP fill fitted flush inside the recessed dark well
        int texBarW = 116;
        int texBarH = 10;
        int fillW = Math.round(texBarW * Mth.clamp(displayedTargetRatio, 0.0F, 1.0F));
        if (fillW > 0) {
            g.pose().pushPose();
            g.pose().translate(hpX, hpY, 0.0F);
            g.pose().scale(hpW / texBarW, hpH / texBarH, 1.0F);
            g.blit(TEX_BAR_FILL_HP, 0, 0, 0.0F, 0.0F, fillW, texBarH, texBarW, texBarH);
            g.pose().popPose();
        }
        float hpTextScale = 0.56F;
        String hpText = Math.round(hp) + " / " + Math.round(maxHp);
        drawBarTextF(g, mc, hpText, hpX + hpW * 0.5F, hpY + hpH * 0.5F - 3.5F * hpTextScale, hpTextScale, 0xFFFFFFFF);

        g.pose().popPose();
    }

    private static void renderTargetPortrait(GuiGraphics g, LivingEntity target,
                                             float originX, float originY, float tgtScale,
                                             float portX, float portY, float portW, float portH) {
        float entH = Math.max(0.45F, target.getBbHeight());
        float entW = Math.max(0.45F, target.getBbWidth());
        float scaleByH = (portH - 3.8F) / entH;
        float scaleByW = (portW - 3.8F) / (entW * 1.25F);
        float entScale = Mth.clamp(Math.min(scaleByH, scaleByW), 2.5F, 18.0F);

        float centerX = portX + portW * 0.5F;
        float centerY = portY + portH * 0.5F;
        float anchorY = centerY + (entH * entScale) * 0.5F;

        int scL = (int) Math.floor(originX + (portX + 0.15F) * tgtScale);
        int scT = (int) Math.floor(originY + (portY + 0.15F) * tgtScale);
        int scR = (int) Math.ceil(originX + (portX + portW - 0.15F) * tgtScale);
        int scB = (int) Math.ceil(originY + (portY + portH - 0.15F) * tgtScale);
        if (scR <= scL || scB <= scT) return;

        float prevBody = target.yBodyRot, prevBodyO = target.yBodyRotO;
        float prevYaw = target.getYRot(), prevYawO = target.yRotO;
        float prevHead = target.yHeadRot, prevHeadO = target.yHeadRotO;
        float prevPitch = target.getXRot(), prevPitchO = target.xRotO;

        PlayerPatch<?> playerPatch = (target instanceof Player p)
                ? EpicFightCapabilities.getEntityPatch(p, PlayerPatch.class)
                : null;
        float prevPatchYaw = 0.0F, prevPatchYawO = 0.0F;
        if (playerPatch != null) {
            prevPatchYaw = playerPatch.getYRot();
            prevPatchYawO = playerPatch.getYRotO();
        }

        // Slight 3/4 view facing inward toward the target name & HP bar
        float previewYaw = 158.0F;
        float previewHeadYaw = 166.0F;
        boolean rendered = false;
        try {
            if (playerPatch != null) {
                playerPatch.setModelYRot(previewYaw, false);
                playerPatch.setYRotO(previewYaw);
            }
            target.yBodyRot = previewYaw;
            target.yBodyRotO = previewYaw;
            target.setYRot(previewYaw);
            target.yRotO = previewYaw;
            target.yHeadRot = previewHeadYaw;
            target.yHeadRotO = previewHeadYaw;
            target.setXRot(0.0F);
            target.xRotO = 0.0F;

            Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
            Quaternionf cam = new Quaternionf();

            g.enableScissor(scL, scT, scR, scB);
            InventoryScreen.renderEntityInInventory(g, centerX, anchorY, entScale, new Vector3f(0.0F, 0.0F, 0.0F), pose, cam, target);
            g.disableScissor();
            rendered = true;
        } catch (Throwable ignored) {
            try {
                g.disableScissor();
            } catch (Throwable ignored2) {}
        } finally {
            target.yBodyRot = prevBody;
            target.yBodyRotO = prevBodyO;
            target.setYRot(prevYaw);
            target.yRotO = prevYawO;
            target.yHeadRot = prevHead;
            target.yHeadRotO = prevHeadO;
            target.setXRot(prevPitch);
            target.xRotO = prevPitchO;
            if (playerPatch != null) {
                playerPatch.setModelYRot(prevPatchYaw, false);
                playerPatch.setYRotO(prevPatchYawO);
            }
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }

        if (!rendered) {
            g.blit(TEX_ICON_ARMOR, Math.round(centerX - 6.5F), Math.round(centerY - 6.5F), 0, 0, 13, 13, 13, 13);
        }
    }

    private static String trimToScaledWidth(Minecraft mc, String text, float maxScaledWidth, float scale) {
        if (mc.font.width(text) * scale <= maxScaledWidth) {
            return text;
        }
        String ellipsis = "…";
        float avail = maxScaledWidth - mc.font.width(ellipsis) * scale;
        if (avail <= 0.0F) {
            return ellipsis;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (mc.font.width(sb.toString() + c) * scale > avail) {
                break;
            }
            sb.append(c);
        }
        return sb.append(ellipsis).toString();
    }

    private static void drawTexturedBar(GuiGraphics g, ResourceLocation frameTex, ResourceLocation fillTex,
                                        int x, int y, int w, int h, int padX, int padY, float ratio) {
        g.blit(frameTex, x, y, 0, 0, w, h, w, h);
        int innerW = w - padX * 2;
        int innerH = h - padY * 2;
        int fillW = Math.round(innerW * Mth.clamp(ratio, 0.0F, 1.0F));
        if (fillW > 0 && innerH > 0) {
            g.blit(fillTex, x + padX, y + padY, 0.0F, 0.0F, fillW, innerH, innerW, innerH);
        }
    }

    private static void drawMiniKey(GuiGraphics g, Minecraft mc, String key, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 200.0F);
        g.pose().scale(0.54F, 0.54F, 1.0F);
        g.drawString(mc.font, key, 0, 0, color, true);
        g.pose().popPose();
    }

    private static LivingEntity findCrosshairLivingEntity(Minecraft mc, Player player, double maxDist) {
        if (mc.crosshairPickEntity instanceof LivingEntity living && living.isAlive()) {
            return living;
        }
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(maxDist));
        AABB box = player.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.0D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                player, eye, end, box,
                (Entity e) -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e.isPickable(),
                maxDist * maxDist
        );
        return (hit != null && hit.getEntity() instanceof LivingEntity living) ? living : null;
    }

    private static void drawScaledString(GuiGraphics g, Minecraft mc, String text, int x, int y, int color, float scale) {
        drawScaledStringF(g, mc, text, x, y, color, scale);
    }

    private static void drawScaledStringF(GuiGraphics g, Minecraft mc, String text, float x, float y, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(mc.font, text, 0, 0, color, true);
        g.pose().popPose();
    }

    private static void renderLowHealthWarning(GuiGraphics g, Minecraft mc, Player player, float hpRatio) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || hpRatio > 0.105F) {
            nextHeartbeatMs = 0L;
            nextDubMs = 0L;
            return;
        }

        long now = System.currentTimeMillis();
        boolean critical = hpRatio < 0.055F;

        // Smooth, unmistakable pulsing crimson border:
        // - 5%..10% HP: clear deep red edge vignette (~26% depth, outer alpha 105..155/255)
        // - < 5% HP   : intense bright-crimson edge (~38% depth, outer alpha 180..240/255) + heartbeat wash + double-beat SFX
        float outerAlphaF;
        float washAlphaF = 0.0F;
        if (critical) {
            float beat = (now % 820L) / 820.0F;
            float pulse = (beat < 0.15F) ? (float) Math.sin(beat / 0.15F * Math.PI)
                    : (beat >= 0.22F && beat < 0.35F) ? 0.68F * (float) Math.sin((beat - 0.22F) / 0.13F * Math.PI)
                    : 0.0F;
            float sev = Mth.clamp(1.0F - (hpRatio / 0.055F), 0.0F, 1.0F);
            outerAlphaF = Mth.clamp(0.70F + sev * 0.12F + pulse * 0.20F, 0.68F, 0.96F);
            washAlphaF = Mth.clamp(0.06F + sev * 0.06F + pulse * 0.14F, 0.05F, 0.26F);

            if (now >= nextHeartbeatMs) {
                nextHeartbeatMs = now + 820L;
                nextDubMs = now + 185L;
                if (!mc.isPaused()) {
                    mc.getSoundManager().play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                    net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, 1.10F, 1.0F));
                    mc.getSoundManager().play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                    net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.52F, 0.52F));
                }
            } else if (nextDubMs > 0L && now >= nextDubMs) {
                nextDubMs = 0L;
                if (!mc.isPaused()) {
                    mc.getSoundManager().play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                    net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.45F, 0.34F));
                }
            }
        } else {
            nextHeartbeatMs = 0L;
            nextDubMs = 0L;
            float t = Mth.clamp((0.105F - hpRatio) / 0.05F, 0.0F, 1.0F);
            float slowPulse = 0.5F + 0.5F * (float) Math.sin(now * 0.005D);
            outerAlphaF = Mth.lerp(t, 0.40F, 0.62F) * (0.78F + 0.22F * slowPulse);
        }

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        float depthFrac = critical ? 0.38F : 0.26F;
        float ex = Math.max(40.0F, sw * depthFrac);
        float ey = Math.max(32.0F, sh * depthFrac);

        int r = critical ? 220 : 195;
        int gr = critical ? 8 : 14;
        int b = critical ? 12 : 18;
        int aOut = Mth.clamp((int) (outerAlphaF * 255.0F), 0, 245);
        int aWash = Mth.clamp((int) (washAlphaF * 255.0F), 0, 80);

        g.flush();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);

        org.joml.Matrix4f mat = g.pose().last().pose();
        com.mojang.blaze3d.vertex.BufferBuilder buf = com.mojang.blaze3d.vertex.Tesselator.getInstance()
                .begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);

        // Optional subtle crimson wash across whole screen when < 5%
        if (aWash > 0) {
            buf.addVertex(mat, 0, 0, 0).setColor(r, gr, b, aWash);
            buf.addVertex(mat, 0, sh, 0).setColor(r, gr, b, aWash);
            buf.addVertex(mat, sw, sh, 0).setColor(r, gr, b, aWash);
            buf.addVertex(mat, sw, 0, 0).setColor(r, gr, b, aWash);
        }

        // Smooth GPU-interpolated gradient quads along all 4 screen edges (outer = aOut, inner = 0)
        // Left edge
        buf.addVertex(mat, 0, 0, 0).setColor(r, gr, b, aOut);
        buf.addVertex(mat, 0, sh, 0).setColor(r, gr, b, aOut);
        buf.addVertex(mat, ex, sh, 0).setColor(r, gr, b, 0);
        buf.addVertex(mat, ex, 0, 0).setColor(r, gr, b, 0);

        // Right edge
        buf.addVertex(mat, sw - ex, 0, 0).setColor(r, gr, b, 0);
        buf.addVertex(mat, sw - ex, sh, 0).setColor(r, gr, b, 0);
        buf.addVertex(mat, sw, sh, 0).setColor(r, gr, b, aOut);
        buf.addVertex(mat, sw, 0, 0).setColor(r, gr, b, aOut);

        // Top edge
        buf.addVertex(mat, 0, 0, 0).setColor(r, gr, b, aOut);
        buf.addVertex(mat, 0, ey, 0).setColor(r, gr, b, 0);
        buf.addVertex(mat, sw, ey, 0).setColor(r, gr, b, 0);
        buf.addVertex(mat, sw, 0, 0).setColor(r, gr, b, aOut);

        // Bottom edge
        buf.addVertex(mat, 0, sh - ey, 0).setColor(r, gr, b, 0);
        buf.addVertex(mat, 0, sh, 0).setColor(r, gr, b, aOut);
        buf.addVertex(mat, sw, sh, 0).setColor(r, gr, b, aOut);
        buf.addVertex(mat, sw, sh - ey, 0).setColor(r, gr, b, 0);

        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buf.buildOrThrow());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void drawBarText(GuiGraphics g, Minecraft mc, String text, int centerX, int y, float scale) {
        drawBarTextF(g, mc, text, centerX, y, scale, 0xFFFFFFFF);
    }

    private static void drawBarText(GuiGraphics g, Minecraft mc, String text, int centerX, int y, float scale, int color) {
        drawBarTextF(g, mc, text, centerX, y, scale, color);
    }

    private static void drawBarTextF(GuiGraphics g, Minecraft mc, String text, float centerX, float y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(centerX, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        float textWidth = mc.font.width(text);
        g.pose().translate(-textWidth * 0.5F, 0.0F, 0.0F);
        g.drawString(mc.font, text, 0, 0, color, true);
        g.pose().popPose();
    }

    /** Crisp pixel-art empty mana droplet with diagonal red slash centered at (cx, cy). */
    private static void drawNoManaIcon(GuiGraphics g, int cx, int cy) {
        int outline = 0xEE0F2942;
        int fill = 0xEE38BDF8;
        int hi = 0xEEAEE9FF;
        g.fill(cx, cy - 4, cx + 1, cy - 3, outline);
        g.fill(cx - 1, cy - 3, cx + 2, cy - 2, outline);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 2, outline);
        g.fill(cx - 1, cy + 2, cx + 2, cy + 3, outline);
        g.fill(cx, cy - 2, cx + 1, cy - 1, fill);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, fill);
        g.fill(cx - 1, cy - 1, cx, cy + 1, hi);
        int slash = 0xFFFF4D4D;
        for (int d = -3; d <= 3; d++) {
            g.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, slash);
        }
    }
}
