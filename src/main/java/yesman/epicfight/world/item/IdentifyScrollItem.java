package yesman.epicfight.world.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import yesman.epicfight.world.gear.MmoGearData;

import java.util.List;

/**
 * Path of Exile-style Scroll of Wisdom / Identify Scroll.
 * Pick it up in the Inventory and click onto any Unidentified weapon, shield, armor, or accessory
 * to permanently identify it, roll random affixes (min >= 1), and stamp your player name.
 */
public class IdentifyScrollItem extends Item {
    public IdentifyScrollItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack scroll, Slot targetSlot, ClickAction action, Player player) {
        if (scroll.isEmpty() || !targetSlot.hasItem()) return false;
        ItemStack target = targetSlot.getItem();
        if (!MmoGearData.isEquippableGear(target) || MmoGearData.isIdentified(target)) {
            return false;
        }
        if (player.level().isClientSide()) {
            return true;
        }
        boolean ok = MmoGearData.identify(target, player);
        if (!ok) return false;
        scroll.shrink(1);
        targetSlot.setChanged();
        player.level().playSound(
                null,
                player.blockPosition(),
                SoundEvents.ENCHANTMENT_TABLE_USE,
                SoundSource.PLAYERS,
                0.85F,
                1.25F
        );
        player.level().playSound(
                null,
                player.blockPosition(),
                SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS,
                0.75F,
                1.35F
        );
        MmoGearData.GearRarity rarity = MmoGearData.getRarity(target);
        player.displayClientMessage(
                Component.literal("Identified ").withStyle(ChatFormatting.GRAY)
                        .append(target.getHoverName().copy())
                        .append(Component.literal(" [" + rarity.name() + "]").withStyle(colorFor(rarity))),
                true
        );
        return true;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack scroll, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
        // Also allow clicking an unidentified item ONTO the scroll stack? Keep one-way (scroll -> item) for clarity.
        return false;
    }

    private static ChatFormatting colorFor(MmoGearData.GearRarity r) {
        return switch (r) {
            case UNCOMMON -> ChatFormatting.GREEN;
            case RARE -> ChatFormatting.YELLOW;
            case EPIC -> ChatFormatting.LIGHT_PURPLE;
            default -> ChatFormatting.WHITE;
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Click onto Unidentified gear in Inventory").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("Reveals random stats & stamps your name").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Consumes 1 scroll per item").withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
