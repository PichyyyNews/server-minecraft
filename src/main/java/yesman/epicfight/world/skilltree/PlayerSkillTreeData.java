package yesman.epicfight.world.skilltree;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerSkillTreeData {
    private static final String TAG_ROOT = "epicfight_skill_tree";
    private static final String TAG_POINTS = "skill_points";
    private static final String TAG_LAST_LEVEL = "last_level";
    private static final String TAG_NODES = "allocated_nodes";

    private static final ResourceLocation MOD_ATK = EpicFightMod.identifier("skill_tree_attack_damage");
    private static final ResourceLocation MOD_ATK_FLAT = EpicFightMod.identifier("skill_tree_attack_damage_flat");
    private static final ResourceLocation MOD_BASE_HP = EpicFightMod.identifier("mmo_base_max_health");
    private static final ResourceLocation MOD_LEVEL_HP = EpicFightMod.identifier("mmo_level_max_health");
    private static final ResourceLocation MOD_HP = EpicFightMod.identifier("skill_tree_max_health");
    private static final ResourceLocation MOD_HP_FLAT = EpicFightMod.identifier("skill_tree_max_health_flat");
    private static final ResourceLocation MOD_ARMOR = EpicFightMod.identifier("skill_tree_armor");
    private static final ResourceLocation MOD_ATK_SPD = EpicFightMod.identifier("skill_tree_attack_speed");
    private static final ResourceLocation MOD_ATK_SPD_FLAT = EpicFightMod.identifier("skill_tree_attack_speed_flat");
    private static final ResourceLocation MOD_MOVE = EpicFightMod.identifier("skill_tree_move_speed");
    private static final ResourceLocation MOD_SPELL = EpicFightMod.identifier("skill_tree_spell_power");
    private static final ResourceLocation MOD_MAGIC_FLAT = EpicFightMod.identifier("skill_tree_magic_damage_flat");
    private static final ResourceLocation MOD_MAGIC_PCT = EpicFightMod.identifier("skill_tree_magic_damage");
    private static final ResourceLocation MOD_MAGIC_RES = EpicFightMod.identifier("skill_tree_magic_resistance");
    private static final ResourceLocation MOD_KB_RES = EpicFightMod.identifier("skill_tree_knockback_resistance");

    /** Open PvPvE MMO Base HP bonus (+8 over Vanilla 20 = 28 base) & +1.5% Max HP per XP level. */
    public static final double MMO_BASE_HP_BONUS = 8.0D;
    public static final double LEVEL_HP_PCT_PER_LEVEL = 0.015D;
    /** Opposite branch cross-penalty: first 8 nodes in the lesser branch of STR-VIT or AGI-INT are 1x, beyond 8 are 3x. */
    public static final int CROSS_BRANCH_FREE_NODES = 8;
    public static final int CROSS_BRANCH_MULT = 3;

    // Server-side cache of aggregated totals (recomputed on allocate / reset / login / respawn)
    private static final Map<UUID, SkillTreeTotals> SERVER_TOTALS = new ConcurrentHashMap<>();

    // Client-side mirror
    private static int clientSkillPoints = 0;
    private static final Set<String> clientAllocatedNodes = new LinkedHashSet<>();
    private static SkillTreeTotals clientTotals = SkillTreeTotals.compute(Set.of());

    static {
        clientAllocatedNodes.add(PassiveSkillTree.START_NODE_ID);
    }

    private PlayerSkillTreeData() {
    }

    private static CompoundTag getOrCreateTag(Player player) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(TAG_ROOT, Tag.TAG_COMPOUND)) {
            CompoundTag tag = new CompoundTag();
            tag.putInt(TAG_POINTS, 0);
            tag.putInt(TAG_LAST_LEVEL, player.experienceLevel);
            ListTag list = new ListTag();
            list.add(StringTag.valueOf(PassiveSkillTree.START_NODE_ID));
            tag.put(TAG_NODES, list);
            persistent.put(TAG_ROOT, tag);
        }
        return persistent.getCompound(TAG_ROOT);
    }

    public static int getSkillPoints(Player player) {
        return getOrCreateTag(player).getInt(TAG_POINTS);
    }

    public static void addSkillPoints(Player player, int amount) {
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, Math.max(0, tag.getInt(TAG_POINTS) + amount));
    }

    public static void setSkillPoints(Player player, int amount) {
        getOrCreateTag(player).putInt(TAG_POINTS, Math.max(0, amount));
    }

    /** Wipes all allocated Passive Tree nodes, zeroes points, and resets tracked XP level to 0. */
    public static void hardReset(Player player) {
        player.getPersistentData().remove(TAG_ROOT);
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, 0);
        tag.putInt(TAG_LAST_LEVEL, 0);
        invalidate(player.getUUID());
        applyAttributes(player, 0);
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    public static int getLastTrackedLevel(Player player) {
        return getOrCreateTag(player).getInt(TAG_LAST_LEVEL);
    }

    public static void setLastTrackedLevel(Player player, int level) {
        getOrCreateTag(player).putInt(TAG_LAST_LEVEL, level);
    }

    public static Set<String> getAllocatedNodes(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        ListTag list = tag.getList(TAG_NODES, Tag.TAG_STRING);
        Set<String> nodes = new LinkedHashSet<>();
        nodes.add(PassiveSkillTree.START_NODE_ID);
        for (int i = 0; i < list.size(); i++) {
            nodes.add(list.getString(i));
        }
        return nodes;
    }

    /**
     * Order-independent total skill-point cost of an allocated node set, enforcing opposite-branch
     * cross penalties (STR-VIT and AGI-INT): the lesser branch gets 8 nodes at normal cost (1 / 3),
     * and every node beyond 8 costs 3x (3 / 9).
     */
    public static int computeTotalCost(Set<String> allocated) {
        java.util.List<PassiveNode> strNodes = new java.util.ArrayList<>();
        java.util.List<PassiveNode> vitNodes = new java.util.ArrayList<>();
        java.util.List<PassiveNode> agiNodes = new java.util.ArrayList<>();
        java.util.List<PassiveNode> intNodes = new java.util.ArrayList<>();
        int other = 0;

        for (String id : allocated) {
            PassiveNode n = PassiveSkillTree.getNode(id);
            if (n == null || n.getKind() == PassiveNode.Kind.CORE || n.getCost() <= 0) continue;
            switch (n.getBranch()) {
                case STR -> strNodes.add(n);
                case VIT -> vitNodes.add(n);
                case AGI -> agiNodes.add(n);
                case INT -> intNodes.add(n);
                default -> other += n.getCost();
            }
        }
        return other + computePairCost(strNodes, vitNodes) + computePairCost(agiNodes, intNodes);
    }

    private static int computePairCost(java.util.List<PassiveNode> a, java.util.List<PassiveNode> b) {
        if (a.isEmpty() && b.isEmpty()) return 0;
        if (a.isEmpty()) return sumNormal(b);
        if (b.isEmpty()) return sumNormal(a);

        // Identify the lesser branch (ties pick whichever yields the lower penalty so order never matters)
        if (a.size() < b.size()) {
            return sumNormal(b) + sumPenalized(a);
        } else if (b.size() < a.size()) {
            return sumNormal(a) + sumPenalized(b);
        } else {
            return Math.min(sumNormal(a) + sumPenalized(b), sumNormal(b) + sumPenalized(a));
        }
    }

    private static int sumNormal(java.util.List<PassiveNode> list) {
        int sum = 0;
        for (PassiveNode n : list) sum += n.getCost();
        return sum;
    }

    private static int sumPenalized(java.util.List<PassiveNode> list) {
        if (list.size() <= CROSS_BRANCH_FREE_NODES) return sumNormal(list);
        java.util.List<PassiveNode> sorted = new java.util.ArrayList<>(list);
        sorted.sort(java.util.Comparator
                .comparingInt((PassiveNode n) -> PassiveSkillTree.getMinHops(n.getId()))
                .thenComparing(PassiveNode::getId));
        int sum = 0;
        for (int i = 0; i < sorted.size(); i++) {
            int base = sorted.get(i).getCost();
            sum += (i < CROSS_BRANCH_FREE_NODES) ? base : (base * CROSS_BRANCH_MULT);
        }
        return sum;
    }

    /** Exact incremental cost of allocating nodeId on top of currentAllocated (1, 3, or 9 pts). */
    public static int getNodeEffectiveCost(Set<String> currentAllocated, String nodeId) {
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null || node.getCost() <= 0 || currentAllocated.contains(nodeId)) {
            return node != null ? node.getCost() : 0;
        }
        Set<String> withNode = new LinkedHashSet<>(currentAllocated);
        withNode.add(nodeId);
        return Math.max(node.getCost(), computeTotalCost(withNode) - computeTotalCost(currentAllocated));
    }

    /** Total skill points spent on allocated nodes (including cross-branch penalties). */
    public static int getSpentPoints(Set<String> allocated) {
        return computeTotalCost(allocated);
    }

    public static boolean canAllocate(Player player, String nodeId) {
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null || node.getCost() <= 0) {
            return false;
        }
        Set<String> allocated = getAllocatedNodes(player);
        if (allocated.contains(nodeId)) {
            return false;
        }
        int effectiveCost = getNodeEffectiveCost(allocated, nodeId);
        if (getSkillPoints(player) < effectiveCost) {
            return false;
        }
        for (String neighbor : node.getNeighbors()) {
            if (allocated.contains(neighbor)) {
                return true;
            }
        }
        return false;
    }

    public static boolean allocateNode(Player player, String nodeId) {
        if (!canAllocate(player, nodeId)) {
            return false;
        }
        Set<String> allocated = getAllocatedNodes(player);
        int effectiveCost = getNodeEffectiveCost(allocated, nodeId);
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, Math.max(0, tag.getInt(TAG_POINTS) - effectiveCost));
        ListTag list = tag.getList(TAG_NODES, Tag.TAG_STRING);
        list.add(StringTag.valueOf(nodeId));
        tag.put(TAG_NODES, list);
        applyAttributes(player);
        return true;
    }

    public static void reset(Player player) {
        Set<String> allocated = getAllocatedNodes(player);
        int refunded = getSpentPoints(allocated);
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, tag.getInt(TAG_POINTS) + refunded);
        ListTag list = new ListTag();
        list.add(StringTag.valueOf(PassiveSkillTree.START_NODE_ID));
        tag.put(TAG_NODES, list);
        applyAttributes(player);
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    /** Aggregated, cached totals for a server-side player. */
    public static SkillTreeTotals getTotals(Player player) {
        if (player.level().isClientSide()) {
            return clientTotals;
        }
        return SERVER_TOTALS.computeIfAbsent(player.getUUID(), id -> SkillTreeTotals.compute(getAllocatedNodes(player)));
    }

    public static void invalidate(UUID uuid) {
        SERVER_TOTALS.remove(uuid);
    }

    public static void applyAttributes(Player player) {
        applyAttributes(player, Math.max(0, player.experienceLevel));
    }

    public static void applyAttributes(Player player, int xpLevel) {
        SkillTreeTotals totals = SkillTreeTotals.compute(getAllocatedNodes(player));
        SERVER_TOTALS.put(player.getUUID(), totals);

        // MMO Base HP (+8 -> 28 base) & Level HP Multiplier (+1.5% per XP level)
        updateModifier(player.getAttribute(Attributes.MAX_HEALTH), MOD_BASE_HP, MMO_BASE_HP_BONUS, AttributeModifier.Operation.ADD_VALUE);
        updateModifier(player.getAttribute(Attributes.MAX_HEALTH), MOD_LEVEL_HP, Math.max(0, xpLevel) * LEVEL_HP_PCT_PER_LEVEL, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

        // Hybrid flat bonuses (ADD_VALUE) so early points feel strong immediately without gear
        updateModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), MOD_ATK_FLAT, totals.flatAttackDamage(), AttributeModifier.Operation.ADD_VALUE);
        updateModifier(player.getAttribute(Attributes.ATTACK_SPEED), MOD_ATK_SPD_FLAT, totals.flatAttackSpeed(), AttributeModifier.Operation.ADD_VALUE);
        updateModifier(player.getAttribute(Attributes.MAX_HEALTH), MOD_HP_FLAT, totals.flatMaxHealth(), AttributeModifier.Operation.ADD_VALUE);

        // % stats are applied as ONE ADD_MULTIPLIED_TOTAL modifier each (never per-node, which would compound)
        updateModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), MOD_ATK, totals.attackDamagePercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateModifier(player.getAttribute(Attributes.ATTACK_SPEED), MOD_ATK_SPD, totals.attackSpeedPercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateModifier(player.getAttribute(Attributes.MAX_HEALTH), MOD_HP, totals.maxHealthPercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MOD_MOVE, totals.movementSpeedPercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

        // VIT Knockback Resistance & Magic Resistance from tree nodes + affinity
        updateModifier(player.getAttribute(Attributes.KNOCKBACK_RESISTANCE), MOD_KB_RES, totals.knockbackResistance(), AttributeModifier.Operation.ADD_VALUE);
        if (EpicFightAttributes.MAGIC_RESISTANCE != null) {
            updateModifier(player.getAttribute(EpicFightAttributes.MAGIC_RESISTANCE), MOD_MAGIC_RES, totals.magicResistance(), AttributeModifier.Operation.ADD_VALUE);
        }

        // Armor: tree + gear total is capped (armor above 20 has no effect in vanilla)
        AttributeInstance armor = player.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            armor.removeModifier(MOD_ARMOR);
            double gear = armor.getValue();
            double allowed = Math.max(0.0D, PassiveSkillTree.getCapArmorTotal() - gear);
            double add = Math.min(totals.armorBonus(), allowed);
            if (add != 0.0D) {
                armor.addPermanentModifier(new AttributeModifier(MOD_ARMOR, add, AttributeModifier.Operation.ADD_VALUE));
            }
        }

        // Spell power, flat & % Magic Damage are real attributes so gear (Staff/Grimoire) adds cleanly without mixing with AD
        if (EpicFightAttributes.MAGIC_DAMAGE != null) {
            AttributeInstance mag = player.getAttribute(EpicFightAttributes.MAGIC_DAMAGE);
            updateModifier(mag, MOD_MAGIC_FLAT, totals.flatMagicDamage(), AttributeModifier.Operation.ADD_VALUE);
            updateModifier(mag, MOD_MAGIC_PCT, totals.magicDamagePercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        if (EpicFightAttributes.SPELL_POWER != null) {
            AttributeInstance spell = player.getAttribute(EpicFightAttributes.SPELL_POWER);
            updateModifier(spell, MOD_SPELL, totals.spellPower(), AttributeModifier.Operation.ADD_VALUE);
        }

        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    private static void updateModifier(AttributeInstance instance, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        if (instance == null) return;
        instance.removeModifier(id);
        if (amount != 0.0) {
            instance.addPermanentModifier(new AttributeModifier(id, amount, op));
        }
    }

    public static double getCritRate(Player player) {
        return getTotals(player).critRate();
    }

    public static double getCritDamageBonus(Player player) {
        return getTotals(player).critDamageBonus();
    }

    public static double getCritMultiplier(Player player) {
        return getTotals(player).critMultiplier();
    }

    /** Fraction of cooldown removed from active skills (0.18 = 18%), capped at 40%. Includes identified gear CDR! */
    public static double getCooldownReduction(Player player) {
        double gearCdr = yesman.epicfight.world.gear.MmoGearData.getEquippedAffixSum(
                player, yesman.epicfight.world.gear.MmoGearData.AffixType.CDR) / 100.0D;
        return Math.min(0.40D, getTotals(player).cooldownReduction() + gearCdr);
    }

    /** Total base flat Magic Damage (2.0 base + Staff/Grimoire gear + INT flat). */
    public static double getMagicDamage(Player player) {
        if (EpicFightAttributes.MAGIC_DAMAGE != null) {
            AttributeInstance inst = player.getAttribute(EpicFightAttributes.MAGIC_DAMAGE);
            if (inst != null) {
                return Math.max(1.0D, inst.getValue());
            }
        }
        return 2.0D + getTotals(player).flatMagicDamage();
    }

    /** Total Spell Power of the player (tree + gear attributes) as a fraction (0.325 = +32.5%). */
    public static double getSpellPower(Player player) {
        if (EpicFightAttributes.SPELL_POWER != null) {
            AttributeInstance inst = player.getAttribute(EpicFightAttributes.SPELL_POWER);
            if (inst != null) {
                return Math.max(0.0D, inst.getValue());
            }
        }
        return getTotals(player).spellPower();
    }

    // Client mirror methods
    public static void updateClientData(int points, Set<String> nodes) {
        clientSkillPoints = points;
        clientAllocatedNodes.clear();
        clientAllocatedNodes.add(PassiveSkillTree.START_NODE_ID);
        clientAllocatedNodes.addAll(nodes);
        clientTotals = SkillTreeTotals.compute(clientAllocatedNodes);
    }

    public static int getClientSkillPoints() {
        return clientSkillPoints;
    }

    public static Set<String> getClientAllocatedNodes() {
        return Collections.unmodifiableSet(clientAllocatedNodes);
    }

    public static SkillTreeTotals getClientTotals() {
        return clientTotals;
    }

    public static double getClientCooldownReduction() {
        return clientTotals.cooldownReduction();
    }

    public static int getClientNodeCost(String nodeId) {
        return getNodeEffectiveCost(clientAllocatedNodes, nodeId);
    }

    public static boolean canClientAllocate(String nodeId) {
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null || node.getCost() <= 0 || clientAllocatedNodes.contains(nodeId)) {
            return false;
        }
        int effCost = getNodeEffectiveCost(clientAllocatedNodes, nodeId);
        if (clientSkillPoints < effCost) {
            return false;
        }
        for (String neighbor : node.getNeighbors()) {
            if (clientAllocatedNodes.contains(neighbor)) return true;
        }
        return false;
    }
}
