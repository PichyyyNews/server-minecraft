package yesman.epicfight.world.skilltree;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Pure, side-agnostic aggregation of an allocated node set (used by server attribute application,
 * server combat events and the client UI). Implements balance report v2:
 * - PERCENT_TOTAL stats are summed over the WHOLE tree and applied as one multiplied-total modifier
 * - Branch affinities (10/25/40/55 pts), mastery (40/55 pts) and the global caps.
 */
public final class SkillTreeTotals {
    public static final double BASE_PLAYER_HEALTH = 20.0D;

    private final Map<SkillTreeBranch, Integer> branchPoints = new EnumMap<>(SkillTreeBranch.class);
    private final Map<SkillTreeBranch, Double> masteryBonus = new EnumMap<>(SkillTreeBranch.class);
    private final Map<SkillTreeStatType, Double> totals = new EnumMap<>(SkillTreeStatType.class);
    private final Set<String> keystones = new HashSet<>();
    private double vitHpFraction = 0.0D;
    private double intSpellFraction = 0.0D;
    private double manaRegenBonus = 0.0D;

    private SkillTreeTotals() {
    }

    public static SkillTreeTotals compute(Set<String> allocated) {
        SkillTreeTotals t = new SkillTreeTotals();
        for (SkillTreeBranch b : SkillTreeBranch.values()) {
            t.branchPoints.put(b, 0);
            t.masteryBonus.put(b, 0.0D);
        }
        for (String id : allocated) {
            PassiveNode node = PassiveSkillTree.getNode(id);
            if (node == null || node.getKind() == PassiveNode.Kind.CORE) continue;
            t.branchPoints.merge(node.getBranch(), node.getCost(), Integer::sum);
        }
        for (SkillTreeBranch b : SkillTreeBranch.values()) {
            int pts = t.branchPoints.get(b);
            double bonus = 0.0D;
            for (PassiveSkillTree.MasteryTier tier : PassiveSkillTree.getMastery()) {
                if (pts >= tier.points()) bonus = tier.bonus();
            }
            t.masteryBonus.put(b, bonus);
        }

        for (String id : allocated) {
            PassiveNode node = PassiveSkillTree.getNode(id);
            if (node == null || node.getKind() == PassiveNode.Kind.CORE) continue;
            double mult = 1.0D + t.masteryBonus.get(node.getBranch());
            t.addStat(node.getBranch(), node.getStatType(), node.getAmount() * mult);
            for (PassiveNode.Extra extra : node.getExtras()) {
                t.addStat(node.getBranch(), extra.stat(), extra.amount() * mult);
            }
            if (node.isKeystone()) {
                t.keystones.add(node.getKeystoneId());
            }
            // Every passive node grants +0.5% (SMALL), +1.2% (MEDIUM), or +2.5% (LARGE/Keystone) Mana Regen
            t.manaRegenBonus += manaRegenForNode(node);
        }

        // Branch affinities (STR -> Crit Dmg, VIT -> Magic Resist, AGI -> Move/Proj, INT -> Healing Done)
        PassiveSkillTree.AffinityDef str = PassiveSkillTree.getAffinity(SkillTreeBranch.STR);
        if (str != null) {
            t.add(str.stat(), str.full() * str.shareFor(t.branchPoints.get(SkillTreeBranch.STR)));
        }
        PassiveSkillTree.AffinityDef vit = PassiveSkillTree.getAffinity(SkillTreeBranch.VIT);
        if (vit != null) {
            double share = vit.shareFor(t.branchPoints.get(SkillTreeBranch.VIT));
            if ("CONVERT".equalsIgnoreCase(vit.type()) && vit.fullRate() > 0.0D) {
                double hpFromTree = BASE_PLAYER_HEALTH * t.vitHpFraction;
                t.add(vit.stat(), vit.fullRate() * hpFromTree * share);
            } else {
                t.add(vit.stat(), vit.full() * share);
            }
        }
        PassiveSkillTree.AffinityDef agi = PassiveSkillTree.getAffinity(SkillTreeBranch.AGI);
        if (agi != null) {
            double share = agi.shareFor(t.branchPoints.get(SkillTreeBranch.AGI));
            t.add(agi.stat(), agi.full() * share);
            if (agi.extraStat() != SkillTreeStatType.NONE) {
                t.add(agi.extraStat(), agi.extraFull() * share);
            }
        }
        PassiveSkillTree.AffinityDef intel = PassiveSkillTree.getAffinity(SkillTreeBranch.INT);
        if (intel != null) {
            double share = intel.shareFor(t.branchPoints.get(SkillTreeBranch.INT));
            if ("CONVERT_FROM_SPELL_POWER".equalsIgnoreCase(intel.type()) && intel.fullRate() > 0.0D) {
                t.add(intel.stat(), intel.fullRate() * t.intSpellFraction * share);
            } else {
                t.add(intel.stat(), intel.full() * share);
            }
        }
        return t;
    }

    private void addStat(SkillTreeBranch branch, SkillTreeStatType stat, double amount) {
        if (stat == SkillTreeStatType.NONE) return;
        this.add(stat, amount);
        if (branch == SkillTreeBranch.VIT && stat == SkillTreeStatType.MAX_HEALTH) {
            this.vitHpFraction += amount;
        }
        if (branch == SkillTreeBranch.INT && stat == SkillTreeStatType.SPELL_POWER) {
            this.intSpellFraction += amount;
        }
    }

