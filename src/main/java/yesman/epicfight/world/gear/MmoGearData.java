package yesman.epicfight.world.gear;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.item.AccessoryItem;
import yesman.epicfight.world.item.DaggerItem;
import yesman.epicfight.world.item.GloveItem;
import yesman.epicfight.world.item.GreatswordItem;
import yesman.epicfight.world.item.WeaponItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Core PoE-style MMO Gear system:
 * - Weapon Min-Max base damage ranges (spread depends on weapon class).
 * - Unidentified state on ALL equippable gear (Weapons, Shields, Armor, Accessories)
 *   unless explicitly identified via Identify Scroll (or admin /mmo give ... identified).
 * - Random Affix rolling scaled by Rarity (COMMON 1-2, UNCOMMON 2-3, RARE 3-4, EPIC 4-5)
 *   with every minimum value strictly >= 1.
 * - Permanent "Identified by <PlayerName>" stamp stored in CUSTOM_DATA.
 */
public final class MmoGearData {
    public static final String ROOT_TAG = "epicfight_mmo_gear";
    private static final String KEY_IDENTIFIED = "identified";
    private static final String KEY_IDENTIFIED_BY = "identified_by";
    private static final String KEY_RARITY = "rarity";
    private static final String KEY_AFFIXES = "affixes";

    public enum GearRarity {
        COMMON(1, 2, 0xFFE5E7EB),
        UNCOMMON(2, 3, 0xFF6EE7B7),
        RARE(3, 4, 0xFFFDE047),
        EPIC(4, 5, 0xFFC084FC);

        private final int minAffixes;
        private final int maxAffixes;
        private final int color;

        GearRarity(int minAffixes, int maxAffixes, int color) {
            this.minAffixes = minAffixes;
            this.maxAffixes = maxAffixes;
            this.color = color;
        }

        public int minAffixes() { return this.minAffixes; }
        public int maxAffixes() { return this.maxAffixes; }
        public int color() { return this.color; }

        public static GearRarity fromItemRarity(Rarity r) {
            if (r == null) return COMMON;
            return switch (r) {
                case UNCOMMON -> UNCOMMON;
                case RARE -> RARE;
                case EPIC -> EPIC;
                default -> COMMON;
            };
        }

        public static GearRarity parse(String s, GearRarity fallback) {
            if (s == null || s.isBlank()) return fallback;
            try {
                return valueOf(s.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return fallback;
            }
        }
    }

    public enum AffixType {
        // Prefixes
        ADDED_PHYS(true, "ATK"),
        ADDED_MAG(true, "MAG"),
        FLAT_HP(true, "HP"),
        FLAT_ARMOR(true, "ARM"),
        // Suffixes
        ATK_SPD_PCT(false, "ASPD"),
        SPELL_POWER_PCT(false, "SP"),
        MOVE_SPD_PCT(false, "SPD"),
        MAGIC_RES_PCT(false, "M.RES"),
        KB_RESIST_PCT(false, "KB");

        private final boolean prefix;
        private final String label;

        AffixType(boolean prefix, String label) {
            this.prefix = prefix;
            this.label = label;
        }

        public boolean isPrefix() { return this.prefix; }
        public String label() { return this.label; }
        public boolean isRangeOnWeapon() { return this == ADDED_PHYS || this == ADDED_MAG; }
        public boolean isPercent() {
            return this == ATK_SPD_PCT || this == SPELL_POWER_PCT || this == MOVE_SPD_PCT
                    || this == MAGIC_RES_PCT || this == KB_RESIST_PCT;
        }
    }

    public record GearAffix(AffixType type, int min, int max) {
        public boolean isRange() { return this.max > this.min; }

        public int roll(RandomSource rng) {
            if (this.max <= this.min) return this.min;
            return this.min + rng.nextInt(this.max - this.min + 1);
        }

        public CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putString("type", this.type.name());
            t.putInt("min", this.min);
            t.putInt("max", this.max);
            return t;
        }

        public static GearAffix fromTag(CompoundTag t) {
            try {
                AffixType type = AffixType.valueOf(t.getString("type"));
                int mn = Math.max(1, t.getInt("min"));
                int mx = Math.max(mn, t.getInt("max"));
                return new GearAffix(type, mn, mx);
            } catch (Exception ex) {
                return null;
            }
        }

