package yesman.epicfight.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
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
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.item.WeaponItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Replaces vanilla/Epic Fight's cluttered attribute dump on weapons with a crisp, color-coded
 * RPG stat card showing ATK, MAG, Spell Power, Attack Speed, and Epic Fight combat stats clearly.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class RpgWeaponTooltipHandler {
    private static final int COL_HEADER = 0xFFE8D5B0;
    private static final int COL_MUTED = 0xFF9EA6B2;
    private static final int COL_DIVIDER = 0xFF4A4238;
    private static final int COL_ATK = 0xFFFF926B;
    private static final int COL_MAG = 0xFF5CC8FF;
    private static final int COL_SPELL = 0xFFC084FC;
    private static final int COL_ASPD = 0xFFFFD43B;
    private static final int COL_GOOD = 0xFF4ADE80;
    private static final int COL_EF = 0xFFD9C7B4;

    private RpgWeaponTooltipHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onItemTooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player == null || stack.isEmpty()) return;

        // Leave Epic Fight's innate skill tooltip toggle untouched
        if (InputManager.isActionPhysicallyActive(EpicFightInputAction.WEAPON_INNATE_SKILL_TOOLTIP)) return;

        CapabilityItem cap = EpicFightCapabilities.getItemCapability(stack).orElse(null);
        Item item = stack.getItem();
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        boolean isStarter = itemId.getNamespace().equals(EpicFightMod.MODID) && itemId.getPath().startsWith("starter_");

        double[] atkAdd = {0.0D};
        double[] aspdAdd = {0.0D};
        double[] magAdd = {0.0D};
        double[] spellAdd = {0.0D};
        boolean[] hasAtk = {false};
        boolean[] hasAspd = {false};
        boolean[] hasMag = {false};
        boolean[] hasSpell = {false};
        List<Component> extraStats = new ArrayList<>();

        stack.forEachModifier(EquipmentSlotGroup.MAINHAND, (attr, mod) -> {
            double amt = mod.amount();
            if (Math.abs(amt) < 1.0E-6) return;
            if (attr.equals(Attributes.ATTACK_DAMAGE)) {
                if (mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                    atkAdd[0] += amt;
                    hasAtk[0] = true;
                } else {
                    extraStats.add(statRow("▸ " + fmtPct(amt), " Attack Damage", COL_ATK));
                }
            } else if (attr.equals(Attributes.ATTACK_SPEED)) {
                if (mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                    aspdAdd[0] += amt;
                    hasAspd[0] = true;
                }
            } else if (EpicFightAttributes.MAGIC_DAMAGE != null && attr.equals(EpicFightAttributes.MAGIC_DAMAGE)) {
                if (mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                    magAdd[0] += amt;
                    hasMag[0] = true;
                } else {
                    extraStats.add(statRow("▸ " + fmtPct(amt), " Magic Damage", COL_MAG));
                }
            } else if (EpicFightAttributes.SPELL_POWER != null && attr.equals(EpicFightAttributes.SPELL_POWER)) {
                spellAdd[0] += amt;
                hasSpell[0] = true;
            } else if (attr.equals(Attributes.ARMOR)) {
                extraStats.add(statRow("▸ " + fmtSigned(amt), " Armor", 0xFF8CE99A));
            } else if (attr.equals(Attributes.MAX_HEALTH)) {
                String val = mod.operation() == AttributeModifier.Operation.ADD_VALUE ? fmtSigned(amt) : fmtPct(amt);
                extraStats.add(statRow("▸ " + val, " Max Health", COL_GOOD));
            } else if (attr.equals(Attributes.MOVEMENT_SPEED)) {
                extraStats.add(statRow("▸ " + fmtPct(amt), " Move Speed", 0xFFFFE066));
            }
        });

        boolean isWeapon = isStarter || cap instanceof WeaponCapability || item instanceof TieredItem || item instanceof WeaponItem
                || hasMag[0] || hasSpell[0];
        if (!isWeapon) return;

        List<Component> tip = event.getToolTip();
        if (tip.isEmpty()) return;

        // Preserve title (line 0) and non-attribute lines (lore, enchantments, rarity, durability, mod id, hints)
        List<Component> kept = new ArrayList<>();
        kept.add(tip.get(0));
        boolean inAttrBlock = false;
        for (int i = 1; i < tip.size(); i++) {
            Component line = tip.get(i);
            String key = getTranslatableKey(line);
            String plain = line.getString().trim();

            // Strip vanilla/Epic Fight attribute block header & all indented modifier lines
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
            if (key != null && (key.startsWith("attribute.modifier.")
                    || key.startsWith("attribute.name.epicfight.")
                    || key.equals("item.unbreakable"))) {
                continue;
            }
            if (key != null && key.equals("inventory.epicfight.guide_innate_tooltip")) {
                kept.add(line);
                continue;
            }
            kept.add(line);
        }

        // Trim leading blank lines after title
        while (kept.size() > 1 && kept.get(1).getString().trim().isEmpty()) {
            kept.remove(1);
        }

        // Build clean RPG stat block
        List<Component> block = new ArrayList<>();
        String catLabel = formatCategory(cap, itemId, hasMag[0]);
        block.add(Component.literal(catLabel).withColor(hasMag[0] ? COL_MAG : COL_HEADER));
        block.add(Component.literal("────────────────────").withColor(COL_DIVIDER));

        double baseAtk = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        double baseAspd = player.getAttributeBaseValue(Attributes.ATTACK_SPEED);

        if (hasAtk[0]) {
            double totalItemAtk = baseAtk + atkAdd[0];
            block.add(statRow("⚔ +" + fmt(totalItemAtk), " Attack Damage  ", COL_ATK)
                    .append(Component.literal("(" + (atkAdd[0] >= 0 ? "+" : "") + fmt(atkAdd[0]) + " item)").withColor(COL_MUTED)));
        }
        if (hasMag[0]) {
            block.add(statRow("✦ +" + fmt(magAdd[0]), " Magic Damage", COL_MAG));
        }
        if (hasSpell[0]) {
            block.add(statRow("✧ +" + fmt(spellAdd[0] * 100.0D) + "%", " Spell Power", COL_SPELL));
        }
        if (hasAspd[0]) {
            double effAspd = Math.max(0.1D, baseAspd + aspdAdd[0]);
            block.add(statRow("⚡ " + fmt(effAspd), " Attack Speed", COL_ASPD));
        }
        block.addAll(extraStats);

        // Epic Fight combat stats (Impact / Armor Negation / Max Strikes)
        LocalPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
        if (cap != null && patch != null) {
            Map<Holder<Attribute>, AttributeModifier> efAttrs = cap.getDamageAttributesInCondition(cap.getStyle(patch));
            if (efAttrs != null && !efAttrs.isEmpty()) {
                List<String> efParts = new ArrayList<>();
                if (efAttrs.containsKey(EpicFightAttributes.IMPACT)) {
                    double imp = efAttrs.get(EpicFightAttributes.IMPACT).amount() + player.getAttributeBaseValue(EpicFightAttributes.IMPACT);
                    efParts.add("Impact " + fmt(imp));
                }
                if (efAttrs.containsKey(EpicFightAttributes.ARMOR_NEGATION)) {
                    double neg = efAttrs.get(EpicFightAttributes.ARMOR_NEGATION).amount() + player.getAttributeBaseValue(EpicFightAttributes.ARMOR_NEGATION);
                    if (neg > 0.01D) efParts.add("Armor Neg " + fmt(neg) + "%");
                }
                if (efAttrs.containsKey(EpicFightAttributes.MAX_STRIKES)) {
                    double ms = efAttrs.get(EpicFightAttributes.MAX_STRIKES).amount() + player.getAttributeBaseValue(EpicFightAttributes.MAX_STRIKES);
                    efParts.add("Max Hits " + Math.round(ms));
                }
                if (!efParts.isEmpty()) {
                    block.add(Component.literal(String.join("  •  ", efParts)).withColor(COL_EF));
                }
            }
        }

        if (hasMag[0]) {
            block.add(Component.literal("Melee moveset • Use Skills with Mana").withStyle(ChatFormatting.ITALIC).withColor(0xFF7DD3FC));
        }
        block.add(Component.literal("────────────────────").withColor(COL_DIVIDER));

        // Rebuild tooltip: title -> stat block -> remaining kept lines (lore/enchants/innate hint/durability)
        tip.clear();
        tip.add(kept.get(0));
        tip.addAll(block);
        for (int i = 1; i < kept.size(); i++) {
            tip.add(kept.get(i));
        }
    }

    private static MutableComponent statRow(String value, String label, int valueColor) {
        return Component.literal(value).withColor(valueColor)
                .append(Component.literal(label).withColor(0xFFE5E7EB));
    }

    private static String formatCategory(CapabilityItem cap, ResourceLocation itemId, boolean isMagic) {
        String path = itemId.getPath();
        if (path.equals("starter_staff")) return "✦ Magic Staff  •  Spear Moveset";
        if (path.equals("starter_grimoire")) return "✧ Magic Grimoire  •  Fist Moveset";
        String cat = cap != null && cap.getWeaponCategory() != null ? titleCase(cap.getWeaponCategory().toString()) : "Weapon";
        return (isMagic ? "✦ " : "⚔ ") + (isMagic ? "Magic " : "") + cat;
    }

    private static String titleCase(String s) {
        if (s == null || s.isEmpty()) return "Weapon";
        String clean = s.replace('_', ' ').toLowerCase();
        StringBuilder sb = new StringBuilder();
        boolean capNext = true;
        for (char c : clean.toCharArray()) {
            if (c == ' ') {
                sb.append(c);
                capNext = true;
            } else {
                sb.append(capNext ? Character.toUpperCase(c) : c);
                capNext = false;
            }
        }
        return sb.toString();
    }

    private static String getTranslatableKey(Component c) {
        if (c.getContents() instanceof TranslatableContents tc) {
            return tc.getKey();
        }
        return null;
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }

    private static String fmtSigned(double v) {
        return (v >= 0 ? "+" : "") + fmt(v);
    }

    private static String fmtPct(double v) {
        double p = v * 100.0D;
        return (p >= 0 ? "+" : "") + fmt(p) + "%";
    }
}
