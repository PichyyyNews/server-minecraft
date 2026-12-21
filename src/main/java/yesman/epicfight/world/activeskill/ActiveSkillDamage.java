package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

/**
 * Central damage/heal calculator for all active skills.
 * Strictly separates Physical (Attack Damage) from Magic (Magic Damage * (1 + Spell Power%)),
 * so swords scale Warrior/Martial Artist and Staves/Grimoires/INT scale Mage/Cleric/Vampire spells.
 */
public final class ActiveSkillDamage {
    private ActiveSkillDamage() {}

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

    /** Physical / melee skill damage: attackDamage * ratio. */
    public static float melee(ServerPlayer player, double ratio) {
        return (float) (attackDamage(player) * ratio);
    }

    /** Pure Magic / Holy / Blood spell damage: magicDamage * (1 + spellPower) * ratio. */
    public static float spell(ServerPlayer player, double ratio) {
        return (float) (magicDamage(player) * ratio);
    }

    /** Hybrid skill damage blending Physical AD and Magic Damage. */
    public static float hybrid(ServerPlayer player, double meleeRatio, double spellRatio) {
        return (float) (attackDamage(player) * meleeRatio + magicDamage(player) * spellRatio);
    }

    /** Heal amount blending Max HP (scaled by Spell Power) + Magic Damage so Staff/INT meaningfully boosts Cleric healing. */
    public static float heal(ServerPlayer player, double maxHpRatio) {
        return (float) Math.max(0.5D, maxHealth(player) * maxHpRatio * spellMult(player) + magicDamage(player) * 0.40D);
    }
}
