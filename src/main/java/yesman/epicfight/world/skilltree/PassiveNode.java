package yesman.epicfight.world.skilltree;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PassiveNode {
    public enum Tier {
        SMALL(10),
        MEDIUM(15),
        LARGE(21);

        private final int halfSize;

        Tier(int halfSize) {
            this.halfSize = halfSize;
        }

        public int getHalfSize() {
            return this.halfSize;
        }
    }

    /** Node role from layout v2: stat / hub / notable / bridge / keystone / core. */
    public enum Kind {
        CORE, STAT, HUB, NOTABLE, BRIDGE, KEYSTONE;

        public static Kind parse(String s) {
            if (s == null) return STAT;
            return switch (s.toLowerCase()) {
                case "core" -> CORE;
                case "hub" -> HUB;
                case "notable" -> NOTABLE;
                case "bridge" -> BRIDGE;
                case "keystone" -> KEYSTONE;
                default -> STAT;
            };
        }
    }

    /** ADD = flat sum (armor, crit, cooldown). PERCENT_TOTAL = summed across the whole tree and applied as ONE multiplied-total modifier. */
    public enum Op {
        ADD, PERCENT_TOTAL;

        public static Op parse(String s) {
            return "PERCENT_TOTAL".equalsIgnoreCase(s) ? PERCENT_TOTAL : ADD;
        }
    }

    /** Secondary stat granted by hubs / notables / bridges (cross-branch). */
    public record Extra(SkillTreeStatType stat, Op op, double amount) {}

    private final String id;
    private final String name;
    private final SkillTreeBranch branch;
    private final SkillTreeStatType statType;
    private final double amount;
    private final float x;
    private final float y;
    private final Tier tier;
    @Nullable
    private final ResourceLocation icon;
    private final Kind kind;
    private final int cost;
    private final Op op;
    private final List<Extra> extras;
    @Nullable
    private final String keystoneId;
    private final List<String> neighbors = new ArrayList<>();

    public PassiveNode(String id, String name, SkillTreeBranch branch, SkillTreeStatType statType, double amount, float x, float y, boolean notable) {
        this(id, name, branch, statType, amount, x, y, notable ? Tier.LARGE : Tier.MEDIUM, null);
    }

    public PassiveNode(String id, String name, SkillTreeBranch branch, SkillTreeStatType statType, double amount, float x, float y, Tier tier, @Nullable ResourceLocation icon) {
        this(id, name, branch, statType, amount, x, y, tier, icon, Kind.STAT, 1, Op.ADD, List.of(), null);
    }

    public PassiveNode(String id, String name, SkillTreeBranch branch, SkillTreeStatType statType, double amount, float x, float y, Tier tier, @Nullable ResourceLocation icon,
                       Kind kind, int cost, Op op, List<Extra> extras, @Nullable String keystoneId) {
        this.id = id;
        this.name = name;
        this.branch = branch;
        this.statType = statType;
        this.amount = amount;
        this.x = x;
        this.y = y;
        this.tier = tier != null ? tier : Tier.SMALL;
        this.icon = icon;
        this.kind = kind;
        this.cost = Math.max(0, cost);
        this.op = op;
        this.extras = extras == null ? List.of() : List.copyOf(extras);
        this.keystoneId = keystoneId;
    }

    public void addNeighbor(String neighborId) {
        if (!this.neighbors.contains(neighborId)) {
            this.neighbors.add(neighborId);
        }
    }

    public String getId() {
        return this.id;
    }

    public String getName() {
        return this.name;
    }

    public SkillTreeBranch getBranch() {
        return this.branch;
    }

    public SkillTreeStatType getStatType() {
        return this.statType;
    }

    public double getAmount() {
        return this.amount;
    }

    public float getX() {
        return this.x;
    }

    public float getY() {
        return this.y;
    }

    public Tier getTier() {
        return this.tier;
    }

    public boolean isNotable() {
        return this.tier == Tier.LARGE;
    }

    @Nullable
    public ResourceLocation getIcon() {
        return this.icon;
    }

    public Kind getKind() {
        return this.kind;
    }

    /** Skill-point price of this node (1 for normal nodes, 3 for keystones, 0 for the core). */
    public int getCost() {
        return this.cost;
    }

    public Op getOp() {
        return this.op;
    }

    public List<Extra> getExtras() {
        return this.extras;
    }

    @Nullable
    public String getKeystoneId() {
        return this.keystoneId;
    }

    public boolean isKeystone() {
        return this.kind == Kind.KEYSTONE && this.keystoneId != null;
    }

    public List<String> getNeighbors() {
        return Collections.unmodifiableList(this.neighbors);
    }
}
