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

        /** Cooldown after Cooldown Reduction from the passive tree (0.18 = -18%). */
        public int cooldownTicks(double cooldownReduction) {
            return Math.max(1, (int) Math.round(this.cooldownTicks * (1.0D - Math.max(0.0D, Math.min(0.9D, cooldownReduction)))));
        }

        public int fullLockoutTicks(double cooldownReduction) {
            return this.cooldownTicks(cooldownReduction) * Math.max(1, this.maxCharges);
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
        DESCRIPTIONS.put("step", "Quick directional dash with brief evasion. Stores up to 3 charges.");
        DESCRIPTIONS.put("roll", "Tumble forward to dodge incoming attacks. Stores up to 3 charges.");
        DESCRIPTIONS.put("fist_dash", "Surge forward and strike with a rapid bare-handed lunge.");
        DESCRIPTIONS.put("tool_dash", "Close the gap quickly with a swinging utility rush.");
        DESCRIPTIONS.put("dagger_dash", "Dart ahead for a swift piercing dagger strike.");
        DESCRIPTIONS.put("sword_dash", "Lunge forward with a clean horizontal blade slash.");
        DESCRIPTIONS.put("axe_dash", "Charge ahead and deliver a heavy chopping axe blow.");
        DESCRIPTIONS.put("spear_dash", "Dash forward into an extended piercing spear thrust.");
        DESCRIPTIONS.put("ma_evasion", "Sidestep backward with wind aura to evade danger.");
        DESCRIPTIONS.put("ma_double_strike", "Unleash a quick 2-hit martial punch combo of fire and wind.");
        DESCRIPTIONS.put("ac_sacred_combo", "4-stage holy combo: twin mace swings, bash, and healing ground smash.");
        DESCRIPTIONS.put("bv_bloodbending", "Costs 5% HP. Kneel in a crimson siphon aura that drains nearby foes and heals you.");
        DESCRIPTIONS.put("aw_bulwark_instinct", "Brace yourself with a short defensive stance that grants Resistance III.");
        DESCRIPTIONS.put("am_mana_barrier", "Raise a mana shield (15s) that blocks 1 hit, deflects projectiles, and orbits 9 glowing rings.");
        DESCRIPTIONS.put("am_fireball", "Launch a blazing fireball straight forward that explodes on hit and applies Burn (4s).");
        DESCRIPTIONS.put("am_glacial_spikes", "Release a 5-way fan of glacial ice spikes straight ahead that pierce and Slow foes.");
        DESCRIPTIONS.put("aa_ambush", "Enter Ambush state (8s) with an emerald gale aura. All bow shots fire Awakened Arrow models (+25% dmg, +50% on first hit).");

        // ---- RARE (18) ----
        DESCRIPTIONS.put("dagger_dual_dash", "Blink forward slicing enemies with twin crossing daggers.");
        DESCRIPTIONS.put("sword_dual_dash", "Rush ahead executing a fluid dual-sword scissor cut.");
        DESCRIPTIONS.put("longsword_dash", "Step in with a wide sweeping longsword cleave.");
        DESCRIPTIONS.put("tachi_dash", "Slide forward into a graceful diagonal tachi slash.");
        DESCRIPTIONS.put("uchigatana_dash", "Dash straight through foes with a razor-sharp katana draw.");
        DESCRIPTIONS.put("uchigatana_sheathing_dash", "Flash forward from the sheath for a lethal iaijutsu cut.");
        DESCRIPTIONS.put("battojutsu_dash", "High-speed unsheathing dash that cuts everything in your path.");
        DESCRIPTIONS.put("greatsword_dash", "Sprint ahead and slam your greatsword into the ground.");
        DESCRIPTIONS.put("sharp_stab", "Precision thrust targeting weak points for crisp pierce damage.");
        DESCRIPTIONS.put("relentless_combo", "Flurry of swift consecutive slashes that keep foes staggered.");
        DESCRIPTIONS.put("phantom_ascent", "Vault high into the air with an agile phantom double-jump.");
        DESCRIPTIONS.put("demolition_leap", "Launch skyward and crash down, shattering the earth.");
        DESCRIPTIONS.put("ma_agile_strike", "Lightning-fast spinning kick with cyan shockwave trail.");
        DESCRIPTIONS.put("ma_uppercut", "Rising fiery uppercut that launches enemies upward.");
        DESCRIPTIONS.put("ac_divine_revelation", "Send a radiant golden wave forward that harms foes and heals allies.");
        DESCRIPTIONS.put("ac_orbs_of_benediction", "Scatter 5 glowing healing orbs across the battlefield for 8s.");
        DESCRIPTIONS.put("bv_blades", "Costs 8% HP. Dual chest-high diagonal crimson slashes with 35% lifesteal.");
        DESCRIPTIONS.put("bv_needles", "Costs 8% HP. Fire a volley of flying blood needles that stick and siphon 30% HP.");
        DESCRIPTIONS.put("aw_berserkers_leap", "Sweep a rupture line, leap forward, and crash down with a heavy area slam.");
        DESCRIPTIONS.put("aw_bloodbound_barrier", "Raise a blood barrier that blocks up to five incoming hits and releases a pulse.");
        DESCRIPTIONS.put("aw_vicious_strike", "Charge a red spiritual blade, then send a long destructive rupture straight ahead.");
        DESCRIPTIONS.put("am_teleport_strike", "Blink forward in lightning, unleashing an electric burst that inflicts Long Stun (2s).");
        DESCRIPTIONS.put("am_cryo_prison", "Summon an ice prison ahead that freezes foes in crystal cages and shatters for bonus damage.");
        DESCRIPTIONS.put("am_thunder_strike", "Call down a triple-layered lightning pillar 8 blocks ahead with ground crack and rubbles.");
        DESCRIPTIONS.put("aa_evasive_shot", "Back-roll with smoke flipbook while firing 3 rapid twin-arrow volleys ahead.");
        DESCRIPTIONS.put("aa_blasting_combo", "4-stage bow combo: 3 roll-dash shots, ending with a leaping explosive arrow slam.");

        // ---- EPIC (16) ----
        DESCRIPTIONS.put("sweeping_edge", "Wide circular cleave hitting all enemies around the front arc.");
        DESCRIPTIONS.put("dancing_edge", "Acrobatic spinning blade dance striking nearby targets.");
        DESCRIPTIONS.put("heartpiercer", "Focused lethal thrust aimed straight through armor.");
        DESCRIPTIONS.put("steel_whirlwind", "Whirl continuously like a cyclone of steel slashing nearby foes.");
        DESCRIPTIONS.put("battojutsu", "Instantaneous draw-cut releasing a delayed razor slash.");
        DESCRIPTIONS.put("grasping_spire", "2-hit spear thrust that pulls foes in and pierces deeply.");
        DESCRIPTIONS.put("eviscerate", "2-hit brutal dagger rend designed to tear open stunned enemies.");
        DESCRIPTIONS.put("rushing_tempo", "3-hit accelerating strike sequence building relentless momentum.");
        DESCRIPTIONS.put("liechtenauer", "3-hit classical longsword guard-and-counter fencing chain.");
        DESCRIPTIONS.put("blade_rush", "3-hit high-speed dashing barrage slashing back and forth.");
        DESCRIPTIONS.put("ma_diving_strike", "Plunge down from above in flames, shattering the ground on impact.");
        DESCRIPTIONS.put("ma_deadly_squash", "Colossal flaming slam crushing foes with heavy shockwaves.");
        DESCRIPTIONS.put("ac_cruciform_judgement", "Hurl a golden X-wave that detonates into a stunning holy blast.");
        DESCRIPTIONS.put("ac_bell_of_absolution", "Ring a sacred bell 3 times: heal, cleanse & slow, then golden shield.");
        DESCRIPTIONS.put("bv_grimoire", "Costs 12% HP. Raise your grimoire to erupt S/M/B blood spikes with 35% lifesteal.");
        DESCRIPTIONS.put("bv_scythe", "Costs 12% HP. Spin a blood scythe into a sweeping crimson reap with 40% lifesteal.");
        DESCRIPTIONS.put("aw_brutal_combo", "Unleash a single-press 5-hit weapon barrage ending in a guillotine ground slam.");
        DESCRIPTIONS.put("aw_relentless_whirlwind", "Spin relentlessly for 3 seconds surrounded by roaring rings of fire.");
        DESCRIPTIONS.put("am_hailpiercer", "Pull enemies forward with frost breath, then erupt 3 piercing ice spikes in a line.");
        DESCRIPTIONS.put("am_blazing_barrage", "Open 6 fire circles firing accelerating fireballs, then unleash a giant Fireblast.");
        DESCRIPTIONS.put("aa_rapid_arrows", "Fire 4 rapid arrows, compress a fiery sphere, then launch 3 piercing orange arrows.");
        DESCRIPTIONS.put("aa_volley_of_arrows", "Close rapid burst followed by a wide 5-arrow piercing fan that inflicts Long Stun (2s).");

        // ---- LEGENDARY (9) ----
        DESCRIPTIONS.put("the_guillotine", "Colossal overhead execution cleave with devastating stagger.");
        DESCRIPTIONS.put("meteor_slam", "Instant crushing meteor impact fracturing terrain around you.");
        DESCRIPTIONS.put("tsunami", "Surge forward unleashing a sweeping wave that knocks foes away.");
        DESCRIPTIONS.put("wrathful_lighting", "Call down crackling storm energy to obliterate surrounding foes.");
        DESCRIPTIONS.put("ma_multi_strike", "Vanish into a blazing barrage of rapid fire-and-wind punches.");
        DESCRIPTIONS.put("ac_sanctuary_beam", "Summon a giant pillar of light (7s) healing allies and slowing enemies.");
        DESCRIPTIONS.put("ac_divine_cathedral", "Summon a holy cross for 10s. Every 0.7s it radiates light, heals nearby allies, and grants Resistance.");
        DESCRIPTIONS.put("bv_bloodmoon_combo", "Costs 15% HP. 3-stage blood combo: cross slash, spiral thrust, and guillotine rupture (40% lifesteal).");
        DESCRIPTIONS.put("bv_vampiric_surge", "Costs 18% HP. Blood Moon ritual with bats, meteor, spikes, and 50% lifesteal nova.");
        DESCRIPTIONS.put("aw_strike_of_fury", "Charge a spiritual sword, unleash four slashes, and finish with a devastating crater smash.");
        DESCRIPTIONS.put("am_meteor_of_doom", "Levitate and charge a giant meteor overhead, hurling it down into a burning cross crater.");
        DESCRIPTIONS.put("am_thunder_storm", "Levitate and charge a raging storm (1.4s), then unleash 21 random Thunder Strikes all around you that shock and Stun foes.");
        DESCRIPTIONS.put("aa_piercing_skyfall", "Fire skyward arrows that rain down 24 piercing shafts along a 36-block path ahead.");
        DESCRIPTIONS.put("aa_shot_of_destruction", "Charge a colossal green gale arrow that blasts a piercing beam and carves erupting rubble.");
    }

    static {
        // ==================== COMMON (Tier 1 — 1 pt) ====================
        regCharged("step", "Step", Tier.COMMON, 8, 30, 3, () -> Animations.BIPED_STEP_FORWARD);
        regCharged("roll", "Roll", Tier.COMMON, 10, 30, 3, () -> Animations.BIPED_ROLL_FORWARD);
        reg("fist_dash", "Fist Dash", Tier.COMMON, 12, 50, () -> Animations.FIST_DASH);
        reg("tool_dash", "Tool Dash", Tier.COMMON, 12, 56, () -> Animations.TOOL_DASH);
        reg("dagger_dash", "Dagger Dash", Tier.COMMON, 14, 54, () -> Animations.DAGGER_DASH);
        reg("sword_dash", "Sword Dash", Tier.COMMON, 15, 62, () -> Animations.SWORD_DASH);
        reg("axe_dash", "Axe Dash", Tier.COMMON, 16, 70, () -> Animations.AXE_DASH);
        reg("spear_dash", "Spear Dash", Tier.COMMON, 15, 66, () -> Animations.SPEAR_DASH);
        reg("ma_evasion", "Evasion", Tier.COMMON, 12, 120, () -> Animations.BIPED_STEP_BACKWARD);
        regChain("ma_double_strike", "Double Strike", Tier.COMMON, 16, 90,
                List.of(() -> Animations.FIST_AUTO1, () -> Animations.FIST_AUTO2));
        regChain("ac_sacred_combo", "Sacred Combo", Tier.COMMON, 16, 100,
                List.of(() -> Animations.SWORD_AUTO1, () -> Animations.SWORD_AUTO2, () -> Animations.SWORD_AUTO3));
        reg("bv_bloodbending", "Bloodbending", Tier.COMMON, 0, 100, () -> Animations.BIPED_KNEEL);
        reg("aw_bulwark_instinct", "Bulwark Instinct", Tier.COMMON, 12, 200, () -> Animations.BIPED_STEP_BACKWARD);
        reg("am_mana_barrier", "Mana Barrier", Tier.COMMON, 20, 200, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_fireball", "Fireball", Tier.COMMON, 14, 32, () -> Animations.SPEAR_ONEHAND_AUTO);
        reg("am_glacial_spikes", "Glacial Spikes", Tier.COMMON, 18, 60, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_ambush", "Ambush", Tier.COMMON, 10, 320, () -> Animations.BIPED_BOW_AIM);

        // ==================== RARE (Tier 2 — 2 pts) ====================
        reg("dagger_dual_dash", "Dual Dagger Dash", Tier.RARE, 18, 72, () -> Animations.DAGGER_DUAL_DASH);
        reg("sword_dual_dash", "Dual Sword Dash", Tier.RARE, 20, 80, () -> Animations.SWORD_DUAL_DASH);
        reg("longsword_dash", "Longsword Dash", Tier.RARE, 20, 84, () -> Animations.LONGSWORD_DASH);
        reg("tachi_dash", "Tachi Dash", Tier.RARE, 20, 82, () -> Animations.TACHI_DASH);
        reg("uchigatana_dash", "Uchigatana Dash", Tier.RARE, 22, 86, () -> Animations.UCHIGATANA_DASH);
        reg("uchigatana_sheathing_dash", "Iai Dash", Tier.RARE, 24, 96, () -> Animations.UCHIGATANA_SHEATHING_DASH);
        reg("battojutsu_dash", "Battojutsu Dash", Tier.RARE, 24, 100, () -> Animations.BATTOJUTSU_DASH);
        reg("greatsword_dash", "Greatsword Slam", Tier.RARE, 25, 110, () -> Animations.GREATSWORD_DASH);
        reg("sharp_stab", "Sharp Stab", Tier.RARE, 18, 90, () -> Animations.SHARP_STAB);
        reg("relentless_combo", "Relentless Combo", Tier.RARE, 22, 116, () -> Animations.RELENTLESS_COMBO);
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
        reg("aa_blasting_combo", "Blasting Combo", Tier.RARE, 20, 100, () -> EFBowAnimations.BOW_AUTO1);

        // ==================== EPIC (Tier 3 — 3 pts) ====================
        reg("sweeping_edge", "Sweeping Edge", Tier.EPIC, 28, 140, () -> Animations.SWEEPING_EDGE);
        reg("dancing_edge", "Dancing Edge", Tier.EPIC, 30, 150, () -> Animations.DANCING_EDGE);
        reg("heartpiercer", "Heartpiercer", Tier.EPIC, 30, 160, () -> Animations.HEARTPIERCER);
        reg("steel_whirlwind", "Steel Whirlwind", Tier.EPIC, 32, 176, () -> Animations.STEEL_WHIRLWIND);
        reg("battojutsu", "Battojutsu", Tier.EPIC, 32, 180, () -> Animations.BATTOJUTSU);
        // Full authentic multi-stage Epic Fight follow-up combos!
        regChain("grasping_spire", "Grasping Spire", Tier.EPIC, 30, 170,
                List.of(() -> Animations.GRASPING_SPIRAL_FIRST, () -> Animations.GRASPING_SPIRAL_SECOND));
        regChain("eviscerate", "Eviscerate", Tier.EPIC, 32, 184,
                List.of(() -> Animations.EVISCERATE_FIRST, () -> Animations.EVISCERATE_SECOND));
        regChain("rushing_tempo", "Rushing Tempo", Tier.EPIC, 34, 200,
                List.of(() -> Animations.RUSHING_TEMPO1, () -> Animations.RUSHING_TEMPO2, () -> Animations.RUSHING_TEMPO3));
        regChain("liechtenauer", "Liechtenauer", Tier.EPIC, 34, 210,
                List.of(() -> Animations.LONGSWORD_LIECHTENAUER_AUTO1, () -> Animations.LONGSWORD_LIECHTENAUER_AUTO2, () -> Animations.LONGSWORD_LIECHTENAUER_AUTO3));
        regChain("blade_rush", "Blade Rush", Tier.EPIC, 36, 220,
                List.of(() -> Animations.BLADE_RUSH_COMBO1, () -> Animations.BLADE_RUSH_COMBO2, () -> Animations.BLADE_RUSH_COMBO3));
        reg("ma_diving_strike", "Diving Strike", Tier.EPIC, 28, 170, () -> Animations.GREATSWORD_AIR_SLASH);
        reg("ma_deadly_squash", "Deadly Squash", Tier.EPIC, 34, 220, () -> Animations.THE_GUILLOTINE);
        reg("ac_cruciform_judgement", "Cruciform Judgement", Tier.EPIC, 32, 200, () -> Animations.THE_GUILLOTINE);
        reg("ac_bell_of_absolution", "Bell of Absolution", Tier.EPIC, 34, 240, () -> Animations.STEEL_WHIRLWIND);
        reg("bv_grimoire", "Bloodborne Grimoire", Tier.EPIC, 0, 200, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("bv_scythe", "Bloodborne Scythe", Tier.EPIC, 0, 210, () -> Animations.SWEEPING_EDGE);
        regChain("aw_brutal_combo", "Brutal Combo", Tier.EPIC, 30, 150,
                List.of(() -> Animations.GREATSWORD_AUTO1, () -> Animations.GREATSWORD_AUTO2, () -> Animations.GREATSWORD_DASH,
                        () -> Animations.STEEL_WHIRLWIND, () -> Animations.GREATSWORD_AIR_SLASH));
        reg("aw_relentless_whirlwind", "Relentless Whirlwind", Tier.EPIC, 32, 190, () -> Animations.STEEL_WHIRLWIND);
        reg("am_hailpiercer", "Hailpiercer", Tier.EPIC, 34, 220, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_blazing_barrage", "Blazing Barrage", Tier.EPIC, 38, 260, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_rapid_arrows", "Rapid Arrows", Tier.EPIC, 26, 180, () -> EFBowAnimations.BOW_AUTO1);
        reg("aa_volley_of_arrows", "Volley of Arrows", Tier.EPIC, 28, 200, () -> EFBowAnimations.BOW_AUTO1);

        // ==================== LEGENDARY (Tier 4 — 4 pts) ====================
        reg("the_guillotine", "The Guillotine", Tier.LEGENDARY, 42, 260, () -> Animations.THE_GUILLOTINE);
        reg("meteor_slam", "Meteor Slam", Tier.LEGENDARY, 44, 280, () -> Animations.METEOR_SLAM);
        reg("tsunami", "Tsunami", Tier.LEGENDARY, 46, 300, () -> Animations.TSUNAMI);
        reg("wrathful_lighting", "Wrathful Lighting", Tier.LEGENDARY, 50, 340, () -> Animations.WRATHFUL_LIGHTING);
        regChain("ma_multi_strike", "Multi Strike", Tier.LEGENDARY, 46, 300,
                List.of(() -> Animations.FIST_AUTO1, () -> Animations.FIST_AUTO2, () -> Animations.FIST_AUTO3));
        reg("ac_sanctuary_beam", "Sanctuary Beam", Tier.LEGENDARY, 44, 280, () -> Animations.WRATHFUL_LIGHTING);
        reg("ac_divine_cathedral", "Divine Cathedral", Tier.LEGENDARY, 52, 360, () -> Animations.TSUNAMI);
        regChain("bv_bloodmoon_combo", "Bloodmoon Combo", Tier.LEGENDARY, 0, 240,
                List.of(() -> Animations.BLADE_RUSH_COMBO1, () -> Animations.BLADE_RUSH_COMBO2, () -> Animations.BLADE_RUSH_COMBO3));
        reg("bv_vampiric_surge", "Vampiric Surge", Tier.LEGENDARY, 0, 340, () -> Animations.THE_GUILLOTINE);
        reg("aw_strike_of_fury", "Strike of Fury", Tier.LEGENDARY, 48, 360, () -> Animations.THE_GUILLOTINE);
        reg("am_meteor_of_doom", "Meteor of Doom", Tier.LEGENDARY, 52, 360, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("am_thunder_storm", "Thunder Storm", Tier.LEGENDARY, 58, 400, () -> Animations.BIPED_HOLD_MAP_TWOHAND);
        reg("aa_piercing_skyfall", "Piercing Skyfall", Tier.LEGENDARY, 36, 260, () -> EFBowAnimations.BOW_AUTO1);
        reg("aa_shot_of_destruction", "Shot of Destruction", Tier.LEGENDARY, 45, 320, () -> Animations.BIPED_BOW_AIM);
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

    public static List<Entry> allOrdered() {
        return new ArrayList<>(ENTRIES.values());
    }

    public static Map<String, Entry> all() {
        return Collections.unmodifiableMap(ENTRIES);
    }
}