    private void add(SkillTreeStatType stat, double amount) {
        if (stat == SkillTreeStatType.NONE) return;
        this.totals.merge(stat, amount, Double::sum);
    }

    public double raw(SkillTreeStatType stat) {
        return this.totals.getOrDefault(stat, 0.0D);
    }

    public int getBranchPoints(SkillTreeBranch branch) {
        return this.branchPoints.getOrDefault(branch, 0);
    }

    public double getMastery(SkillTreeBranch branch) {
        return this.masteryBonus.getOrDefault(branch, 0.0D);
    }

    public boolean hasKeystone(String id) {
        return this.keystones.contains(id);
    }

    public Set<String> keystones() {
        return this.keystones;
    }

    public boolean hasAnyKeystone() {
        return !this.keystones.isEmpty();
    }

    // ---- Final (capped) stat accessors ----

    /** Fractional bonus applied with ADD_MULTIPLIED_TOTAL (0.305 = +30.5%). */
    public double attackDamagePercent() {
        return this.raw(SkillTreeStatType.ATTACK_DAMAGE);
    }

    /** Hybrid flat bonus per STR point (+0.25 ATK/pt) so early nodes feel impactful before gear. */
    public double flatAttackDamage() {
        return this.getBranchPoints(SkillTreeBranch.STR) * 0.25D;
    }

    public double attackSpeedPercent() {
        return this.raw(SkillTreeStatType.ATTACK_SPEED);
    }

    /** Hybrid flat bonus per AGI point (+0.02 ASpd/pt). */
    public double flatAttackSpeed() {
        return this.getBranchPoints(SkillTreeBranch.AGI) * 0.02D;
    }

    public double maxHealthPercent() {
        return this.raw(SkillTreeStatType.MAX_HEALTH);
    }

    /** Hybrid flat bonus per VIT point (+0.5 HP/pt). */
    public double flatMaxHealth() {
        return this.getBranchPoints(SkillTreeBranch.VIT) * 0.50D;
    }

    /** Hybrid flat bonus per INT point (+2 Max Mana/pt). */
    public double flatMaxMana() {
        return this.getBranchPoints(SkillTreeBranch.INT) * 2.0D;
    }

    /** Hybrid flat bonus per INT point (+0.35 Magic Damage/pt) so blue-branch mages scale independently from AD. */
    public double flatMagicDamage() {
        return this.getBranchPoints(SkillTreeBranch.INT) * 0.35D;
    }

    /** Fractional Magic Damage bonus applied with ADD_MULTIPLIED_TOTAL on MAGIC_DAMAGE attribute. */
    public double magicDamagePercent() {
        return this.raw(SkillTreeStatType.MAGIC_DAMAGE);
    }

    /** Mana Regen % bonus from a single node (SMALL: +0.5%, MEDIUM: +1.2%, LARGE: +2.5%). */
    public static double manaRegenForNode(PassiveNode node) {
        if (node == null || node.getKind() == PassiveNode.Kind.CORE) return 0.0D;
        return switch (node.getTier()) {
            case LARGE -> 0.025D;
            case MEDIUM -> 0.012D;
            default -> 0.005D;
        };
    }

    /** Total Mana Regen % bonus from all allocated passive nodes. */
    public double manaRegenPercent() {
        return this.manaRegenBonus;
    }

    public double movementSpeedPercent() {
        return this.raw(SkillTreeStatType.MOVEMENT_SPEED);
    }

    public double projectileDamageTakenModifier() {
        return Math.max(-0.9D, this.raw(SkillTreeStatType.PROJECTILE_DAMAGE_TAKEN));
    }

    public double armorBonus() {
        return this.raw(SkillTreeStatType.ARMOR);
    }

    public double spellPower() {
        return this.raw(SkillTreeStatType.SPELL_POWER);
    }

    public double critRate() {
        return Math.min(PassiveSkillTree.getCapCritRate(), this.raw(SkillTreeStatType.CRIT_RATE));
    }

    public double critDamageBonus() {
        return this.raw(SkillTreeStatType.CRIT_DAMAGE);
    }

    public double critMultiplier() {
        return Math.min(PassiveSkillTree.getCapCritMultiplier(), 1.5D + this.critDamageBonus());
    }

    public double cooldownReduction() {
        return Math.min(PassiveSkillTree.getCapCooldown(), this.raw(SkillTreeStatType.MANA_COOLDOWN));
    }

    public double magicResistance() {
        return Math.max(0.0D, this.raw(SkillTreeStatType.MAGIC_RESISTANCE));
    }

    public double knockbackResistance() {
        return Math.max(0.0D, this.raw(SkillTreeStatType.KNOCKBACK_RESISTANCE));
    }

    public double healingReceived() {
        return Math.max(0.0D, this.raw(SkillTreeStatType.HEALING_RECEIVED));
    }

    public double healingDone() {
        return Math.max(0.0D, this.raw(SkillTreeStatType.HEALING_DONE));
    }
}