        public String formatCompact(boolean weaponRange) {
            if (weaponRange && this.type.isRangeOnWeapon() && this.max > this.min) {
                return "+" + this.min + "-" + this.max + " " + this.type.label();
            }
            String pct = this.type.isPercent() ? "%" : "";
            return "+" + this.min + pct + " " + this.type.label();
        }
    }

    public record DamageRange(double min, double max) {
        public double roll(RandomSource rng) {
            if (this.max <= this.min + 1.0E-5D) return this.min;
            return this.min + rng.nextDouble() * (this.max - this.min);
        }

        public double avg() {
            return (this.min + this.max) * 0.5D;
        }
    }

    private MmoGearData() {}

    /** True if the item belongs to equippable MMO gear (requires Identification before equipping/using). */
    public static boolean isEquippableGear(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item instanceof ArmorItem || item instanceof ShieldItem || item instanceof AccessoryItem) {
            return true;
        }
        if (item instanceof TieredItem || item instanceof WeaponItem || item instanceof BowItem) {
            return true;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (id != null && id.getNamespace().equals(EpicFightMod.MODID) && id.getPath().startsWith("starter_")) {
            return true;
        }
        var cap = EpicFightCapabilities.getItemCapability(stack).orElse(null);
        return cap instanceof WeaponCapability;
    }

