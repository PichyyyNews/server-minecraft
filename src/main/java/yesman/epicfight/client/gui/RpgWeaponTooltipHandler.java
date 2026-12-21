package yesman.epicfight.client.gui;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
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
import net.neoforged.fml.ModList;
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
 * Keeps weapon tooltips ultra-compact and readable.
 * - When Simply Tooltips is loaded, avoids duplicating page-1 bars/stats and only formats
 *   raw Magic Damage / Spell Power lines cleanly (e.g. "+0.1 Spell Power" -> "+10% Spell Power").
 * - Otherwise, replaces the verbose attribute dump with 1-3 short color-coded damage lines.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class RpgWeaponTooltipHandler {
    private static final int COL_ATK = 0xFFFF926B;
    private static final int COL_MAG = 0xFF5CC8FF;
    private static final int COL_SPELL = 0xFFC084FC;

    private RpgWeaponTooltipHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onItemTooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player == null || stack.isEmpty()) return;
        if (InputManager.isActionPhysicallyActive(EpicFightInputAction.WEAPON_INNATE_SKILL_TOOLTIP)) return;

        double[] atkAdd = {0.0D};
        double[] magAdd = {0.0D};
        double[] spellAdd = {0.0D};
        boolean[] hasAtk = {false};
        boolean[] hasMag = {false};
        boolean[] hasSpell = {false};

        stack.forEachModifier(EquipmentSlotGroup.MAINHAND, (attr, mod) -> {
            if (Math.abs(mod.amount()) < 1.0E-6) return;
            if (attr.equals(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                atkAdd[0] += mod.amount();
                hasAtk[0] = true;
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

        // Simply Tooltips already draws clean Attack Damage / Speed / Impact bars on page 1 — don't bloat page 2!
        if (ModList.get().isLoaded("simplytooltips")) {
            for (int i = 1; i < tip.size(); i++) {
                String plain = tip.get(i).getString().trim();
                if (hasSpell[0] && plain.contains("Spell Power") && !plain.contains("%")) {
                    tip.set(i, Component.literal("+" + fmt(spellAdd[0] * 100.0D) + "% Spell Power").withColor(COL_SPELL));
                } else if (hasMag[0] && plain.contains("Magic Damage")) {
                    tip.set(i, Component.literal("+" + fmt(magAdd[0]) + " Magic Damage").withColor(COL_MAG));
                }
            }
            return;
        }

        // Without Simply Tooltips: keep ONLY compact damage lines (no dividers, no duplicated essays)
        List<Component> kept = new ArrayList<>();
        kept.add(tip.get(0));
        boolean inAttrBlock = false;
        for (int i = 1; i < tip.size(); i++) {
            Component line = tip.get(i);
            String key = getTranslatableKey(line);
            String plain = line.getString().trim();
            if (key != null && (key.startsWith("item.modifiers.") || key.equals("epicfight.gui.attribute"))) {
                inAttrBlock = true;
                continue;
            }
            if (inAttrBlock) {
                if (plain.isEmpty()) {
                    inAttrBlock = false;
                    continue;
                }
                if (key != null && (key.startsWith("attribute.modifier.")
                        || key.startsWith("attribute.name.epicfight.")
                        || key.startsWith("attribute.name.generic."))) {
                    continue;
                }
                if (plain.startsWith(" ") || plain.startsWith("+") || plain.startsWith("-")) {
                    continue;
                }
                inAttrBlock = false;
            }
            if (key != null && (key.startsWith("attribute.modifier.") || key.startsWith("attribute.name.epicfight."))) {
                continue;
            }
            kept.add(line);
        }

        List<Component> stats = new ArrayList<>();
        if (hasAtk[0]) {
            double totalAtk = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + atkAdd[0];
            stats.add(Component.literal("ATK: " + fmt(totalAtk)).withColor(COL_ATK));
        }
        if (hasMag[0]) {
            stats.add(Component.literal("MAG: +" + fmt(magAdd[0])).withColor(COL_MAG));
        }
        if (hasSpell[0]) {
            stats.add(Component.literal("SP: +" + fmt(spellAdd[0] * 100.0D) + "%").withColor(COL_SPELL));
        }

        tip.clear();
        tip.add(kept.get(0));
        tip.addAll(stats);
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
