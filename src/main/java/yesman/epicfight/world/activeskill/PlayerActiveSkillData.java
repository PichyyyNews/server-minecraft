package yesman.epicfight.world.activeskill;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent Active Skill Points, unlocked skills, 5 hotbar bindings (Q/E/R/T/G),
 * Mana (default Max 100, +8/s regen), and per-slot cooldown tracking.
 */
public final class PlayerActiveSkillData {
    public static final String TAG_ROOT = "epicfight_active_skills";
    private static final String TAG_POINTS = "skill_points";
    private static final String TAG_LAST_LEVEL = "last_level";
    private static final String TAG_MANA = "mana";
    private static final String TAG_UNLOCKED = "unlocked";
    private static final String TAG_LEVELS = "skill_levels";
    private static final String TAG_SLOTS = "slots";

    public static final float DEFAULT_MAX_MANA = 100.0F;
    public static final float MANA_REGEN_PER_TICK = 2.0F / 20.0F; // Base +2 Mana/sec

    public static float getManaRegenPerTick(Player player) {
        double bonus = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getTotals(player).manaRegenPercent()
                + yesman.epicfight.world.gear.MmoGearData.getEquippedAffixSum(
                        player, yesman.epicfight.world.gear.MmoGearData.AffixType.MANA_REGEN) / 100.0D;
        return (float) (MANA_REGEN_PER_TICK * (1.0D + bonus));
    }
    public static final int CHARGED_CAST_DELAY_TICKS = 10; // 0.5s anti-spam delay between roll/step casts

    // Server-side per-player cooldowns & charges: slot index 0..4
    private static final Map<UUID, int[]> SERVER_COOLDOWNS = new ConcurrentHashMap<>();
    private static final Map<UUID, int[]> SERVER_CHARGES = new ConcurrentHashMap<>();
    private static final Map<UUID, int[]> SERVER_CAST_DELAYS = new ConcurrentHashMap<>();

    // Client-side mirrors
    private static int clientPoints = 1;
    private static float clientMana = DEFAULT_MAX_MANA;
    private static float clientMaxMana = DEFAULT_MAX_MANA;
    private static final Set<String> clientUnlocked = new LinkedHashSet<>();
    private static final Map<String, Integer> clientLevels = new ConcurrentHashMap<>();
    private static final String[] clientSlots = { "", "", "", "", "" };
    private static final int[] clientCooldowns = new int[ActiveSkillCatalog.SLOT_COUNT];
    private static final int[] clientMaxCooldowns = new int[ActiveSkillCatalog.SLOT_COUNT];
    private static final int[] clientCharges = { 1, 1, 1, 1, 1 };
    private static final int[] clientCastDelays = new int[ActiveSkillCatalog.SLOT_COUNT];

    private PlayerActiveSkillData() {}

