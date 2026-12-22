package yesman.epicfight.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders a League-of-Legends-style dark slate-teal skill card tooltip matching the Ekko reference:
 * - Icon + UPPERCASE NAME [KEY] on left, Cooldown & Mana/HP Cost right-aligned
 * - ACTIVE: rich color-coded description (Red = Physical, Blue = Magic, Amber = CC/Burn, Green = Heal)
 * - Bottom formula breakdown showing live base + gear/tree scaling & ratios
 */
public final class ActiveSkillTooltip {
    // Consistent MMO Color Palette (Red = Physical, Blue = Magic)
    private static final int COL_BG = 0xF50B1418;
    private static final int COL_BG_HEADER = 0xF5112026;
    private static final int COL_BORDER = 0xFF786239;
    private static final int COL_BORDER_INNER = 0xFF283A40;
    private static final int COL_DIVIDER = 0xFF2E4046;

    private static final int COL_PHYS = 0xFFFF6B6B;      // Red = Physical
    private static final int COL_MAG = 0xFF5CC8FF;       // Blue = Magic
    private static final int COL_HYBRID = 0xFFFFC078;    // Warm gold = Hybrid
    private static final int COL_HEAL = 0xFF4ADE80;      // Green = Heal / Shield
    private static final int COL_CC = 0xFFF5C542;        // Amber = Stun / Slow / Utility
    private static final int COL_BURN = 0xFFFF8A3D;      // Orange = Burn / DoT
    private static final int COL_HP_COST = 0xFFFF5C5C;
    private static final int COL_MANA = 0xFF60B8FF;
    private static final int COL_GOLD = 0xFFE8D090;
    private static final int COL_WHITE = 0xFFF0F4F8;
    private static final int COL_BODY = 0xFFC8D2D8;
    private static final int COL_MUTED = 0xFF7E929B;

