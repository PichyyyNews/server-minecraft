package yesman.epicfight.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compact active skill tooltips showing only the live damage / heal / DoT numbers
 * scaled by the player's current weapon, gear, and passive tree.
 */
public final class ActiveSkillTooltip {
    private static final int COL_PHYS = 0xFFFF926B;
    private static final int COL_MAG = 0xFF5CC8FF;
    private static final int COL_HYBRID = 0xFFFFC078;
    private static final int COL_HEAL = 0xFF4ADE80;
    private static final int COL_BURN = 0xFFFF7B3D;
    private static final int COL_HP_COST = 0xFFFF6B6B;
    private static final int COL_MANA = 0xFF60B8FF;
    private static final int COL_GOLD = 0xFFFFD43B;
    private static final int COL_MUTED = 0xFF9EA6B2;
    private static final int COL_UTIL = 0xFFA5B4FC;

    private enum Kind { PHYSICAL, MAGIC, HYBRID, HEAL, UTILITY }

    private record Spec(
            Kind kind,
            double atkRatio,
            double magRatio,
            int hits,
            double extraMagRatio,
            double extraAtkRatio,
            double dotMagPerSec,
            float dotSeconds,
            double healMaxHpRatio,
            float hpCostPct,
            float lifestealPct
    ) {}

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    static {
        // ---- AWAKENED MAGE ----
        SPECS.put("am_mana_barrier", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("am_fireball", new Spec(Kind.MAGIC, 0, 1.15, 1, 0, 0, 0.22, 4.0F, 0, 0, 0));
        SPECS.put("am_glacial_spikes", new Spec(Kind.MAGIC, 0, 0.85, 5, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("am_thunder_strike", new Spec(Kind.MAGIC, 0, 1.65, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("am_teleport_strike", new Spec(Kind.MAGIC, 0, 1.50, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("am_cryo_prison", new Spec(Kind.MAGIC, 0, 1.40, 1, 0.75, 0, 0, 0, 0, 0, 0));
        SPECS.put("am_hailpiercer", new Spec(Kind.MAGIC, 0, 1.75, 3, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("am_blazing_barrage", new Spec(Kind.MAGIC, 0, 0.90, 6, 1.95, 0, 0.22, 4.0F, 0, 0, 0));
        SPECS.put("am_meteor_of_doom", new Spec(Kind.MAGIC, 0, 2.85, 1, 0, 0, 0.32, 5.0F, 0, 0, 0));
        SPECS.put("am_thunder_storm", new Spec(Kind.MAGIC, 0, 1.05, 18, 5.55, 0, 0, 0, 0, 0, 0));

        // ---- AWAKENED CLERIC ----
        SPECS.put("ac_sacred_combo", new Spec(Kind.HYBRID, 3.25, 1.40, 1, 0, 0, 0, 0, 0.15, 0, 0));
        SPECS.put("ac_divine_revelation", new Spec(Kind.MAGIC, 0, 0.90, 1, 0, 0, 0, 0, 0.10, 0, 0));
        SPECS.put("ac_orbs_of_benediction", new Spec(Kind.HEAL, 0, 0, 5, 0, 0, 0, 0, 0.18, 0, 0));
        SPECS.put("ac_cruciform_judgement", new Spec(Kind.MAGIC, 0, 1.85, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ac_bell_of_absolution", new Spec(Kind.MAGIC, 0, 0.45, 3, 0.60, 0, 0, 0, 0.10, 0, 0));
        SPECS.put("ac_sanctuary_beam", new Spec(Kind.HEAL, 0, 0, 1, 0, 0, 0, 0, 0.22, 0, 0));
        SPECS.put("ac_divine_cathedral", new Spec(Kind.HEAL, 0, 0, 14, 0, 0, 0, 0, 0.14, 0, 0));

        // ---- BLOODMOON VAMPIRE ----
        SPECS.put("bv_bloodbending", new Spec(Kind.MAGIC, 0, 0.35, 1, 0, 0, 0, 0, 0, 0.05F, 0.45F));
        SPECS.put("bv_blades", new Spec(Kind.HYBRID, 0.90, 0.42, 2, 0, 0, 0, 0, 0, 0.08F, 0.35F));
        SPECS.put("bv_needles", new Spec(Kind.MAGIC, 0, 0.65, 1, 0, 0, 0, 0, 0, 0.08F, 0.30F));
        SPECS.put("bv_grimoire", new Spec(Kind.MAGIC, 0, 3.95, 1, 0, 0, 0, 0, 0, 0.12F, 0.35F));
        SPECS.put("bv_scythe", new Spec(Kind.HYBRID, 1.25, 0.65, 1, 0, 0, 0, 0, 0, 0.12F, 0.40F));
        SPECS.put("bv_bloodmoon_combo", new Spec(Kind.HYBRID, 3.05, 1.47, 1, 0, 0, 0, 0, 0, 0.15F, 0.40F));
        SPECS.put("bv_vampiric_surge", new Spec(Kind.MAGIC, 0, 2.25, 1, 0, 0, 0, 0, 0, 0.18F, 0.50F));

        // ---- AWAKENED WARRIOR ----
        SPECS.put("aw_bulwark_instinct", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("aw_berserkers_leap", new Spec(Kind.PHYSICAL, 0.76, 0, 1, 0, 2.80, 0, 0, 0, 0, 0));
        SPECS.put("aw_bloodbound_barrier", new Spec(Kind.PHYSICAL, 0.72, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("aw_vicious_strike", new Spec(Kind.PHYSICAL, 1.35, 0, 1, 0, 1.15, 0, 0, 0, 0, 0));
        SPECS.put("aw_brutal_combo", new Spec(Kind.PHYSICAL, 1.55, 0, 1, 0, 2.00, 0, 0, 0, 0, 0));
        SPECS.put("aw_relentless_whirlwind", new Spec(Kind.PHYSICAL, 0.36, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("aw_strike_of_fury", new Spec(Kind.PHYSICAL, 0.56, 0, 4, 0, 0.50, 0, 0, 0, 0, 0));

        // ---- MARTIAL ARTIST ----
        SPECS.put("ma_evasion", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ma_double_strike", new Spec(Kind.PHYSICAL, 1.23, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ma_agile_strike", new Spec(Kind.PHYSICAL, 0.95, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ma_uppercut", new Spec(Kind.PHYSICAL, 1.05, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ma_diving_strike", new Spec(Kind.PHYSICAL, 1.35, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ma_deadly_squash", new Spec(Kind.PHYSICAL, 2.20, 0, 1, 0, 0, 0, 0, 0, 0, 0));
        SPECS.put("ma_multi_strike", new Spec(Kind.PHYSICAL, 0.35, 0, 1, 0, 1.65, 0, 0, 0, 0, 0));
    }

    private ActiveSkillTooltip() {}

    public static List<FormattedCharSequence> build(Font font, LocalPlayer player, ActiveSkillCatalog.Entry entry,
                                                    boolean unlocked, boolean canAfford) {
        List<FormattedCharSequence> tip = new ArrayList<>();
        Spec spec = SPECS.get(entry.id());

        double atk = player != null ? Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) : 1.0D;
        double magBase = player != null ? PlayerSkillTreeData.getMagicDamage(player) : 5.0D;
        double spellMult = 1.0D + (player != null ? PlayerSkillTreeData.getSpellPower(player) : 0.0D);
        double magEff = magBase * spellMult;
        double maxHp = player != null ? Math.max(1.0D, player.getAttributeValue(Attributes.MAX_HEALTH)) : 20.0D;
        double cdr = player != null ? PlayerSkillTreeData.getCooldownReduction(player) : 0.0D;

        // 1. Name + Damage Type
        Kind kind = spec != null ? spec.kind : Kind.PHYSICAL;
        MutableComponent title = Component.literal(entry.displayName()).withColor(entry.tier().getColor());
        if (spec != null || (!entry.id().equals("step") && !entry.id().equals("roll") && !entry.id().equals("phantom_ascent"))) {
            title.append(Component.literal("  •  " + badgeLabel(kind)).withColor(badgeColor(kind)));
        }
        tip.add(title.getVisualOrderText());

        // 2. Cost & CD (compact 1 line)
        int baseCd = entry.cooldownTicks();
        int effCd = entry.cooldownTicks(cdr);
        MutableComponent costLine = Component.empty();
        if (spec != null && spec.hpCostPct > 0.0F) {
            costLine.append(Component.literal(Math.round(spec.hpCostPct * 100.0F) + "% HP").withColor(COL_HP_COST));
        } else {
            costLine.append(Component.literal(entry.manaCost() + " Mana").withColor(COL_MANA));
        }
        costLine.append(Component.literal("  •  " + fmtTime(effCd)).withColor(effCd < baseCd ? 0xFFA5D8FF : COL_GOLD));
        if (entry.maxCharges() > 1) {
            costLine.append(Component.literal("  •  " + entry.maxCharges() + "x").withColor(COL_MUTED));
        }
        tip.add(costLine.getVisualOrderText());

        // 3. Damage / DoT / Heal ONLY
        if (spec != null) {
            double hitDmg = atk * spec.atkRatio + magEff * spec.magRatio;
            double extraDmg = atk * spec.extraAtkRatio + magEff * spec.extraMagRatio;
            double dotPerSec = magEff * spec.dotMagPerSec;
            double dotTotal = dotPerSec * spec.dotSeconds;

            if (hitDmg > 0.0D || extraDmg > 0.0D) {
                double totalHit = hitDmg * spec.hits + extraDmg;
                MutableComponent dmg = Component.literal("Damage: ").withColor(COL_MUTED);
                if (spec.hits > 1 || extraDmg > 0.0D) {
                    dmg.append(Component.literal(fmt(totalHit)).withColor(badgeColor(spec.kind)));
                    if (spec.hits > 1 && extraDmg <= 0.0D) {
                        dmg.append(Component.literal(" (" + fmt(hitDmg) + "×" + spec.hits + ")").withColor(COL_MUTED));
                    } else if (extraDmg > 0.0D) {
                        dmg.append(Component.literal(" (" + fmt(hitDmg) + (spec.hits > 1 ? "×" + spec.hits : "") + " +" + fmt(extraDmg) + ")").withColor(COL_MUTED));
                    }
                } else {
                    dmg.append(Component.literal(fmt(hitDmg)).withColor(badgeColor(spec.kind)));
                }
                tip.add(dmg.getVisualOrderText());
            }

            if (dotTotal > 0.0D) {
                tip.add(Component.literal("Burn: ").withColor(COL_MUTED)
                        .append(Component.literal(fmt(dotPerSec) + "/s × " + fmt(spec.dotSeconds) + "s = " + fmt(dotTotal)).withColor(COL_BURN))
                        .append(Component.literal(" (No Crit)").withStyle(ChatFormatting.ITALIC).withColor(COL_MUTED))
                        .getVisualOrderText());
            }

            if (spec.healMaxHpRatio > 0.0D) {
                double totalHeal = Math.max(0.5D, maxHp * spec.healMaxHpRatio * spellMult + magEff * 0.40D);
                tip.add(Component.literal("Heal: ").withColor(COL_MUTED)
                        .append(Component.literal("+" + fmt(totalHeal) + " HP").withColor(COL_HEAL))
                        .getVisualOrderText());
            }

            if (spec.lifestealPct > 0.0F) {
                tip.add(Component.literal("Lifesteal: ").withColor(COL_MUTED)
                        .append(Component.literal(Math.round(spec.lifestealPct * 100.0F) + "%").withColor(COL_HP_COST))
                        .getVisualOrderText());
            }
        } else if (!entry.id().equals("step") && !entry.id().equals("roll") && !entry.id().equals("phantom_ascent")) {
            tip.add(Component.literal("Damage: ").withColor(COL_MUTED)
                    .append(Component.literal(fmt(atk)).withColor(COL_PHYS))
                    .append(Component.literal(" (ATK)").withColor(COL_MUTED))
                    .getVisualOrderText());
        }

        // 4. Short status footer
        tip.add(Component.literal(unlocked
                ? "✓ Unlocked"
                : "Locked • " + entry.pointCost() + (entry.pointCost() == 1 ? " pt" : " pts"))
                .withColor(unlocked ? COL_HEAL : (canAfford ? COL_GOLD : 0xFFFF7777)).getVisualOrderText());

        return tip;
    }

    private static String badgeLabel(Kind kind) {
        return switch (kind) {
            case PHYSICAL -> "PHYSICAL";
            case MAGIC -> "MAGIC";
            case HYBRID -> "HYBRID";
            case HEAL -> "HEAL";
            case UTILITY -> "UTILITY";
        };
    }

    private static int badgeColor(Kind kind) {
        return switch (kind) {
            case PHYSICAL -> COL_PHYS;
            case MAGIC -> COL_MAG;
            case HYBRID -> COL_HYBRID;
            case HEAL -> COL_HEAL;
            case UTILITY -> COL_UTIL;
        };
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }

    private static String fmtTime(int ticks) {
        return (ticks % 20 == 0) ? (ticks / 20) + "s" : String.format("%.1fs", ticks / 20.0F);
    }
}
