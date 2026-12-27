package yesman.epicfight.client.gui.screen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.ai.attributes.Attributes;
import yesman.epicfight.world.activeskill.ActiveSkillDamage;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;
import yesman.epicfight.world.skilltree.SkillTreeBranch;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rich League-of-Legends-style ability specs for all 55 Active Skills:
 * - Explicit Damage Kind (Physical / Magic / Ranged / Hybrid / Support / Utility)
 * - Explicit Delivery / Cast Type (Projectile, Melee, AoE, Dash, Leap, Beam, Summon, Buff, etc.)
 * - Range / Radius, Effect Tags (Burn, Frost, Freeze, Stun, Lifesteal, Hold-to-Aim, Execute)
 * - Live-calculated damage & heal numbers based on the local player's current P / R / M / MaxHP
 * - Inline color-coded rich Component rendering + Shift/Hover expanded formula breakdown.
 */
public final class ActiveSkillTooltipData {
    public enum DamageKind {
        PHYSICAL("PHYSICAL", 0xFFFF8C42, 0xFF3A1E0D),
        MAGIC("MAGIC", 0xFF66C7FF, 0xFF0E2538),
        RANGED("RANGED", 0xFFA6E36A, 0xFF1A2E10),
        HYBRID("HYBRID", 0xFFE09EFF, 0xFF2B1438),
        SUPPORT("SUPPORT", 0xFF6EEB83, 0xFF102E18),
        UTILITY("UTILITY", 0xFF9ED8DB, 0xFF16282B);

        public final String label;
        public final int color;
        public final int bg;

        DamageKind(String label, int color, int bg) {
            this.label = label;
            this.color = color;
            this.bg = bg;
        }
    }

    public record SkillSpec(
            DamageKind kind,
            String delivery,
            String rangeText,
            boolean aimable,
            int hpCostPct,
            List<String> badges,
            String bodyTemplate,
            String mechanicsNote
    ) {}

