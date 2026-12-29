package yesman.epicfight.world.gear;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;
import yesman.epicfight.world.skilltree.SkillTreeBranch;
import yesman.epicfight.world.skilltree.SkillTreeTotals;

import java.util.EnumMap;
import java.util.Map;

/**
 * Passive-Tree Stat Requirements (STR / VIT / AGI / INT) for Tier 2+ MMO gear.
 * Checked using actual allocated Passive Tree points (never display-only armor tags).
 */
public final class MmoGearRequirements {
    private MmoGearRequirements() {}

    public static Map<SkillTreeBranch, Integer> getRequirements(ItemStack stack) {
        Map<SkillTreeBranch, Integer> req = new EnumMap<>(SkillTreeBranch.class);
        if (stack == null || stack.isEmpty()) return req;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null || !id.getNamespace().equals(EpicFightMod.MODID)) return req;
        String p = id.getPath();

        // Tier 2 Gear (Lv.8-10): 5-8 allocated passive branch points
        if (p.startsWith("t2_")) {
            switch (p) {
                case "t2_greatsword" -> req.put(SkillTreeBranch.STR, 8);
                case "t2_sword", "t2_longsword" -> {
                    req.put(SkillTreeBranch.STR, 4);
                    req.put(SkillTreeBranch.VIT, 3);
                }
                case "t2_spear" -> {
                    req.put(SkillTreeBranch.STR, 4);
                    req.put(SkillTreeBranch.AGI, 3);
                }
                case "t2_tachi" -> {
                    req.put(SkillTreeBranch.STR, 3);
                    req.put(SkillTreeBranch.AGI, 5);
                }
                case "t2_dagger", "t2_glove", "t2_bow" -> req.put(SkillTreeBranch.AGI, 7);
                case "t2_staff", "t2_grimoire" -> req.put(SkillTreeBranch.INT, 7);
                case "t2_round_shield" -> {
                    req.put(SkillTreeBranch.AGI, 3);
                    req.put(SkillTreeBranch.VIT, 3);
                }
                case "t2_tower_shield" -> req.put(SkillTreeBranch.VIT, 7);
                default -> {
                    if (p.startsWith("t2_raider_")) {
                        req.put(SkillTreeBranch.STR, 4);
                        req.put(SkillTreeBranch.AGI, 3);
                    } else if (p.startsWith("t2_bulwark_")) {
                        req.put(SkillTreeBranch.VIT, 7);
                    } else if (p.startsWith("t2_arcane_")) {
                        req.put(SkillTreeBranch.INT, 7);
                    }
                }
            }
        } else if (p.startsWith("t3_")) {
            // Tier 3 Gear (Lv.18-20): 14-16 allocated passive branch points
            switch (p) {
                case "t3_greatsword" -> req.put(SkillTreeBranch.STR, 16);
                case "t3_sword", "t3_longsword" -> {
                    req.put(SkillTreeBranch.STR, 8);
                    req.put(SkillTreeBranch.VIT, 6);
                }
                case "t3_spear" -> {
                    req.put(SkillTreeBranch.STR, 8);
                    req.put(SkillTreeBranch.AGI, 6);
                }
                case "t3_tachi" -> {
                    req.put(SkillTreeBranch.STR, 6);
                    req.put(SkillTreeBranch.AGI, 9);
                }
                case "t3_dagger", "t3_glove", "t3_bow" -> req.put(SkillTreeBranch.AGI, 14);
                case "t3_staff", "t3_grimoire" -> req.put(SkillTreeBranch.INT, 14);
                case "t3_round_shield" -> {
                    req.put(SkillTreeBranch.AGI, 6);
                    req.put(SkillTreeBranch.VIT, 6);
                }
                case "t3_tower_shield" -> req.put(SkillTreeBranch.VIT, 14);
                default -> {
                    if (p.startsWith("t3_raider_")) {
                        req.put(SkillTreeBranch.STR, 8);
                        req.put(SkillTreeBranch.AGI, 6);
                    } else if (p.startsWith("t3_bulwark_")) {
                        req.put(SkillTreeBranch.VIT, 14);
                    } else if (p.startsWith("t3_arcane_")) {
                        req.put(SkillTreeBranch.INT, 14);
                    }
                }
            }
        }
        return req;
    }

    public static boolean hasRequirements(ItemStack stack) {
        return !getRequirements(stack).isEmpty();
    }

    public static boolean meets(Player player, ItemStack stack) {
        Map<SkillTreeBranch, Integer> req = getRequirements(stack);
        if (req.isEmpty()) return true;
        if (player == null) return false;
        if (player.isCreative()) return true;
        SkillTreeTotals totals = player.level().isClientSide()
                ? PlayerSkillTreeData.getClientTotals()
                : PlayerSkillTreeData.getTotals(player);
        for (var e : req.entrySet()) {
            if (totals.getBranchPoints(e.getKey()) < e.getValue()) {
                return false;
            }
        }
        return true;
    }

    public static String formatShort(ItemStack stack) {
        Map<SkillTreeBranch, Integer> req = getRequirements(stack);
        if (req.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (SkillTreeBranch b : new SkillTreeBranch[]{SkillTreeBranch.STR, SkillTreeBranch.AGI, SkillTreeBranch.VIT, SkillTreeBranch.INT}) {
            Integer v = req.get(b);
            if (v != null && v > 0) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append(b.name()).append(' ').append(v);
            }
        }
        return sb.toString();
    }
}
