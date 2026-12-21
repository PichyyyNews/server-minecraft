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
    private static final ResourceLocation MOD_HP = EpicFightMod.identifier("skill_tree_max_health");
    private static final ResourceLocation MOD_HP_FLAT = EpicFightMod.identifier("skill_tree_max_health_flat");
    private static final ResourceLocation MOD_ARMOR = EpicFightMod.identifier("skill_tree_armor");
    private static final ResourceLocation MOD_ATK_SPD = EpicFightMod.identifier("skill_tree_attack_speed");
    private static final ResourceLocation MOD_ATK_SPD_FLAT = EpicFightMod.identifier("skill_tree_attack_speed_flat");
    private static final ResourceLocation MOD_MOVE = EpicFightMod.identifier("skill_tree_move_speed");
    private static final ResourceLocation MOD_SPELL = EpicFightMod.identifier("skill_tree_spell_power");
    private static final ResourceLocation MOD_MAGIC_FLAT = EpicFightMod.identifier("skill_tree_magic_damage_flat");
    private static final ResourceLocation MOD_MAGIC_PCT = EpicFightMod.identifier("skill_tree_magic_damage");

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

    /** Total skill points spent on allocated nodes (keystones cost 3). */
    public static int getSpentPoints(Set<String> allocated) {
        int spent = 0;
        for (String id : allocated) {
            PassiveNode node = PassiveSkillTree.getNode(id);
            if (node != null && node.getKind() != PassiveNode.Kind.CORE) {
                spent += node.getCost();
            }
        }
        return spent;
    }

    public static boolean canAllocate(Player player, String nodeId) {
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null || node.getCost() <= 0) {
            return false;
        }
        if (getSkillPoints(player) < node.getCost()) {
            return false;
        }
        Set<String> allocated = getAllocatedNodes(player);
        if (allocated.contains(nodeId)) {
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
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, tag.getInt(TAG_POINTS) - node.getCost());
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
        SkillTreeTotals totals = SkillTreeTotals.compute(getAllocatedNodes(player));
        SERVER_TOTALS.put(player.getUUID(), totals);

        // Hybrid flat bonuses (ADD_VALUE) so early points feel strong immediately without gear
        updateModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), MOD_ATK_FLAT, totals.flatAttackDamage(), AttributeModifier.Operation.ADD_VALUE);
        updateModifier(player.getAttribute(Attributes.ATTACK_SPEED), MOD_ATK_SPD_FLAT, totals.flatAttackSpeed(), AttributeModifier.Operation.ADD_VALUE);
        updateModifier(player.getAttribute(Attributes.MAX_HEALTH), MOD_HP_FLAT, totals.flatMaxHealth(), AttributeModifier.Operation.ADD_VALUE);

        // % stats are applied as ONE ADD_MULTIPLIED_TOTAL modifier each (never per-node, which would compound)
        updateModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), MOD_ATK, totals.attackDamagePercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateModifier(player.getAttribute(Attributes.ATTACK_SPEED), MOD_ATK_SPD, totals.attackSpeedPercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateModifier(player.getAttribute(Attributes.MAX_HEALTH), MOD_HP, totals.maxHealthPercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MOD_MOVE, totals.movementSpeedPercent(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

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

    /** Fraction of cooldown removed from active skills (0.18 = 18%), capped at 40%. */
    public static double getCooldownReduction(Player player) {
        return getTotals(player).cooldownReduction();
    }

    /** Total base flat Magic Damage (5.0 base + Staff/Grimoire gear + INT flat). */
    public static double getMagicDamage(Player player) {
        if (EpicFightAttributes.MAGIC_DAMAGE != null) {
            AttributeInstance inst = player.getAttribute(EpicFightAttributes.MAGIC_DAMAGE);
            if (inst != null) {
                return Math.max(1.0D, inst.getValue());
            }
        }
        return 5.0D + getTotals(player).flatMagicDamage();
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

    public static boolean canClientAllocate(String nodeId) {
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null || node.getCost() <= 0 || clientSkillPoints < node.getCost() || clientAllocatedNodes.contains(nodeId)) {
            return false;
        }
        for (String neighbor : node.getNeighbors()) {
            if (clientAllocatedNodes.contains(neighbor)) return true;
        }
        return false;
    }
}
