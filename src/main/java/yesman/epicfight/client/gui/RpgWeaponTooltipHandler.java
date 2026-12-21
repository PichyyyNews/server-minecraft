package yesman.epicfight.client.gui;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import yesman.epicfight.api.client.input.InputManager;
import yesman.epicfight.api.client.input.action.EpicFightInputAction;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.item.WeaponItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Strips verbose Epic Fight / vanilla weapon stat lines (Impact, Max Strikes, Armor Negation,
 * One Handed, etc.) and replaces them with a single ultra-compact slash summary:
 * - Physical: "4 ATK / 1.6 ASP" (Red = Physical)
 * - Magic:    "+8 MAG / +10% SP / 1.2 ASP" (Blue = Magic)
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class RpgWeaponTooltipHandler {
    private static final int COL_PHYS = 0xFFFF6B6B;   // Red = Physical
    private static final int COL_MAG = 0xFF5CC8FF;    // Blue = Magic
    private static final int COL_ASP = 0xFFFFD43B;    // Gold = Attack Speed
    private static final int COL_CRIT = 0xFFFFB703;   // Amber = Crit
    private static final int COL_SEP = 0xFF64748B;

    private RpgWeaponTooltipHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onItemTooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player == null || stack.isEmpty()) return;
        if (InputManager.isActionPhysicallyActive(EpicFightInputAction.WEAPON_INNATE_SKILL_TOOLTIP)) return;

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
                || hasMag[0] || hasSpell[0];
        if (!isWeapon) return;

        List<Component> tip = event.getToolTip();
        if (tip.isEmpty()) return;

        // Strip verbose Epic Fight & attribute lines while keeping title, lore, enchantments & innate hint
        List<Component> kept = new ArrayList<>();
        kept.add(tip.get(0));
        boolean inAttrBlock = false;
        for (int i = 1; i < tip.size(); i++) {
            Component line = tip.get(i);
            String key = getTranslatableKey(line);
            String plain = line.getString().trim();
            if (plain.isEmpty()) {
                inAttrBlock = false;
                continue;
            }
            if (key != null && (key.startsWith("item.modifiers.") || key.equals("epicfight.gui.attribute"))) {
                inAttrBlock = true;
                continue;
            }
            // Drop Epic Fight cluttered combat lines
            if (plain.equals("One Handed") || plain.equals("Two Handed")
                    || plain.contains("to see Moveset")
                    || plain.endsWith("Impact")
                    || plain.contains("Enemies per Swing")
                    || plain.contains("Armor Negation")
                    || plain.contains("Magic Damage")
                    || plain.contains("Spell Power")
                    || plain.equals("Attack Damage")
                    || plain.equals("Attack Speed")) {
                continue;
            }
            if (inAttrBlock && (key != null && (key.startsWith("attribute.modifier.")
                    || key.startsWith("attribute.name.epicfight.")
                    || key.startsWith("attribute.name.generic."))
                    || plain.startsWith("+") || plain.startsWith("-") || plain.startsWith(" "))) {
                continue;
            }
            if (key != null && (key.startsWith("attribute.modifier.") || key.startsWith("attribute.name.epicfight."))) {
                continue;
            }
            // Keep Simply Tooltips attack/speed bars intact? No, drop them so our compact line owns stats cleanly
            if (plain.startsWith("Attack Damage") || plain.startsWith("Attack Speed")) {
                continue;
            }
            kept.add(line);
        }

        // Build ONE ultra-compact slash-separated stat line: e.g. "4 ATK / 1.6 ASP" or "+8 MAG / +10% SP / 1.2 ASP"
        MutableComponent compact = Component.empty();
        boolean first = true;
        if (hasMag[0]) {
            compact.append(Component.literal("+" + fmt(magAdd[0]) + " MAG").withColor(COL_MAG));
            first = false;
            if (hasSpell[0]) {
                compact.append(Component.literal(" / ").withColor(COL_SEP));
                compact.append(Component.literal("+" + fmt(spellAdd[0] * 100.0D) + "% SP").withColor(COL_MAG));
            }
        } else if (hasAtk[0]) {
            double totalAtk = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + atkAdd[0];
            compact.append(Component.literal(fmt(totalAtk) + " ATK").withColor(COL_PHYS));
            first = false;
        }
        if (hasAspd[0]) {
            double effAspd = Math.max(0.1D, player.getAttributeBaseValue(Attributes.ATTACK_SPEED) + aspdAdd[0]);
            if (!first) compact.append(Component.literal(" / ").withColor(COL_SEP));
            compact.append(Component.literal(fmt(effAspd) + " ASP").withColor(COL_ASP));
            first = false;
        }
        // Only show ATK on Magic weapons if it actually adds bonus AD beyond starter base
        if (hasMag[0] && hasAtk[0] && atkAdd[0] > 1.5D) {
            double totalAtk = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + atkAdd[0];
            if (!first) compact.append(Component.literal(" / ").withColor(COL_SEP));
            compact.append(Component.literal(fmt(totalAtk) + " ATK").withColor(COL_PHYS));
        }

        tip.clear();
        tip.add(kept.get(0));
        if (!compact.getString().isEmpty()) {
            tip.add(compact);
        }
        for (int i = 1; i < kept.size(); i++) {
            tip.add(kept.get(i));
        }
    }

    private static String getTranslatableKey(Component c) {
        return (c.getContents() instanceof TranslatableContents tc) ? tc.getKey() : null;
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }
}
