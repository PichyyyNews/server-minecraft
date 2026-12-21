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
 * Builds League-of-Legends-style live tooltips for Active Skills showing exact damage formulas,
 * live gear + passive tree scaling (ATK, MAG, Spell Power, MaxHP, CDR), DoT breakdowns,
 * lifesteal, heals, and crowd control effects.
 */
public final class ActiveSkillTooltip {
    private static final int COL_PHYS = 0xFFFF926B;
    private static final int COL_MAG = 0xFF5CC8FF;
    private static final int COL_HYBRID = 0xFFFFC078;
    private static final int COL_HEAL = 0xFF4ADE80;
    private static final int COL_BURN = 0xFFFF7B3D;
    private static final int COL_SPELL = 0xFFC084FC;
    private static final int COL_HP_COST = 0xFFFF6B6B;
    private static final int COL_MANA = 0xFF60B8FF;
    private static final int COL_GOLD = 0xFFFFD43B;
    private static final int COL_MUTED = 0xFF9EA6B2;
    private static final int COL_DESC = 0xFFD8D0C4;
    private static final int COL_DIV = 0xFF4A4238;
    private static final int COL_UTIL = 0xFFA5B4FC;

    private enum Kind { PHYSICAL, MAGIC, HYBRID, HEAL, UTILITY }