    public static boolean isWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item instanceof ArmorItem || item instanceof ShieldItem || item instanceof AccessoryItem) {
            return false;
        }
        return isEquippableGear(stack);
    }

    public static boolean isIdentified(ItemStack stack) {
        if (!isEquippableGear(stack)) return true;
        CompoundTag root = readRoot(stack);
        return root != null && root.getBoolean(KEY_IDENTIFIED);
    }

    /** Generic masked title shown before an item is identified so its real name stays secret. */
    public static String getUnidentifiedDisplayName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "Unidentified Item";
        Item item = stack.getItem();
        if (item instanceof AccessoryItem acc) {
            return "Unidentified " + acc.getAccessoryType().getDisplayName();
        }
        if (item instanceof ShieldItem) {
            return "Unidentified Shield";
        }
        if (item instanceof ArmorItem armor) {
            return switch (armor.getType()) {
                case HELMET -> "Unidentified Helmet";
                case CHESTPLATE -> "Unidentified Chestplate";
                case LEGGINGS -> "Unidentified Leggings";
                case BOOTS -> "Unidentified Boots";
                default -> "Unidentified Armor";
            };
        }
        if (item instanceof BowItem) {
            return "Unidentified Bow";
        }
        return "Unidentified Weapon";
    }

    public static String getIdentifiedBy(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root == null || !root.contains(KEY_IDENTIFIED_BY, Tag.TAG_STRING)) return "";
        return root.getString(KEY_IDENTIFIED_BY);
    }

    public static GearRarity getRarity(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root != null && root.contains(KEY_RARITY, Tag.TAG_STRING)) {
            return GearRarity.parse(root.getString(KEY_RARITY), GearRarity.fromItemRarity(stack.getRarity()));
        }
        return GearRarity.fromItemRarity(stack.getRarity());
    }

    public static void setUnidentifiedRarity(ItemStack stack, GearRarity rarity) {
        if (stack == null || stack.isEmpty() || rarity == null) return;
        writeRoot(stack, root -> {
            root.putBoolean(KEY_IDENTIFIED, false);
            root.putString(KEY_RARITY, rarity.name());
            root.remove(KEY_IDENTIFIED_BY);
            root.remove(KEY_AFFIXES);
        });
    }

    public static List<GearAffix> getAffixes(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root == null || !root.contains(KEY_AFFIXES, Tag.TAG_LIST)) return List.of();
        ListTag list = root.getList(KEY_AFFIXES, Tag.TAG_COMPOUND);
        List<GearAffix> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            GearAffix a = GearAffix.fromTag(list.getCompound(i));
            if (a != null) out.add(a);
        }
        return out;
    }

    /** Returns the spread fraction (+/-) for a weapon's base PoE damage range. */
    public static double getWeaponSpread(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0.15D;
        Item item = stack.getItem();
        if (item instanceof GreatswordItem) return 0.25D;
        if (item instanceof DaggerItem || item instanceof GloveItem) return 0.10D;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (id != null) {
            String p = id.getPath();
            if (p.contains("greatsword")) return 0.25D;
            if (p.contains("dagger") || p.contains("glove") || p.contains("fist")) return 0.10D;
        }
        return 0.15D;
    }

    /** Extracts the weapon's flat base ATTACK_DAMAGE modifier (excluding player base 1.0). */
    public static double getWeaponBaseFlatAtk(ItemStack stack) {
        if (!isWeapon(stack)) return 0.0D;
        double[] total = {0.0D};
        stack.forEachModifier(EquipmentSlotGroup.MAINHAND, (attr, mod) -> {
            if (attr.equals(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                total[0] += mod.amount();
            }
        });
        return total[0];
    }

    /** Extracts the weapon's flat base MAGIC_DAMAGE modifier (excluding player base 2.0). */
    public static double getWeaponBaseFlatMag(ItemStack stack) {
        if (!isWeapon(stack) || EpicFightAttributes.MAGIC_DAMAGE == null) return 0.0D;
        double[] total = {0.0D};
        stack.forEachModifier(EquipmentSlotGroup.MAINHAND, (attr, mod) -> {
            if (attr.equals(EpicFightAttributes.MAGIC_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) {
                total[0] += mod.amount();
            }
        });
        return total[0];
    }

    /** Base PoE Min-Max physical range of a weapon (including player base 1.0 for display symmetry). */
    public static DamageRange getWeaponBaseAtkRange(ItemStack stack) {
        double flat = getWeaponBaseFlatAtk(stack);
        if (flat <= 0.0D) return new DamageRange(0.0D, 0.0D);
        double shown = flat + 1.0D; // matches tooltip total ATK (player base 1.0 + weapon)
        double spread = getWeaponSpread(stack);
        double mn = Math.max(1.0D, round1(shown * (1.0D - spread)));
        double mx = Math.max(mn, round1(shown * (1.0D + spread)));
        return new DamageRange(mn, mx);
    }

    /** Base PoE Min-Max magic range of a weapon (bonus MAG added by the weapon). */
    public static DamageRange getWeaponBaseMagRange(ItemStack stack) {
        double flat = getWeaponBaseFlatMag(stack);
        if (flat <= 0.0D) return new DamageRange(0.0D, 0.0D);
        double spread = getWeaponSpread(stack);
        double mn = Math.max(1.0D, round1(flat * (1.0D - spread)));
        double mx = Math.max(mn, round1(flat * (1.0D + spread)));
        return new DamageRange(mn, mx);
    }

    /**
     * Rolls the physical bonus delta relative to the weapon's flat attribute modifier:
     * sums (rolledBase - avgBase) + rolled ADDED_PHYS affixes.
     * Used on normal melee hits and bow arrows so vanilla/Epic Fight multipliers still apply cleanly!
     */
    public static double rollWeaponAtkDelta(ItemStack stack, RandomSource rng) {
        if (!isWeapon(stack)) return 0.0D;
        if (!isIdentified(stack)) {
            // Unidentified weapons deal no bonus weapon damage
            return -getWeaponBaseFlatAtk(stack);
        }
        double flat = getWeaponBaseFlatAtk(stack);
        double delta = 0.0D;
        if (flat > 0.0D) {
            DamageRange base = getWeaponBaseAtkRange(stack);
            delta += (base.roll(rng) - (flat + 1.0D));
        }
        for (GearAffix affix : getAffixes(stack)) {
            if (affix.type() == AffixType.ADDED_PHYS) {
                delta += affix.roll(rng);
            }
        }
        return delta;
    }

    /**
     * Rolls the magic bonus delta relative to the weapon's flat MAGIC_DAMAGE modifier:
     * sums (rolledBase - flatBase) + rolled ADDED_MAG affixes.
     */
    public static double rollWeaponMagDelta(ItemStack stack, RandomSource rng) {
        if (!isWeapon(stack)) return 0.0D;
        if (!isIdentified(stack)) {
            return -getWeaponBaseFlatMag(stack);
        }
        double flat = getWeaponBaseFlatMag(stack);
        double delta = 0.0D;
        if (flat > 0.0D) {
            DamageRange base = getWeaponBaseMagRange(stack);
            delta += (base.roll(rng) - flat);
        }
        for (GearAffix affix : getAffixes(stack)) {
            if (affix.type() == AffixType.ADDED_MAG) {
                delta += affix.roll(rng);
            }
        }
        return delta;
    }

    /** Sum of a flat/percent affix on an Accessory/Armor stack (used by PlayerAccessoryData). */
    public static double getAffixSum(ItemStack stack, AffixType type) {
        if (!isIdentified(stack)) return 0.0D;
        double sum = 0.0D;
        for (GearAffix a : getAffixes(stack)) {
            if (a.type() == type) {
                sum += a.min();
            }
        }
        return sum;
    }

    /** Permanently identifies an item, rolling random affixes (>= 1) and stamping the identifier's name. */
    public static boolean identify(ItemStack stack, Player identifier) {
        if (stack == null || stack.isEmpty() || !isEquippableGear(stack) || isIdentified(stack)) {
            return false;
        }
        GearRarity rarity = getRarity(stack);
        RandomSource rng = identifier.getRandom();
        String playerName = identifier.getGameProfile().getName();
        return identifyWith(stack, playerName, rarity, rng);
    }

    public static boolean identifyWith(ItemStack stack, String identifierName, GearRarity rarity, RandomSource rng) {
        if (stack == null || stack.isEmpty() || !isEquippableGear(stack) || isIdentified(stack)) {
            return false;
        }
        GearRarity useRarity = rarity != null ? rarity : GearRarity.fromItemRarity(stack.getRarity());
        boolean weapon = isWeapon(stack);
        int targetCount = useRarity.minAffixes() + rng.nextInt(useRarity.maxAffixes() - useRarity.minAffixes() + 1);
        List<GearAffix> rolled = rollAffixes(weapon, useRarity, targetCount, rng);

        writeRoot(stack, root -> {
            root.putBoolean(KEY_IDENTIFIED, true);
            root.putString(KEY_RARITY, useRarity.name());
            root.putString(KEY_IDENTIFIED_BY, identifierName == null ? "Unknown" : identifierName);
            ListTag list = new ListTag();
            for (GearAffix a : rolled) {
                list.add(a.toTag());
            }
            root.put(KEY_AFFIXES, list);
        });

        applyAffixAttributeModifiers(stack, rolled);
        return true;
    }

    private static List<GearAffix> rollAffixes(boolean weapon, GearRarity rarity, int count, RandomSource rng) {
        List<AffixType> pool = new ArrayList<>();
        if (weapon) {
            pool.add(AffixType.ADDED_PHYS);
            pool.add(AffixType.ADDED_MAG);
            pool.add(AffixType.FLAT_HP);
            pool.add(AffixType.ATK_SPD_PCT);
            pool.add(AffixType.SPELL_POWER_PCT);
            pool.add(AffixType.MOVE_SPD_PCT);
            pool.add(AffixType.MAGIC_RES_PCT);
        } else {
            pool.add(AffixType.FLAT_HP);
            pool.add(AffixType.FLAT_ARMOR);
            pool.add(AffixType.ADDED_PHYS);
            pool.add(AffixType.ADDED_MAG);
            pool.add(AffixType.ATK_SPD_PCT);
            pool.add(AffixType.SPELL_POWER_PCT);
            pool.add(AffixType.MOVE_SPD_PCT);
            pool.add(AffixType.MAGIC_RES_PCT);
            pool.add(AffixType.KB_RESIST_PCT);
        }
        Collections.shuffle(pool, new java.util.Random(rng.nextLong()));
        List<GearAffix> out = new ArrayList<>(count);
        Set<AffixType> used = EnumSet.noneOf(AffixType.class);

        for (AffixType type : pool) {
            if (out.size() >= count) break;
            if (!used.add(type)) continue;
            out.add(rollSingleAffix(type, weapon, rarity, rng));
        }
        return out;
    }

    private static GearAffix rollSingleAffix(AffixType type, boolean weapon, GearRarity rarity, RandomSource rng) {
        // Every minimum roll is strictly >= 1 per design spec!
        return switch (type) {
            case ADDED_PHYS, ADDED_MAG -> {
                if (weapon) {
                    int[] b = switch (rarity) {
                        case COMMON -> new int[]{1, 2};
                        case UNCOMMON -> new int[]{1, 3};
                        case RARE -> new int[]{2, 4};
                        case EPIC -> new int[]{2, 5};
                    };
                    int mn = Math.max(1, b[0] + rng.nextInt(Math.max(1, b[1] - b[0])));
                    int mx = Math.max(mn, mn + 1 + rng.nextInt(Math.max(1, b[1] - mn + 1)));
                    yield new GearAffix(type, mn, Math.min(mx, b[1] + 2));
                } else {
                    int maxV = switch (rarity) {
                        case COMMON -> 1;
                        case UNCOMMON -> 2;
                        case RARE -> 2;
                        case EPIC -> 3;
                    };
                    int v = 1 + rng.nextInt(maxV);
                    yield new GearAffix(type, v, v);
                }
            }
            case FLAT_HP -> {
                int[] b = weapon
                        ? switch (rarity) {
                    case COMMON -> new int[]{2, 4};
                    case UNCOMMON -> new int[]{4, 7};
                    case RARE -> new int[]{6, 11};
                    case EPIC -> new int[]{10, 16};
                }
                        : switch (rarity) {
                    case COMMON -> new int[]{2, 6};
                    case UNCOMMON -> new int[]{5, 10};
                    case RARE -> new int[]{8, 16};
                    case EPIC -> new int[]{10, 22};
                };
                int v = b[0] + rng.nextInt(b[1] - b[0] + 1);
                yield new GearAffix(type, Math.max(1, v), Math.max(1, v));
            }
            case FLAT_ARMOR -> {
                int[] b = switch (rarity) {
                    case COMMON -> new int[]{1, 1};
                    case UNCOMMON -> new int[]{1, 2};
                    case RARE -> new int[]{1, 3};
                    case EPIC -> new int[]{2, 4};
                };
                int v = b[0] + rng.nextInt(b[1] - b[0] + 1);
                yield new GearAffix(type, Math.max(1, v), Math.max(1, v));
            }
            case ATK_SPD_PCT, SPELL_POWER_PCT -> {
                int[] b = switch (rarity) {
                    case COMMON -> new int[]{2, 3};
                    case UNCOMMON -> new int[]{3, 5};
                    case RARE -> new int[]{5, 8};
                    case EPIC -> new int[]{6, 12};
                };
                int v = b[0] + rng.nextInt(b[1] - b[0] + 1);
                yield new GearAffix(type, Math.max(1, v), Math.max(1, v));
            }
            case MOVE_SPD_PCT -> {
                int[] b = switch (rarity) {
                    case COMMON -> new int[]{1, 2};
                    case UNCOMMON -> new int[]{2, 4};
                    case RARE -> new int[]{3, 6};
                    case EPIC -> new int[]{4, 8};
                };
                int v = b[0] + rng.nextInt(b[1] - b[0] + 1);
                yield new GearAffix(type, Math.max(1, v), Math.max(1, v));
            }
            case MAGIC_RES_PCT -> {
                int[] b = switch (rarity) {
                    case COMMON -> new int[]{1, 3};
                    case UNCOMMON -> new int[]{3, 5};
                    case RARE -> new int[]{5, 8};
                    case EPIC -> new int[]{6, 12};
                };
                int v = b[0] + rng.nextInt(b[1] - b[0] + 1);
                yield new GearAffix(type, Math.max(1, v), Math.max(1, v));
            }
            case KB_RESIST_PCT -> {
                int[] b = switch (rarity) {
                    case COMMON -> new int[]{2, 4};
                    case UNCOMMON -> new int[]{4, 7};
                    case RARE -> new int[]{6, 10};
                    case EPIC -> new int[]{8, 15};
                };
                int v = b[0] + rng.nextInt(b[1] - b[0] + 1);
                yield new GearAffix(type, Math.max(1, v), Math.max(1, v));
            }
        };
    }

    /**
     * Stamps non-range affixes onto ItemAttributeModifiers so Status UI, HP, Armor, ASPD, SPD, M.RES
     * reflect identified bonuses automatically. Accessories read affixes dynamically in PlayerAccessoryData.
     */
    private static void applyAffixAttributeModifiers(ItemStack stack, List<GearAffix> affixes) {
        Item item = stack.getItem();
        if (item instanceof AccessoryItem) {
            return; // PlayerAccessoryData reads MmoGearData affixes directly
        }
        EquipmentSlotGroup group = EquipmentSlotGroup.MAINHAND;
        if (item instanceof ShieldItem) {
            group = EquipmentSlotGroup.OFFHAND;
        } else if (item instanceof ArmorItem armor) {
            group = switch (armor.getType()) {
                case HELMET -> EquipmentSlotGroup.HEAD;
                case CHESTPLATE -> EquipmentSlotGroup.CHEST;
                case LEGGINGS -> EquipmentSlotGroup.LEGS;
                case BOOTS -> EquipmentSlotGroup.FEET;
                default -> EquipmentSlotGroup.ARMOR;
            };
        }

        // Start from existing item attribute modifiers (default or custom)
        ItemAttributeModifiers base = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, item.getDefaultAttributeModifiers(stack));
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
        for (ItemAttributeModifiers.Entry e : base.modifiers()) {
            if (e.modifier().id().getNamespace().equals(EpicFightMod.MODID)
                    && e.modifier().id().getPath().startsWith("affix_")) {
                continue;
            }
            builder.add(e.attribute(), e.modifier(), e.slot());
        }

        boolean weapon = isWeapon(stack);
        int idx = 0;
        for (GearAffix a : affixes) {
            ResourceLocation id = EpicFightMod.identifier("affix_" + a.type().name().toLowerCase(Locale.ROOT) + "_" + (idx++));
            double val = a.min();
            switch (a.type()) {
                case ADDED_PHYS -> {
                    if (!weapon) {
                        builder.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(id, val, AttributeModifier.Operation.ADD_VALUE), group);
                    }
                }
                case ADDED_MAG -> {
                    if (!weapon && EpicFightAttributes.MAGIC_DAMAGE != null) {
                        builder.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(id, val, AttributeModifier.Operation.ADD_VALUE), group);
                    }
                }
                case FLAT_HP -> builder.add(Attributes.MAX_HEALTH, new AttributeModifier(id, val, AttributeModifier.Operation.ADD_VALUE), group);
                case FLAT_ARMOR -> builder.add(Attributes.ARMOR, new AttributeModifier(id, val, AttributeModifier.Operation.ADD_VALUE), group);
                case ATK_SPD_PCT -> builder.add(Attributes.ATTACK_SPEED, new AttributeModifier(id, val / 100.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), group);
                case SPELL_POWER_PCT -> {
                    if (EpicFightAttributes.SPELL_POWER != null) {
                        builder.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(id, val / 100.0D, AttributeModifier.Operation.ADD_VALUE), group);
                    }
                }
                case MOVE_SPD_PCT -> builder.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(id, val / 100.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), group);
                case MAGIC_RES_PCT -> {
                    if (EpicFightAttributes.MAGIC_RESISTANCE != null) {
                        builder.add(EpicFightAttributes.MAGIC_RESISTANCE, new AttributeModifier(id, val / 100.0D, AttributeModifier.Operation.ADD_VALUE), group);
                    }
                }
                case KB_RESIST_PCT -> builder.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(id, val / 100.0D, AttributeModifier.Operation.ADD_VALUE), group);
            }
        }
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, builder.build());
    }

    public static String formatRange(double min, double max) {
        return formatNum(min) + "-" + formatNum(max);
    }

    public static String formatNum(double v) {
        if (Math.abs(v - Math.rint(v)) < 1.0E-4D) {
            return String.valueOf(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0D) / 10.0D;
    }

    private static CompoundTag readRoot(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return null;
        CompoundTag full = cd.copyTag();
        if (!full.contains(ROOT_TAG, Tag.TAG_COMPOUND)) return null;
        return full.getCompound(ROOT_TAG);
    }

    private static void writeRoot(ItemStack stack, java.util.function.Consumer<CompoundTag> mutator) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, full -> {
            CompoundTag root = full.contains(ROOT_TAG, Tag.TAG_COMPOUND) ? full.getCompound(ROOT_TAG) : new CompoundTag();
            mutator.accept(root);
            full.put(ROOT_TAG, root);
        });
    }
}
