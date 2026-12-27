package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central damage/heal calculator for all active skills.
 * Strictly separates Physical (Attack Damage) from Magic (Magic Damage * (1 + Spell Power%)),
 * and multiplies by the caster's active skill level bonus (+10% per level above Lv.1, up to 140% at Lv.5).
 */
public final class ActiveSkillDamage {
    private static final Map<UUID, Double> LAST_CAST_MULT = new ConcurrentHashMap<>();

    private ActiveSkillDamage() {}

    /** Records the level multiplier for the skill currently being cast (applies cleanly to delayed ticks & projectiles). */
    public static void setActiveSkillLevel(ServerPlayer player, int level) {
        if (player == null) return;
        int clamped = Math.max(1, Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, level));
        LAST_CAST_MULT.put(player.getUUID(), 1.0D + 0.10D * (clamped - 1));
    }

    public static void clearPlayer(UUID uuid) {
        LAST_CAST_MULT.remove(uuid);
    }

    public static double skillLevelMult(ServerPlayer player) {
        return player == null ? 1.0D : LAST_CAST_MULT.getOrDefault(player.getUUID(), 1.0D);
    }

    /** Player's current effective Physical Attack Damage (base + weapon + gear + STR tree). */
    public static double attackDamage(ServerPlayer player) {
        return Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    /** Player's current effective Spell Power multiplier (1.0 + tree/gear spell power). */
    public static double spellMult(ServerPlayer player) {
        return 1.0D + PlayerSkillTreeData.getSpellPower(player);
    }

    /** Player's current effective Magic Damage (base 5.0 + Staff/Grimoire + INT flat) * (1 + Spell Power%). */
    public static double magicDamage(ServerPlayer player) {
        return PlayerSkillTreeData.getMagicDamage(player) * spellMult(player);
    }

    /** Player's current Max Health (base + gear + tree). */
    public static double maxHealth(ServerPlayer player) {
        return Math.max(1.0D, player.getAttributeValue(Attributes.MAX_HEALTH));
    }

    /** Physical / melee skill damage: attackDamage * ratio * skillLevelMult. */
    public static float melee(ServerPlayer player, double ratio) {
        return (float) (attackDamage(player) * ratio * skillLevelMult(player));
    }

    /** Pure Magic / Holy / Blood spell damage: magicDamage * (1 + spellPower) * ratio * skillLevelMult. */
    public static float spell(ServerPlayer player, double ratio) {
        return (float) (magicDamage(player) * ratio * skillLevelMult(player));
    }

    /** Hybrid skill damage blending Physical AD and Magic Damage * skillLevelMult. */
    public static float hybrid(ServerPlayer player, double meleeRatio, double spellRatio) {
        return (float) ((attackDamage(player) * meleeRatio + magicDamage(player) * spellRatio) * skillLevelMult(player));
    }

    /** Heal amount blending Max HP (scaled by Spell Power) + Magic Damage * skillLevelMult. */
    public static float heal(ServerPlayer player, double maxHpRatio) {
        return (float) Math.max(0.5D, (maxHealth(player) * maxHpRatio * spellMult(player) + magicDamage(player) * 0.40D) * skillLevelMult(player));
    }
}