    private record Spec(
            Kind kind,
            double atkRatio,         // Total primary hit ATK ratio (per cast or primary hit)
            double magRatio,         // Total primary hit MAG ratio
            int hits,                // Repeat count for multi-hit display (1 = single)
            double extraMagRatio,    // Finale / Shatter bonus MAG ratio
            double extraAtkRatio,    // Finale / Extra bonus ATK ratio
            double dotMagPerSec,     // Burn / DoT MAG ratio per second
            float dotSeconds,        // Burn / DoT duration (s)
            double healMaxHpRatio,   // Heal % of MaxHP
            float hpCostPct,         // Vampire HP cost fraction (0.08 = 8% HP)
            float lifestealPct,      // Lifesteal fraction (0.35 = 35%)
            String note              // Short CC / mechanic note
    ) {}

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    static {
        // ---- AWAKENED MAGE (Pure Magic) ----
        SPECS.put("am_mana_barrier", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Shield 15s • Blocks 1 hit & deflects projectiles"));
        SPECS.put("am_fireball", new Spec(Kind.MAGIC, 0, 1.15, 1, 0, 0, 0.22, 4.0F, 0, 0, 0, "Hold to aim • Explodes on hit"));
        SPECS.put("am_glacial_spikes", new Spec(Kind.MAGIC, 0, 0.85, 5, 0, 0, 0, 0, 0, 0, 0, "5-way piercing fan • Slows foes"));
        SPECS.put("am_thunder_strike", new Spec(Kind.MAGIC, 0, 1.65, 1, 0, 0, 0, 0, 0, 0, 0, "Lightning pillar 8 blocks ahead"));
        SPECS.put("am_teleport_strike", new Spec(Kind.MAGIC, 0, 1.50, 1, 0, 0, 0, 0, 0, 0, 0, "Blink forward • Long Stun (2.0s)"));
        SPECS.put("am_cryo_prison", new Spec(Kind.MAGIC, 0, 1.40, 1, 0.75, 0, 0, 0, 0, 0, 0, "Freeze cage • Shatters for bonus magic dmg"));
        SPECS.put("am_hailpiercer", new Spec(Kind.MAGIC, 0, 1.75, 3, 0, 0, 0, 0, 0, 0, 0, "Pulls foes in • 3 piercing ice spikes"));
        SPECS.put("am_blazing_barrage", new Spec(Kind.MAGIC, 0, 0.90, 6, 1.95, 0, 0.22, 4.0F, 0, 0, 0, "Hold to aim • +Giant Fireblast finale (burn 5s)"));
        SPECS.put("am_meteor_of_doom", new Spec(Kind.MAGIC, 0, 2.85, 1, 0, 0, 0.32, 5.0F, 0, 0, 0, "Hover charge • Huge burning cross crater"));
        SPECS.put("am_thunder_storm", new Spec(Kind.MAGIC, 0, 1.05, 18, 5.55, 0, 0, 0, 0, 0, 0, "Zeus hover • 18 bolts + 3-bolt finale • Stun (2.5s)"));

        // ---- AWAKENED CLERIC (Magic / Hybrid / Heal) ----
        SPECS.put("ac_sacred_combo", new Spec(Kind.HYBRID, 3.25, 1.40, 1, 0, 0, 0, 0, 0.15, 0, 0, "4-stage combo • Final smash heals allies"));
        SPECS.put("ac_divine_revelation", new Spec(Kind.MAGIC, 0, 0.90, 1, 0, 0, 0, 0, 0.10, 0, 0, "Hold to aim • Radiant wave heals allies"));
        SPECS.put("ac_orbs_of_benediction", new Spec(Kind.HEAL, 0, 0, 5, 0, 0, 0, 0, 0.18, 0, 0, "5 healing orbs linger for 8s"));
        SPECS.put("ac_cruciform_judgement", new Spec(Kind.MAGIC, 0, 1.85, 1, 0, 0, 0, 0, 0, 0, 0, "Hold to aim • Holy X-wave blast"));
        SPECS.put("ac_bell_of_absolution", new Spec(Kind.MAGIC, 0, 0.45, 3, 0.60, 0, 0, 0, 0.10, 0, 0, "3 bell rings • Slows foes (2s) • Cleanse & Shield"));
        SPECS.put("ac_sanctuary_beam", new Spec(Kind.HEAL, 0, 0, 1, 0, 0, 0, 0, 0.22, 0, 0, "7s light pillar • Heals allies & slows foes"));
        SPECS.put("ac_divine_cathedral", new Spec(Kind.HEAL, 0, 0, 14, 0, 0, 0, 0, 0.14, 0, 0, "10s holy cross • Pulses every 0.7s + Resistance"));

        // ---- BLOODMOON VAMPIRE (HP Cost, Lifesteal) ----
        SPECS.put("bv_bloodbending", new Spec(Kind.MAGIC, 0, 0.35, 1, 0, 0, 0, 0, 0, 0.05F, 0.45F, "Per tick drain aura around caster"));
        SPECS.put("bv_blades", new Spec(Kind.HYBRID, 0.90, 0.42, 2, 0, 0, 0, 0, 0, 0.08F, 0.35F, "Dual diagonal crimson slashes"));
        SPECS.put("bv_needles", new Spec(Kind.MAGIC, 0, 0.65, 1, 0, 0, 0, 0, 0, 0.08F, 0.30F, "Per needle • Volley sticks & siphons"));
        SPECS.put("bv_grimoire", new Spec(Kind.MAGIC, 0, 3.95, 1, 0, 0, 0, 0, 0, 0.12F, 0.35F, "3 escalating spikes (95% + 125% + 175% MAG)"));
        SPECS.put("bv_scythe", new Spec(Kind.HYBRID, 1.25, 0.65, 1, 0, 0, 0, 0, 0, 0.12F, 0.40F, "Spinning blood scythe sweep"));
        SPECS.put("bv_bloodmoon_combo", new Spec(Kind.HYBRID, 3.05, 1.47, 1, 0, 0, 0, 0, 0, 0.15F, 0.40F, "3-stage combo (cross, spiral, guillotine)"));
        SPECS.put("bv_vampiric_surge", new Spec(Kind.MAGIC, 0, 2.25, 1, 0, 0, 0, 0, 0, 0.18F, 0.50F, "Blood Moon ritual nova"));

        // ---- AWAKENED WARRIOR (Physical) ----
        SPECS.put("aw_bulwark_instinct", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Defensive stance • Grants Resistance III"));
        SPECS.put("aw_berserkers_leap", new Spec(Kind.PHYSICAL, 0.76, 0, 1, 0, 2.80, 0, 0, 0, 0, 0, "Rupture + leap slashes (2×70%) + slam (140%)"));
        SPECS.put("aw_bloodbound_barrier", new Spec(Kind.PHYSICAL, 0.72, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Blocks up to 5 hits • Releases shock pulse"));
        SPECS.put("aw_vicious_strike", new Spec(Kind.PHYSICAL, 1.35, 0, 1, 0, 1.15, 0, 0, 0, 0, 0, "Red blade slash + long rupture line"));
        SPECS.put("aw_brutal_combo", new Spec(Kind.PHYSICAL, 1.55, 0, 1, 0, 2.00, 0, 0, 0, 0, 0, "5-hit weapon barrage + guillotine slam"));
        SPECS.put("aw_relentless_whirlwind", new Spec(Kind.PHYSICAL, 0.36, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Per spin tick • Roaring fire rings (3s)"));
        SPECS.put("aw_strike_of_fury", new Spec(Kind.PHYSICAL, 0.56, 0, 4, 0, 0.50, 0, 0, 0, 0, 0, "4 slashes + crater smash ticks"));

        // ---- MARTIAL ARTIST (Physical) ----
        SPECS.put("ma_evasion", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Quick backward dodge with wind aura"));
        SPECS.put("ma_double_strike", new Spec(Kind.PHYSICAL, 1.23, 0, 1, 0, 0, 0, 0, 0, 0, 0, "2-hit combo (58% + 65% ATK)"));
        SPECS.put("ma_agile_strike", new Spec(Kind.PHYSICAL, 0.95, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Spinning kick with shockwave"));
        SPECS.put("ma_uppercut", new Spec(Kind.PHYSICAL, 1.05, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Rising uppercut • Launches enemies"));
        SPECS.put("ma_diving_strike", new Spec(Kind.PHYSICAL, 1.35, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Aerial plunge slam"));
        SPECS.put("ma_deadly_squash", new Spec(Kind.PHYSICAL, 2.20, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Heavy colossal flaming slam"));
        SPECS.put("ma_multi_strike", new Spec(Kind.PHYSICAL, 0.35, 0, 1, 0, 1.65, 0, 0, 0, 0, 0, "Rapid flurry ticks + finisher"));
    }

    private ActiveSkillTooltip() {}

    public static List<FormattedCharSequence> build(Font font, LocalPlayer player, ActiveSkillCatalog.Entry entry,
                                                    boolean unlocked, boolean canAfford) {
        List<FormattedCharSequence> tip = new ArrayList<>();
        Spec spec = SPECS.get(entry.id());

        // Live player stats (includes equipped weapon + gear + passive tree flat & %)
        double atk = player != null ? Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) : 1.0D;
        double magBase = player != null ? PlayerSkillTreeData.getMagicDamage(player) : 5.0D;
        double spellPow = player != null ? PlayerSkillTreeData.getSpellPower(player) : 0.0D;
        double spellMult = 1.0D + spellPow;
        double magEff = magBase * spellMult;
        double maxHp = player != null ? Math.max(1.0D, player.getAttributeValue(Attributes.MAX_HEALTH)) : 20.0D;
        double cdr = player != null ? PlayerSkillTreeData.getCooldownReduction(player) : 0.0D;

        // 1. Header: Skill Name [TIER] + Damage Type Badge
        MutableComponent title = Component.literal(entry.displayName()).withColor(entry.tier().getColor())
                .append(Component.literal(" [" + entry.tier().getDisplayName() + "]").withColor(COL_MUTED));
        if (spec != null) {
            title.append(Component.literal("  •  " + badgeLabel(spec.kind)).withColor(badgeColor(spec.kind)));
        } else if (entry.id().equals("step") || entry.id().equals("roll") || entry.id().equals("phantom_ascent")) {
            title.append(Component.literal("  •  MOBILITY").withColor(COL_UTIL));
        } else {
            title.append(Component.literal("  •  PHYSICAL").withColor(COL_PHYS));
        }
        tip.add(title.getVisualOrderText());

        // 2. Cost & Cooldown (with live CDR reduction!)
        int baseCd = entry.cooldownTicks();
        int effCd = entry.cooldownTicks(cdr);
        String baseCdStr = fmtTime(baseCd);
        String effCdStr = fmtTime(effCd);

        MutableComponent resLine = Component.empty();
        if (spec != null && spec.hpCostPct > 0.0F) {
            double hpCost = maxHp * spec.hpCostPct;
            resLine.append(Component.literal("Cost: " + Math.round(spec.hpCostPct * 100.0F) + "% HP (" + fmt(hpCost) + ")").withColor(COL_HP_COST));
        } else {
            resLine.append(Component.literal("Cost: " + entry.manaCost() + " Mana").withColor(COL_MANA));
        }
        resLine.append(Component.literal("  |  CD: ").withColor(COL_MUTED));
        if (cdr > 0.005D && effCd < baseCd) {
            resLine.append(Component.literal(effCdStr).withColor(0xFFA5D8FF))
                    .append(Component.literal(" (" + baseCdStr + " -" + Math.round(cdr * 100.0D) + "%)").withColor(COL_MUTED));
        } else {
            resLine.append(Component.literal(baseCdStr).withColor(COL_GOLD));
        }
        if (entry.maxCharges() > 1) {
            resLine.append(Component.literal("  • " + entry.maxCharges() + " charges").withColor(COL_MUTED));
        }
        tip.add(resLine.getVisualOrderText());

        tip.add(Component.literal("──────────────────────────────").withColor(COL_DIV).getVisualOrderText());

        // 3. LoL-style Live Formula & Total Damage Breakdown
        if (spec != null) {
            double physHit = atk * spec.atkRatio;
            double magHit = magEff * spec.magRatio;
            double hitDmg = physHit + magHit;
            double extraDmg = atk * spec.extraAtkRatio + magEff * spec.extraMagRatio;
            double dotPerSec = magEff * spec.dotMagPerSec;
            double dotTotal = dotPerSec * spec.dotSeconds;
            double grandTotal = hitDmg * spec.hits + extraDmg + dotTotal;

            if (hitDmg > 0.0D) {
                MutableComponent dmgLine = Component.literal("Damage: ").withColor(COL_DESC);
                if (spec.hits > 1) {
                    dmgLine.append(Component.literal(fmt(hitDmg) + " × " + spec.hits).withColor(badgeColor(spec.kind)))
                            .append(Component.literal(" (" + ratioLabel(spec.atkRatio, spec.magRatio) + ")").withColor(COL_MUTED));
                } else {
                    dmgLine.append(Component.literal(fmt(hitDmg)).withColor(badgeColor(spec.kind)))
                            .append(Component.literal(" (" + ratioLabel(spec.atkRatio, spec.magRatio) + ")").withColor(COL_MUTED));
                }
                tip.add(dmgLine.getVisualOrderText());

                // Source breakdown (Base+Gear + SpellPower%!)
                MutableComponent src = Component.literal("  ↳ ").withColor(COL_DIV);
                if (physHit > 0.0D) {
                    src.append(Component.literal("ATK " + fmt(physHit)).withColor(COL_PHYS))
                            .append(Component.literal(" [" + pct(spec.atkRatio) + " of " + fmt(atk) + "]").withColor(COL_MUTED));
                }
                if (physHit > 0.0D && magHit > 0.0D) {
                    src.append(Component.literal("  +  ").withColor(COL_DIV));
                }
                if (magHit > 0.0D) {
                    double rawMagPart = magBase * spec.magRatio;
                    double spBonusPart = rawMagPart * spellPow;
                    src.append(Component.literal("MAG " + fmt(rawMagPart)).withColor(COL_MAG));
                    if (spellPow > 0.005D) {
                        src.append(Component.literal(" + SP " + fmt(spBonusPart)).withColor(COL_SPELL));
                    }
                    src.append(Component.literal(" [" + pct(spec.magRatio) + "]").withColor(COL_MUTED));
                }
                tip.add(src.getVisualOrderText());
            }

            if (extraDmg > 0.0D) {
                MutableComponent ex = Component.literal("Bonus / Finale: ").withColor(COL_DESC)
                        .append(Component.literal("+" + fmt(extraDmg)).withColor(spec.extraMagRatio > 0 ? COL_MAG : COL_PHYS))
                        .append(Component.literal(" (" + ratioLabel(spec.extraAtkRatio, spec.extraMagRatio) + ")").withColor(COL_MUTED));
                tip.add(ex.getVisualOrderText());
            }

            if (dotTotal > 0.0D) {
                MutableComponent dot = Component.literal("Burn (DoT): ").withColor(COL_DESC)
                        .append(Component.literal(fmt(dotPerSec) + "/s × " + fmt(spec.dotSeconds) + "s = " + fmt(dotTotal)).withColor(COL_BURN))
                        .append(Component.literal(" (No Crit)").withStyle(ChatFormatting.ITALIC).withColor(COL_MUTED));
                tip.add(dot.getVisualOrderText());
            }

            if (spec.healMaxHpRatio > 0.0D) {
                double hpPart = maxHp * spec.healMaxHpRatio * spellMult;
                double magHealPart = magEff * 0.40D;
                double totalHeal = Math.max(0.5D, hpPart + magHealPart);
                MutableComponent healLine = Component.literal("Heal: ").withColor(COL_DESC)
                        .append(Component.literal("+" + fmt(totalHeal) + " HP").withColor(COL_HEAL))
                        .append(Component.literal(" (" + pct(spec.healMaxHpRatio) + " MaxHP×SP + 40% MAG)").withColor(COL_MUTED));
                tip.add(healLine.getVisualOrderText());
            }

            if (spec.lifestealPct > 0.0F && hitDmg > 0.0D) {
                double healAmt = hitDmg * spec.lifestealPct;
                MutableComponent ls = Component.literal("Lifesteal: ").withColor(COL_DESC)
                        .append(Component.literal(Math.round(spec.lifestealPct * 100.0F) + "%").withColor(COL_HP_COST))
                        .append(Component.literal(" (≈ +" + fmt(healAmt) + " HP/target)").withColor(COL_MUTED));
                tip.add(ls.getVisualOrderText());
            }

            if (hitDmg > 0.0D && (spec.hits > 1 || extraDmg > 0.0D || dotTotal > 0.0D)) {
                tip.add(Component.literal("Total Output: ").withColor(COL_GOLD)
                        .append(Component.literal(fmt(grandTotal)).withColor(0xFFFFE066))
                        .append(Component.literal("  (Single target max)").withColor(COL_MUTED))
                        .getVisualOrderText());
            }

            if (spec.note != null && !spec.note.isEmpty()) {
                tip.addAll(font.split(Component.literal("◆ " + spec.note).withColor(0xFFCAD4E4), 220));
            }
        } else {
            // Built-in Epic Fight weapon skill
            if (!entry.id().equals("step") && !entry.id().equals("roll") && !entry.id().equals("phantom_ascent")) {
                tip.add(Component.literal("Damage: ").withColor(COL_DESC)
                        .append(Component.literal("Weapon ATK (" + fmt(atk) + ")").withColor(COL_PHYS))
                        .append(Component.literal(" × Motion Value").withColor(COL_MUTED))
                        .getVisualOrderText());
            }
        }

        if (entry.chain().size() > 1) {
            tip.add(Component.literal("Combo: " + entry.chain().size() + "-stage chain").withColor(0xFFE8D5B0).getVisualOrderText());
        }

        // 4. Description & Unlock status
        tip.add(Component.literal("──────────────────────────────").withColor(COL_DIV).getVisualOrderText());
        tip.addAll(font.split(Component.literal(entry.description()).withColor(COL_DESC), 220));
        tip.add(Component.literal(unlocked
                ? "✓ Unlocked — Click to select & bind to Q/E/R/T/G"
                : "✖ Locked — Requires " + entry.pointCost() + (entry.pointCost() == 1 ? " Skill Point" : " Skill Points"))
                .withColor(unlocked ? COL_HEAL : (canAfford ? COL_HEAL : 0xFFFF7777)).getVisualOrderText());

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

    private static String ratioLabel(double atkR, double magR) {
        if (atkR > 0 && magR > 0) return pct(atkR) + " ATK + " + pct(magR) + " MAG";
        if (atkR > 0) return pct(atkR) + " ATK";
        if (magR > 0) return pct(magR) + " MAG";
        return "";
    }

    private static String pct(double ratio) {
        return Math.round(ratio * 100.0D) + "%";
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }

    private static String fmtTime(int ticks) {
        return (ticks % 20 == 0) ? (ticks / 20) + "s" : String.format("%.1fs", ticks / 20.0F);
    }
}
