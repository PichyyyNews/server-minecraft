package yesman.epicfight.world.activeskill;

import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.mmo.bow.EFBowAnimations;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Catalog of all 34 active press-to-use skills ordered by Tier (Common -> Rare -> Epic -> Legendary).
 * Features distinct unlock point costs (1 / 2 / 3 / 4 pts), varied Mana & Cooldown values,
 * and multi-stage combo chains matching Epic Fight's authentic follow-up animations.
 */
public final class ActiveSkillCatalog {
    public enum Tier {
        COMMON("Common", 0xFF9EA6B2, 1),
        RARE("Rare", 0xFF4DABF7, 2),
        EPIC("Epic", 0xFFC77DFF, 3),
        LEGENDARY("Legendary", 0xFFFFB703, 4);

        private final String displayName;
        private final int color;
        private final int pointCost;

        Tier(String displayName, int color, int pointCost) {
            this.displayName = displayName;
            this.color = color;
            this.pointCost = pointCost;
        }

        public String getDisplayName() {
            return this.displayName;
        }

        public int getColor() {
            return this.color;
        }

        public int getPointCost() {
            return this.pointCost;
        }
    }

    public record Entry(
            String id,
            String displayName,
            Tier tier,
            int manaCost,
            int cooldownTicks,
            int maxCharges,
            ResourceLocation icon,
            List<Supplier<AnimationAccessor<? extends StaticAnimation>>> chain
    ) {
        public int pointCost() {
            return this.tier.getPointCost();
        }

        public float cooldownSeconds() {
            return this.cooldownTicks / 20.0F;
        }

        public int fullLockoutTicks() {
            return this.cooldownTicks * Math.max(1, this.maxCharges);
        }

        /** Damage / Heal multiplier for skill level 1..5 (+5% per level above Lv.1, up to 120%). */
        public double damageMult(int level) {
            int clamped = Math.max(1, Math.min(MAX_SKILL_LEVEL, level));
            return 1.0D + 0.05D * (clamped - 1);
        }

        /** Cooldown reduction contributed by skill level 1..5 (-5% per level above Lv.1). */
        public double levelCdr(int level) {
            int clamped = Math.max(1, Math.min(MAX_SKILL_LEVEL, level));
            return 0.05D * (clamped - 1);
        }

        /** Cooldown after Cooldown Reduction from the passive tree (capped at 40%). */
        public int cooldownTicks(double cooldownReduction) {
            return Math.max(1, (int) Math.round(this.cooldownTicks * (1.0D - Math.max(0.0D, Math.min(0.40D, cooldownReduction)))));
        }

        /** Cooldown after stacking passive tree CDR and skill level CDR (-5%/lvl), combined cap 40%. */
        public int cooldownTicks(double passiveCdr, int level) {
            double totalCdr = Math.max(0.0D, Math.min(0.40D, passiveCdr + levelCdr(level)));
            return Math.max(1, (int) Math.round(this.cooldownTicks * (1.0D - totalCdr)));
        }

        public int fullLockoutTicks(double cooldownReduction) {
            return this.cooldownTicks(cooldownReduction) * Math.max(1, this.maxCharges);
        }

        public int fullLockoutTicks(double passiveCdr, int level) {
            return this.cooldownTicks(passiveCdr, level) * Math.max(1, this.maxCharges);
        }

        public float fullLockoutSeconds() {
            return this.fullLockoutTicks() / 20.0F;
        }

        public Supplier<AnimationAccessor<? extends StaticAnimation>> firstAnim() {
            return this.chain.get(0);
        }

        public String description() {
            return DESCRIPTIONS.getOrDefault(this.id, "Active combat skill.");
        }
    }

    public static final String[] SLOT_KEYS = { "Q", "E", "R", "T", "G" };
    public static final int SLOT_COUNT = 5;

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
    private static final Map<String, String> DESCRIPTIONS = new LinkedHashMap<>();