    public static CompoundTag getOrCreateTag(Player player) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(TAG_ROOT, Tag.TAG_COMPOUND)) {
            CompoundTag tag = new CompoundTag();
            tag.putInt(TAG_POINTS, 1); // Start with 1 free Active Skill Point
            tag.putInt(TAG_LAST_LEVEL, player.experienceLevel);
            tag.putFloat(TAG_MANA, DEFAULT_MAX_MANA);
            tag.put(TAG_UNLOCKED, new ListTag());
            ListTag slots = new ListTag();
            for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
                slots.add(StringTag.valueOf(""));
            }
            tag.put(TAG_SLOTS, slots);
            persistent.put(TAG_ROOT, tag);
        }
        return persistent.getCompound(TAG_ROOT);
    }

    public static int getPoints(Player player) {
        return getOrCreateTag(player).getInt(TAG_POINTS);
    }

    public static void addPoints(Player player, int amount) {
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, Math.max(0, tag.getInt(TAG_POINTS) + amount));
    }

    public static void setPoints(Player player, int amount) {
        getOrCreateTag(player).putInt(TAG_POINTS, Math.max(0, amount));
    }

    /** Wipes all Active Skills, slots, cooldowns, resets points to starter 1, mana to full, and tracked level to 0. */
    public static void hardReset(Player player) {
        player.getPersistentData().remove(TAG_ROOT);
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, 1);
        tag.putInt(TAG_LAST_LEVEL, 0);
        tag.putFloat(TAG_MANA, DEFAULT_MAX_MANA);
        clearServerCooldowns(player.getUUID());
    }

    public static int getLastTrackedLevel(Player player) {
        return getOrCreateTag(player).getInt(TAG_LAST_LEVEL);
    }

    public static void setLastTrackedLevel(Player player, int level) {
        getOrCreateTag(player).putInt(TAG_LAST_LEVEL, level);
    }

    public static float getMaxMana(Player player) {
        return DEFAULT_MAX_MANA + (float) yesman.epicfight.world.skilltree.PlayerSkillTreeData.getTotals(player).flatMaxMana();
    }

    public static float getMana(Player player) {
        CompoundTag tag = getOrCreateTag(player);
        return Math.min(getMaxMana(player), Math.max(0.0F, tag.getFloat(TAG_MANA)));
    }

    public static void setMana(Player player, float value) {
        CompoundTag tag = getOrCreateTag(player);
        tag.putFloat(TAG_MANA, Math.max(0.0F, Math.min(getMaxMana(player), value)));
    }

    public static Set<String> getUnlocked(Player player) {
        ListTag list = getOrCreateTag(player).getList(TAG_UNLOCKED, Tag.TAG_STRING);
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < list.size(); i++) {
            String id = list.getString(i);
            if (ActiveSkillCatalog.get(id) != null) {
                out.add(id);
            }
        }
        return out;
    }

    public static List<String> getSlots(Player player) {
        ListTag list = getOrCreateTag(player).getList(TAG_SLOTS, Tag.TAG_STRING);
        List<String> out = new ArrayList<>(ActiveSkillCatalog.SLOT_COUNT);
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            out.add(i < list.size() ? list.getString(i) : "");
        }
        return out;
    }

    public static int getSkillLevel(Player player, String skillId) {
        if (skillId == null || skillId.isEmpty() || ActiveSkillCatalog.get(skillId) == null) return 0;
        CompoundTag root = getOrCreateTag(player);
        CompoundTag levels = root.getCompound(TAG_LEVELS);
        if (levels.contains(skillId, Tag.TAG_INT)) {
            return Math.max(0, Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, levels.getInt(skillId)));
        }
        // Backwards compatibility: previously unlocked skills default to Lv.1
        return getUnlocked(player).contains(skillId) ? 1 : 0;
    }

    public static Map<String, Integer> getAllSkillLevels(Player player) {
        Map<String, Integer> out = new java.util.HashMap<>();
        for (String id : getUnlocked(player)) {
            int lvl = getSkillLevel(player, id);
            if (lvl > 0) out.put(id, lvl);
        }
        return out;
    }

    /** Total points invested strictly inside a single class line (does NOT include shared Step/Roll). */
    public static int getLinePoints(Player player, ActiveSkillCatalog.SkillLine line) {
        int total = 0;
        for (ActiveSkillCatalog.Entry e : ActiveSkillCatalog.allOrdered()) {
            if (ActiveSkillCatalog.lineOf(e.id()) == line) {
                total += getSkillLevel(player, e.id());
            }
        }
        return total;
    }

    /** Points invested strictly inside a class line in ranks lower than {@code targetRank}. */
    public static int getLinePointsBelowRank(Player player, ActiveSkillCatalog.SkillLine line, int targetRank) {
        int total = 0;
        for (ActiveSkillCatalog.Entry e : ActiveSkillCatalog.allOrdered()) {
            if (ActiveSkillCatalog.lineOf(e.id()) == line && ActiveSkillCatalog.rankOf(e.id()) < targetRank) {
                total += getSkillLevel(player, e.id());
            }
        }
        return total;
    }

    public static boolean isRankUnlocked(Player player, ActiveSkillCatalog.SkillLine line, int rank) {
        if (rank <= 1 || line == ActiveSkillCatalog.SkillLine.SHARED) return true;
        if (!isRankUnlocked(player, line, rank - 1)) return false;
        int req = ActiveSkillCatalog.RANK_POINT_REQ[Math.min(4, Math.max(1, rank))];
        return getLinePointsBelowRank(player, line, rank) >= req;
    }

    public static boolean canUpgradeSkill(Player player, String skillId) {
        ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(skillId);
        if (entry == null) return false;
        int curLvl = getSkillLevel(player, skillId);
        if (curLvl >= ActiveSkillCatalog.MAX_SKILL_LEVEL) return false;
        if (getPoints(player) < 1) return false;
        return isRankUnlocked(player, ActiveSkillCatalog.lineOf(skillId), ActiveSkillCatalog.rankOf(skillId));
    }

    public static boolean unlockOrUpgradeSkill(Player player, String skillId) {
        if (!canUpgradeSkill(player, skillId)) return false;
        CompoundTag tag = getOrCreateTag(player);
        int curLvl = getSkillLevel(player, skillId);
        int newLvl = curLvl + 1;

        tag.putInt(TAG_POINTS, Math.max(0, tag.getInt(TAG_POINTS) - 1));
        if (!tag.contains(TAG_LEVELS, Tag.TAG_COMPOUND)) {
            tag.put(TAG_LEVELS, new CompoundTag());
        }
        tag.getCompound(TAG_LEVELS).putInt(skillId, newLvl);

        if (curLvl == 0) {
            ListTag list = tag.getList(TAG_UNLOCKED, Tag.TAG_STRING);
            list.add(StringTag.valueOf(skillId));
            tag.put(TAG_UNLOCKED, list);
        }
        return true;
    }

    public static boolean unlockSkill(Player player, String skillId) {
        return unlockOrUpgradeSkill(player, skillId);
    }

    /** Total Active Skill Points spent across all unlocked skills (1 pt per level). */
    public static int getSpentPoints(Player player) {
        int spent = 0;
        for (String id : getUnlocked(player)) {
            spent += getSkillLevel(player, id);
        }
        return spent;
    }

    /** Resets all Active Skills, levels, hotbar slots, and cooldowns, refunding every spent point. */
    public static int resetAllSkills(Player player) {
        int refunded = getSpentPoints(player);
        CompoundTag tag = getOrCreateTag(player);
        tag.putInt(TAG_POINTS, Math.max(0, tag.getInt(TAG_POINTS) + refunded));
        tag.put(TAG_UNLOCKED, new ListTag());
        tag.put(TAG_LEVELS, new CompoundTag());
        ListTag slots = new ListTag();
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            slots.add(StringTag.valueOf(""));
        }
        tag.put(TAG_SLOTS, slots);
        clearServerCooldowns(player.getUUID());
        return refunded;
    }

    public static boolean equipSkill(Player player, int slot, String skillId) {
        if (slot < 0 || slot >= ActiveSkillCatalog.SLOT_COUNT) return false;
        String safeId = skillId == null ? "" : skillId;
        if (!safeId.isEmpty()) {
            if (ActiveSkillCatalog.get(safeId) == null || !getUnlocked(player).contains(safeId)) {
                return false;
            }
        }
        List<String> slots = getSlots(player);
        // Avoid duplicate binding across hotbar slots
        if (!safeId.isEmpty()) {
            for (int i = 0; i < slots.size(); i++) {
                if (i != slot && safeId.equals(slots.get(i))) {
                    slots.set(i, "");
                }
            }
        }
        slots.set(slot, safeId);
        ListTag tagList = new ListTag();
        for (String s : slots) {
            tagList.add(StringTag.valueOf(s));
        }
        getOrCreateTag(player).put(TAG_SLOTS, tagList);
        return true;
    }

    public static int[] getServerCooldowns(UUID uuid) {
        return SERVER_COOLDOWNS.computeIfAbsent(uuid, k -> new int[ActiveSkillCatalog.SLOT_COUNT]);
    }

    public static int[] getServerCharges(Player player) {
        UUID uuid = player.getUUID();
        int[] ch = SERVER_CHARGES.computeIfAbsent(uuid, k -> {
            int[] arr = new int[ActiveSkillCatalog.SLOT_COUNT];
            Arrays.fill(arr, -1);
            return arr;
        });
        List<String> slots = getSlots(player);
        double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getCooldownReduction(player);
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(slots.get(i));
            int maxC = entry != null ? entry.maxCharges() : 1;
            if (ch[i] < 0 || ch[i] > maxC) {
                ch[i] = maxC;
            }
        }
        return ch;
    }

    public static int[] getServerCastDelays(UUID uuid) {
        return SERVER_CAST_DELAYS.computeIfAbsent(uuid, k -> new int[ActiveSkillCatalog.SLOT_COUNT]);
    }

    public static void resetServerSlot(Player player, int slot) {
        if (slot < 0 || slot >= ActiveSkillCatalog.SLOT_COUNT) return;
        int[] cds = getServerCooldowns(player.getUUID());
        cds[slot] = 0;
        int[] delays = getServerCastDelays(player.getUUID());
        delays[slot] = 0;
        List<String> slots = getSlots(player);
        ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(slots.get(slot));
        int[] ch = SERVER_CHARGES.computeIfAbsent(player.getUUID(), k -> {
            int[] arr = new int[ActiveSkillCatalog.SLOT_COUNT];
            Arrays.fill(arr, -1);
            return arr;
        });
        ch[slot] = entry != null ? entry.maxCharges() : 1;
    }

    public static void clearServerCooldowns(UUID uuid) {
        SERVER_COOLDOWNS.remove(uuid);
        SERVER_CHARGES.remove(uuid);
        SERVER_CAST_DELAYS.remove(uuid);
    }

    public static void tickServerCooldowns(Player player) {
        UUID uuid = player.getUUID();
        int[] cds = getServerCooldowns(uuid);
        int[] ch = getServerCharges(player);
        int[] delays = getServerCastDelays(uuid);
        List<String> slots = getSlots(player);
        double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getCooldownReduction(player);
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            if (delays[i] > 0) delays[i]--;
            ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(slots.get(i));
            if (entry != null && entry.maxCharges() > 1) {
                int maxC = entry.maxCharges();
                if (ch[i] <= 0) {
                    // Full lockout (4.5s for 3 charges): refill all charges at once when CD reaches 0
                    if (cds[i] > 0) {
                        cds[i]--;
                        if (cds[i] <= 0) {
                            ch[i] = maxC;
                        }
                    } else {
                        ch[i] = maxC;
                    }
                } else if (ch[i] < maxC) {
                    // Partial recharge: 1.5s per missing charge
                    if (cds[i] > 0) {
                        cds[i]--;
                        if (cds[i] <= 0) {
                            ch[i]++;
                            if (ch[i] < maxC) {
                                cds[i] = entry.cooldownTicks(cdr, getSkillLevel(player, entry.id()));
                            }
                        }
                    } else {
                        cds[i] = entry.cooldownTicks(cdr, getSkillLevel(player, entry.id()));
                    }
                } else {
                    cds[i] = 0;
                }
            } else {
                if (cds[i] > 0) cds[i]--;
            }
        }
    }

    public static List<Integer> getServerCooldownList(UUID uuid) {
        int[] cds = getServerCooldowns(uuid);
        List<Integer> out = new ArrayList<>(cds.length);
        for (int v : cds) out.add(v);
        return out;
    }

    public static List<Integer> getServerChargeList(Player player) {
        int[] ch = getServerCharges(player);
        List<Integer> out = new ArrayList<>(ch.length);
        for (int v : ch) out.add(v);
        return out;
    }

    // --- Client mirrors ---
    public static void updateClient(int points, float mana, float maxMana, List<String> unlocked, Map<String, Integer> levels, List<String> slots, List<Integer> cooldowns, List<Integer> maxCooldowns, List<Integer> charges) {
        clientPoints = points;
        clientMana = mana;
        clientMaxMana = Math.max(1.0F, maxMana);
        clientUnlocked.clear();
        clientUnlocked.addAll(unlocked);
        clientLevels.clear();
        for (String id : unlocked) {
            clientLevels.put(id, Math.max(1, levels.getOrDefault(id, 1)));
        }
        for (Map.Entry<String, Integer> e : levels.entrySet()) {
            if (e.getValue() > 0) clientLevels.put(e.getKey(), Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, e.getValue()));
        }
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            clientSlots[i] = i < slots.size() ? slots.get(i) : "";
            ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(clientSlots[i]);
            int maxC = entry != null ? entry.maxCharges() : 1;
            clientCooldowns[i] = i < cooldowns.size() ? cooldowns.get(i) : 0;
            clientMaxCooldowns[i] = i < maxCooldowns.size() ? Math.max(1, maxCooldowns.get(i)) : 1;
            clientCharges[i] = i < charges.size() ? Math.max(0, Math.min(maxC, charges.get(i))) : maxC;
        }
    }

    public static void predictClientCast(int slot, ActiveSkillCatalog.Entry entry) {
        if (slot < 0 || slot >= ActiveSkillCatalog.SLOT_COUNT || entry == null) return;
        clientMana = Math.max(0.0F, clientMana - entry.manaCost());
        double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getClientCooldownReduction();
        int lvl = Math.max(1, getClientSkillLevel(entry.id()));
        if (entry.maxCharges() > 1) {
            clientCharges[slot] = Math.max(0, clientCharges[slot] - 1);
            if (clientCharges[slot] <= 0) {
                clientCooldowns[slot] = entry.fullLockoutTicks(cdr, lvl);
                clientMaxCooldowns[slot] = entry.fullLockoutTicks(cdr, lvl);
                clientCastDelays[slot] = 0;
            } else {
                clientCooldowns[slot] = entry.cooldownTicks(cdr, lvl);
                clientMaxCooldowns[slot] = entry.cooldownTicks(cdr, lvl);
                clientCastDelays[slot] = "aa_blasting_combo".equals(entry.id()) ? 0 : CHARGED_CAST_DELAY_TICKS;
            }
        } else {
            clientCooldowns[slot] = entry.cooldownTicks(cdr, lvl);
            clientMaxCooldowns[slot] = entry.cooldownTicks(cdr, lvl);
        }
    }

    public static void tickClient() {
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            if (clientCastDelays[i] > 0) clientCastDelays[i]--;
            ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(clientSlots[i]);
            if (entry != null && entry.maxCharges() > 1) {
                int maxC = entry.maxCharges();
                if (clientCharges[i] <= 0) {
                    if (clientCooldowns[i] > 0) {
                        clientCooldowns[i]--;
                        if (clientCooldowns[i] <= 0) {
                            clientCharges[i] = maxC;
                        }
                    }
                } else if (clientCharges[i] < maxC) {
                    if (clientCooldowns[i] > 0) {
                        clientCooldowns[i]--;
                        if (clientCooldowns[i] <= 0) {
                            clientCharges[i]++;
                            if (clientCharges[i] < maxC) {
                                clientCooldowns[i] = entry.cooldownTicks();
                            }
                        }
                    }
                }
            } else {
                if (clientCooldowns[i] > 0) clientCooldowns[i]--;
            }
        }
        if (clientMana < clientMaxMana) {
            clientMana = Math.min(clientMaxMana, clientMana + MANA_REGEN_PER_TICK);
        }
    }

    public static int getClientPoints() {
        return clientPoints;
    }

    public static int getClientSpentPoints() {
        int spent = 0;
        for (String id : clientUnlocked) {
            spent += getClientSkillLevel(id);
        }
        return spent;
    }

    public static float getClientMana() {
        return clientMana;
    }

    public static float getClientMaxMana() {
        return clientMaxMana;
    }

    public static boolean isClientUnlocked(String skillId) {
        return getClientSkillLevel(skillId) > 0;
    }

    public static int getClientSkillLevel(String skillId) {
        if (skillId == null || skillId.isEmpty()) return 0;
        Integer lvl = clientLevels.get(skillId);
        if (lvl != null) return Math.max(0, Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, lvl));
        return clientUnlocked.contains(skillId) ? 1 : 0;
    }

    public static int getClientLinePoints(ActiveSkillCatalog.SkillLine line) {
        int total = 0;
        for (ActiveSkillCatalog.Entry e : ActiveSkillCatalog.allOrdered()) {
            if (ActiveSkillCatalog.lineOf(e.id()) == line) {
                total += getClientSkillLevel(e.id());
            }
        }
        return total;
    }

    public static int getClientLinePointsBelowRank(ActiveSkillCatalog.SkillLine line, int targetRank) {
        int total = 0;
        for (ActiveSkillCatalog.Entry e : ActiveSkillCatalog.allOrdered()) {
            if (ActiveSkillCatalog.lineOf(e.id()) == line && ActiveSkillCatalog.rankOf(e.id()) < targetRank) {
                total += getClientSkillLevel(e.id());
            }
        }
        return total;
    }

    public static boolean isClientRankUnlocked(ActiveSkillCatalog.SkillLine line, int rank) {
        if (rank <= 1 || line == ActiveSkillCatalog.SkillLine.SHARED) return true;
        if (!isClientRankUnlocked(line, rank - 1)) return false;
        return getClientLinePointsBelowRank(line, rank) >= ActiveSkillCatalog.RANK_POINT_REQ[Math.min(4, Math.max(1, rank))];
    }

    public static boolean canClientUpgrade(String skillId) {
        ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(skillId);
        if (entry == null) return false;
        int cur = getClientSkillLevel(skillId);
        if (cur >= ActiveSkillCatalog.MAX_SKILL_LEVEL) return false;
        if (clientPoints < 1) return false;
        return isClientRankUnlocked(ActiveSkillCatalog.lineOf(skillId), ActiveSkillCatalog.rankOf(skillId));
    }

    public static String getClientSlotSkill(int slot) {
        return (slot >= 0 && slot < ActiveSkillCatalog.SLOT_COUNT) ? clientSlots[slot] : "";
    }

    public static int getClientSlotCooldown(int slot) {
        return (slot >= 0 && slot < ActiveSkillCatalog.SLOT_COUNT) ? clientCooldowns[slot] : 0;
    }

    public static int getClientSlotMaxCooldown(int slot) {
        return (slot >= 0 && slot < ActiveSkillCatalog.SLOT_COUNT) ? clientMaxCooldowns[slot] : 1;
    }

    public static int getClientSlotCharges(int slot) {
        return (slot >= 0 && slot < ActiveSkillCatalog.SLOT_COUNT) ? clientCharges[slot] : 1;
    }

    public static int getClientSlotCastDelay(int slot) {
        return (slot >= 0 && slot < ActiveSkillCatalog.SLOT_COUNT) ? clientCastDelays[slot] : 0;
    }

    public static int findClientEquippedSlot(String skillId) {
        if (skillId == null || skillId.isEmpty()) return -1;
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            if (skillId.equals(clientSlots[i])) return i;
        }
        return -1;
    }

    public static Set<String> getClientUnlocked() {
        return Collections.unmodifiableSet(clientUnlocked);
    }

    public static List<String> getClientSlotsList() {
        return Arrays.asList(clientSlots.clone());
    }
}
