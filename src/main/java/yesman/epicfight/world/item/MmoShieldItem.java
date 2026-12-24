package yesman.epicfight.world.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import yesman.epicfight.main.EpicFightMod;

import java.util.List;

/**
 * MMORPG Shield variants:
 * - ROUND: Light buckler/round shield — lower Armor, bonus mobility/parry feel, no slow while blocking.
 * - TOWER: Heavy tower shield — high Armor & strong block, mild movement speed penalty while raised.
 */
public class MmoShieldItem extends ShieldItem {
    public enum Variant {
        ROUND(15.0D, 0.0D, 0.0D, "Light Shield - Parry Focus"),
        TOWER(40.0D, -0.015D, 0.25D, "Heavy Shield - High Guard");

        public final double armor;
        public final double moveSpeedPenalty;
        public final double knockbackResist;
        public final String roleLabel;

        Variant(double armor, double moveSpeedPenalty, double knockbackResist, String roleLabel) {
            this.armor = armor;
            this.moveSpeedPenalty = moveSpeedPenalty;
            this.knockbackResist = knockbackResist;
            this.roleLabel = roleLabel;
        }
    }

    private final Variant variant;

    public MmoShieldItem(Variant variant, Properties properties) {
        super(properties.attributes(createShieldAttributes(variant)));
        this.variant = variant;
    }

    public Variant getVariant() {
        return this.variant;
    }

    public boolean isHeavy() {
        return this.variant == Variant.TOWER;
    }

    private static ItemAttributeModifiers createShieldAttributes(Variant variant) {
        ResourceLocation armorId = EpicFightMod.identifier("shield_" + variant.name().toLowerCase() + "_armor");
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder()
                .add(Attributes.ARMOR, new AttributeModifier(armorId, variant.armor, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND);
        if (variant.knockbackResist > 0.0D) {
            ResourceLocation kbId = EpicFightMod.identifier("shield_" + variant.name().toLowerCase() + "_kb");
            builder.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(kbId, variant.knockbackResist, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND);
        }
        return builder.build();
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BLOCK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        return itemAbility == ItemAbilities.SHIELD_BLOCK;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("+" + Math.round(this.variant.armor) + " ARMOR (Off-Hand)").withStyle(ChatFormatting.AQUA));
        if (this.variant == Variant.TOWER) {
            tooltip.add(Component.literal("+" + Math.round(this.variant.knockbackResist * 100.0D) + "% Knockback Resist").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.literal("Slowed while actively blocking").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(Component.literal("Light & agile - no block slow").withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.literal(this.variant.roleLabel).withStyle(ChatFormatting.GOLD));
    }
}
