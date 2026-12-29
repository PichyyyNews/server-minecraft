package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;
import yesman.epicfight.world.skilltree.SkillTreeBranch;
import yesman.epicfight.world.skilltree.SkillTreeEvents;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central Open PvPvE damage/heal calculator for all 55 active skills:
 * - Physical Power (P) = AttackDamage * AttackSpeed / 1.6 (normalizes slow 2H vs fast 1H weapons)
 * - Ranged Power (R)   = AttackDamage * 1.15 + AGI_points * 0.25 (for Archer skills, unaffected by slow bow melee ASpd)
 * - Magic Power (M)    = MagicDamage * (1 + SpellPower)
 * - Skill Level mult   = +5% per level above Lv.1 (100% / 105% / 110% / 115% / 120%)
 * - Heals scale off TARGET's Max HP (so Tanks never out-heal Clerics).
 * - Marks active skill ticks so Skill Crit is cleanly capped at 1.35x in SkillTreeEvents.
 */
public final class ActiveSkillDamage {
    private static final Map<UUID, Double> LAST_CAST_MULT = new ConcurrentHashMap<>();

    private ActiveSkillDamage() {}

    /** Records the level multiplier for the skill currently being cast (+5%/lvl, up to 120% at Lv.5). */
    public static void setActiveSkillLevel(ServerPlayer player, int level) {
        if (player == null) return;
        int clamped = Math.max(1, Math.min(ActiveSkillCatalog.MAX_SKILL_LEVEL, level));
        LAST_CAST_MULT.put(player.getUUID(), 1.0D + 0.05D * (clamped - 1));
    }

    public static void clearPlayer(UUID uuid) {
        LAST_CAST_MULT.remove(uuid);
    }

    public static double skillLevelMult(ServerPlayer player) {
        return player == null ? 1.0D : LAST_CAST_MULT.getOrDefault(player.getUUID(), 1.0D);
    }

    /** Player's current raw Attack Damage (base + weapon + gear + STR tree). Rolls PoE Min-Max range per hit! */
    public static double attackDamage(ServerPlayer player) {
        double base = Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
        double delta = yesman.epicfight.world.gear.MmoGearData.rollWeaponAtkDelta(player.getMainHandItem(), player.getRandom());
        return Math.max(1.0D, base + delta);
    }

    /** Player's current Attack Speed. */
    public static double attackSpeed(ServerPlayer player) {
        return Math.max(0.4D, player.getAttributeValue(Attributes.ATTACK_SPEED));
    }

    /** Normalized Physical Skill Power: P = ATK * ASpd / 1.6 so slow 2H weapons don't unfairly dominate skill ratios. */
    public static double physicalPower(ServerPlayer player) {
        return Math.max(1.0D, attackDamage(player) * attackSpeed(player) / 1.6D);
    }

    /** Client-friendly static helper for Status/Tooltip display. */
    public static double computePhysicalPower(double atk, double aspd) {
        return Math.max(1.0D, Math.max(1.0D, atk) * Math.max(0.4D, aspd) / 1.6D);
    }

    /** Dedicated Ranged Skill Power for Archer: R = ATK * 1.15 + AGI_pts * 0.25 (~85-90% of Physical P at Lv.1). */
    public static double rangedPower(ServerPlayer player) {
        int agiPts = PlayerSkillTreeData.getTotals(player).getBranchPoints(SkillTreeBranch.AGI);
        return Math.max(1.0D, attackDamage(player) * 1.15D + agiPts * 0.25D);
    }

    /** Client-friendly static helper for Status/Tooltip display. */
    public static double computeRangedPower(double atk, int agiPts) {
        return Math.max(1.0D, Math.max(1.0D, atk) * 1.15D + Math.max(0, agiPts) * 0.25D);
    }

    /** Player's current effective Spell Power multiplier (1.0 + tree/gear spell power). */
    public static double spellMult(ServerPlayer player) {
        return 1.0D + PlayerSkillTreeData.getSpellPower(player);
    }

    /** Player's current effective Magic Power: MagicDamage * (1 + SpellPower%). Rolls PoE Min-Max range per hit! */
    public static double magicDamage(ServerPlayer player) {
        double base = PlayerSkillTreeData.getMagicDamage(player);
        double delta = yesman.epicfight.world.gear.MmoGearData.rollWeaponMagDelta(player.getMainHandItem(), player.getRandom());
        return Math.max(1.0D, base + delta) * spellMult(player);
    }

    /** Player's current Max Health (base + gear + tree + level). */
    public static double maxHealth(ServerPlayer player) {
        return Math.max(1.0D, player.getAttributeValue(Attributes.MAX_HEALTH));
    }

    /** Physical / melee skill damage: P * ratio * skillLevelMult. */
    public static float melee(ServerPlayer player, double ratio) {
        SkillTreeEvents.markActiveSkillHitTick(player);
        return (float) (physicalPower(player) * ratio * skillLevelMult(player));
    }

    /** Ranged / Archer skill damage: R * ratio * skillLevelMult. */
    public static float ranged(ServerPlayer player, double ratio) {
        SkillTreeEvents.markActiveSkillHitTick(player);
        return (float) (rangedPower(player) * ratio * skillLevelMult(player));
    }

    /** Pure Magic / Holy / Blood spell damage: M * ratio * skillLevelMult. */
    public static float spell(ServerPlayer player, double ratio) {
        SkillTreeEvents.markActiveSkillHitTick(player);
        return (float) (magicDamage(player) * ratio * skillLevelMult(player));
    }

    /** Hybrid skill damage blending Physical Power P and Magic Power M * skillLevelMult. */
    public static float hybrid(ServerPlayer player, double meleeRatio, double spellRatio) {
        SkillTreeEvents.markActiveSkillHitTick(player);
        return (float) ((physicalPower(player) * meleeRatio + magicDamage(player) * spellRatio) * skillLevelMult(player));
    }

    /** Heal amount scaling off TARGET's Max HP (plus caster Spell Power, Magic Power, and INT Healing Done affinity). */
    public static float heal(ServerPlayer caster, LivingEntity target, double maxHpRatio) {
        double targetMaxHp = target != null ? Math.max(1.0D, target.getMaxHealth()) : maxHealth(caster);
        double healingDoneMult = 1.0D + PlayerSkillTreeData.getTotals(caster).healingDone();
        double raw = (targetMaxHp * maxHpRatio * spellMult(caster) + magicDamage(caster) * 0.25D)
                * skillLevelMult(caster) * healingDoneMult;
        return (float) Math.max(0.5D, raw);
    }

    /** Convenience overload when healing self or precomputing baseline heal for caster. */
    public static float heal(ServerPlayer caster, double maxHpRatio) {
        return heal(caster, caster, maxHpRatio);
    }
}
