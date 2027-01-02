package yesman.epicfight.world.entity;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.registry.entries.EpicFightItems;

import javax.annotation.Nullable;

/**
 * Shared MMO rules for the Lv.1-5 Skeleton monster set:
 *   - Ally check (prevents friendly fire & infighting across all 6 skeleton types)
 *   - Mixed Level 1-5 scaling (challenging early-game MMO curve)
 *   - Exact EXP reward formula on player kill:
 *       diff = playerLevel - mobLevel
 *       diff <= 10 -> 1..3 EXP | 10 < diff <= 15 -> 1 EXP | diff > 15 -> 0 EXP
 *   - 30% chance to drop Cracked Bone / Broken Arrow / Tattered Cloth
 */
public final class MmoSkeletonLootAndLevel {
    private MmoSkeletonLootAndLevel() {}

    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = 5;
    public static final float LOOT_DROP_CHANCE = 0.30F;

    public static boolean isSkeletonAlly(@Nullable Entity e) {
        return e instanceof ArmedSkeletonEntity
                || e instanceof HytaleSkeletonZombieEntity
                || e instanceof HytaleSkeletonEntity
                || e instanceof OrbisSkeletonEntity;
    }

    public static int rollLevel(RandomSource random) {
        return MIN_LEVEL + random.nextInt(MAX_LEVEL - MIN_LEVEL + 1);
    }

    public static void applyLevelScaling(Monster mob, int level, double baseHp, double baseDmg) {
        int clamped = Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
        double hpMult = 1.0D + (clamped - 1) * 0.10D;  // Lv1=1.00x .. Lv5=1.40x
        double dmgMult = 1.0D + (clamped - 1) * 0.10D; // Lv1=1.00x .. Lv5=1.40x

        AttributeInstance hpAttr = mob.getAttribute(Attributes.MAX_HEALTH);
        if (hpAttr != null) {
            double newMax = Math.round(baseHp * hpMult);
            hpAttr.setBaseValue(newMax);
            mob.setHealth((float) newMax);
        }
        AttributeInstance dmgAttr = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmgAttr != null) {
            dmgAttr.setBaseValue(baseDmg * dmgMult);
        }
    }

    public static Component formatLevelName(Component baseName, int level) {
        return Component.literal("[Lv." + Math.max(1, level) + "] ")
                .withStyle(ChatFormatting.GOLD)
                .append(baseName.copy().withStyle(ChatFormatting.WHITE));
    }

    public static void handleDeathRewards(Monster mob, int mobLevel, DamageSource source, @Nullable Item preferredLoot) {
        if (mob.level().isClientSide()) return;

        ServerPlayer killer = null;
        if (source.getEntity() instanceof ServerPlayer sp) {
            killer = sp;
        } else if (mob.getKillCredit() instanceof ServerPlayer sp) {
            killer = sp;
        }
        if (killer == null) return;

        // 1) Exact MMO EXP formula (direct grant, vanilla XP orbs disabled)
        int diff = killer.experienceLevel - mobLevel;
        int exp;
        if (diff > 15) {
            exp = 0;
        } else if (diff > 10) {
            exp = 1;
        } else {
            exp = 1 + mob.getRandom().nextInt(3); // 1..3 EXP
        }

        if (exp > 0) {
            killer.giveExperiencePoints(exp);
            killer.displayClientMessage(Component.literal("+" + exp + " EXP").withStyle(ChatFormatting.YELLOW), true);
        } else {
            killer.displayClientMessage(Component.literal("+0 EXP (Level too high)").withStyle(ChatFormatting.GRAY), true);
        }

        // 2) 30% chance to drop Cracked Bone / Broken Arrow / Tattered Cloth
        if (mob.getRandom().nextFloat() < LOOT_DROP_CHANCE) {
            Item bone = EpicFightItems.CRACKED_BONE.get();
            Item arrow = EpicFightItems.BROKEN_ARROW.get();
            Item cloth = EpicFightItems.TATTERED_CLOTH.get();
            Item drop;
            if (preferredLoot != null && mob.getRandom().nextFloat() < 0.55F) {
                drop = preferredLoot;
            } else {
                drop = switch (mob.getRandom().nextInt(3)) {
                    case 1 -> arrow;
                    case 2 -> cloth;
                    default -> bone;
                };
            }
            mob.spawnAtLocation(new ItemStack(drop, 1));
        }
    }
}
