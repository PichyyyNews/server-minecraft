package yesman.epicfight.client.gui;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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
import yesman.epicfight.main.EpicFightMod;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class CustomHudOverlay {
    private static final ResourceLocation BAR_BACKGROUND = ResourceLocation.withDefaultNamespace("boss_bar/white_background");
    private static final ResourceLocation BAR_PROGRESS = ResourceLocation.withDefaultNamespace("boss_bar/white_progress");

    private static final ResourceLocation ICON_HEART = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation ICON_FOOD = ResourceLocation.withDefaultNamespace("hud/food_full");
    private static final ResourceLocation ICON_STAMINA = ResourceLocation.withDefaultNamespace("hud/air");
    private static final ResourceLocation ICON_ARMOR = ResourceLocation.withDefaultNamespace("hud/armor_full");

    private static final int SPRITE_W = 182;
    private static final int SPRITE_H = 5;

    private static final int HUD_X = 10;
    private static final int HUD_Y = 10;

    private static float displayedHealthRatio = 1.0F;
    private static float displayedFoodRatio = 1.0F;

    // Target monster frame state (smooth easing + brief grace window so frame never flickers in combos)
    private static LivingEntity lastTarget = null;
    private static long lastTargetSeenMs = 0L;
    private static float displayedTargetRatio = 1.0F;

    private CustomHudOverlay() {
    }

    @SubscribeEvent
    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        ResourceLocation name = event.getName();
        if (name.equals(VanillaGuiLayers.PLAYER_HEALTH)
                || name.equals(VanillaGuiLayers.FOOD_LEVEL)
                || name.equals(VanillaGuiLayers.ARMOR_LEVEL)
                || name.equals(VanillaGuiLayers.EXPERIENCE_BAR)
                || name.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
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

    public static void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.player.isSpectator()) {
            return;
        }

        Player player = minecraft.player;
        float targetHealthRatio = Mth.clamp(player.getHealth() / Math.max(player.getMaxHealth(), 1.0F), 0.0F, 1.0F);
        float targetFoodRatio = Mth.clamp(player.getFoodData().getFoodLevel() / 20.0F, 0.0F, 1.0F);
        float staminaRatio = Mth.clamp(
                yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMana()
                        / Math.max(yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMaxMana(), 1.0F),
                0.0F, 1.0F);

        // Smooth easing animation
        float dt = Math.min(deltaTracker.getGameTimeDeltaTicks(), 2.0F);
        float easeFactor = 1.0F - (float) Math.pow(0.82, dt);
        displayedHealthRatio = Mth.lerp(easeFactor, displayedHealthRatio, targetHealthRatio);
        displayedFoodRatio = Mth.lerp(easeFactor, displayedFoodRatio, targetFoodRatio);

        // 1. Health bar (Heatmap + Heart icon)
        int healthY = HUD_Y;
        int healthW = 136;
        int healthH = 9;
        drawIconBox(guiGraphics, HUD_X, healthY, 13, ICON_HEART);
        int barX = HUD_X + 16;
        int healthColor = getHeatmapColor(displayedHealthRatio);
        drawStyledBar(guiGraphics, barX, healthY + 2, healthW, healthH, displayedHealthRatio, healthColor, BAR_BACKGROUND, BAR_PROGRESS);
        int shownHealth = Math.round(displayedHealthRatio * player.getMaxHealth());
        int maxHealth = Math.round(player.getMaxHealth());
        drawBarText(guiGraphics, minecraft, shownHealth + "/" + maxHealth, barX + healthW / 2, healthY + 3, 0.68F);

        // 2. Food bar (Warm Brown + Food icon)
        int foodY = healthY + 16;
        int foodW = 92;
        int foodH = 7;
        drawIconBox(guiGraphics, HUD_X, foodY, 11, ICON_FOOD);
        drawStyledBar(guiGraphics, barX, foodY + 2, foodW, foodH, displayedFoodRatio, 0xFFB87000, BAR_BACKGROUND, BAR_PROGRESS);
        int shownFood = Math.round(displayedFoodRatio * 20.0F);
        drawBarText(guiGraphics, minecraft, shownFood + "/20", barX + foodW / 2, foodY + 3, 0.54F);

        // 3. Mana bar (Cyan + live deduction/regen, default max 100)
        int staminaY = foodY + 14;
        int staminaW = 92;
        int staminaH = 7;
        drawIconBox(guiGraphics, HUD_X, staminaY, 11, ICON_STAMINA);
        drawStyledBar(guiGraphics, barX, staminaY + 2, staminaW, staminaH, staminaRatio, 0xFF00C8F0, BAR_BACKGROUND, BAR_PROGRESS);
        int curMana = Math.round(yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMana());
        int maxMana = Math.round(yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMaxMana());
        drawBarText(guiGraphics, minecraft, curMana + "/" + maxMana, barX + staminaW / 2, staminaY + 3, 0.54F);

        // 3.5 Compact XP bar + Level badge (moved from bottom hotbar!)
        int xpY = staminaY + 13;
        int xpW = 92;
        int xpH = 5;
        float xpRatio = Mth.clamp(player.experienceProgress, 0.0F, 1.0F);
        guiGraphics.fill(HUD_X, xpY, HUD_X + 13, xpY + 9, 0xCC1C1410);
        guiGraphics.renderOutline(HUD_X, xpY, 13, 9, 0xFF5D4838);
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(HUD_X + 6.5F, xpY + 2.0F, 0.0F);
        guiGraphics.pose().scale(0.56F, 0.56F, 1.0F);
        String lvStr = String.valueOf(player.experienceLevel);
        guiGraphics.drawString(minecraft.font, lvStr, -minecraft.font.width(lvStr) / 2, 0, 0xFFB9F664, true);
        guiGraphics.pose().popPose();
        drawStyledBar(guiGraphics, barX, xpY + 2, xpW, xpH, xpRatio, 0xFF7AE53B, BAR_BACKGROUND, BAR_PROGRESS);
        drawBarText(guiGraphics, minecraft, "Lv." + player.experienceLevel + " " + Math.round(xpRatio * 100.0F) + "%", barX + xpW / 2, xpY + 2, 0.48F);

        // 4. Player Armor & Hyperbolic Damage Reduction badge (replaces vanilla chestplates!)
        int armorY = xpY + 13;
        drawArmorBadge(guiGraphics, minecraft, HUD_X, armorY, player.getAttributeValue(Attributes.ARMOR));

        // 5. Compact Target Monster Frame (top-left, right beneath player HUD — shows hovered mob HP + Armor!)
        renderTargetFrame(guiGraphics, minecraft, player, HUD_X, armorY + 20, easeFactor);

        // 6. Minimal bottom MMORPG bar: [Z] Weapon + [1][2][3] Flasks + [Q][E][R][T][F] 5 Skill slots
        if (!player.isCreative() && !player.isSpectator()) {
            renderSurvivalActionBar(guiGraphics, minecraft, player);
        }
    }

    private static void renderSurvivalActionBar(GuiGraphics g, Minecraft mc, Player player) {
        int slotSize = 20;
        int gap = 3;
        int wepSize = 22;
        int barH = 30;
        int skillCount = 5;
        int sepGap = 8;
        int totalW = 5 + wepSize + sepGap + (3 * slotSize + 2 * gap) + sepGap + (skillCount * slotSize + (skillCount - 1) * gap) + 5;
        int bx = (g.guiWidth() - totalW) / 2;
        int by = g.guiHeight() - barH - 6;

        RpgGuiTheme.drawPanel(g, bx, by, totalW, barH);

        // Main Weapon slot (locked slot 0, Z to sheathe/draw)
        int wx = bx + 5;
        int wy = by + (barH - wepSize) / 2;
        boolean sheathed = yesman.epicfight.world.inventory.WeaponSheatheManager.isClientSheathed();
        RpgGuiTheme.drawSlot(g, wx, wy, wepSize, wepSize);
        g.renderOutline(wx, wy, wepSize, wepSize, sheathed ? 0x668C7860 : 0xBBF2C94C);
        var weapon = player.getInventory().getItem(0);
        if (!weapon.isEmpty()) {
            g.renderItem(weapon, wx + 3, wy + 3);
            g.renderItemDecorations(mc.font, weapon, wx + 3, wy + 3);
            if (sheathed) {
                g.fill(wx + 2, wy + 2, wx + wepSize - 2, wy + wepSize - 2, 0x66000000);
            }
        }
        drawMiniKey(g, mc, "Z", wx + 2, wy + 1, sheathed ? 0xFFB09E8B : 0xFFF2C94C);

        // Divider 1
        int d1x = wx + wepSize + 4;
        g.fill(d1x, by + 5, d1x + 1, by + barH - 5, 0xFF281E1A);

        // 3 Quick Flask slots (slots 1, 2, 3)
        int qStartX = wx + wepSize + sepGap;
        int qy = by + (barH - slotSize) / 2;
        for (int i = 0; i < 3; i++) {
            int invSlot = 1 + i;
            int qx = qStartX + i * (slotSize + gap);
            RpgGuiTheme.drawSlot(g, qx, qy, slotSize, slotSize);
            var stack = player.getInventory().getItem(invSlot);
            if (!stack.isEmpty()) {
                g.renderItem(stack, qx + 2, qy + 2);
                g.renderItemDecorations(mc.font, stack, qx + 2, qy + 2);
            }
            float holdProg = yesman.epicfight.world.inventory.QuickSlotUseManager.getClientHoldProgress(invSlot);
            if (holdProg > 0.0F) {
                int fillH = Math.round((slotSize - 2) * holdProg);
                g.pose().pushPose();
                g.pose().translate(0.0F, 0.0F, 190.0F);
                g.fill(qx + 1, qy + slotSize - 1 - fillH, qx + slotSize - 1, qy + slotSize - 1, 0x668BE28B);
                g.renderOutline(qx, qy, slotSize, slotSize, 0xFF8BE28B);
                g.pose().popPose();
            }
            drawMiniKey(g, mc, String.valueOf(i + 1), qx + 2, qy + 1, holdProg > 0.0F ? 0xFF8BE28B : 0xFFF2D69A);
        }

        // Divider 2
        int d2x = qStartX + 3 * slotSize + 2 * gap + 4;
        g.fill(d2x, by + 5, d2x + 1, by + barH - 5, 0xFF281E1A);

        // 5 Skill Slots (Q, E, R, T, G — live icons, mana check & cooldown overlay!)
        String[] skillKeys = yesman.epicfight.world.activeskill.ActiveSkillCatalog.SLOT_KEYS;
        int sStartX = qStartX + 3 * slotSize + 2 * gap + sepGap;
        float clientMana = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientMana();
        for (int i = 0; i < skillKeys.length; i++) {
            int sx = sStartX + i * (slotSize + gap);
            RpgGuiTheme.drawSlot(g, sx, qy, slotSize, slotSize);
            String sid = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotSkill(i);
            var entry = yesman.epicfight.world.activeskill.ActiveSkillCatalog.get(sid);
            if (entry != null) {
                int cdTicks = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotCooldown(i);
                int maxCd = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotMaxCooldown(i);
                int charges = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotCharges(i);
                int castDelay = yesman.epicfight.world.activeskill.PlayerActiveSkillData.getClientSlotCastDelay(i);
                boolean isCharged = entry.maxCharges() > 1;
                boolean onLockout = isCharged ? (charges <= 0 && cdTicks > 0) : (cdTicks > 0);
                boolean lowMana = clientMana < entry.manaCost();
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                if (onLockout || lowMana) {
                    com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.55F, 0.55F, 0.62F, 0.85F);
                } else if (isCharged && castDelay > 0) {
                    com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.70F, 0.70F, 0.74F, 0.92F);
                }
                g.blit(entry.icon(), sx + 2, qy + 2, 0.0F, 0.0F, slotSize - 4, slotSize - 4, slotSize - 4, slotSize - 4);
                com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                com.mojang.blaze3d.systems.RenderSystem.disableBlend();

                if (onLockout) {
                    float ratio = Mth.clamp(cdTicks / (float) Math.max(1, maxCd), 0.0F, 1.0F);
                    int fillH = Math.round((slotSize - 2) * ratio);
                    g.pose().pushPose();
                    g.pose().translate(0.0F, 0.0F, 190.0F);
                    g.fill(sx + 1, qy + slotSize - 1 - fillH, sx + slotSize - 1, qy + slotSize - 1, 0x99000000);
                    String cdTxt = String.format("%.1f", cdTicks / 20.0F);
                    g.pose().translate(sx + slotSize / 2.0F, qy + 7.0F, 10.0F);
                    g.pose().scale(0.60F, 0.60F, 1.0F);
                    g.drawString(mc.font, cdTxt, -mc.font.width(cdTxt) / 2, 0, 0xFFFFFFFF, true);
                    g.pose().popPose();
                } else {
                    if (isCharged && cdTicks > 0 && charges < entry.maxCharges()) {
                        float regenProg = 1.0F - Mth.clamp(cdTicks / (float) Math.max(1, entry.cooldownTicks()), 0.0F, 1.0F);
                        int barW = Math.round((slotSize - 4) * regenProg);
                        g.pose().pushPose();
                        g.pose().translate(0.0F, 0.0F, 190.0F);
                        g.fill(sx + 2, qy + slotSize - 3, sx + slotSize - 2, qy + slotSize - 1, 0x88000000);
                        if (barW > 0) {
                            g.fill(sx + 2, qy + slotSize - 3, sx + 2 + barW, qy + slotSize - 1, 0xEEFFE066);
                        }
                        g.pose().popPose();
                    }
                    if (lowMana) {
                        g.pose().pushPose();
                        g.pose().translate(0.0F, 0.0F, 195.0F);
                        // Dark blue-tinted veil + crisp mana-droplet "empty" icon with red slash
                        g.fill(sx + 1, qy + 1, sx + slotSize - 1, qy + slotSize - 1, 0x660B1829);
                        g.renderOutline(sx, qy, slotSize, slotSize, 0xBB38BDF8);
                        drawNoManaIcon(g, sx + slotSize / 2, qy + slotSize / 2);
                        g.pose().popPose();
                    }
                }
                if (isCharged) {
                    String cTxt = String.valueOf(charges);
                    g.pose().pushPose();
                    g.pose().translate(sx + slotSize - 3.0F, qy + slotSize - 7.5F, 210.0F);
                    g.pose().scale(0.56F, 0.56F, 1.0F);
                    g.drawString(mc.font, cTxt, -mc.font.width(cTxt), 0, charges > 0 ? 0xFFFFFFFF : 0xFFFF7777, true);
                    g.pose().popPose();
                }
            }
            drawMiniKey(g, mc, skillKeys[i], sx + 2, qy + 1, entry != null ? 0xFFF2D69A : 0xFF9AC5FF);
        }

        // Manual pickup prompt: "[F] Item Name xN" right above the action bar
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
                String fullText = keyPrefix + name + qty;
                float scale = 0.78F;
                int textW = Math.round(mc.font.width(fullText) * scale);
                int padX = 6;
                int pillW = textW + padX * 2;
                int pillH = 13;
                int px = (g.guiWidth() - pillW) / 2;
                int py = by - pillH - 6;

                RpgGuiTheme.drawPanel(g, px, py, pillW, pillH);
                g.renderOutline(px, py, pillW, pillH, 0xAAF2C94C);
                g.pose().pushPose();
                g.pose().translate(px + padX, py + 4, 200.0F);
                g.pose().scale(scale, scale, 1.0F);
                int keyW = mc.font.width(keyPrefix);
                g.drawString(mc.font, keyPrefix, 0, 0, 0xFFF2C94C, true);
                g.drawString(mc.font, name + qty, keyW, 0, 0xFFFFFFFF, true);
                g.pose().popPose();
            }
        }
    }

    private static void drawMiniKey(GuiGraphics g, Minecraft mc, String key, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 200.0F);
        g.pose().scale(0.56F, 0.56F, 1.0F);
        g.drawString(mc.font, key, 0, 0, color, true);
        g.pose().popPose();
    }

    private static void renderTargetFrame(GuiGraphics guiGraphics, Minecraft mc, Player player, int x, int y, float easeFactor) {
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

        if (lastTarget == null) {
            return;
        }

        LivingEntity target = lastTarget;
        float maxHp = Math.max(target.getMaxHealth(), 1.0F);
        float hp = Mth.clamp(target.getHealth(), 0.0F, maxHp);
        float targetRatio = hp / maxHp;
        displayedTargetRatio = Mth.lerp(easeFactor, displayedTargetRatio, targetRatio);

        // Subtle dark backing card matching the RPG frame theme
        int cardW = 132;
        int cardH = 29;
        guiGraphics.fill(x - 1, y - 1, x + cardW + 1, y + cardH + 1, 0xB80E1015);
        guiGraphics.renderOutline(x, y, cardW, cardH, 0xFF4A5263);

        // Name (left) + Armor badge (right)
        String mobName = target.getDisplayName().getString();
        if (mobName.length() > 16) {
            mobName = mobName.substring(0, 15) + "…";
        }
        drawScaledString(guiGraphics, mc, mobName, x + 4, y + 4, 0xFFFFE57F, 0.72F);

        double mobArmor = Math.max(0.0D, target.getAttributeValue(Attributes.ARMOR));
        int mobDr = (int) Math.round((mobArmor / (mobArmor + 100.0D)) * 100.0D);
        String armorTxt = String.valueOf(Math.round(mobArmor)) + (mobDr > 0 ? " (" + mobDr + "%)" : "");
        int armorTextW = Math.round(mc.font.width(armorTxt) * 0.64F);
        int armorIconX = x + cardW - armorTextW - 14;
        guiGraphics.blitSprite(ICON_ARMOR, armorIconX, y + 3, 8, 8);
        drawScaledString(guiGraphics, mc, armorTxt, armorIconX + 10, y + 4, 0xFF9AC5FF, 0.64F);

        // Compact HP bar matching player's food/health style
        int barX = x + 4;
        int barY = y + 15;
        int barW = cardW - 8;
        int barH = 8;
        int color = getHeatmapColor(displayedTargetRatio);
        drawStyledBar(guiGraphics, barX, barY, barW, barH, displayedTargetRatio, color, BAR_BACKGROUND, BAR_PROGRESS);
        drawBarText(guiGraphics, mc, Math.round(hp) + "/" + Math.round(maxHp), barX + barW / 2, barY + 1, 0.60F);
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
                player,
                eye,
                end,
                box,
                (Entity e) -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e.isPickable(),
                maxDist * maxDist
        );
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    private static void drawArmorBadge(GuiGraphics guiGraphics, Minecraft mc, int x, int y, double rawArmor) {
        double armor = Math.max(0.0D, rawArmor);
        int drPct = (int) Math.round((armor / (armor + 100.0D)) * 100.0D);
        drawIconBox(guiGraphics, x, y, 11, ICON_ARMOR);
        String label = Math.round(armor) + " (" + drPct + "% DR)";
        int pillX = x + 15;
        int pillW = Math.round(mc.font.width(label) * 0.68F) + 8;
        guiGraphics.fill(pillX, y, pillX + pillW, y + 11, 0xCC0E1015);
        guiGraphics.renderOutline(pillX, y, pillW, 11, 0xFF555D6E);
        drawScaledString(guiGraphics, mc, label, pillX + 4, y + 3, 0xFF9AC5FF, 0.68F);
    }

    private static void drawIconBox(GuiGraphics guiGraphics, int x, int y, int size, ResourceLocation iconSprite) {
        guiGraphics.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF0E1015);
        guiGraphics.renderOutline(x, y, size, size, 0xFF555D6E);
        int iconSize = 9;
        int offset = (size - iconSize) / 2;
        guiGraphics.blitSprite(iconSprite, x + offset, y + offset, iconSize, iconSize);
    }

    private static void drawStyledBar(GuiGraphics guiGraphics, int x, int y, int width, int height, float ratio, int argb, ResourceLocation bgSprite, ResourceLocation fgSprite) {
        guiGraphics.fill(x - 2, y - 2, x + width + 2, y + height + 2, 0xFF0E1015);
        guiGraphics.renderOutline(x - 1, y - 1, width + 2, height + 2, 0xFF555D6E);

        float scaleY = (float) height / SPRITE_H;
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(x, y, 0.0F);
        guiGraphics.pose().scale(1.0F, scaleY, 1.0F);

        guiGraphics.setColor(0.35F, 0.35F, 0.35F, 0.95F);
        guiGraphics.blitSprite(bgSprite, SPRITE_W, SPRITE_H, 0, 0, 0, 0, width, SPRITE_H);

        int fillW = Math.round(width * Mth.clamp(ratio, 0.0F, 1.0F));
        if (fillW > 0) {
            float r = ((argb >> 16) & 0xFF) / 255.0F;
            float g = ((argb >> 8) & 0xFF) / 255.0F;
            float b = (argb & 0xFF) / 255.0F;
            guiGraphics.setColor(r, g, b, 1.0F);
            guiGraphics.blitSprite(fgSprite, SPRITE_W, SPRITE_H, 0, 0, 0, 0, fillW, SPRITE_H);
        }

        guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        guiGraphics.pose().popPose();
    }

    private static void drawScaledString(GuiGraphics guiGraphics, Minecraft minecraft, String text, int x, int y, int color, float scale) {
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(x, y, 0);
        guiGraphics.pose().scale(scale, scale, 1.0F);
        guiGraphics.drawString(minecraft.font, text, 0, 0, color, true);
        guiGraphics.pose().popPose();
    }

    private static void drawBarText(GuiGraphics guiGraphics, Minecraft minecraft, String text, int centerX, int y, float scale) {
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(centerX, y, 0);
        guiGraphics.pose().scale(scale, scale, 1.0F);
        int textWidth = minecraft.font.width(text);
        guiGraphics.drawString(minecraft.font, text, -textWidth / 2, 0, 0xFFFFFFFF, true);
        guiGraphics.pose().popPose();
    }

    private static int getHeatmapColor(float ratio) {
        float t = Mth.clamp(ratio, 0.0F, 1.0F);
        int r, g, b;
        if (t >= 0.5F) {
            float local = (t - 0.5F) * 2.0F;
            r = Math.round(Mth.lerp(local, 230, 0));
            g = Math.round(Mth.lerp(local, 200, 200));
            b = 0;
        } else {
            float local = t * 2.0F;
            r = Math.round(Mth.lerp(local, 220, 230));
            g = Math.round(Mth.lerp(local, 30, 200));
            b = 0;
        }
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    /** Crisp pixel-art empty mana droplet with diagonal red slash centered at (cx, cy). */
    private static void drawNoManaIcon(GuiGraphics g, int cx, int cy) {
        int outline = 0xEE0F2942;
        int fill = 0xEE38BDF8;
        int hi = 0xEEAEE9FF;
        // Droplet silhouette (centered)
        g.fill(cx, cy - 4, cx + 1, cy - 3, outline);
        g.fill(cx - 1, cy - 3, cx + 2, cy - 2, outline);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 2, outline);
        g.fill(cx - 1, cy + 2, cx + 2, cy + 3, outline);
        // Inner cyan fill
        g.fill(cx, cy - 2, cx + 1, cy - 1, fill);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, fill);
        g.fill(cx - 1, cy - 1, cx, cy + 1, hi);
        // Diagonal red slash ("no mana")
        int slash = 0xFFFF4D4D;
        for (int d = -3; d <= 3; d++) {
            g.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, slash);
        }
    }
}
