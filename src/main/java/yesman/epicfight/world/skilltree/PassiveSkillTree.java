package yesman.epicfight.world.skilltree;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.main.EpicFightMod;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PassiveSkillTree {
    public static final String START_NODE_ID = "core_start";
    private static final Map<String, PassiveNode> NODES = new LinkedHashMap<>();
    private static final Map<String, Integer> MIN_HOPS = new LinkedHashMap<>();
    private static final Map<String, KeystoneDef> KEYSTONES = new LinkedHashMap<>();
    private static final Map<SkillTreeBranch, AffinityDef> AFFINITY = new EnumMap<>(SkillTreeBranch.class);
    private static final List<MasteryTier> MASTERY = new ArrayList<>();

    private static double capCritRate = 0.6D;
    private static double capCooldown = 0.4D;
    private static double capArmorTotal = 20.0D;
    private static double capCritMultiplier = 2.5D;
    private static double globalProcInterval = 0.5D;

    /** points threshold -> cumulative share of the full bonus (0.15 / 0.4 / 0.7 / 1.0). */
    public record Threshold(int points, double share) {}

    public record MasteryTier(int points, double bonus) {}

    public record AffinityDef(SkillTreeBranch branch, SkillTreeStatType stat, String type, double full, double fullRate,
                              SkillTreeStatType extraStat, double extraFull, List<Threshold> thresholds) {
        public double shareFor(int branchPoints) {
            double share = 0.0D;
            for (Threshold t : this.thresholds) {
                if (branchPoints >= t.points()) share = t.share();
            }
            return share;
        }
    }

    public record KeystoneDef(String id, String name, String kind, String trigger, double icd, double cooldown,
                              Map<String, Double> params, String nodeId, SkillTreeBranch branch) {
        public double p(String key, double def) {
            Double v = this.params.get(key);
            return v == null ? def : v;
        }

        public boolean flag(String key) {
            return this.p(key, 0.0D) > 0.5D;
        }

        /** English description generated from the params so tooltip text always matches the real numbers. */
        public String description() {
            return switch (this.id) {
                case "bloodlust" -> String.format("Each hit grants +%s damage (max %d stacks) for %ss. Resets when you take damage.", pct(p("per_stack", 0)), (int) p("max_stacks", 5), num(p("duration", 4)));
                case "rending_strikes" -> String.format("Every %drd hit inflicts bleeding: %s of your base damage per second for %ss (does not stack).", (int) p("n", 3), pct(p("dot_ratio_per_sec", 0.1)), num(p("duration", 4)));
                case "battle_rhythm" -> String.format("Hitting an enemy reduces all skill cooldowns by %ss. (ICD %ss)", num(p("cooldown_reduce", 0.25)), num(this.icd));
                case "execution" -> String.format("Enemies below %s HP take +%s damage. Killing one restores %s max HP.", pct(p("hp_below", 0.3)), pct(p("damage_bonus", 0.12)), pct(p("heal_on_kill", 0.03)));
                case "flurry" -> String.format("After %d consecutive hits within %ss, your next hit deals +%s damage.", (int) p("hits", 4), num(p("window", 2)), pct(p("bonus", 0.3)));
                case "crit_chain" -> String.format("Critical hits grant +%s attack speed for %ss (refreshes, does not stack).", pct(p("attack_speed", 0.08)), num(p("duration", 3)));
                case "momentum" -> String.format("After a successful dodge or %ss of sprinting, your next hit deals +%s damage and +%s crit rate. (ICD %ss)", num(p("sprint_time", 2)), pct(p("damage", 0.15)), pct(p("crit_rate", 0.1)), num(this.icd));
                case "phantom_step" -> String.format("A successful dodge reduces damage taken by %s for %ss. (CD %ss)", pct(p("damage_reduction", 0.15)), num(p("duration", 3)), num(this.cooldown));
                case "regen_shield" -> String.format("After %ss without taking damage, gain an absorption shield of %s max HP. (CD %ss)", num(p("idle", 5)), pct(p("absorb_ratio", 0.1)), num(this.cooldown));
                case "last_stand" -> String.format("Below %s HP, reduce damage taken by %s for %ss. (CD %ss)", pct(p("hp_below", 0.3)), pct(p("damage_reduction", 0.2)), num(p("duration", 5)), num(this.cooldown));
                case "warding_pulse" -> String.format("Taking damage reduces all skill cooldowns by %ss. (ICD %ss)", num(p("cooldown_reduce", 0.5)), num(this.icd));
                case "thorn_guard" -> String.format("Blocking an attack reflects %s of the blocked damage. (ICD %ss)", pct(p("reflect_ratio", 0.3)), num(this.icd));
                case "arcane_echo" -> String.format("Casting a skill empowers your next skill within %ss by +%s.", num(p("window", 5)), pct(p("next_skill_bonus", 0.15)));
                case "charged_cast" -> String.format("Skills that were ready for over %ss deal +%s damage.", num(p("ready_time", 10)), pct(p("bonus", 0.25)));
                case "spellblade" -> String.format("Melee hits grant Arcane Charge (max %d, %ss). Your next skill consumes all charges for +%s damage each.", (int) p("max_charges", 3), num(p("duration", 5)), pct(p("per_charge", 0.06)));
                case "mana_barrier" -> String.format("Casting a skill grants an absorption shield of %s max HP for %ss. (ICD %ss)", pct(p("absorb_ratio", 0.05)), num(p("duration", 4)), num(this.icd));
                default -> this.name;
            };
        }

        private static String pct(double v) {
            double p = v * 100.0D;
            return (Math.abs(p - Math.rint(p)) < 1.0E-6 ? String.valueOf(Math.round(p)) : String.format("%.1f", p)) + "%";
        }

        private static String num(double v) {
            return Math.abs(v - Math.rint(v)) < 1.0E-6 ? String.valueOf(Math.round(v)) : String.valueOf(v);
        }
    }

    static {
        loadFromJson();
    }

    private PassiveSkillTree() {
    }

    private static void loadFromJson() {
        try (InputStream is = PassiveSkillTree.class.getResourceAsStream("/assets/epicfight/skilltree/layout.json")) {
            if (is == null) {
                EpicFightMod.LOGGER.error("Missing skilltree layout.json resource!");
                addNode(new PassiveNode(START_NODE_ID, "Origin Core", SkillTreeBranch.CORE, SkillTreeStatType.NONE, 0.0, 0.0F, 0.0F, PassiveNode.Tier.LARGE, null));
                return;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
            loadMeta(root);
            JsonArray nodesArr = root.getAsJsonArray("nodes");
            for (JsonElement el : nodesArr) {
                JsonObject obj = el.getAsJsonObject();
                String id = obj.get("id").getAsString();
                String name = obj.get("name").getAsString();
                SkillTreeBranch branch = parseBranch(obj.get("branch").getAsString());
                SkillTreeStatType stat = parseStat(obj.get("stat").getAsString());
                double amt = obj.get("amt").getAsDouble();
                float x = obj.get("x").getAsFloat();
                float y = obj.get("y").getAsFloat();
                PassiveNode.Tier tier = switch (obj.get("tier").getAsInt()) {
                    case 2 -> PassiveNode.Tier.LARGE;
                    case 1 -> PassiveNode.Tier.MEDIUM;
                    default -> PassiveNode.Tier.SMALL;
                };
                ResourceLocation icon = obj.has("icon") && !obj.get("icon").isJsonNull()
                        ? EpicFightMod.identifier(obj.get("icon").getAsString())
                        : null;
                PassiveNode.Kind kind = obj.has("kind") ? PassiveNode.Kind.parse(obj.get("kind").getAsString()) : PassiveNode.Kind.STAT;
                int cost = obj.has("cost") ? obj.get("cost").getAsInt() : 1;
                PassiveNode.Op op = obj.has("op") && !obj.get("op").isJsonNull() ? PassiveNode.Op.parse(obj.get("op").getAsString()) : PassiveNode.Op.ADD;
                List<PassiveNode.Extra> extras = new ArrayList<>();
                if (obj.has("extra") && obj.get("extra").isJsonArray()) {
                    for (JsonElement ee : obj.getAsJsonArray("extra")) {
                        JsonObject eo = ee.getAsJsonObject();
                        extras.add(new PassiveNode.Extra(parseStat(eo.get("stat").getAsString()),
                                PassiveNode.Op.parse(eo.has("op") ? eo.get("op").getAsString() : "ADD"),
                                eo.get("amt").getAsDouble()));
                    }
                }
                String keystone = obj.has("keystone") && !obj.get("keystone").isJsonNull() ? obj.get("keystone").getAsString() : null;
                addNode(new PassiveNode(id, name, branch, stat, amt, x, y, tier, icon, kind, cost, op, extras, keystone));
            }

            JsonArray edgesArr = root.getAsJsonArray("edges");
            for (JsonElement el : edgesArr) {
                JsonObject obj = el.getAsJsonObject();
                connect(obj.get("a").getAsString(), obj.get("b").getAsString());
            }

            loadAffinity(root);
            loadKeystones(root);
            computeMinHops();
        } catch (Exception e) {
            EpicFightMod.LOGGER.error("Failed to load PassiveSkillTree layout.json", e);
        }
    }

    private static void loadMeta(JsonObject root) {
        if (!root.has("meta") || !root.get("meta").isJsonObject()) return;
        JsonObject meta = root.getAsJsonObject("meta");
        if (meta.has("mastery") && meta.get("mastery").isJsonArray()) {
            for (JsonElement el : meta.getAsJsonArray("mastery")) {
                JsonObject o = el.getAsJsonObject();
                MASTERY.add(new MasteryTier(o.get("points").getAsInt(), o.get("bonus").getAsDouble()));
            }
        }
        if (meta.has("cap") && meta.get("cap").isJsonObject()) {
            JsonObject cap = meta.getAsJsonObject("cap");
            capCritRate = cap.has("CRIT_RATE_TOTAL") ? cap.get("CRIT_RATE_TOTAL").getAsDouble() : capCritRate;
            capCooldown = cap.has("MANA_COOLDOWN_TOTAL") ? cap.get("MANA_COOLDOWN_TOTAL").getAsDouble() : capCooldown;
            capArmorTotal = cap.has("ARMOR_TOTAL") ? cap.get("ARMOR_TOTAL").getAsDouble() : capArmorTotal;
            capCritMultiplier = cap.has("CRIT_DAMAGE_MULT_TOTAL") ? cap.get("CRIT_DAMAGE_MULT_TOTAL").getAsDouble() : capCritMultiplier;
        }
    }

    private static void loadAffinity(JsonObject root) {
        if (!root.has("affinity") || !root.get("affinity").isJsonObject()) return;
        JsonObject aff = root.getAsJsonObject("affinity");
        for (Map.Entry<String, JsonElement> e : aff.entrySet()) {
            SkillTreeBranch branch = parseBranch(e.getKey());
            JsonObject o = e.getValue().getAsJsonObject();
            List<Threshold> thresholds = new ArrayList<>();
            if (o.has("thresholds")) {
                for (JsonElement te : o.getAsJsonArray("thresholds")) {
                    JsonObject to = te.getAsJsonObject();
                    thresholds.add(new Threshold(to.get("points").getAsInt(), to.get("share").getAsDouble()));
                }
            }
            SkillTreeStatType extraStat = SkillTreeStatType.NONE;
            double extraFull = 0.0D;
            if (o.has("extra") && o.get("extra").isJsonObject()) {
                JsonObject eo = o.getAsJsonObject("extra");
                extraStat = parseStat(eo.get("stat").getAsString());
                extraFull = eo.get("full").getAsDouble();
            }
            AFFINITY.put(branch, new AffinityDef(
                    branch,
                    parseStat(o.get("stat").getAsString()),
                    o.has("type") ? o.get("type").getAsString() : "PERCENT_TOTAL",
                    o.has("full") ? o.get("full").getAsDouble() : 0.0D,
                    o.has("full_rate") ? o.get("full_rate").getAsDouble() : 0.0D,
                    extraStat,
                    extraFull,
                    thresholds
            ));
        }
    }

    private static void loadKeystones(JsonObject root) {
        if (!root.has("keystones") || !root.get("keystones").isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("keystones").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            Map<String, Double> params = new LinkedHashMap<>();
            if (o.has("params") && o.get("params").isJsonObject()) {
                for (Map.Entry<String, JsonElement> pe : o.getAsJsonObject("params").entrySet()) {
                    JsonElement v = pe.getValue();
                    if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean()) {
                        params.put(pe.getKey(), v.getAsBoolean() ? 1.0D : 0.0D);
                    } else if (v.isJsonPrimitive()) {
                        params.put(pe.getKey(), v.getAsDouble());
                    }
                }
            }
            KEYSTONES.put(e.getKey(), new KeystoneDef(
                    e.getKey(),
                    o.get("name").getAsString(),
                    o.has("kind") ? o.get("kind").getAsString() : "offense",
                    o.has("trigger") ? o.get("trigger").getAsString() : "",
                    o.has("icd") ? o.get("icd").getAsDouble() : 0.0D,
                    o.has("cooldown") ? o.get("cooldown").getAsDouble() : 0.0D,
                    params,
                    o.has("node") ? o.get("node").getAsString() : "",
                    parseBranch(o.has("branch") ? o.get("branch").getAsString() : "CORE")
            ));
        }
    }

    private static SkillTreeBranch parseBranch(String s) {
        try {
            return SkillTreeBranch.valueOf(s);
        } catch (IllegalArgumentException e) {
            return SkillTreeBranch.CORE;
        }
    }

    private static SkillTreeStatType parseStat(String s) {
        try {
            return SkillTreeStatType.valueOf(s);
        } catch (IllegalArgumentException e) {
            return SkillTreeStatType.NONE;
        }
    }

    private static void addNode(PassiveNode node) {
        NODES.put(node.getId(), node);
    }

    private static void connect(String idA, String idB) {
        PassiveNode a = NODES.get(idA);
        PassiveNode b = NODES.get(idB);
        if (a != null && b != null) {
            a.addNeighbor(idB);
            b.addNeighbor(idA);
        }
    }

    private static void computeMinHops() {
        MIN_HOPS.clear();
        if (!NODES.containsKey(START_NODE_ID)) return;
        java.util.ArrayDeque<String> q = new java.util.ArrayDeque<>();
        MIN_HOPS.put(START_NODE_ID, 0);
        q.add(START_NODE_ID);
        while (!q.isEmpty()) {
            String cur = q.poll();
            int d = MIN_HOPS.get(cur);
            PassiveNode n = NODES.get(cur);
            if (n == null) continue;
            for (String nb : n.getNeighbors()) {
                if (!MIN_HOPS.containsKey(nb)) {
                    MIN_HOPS.put(nb, d + 1);
                    q.add(nb);
                }
            }
        }
    }

    public static int getMinHops(String nodeId) {
        return MIN_HOPS.getOrDefault(nodeId, 999);
    }

    public static PassiveNode getNode(String id) {
        return NODES.get(id);
    }

    public static Collection<PassiveNode> getAllNodes() {
        return Collections.unmodifiableCollection(NODES.values());
    }

    public static KeystoneDef getKeystone(String id) {
        return id == null ? null : KEYSTONES.get(id);
    }

    public static Collection<KeystoneDef> getAllKeystones() {
        return Collections.unmodifiableCollection(KEYSTONES.values());
    }

    public static AffinityDef getAffinity(SkillTreeBranch branch) {
        return AFFINITY.get(branch);
    }

    public static List<MasteryTier> getMastery() {
        return Collections.unmodifiableList(MASTERY);
    }

    public static double getCapCritRate() {
        return capCritRate;
    }

    public static double getCapCooldown() {
        return capCooldown;
    }

    public static double getCapArmorTotal() {
        return capArmorTotal;
    }

    public static double getCapCritMultiplier() {
        return capCritMultiplier;
    }

    public static double getGlobalProcInterval() {
        return globalProcInterval;
    }
}