    public record PlayerStats(
            double physP,
            double rangedR,
            double magicM,
            double spellMult,
            double maxHp,
            double healingDoneMult
    ) {
        public static PlayerStats capture() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) {
                return new PlayerStats(9.0D, 8.0D, 11.4D, 1.0D, 28.0D, 1.0D);
            }
            double atk = Math.max(1.0D, p.getAttributeValue(Attributes.ATTACK_DAMAGE));
            double aspd = Math.max(0.4D, p.getAttributeValue(Attributes.ATTACK_SPEED));
            int agiPts = PlayerSkillTreeData.getClientTotals().getBranchPoints(SkillTreeBranch.AGI);
            double physP = ActiveSkillDamage.computePhysicalPower(atk, aspd);
            double rangedR = ActiveSkillDamage.computeRangedPower(atk, agiPts);
            double spellMult = 1.0D + PlayerSkillTreeData.getSpellPower(p);
            double magicM = PlayerSkillTreeData.getMagicDamage(p) * spellMult;
            double maxHp = Math.max(1.0D, p.getMaxHealth());
            double healingDone = 1.0D + PlayerSkillTreeData.getClientTotals().healingDone();
            return new PlayerStats(physP, rangedR, magicM, spellMult, maxHp, healingDone);
        }

        public double melee(double ratio, double lvlMult) {
            return physP * ratio * lvlMult;
        }

        public double ranged(double ratio, double lvlMult) {
            return rangedR * ratio * lvlMult;
        }

        public double spell(double ratio, double lvlMult) {
            return magicM * ratio * lvlMult;
        }

        public double hybrid(double mRatio, double sRatio, double lvlMult) {
            return (physP * mRatio + magicM * sRatio) * lvlMult;
        }

        public double heal(double hpRatio, double lvlMult) {
            return Math.max(0.5D, (maxHp * hpRatio * spellMult + magicM * 0.25D) * lvlMult * healingDoneMult);
        }
    }

    // Color palette matching LoL ability tooltips
    public static final int COL_BODY = 0xFFDAD2C2;
    public static final int COL_PHYS = 0xFFFF8C42;
    public static final int COL_MAGIC = 0xFF66C7FF;
    public static final int COL_RANGED = 0xFFA6E36A;
    public static final int COL_HYBRID = 0xFFE09EFF;
    public static final int COL_HEAL = 0xFF6EEB83;
    public static final int COL_CC = 0xFFFFD166;
    public static final int COL_FIRE = 0xFFFF784F;
    public static final int COL_ICE = 0xFF7BE3FF;
    public static final int COL_BLOOD = 0xFFFF5C72;
    public static final int COL_BUFF = 0xFFA8F0C6;
    public static final int COL_FORMULA = 0xFF9EA8B3;

    private static final Map<String, SkillSpec> SPECS = new LinkedHashMap<>();

    private static void put(String id, DamageKind kind, String delivery, String rangeText, boolean aimable,
                            int hpCostPct, List<String> badges, String body, String note) {
        SPECS.put(id, new SkillSpec(kind, delivery, rangeText, aimable, hpCostPct, badges, body, note));
    }

    static {
        // ==================== SHARED BASE (2) ====================
        put("step", DamageKind.UTILITY, "DASH • MOBILITY", "Self (WASD 8-Way)", false, 0,
                List.of("I-FRAME 0.35s", "3 CHARGES"),
                "Dash quickly in any WASD direction, gaining {buff:0.35s Invulnerability} (i-frame) to dodge incoming hits.",
                "Shared Base skill — points invested here count toward ALL class rank requirements. Stores 3 charges.");

        put("roll", DamageKind.UTILITY, "ROLL • MOBILITY", "Self (WASD 8-Way)", false, 0,
                List.of("I-FRAME 0.45s", "3 CHARGES"),
                "Perform a full directional combat roll, gaining {buff:0.45s Invulnerability} (i-frame) and covering extra distance.",
                "Shared Base skill — points invested here count toward ALL class rank requirements. Stores 3 charges.");

        // ==================== WARRIOR (11) ====================
        put("aw_bulwark_instinct", DamageKind.SUPPORT, "DEFENSIVE STANCE", "Self", false, 0,
                List.of("RESIST III", "COUNTER"),
                "Brace in a fortified stance, gaining {buff:Resistance III} (-60% incoming damage) to absorb heavy bursts.",
                "Ideal for tanking boss telegraphs or soaking open PvP burst combos.");

        put("sword_dash", DamageKind.HYBRID, "DASH • AOE", "Dash 6m • AoE 3.5m", false, 0,
                List.of("BURN 3.0s"),
                "Dash straight forward through enemies and detonate in flames, dealing {H:0.90,0.40} {hyb:Hybrid Damage} and applying {fire:Burn (3.0s)}.",
                "Combines Physical Power (P) and Magic Power (M). Active Skill Crit capped at 1.35x.");

        put("aw_berserkers_leap", DamageKind.PHYSICAL, "LEAP • SLAM", "Leap 7m • AoE 4m", false, 0,
                List.of("GAP CLOSER", "KNOCKUP"),
                "Sweep a rupture line for {P:0.65} {phys:Physical Damage}, then leap forward and crash down for {P:1.15} {phys:Physical Damage} in an area.",
                "Two-part melee engage. Scales with normalized Physical Power (P = ATK × ASpd / 1.6).");

        put("aw_bloodbound_barrier", DamageKind.SUPPORT, "SHIELD BUFF", "Self • Pulse 4m", false, 0,
                List.of("BLOCKS 5 HITS", "SHIELD"),
                "Raise a crimson blood barrier that {buff:blocks up to 5 incoming hits} and releases a shockwave pulse around you.",
                "High-value frontline defensive cooldown for tanking multi-hit barrages.");

        put("aw_vicious_strike", DamageKind.PHYSICAL, "LINE RUPTURE", "Line 11m", false, 0,
                List.of("PIERCING LINE"),
                "Raise a spiritual greatsword skyward and slam down, sending a ground rupture straight ahead for {P:1.50} {phys:Physical Damage}.",
                "Pierces every enemy along the forward rupture line. Active Skill Crit capped at 1.35x.");

        put("demolition_leap", DamageKind.PHYSICAL, "LEAP • AOE SLAM", "Leap • AoE 4m", false, 0,
                List.of("STUN 0.9s", "KNOCKBACK"),
                "Rocket-leap high into the air and slam down on landing, dealing {P:1.20} {phys:Physical Damage}, knocking enemies back and inflicting {cc:Knockdown Stun (0.9s)}.",
                "Impact triggers automatically on ground contact with fall-damage protection. PvP players gain 5s Knockdown immunity after stun.");

        put("aw_brutal_combo", DamageKind.PHYSICAL, "MELEE COMBO", "Melee 3.5m", false, 0,
                List.of("5-HIT CHAIN"),
                "Unleash a single-press 5-hit melee barrage dealing {P:0.55} {phys:Physical Damage} per slash and finishing with a heavy slam for {P:1.25} {phys:Physical Damage}.",
                "High sustained melee combo; keep your target within front arc during the chain.");

        put("aw_relentless_whirlwind", DamageKind.PHYSICAL, "CHANNEL • AOE", "Radius 4.5m (3s)", false, 0,
                List.of("MULTI-HIT", "BURN 2.5s"),
                "Spin relentlessly for 3s surrounded by fiery rings, hitting all nearby foes repeatedly for {P:0.30} {phys:Physical Damage} per tick and applying {fire:Burn (2.5s)}.",
                "Excels at clearing packs and pressuring melee targets in a 360-degree zone.");

        put("blade_rush", DamageKind.PHYSICAL, "SHIELD DASH", "Dash 8m • AoE 3m", false, 0,
                List.of("RESIST II 5s", "ABSORB 5s", "STUN 1.0s"),
                "Raise a golden dome shield gaining {buff:Resistance II} & {buff:Absorption II (5s)}, then plow forward dealing {P:1.35} {phys:Physical Damage} with {cc:Knockdown Stun (1.0s)}.",
                "Signature Tank engage tool — combines mitigation, shield HP, and frontline crowd control.");

        put("aw_strike_of_fury", DamageKind.PHYSICAL, "MELEE BARRAGE", "Cone 5m • Crater 5m", false, 0,
                List.of("STUN 2.5s", "ULTIMATE"),
                "Summon a giant spiritual blade for 4 slashes ({P:1.10} {phys:Physical}), finish with a crater slam ({P:1.45} {phys:Physical}) + aftershock ({P:0.45}), inflicting {cc:Knockdown Stun (2.5s)}.",
                "Rank IV Warrior finisher. PvP targets gain 5s Knockdown immunity after being stunned.");

        put("the_guillotine", DamageKind.PHYSICAL, "MELEE EXECUTE", "Melee 4m", false, 0,
                List.of("EXECUTE +35%", "STUN 1.5s"),
                "Deliver an overhead crimson cleave dealing {P:1.50} {phys:Physical Damage} and inflicting {cc:Knockdown Stun (1.5s)}. Deals {blood:+35% Execute Damage} to targets below 35% HP.",
                "Rank IV single-target/cleave executioner. Active Skill Crit capped at 1.35x.");

        // ==================== MARTIAL ARTIST (9) ====================
        put("ma_evasion", DamageKind.UTILITY, "EVADE DASH", "Backstep 4m", false, 0,
                List.of("MOBILITY", "WIND AURA"),
                "Vault swiftly backward in a wind aura to disengage from melee threats and reset spacing.",
                "Fast defensive reposition; pairs smoothly with Agile Strike or Uppercut.");

        put("ma_double_strike", DamageKind.PHYSICAL, "MELEE COMBO", "Melee 3m", false, 0,
                List.of("2-HIT", "BURN 2.5s", "COMBO"),
                "Strike with a flaming punch for {P:0.45} {phys:Physical Damage} ({fire:Burn 2.5s}), followed by a wind punch for {P:0.75} {phys:Physical Damage}.",
                "Combo Secret: Casting within 2s after Uppercut automatically chains into Diving Strike!");

        put("ma_agile_strike", DamageKind.PHYSICAL, "DASH • KICK", "Dash 6m • Melee 3m", false, 0,
                List.of("GAP CLOSER", "KNOCKBACK"),
                "Dash forward at blinding speed and deliver a spinning cyan shockwave kick for {P:1.50} {phys:Physical Damage} with strong knockback.",
                "Fast physical gap-closer with clean single-hit burst.");

        put("ma_uppercut", DamageKind.PHYSICAL, "MELEE LAUNCH", "Melee 3m", false, 0,
                List.of("LAUNCH UP", "BURN 3.0s", "COMBO"),
                "Vault upward with a flaming uppercut dealing {P:1.50} {phys:Physical Damage}, launching foes skyward and applying {fire:Burn (3.0s)}.",
                "Grants fall immunity and opens a 2s aerial window where Double Strike chains into Diving Strike.");

        put("phantom_ascent", DamageKind.UTILITY, "DOUBLE JUMP", "Self (Vertical)", false, 0,
                List.of("MOBILITY", "FALL SAFE"),
                "Launch high into the air with a radial wind ring, granting {buff:Fall Protection} for aerial plays or escapes.",
                "Pairs cleanly with Diving Strike to plunge onto enemies from above.");

        put("ma_diving_strike", DamageKind.PHYSICAL, "AERIAL SLAM", "Dive • AoE 4m", false, 0,
                List.of("BURN 3.5s", "PULL DOWN"),
                "Plunge diagonally downward, slamming airborne foes to the earth for {P:1.55} {phys:Physical Damage} in a 4m blast and applying {fire:Burn (3.5s)}.",
                "Grants brief fall immunity on cast. Can also be chained directly after Uppercut.");

        put("ma_deadly_squash", DamageKind.PHYSICAL, "HEAVY AOE SLAM", "AoE 5m", false, 0,
                List.of("STUN 2.0s", "BURN 4.0s"),
                "Unleash a colossal flaming palm slam that crushes foes in a 5m radius for {P:1.55} {phys:Physical Damage}, applying {fire:Burn (4.0s)} and {cc:Knockdown Stun (2.0s)}.",
                "High-impact Martial CC slam. PvP players receive 5s Knockdown immunity after stun.");

        put("grasping_spire", DamageKind.PHYSICAL, "LINE BARRAGE", "4 Waves • Line 8.5m", false, 0,
                List.of("4-WAVE", "LAUNCH UP", "BURN 3.0s"),
                "Fire 4 advancing fiery uppercut shockwaves straight ahead dealing {P:0.50} {phys:Physical Damage} (×3) and {P:0.75} {phys:Physical Damage} on the final wave, launching foes with {fire:Burn (3.0s)}.",
                "Mid-range physical pressure line that catches fleeing targets and clusters.");

        put("ma_multi_strike", DamageKind.PHYSICAL, "BLINK BARRAGE", "Radius 4.5m", false, 0,
                List.of("INVISIBLE", "MULTI-HIT", "BURN 4.0s"),
                "Turn completely invisible (including armor) and unleash rapid fire-and-wind punches for {P:0.28} {phys:Physical} each ({fire:Burn 2.5s}), ending in a {P:1.40} {phys:Physical} finisher ({fire:Burn 4.0s}).",
                "Rank IV Martial ultimate — untargetable rush with relentless multi-hit burst.");

        // ==================== CLERIC (7) ====================
        put("ac_sacred_combo", DamageKind.HYBRID, "MELEE COMBO • HEAL", "Melee 3-4m • Heal 4m", false, 0,
                List.of("4-STAGE", "ALLY HEAL"),
                "4-stage mace combo dealing {H:0.45,0.20} -> {H:0.55,0.25} -> {H:0.65,0.30} -> {H:0.75,0.35} {hyb:Hybrid Damage}. Final smash restores {HEAL:0.12} {heal:Health} to nearby allies.",
                "Heal scales off each ally's Max HP + your Spell Power & INT Healing Done.");

        put("ac_divine_revelation", DamageKind.MAGIC, "PROJECTILE WAVE", "Line 21m • Width 3m", true, 0,
                List.of("HOLD TO AIM", "STUN 2.0s", "ALLY HEAL"),
                "Send a radiant golden wave 21m forward dealing {M:0.85} {mag:Magic Damage} with {cc:Knockdown Stun (2.0s)} to enemies while restoring {HEAL:0.10} {heal:Health} to allies it passes through.",
                "Hold skill key to aim freely in 3rd-person. Heals allies based on each ally's Max HP.");

        put("ac_orbs_of_benediction", DamageKind.SUPPORT, "SUMMON • HEAL ORBS", "5 Orbs • Radius 7m (8s)", false, 0,
                List.of("5 HEAL ORBS", "TEAM HEAL"),
                "Scatter 5 luminous orbs across the battlefield for 8s. Allies walking over an orb consume it to restore {HEAL:0.14} {heal:Health}.",
                "Each orb heals based on the collector's Max HP + your Spell Power & Healing Done.");

        put("ac_cruciform_judgement", DamageKind.MAGIC, "PROJECTILE • AOE", "Range 20m • Blast 5m", true, 0,
                List.of("HOLD TO AIM", "STUN 2.0s"),
                "Hurl a golden X-wave projectile up to 20m that detonates on impact in a 5m radius for {M:1.20} {mag:Magic Damage} and inflicts {cc:Knockdown Stun (2.0s)}.",
                "Hold skill key to aim freely in 3rd-person. Detonates on entity hit or max range.");

        put("ac_bell_of_absolution", DamageKind.MAGIC, "SUMMON • AOE", "Bell 8s • Radius 10m", false, 0,
                List.of("HIT TO RING", "STUN 1.25s", "SHIELD 3s"),
                "Summon a Sacred Bell (8s). Strike it to ring: deals {M:0.45} {mag:Magic Damage} + {cc:Knockdown Stun (1.25s)} to nearby mobs and restores {HEAL:0.18} {heal:Health} to allies (10m).",
                "First ring grants 3s Invulnerable Shield; when the Bell finishes, you gain Resistance I (10s).");

        put("ac_sanctuary_beam", DamageKind.MAGIC, "AREA ZONE • BEAM", "Range 5m • Radius 10m (7s)", false, 0,
                List.of("7s ZONE", "RESIST I", "SLOW / STUN"),
                "Call down a 7s sanctuary beam (10m radius). Every 0.75s, allies restore {HEAL:0.08} {heal:Health} and gain {buff:Resistance I}, while foes take {M:0.55} {mag:Magic Damage} and Slow (2s).",
                "1.6s summon windup before eruption. Strongest teamfight control & sustain zone.");

        put("ac_divine_cathedral", DamageKind.SUPPORT, "SUMMON • SANCTUARY", "Radius 10m (10s)", false, 0,
                List.of("10s AURA", "RESIST II", "PULSE HEAL"),
                "Summon a radiant Holy Cross for 10s (10m radius). Every 0.7s it pulses light, granting allies {buff:Resistance II} and restoring {HEAL:0.10} {heal:Health} per pulse.",
                "Rank IV pure support ultimate — turns a 20m diameter zone into a fortress for your team.");

        // ==================== VAMPIRE (8) ====================
        put("bv_bloodbending", DamageKind.MAGIC, "SIPHON • AOE", "Radius 5m", false, 5,
                List.of("HP COST 5%", "LIFESTEAL 22%"),
                "Kneel in a crimson siphon circle draining all nearby foes repeatedly for {M:0.35} {mag:Magic Damage} per pulse with {blood:22% Lifesteal}.",
                "Costs 5% Max HP (no Mana). Multi-target lifesteal: 100% 1st target, 35% extra targets (max 20% Max HP/cast).");

        put("bv_blades", DamageKind.HYBRID, "MELEE SLASH", "Front 4m", false, 8,
                List.of("HP COST 8%", "LIFESTEAL 22%"),
                "Unleash twin chest-high diagonal crimson slashes dealing {H:0.80,0.45} {hyb:Hybrid Damage} with {blood:22% Lifesteal}.",
                "Costs 8% Max HP (no Mana). Blends Physical (P) and Magic (M); lifesteal capped at 20% Max HP/cast.");

        put("bv_needles", DamageKind.MAGIC, "PROJECTILE VOLLEY", "5 Needles • Range 16m", false, 8,
                List.of("HP COST 8%", "LIFESTEAL 20%"),
                "Fire a rapid volley of 5 blood needles straight ahead, each dealing {M:0.35} {mag:Magic Damage} with {blood:20% Lifesteal}.",
                "Costs 8% Max HP (no Mana). Mid-range blood poke that sustains you as needles land.");

        put("bv_grimoire", DamageKind.MAGIC, "LINE ERUPTION", "3 Spikes • Line 10m", false, 12,
                List.of("HP COST 12%", "LIFESTEAL 22%"),
                "Raise your grimoire to erupt 3 escalating blood spikes forward dealing {M:0.65} -> {M:0.85} -> {M:1.15} {mag:Magic Damage} with {blood:22% Lifesteal}.",
                "Costs 12% Max HP (no Mana). Multi-target lifesteal diminishes to 35% beyond primary target (cap 20% Max HP).");

        put("bv_scythe", DamageKind.HYBRID, "MELEE SWEEP", "Arc 5m", false, 12,
                List.of("HP COST 12%", "LIFESTEAL 25%"),
                "Spin a giant blood scythe into a wide crimson reap dealing {H:0.95,0.55} {hyb:Hybrid Damage} with {blood:25% Lifesteal}.",
                "Costs 12% Max HP (no Mana). Wide melee cleave with heavy sustain.");

        put("battojutsu", DamageKind.PHYSICAL, "DASH SLASH • ECHO", "Line 7m", false, 0,
                List.of("IAI DRAW", "DELAYED ECHO"),
                "Draw cleanly and unleash a piercing crimson slash along a 7m line for {P:1.45} {phys:Physical Damage}, then detonate echo slashes on hit targets for {P:0.65} {phys:Physical Damage}.",
                "Uses Mana (32). Delay on draw matches sword-sheathe timing before cutting.");

        put("bv_bloodmoon_combo", DamageKind.HYBRID, "MELEE COMBO", "3 Stages • Front 5m", false, 15,
                List.of("HP COST 15%", "LIFESTEAL 25%"),
                "3-stage blood combo: cross slash ({H:0.65,0.35}), spiral thrust ({H:0.80,0.45}), and guillotine rupture ({H:1.15,0.60}) {hyb:Hybrid Damage} with {blood:25% Lifesteal}.",
                "Costs 15% Max HP (no Mana). Rank IV hybrid combo; lifesteal capped at 20% Max HP/cast.");

        put("bv_vampiric_surge", DamageKind.MAGIC, "RITUAL • AOE NOVA", "Radius 8m", false, 18,
                List.of("HP COST 18%", "LIFESTEAL 28%", "ULTIMATE"),
                "Channel a Blood Moon ritual with bat swarms, blood meteor, and erupting spikes dealing {M:1.55} {mag:Magic Damage} nova with {blood:28% Lifesteal}.",
                "Costs 18% Max HP (no Mana). Rank IV Vampire ultimate — huge area burst & sustain.");

        // ==================== MAGE (11) ====================
        put("am_mana_barrier", DamageKind.SUPPORT, "SHIELD BUFF", "Self (15s)", false, 0,
                List.of("BLOCK 1 HIT", "DEFLECT PROJ"),
                "Raise an orbiting 9-ring mana shield for 15s that {buff:blocks 1 incoming hit} and {buff:deflects projectiles}.",
                "Essential Mage survival layer against archers and melee ambushers.");

        put("am_fireball", DamageKind.MAGIC, "PROJECTILE • AOE", "Range 20m • AoE 3m", true, 0,
                List.of("HOLD TO AIM", "BURN 4.0s"),
                "Launch a blazing fireball straight forward dealing {M:1.05} {mag:Magic Damage} on hit plus {M:0.20} {mag:Magic Damage} splash (3m) and applying {fire:Burn (4.0s)}.",
                "Hold skill key to aim freely in 3rd-person. Fast 1.5s core Mage spammable projectile.");

        put("am_glacial_spikes", DamageKind.MAGIC, "PROJECTILE FAN", "5 Spikes • Range 12m", false, 0,
                List.of("PIERCING FAN", "SLOW", "FROST 3.0s"),
                "Release a 5-way fan of piercing glacial spikes straight ahead, each dealing {M:0.75} {mag:Magic Damage}, inflicting {ice:Slow} and {ice:Frost (3.0s)}.",
                "Wide mid-range cone for kiting melee rushers and clearing grouped mobs.");

        put("am_teleport_strike", DamageKind.MAGIC, "BLINK • AOE", "Blink 8m • AoE 4m", false, 0,
                List.of("TELEPORT", "STUN 2.0s"),
                "Blink instantaneously forward in lightning, erupting on arrival for {M:1.20} {mag:Magic Damage} and inflicting {cc:Knockdown Stun (2.0s)}.",
                "Dual-purpose Mage blink for aggressive stun combos or instant escape.");

        put("am_cryo_prison", DamageKind.MAGIC, "AREA TRAP • FREEZE", "Range 8m • Radius 4.5m", false, 0,
                List.of("FREEZE", "FROST 3.0s", "SHATTER"),
                "Summon an ice prison ahead that locks enemies inside crystal cages for {M:0.90} {mag:Magic Damage} ({ice:Freeze + Frost 3.0s}), then shatters for {M:0.55} {mag:Magic Damage}.",
                "Zone-lock control spell; guarantees follow-up hits with Fireball or Thunder Strike.");

        put("am_thunder_strike", DamageKind.MAGIC, "TARGETED STRIKE", "8m Ahead • AoE 3.5m", false, 0,
                List.of("LIGHTNING", "HIGH BURST"),
                "Call down a triple-layered lightning pillar 8 blocks ahead, dealing {M:1.35} {mag:Magic Damage} in a crisp vertical blast.",
                "Short-CD precision magic nuke. Active Skill Crit capped at 1.35x.");

        put("am_hailpiercer", DamageKind.MAGIC, "PULL • LINE SPIKES", "Line 14m (3 Spikes)", false, 0,
                List.of("PULL IN", "SLOW", "FROST 4.0s"),
                "Pull enemies inward with freezing breath, then erupt 3 piercing ice spikes in a line dealing {M:0.75} {mag:Magic Damage} each with {ice:Slow & Frost (4.0s)}.",
                "Line-up combo spell that drags scattered targets into all 3 spike eruptions.");

        put("am_blazing_barrage", DamageKind.MAGIC, "PROJECTILE BARRAGE", "6 Orbs + Blast • 22m", true, 0,
                List.of("HOLD TO AIM", "BURN 5.0s"),
                "Open 6 fire circles firing rapid fireballs ({M:0.35} + {M:0.14} splash, {fire:Burn 4s}), then fire a colossal Fireblast for {M:1.30} + {M:0.20} {mag:Magic Damage} ({fire:Burn 5.0s}).",
                "Hold skill key to aim freely in 3rd-person. Sustained artillery barrage.");

        put("am_meteor_of_doom", DamageKind.MAGIC, "CHANNEL • METEOR", "Range 12m • Crater 8m", false, 0,
                List.of("BURN 5.0s", "GROUND DOT", "ULTIMATE"),
                "Levitate and conjure a colossal meteor, crashing it down for {M:1.55} {mag:Magic Damage} ({fire:Burn 5.0s}) plus 6 burning crater ticks of {M:0.25} {mag:Magic Damage} ({fire:Burn 3.0s}).",
                "Rank IV Mage cataclysm — massive crater denial for sieges and boss phases.");

        put("am_thunder_storm", DamageKind.MAGIC, "CHANNEL • STORM", "Radius 12m (21 Strikes)", false, 0,
                List.of("STUN 0.8s / 2.5s", "ULTIMATE"),
                "Levitate for 1.4s to charge a raging storm, then call 21 lightning strikes around you for {M:0.65} {mag:Magic Damage} ({cc:Stun 0.8s}) and a finale for {M:1.45} {mag:Magic Damage} ({cc:Stun 2.5s}).",
                "Rank IV area storm — saturates a huge 24m zone with lightning.");

        put("wrathful_lighting", DamageKind.HYBRID, "AUTO-TARGET STRIKE", "3 Nearest Foes (14m)", false, 0,
                List.of("3 TARGETS", "STUN 1.5s"),
                "Call down clean lightning bolts directly onto up to 3 distinct nearest enemies, dealing {H:0.75,1.15} {hyb:Hybrid Damage} and inflicting {cc:Knockdown Stun (1.5s)}.",
                "Never strikes the same target twice — reliable anti-swarm & multi-target PvP interrupt.");

        // ==================== ARCHER (7) ====================
        put("aa_ambush", DamageKind.RANGED, "SELF BUFF • BOW", "Self (8s)", false, 0,
                List.of("+25% BOW DMG", "+50% 1ST HIT"),
                "Enter Ambush stance for 8s with an emerald gale aura. All bow shots fire Awakened Arrows dealing {rng:+25% Damage} ({rng:+50% on the first hit}).",
                "Core Archer DPS steroid — cast before opening with bow shots or arrow skills.");

        put("aa_evasive_shot", DamageKind.RANGED, "BACKROLL • VOLLEY", "3x2 Arrows • Range 22m", false, 0,
                List.of("6 ARROWS", "DISENGAGE"),
                "Back-roll away in smoke while firing 3 rapid twin-arrow volleys ahead, each arrow dealing {R:0.35} {rng:Ranged Damage}.",
                "Scales with Ranged Power (R = ATK × 1.15 + AGI × 0.25). Great kiting tool.");

        put("aa_blasting_combo", DamageKind.RANGED, "CHARGED COMBO", "3 Charges • Range 22m", false, 0,
                List.of("3 CHARGES", "BURN 3.0s", "EXPLOSIVE"),
                "Fire a roll-dash arrow for {R:0.65} {rng:Ranged Damage}. On the 3rd charge, automatically vault and slam an explosive arrow for {R:1.30} {rng:Ranged Damage} with {fire:Burn (3.0s)}.",
                "Press rapidly up to 3 times to flow straight into the leaping explosive finisher.");

        put("aa_rapid_arrows", DamageKind.RANGED, "ARROW BARRAGE", "4 + 3 Arrows • 24m", false, 0,
                List.of("PIERCING", "BURN 3.0s"),
                "Loose 4 rapid arrows ({R:0.35} {rng:Ranged} each), condense a fiery orb, then launch 3 piercing orange arrows for {R:0.75} {rng:Ranged Damage} each with {fire:Burn (3.0s)}.",
                "High single-lane ranged pressure scaling with Ranged Power (R).");

        put("aa_volley_of_arrows", DamageKind.RANGED, "PIERCING FAN", "Burst + 5-Arrow Fan", false, 0,
                List.of("WIDE FAN", "STUN 2.0s"),
                "Fire a close rapid burst ({R:0.55} {rng:Ranged}), then unleash a wide 5-arrow piercing fan dealing {R:0.70} {rng:Ranged Damage} per arrow with {cc:Knockdown Stun (2.0s)}.",
                "Wide crowd-control fan for stopping advancing enemies in Open PvPvE.");

        put("aa_piercing_skyfall", DamageKind.RANGED, "ARROW RAIN", "24 Shafts • Path 36m", false, 0,
                List.of("LONG RANGE", "24 SHAFTS", "ULTIMATE"),
                "Fire skyward arrows that rain down 24 piercing shafts along a 36m forward corridor, each dealing {R:0.55} {rng:Ranged Damage}.",
                "Rank IV long-range zone bombardment — ideal for corridors, choke points, and bosses.");

        put("aa_shot_of_destruction", DamageKind.RANGED, "PIERCING BEAM", "Line 32m", false, 0,
                List.of("LOCKED AIM", "STUN 2.0s", "ULTIMATE"),
                "Charge a colossal green gale arrow that fires straight along your initial aim, dealing {R:1.75} {rng:Ranged Damage}, inflicting {cc:Knockdown Stun (2.0s)}, and carving rubble.",
                "Locks your firing vector on cast so turning the camera won't throw off your shot.");
    }

    private ActiveSkillTooltipData() {}

    public static SkillSpec get(String skillId) {
        SkillSpec s = SPECS.get(skillId);
        if (s != null) return s;
        return new SkillSpec(DamageKind.UTILITY, "ACTIVE", "—", false, 0, List.of(),
                "Active combat skill.", "");
    }

    /**
     * Parses inline tokens ({P:1.50}, {M:1.05}, {R:1.75}, {H:0.80,0.45}, {HEAL:0.14}, {phys:...}, etc.)
     * into a rich color-coded Minecraft Component with live numbers!
     *
     * @param showFormulas when true (Shift / Hover wide card), appends scaling ratios like "(105% M)"
     */
    public static MutableComponent formatBody(String template, PlayerStats stats, double lvlMult, boolean showFormulas) {
        MutableComponent out = Component.empty();
        int i = 0;
        int n = template.length();
        StringBuilder plain = new StringBuilder();

        while (i < n) {
            int open = template.indexOf('{', i);
            if (open < 0) {
                plain.append(template, i, n);
                break;
            }
            int close = template.indexOf('}', open + 1);
            if (close < 0) {
                plain.append(template, i, n);
                break;
            }
            if (open > i) {
                plain.append(template, i, open);
            }
            if (!plain.isEmpty()) {
                out.append(Component.literal(plain.toString()).withStyle(Style.EMPTY.withColor(COL_BODY)));
                plain.setLength(0);
            }

            String token = template.substring(open + 1, close);
            int colon = token.indexOf(':');
            if (colon > 0) {
                String tag = token.substring(0, colon);
                String val = token.substring(colon + 1);
                appendToken(out, tag, val, stats, lvlMult, showFormulas);
            } else {
                out.append(Component.literal("{" + token + "}").withStyle(Style.EMPTY.withColor(COL_BODY)));
            }
            i = close + 1;
        }
        if (!plain.isEmpty()) {
            out.append(Component.literal(plain.toString()).withStyle(Style.EMPTY.withColor(COL_BODY)));
        }
        return out;
    }

    private static void appendToken(MutableComponent out, String tag, String val, PlayerStats s, double lvlMult, boolean showFormulas) {
        switch (tag) {
            case "P" -> {
                double r = parseDouble(val, 1.0D);
                double dmg = s.melee(r, lvlMult);
                out.append(Component.literal(fmtNum(dmg)).withStyle(Style.EMPTY.withColor(COL_PHYS).withBold(true)));
                if (showFormulas) {
                    out.append(Component.literal(" (" + fmtPct(r * lvlMult) + " P)").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                }
            }
            case "M" -> {
                double r = parseDouble(val, 1.0D);
                double dmg = s.spell(r, lvlMult);
                out.append(Component.literal(fmtNum(dmg)).withStyle(Style.EMPTY.withColor(COL_MAGIC).withBold(true)));
                if (showFormulas) {
                    out.append(Component.literal(" (" + fmtPct(r * lvlMult) + " M)").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                }
            }
            case "R" -> {
                double r = parseDouble(val, 1.0D);
                double dmg = s.ranged(r, lvlMult);
                out.append(Component.literal(fmtNum(dmg)).withStyle(Style.EMPTY.withColor(COL_RANGED).withBold(true)));
                if (showFormulas) {
                    out.append(Component.literal(" (" + fmtPct(r * lvlMult) + " R)").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                }
            }
            case "H" -> {
                String[] parts = val.split(",");
                double mr = parts.length > 0 ? parseDouble(parts[0], 0.5D) : 0.5D;
                double sr = parts.length > 1 ? parseDouble(parts[1], 0.5D) : 0.5D;
                double dmg = s.hybrid(mr, sr, lvlMult);
                out.append(Component.literal(fmtNum(dmg)).withStyle(Style.EMPTY.withColor(COL_HYBRID).withBold(true)));
                if (showFormulas) {
                    out.append(Component.literal(" (").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                    out.append(Component.literal(fmtPct(mr * lvlMult) + " P").withStyle(Style.EMPTY.withColor(COL_PHYS)));
                    out.append(Component.literal("+").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                    out.append(Component.literal(fmtPct(sr * lvlMult) + " M").withStyle(Style.EMPTY.withColor(COL_MAGIC)));
                    out.append(Component.literal(")").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                }
            }
            case "HEAL" -> {
                double r = parseDouble(val, 0.10D);
                double amt = s.heal(r, lvlMult);
                out.append(Component.literal(fmtNum(amt)).withStyle(Style.EMPTY.withColor(COL_HEAL).withBold(true)));
                if (showFormulas) {
                    out.append(Component.literal(" (" + fmtPct(r * lvlMult) + " Target HP)").withStyle(Style.EMPTY.withColor(COL_FORMULA)));
                }
            }
            case "phys" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_PHYS)));
            case "mag" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_MAGIC)));
            case "rng" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_RANGED)));
            case "hyb" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_HYBRID)));
            case "heal" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_HEAL)));
            case "cc" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_CC)));
            case "fire" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_FIRE)));
            case "ice" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_ICE)));
            case "blood" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_BLOOD)));
            case "buff" -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_BUFF)));
            default -> out.append(Component.literal(val).withStyle(Style.EMPTY.withColor(COL_BODY)));
        }
    }

    private static double parseDouble(String s, double fallback) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String fmtNum(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05D) {
            return String.valueOf(Math.round(v));
        }
        return String.format("%.1f", v);
    }

    public static String fmtPct(double frac) {
        return Math.round(frac * 100.0D) + "%";
    }

    public static MutableComponent buildLevelBracketLine(String label, int currentLevel, String[] values) {
        MutableComponent line = Component.literal(label + " ").withStyle(Style.EMPTY.withColor(0xFFAFA698));
        line.append(Component.literal("[ ").withStyle(Style.EMPTY.withColor(0xFF6B655C)));
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                line.append(Component.literal(" / ").withStyle(Style.EMPTY.withColor(0xFF5A544B)));
            }
            boolean isCur = (i + 1) == currentLevel;
            line.append(Component.literal(values[i]).withStyle(
                    isCur ? Style.EMPTY.withColor(0xFFFFE59E).withBold(true)
                          : Style.EMPTY.withColor(0xFF7D766C)
            ));
        }
        line.append(Component.literal(" ]").withStyle(Style.EMPTY.withColor(0xFF6B655C)));
        return line;
    }

    public static MutableComponent italicNote(String text) {
        return Component.literal(text).withStyle(Style.EMPTY.withColor(0xFF9C9488).withItalic(true));
    }

    public static String formatCostShort(int manaCost, int hpCostPct, int maxCharges) {
        String s = hpCostPct > 0 ? (hpCostPct + "% Max HP") : (manaCost > 0 ? (manaCost + " Mana") : "No Cost");
        if (maxCharges > 1) s += " • " + maxCharges + " Charges";
        return s;
    }

    public static int costColor(int hpCostPct) {
        return hpCostPct > 0 ? COL_BLOOD : 0xFF7CC7FF;
    }
}
