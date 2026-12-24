/*
 * Ported from P1nero's Epic Fight Bow (https://github.com/P1neapplell0/Epic-Bow)
 * Licensed under GNU Lesser General Public License v2.1 (LGPL-2.1)
 * Original authors: P1nero, Merlin204, yzlgdxw
 */
package yesman.epicfight.mmo.bow;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

public class MortisBowItem extends BowItem {
    public MortisBowItem(Properties properties) {
        super(properties);
    }

    public void releaseUsingSingleShot(@NotNull ItemStack itemStack, @NotNull Level level, @NotNull LivingEntity livingEntity, int remainTime) {
        super.releaseUsing(itemStack, level, livingEntity, remainTime);
    }

    @Override
    public void releaseUsing(@NotNull ItemStack itemStack, @NotNull Level level, @NotNull LivingEntity livingEntity, int remainTime) {
        // Epic Fight's BOW_AUTO animations own their release events. Calling
        // vanilla release twice here creates a second arrow beside the real
        // shot. Vanilla use must remain one normal arrow; AUTO3 emits its two
        // sequential shots through EFBowAnimations instead.
        super.releaseUsing(itemStack, level, livingEntity, remainTime);
    }
}
