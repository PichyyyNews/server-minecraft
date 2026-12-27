package yesman.epicfight.world.skilltree;

public enum SkillTreeStatType {
    NONE("", false),
    ATTACK_DAMAGE("Attack Damage", true),
    MAGIC_DAMAGE("Magic Damage", true),
    CRIT_DAMAGE("Crit Damage", true),
    MAX_HEALTH("Max Health", true),
    ARMOR("Armor", false),
    CRIT_RATE("Crit Rate", true),
    ATTACK_SPEED("Attack Speed", true),
    SPELL_POWER("Spell Power", true),
    MANA_COOLDOWN("Cooldown Reduction", true),
    MOVEMENT_SPEED("Move Speed", true),
    PROJECTILE_DAMAGE_TAKEN("Projectile Damage Taken", true),
    MAGIC_RESISTANCE("Magic Resist", true),
    KNOCKBACK_RESISTANCE("Knockback Resist", true),
    HEALING_RECEIVED("Healing Received", true),
    HEALING_DONE("Healing Done", true);

    private final String displayName;
    private final boolean percentage;

    SkillTreeStatType(String displayName, boolean percentage) {
        this.displayName = displayName;
        this.percentage = percentage;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public boolean isPercentage() {
        return this.percentage;
    }

    /** Formats a node amount using this stat's unit (percent stats are stored as fractions, e.g. 0.005 = 0.5%). */
    public String format(double amount) {
        String sign = amount < 0.0D ? "-" : "+";
        double abs = Math.abs(amount);
        if (this.percentage) {
            double pct = abs * 100.0D;
            return sign + (Math.abs(pct - Math.rint(pct)) < 1.0E-6 ? String.valueOf(Math.round(pct)) : trim(pct)) + "%";
        }
        return sign + (Math.abs(abs - Math.rint(abs)) < 1.0E-6 ? String.valueOf(Math.round(abs)) : trim(abs));
    }

    private static String trim(double v) {
        String s = String.format("%.2f", v);
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s;
    }
}
