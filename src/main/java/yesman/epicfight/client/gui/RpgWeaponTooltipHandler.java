package yesman.epicfight.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.component.DataComponents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import yesman.epicfight.api.client.input.InputManager;
import yesman.epicfight.api.client.input.action.EpicFightInputAction;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.item.WeaponItem;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Directly renders an ultra-compact dark-slate/gold RPG weapon tooltip card via
 * RenderTooltipEvent.Pre so Simply Tooltips and Epic Fight / epicfightx never overwrite
 * colors or inject verbose stat bars / Impact / Moveset clutter.
 *
 * Format:
 * - Physical: "12 ATK / 1.2 ASP" (Red = Physical, Gold = ASP)
 * - Magic:    "+8 MAG / +10% SP / 1.2 ASP" (Blue = Magic, Gold = ASP)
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
    private static final int COL_ENCH = 0xFFA5B4FC;   // Soft indigo = Enchantments
    private static final int COL_SEP = 0xFF64748B;

    private RpgWeaponTooltipHandler() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
        ItemStack stack = event.getItemStack();
        LocalPlayer player = Minecraft.getInstance().player;
        if (stack.isEmpty() || player == null) return;

        // Allow Epic Fight's Shift (Innate Skill) & Alt (Moveset Details) views to show normally
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (InputManager.isActionPhysicallyActive(EpicFightInputAction.WEAPON_INNATE_SKILL_TOOLTIP)
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS) {
            return;
        }

        double[] atkAdd = {0.0D};
        double[] aspdAdd = {0.0D};
        double[] magAdd = {0.0D};
        double[] spellAdd = {0.0D};
        boolean[] hasAtk = {false};
        boolean[] hasAspd = {false};
        boolean[] hasMag = {false};
        boolean[] hasSpell = {false};

        stack.forEachModifier(EquipmentSlotGroup.MAINHAND, (attr, mod) -> {
            if (Math.abs(mod.amount()) < 1.0E-6) return;
            if (attr.equals(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                atkAdd[0] += mod.amount();
                hasAtk[0] = true;
            } else if (attr.equals(Attributes.ATTACK_SPEED) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                aspdAdd[0] += mod.amount();
                hasAspd[0] = true;
            } else if (EpicFightAttributes.MAGIC_DAMAGE != null && attr.equals(EpicFightAttributes.MAGIC_DAMAGE)
                    && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                magAdd[0] += mod.amount();
                hasMag[0] = true;
            } else if (EpicFightAttributes.SPELL_POWER != null && attr.equals(EpicFightAttributes.SPELL_POWER)) {
                spellAdd[0] += mod.amount();
                hasSpell[0] = true;
            }
        });

        CapabilityItem cap = EpicFightCapabilities.getItemCapability(stack).orElse(null);
        Item item = stack.getItem();
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        boolean isStarter = itemId.getNamespace().equals(EpicFightMod.MODID) && itemId.getPath().startsWith("starter_");
        boolean isWeapon = isStarter || cap instanceof WeaponCapability || item instanceof TieredItem || item instanceof WeaponItem
                || item instanceof BowItem || hasMag[0] || hasSpell[0];
        if (!isWeapon) return;

        // Cancel Simply Tooltips / Epic Fight / vanilla tooltip so our exact colors always render
        event.setCanceled(true);

        GuiGraphics g = event.getGraphics();
        Font font = event.getFont();
        int screenW = event.getScreenWidth();
        int screenH = event.getScreenHeight();

        Component title = stack.getHoverName();
        int titleCol = stack.getRarity().color().getColor() != null
                ? (0xFF000000 | stack.getRarity().color().getColor())
                : (hasMag[0] ? COL_MAG : 0xFFF0F4F8);

        // Build ONE ultra-compact slash line: "12 ATK / 1.2 ASP" or "+8 MAG / +10% SP / 1.2 ASP"
        MutableComponent statLine = Component.empty();
        boolean first = true;
        if (hasMag[0]) {
            statLine.append(Component.literal("+" + fmt(magAdd[0]) + " MAG").withColor(COL_MAG));
            first = false;
            if (hasSpell[0]) {
                statLine.append(Component.literal(" / ").withColor(COL_SEP));
                statLine.append(Component.literal("+" + fmt(spellAdd[0] * 100.0D) + "% SP").withColor(COL_MAG));
            }
        } else if (hasAtk[0]) {
            double totalAtk = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + atkAdd[0];
            statLine.append(Component.literal(fmt(totalAtk) + " ATK").withColor(COL_PHYS));
            first = false;
        }
        if (hasAspd[0]) {
            double effAspd = Math.max(0.1D, player.getAttributeBaseValue(Attributes.ATTACK_SPEED) + aspdAdd[0]);
            if (!first) statLine.append(Component.literal(" / ").withColor(COL_SEP));
            statLine.append(Component.literal(fmt(effAspd) + " ASP").withColor(COL_ASP));
            first = false;
        }
        if (hasMag[0] && hasAtk[0] && atkAdd[0] > 1.5D) {
            double totalAtk = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + atkAdd[0];
            if (!first) statLine.append(Component.literal(" / ").withColor(COL_SEP));
            statLine.append(Component.literal(fmt(totalAtk) + " ATK").withColor(COL_PHYS));
        }

        // Enchantments (if any)
        List<Component> enchLines = new ArrayList<>();
        ItemEnchantments enchs = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        enchs.entrySet().forEach(entry -> enchLines.add(
                net.minecraft.world.item.enchantment.Enchantment.getFullname(entry.getKey(), entry.getIntValue())
        ));

        int pad = 8;
        int iconSize = 16;
        int headerTextW = font.width(title);
        int statW = font.width(statLine);
        int contentW = Math.max(iconSize + 6 + headerTextW, statW);
        for (Component el : enchLines) {
            contentW = Math.max(contentW, font.width(el));
        }
        int cardW = contentW + pad * 2;
        int cardH = pad + 20 + (statLine.getString().isEmpty() ? 0 : 12) + enchLines.size() * 10 + pad - 2;

        int x = event.getX() + 12;
        int y = event.getY() - 12;
        if (x + cardW + 4 > screenW) x = event.getX() - cardW - 12;
        if (y + cardH + 4 > screenH) y = screenH - cardH - 4;
        if (x < 4) x = 4;
        if (y < 4) y = 4;

        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 450.0F);

        // Drop shadow + dark-slate/gold frame matching ActiveSkillTooltip
        g.fill(x + 2, y + 2, x + cardW + 2, y + cardH + 2, 0x99000000);
        g.fill(x, y, x + cardW, y + cardH, COL_BG);
        g.fill(x + 1, y + 1, x + cardW - 1, y + pad + 17, COL_BG_HEADER);
        g.fill(x + pad, y + pad + 17, x + cardW - pad, y + pad + 18, COL_DIVIDER);
        g.renderOutline(x, y, cardW, cardH, COL_BORDER);
        g.renderOutline(x + 1, y + 1, cardW - 2, cardH - 2, COL_BORDER_INNER);

        // Item Icon + Title (translate Z slightly forward to prevent any z-fighting)
        g.renderItem(stack, x + pad, y + pad - 1);
        g.pose().translate(0.0F, 0.0F, 200.0F);
        g.drawString(font, title, x + pad + iconSize + 6, y + pad + 3, titleCol, true);

        int cy = y + pad + 21;
        if (!statLine.getString().isEmpty()) {
            g.drawString(font, statLine, x + pad, cy, 0xFFFFFFFF, true);
            cy += 12;
        }
        for (Component el : enchLines) {
            g.drawString(font, el, x + pad, cy, COL_ENCH, true);
            cy += 10;
        }

        g.pose().popPose();
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }
}