    private static final int CARD_W = 264;
    private static final int PAD = 10;
    private static final int ICON_SIZE = 24;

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
            float lifestealPct,
            String ccNote
    ) {}

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    static {
        // ---- AWAKENED MAGE (Blue = Magic) ----
        SPECS.put("am_mana_barrier", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Blocks 1 hit & deflects projectiles (15s)"));
        SPECS.put("am_fireball", new Spec(Kind.MAGIC, 0, 1.15, 1, 0, 0, 0.22, 4.0F, 0, 0, 0, "Hold to aim • Explodes on hit"));
        SPECS.put("am_glacial_spikes", new Spec(Kind.MAGIC, 0, 0.85, 5, 0, 0, 0, 0, 0, 0, 0, "5-way piercing fan • Slows foes"));
        SPECS.put("am_thunder_strike", new Spec(Kind.MAGIC, 0, 1.65, 1, 0, 0, 0, 0, 0, 0, 0, "Lightning pillar 8 blocks ahead"));
        SPECS.put("am_teleport_strike", new Spec(Kind.MAGIC, 0, 1.50, 1, 0, 0, 0, 0, 0, 0, 0, "Blink • Long Stun (2.0s)"));
        SPECS.put("am_cryo_prison", new Spec(Kind.MAGIC, 0, 1.40, 1, 0.75, 0, 0, 0, 0, 0, 0, "Freezes foes • Shatters for bonus magic dmg"));
        SPECS.put("am_hailpiercer", new Spec(Kind.MAGIC, 0, 1.75, 3, 0, 0, 0, 0, 0, 0, 0, "Pulls foes in • 3 piercing ice spikes"));
        SPECS.put("am_blazing_barrage", new Spec(Kind.MAGIC, 0, 0.90, 6, 1.95, 0, 0.22, 4.0F, 0, 0, 0, "Hold to aim • +Giant Fireblast finale (5s burn)"));
        SPECS.put("am_meteor_of_doom", new Spec(Kind.MAGIC, 0, 2.85, 1, 0, 0, 0.32, 5.0F, 0, 0, 0, "Hover charge • Giant burning cross crater"));
        SPECS.put("am_thunder_storm", new Spec(Kind.MAGIC, 0, 1.05, 18, 5.55, 0, 0, 0, 0, 0, 0, "Zeus hover • 18 bolts + 3-bolt finale • Stun (2.5s)"));

        // ---- AWAKENED CLERIC ----
        SPECS.put("ac_sacred_combo", new Spec(Kind.HYBRID, 3.25, 1.40, 1, 0, 0, 0, 0, 0.15, 0, 0, "4-stage combo • Final smash heals allies"));
        SPECS.put("ac_divine_revelation", new Spec(Kind.MAGIC, 0, 0.90, 1, 0, 0, 0, 0, 0.10, 0, 0, "Hold to aim • Wave harms foes & heals allies"));
        SPECS.put("ac_orbs_of_benediction", new Spec(Kind.HEAL, 0, 0, 5, 0, 0, 0, 0, 0.18, 0, 0, "5 healing orbs last 8s"));
        SPECS.put("ac_cruciform_judgement", new Spec(Kind.MAGIC, 0, 1.85, 1, 0, 0, 0, 0, 0, 0, 0, "Hold to aim • Holy X-wave blast"));
        SPECS.put("ac_bell_of_absolution", new Spec(Kind.MAGIC, 0, 0.45, 3, 0.60, 0, 0, 0, 0.10, 0, 0, "3 bell rings • Slows foes (2s) • Cleanse & Shield"));
        SPECS.put("ac_sanctuary_beam", new Spec(Kind.HEAL, 0, 0, 1, 0, 0, 0, 0, 0.22, 0, 0, "7s pillar • Heals allies & slows foes"));
        SPECS.put("ac_divine_cathedral", new Spec(Kind.HEAL, 0, 0, 14, 0, 0, 0, 0, 0.14, 0, 0, "10s holy cross • Pulses every 0.7s + Resistance"));

        // ---- BLOODMOON VAMPIRE ----
        SPECS.put("bv_bloodbending", new Spec(Kind.MAGIC, 0, 0.35, 1, 0, 0, 0, 0, 0, 0.05F, 0.45F, "Per tick crimson drain aura"));
        SPECS.put("bv_blades", new Spec(Kind.HYBRID, 0.90, 0.42, 2, 0, 0, 0, 0, 0, 0.08F, 0.35F, "Dual chest-high diagonal slashes"));
        SPECS.put("bv_needles", new Spec(Kind.MAGIC, 0, 0.65, 1, 0, 0, 0, 0, 0, 0.08F, 0.30F, "Per needle • Sticks & siphons HP"));
        SPECS.put("bv_grimoire", new Spec(Kind.MAGIC, 0, 3.95, 1, 0, 0, 0, 0, 0, 0.12F, 0.35F, "3 escalating spikes (95% + 125% + 175%)"));
        SPECS.put("bv_scythe", new Spec(Kind.HYBRID, 1.25, 0.65, 1, 0, 0, 0, 0, 0, 0.12F, 0.40F, "Spinning blood scythe sweep"));
        SPECS.put("bv_bloodmoon_combo", new Spec(Kind.HYBRID, 3.05, 1.47, 1, 0, 0, 0, 0, 0, 0.15F, 0.40F, "3-stage cross, spiral & guillotine combo"));
        SPECS.put("bv_vampiric_surge", new Spec(Kind.MAGIC, 0, 2.25, 1, 0, 0, 0, 0, 0, 0.18F, 0.50F, "Blood Moon ritual nova"));

        // ---- AWAKENED WARRIOR (Red = Physical) ----
        SPECS.put("aw_bulwark_instinct", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Defensive stance • Resistance III"));
        SPECS.put("aw_berserkers_leap", new Spec(Kind.PHYSICAL, 0.76, 0, 1, 0, 2.80, 0, 0, 0, 0, 0, "Rupture + 2 leap slashes + area slam"));
        SPECS.put("aw_bloodbound_barrier", new Spec(Kind.PHYSICAL, 0.72, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Blocks up to 5 hits • Releases shock pulse"));
        SPECS.put("aw_vicious_strike", new Spec(Kind.PHYSICAL, 1.35, 0, 1, 0, 1.15, 0, 0, 0, 0, 0, "Red blade slash + long rupture line"));
        SPECS.put("aw_brutal_combo", new Spec(Kind.PHYSICAL, 1.55, 0, 1, 0, 2.00, 0, 0, 0, 0, 0, "5-hit weapon barrage + guillotine slam"));
        SPECS.put("aw_relentless_whirlwind", new Spec(Kind.PHYSICAL, 0.36, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Per spin tick • Fire rings (3s)"));
        SPECS.put("aw_strike_of_fury", new Spec(Kind.PHYSICAL, 0.56, 0, 4, 0, 0.50, 0, 0, 0, 0, 0, "4 slashes + crater smash ticks"));

        // ---- AWAKENED ARCHER (Red = Physical) ----
        SPECS.put("aa_ambush", new Spec(Kind.PHYSICAL, 1.15, 0, 1, 0, 0, 0, 0, 0, 0, 0, "8s gale aura • Bow fires Awakened Arrow models (+25% / +50% 1st hit)"));
        SPECS.put("aa_evasive_shot", new Spec(Kind.PHYSICAL, 0.65, 0, 6, 0, 0, 0, 0, 0, 0, 0, "Back-roll smoke • 3 twin-arrow volleys"));
        SPECS.put("aa_blasting_combo", new Spec(Kind.PHYSICAL, 0.95, 0, 3, 0, 1.75, 0, 0, 0, 0, 0, "Stages 1–3 roll shots • Stage 4 explosive slam"));
        SPECS.put("aa_rapid_arrows", new Spec(Kind.PHYSICAL, 0.58, 0, 4, 0, 3.15, 0, 0, 0, 0, 0, "4 rapid shots + 3 piercing arrows (105% each)"));
        SPECS.put("aa_volley_of_arrows", new Spec(Kind.PHYSICAL, 1.35, 0, 5, 0, 0.85, 0, 0, 0, 0, 0, "Close burst + 5-arrow fan • Long Stun (2.0s)"));
        SPECS.put("aa_piercing_skyfall", new Spec(Kind.PHYSICAL, 0.90, 0, 12, 0, 0, 0, 0, 0, 0, 0, "24 arrows raining along a 36m path"));
        SPECS.put("aa_shot_of_destruction", new Spec(Kind.PHYSICAL, 2.65, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Piercing beam • Rubble trail • Long Stun (2.0s)"));

        // ---- MARTIAL ARTIST (Red = Physical) ----
        SPECS.put("ma_evasion", new Spec(Kind.UTILITY, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Quick backward dodge with wind aura"));
        SPECS.put("ma_double_strike", new Spec(Kind.PHYSICAL, 1.23, 0, 1, 0, 0, 0, 0, 0, 0, 0, "2-hit combo (58% + 65% ATK)"));
        SPECS.put("ma_agile_strike", new Spec(Kind.PHYSICAL, 0.95, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Spinning kick with shockwave"));
        SPECS.put("ma_uppercut", new Spec(Kind.PHYSICAL, 1.05, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Rising uppercut • Launches foes"));
        SPECS.put("ma_diving_strike", new Spec(Kind.PHYSICAL, 1.35, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Aerial plunge slam"));
        SPECS.put("ma_deadly_squash", new Spec(Kind.PHYSICAL, 2.20, 0, 1, 0, 0, 0, 0, 0, 0, 0, "Colossal flaming slam"));
        SPECS.put("ma_multi_strike", new Spec(Kind.PHYSICAL, 0.35, 0, 1, 0, 1.65, 0, 0, 0, 0, 0, "Rapid flurry ticks + finisher"));
    }

    private ActiveSkillTooltip() {}

    public static void renderCard(GuiGraphics g, Font font, int screenW, int screenH, int mouseX, int mouseY,
                                  LocalPlayer player, ActiveSkillCatalog.Entry entry,
                                  boolean unlocked, boolean canAfford) {
        Spec spec = SPECS.get(entry.id());
        Kind kind = spec != null ? spec.kind : (isMobility(entry.id()) ? Kind.UTILITY : Kind.PHYSICAL);

        // Live player attributes (base + weapon + gear + passive tree)
        double baseAtk = player != null ? player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) : 1.0D;
        double atk = player != null ? Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) : 1.0D;
        double baseMag = 5.0D;
        double magAttr = player != null ? PlayerSkillTreeData.getMagicDamage(player) : 5.0D;
        double spellPow = player != null ? PlayerSkillTreeData.getSpellPower(player) : 0.0D;
        double spellMult = 1.0D + spellPow;
        double magEff = magAttr * spellMult;
        double maxHp = player != null ? Math.max(1.0D, player.getAttributeValue(Attributes.MAX_HEALTH)) : 20.0D;
        double cdr = player != null ? PlayerSkillTreeData.getCooldownReduction(player) : 0.0D;

        // Check if bound to a hotkey [Q/E/R/T/G]
        String boundKey = null;
        for (int s = 0; s < ActiveSkillCatalog.SLOT_COUNT; s++) {
            if (entry.id().equals(PlayerActiveSkillData.getClientSlotSkill(s))) {
                boundKey = ActiveSkillCatalog.SLOT_KEYS[s];
                break;
            }
        }

        // Prepare wrapped body text (ACTIVE: ...)
        int bodyW = CARD_W - PAD * 2;
        MutableComponent activeDesc = Component.literal("ACTIVE: ").withColor(COL_GOLD)
                .append(Component.literal(entry.description()).withColor(COL_BODY));
        List<FormattedCharSequence> descLines = font.split(activeDesc, bodyW);

        // Prepare LoL-style bottom formula lines
        List<Component> formulaLines = new ArrayList<>();
        if (spec != null) {
            double physHit = atk * spec.atkRatio;
            double magHit = magEff * spec.magRatio;
            double hitDmg = physHit + magHit;
            double extraDmg = atk * spec.extraAtkRatio + magEff * spec.extraMagRatio;
            double dotPerSec = magEff * spec.dotMagPerSec;
            double dotTotal = dotPerSec * spec.dotSeconds;
            double grandTotal = hitDmg * spec.hits + extraDmg + dotTotal;

            if (hitDmg > 0.0D) {
                MutableComponent line = Component.literal("DAMAGE: ").withColor(COL_GOLD);
                if (spec.atkRatio > 0 && spec.magRatio <= 0) {
                    double basePart = baseAtk * spec.atkRatio;
                    double bonusPart = Math.max(0.0D, physHit - basePart);
                    line.append(Component.literal(fmt(basePart) + " base").withColor(COL_BODY))
                            .append(Component.literal(" + " + fmt(bonusPart)).withColor(COL_PHYS))
                            .append(Component.literal(" (" + pct(spec.atkRatio) + " ATK)").withColor(COL_MUTED));
                } else if (spec.magRatio > 0 && spec.atkRatio <= 0) {
                    double basePart = baseMag * spec.magRatio;
                    double bonusPart = Math.max(0.0D, magHit - basePart);
                    line.append(Component.literal(fmt(basePart) + " base").withColor(COL_BODY))
                            .append(Component.literal(" + " + fmt(bonusPart)).withColor(COL_MAG))
                            .append(Component.literal(" (" + pct(spec.magRatio) + " MAG)").withColor(COL_MUTED));
                } else {
                    line.append(Component.literal(fmt(physHit)).withColor(COL_PHYS))
                            .append(Component.literal(" (" + pct(spec.atkRatio) + " ATK)").withColor(COL_MUTED))
                            .append(Component.literal(" + ").withColor(COL_BODY))
                            .append(Component.literal(fmt(magHit)).withColor(COL_MAG))
                            .append(Component.literal(" (" + pct(spec.magRatio) + " MAG)").withColor(COL_MUTED));
                }
                if (spec.hits > 1) {
                    line.append(Component.literal("  ×" + spec.hits).withColor(COL_WHITE));
                }
                formulaLines.add(line);
            }

            if (extraDmg > 0.0D) {
                int c = spec.extraMagRatio > 0 ? COL_MAG : COL_PHYS;
                String lbl = spec.extraMagRatio > 0 ? pct(spec.extraMagRatio) + " MAG" : pct(spec.extraAtkRatio) + " ATK";
                formulaLines.add(Component.literal("FINALE / BONUS: ").withColor(COL_GOLD)
                        .append(Component.literal("+" + fmt(extraDmg)).withColor(c))
                        .append(Component.literal(" (" + lbl + ")").withColor(COL_MUTED)));
            }

            if (dotTotal > 0.0D) {
                formulaLines.add(Component.literal("BURN (DoT): ").withColor(COL_GOLD)
                        .append(Component.literal(fmt(dotPerSec) + "/s × " + fmt(spec.dotSeconds) + "s = " + fmt(dotTotal)).withColor(COL_BURN))
                        .append(Component.literal(" (No Crit)").withStyle(ChatFormatting.ITALIC).withColor(COL_MUTED)));
            }

            if (spec.healMaxHpRatio > 0.0D) {
                double hpPart = maxHp * spec.healMaxHpRatio * spellMult;
                double magPart = magEff * 0.40D;
                formulaLines.add(Component.literal("HEAL: ").withColor(COL_GOLD)
                        .append(Component.literal(fmt(hpPart)).withColor(COL_HEAL))
                        .append(Component.literal(" (" + pct(spec.healMaxHpRatio) + " HP)").withColor(COL_MUTED))
                        .append(Component.literal(" + ").withColor(COL_BODY))
                        .append(Component.literal(fmt(magPart)).withColor(COL_MAG))
                        .append(Component.literal(" (40% MAG)").withColor(COL_MUTED)));
            }

            if (spec.lifestealPct > 0.0F && hitDmg > 0.0D) {
                formulaLines.add(Component.literal("LIFESTEAL: ").withColor(COL_GOLD)
                        .append(Component.literal(Math.round(spec.lifestealPct * 100.0F) + "%").withColor(COL_HP_COST))
                        .append(Component.literal(" (≈ +" + fmt(hitDmg * spec.lifestealPct) + " HP/target)").withColor(COL_MUTED)));
            }

            if (hitDmg > 0.0D && (spec.hits > 1 || extraDmg > 0.0D || dotTotal > 0.0D)) {
                formulaLines.add(Component.literal("TOTAL OUTPUT: ").withColor(COL_GOLD)
                        .append(Component.literal(fmt(grandTotal)).withColor(badgeColor(kind)))
                        .append(Component.literal(" (single target max)").withColor(COL_MUTED)));
            }

            if (spec.ccNote != null && !spec.ccNote.isEmpty()) {
                formulaLines.add(Component.literal("EFFECT: ").withColor(COL_GOLD)
                        .append(Component.literal(spec.ccNote).withColor(COL_CC)));
            }
        } else if (!isMobility(entry.id())) {
            formulaLines.add(Component.literal("DAMAGE: ").withColor(COL_GOLD)
                    .append(Component.literal(fmt(atk)).withColor(COL_PHYS))
                    .append(Component.literal(" (100% Weapon ATK × Motion)").withColor(COL_MUTED)));
        }

        // Wrap formula lines cleanly so nothing overflows CARD_W
        List<FormattedCharSequence> wrappedFormula = new ArrayList<>();
        for (Component fl : formulaLines) {
            wrappedFormula.addAll(font.split(fl, bodyW));
        }

        // Compute dynamic card height
        int headerH = 38;
        int descH = descLines.size() * 10;
        int formulaH = wrappedFormula.isEmpty() ? 0 : (wrappedFormula.size() * 10 + 10);
        int footerH = 14;
        int cardH = headerH + 6 + descH + formulaH + footerH + 6;

        // Auto-clamp position inside screen bounds
        int x = mouseX + 14;
        int y = mouseY - 12;
        if (x + CARD_W + 6 > screenW) x = mouseX - CARD_W - 14;
        if (y + cardH + 6 > screenH) y = screenH - cardH - 6;
        if (x < 6) x = 6;
        if (y < 6) y = 6;

        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 450.0F);

        // Drop shadow + dark slate-teal card
        g.fill(x + 3, y + 3, x + CARD_W + 3, y + cardH + 3, 0x99000000);
        g.fill(x, y, x + CARD_W, y + cardH, COL_BG);
        g.fill(x + 1, y + 1, x + CARD_W - 1, y + headerH, COL_BG_HEADER);

        // Double gold-brass border (classic LoL frame)
        g.renderOutline(x, y, CARD_W, cardH, COL_BORDER);
        g.renderOutline(x + 1, y + 1, CARD_W - 2, cardH - 2, COL_BORDER_INNER);

        // Skill Icon (24x24)
        int ix = x + PAD;
        int iy = y + 7;
        g.fill(ix - 1, iy - 1, ix + ICON_SIZE + 1, iy + ICON_SIZE + 1, 0xFF060A0D);
        RenderSystem.enableBlend();
        g.blit(entry.icon(), ix, iy, 0.0F, 0.0F, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        RenderSystem.disableBlend();
        g.renderOutline(ix - 1, iy - 1, ICON_SIZE + 2, ICON_SIZE + 2, badgeColor(kind));

        // Left header text: UPPERCASE NAME [KEY] + Tier • TYPE
        int tx = ix + ICON_SIZE + 8;
        String nameUp = entry.displayName().toUpperCase();
        g.drawString(font, nameUp, tx, y + 8, COL_WHITE, true);
        if (boundKey != null) {
            int kx = tx + font.width(nameUp) + 4;
            g.drawString(font, "[" + boundKey + "]", kx, y + 8, COL_GOLD, true);
        }
        MutableComponent subLine = Component.literal(entry.tier().getDisplayName()).withColor(entry.tier().getColor())
                .append(Component.literal("  •  ").withColor(COL_MUTED))
                .append(Component.literal(badgeLabel(kind)).withColor(badgeColor(kind)));
        g.pose().pushPose();
        g.pose().translate(tx, y + 20, 0.0F);
        g.pose().scale(0.80F, 0.80F, 1.0F);
        g.drawString(font, subLine, 0, 0, 0xFFFFFFFF, true);
        g.pose().popPose();

        // Right-aligned Cooldown & Cost
        int baseCd = entry.cooldownTicks();
        int effCd = entry.cooldownTicks(cdr);
        String cdText = fmtTime(effCd) + " cooldown";
        String costText = (spec != null && spec.hpCostPct > 0.0F)
                ? Math.round(spec.hpCostPct * 100.0F) + "% HP cost"
                : entry.manaCost() + " mana cost";
        int rx = x + CARD_W - PAD;
        g.pose().pushPose();
        g.pose().translate(rx, y + 9, 0.0F);
        g.pose().scale(0.75F, 0.75F, 1.0F);
        g.drawString(font, cdText, -font.width(cdText), 0, effCd < baseCd ? COL_MAG : COL_WHITE, true);
        g.drawString(font, costText, -font.width(costText), 13, (spec != null && spec.hpCostPct > 0.0F) ? COL_HP_COST : COL_MANA, true);
        g.pose().popPose();

        // Header divider
        g.fill(x + PAD, y + headerH, x + CARD_W - PAD, y + headerH + 1, COL_DIVIDER);

        // Body: ACTIVE description
        int cy = y + headerH + 6;
        for (FormattedCharSequence line : descLines) {
            g.drawString(font, line, x + PAD, cy, COL_BODY, true);
            cy += 10;
        }

        // Formula breakdown block
        if (!wrappedFormula.isEmpty()) {
            cy += 4;
            g.fill(x + PAD, cy, x + CARD_W - PAD, cy + 1, COL_DIVIDER);
            cy += 5;
            for (FormattedCharSequence line : wrappedFormula) {
                g.drawString(font, line, x + PAD, cy, COL_WHITE, true);
                cy += 10;
            }
        }

        // Footer status
        cy += 4;
        String status = unlocked
                ? "✓ UNLOCKED — Click to bind Q/E/R/T/G"
                : "LOCKED • Requires " + entry.pointCost() + (entry.pointCost() == 1 ? " Skill Point" : " Skill Points");
        int statusCol = unlocked ? COL_HEAL : (canAfford ? COL_GOLD : COL_PHYS);
        g.pose().pushPose();
        g.pose().translate(x + PAD, cy, 0.0F);
        g.pose().scale(0.78F, 0.78F, 1.0F);
        g.drawString(font, status, 0, 0, statusCol, true);
        g.pose().popPose();

        g.pose().popPose();
    }

    private static boolean isMobility(String id) {
        return id.equals("step") || id.equals("roll") || id.equals("phantom_ascent");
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
            case UTILITY -> COL_CC;
        };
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
