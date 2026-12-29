package yesman.epicfight.world.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;

/**
 * Equippable MMO Accessory item (Ring, Amulet, Bracelet) worn in MmoInventoryMenu's 4 accessory slots.
 * Stats are applied live as AttributeModifiers by PlayerAccessoryData.
 */
public class AccessoryItem extends Item {
    public enum Type {
        RING("Ring"),
        AMULET("Amulet"),
        BRACELET("Bracelet");

        private final String displayName;
        Type(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return this.displayName; }
    }

    private final Type accessoryType;
    private final double flatAtk;
    private final double flatHp;
    private final double flatArmor;
    private final double flatMagic;
    private final double spellPower;
    private final double atkSpeedPct;
    private final double moveSpeedPct;
    private final double magicResist;

    public AccessoryItem(
            Type accessoryType,
            Properties properties,
            double flatAtk,
            double flatHp,
            double flatArmor,
            double flatMagic,
            double spellPower,
            double atkSpeedPct,
            double moveSpeedPct,
            double magicResist
    ) {
        super(properties.stacksTo(1));
        this.accessoryType = accessoryType;
        this.flatAtk = flatAtk;
        this.flatHp = flatHp;
        this.flatArmor = flatArmor;
        this.flatMagic = flatMagic;
        this.spellPower = spellPower;
        this.atkSpeedPct = atkSpeedPct;
        this.moveSpeedPct = moveSpeedPct;
        this.magicResist = magicResist;
    }

    public Type getAccessoryType() { return this.accessoryType; }
    public double getFlatAtk() { return this.flatAtk; }
    public double getFlatHp() { return this.flatHp; }
    public double getFlatArmor() { return this.flatArmor; }
    public double getFlatMagic() { return this.flatMagic; }
    public double getSpellPower() { return this.spellPower; }
    public double getAtkSpeedPct() { return this.atkSpeedPct; }
    public double getMoveSpeedPct() { return this.moveSpeedPct; }
    public double getMagicResist() { return this.magicResist; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Slot: " + this.accessoryType.getDisplayName()).withStyle(ChatFormatting.GOLD));
        List<Component> stats = new ArrayList<>();
        if (this.flatAtk != 0.0D) stats.add(Component.literal("+" + trim(this.flatAtk) + " ATK").withStyle(ChatFormatting.RED));
        if (this.flatHp != 0.0D) stats.add(Component.literal("+" + trim(this.flatHp) + " HP").withStyle(ChatFormatting.GREEN));
        if (this.flatArmor != 0.0D) stats.add(Component.literal("+" + trim(this.flatArmor) + " ARM").withStyle(ChatFormatting.AQUA));
        if (this.flatMagic != 0.0D) stats.add(Component.literal("+" + trim(this.flatMagic) + " MAG").withStyle(ChatFormatting.BLUE));
        if (this.spellPower != 0.0D) stats.add(Component.literal("+" + Math.round(this.spellPower * 100.0D) + "% SP").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (this.atkSpeedPct != 0.0D) stats.add(Component.literal("+" + Math.round(this.atkSpeedPct * 100.0D) + "% ASPD").withStyle(ChatFormatting.YELLOW));
        if (this.moveSpeedPct != 0.0D) stats.add(Component.literal("+" + Math.round(this.moveSpeedPct * 100.0D) + "% SPD").withStyle(ChatFormatting.YELLOW));
        if (this.magicResist != 0.0D) stats.add(Component.literal("+" + Math.round(this.magicResist * 100.0D) + "% M.RES").withStyle(ChatFormatting.BLUE));

        // Wrap neatly at max 3 stats per line (matches RpgWeaponTooltipHandler)
        for (int i = 0; i < stats.size(); i += 3) {
            var line = Component.empty();
            for (int j = i; j < Math.min(stats.size(), i + 3); j++) {
                if (j > i) line.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
                line.append(stats.get(j));
            }
            tooltip.add(line);
        }
        super.appendHoverText(stack, context, tooltip, flag);
    }

    private static String trim(double v) {
        return Math.abs(v - Math.rint(v)) < 1.0E-4D ? String.valueOf(Math.round(v)) : String.format("%.1f", v);
    }
}