    static {
        // ---- COMMON (12) ----
        DESCRIPTIONS.put("step", "Quick 8-way directional dash (WASD) using Epic Fight Extra step motion with brief i-frame (0.35s). Stores 3 charges.");
        DESCRIPTIONS.put("roll", "Full 8-way directional roll (WASD) using Epic Fight Extra roll motion with extended i-frame (0.45s). Stores 3 charges.");
        DESCRIPTIONS.put("sword_dash", "Dash straight ahead and detonate into a blazing fire explosion, applying Burn (3s).");
        DESCRIPTIONS.put("ma_evasion", "Sidestep backward with wind aura to evade danger.");
        DESCRIPTIONS.put("ma_double_strike", "Unleash a quick 2-hit martial punch combo of fire and wind. Fire hit applies Burn (2.5s).");
        DESCRIPTIONS.put("ac_sacred_combo", "4-stage holy combo: twin mace swings, bash, and healing ground smash.");
        DESCRIPTIONS.put("bv_bloodbending", "Costs 5% HP. Kneel in a crimson siphon aura that drains nearby foes and heals you.");
        DESCRIPTIONS.put("aw_bulwark_instinct", "Brace yourself with a short defensive stance that grants Resistance III.");
        DESCRIPTIONS.put("am_mana_barrier", "Raise a mana shield (15s) that blocks 1 hit, deflects projectiles, and orbits 9 glowing rings.");
        DESCRIPTIONS.put("am_fireball", "Launch a blazing fireball straight forward that explodes on hit and applies Burn (4s).");
        DESCRIPTIONS.put("am_glacial_spikes", "Release a 5-way fan of glacial ice spikes straight ahead that pierce, Slow, and apply Frost (3s).");
        DESCRIPTIONS.put("aa_ambush", "Enter Ambush state (8s) with an emerald gale aura. All bow shots fire Awakened Arrow models (+25% dmg, +50% on first hit).");

        // ---- RARE (15) ----
        DESCRIPTIONS.put("phantom_ascent", "High agile double-jump vault with wind ring and fall protection.");
        DESCRIPTIONS.put("demolition_leap", "Rocket-leap high, dive downward, and trigger earthquake slam on landing with Knockdown Stun (0.9s).");
        DESCRIPTIONS.put("ma_agile_strike", "Lightning-fast spinning kick with cyan shockwave trail.");
        DESCRIPTIONS.put("ma_uppercut", "Rising fiery uppercut that launches enemies upward and applies Burn (3s).");
        DESCRIPTIONS.put("ac_divine_revelation", "Send a radiant golden wave forward that harms foes, inflicts Knockdown Stun (2s), and heals allies.");
        DESCRIPTIONS.put("ac_orbs_of_benediction", "Scatter 5 glowing healing orbs across the battlefield for 8s.");
        DESCRIPTIONS.put("bv_blades", "Costs 8% HP. Dual chest-high diagonal crimson slashes with 22% lifesteal.");
        DESCRIPTIONS.put("bv_needles", "Costs 8% HP. Fire a volley of flying blood needles that stick and siphon 20% HP.");
        DESCRIPTIONS.put("aw_berserkers_leap", "Sweep a rupture line, leap forward, and crash down with a heavy area slam.");
        DESCRIPTIONS.put("aw_bloodbound_barrier", "Raise a blood barrier that blocks up to five incoming hits and releases a pulse.");
        DESCRIPTIONS.put("aw_vicious_strike", "Charge a red spiritual blade, then send a long destructive rupture straight ahead.");
        DESCRIPTIONS.put("am_teleport_strike", "Blink forward in lightning, unleashing an electric burst that inflicts Knockdown Stun (2s).");
        DESCRIPTIONS.put("am_cryo_prison", "Summon an ice prison ahead that freezes foes with Frost (3s) in crystal cages and shatters for bonus damage.");
        DESCRIPTIONS.put("am_thunder_strike", "Call down a triple-layered lightning pillar 8 blocks ahead with ground crack and rubbles.");
        DESCRIPTIONS.put("aa_evasive_shot", "Back-roll with smoke flipbook while firing 3 rapid twin-arrow volleys ahead.");
        DESCRIPTIONS.put("aa_blasting_combo", "3-charge bow combo: 3 roll-dash shots; the 3rd press chains automatically into a leaping explosive arrow slam that applies Burn (3s).");

        // ---- EPIC (15) ----
        DESCRIPTIONS.put("battojutsu", "Draw and swing cleanly before unleashing crimson slash & echo impacts.");
        DESCRIPTIONS.put("grasping_spire", "Unleash 4 advancing fiery uppercut bursts straight ahead, launching enemies upward with Burn (3s).");
        DESCRIPTIONS.put("blade_rush", "Tank shield-dash: raise a golden dome shield (Resistance II + Absorption 5s) and plow through foes with Knockdown Stun (1s).");
        DESCRIPTIONS.put("ma_diving_strike", "Plunge down from above in flames, shattering the ground on impact and applying Burn (3.5s).");
        DESCRIPTIONS.put("ma_deadly_squash", "Colossal flaming slam crushing foes with heavy shockwaves, Burn (4s), and Knockdown Stun (2s).");
        DESCRIPTIONS.put("ac_cruciform_judgement", "Hurl a golden X-wave that detonates into a holy blast with Knockdown Stun (2s).");
        DESCRIPTIONS.put("ac_bell_of_absolution", "Ring a sacred bell 3 times: heal, cleanse & Knockdown Stun (1.25s), then golden shield.");
        DESCRIPTIONS.put("bv_grimoire", "Costs 12% HP. Raise your grimoire to erupt S/M/B blood spikes with 22% lifesteal.");
        DESCRIPTIONS.put("bv_scythe", "Costs 12% HP. Spin a blood scythe into a sweeping crimson reap with 25% lifesteal.");
        DESCRIPTIONS.put("aw_brutal_combo", "Unleash a single-press 5-hit weapon barrage ending in a guillotine ground slam.");
        DESCRIPTIONS.put("aw_relentless_whirlwind", "Spin relentlessly for 3 seconds surrounded by roaring rings of fire that apply Burn (2.5s).");
        DESCRIPTIONS.put("am_hailpiercer", "Pull enemies forward with frost breath, then erupt 3 piercing ice spikes in a line applying Slow & Frost (4s).");
        DESCRIPTIONS.put("am_blazing_barrage", "Open 6 fire circles firing accelerating fireballs (Burn 4s), then unleash a giant Fireblast (Burn 5s).");
        DESCRIPTIONS.put("aa_rapid_arrows", "Fire 4 rapid arrows, compress a fiery sphere, then launch 3 piercing orange arrows that apply Burn (3s).");
        DESCRIPTIONS.put("aa_volley_of_arrows", "Close rapid burst followed by a wide 5-arrow piercing fan that inflicts Knockdown Stun (2s).");

        // ---- LEGENDARY (13) ----
        DESCRIPTIONS.put("the_guillotine", "Bloodmoon overhead execute cleave (+35% below 35% HP) with Knockdown Stun (1.5s).");
        DESCRIPTIONS.put("wrathful_lighting", "Calls clean thunder strikes onto up to 3 distinct nearest enemies with Knockdown Stun (1.5s).");
        DESCRIPTIONS.put("ma_multi_strike", "Vanish into a blazing barrage of rapid fire-and-wind punches that apply Burn (2.5s / Final 4s).");
        DESCRIPTIONS.put("ac_sanctuary_beam", "Summon a giant pillar of light (7s) healing allies and inflicting Knockdown Stun (2s) on enemies.");
        DESCRIPTIONS.put("ac_divine_cathedral", "Summon a holy cross for 10s. Every 0.7s it radiates light, heals nearby allies, and grants Resistance.");
        DESCRIPTIONS.put("bv_bloodmoon_combo", "Costs 15% HP. 3-stage blood combo: cross slash, spiral thrust, and guillotine rupture (25% lifesteal).");
        DESCRIPTIONS.put("bv_vampiric_surge", "Costs 18% HP. Blood Moon ritual with bats, meteor, spikes, and 28% lifesteal nova.");
        DESCRIPTIONS.put("aw_strike_of_fury", "Charge a spiritual sword, unleash four slashes, and finish with a crater smash inflicting Knockdown Stun (2.5s).");
        DESCRIPTIONS.put("am_meteor_of_doom", "Levitate and charge a giant meteor overhead, hurling it down into a burning cross crater (Burn 5s / Ground 3s).");
        DESCRIPTIONS.put("am_thunder_storm", "Levitate and charge a raging storm (1.4s), then unleash 21 random Thunder Strikes all around you with Knockdown Stun (0.8s / Finale 2.5s).");
        DESCRIPTIONS.put("aa_piercing_skyfall", "Fire skyward arrows that rain down 24 piercing shafts along a 36-block path ahead.");
        DESCRIPTIONS.put("aa_shot_of_destruction", "Charge a colossal green gale arrow that blasts a piercing beam with Knockdown Stun (2s) and carves erupting rubble.");
    }

