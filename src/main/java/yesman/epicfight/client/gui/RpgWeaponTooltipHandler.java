package yesman.epicfight.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.client.input.InputManager;
import yesman.epicfight.api.client.input.action.EpicFightInputAction;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.gear.MmoGearData;
import yesman.epicfight.world.gear.MmoGearRequirements;
import yesman.epicfight.world.item.AccessoryItem;
import yesman.epicfight.world.item.MmoShieldItem;
import yesman.epicfight.world.item.WeaponItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders an ultra-compact dark-slate/gold RPG tooltip card for weapons, shields, and armor
 * via RenderTooltipEvent.Pre with consistent color-coded stats.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class RpgWeaponTooltipHandler {
    private static final int COL_BG = 0xF50B1418;
    private static final int COL_BG_HEADER = 0xF5112026;
    private static final int COL_BORDER = 0xFF786239;
    private static final int COL_BORDER_INNER = 0xFF283A40;
    private static final int COL_DIVIDER = 0xFF2E4046;

    private static final int COL_PHYS = 0xFFFF6B6B;   // Red = Physical
    private static final int COL_MAG = 0xFF5CC8FF;    // Blue = Magic
    private static final int COL_ASP = 0xFFFFD43B;    // Gold = Attack Speed
    private static final int COL_ARMOR = 0xFF9AC5FF;  // Ice Blue = Armor
    private static final int COL_HP = 0xFF8BE28B;     // Emerald = Max Health
    private static final int COL_SPD = 0xFFA7F3D0;    // Mint = Speed
    private static final int COL_KB = 0xFFCBD5E1;     // Silver = Knockback Resist
    private static final int COL_ENCH = 0xFFA5B4FC;   // Soft indigo = Enchantments
    private static final int COL_SEP = 0xFF64748B;
    private static final ResourceLocation TEX_SOCKET_EMPTY = EpicFightMod.identifier("textures/gui/runes/socket_empty.png");

    private RpgWeaponTooltipHandler() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
        ItemStack stack = event.getItemStack();
        LocalPlayer player = Minecraft.getInstance().player;
        if (stack.isEmpty() || player == null) return;

        // Allow Epic Fight's Shift (Innate Skill) & Alt (Moveset Details) views only on Identified gear
        boolean isIdentifiedForBypass = !MmoGearData.isEquippableGear(stack) || MmoGearData.isIdentified(stack);
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (isIdentifiedForBypass && (InputManager.isActionPhysicallyActive(EpicFightInputAction.WEAPON_INNATE_SKILL_TOOLTIP)
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS)) {
            return;
        }

        Item item = stack.getItem();
        CapabilityItem cap = EpicFightCapabilities.getItemCapability(stack).orElse(null);
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        boolean isStarter = itemId.getNamespace().equals(EpicFightMod.MODID) && itemId.getPath().startsWith("starter_");
        boolean isArmor = item instanceof ArmorItem;
        boolean isShield = item instanceof ShieldItem;
        boolean isAccessory = item instanceof AccessoryItem;
        boolean isWeapon = !isArmor && !isShield && !isAccessory && (isStarter || cap instanceof WeaponCapability || item instanceof TieredItem
                || item instanceof WeaponItem || item instanceof BowItem);

        EquipmentSlotGroup slotGroup = EquipmentSlotGroup.MAINHAND;
        if (isShield) {
            slotGroup = EquipmentSlotGroup.OFFHAND;
        } else if (item instanceof ArmorItem armorItem) {
            slotGroup = switch (armorItem.getType()) {
                case HELMET -> EquipmentSlotGroup.HEAD;
                case CHESTPLATE -> EquipmentSlotGroup.CHEST;
                case LEGGINGS -> EquipmentSlotGroup.LEGS;
                case BOOTS -> EquipmentSlotGroup.FEET;
                default -> EquipmentSlotGroup.ARMOR;
            };
        }

        double[] atkAdd = {0.0D}, aspdAdd = {0.0D}, aspdPct = {0.0D};
        double[] magAdd = {0.0D}, spellAdd = {0.0D}, mresAdd = {0.0D};
        double[] armorAdd = {0.0D}, hpAdd = {0.0D}, spdPct = {0.0D}, kbAdd = {0.0D};
        boolean[] hasAtk = {false}, hasAspd = {false}, hasAspdPct = {false};
        boolean[] hasMag = {false}, hasSpell = {false}, hasMres = {false};
        boolean[] hasArmor = {false}, hasHp = {false}, hasSpd = {false}, hasKb = {false};

        stack.forEachModifier(slotGroup, (attr, mod) -> {
            if (Math.abs(mod.amount()) < 1.0E-6) return;
            if (attr.equals(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                atkAdd[0] += mod.amount();
                hasAtk[0] = true;
            } else if (attr.equals(Attributes.ATTACK_SPEED)) {
                if (mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                    aspdAdd[0] += mod.amount();
                    hasAspd[0] = true;
                } else {
                    aspdPct[0] += mod.amount();
                    hasAspdPct[0] = true;
                }
            } else if (EpicFightAttributes.MAGIC_DAMAGE != null && attr.equals(EpicFightAttributes.MAGIC_DAMAGE)
                    && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                magAdd[0] += mod.amount();
                hasMag[0] = true;
            } else if (EpicFightAttributes.SPELL_POWER != null && attr.equals(EpicFightAttributes.SPELL_POWER)) {
                spellAdd[0] += mod.amount();
                hasSpell[0] = true;
            } else if (EpicFightAttributes.MAGIC_RESISTANCE != null && attr.equals(EpicFightAttributes.MAGIC_RESISTANCE)) {
                mresAdd[0] += mod.amount();
                hasMres[0] = true;
            } else if (attr.equals(Attributes.ARMOR) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                armorAdd[0] += mod.amount();
                hasArmor[0] = true;
            } else if (attr.equals(Attributes.MAX_HEALTH) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                hpAdd[0] += mod.amount();
                hasHp[0] = true;
            } else if (attr.equals(Attributes.MOVEMENT_SPEED) && mod.operation() != AttributeModifier.Operation.ADD_VALUE) {
                spdPct[0] += mod.amount();
                hasSpd[0] = true;
            } else if (attr.equals(Attributes.KNOCKBACK_RESISTANCE)) {
                kbAdd[0] += mod.amount();
                hasKb[0] = true;
            }
        });

        // For non-EpicFight armor that only uses ArmorMaterial default defense (not explicit AttributeModifier)
        if (item instanceof ArmorItem armorItem && !hasArmor[0] && armorItem.getDefense() > 0) {
            armorAdd[0] = armorItem.getDefense();
            hasArmor[0] = true;
        }

        if (!isWeapon && !isArmor && !isShield && !isAccessory && !hasMag[0] && !hasSpell[0]) return;

        event.setCanceled(true);

        boolean isGear = MmoGearData.isEquippableGear(stack);
        boolean identified = !isGear || MmoGearData.isIdentified(stack);
        MmoGearData.GearRarity gearRarity = MmoGearData.getRarity(stack);

        GuiGraphics g = event.getGraphics();
        Font font = event.getFont();
        int screenW = event.getScreenWidth();
        int screenH = event.getScreenHeight();

        Component title = !identified
                ? Component.literal(MmoGearData.getUnidentifiedDisplayName(stack))
                : stack.getHoverName();
        int titleCol = !identified
                ? 0xFFFF6B6B
                : (isGear ? gearRarity.color()
                : (stack.getRarity().color().getColor() != null
                ? (0xFF000000 | stack.getRarity().color().getColor())
                : (hasMag[0] ? COL_MAG : 0xFFF0F4F8)));

        List<Component> statTokens = new ArrayList<>();

        // Hide ALL base stats, affinity tags & enchantments while Unidentified!
        if (identified) {
            if (isAccessory && item instanceof AccessoryItem acc) {
                double atk = MmoGearData.getRolledAccessoryStat(stack, "atk", acc.getFlatAtk());
                double hp = MmoGearData.getRolledAccessoryStat(stack, "hp", acc.getFlatHp());
                double arm = MmoGearData.getRolledAccessoryStat(stack, "armor", acc.getFlatArmor());
                double mag = MmoGearData.getRolledAccessoryStat(stack, "magic", acc.getFlatMagic());
                double sp = MmoGearData.getRolledAccessoryStat(stack, "spell", acc.getSpellPower());
                double aspd = MmoGearData.getRolledAccessoryStat(stack, "aspd", acc.getAtkSpeedPct());
                double mspd = MmoGearData.getRolledAccessoryStat(stack, "mspd", acc.getMoveSpeedPct());
                double mres = MmoGearData.getRolledAccessoryStat(stack, "mres", acc.getMagicResist());
                if (atk != 0.0D) statTokens.add(Component.literal("+" + fmt(atk) + " ATK").withColor(COL_PHYS));
                if (hp != 0.0D) statTokens.add(Component.literal("+" + fmt(hp) + " HP").withColor(COL_HP));
                if (arm != 0.0D) statTokens.add(Component.literal("+" + fmt(arm) + " ARM").withColor(COL_ARMOR));
                if (mag != 0.0D) statTokens.add(Component.literal("+" + fmt(mag) + " MAG").withColor(COL_MAG));
                if (sp != 0.0D) statTokens.add(Component.literal("+" + Math.round(sp * 100.0D) + "% SP").withColor(COL_MAG));
                if (aspd != 0.0D) statTokens.add(Component.literal("+" + Math.round(aspd * 100.0D) + "% ASP").withColor(COL_ASP));
                if (mspd != 0.0D) statTokens.add(Component.literal("+" + Math.round(mspd * 100.0D) + "% SPD").withColor(COL_SPD));
                if (mres != 0.0D) statTokens.add(Component.literal("+" + Math.round(mres * 100.0D) + "% M.RES").withColor(0xFF818CF8));
            } else if (isArmor || isShield) {
                if (hasArmor[0]) {
                    statTokens.add(Component.literal("+" + fmt(armorAdd[0]) + " ARM").withColor(COL_ARMOR));
                }
                if (hasHp[0]) {
                    statTokens.add(Component.literal("+" + fmt(hpAdd[0]) + " HP").withColor(COL_HP));
                }
                if (hasAtk[0]) {
                    statTokens.add(Component.literal("+" + fmt(atkAdd[0]) + " ATK").withColor(COL_PHYS));
                }
                if (hasAspdPct[0]) {
                    statTokens.add(Component.literal("+" + fmt(aspdPct[0] * 100.0D) + "% ASP").withColor(COL_ASP));
                }
                if (hasMag[0]) {
                    statTokens.add(Component.literal("+" + fmt(magAdd[0]) + " MAG").withColor(COL_MAG));
                }
                if (hasSpell[0]) {
                    statTokens.add(Component.literal("+" + fmt(spellAdd[0] * 100.0D) + "% SP").withColor(COL_MAG));
                }
                if (hasSpd[0]) {
                    statTokens.add(Component.literal("+" + fmt(spdPct[0] * 100.0D) + "% SPD").withColor(COL_SPD));
                }
                if (hasKb[0]) {
                    statTokens.add(Component.literal("+" + fmt(kbAdd[0] * 100.0D) + "% KB").withColor(COL_KB));
                }
                if (hasMres[0]) {
                    statTokens.add(Component.literal("+" + fmt(mresAdd[0] * 100.0D) + "% M.RES").withColor(0xFF818CF8));
                }
                if (isShield) {
                    boolean tower = item instanceof MmoShieldItem mmo && mmo.isHeavy();
                    statTokens.add(Component.literal("M.BLK " + (tower ? "65%" : "45%")).withColor(0xFF818CF8));
                }
                if (item instanceof MmoShieldItem shield && statTokens.isEmpty()) {
                    statTokens.add(Component.literal("+" + Math.round(shield.getVariant().armor) + " ARM").withColor(COL_ARMOR));
                }
            } else {
                // Weapons display PoE-style Min-Max damage ranges!
                if (hasMag[0]) {
                    MmoGearData.DamageRange magRng = MmoGearData.getWeaponBaseMagRange(stack);
                    statTokens.add(Component.literal("+" + MmoGearData.formatRange(magRng.min(), magRng.max()) + " MAG").withColor(COL_MAG));
                    if (hasSpell[0]) {
                        statTokens.add(Component.literal("+" + fmt(spellAdd[0] * 100.0D) + "% SP").withColor(COL_MAG));
                    }
                } else if (hasAtk[0]) {
                    MmoGearData.DamageRange atkRng = MmoGearData.getWeaponBaseAtkRange(stack);
                    statTokens.add(Component.literal(MmoGearData.formatRange(atkRng.min(), atkRng.max()) + " ATK").withColor(COL_PHYS));
                }
                if (hasAspd[0]) {
                    double effAspd = Math.max(0.1D, player.getAttributeBaseValue(Attributes.ATTACK_SPEED) + aspdAdd[0]);
                    statTokens.add(Component.literal(fmt(effAspd) + " ASP").withColor(COL_ASP));
                }
                if (hasMag[0] && hasAtk[0] && atkAdd[0] > 1.5D) {
                    MmoGearData.DamageRange atkRng = MmoGearData.getWeaponBaseAtkRange(stack);
                    statTokens.add(Component.literal(MmoGearData.formatRange(atkRng.min(), atkRng.max()) + " ATK").withColor(COL_PHYS));
                }
            }

            // Display-only Starter Set affinity tags (included in base stats, not double-added or counted as tree req)
            String pth = itemId.getPath();
            if (itemId.getNamespace().equals(EpicFightMod.MODID)) {
                if (pth.startsWith("raider_") || pth.startsWith("t2_raider_") || pth.startsWith("t3_raider_")) {
                    statTokens.add(Component.literal("STR +2").withColor(COL_PHYS));
                } else if (pth.startsWith("bulwark_") || pth.startsWith("t2_bulwark_") || pth.startsWith("t3_bulwark_")) {
                    statTokens.add(Component.literal("VIT +2").withColor(COL_HP));
                } else if (pth.startsWith("arcane_") || pth.startsWith("t2_arcane_") || pth.startsWith("t3_arcane_")) {
                    statTokens.add(Component.literal("INT +2").withColor(COL_MAG));
                }
            }
        }

        // Wrap stats cleanly to at most 3 items per row
        List<Component> statRows = new ArrayList<>();
        final int maxPerRow = 3;
        for (int i = 0; i < statTokens.size(); i += maxPerRow) {
            MutableComponent row = Component.empty();
            int end = Math.min(statTokens.size(), i + maxPerRow);
            for (int j = i; j < end; j++) {
                if (j > i) row.append(Component.literal(" / ").withColor(COL_SEP));
                row.append(statTokens.get(j));
            }
            statRows.add(row);
        }

        // Rolled Affix lines (compact contextual % modifiers — non-overlapping with main stats)
        List<Component> affixLines = new ArrayList<>();
        if (identified && isGear) {
            List<MmoGearData.GearAffix> affixes = MmoGearData.getAffixes(stack);
            for (MmoGearData.GearAffix a : affixes) {
                String tag = a.type().isOffensive() ? "• " : "◦ ";
                affixLines.add(Component.literal(tag + a.formatCompact()).withColor(a.type().color()));
            }
        }

        // Unidentified banner / Requirements / Rune Sockets / Identified-by footer
        Component unidBadge = !identified
                ? Component.literal("[UNIDENTIFIED] " + gearRarity.name()).withColor(0xFFFF6B6B)
                : null;
        Component unidHint = !identified
                ? Component.literal("Click Identify Scroll to reveal").withColor(0xFFFDE047)
                : null;
        Component reqLine = null;
        boolean reqMet = true;
        if (identified && MmoGearRequirements.hasRequirements(stack)) {
            reqMet = MmoGearRequirements.meets(player, stack);
            reqLine = Component.literal("Req: " + MmoGearRequirements.formatShort(stack))
                    .withColor(reqMet ? 0xFF8BE28B : 0xFFFF6B6B);
        }
        int socketCount = identified && isGear ? MmoGearData.getSocketCount(stack) : 0;
        String identifiedBy = identified && isGear ? MmoGearData.getIdentifiedBy(stack) : "";
        Component idFooter = !identifiedBy.isEmpty()
                ? Component.literal("Identified by " + identifiedBy).withColor(0xFF94A3B8)
                : null;

        // Enchantments (if any — hidden while Unidentified)
        List<Component> enchLines = new ArrayList<>();
        if (identified) {
            ItemEnchantments enchs = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            enchs.entrySet().forEach(entry -> enchLines.add(
                    net.minecraft.world.item.enchantment.Enchantment.getFullname(entry.getKey(), entry.getIntValue())
            ));
        }

        final float opScale = 0.78F;
        final float footerScale = 0.74F;
        final int sockSize = 10;
        final int sockGap = 2;
        int sockRowW = socketCount > 0 ? (socketCount * sockSize + (socketCount - 1) * sockGap) : 0;
        int footerTextW = idFooter != null ? Math.round(font.width(idFooter) * footerScale) : 0;
        int footerCombinedW = footerTextW + (idFooter != null && socketCount > 0 ? 8 : 0) + sockRowW;

        int pad = 8;
        int iconSize = 16;
        int headerTextW = font.width(title);
        int contentW = iconSize + 6 + headerTextW;
        for (Component row : statRows) {
            contentW = Math.max(contentW, font.width(row));
        }
        for (Component al : affixLines) {
            contentW = Math.max(contentW, Math.round(font.width(al) * opScale));
        }
        for (Component el : enchLines) {
            contentW = Math.max(contentW, font.width(el));
        }
        if (unidBadge != null) contentW = Math.max(contentW, font.width(unidBadge));
        if (unidHint != null) contentW = Math.max(contentW, font.width(unidHint));
        if (reqLine != null) contentW = Math.max(contentW, Math.round(font.width(reqLine) * opScale));
        if (footerCombinedW > 0) contentW = Math.max(contentW, footerCombinedW);

        int extraH = 0;
        if (unidBadge != null) extraH += 22;
        if (reqLine != null) extraH += 9;
        if (!affixLines.isEmpty()) extraH += 5 + affixLines.size() * 8;
        if (idFooter != null || socketCount > 0) extraH += 12;

        int cardW = contentW + pad * 2;
        int cardH = pad + 20 + statRows.size() * 12 + enchLines.size() * 10 + extraH + pad - 2;

        int x = event.getX() + 12;
        int y = event.getY() - 12;
        if (x + cardW + 4 > screenW) x = event.getX() - cardW - 12;
        if (y + cardH + 4 > screenH) y = screenH - cardH - 4;
        if (x < 4) x = 4;
        if (y < 4) y = 4;

        int borderCol = !identified ? 0xFFB83232 : (!reqMet ? 0xFFB85D2A : COL_BORDER);
        int headerBg = !identified ? 0xF52A1114 : COL_BG_HEADER;

        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 450.0F);

        g.fill(x + 2, y + 2, x + cardW + 2, y + cardH + 2, 0x99000000);
        g.fill(x, y, x + cardW, y + cardH, COL_BG);
        g.fill(x + 1, y + 1, x + cardW - 1, y + pad + 17, headerBg);
        g.fill(x + pad, y + pad + 17, x + cardW - pad, y + pad + 18, !identified ? 0xFF6B2428 : COL_DIVIDER);
        g.renderOutline(x, y, cardW, cardH, borderCol);
        g.renderOutline(x + 1, y + 1, cardW - 2, cardH - 2, !identified ? 0xFF4A191D : COL_BORDER_INNER);

        g.renderItem(stack, x + pad, y + pad - 1);
        g.pose().translate(0.0F, 0.0F, 200.0F);
        g.drawString(font, title, x + pad + iconSize + 6, y + pad + 3, titleCol, true);

        int cy = y + pad + 21;
        if (unidBadge != null) {
            g.drawString(font, unidBadge, x + pad, cy, 0xFFFF6B6B, true);
            cy += 11;
            g.drawString(font, unidHint, x + pad, cy, 0xFFFDE047, true);
            cy += 11;
        }
        if (reqLine != null) {
            g.pose().pushPose();
            g.pose().translate(x + pad, cy, 0.0F);
            g.pose().scale(opScale, opScale, 1.0F);
            g.drawString(font, reqLine, 0, 0, reqMet ? 0xFF8BE28B : 0xFFFF6B6B, true);
            g.pose().popPose();
            cy += 9;
        }
        for (Component row : statRows) {
            g.drawString(font, row, x + pad, cy, 0xFFFFFFFF, true);
            cy += 12;
        }
        if (!affixLines.isEmpty()) {
            g.fill(x + pad, cy + 1, x + cardW - pad, cy + 2, COL_DIVIDER);
            cy += 5;
            for (Component al : affixLines) {
                g.pose().pushPose();
                g.pose().translate(x + pad, cy, 0.0F);
                g.pose().scale(opScale, opScale, 1.0F);
                g.drawString(font, al, 0, 0, 0xFFFFFFFF, true);
                g.pose().popPose();
                cy += 8;
            }
        }
        for (Component el : enchLines) {
            g.drawString(font, el, x + pad, cy, COL_ENCH, true);
            cy += 10;
        }
        if (idFooter != null || socketCount > 0) {
            int fy = cy + 2;
            if (idFooter != null) {
                g.pose().pushPose();
                g.pose().translate(x + pad, fy + 2, 0.0F);
                g.pose().scale(footerScale, footerScale, 1.0F);
                g.drawString(font, idFooter, 0, 0, 0xFF94A3B8, true);
                g.pose().popPose();
            }
            if (socketCount > 0) {
                int sxStart = x + cardW - pad - sockRowW;
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, TEX_SOCKET_EMPTY);
                com.mojang.blaze3d.systems.RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
                com.mojang.blaze3d.systems.RenderSystem.texParameter(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
                for (int i = 0; i < socketCount; i++) {
                    g.blit(TEX_SOCKET_EMPTY, sxStart + i * (sockSize + sockGap), fy, 0.0F, 0.0F, sockSize, sockSize, sockSize, sockSize);
                }
                com.mojang.blaze3d.systems.RenderSystem.disableBlend();
            }
        }

        g.pose().popPose();
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }
}
