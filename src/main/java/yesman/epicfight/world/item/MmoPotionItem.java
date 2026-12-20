package yesman.epicfight.world.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import yesman.epicfight.world.activeskill.ActiveSkillEvents;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;

import java.util.List;
import java.util.function.Supplier;

/**
 * Stackable (10) percentage-based Health or Mana potion that returns a matching empty bottle on drink.
 */
public class MmoPotionItem extends Item {
    public enum Type { HEALTH, MANA }

    private final Type potionType;
    private final float restoreRatio;
    private final Supplier<Item> emptyBottle;

    public MmoPotionItem(Type potionType, float restoreRatio, Supplier<Item> emptyBottle, Properties properties) {
        super(properties.stacksTo(10));
        this.potionType = potionType;
        this.restoreRatio = restoreRatio;
        this.emptyBottle = emptyBottle;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 24;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide() && entity instanceof ServerPlayer player) {
            if (this.potionType == Type.HEALTH) {
                float heal = player.getMaxHealth() * this.restoreRatio;
                player.heal(heal);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.7F, 1.05F);
            } else {
                float maxMana = PlayerActiveSkillData.getMaxMana(player);
                float curMana = PlayerActiveSkillData.getMana(player);
                PlayerActiveSkillData.setMana(player, curMana + maxMana * this.restoreRatio);
                ActiveSkillEvents.sync(player);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.65F, 1.25F);
            }
        }

        ItemStack empty = new ItemStack(this.emptyBottle.get());
        if (entity instanceof Player player && !player.getAbilities().instabuild) {
            stack.shrink(1);
            if (stack.isEmpty()) {
                return empty;
            }
            if (!player.getInventory().add(empty)) {
                player.drop(empty, false);
            }
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int pct = Math.round(this.restoreRatio * 100.0F);
        if (this.potionType == Type.HEALTH) {
            tooltip.add(Component.literal("Restores " + pct + "% Max Health").withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Component.literal("Restores " + pct + "% Max Mana").withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.literal("Returns an empty bottle when consumed").withStyle(ChatFormatting.GRAY));
    }
}