    static {
        // ==================== COMMON (Tier 1 — 1 pt) ====================
        regCharged("step", "Step", Tier.COMMON, 8, 30, 3, () -> Animations.BIPED_STEP_FORWARD);
        regCharged("roll", "Roll", Tier.COMMON, 10, 30, 3, () -> Animations.BIPED_ROLL_FORWARD);
        reg("sword_dash", "Lunge Slash", Tier.COMMON, 15, 60, () -> Animations.SWORD_DASH);
        reg("ma_evasion", "Evasion", Tier.COMMON, 12, 120, () -> Animations.BIPED_STEP_BACKWARD);
        regChain("ma_double_strike", "Double Strike", Tier.COMMON, 16, 90,
                List.of(() -> Animations.FIST_AUTO1, () -> Animations.FIST_AUTO2));
        regChain("ac_sacred_combo", "Sacred Combo", Tier.COMMON, 16, 100,
                List.of(() -> Animations.SWORD_AUTO1, () -> Animations.SWORD_AUTO2, () -> Animations.SWORD_AUTO3));
        reg("bv_bloodbending", "Bloodbending", Tier.COMMON, 0, 100, () -> Animations.BIPED_KNEEL);
        reg("aw_bulwark_instinct", "Bulwark Instinct", Tier.COMMON, 12, 200, () -> Animations.BIPED_STEP_BACKWARD);
        reg("am_mana_barrier", "Mana Barrier", Tier.COMMON, 20, 200, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_fireball", "Fireball", Tier.COMMON, 14, 30, () -> Animations.SPEAR_ONEHAND_AUTO);
        reg("am_glacial_spikes", "Glacial Spikes", Tier.COMMON, 18, 60, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_ambush", "Ambush", Tier.COMMON, 10, 320, () -> Animations.BIPED_BOW_AIM);

        // ==================== RARE (Tier 2 — 2 pts) ====================
        reg("phantom_ascent", "Phantom Ascent", Tier.RARE, 20, 100, () -> Animations.BIPED_PHANTOM_ASCENT_FORWARD);
        reg("demolition_leap", "Demolition Leap", Tier.RARE, 24, 120, () -> Animations.BIPED_DEMOLITION_LEAP);
        reg("ma_agile_strike", "Agile Strike", Tier.RARE, 20, 120, () -> Animations.FIST_DASH);
        reg("ma_uppercut", "Uppercut", Tier.RARE, 22, 140, () -> Animations.FIST_AIR_SLASH);
        reg("ac_divine_revelation", "Divine Revelation", Tier.RARE, 22, 140, () -> Animations.SPEAR_ONEHAND_AUTO);
        reg("ac_orbs_of_benediction", "Orbs of Benediction", Tier.RARE, 24, 180, () -> Animations.BIPED_STEP_FORWARD);
        reg("bv_blades", "Bloodborne Blades", Tier.RARE, 0, 110, () -> Animations.DAGGER_DUAL_DASH);
        reg("bv_needles", "Bloodborne Needles", Tier.RARE, 0, 130, () -> Animations.DAGGER_AUTO1);
        reg("aw_berserkers_leap", "Berserker's Leap", Tier.RARE, 22, 160, () -> Animations.GREATSWORD_DASH);
        reg("aw_bloodbound_barrier", "Bloodbound Barrier", Tier.RARE, 24, 220, () -> Animations.BIPED_HOLD_GREATSWORD);
        reg("aw_vicious_strike", "Vicious Strike", Tier.RARE, 24, 180, () -> Animations.GREATSWORD_AUTO2);
        reg("am_teleport_strike", "Teleport Strike", Tier.RARE, 24, 130, () -> Animations.BIPED_STEP_FORWARD);
        reg("am_cryo_prison", "Cryo Prison", Tier.RARE, 28, 180, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_thunder_strike", "Thunder Strike", Tier.RARE, 22, 100, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_evasive_shot", "Evasive Shot", Tier.RARE, 18, 120, () -> EFBowAnimations.BOW_AUTO1);
        regCharged("aa_blasting_combo", "Blasting Combo", Tier.RARE, 20, 100, 3, () -> EFBowAnimations.BOW_AUTO1);

        // ==================== EPIC (Tier 3 — CD x1.5) ====================
        reg("battojutsu", "Battojutsu", Tier.EPIC, 32, 270, () -> Animations.BATTOJUTSU);
        // Full authentic multi-stage Epic Fight follow-up combos!
        regChain("grasping_spire", "Rising Rush", Tier.EPIC, 30, 255,
                List.of(() -> Animations.FIST_AIR_SLASH, () -> Animations.FIST_AUTO2));
        reg("blade_rush", "Vanguard Charge", Tier.EPIC, 32, 300, () -> Animations.SWORD_DASH);
        reg("ma_diving_strike", "Diving Strike", Tier.EPIC, 28, 255, () -> Animations.GREATSWORD_AIR_SLASH);
        reg("ma_deadly_squash", "Deadly Squash", Tier.EPIC, 34, 330, () -> Animations.THE_GUILLOTINE);
        reg("ac_cruciform_judgement", "Cruciform Judgement", Tier.EPIC, 32, 300, () -> Animations.THE_GUILLOTINE);
        reg("ac_bell_of_absolution", "Bell of Absolution", Tier.EPIC, 34, 360, () -> Animations.STEEL_WHIRLWIND);
        reg("bv_grimoire", "Bloodborne Grimoire", Tier.EPIC, 0, 300, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("bv_scythe", "Bloodborne Scythe", Tier.EPIC, 0, 315, () -> Animations.SWEEPING_EDGE);
        regChain("aw_brutal_combo", "Brutal Combo", Tier.EPIC, 30, 225,
                List.of(() -> Animations.GREATSWORD_AUTO1, () -> Animations.GREATSWORD_AUTO2, () -> Animations.GREATSWORD_DASH,
                        () -> Animations.STEEL_WHIRLWIND, () -> Animations.GREATSWORD_AIR_SLASH));
        reg("aw_relentless_whirlwind", "Relentless Whirlwind", Tier.EPIC, 32, 285, () -> Animations.STEEL_WHIRLWIND);
        reg("am_hailpiercer", "Hailpiercer", Tier.EPIC, 34, 330, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_blazing_barrage", "Blazing Barrage", Tier.EPIC, 38, 390, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_rapid_arrows", "Rapid Arrows", Tier.EPIC, 26, 270, () -> EFBowAnimations.BOW_AUTO1);
        reg("aa_volley_of_arrows", "Volley of Arrows", Tier.EPIC, 28, 300, () -> EFBowAnimations.BOW_AUTO1);

        // ==================== LEGENDARY (Tier 4 — CD x2.0) ====================
        reg("the_guillotine", "The Guillotine", Tier.LEGENDARY, 42, 520, () -> Animations.THE_GUILLOTINE);
        reg("wrathful_lighting", "Wrathful Lightning", Tier.LEGENDARY, 50, 680, () -> Animations.SWORD_AUTO3);
        regChain("ma_multi_strike", "Multi Strike", Tier.LEGENDARY, 46, 600,
                List.of(() -> Animations.FIST_AUTO1, () -> Animations.FIST_AUTO2, () -> Animations.FIST_AUTO3));
        reg("ac_sanctuary_beam", "Sanctuary Beam", Tier.LEGENDARY, 44, 560, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("ac_divine_cathedral", "Divine Cathedral", Tier.LEGENDARY, 52, 720, () -> Animations.TSUNAMI);
        regChain("bv_bloodmoon_combo", "Bloodmoon Combo", Tier.LEGENDARY, 0, 480,
                List.of(() -> Animations.BLADE_RUSH_COMBO1, () -> Animations.BLADE_RUSH_COMBO2, () -> Animations.BLADE_RUSH_COMBO3));
        reg("bv_vampiric_surge", "Vampiric Surge", Tier.LEGENDARY, 0, 680, () -> Animations.THE_GUILLOTINE);
        reg("aw_strike_of_fury", "Strike of Fury", Tier.LEGENDARY, 48, 720, () -> Animations.THE_GUILLOTINE);
        reg("am_meteor_of_doom", "Meteor of Doom", Tier.LEGENDARY, 52, 720, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_thunder_storm", "Thunder Storm", Tier.LEGENDARY, 58, 800, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_piercing_skyfall", "Piercing Skyfall", Tier.LEGENDARY, 36, 520, () -> EFBowAnimations.BOW_AUTO1);
        reg("aa_shot_of_destruction", "Shot of Destruction", Tier.LEGENDARY, 45, 640, () -> Animations.BIPED_BOW_AIM);
    }

    private ActiveSkillCatalog() {}

    private static void reg(String id, String name, Tier tier, int mana, int cdTicks, Supplier<AnimationAccessor<? extends StaticAnimation>> anim) {
        regChain(id, name, tier, mana, cdTicks, 1, List.of(anim));
    }

    private static void regCharged(String id, String name, Tier tier, int mana, int cdPerChargeTicks, int maxCharges, Supplier<AnimationAccessor<? extends StaticAnimation>> anim) {
        regChain(id, name, tier, mana, cdPerChargeTicks, maxCharges, List.of(anim));
    }

    private static void regChain(String id, String name, Tier tier, int mana, int cdTicks, List<Supplier<AnimationAccessor<? extends StaticAnimation>>> chain) {
        regChain(id, name, tier, mana, cdTicks, 1, chain);
    }

    private static void regChain(String id, String name, Tier tier, int mana, int cdTicks, int maxCharges, List<Supplier<AnimationAccessor<? extends StaticAnimation>>> chain) {
        ENTRIES.put(id, new Entry(id, name, tier, mana, cdTicks, Math.max(1, maxCharges), EpicFightMod.identifier("textures/gui/skills/" + id + ".png"), chain));
    }

    public static Entry get(String id) {
        return id == null || id.isEmpty() ? null : ENTRIES.get(id);
    }

    public static final int MAX_SKILL_LEVEL = 5;
    public static final int[] RANK_POINT_REQ = { 0, 0, 2, 6, 12 }; // index 1..4

    public enum SkillLine {
        SHARED("Base", 0xFFD9C08C),
        WARRIOR("Warrior", 0xFFE86A4A),
        MARTIAL("Martial", 0xFFF4A261),
        CLERIC("Cleric", 0xFFFFD166),
        VAMPIRE("Vampire", 0xFFDC3545),
        MAGE("Mage", 0xFF4DABF7),
        ARCHER("Archer", 0xFF52B788);

        private final String displayName;
        private final int color;

        SkillLine(String displayName, int color) {
            this.displayName = displayName;
            this.color = color;
        }

        public String getDisplayName() {
            return this.displayName;
        }

        public int getColor() {
            return this.color;
        }
    }

    public static final SkillLine[] CLASS_LINES = {
            SkillLine.WARRIOR, SkillLine.MARTIAL, SkillLine.CLERIC,
            SkillLine.VAMPIRE, SkillLine.MAGE, SkillLine.ARCHER
    };

    private static final Map<String, SkillLine> SKILL_LINE = new LinkedHashMap<>();
    private static final Map<String, Integer> SKILL_RANK = new LinkedHashMap<>();

    static {
        // Shared Rank I base (visible & shared across all 6 class lines)
        assign("step", SkillLine.SHARED, 1);
        assign("roll", SkillLine.SHARED, 1);

        // Warrior (11)
        assign("aw_bulwark_instinct", SkillLine.WARRIOR, 1);
        assign("sword_dash", SkillLine.WARRIOR, 1);
        assign("aw_berserkers_leap", SkillLine.WARRIOR, 2);
        assign("aw_bloodbound_barrier", SkillLine.WARRIOR, 2);
        assign("aw_vicious_strike", SkillLine.WARRIOR, 2);
        assign("demolition_leap", SkillLine.WARRIOR, 2);
        assign("aw_brutal_combo", SkillLine.WARRIOR, 3);
        assign("aw_relentless_whirlwind", SkillLine.WARRIOR, 3);
        assign("blade_rush", SkillLine.WARRIOR, 3);
        assign("aw_strike_of_fury", SkillLine.WARRIOR, 4);
        assign("the_guillotine", SkillLine.WARRIOR, 4);

        // Martial Artist (9)
        assign("ma_evasion", SkillLine.MARTIAL, 1);
        assign("ma_double_strike", SkillLine.MARTIAL, 1);
        assign("ma_agile_strike", SkillLine.MARTIAL, 2);
        assign("ma_uppercut", SkillLine.MARTIAL, 2);
        assign("phantom_ascent", SkillLine.MARTIAL, 2);
        assign("ma_diving_strike", SkillLine.MARTIAL, 3);
        assign("ma_deadly_squash", SkillLine.MARTIAL, 3);
        assign("grasping_spire", SkillLine.MARTIAL, 3);
        assign("ma_multi_strike", SkillLine.MARTIAL, 4);

        // Cleric (7)
        assign("ac_sacred_combo", SkillLine.CLERIC, 1);
        assign("ac_divine_revelation", SkillLine.CLERIC, 2);
        assign("ac_orbs_of_benediction", SkillLine.CLERIC, 2);
        assign("ac_cruciform_judgement", SkillLine.CLERIC, 3);
        assign("ac_bell_of_absolution", SkillLine.CLERIC, 3);
        assign("ac_sanctuary_beam", SkillLine.CLERIC, 4);
        assign("ac_divine_cathedral", SkillLine.CLERIC, 4);

        // Vampire (8)
        assign("bv_bloodbending", SkillLine.VAMPIRE, 1);
        assign("bv_blades", SkillLine.VAMPIRE, 2);
        assign("bv_needles", SkillLine.VAMPIRE, 2);
        assign("bv_grimoire", SkillLine.VAMPIRE, 3);
        assign("bv_scythe", SkillLine.VAMPIRE, 3);
        assign("battojutsu", SkillLine.VAMPIRE, 3);
        assign("bv_bloodmoon_combo", SkillLine.VAMPIRE, 4);
        assign("bv_vampiric_surge", SkillLine.VAMPIRE, 4);

        // Mage (11)
        assign("am_mana_barrier", SkillLine.MAGE, 1);
        assign("am_fireball", SkillLine.MAGE, 1);
        assign("am_glacial_spikes", SkillLine.MAGE, 1);
        assign("am_teleport_strike", SkillLine.MAGE, 2);
        assign("am_cryo_prison", SkillLine.MAGE, 2);
        assign("am_thunder_strike", SkillLine.MAGE, 2);
        assign("am_hailpiercer", SkillLine.MAGE, 3);
        assign("am_blazing_barrage", SkillLine.MAGE, 3);
        assign("am_meteor_of_doom", SkillLine.MAGE, 4);
        assign("am_thunder_storm", SkillLine.MAGE, 4);
        assign("wrathful_lighting", SkillLine.MAGE, 4);

        // Archer (7)
        assign("aa_ambush", SkillLine.ARCHER, 1);
        assign("aa_evasive_shot", SkillLine.ARCHER, 2);
        assign("aa_blasting_combo", SkillLine.ARCHER, 2);
        assign("aa_rapid_arrows", SkillLine.ARCHER, 3);
        assign("aa_volley_of_arrows", SkillLine.ARCHER, 3);
        assign("aa_piercing_skyfall", SkillLine.ARCHER, 4);
        assign("aa_shot_of_destruction", SkillLine.ARCHER, 4);
    }

    private static void assign(String id, SkillLine line, int rank) {
        SKILL_LINE.put(id, line);
        SKILL_RANK.put(id, rank);
    }

    public static SkillLine lineOf(String skillId) {
        return SKILL_LINE.getOrDefault(skillId, SkillLine.WARRIOR);
    }

    public static int rankOf(String skillId) {
        return SKILL_RANK.getOrDefault(skillId, 1);
    }

    public static List<Entry> getSkillsInLine(SkillLine line, int rank) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : ENTRIES.values()) {
            if (lineOf(e.id()) == line && rankOf(e.id()) == rank) {
                out.add(e);
            }
        }
        return out;
    }

    public static List<Entry> allOrdered() {
        return new ArrayList<>(ENTRIES.values());
    }

    public static Map<String, Entry> all() {
        return Collections.unmodifiableMap(ENTRIES);
    }
}
