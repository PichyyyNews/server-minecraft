package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

/**
 * Central damage/heal calculator for all active skills.
 * Computes every hit from the player's real stats (weapon + gear + passive tree),
 * never from hardcoded flat numbers.
 */
public final class ActiveSkillDamage {
    private ActiveSkillDamage() {}

    /** Player's current effective Attack Damage (base + weapon + gear + tree). */
    public static double attackDamage(ServerPlayer player) {
        return Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    /** Player's current effective Spell Power multiplier (1.0 + tree/gear spell power). */
    public static double spellMult(ServerPlayer player) {
        return 1.0D + PlayerSkillTreeData.getSpellPower(player);
    }

    /** Player's current Max Health (base + gear + tree). */
    public static double maxHealth(ServerPlayer player) {
        return Math.max(1.0D, player.getAttributeValue(Attributes.MAX_HEALTH));
    }

    /** Physical / melee skill damage: attackDamage * ratio. */
    public static float melee(ServerPlayer player, double ratio) {
        return (float) (attackDamage(player) * ratio);
    }

    /** Spell / holy / blood magic skill damage: attackDamage * ratio * (1 + spellPower). */
    public static float spell(ServerPlayer player, double ratio) {
        return (float) (attackDamage(player) * ratio * spellMult(player));
    }

    /** Hybrid skill damage blending melee and spell power. */
    public static float hybrid(ServerPlayer player, double meleeRatio, double spellRatio) {
        double ad = attackDamage(player);
        return (float) (ad * meleeRatio + ad * spellRatio * spellMult(player));
    }

    /** Heal amount scaling with max HP and spell power. */
    public static float heal(ServerPlayer player, double maxHpRatio) {
        return (float) Math.max(0.5D, maxHealth(player) * maxHpRatio * spellMult(player));
    }
}
