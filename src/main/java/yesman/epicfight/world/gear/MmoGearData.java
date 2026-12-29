package yesman.epicfight.world.gear;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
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
import yesman.epicfight.world.inventory.PlayerAccessoryData;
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
 * - Weapons roll permanent Min-Max base damage ranges (stable vs swingy, respecting weapon class theme)
 *   plus subtle ASPD (+/-8%) and Spell Power rolls.
 * - Armor / Shields / Accessories roll their Main/Base stats permanently around a tight Rarity curve
 *   (COMMON 0.85-1.05, UNCOMMON 0.92-1.10, RARE 0.98-1.16, EPIC 1.04-1.22).
 * - Bottom Affixes are compact (COMMON 1, UNCOMMON 1-2, RARE 2, EPIC 2-3) and strictly NON-OVERLAPPING
 *   with main stats — purely contextual %, utility, and conditional combat modifiers (all wired live!).
 * - All equippable gear starts Unidentified until identified with an Identify Scroll (permanently
 *   stamped with "Identified by <PlayerName>").
 */
public final class MmoGearData {
    public static final String ROOT_TAG = "epicfight_mmo_gear";
    private static final String KEY_IDENTIFIED = "identified";
    private static final String KEY_IDENTIFIED_BY = "identified_by";
    private static final String KEY_RARITY = "rarity";
    private static final String KEY_AFFIXES = "affixes";
    private static final String KEY_BASE_ATK_MIN = "base_atk_min";
    private static final String KEY_BASE_ATK_MAX = "base_atk_max";
    private static final String KEY_BASE_MAG_MIN = "base_mag_min";
    private static final String KEY_BASE_MAG_MAX = "base_mag_max";
    private static final String KEY_ROLLED_ACC = "rolled_acc";
    private static final String KEY_SOCKETS = "sockets";
    private static final String KEY_SOCKETED_RUNES = "socketed_runes";

    public enum GearRarity {
        COMMON(1, 1, 0xFFE5E7EB),
        UNCOMMON(1, 2, 0xFF6EE7B7),
        RARE(2, 2, 0xFFFDE047),
        EPIC(2, 3, 0xFFC084FC);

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

    /** Zero-overlap contextual % affixes (NEVER duplicates flat ATK/MAG/HP/ARM main stats!). */
    public enum AffixType {
        // Weapon contextual offense / utility pool
        CLOSE_RANGE_DMG(true, "+", "% Close Dmg (<=3.5m)", 0xFFFF8A65),
        FAR_RANGE_DMG(true, "+", "% Far Dmg (>=6m)", 0xFF7DD3FC),
        SKILL_DMG(true, "+", "% Skill Dmg", 0xFFFBBF24),
        CRIT_RATE(true, "+", "% Crit Rate", 0xFFFDE047),
        CRIT_DMG(true, "+", "% Crit Dmg", 0xFFFF6B6B),
        EXECUTE_DMG(true, "+", "% Exec (<40% HP)", 0xFFF87171),
        LIFESTEAL(true, "+", "% Lifesteal", 0xFFFB7185),
        MANA_COST_CUT(true, "-", "% Mana Cost", 0xFF60A5FA),
        UNDEAD_DMG(true, "+", "% vs Undead", 0xFFA3E635),

        // Shared utility
        CDR(false, "+", "% CDR", 0xFF93C5FD),

        // Armor / Shield / Accessory contextual defense / utility pool
        SKILL_DMG_CUT(false, "-", "% Skill Dmg Taken", 0xFF9AC5FF),
        CRIT_RES(false, "-", "% Crit Dmg Taken", 0xFFCBD5E1),
        HEAL_RECEIVED(false, "+", "% Heal Recv", 0xFF8BE28B),
        STAMINA_REGEN(false, "+", "% Stam Regen", 0xFFA7F3D0),
        MANA_REGEN(false, "+", "% Mana Regen", 0xFF5CC8FF),
        REFLECT(false, "+", "% Reflect", 0xFFE2E8F0),
        PROJ_CUT(false, "-", "% Proj Dmg Taken", 0xFF67E8F9),
        UNDEAD_DEF(false, "-", "% from Undead", 0xFFBEF264);

        private final boolean offensive;
        private final String sign;
        private final String suffix;
        private final int color;

        AffixType(boolean offensive, String sign, String suffix, int color) {
            this.offensive = offensive;
            this.sign = sign;
            this.suffix = suffix;
            this.color = color;
        }

        public boolean isOffensive() { return this.offensive; }
        public int color() { return this.color; }

        public String format(int value) {
            return this.sign + value + this.suffix;
        }
    }

    public record GearAffix(AffixType type, int value) {
        public CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putString("type", this.type.name());
            t.putInt("value", this.value);
            return t;
        }

        public static GearAffix fromTag(CompoundTag t) {
            try {
                AffixType type = AffixType.valueOf(t.getString("type"));
                int val = t.contains("value", Tag.TAG_INT) ? t.getInt("value") : t.getInt("min");
                return new GearAffix(type, Math.max(1, val));
            } catch (Exception ex) {
                return null;
            }
        }

        public String formatCompact() {
            return this.type.format(this.value);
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
            root.remove(KEY_BASE_ATK_MIN);
            root.remove(KEY_BASE_ATK_MAX);
            root.remove(KEY_BASE_MAG_MIN);
            root.remove(KEY_BASE_MAG_MAX);
            root.remove(KEY_ROLLED_ACC);
            root.remove(KEY_SOCKETS);
            root.remove(KEY_SOCKETED_RUNES);
        });
    }

    /** Number of Rune Sockets (0-3) rolled when this item was identified. */
    public static int getSocketCount(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root == null || !root.getBoolean(KEY_IDENTIFIED)) return 0;
        return Math.max(0, Math.min(3, root.getInt(KEY_SOCKETS)));
    }

    /** Number of runes currently slotted into sockets (future rune system ready). */
    public static int getFilledSocketCount(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root == null || !root.contains(KEY_SOCKETED_RUNES, Tag.TAG_LIST)) return 0;
        return Math.min(getSocketCount(stack), root.getList(KEY_SOCKETED_RUNES, Tag.TAG_STRING).size());
    }

    /** Weighted 0-3 socket roll: 0 (25%), 1 (35%), 2 (28%), 3 (12%). */
    private static int rollSockets(RandomSource rng) {
        int r = rng.nextInt(100);
        if (r < 25) return 0;
        if (r < 60) return 1;
        if (r < 88) return 2;
        return 3;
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

    /** Sums the percentage value (e.g. 6.0 for 6%) of an affix across all equipped & identified gear of a player. */
    public static double getEquippedAffixSum(Player player, AffixType type) {
        if (player == null) return 0.0D;
        double total = 0.0D;
        total += getStackAffixValue(player.getMainHandItem(), type);
        total += getStackAffixValue(player.getOffhandItem(), type);
        total += getStackAffixValue(player.getItemBySlot(EquipmentSlot.HEAD), type);
        total += getStackAffixValue(player.getItemBySlot(EquipmentSlot.CHEST), type);
        total += getStackAffixValue(player.getItemBySlot(EquipmentSlot.LEGS), type);
        total += getStackAffixValue(player.getItemBySlot(EquipmentSlot.FEET), type);
        for (ItemStack acc : PlayerAccessoryData.loadStacks(player)) {
            total += getStackAffixValue(acc, type);
        }
        return total;
    }

    private static double getStackAffixValue(ItemStack stack, AffixType type) {
        if (stack == null || stack.isEmpty() || !isIdentified(stack)) return 0.0D;
        double sum = 0.0D;
        for (GearAffix a : getAffixes(stack)) {
            if (a.type() == type) sum += a.value();
        }
        return sum;
    }

    /** Returns the spread fraction (+/-) matching each weapon's theme. */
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

    /** Base PoE Min-Max physical range of a weapon (uses permanently rolled NBT values once identified). */
    public static DamageRange getWeaponBaseAtkRange(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root != null && root.getBoolean(KEY_IDENTIFIED) && root.contains(KEY_BASE_ATK_MIN, Tag.TAG_DOUBLE)) {
            double mn = root.getDouble(KEY_BASE_ATK_MIN);
            double mx = Math.max(mn, root.getDouble(KEY_BASE_ATK_MAX));
            return new DamageRange(mn, mx);
        }
        double flat = getWeaponBaseFlatAtk(stack);
        if (flat <= 0.0D) return new DamageRange(0.0D, 0.0D);
        double shown = flat + 1.0D;
        double spread = getWeaponSpread(stack);
        double mn = Math.max(1.0D, round1(shown * (1.0D - spread)));
        double mx = Math.max(mn, round1(shown * (1.0D + spread)));
        return new DamageRange(mn, mx);
    }

    /** Base PoE Min-Max magic range of a weapon (uses permanently rolled NBT values once identified). */
    public static DamageRange getWeaponBaseMagRange(ItemStack stack) {
        CompoundTag root = readRoot(stack);
        if (root != null && root.getBoolean(KEY_IDENTIFIED) && root.contains(KEY_BASE_MAG_MIN, Tag.TAG_DOUBLE)) {
            double mn = root.getDouble(KEY_BASE_MAG_MIN);
            double mx = Math.max(mn, root.getDouble(KEY_BASE_MAG_MAX));
            return new DamageRange(mn, mx);
        }
        double flat = getWeaponBaseFlatMag(stack);
        if (flat <= 0.0D) return new DamageRange(0.0D, 0.0D);
        double spread = getWeaponSpread(stack);
        double mn = Math.max(1.0D, round1(flat * (1.0D - spread)));
        double mx = Math.max(mn, round1(flat * (1.0D + spread)));
        return new DamageRange(mn, mx);
    }

    /** Reads a rolled base stat for an identified AccessoryItem (falls back to item's default stat). */
    public static double getRolledAccessoryStat(ItemStack stack, String key, double fallback) {
        CompoundTag root = readRoot(stack);
        if (root != null && root.getBoolean(KEY_IDENTIFIED) && root.contains(KEY_ROLLED_ACC, Tag.TAG_COMPOUND)) {
            CompoundTag acc = root.getCompound(KEY_ROLLED_ACC);
            if (acc.contains(key, Tag.TAG_DOUBLE)) {
                return acc.getDouble(key);
            }
        }
        return fallback;
    }

    /** Tightened Rarity multipliers so high rarities don't wildly outscale starter DPS! */
    private static double[] rarityMultBounds(GearRarity r) {
        return switch (r) {
            case UNCOMMON -> new double[]{0.92D, 1.10D};
            case RARE -> new double[]{0.98D, 1.16D};
            case EPIC -> new double[]{1.04D, 1.22D};
            default -> new double[]{0.85D, 1.05D};
        };
    }

    private static double rollMult(GearRarity r, RandomSource rng) {
        double[] b = rarityMultBounds(r);
        return b[0] + rng.nextDouble() * (b[1] - b[0]);
    }

    /** Rolls the physical damage delta relative to the weapon's flat attribute modifier. */
    public static double rollWeaponAtkDelta(ItemStack stack, RandomSource rng) {
        if (!isWeapon(stack)) return 0.0D;
        if (!isIdentified(stack)) {
            return -getWeaponBaseFlatAtk(stack);
        }
        double flat = getWeaponBaseFlatAtk(stack);
        if (flat <= 0.0D) return 0.0D;
        DamageRange base = getWeaponBaseAtkRange(stack);
        return base.roll(rng) - (flat + 1.0D);
    }

    /** Rolls the magic damage delta relative to the weapon's flat MAGIC_DAMAGE modifier. */
    public static double rollWeaponMagDelta(ItemStack stack, RandomSource rng) {
        if (!isWeapon(stack)) return 0.0D;
        if (!isIdentified(stack)) {
            return -getWeaponBaseFlatMag(stack);
        }
        double flat = getWeaponBaseFlatMag(stack);
        if (flat <= 0.0D) return 0.0D;
        DamageRange base = getWeaponBaseMagRange(stack);
        return base.roll(rng) - flat;
    }

    /** Permanently identifies an item, rolling main stats (respecting theme) + compact contextual affixes. */
    public static boolean identify(ItemStack stack, Player identifier) {
        if (stack == null || stack.isEmpty() || !isEquippableGear(stack) || isIdentified(stack)) {
            return false;
        }
        return identifyWith(stack, identifier.getGameProfile().getName(), getRarity(stack), identifier.getRandom());
    }

    public static boolean identifyWith(ItemStack stack, String identifierName, GearRarity rarity, RandomSource rng) {
        if (stack == null || stack.isEmpty() || !isEquippableGear(stack) || isIdentified(stack)) {
            return false;
        }
        GearRarity useRarity = rarity != null ? rarity : GearRarity.fromItemRarity(stack.getRarity());
        boolean weapon = isWeapon(stack);
        int targetCount = useRarity.minAffixes() + rng.nextInt(useRarity.maxAffixes() - useRarity.minAffixes() + 1);
        List<GearAffix> rolled = rollAffixes(weapon, useRarity, targetCount, rng);

        // 1) Roll weapon MAIN/BASE Min-Max damage range (stable vs swingy while honoring class theme!)
        double rolledAtkMin = 0.0D, rolledAtkMax = 0.0D;
        double rolledMagMin = 0.0D, rolledMagMax = 0.0D;
        boolean hasBaseAtk = false, hasBaseMag = false;
        if (weapon) {
            double spread = getWeaponSpread(stack);
            double flatAtk = getWeaponBaseFlatAtk(stack);
            if (flatAtk > 0.0D) {
                hasBaseAtk = true;
                double baseShown = flatAtk + 1.0D;
                double center = baseShown * rollMult(useRarity, rng);
                double widthMult = 0.55D + rng.nextDouble() * 1.00D; // 0.55 = tight stable, 1.55 = wide swingy
                double lo = Math.max(1.0D, Math.floor(center * (1.0D - spread * widthMult)));
                double hi = Math.max(lo + 1.0D, Math.ceil(center * (1.0D + spread * widthMult)));
                rolledAtkMin = lo;
                rolledAtkMax = hi;
            }
            double flatMag = getWeaponBaseFlatMag(stack);
            if (flatMag > 0.0D) {
                hasBaseMag = true;
                double center = flatMag * rollMult(useRarity, rng);
                double widthMult = 0.55D + rng.nextDouble() * 1.00D;
                double lo = Math.max(1.0D, Math.floor(center * (1.0D - spread * widthMult)));
                double hi = Math.max(lo + 1.0D, Math.ceil(center * (1.0D + spread * widthMult)));
                rolledMagMin = lo;
                rolledMagMax = hi;
            }
        }

        // 2) Roll Accessory MAIN/BASE stats (single values, min >= 1 for integer stats)
        CompoundTag rolledAccTag = null;
        if (stack.getItem() instanceof AccessoryItem acc) {
            rolledAccTag = new CompoundTag();
            if (acc.getFlatAtk() > 0.0D) rolledAccTag.putDouble("atk", Math.max(0.5D, round1(acc.getFlatAtk() * rollMult(useRarity, rng))));
            if (acc.getFlatHp() > 0.0D) rolledAccTag.putDouble("hp", Math.max(1.0D, Math.round(acc.getFlatHp() * rollMult(useRarity, rng))));
            if (acc.getFlatArmor() > 0.0D) rolledAccTag.putDouble("armor", Math.max(1.0D, Math.round(acc.getFlatArmor() * rollMult(useRarity, rng))));
            if (acc.getFlatMagic() > 0.0D) rolledAccTag.putDouble("magic", Math.max(0.5D, round1(acc.getFlatMagic() * rollMult(useRarity, rng))));
            if (acc.getSpellPower() > 0.0D) rolledAccTag.putDouble("spell", Math.max(0.01D, round2(acc.getSpellPower() * rollMult(useRarity, rng))));
            if (acc.getAtkSpeedPct() > 0.0D) rolledAccTag.putDouble("aspd", Math.max(0.01D, round2(acc.getAtkSpeedPct() * rollMult(useRarity, rng))));
            if (acc.getMoveSpeedPct() > 0.0D) rolledAccTag.putDouble("mspd", Math.max(0.01D, round2(acc.getMoveSpeedPct() * rollMult(useRarity, rng))));
            if (acc.getMagicResist() > 0.0D) rolledAccTag.putDouble("mres", Math.max(0.01D, round2(acc.getMagicResist() * rollMult(useRarity, rng))));
        }

        final boolean fHasAtk = hasBaseAtk, fHasMag = hasBaseMag;
        final double fAtkMin = rolledAtkMin, fAtkMax = rolledAtkMax;
        final double fMagMin = rolledMagMin, fMagMax = rolledMagMax;
        final CompoundTag fAcc = rolledAccTag;
        final int fSockets = rollSockets(rng);

        writeRoot(stack, root -> {
            root.putBoolean(KEY_IDENTIFIED, true);
            root.putString(KEY_RARITY, useRarity.name());
            root.putString(KEY_IDENTIFIED_BY, identifierName == null ? "Unknown" : identifierName);
            root.putInt(KEY_SOCKETS, fSockets);
            if (fHasAtk) {
                root.putDouble(KEY_BASE_ATK_MIN, fAtkMin);
                root.putDouble(KEY_BASE_ATK_MAX, fAtkMax);
            }
            if (fHasMag) {
                root.putDouble(KEY_BASE_MAG_MIN, fMagMin);
                root.putDouble(KEY_BASE_MAG_MAX, fMagMax);
            }
            if (fAcc != null) {
                root.put(KEY_ROLLED_ACC, fAcc);
            }
            ListTag list = new ListTag();
            for (GearAffix a : rolled) {
                list.add(a.toTag());
            }
            root.put(KEY_AFFIXES, list);
        });

        applyBaseRollsAndUtilityModifiers(stack, rolled, useRarity, rng);
        return true;
    }

    private static List<GearAffix> rollAffixes(boolean weapon, GearRarity rarity, int count, RandomSource rng) {
        List<AffixType> pool = new ArrayList<>();
        if (weapon) {
            pool.add(AffixType.CLOSE_RANGE_DMG);
            pool.add(AffixType.FAR_RANGE_DMG);
            pool.add(AffixType.SKILL_DMG);
            pool.add(AffixType.CRIT_RATE);
            pool.add(AffixType.CRIT_DMG);
            pool.add(AffixType.EXECUTE_DMG);
            pool.add(AffixType.LIFESTEAL);
            pool.add(AffixType.MANA_COST_CUT);
            pool.add(AffixType.CDR);
            pool.add(AffixType.UNDEAD_DMG);
        } else {
            pool.add(AffixType.SKILL_DMG_CUT);
            pool.add(AffixType.CRIT_RES);
            pool.add(AffixType.HEAL_RECEIVED);
            pool.add(AffixType.STAMINA_REGEN);
            pool.add(AffixType.MANA_REGEN);
            pool.add(AffixType.CDR);
            pool.add(AffixType.REFLECT);
            pool.add(AffixType.PROJ_CUT);
            pool.add(AffixType.UNDEAD_DEF);
        }
        Collections.shuffle(pool, new java.util.Random(rng.nextLong()));
        List<GearAffix> out = new ArrayList<>(count);
        Set<AffixType> used = EnumSet.noneOf(AffixType.class);

        for (AffixType type : pool) {
            if (out.size() >= count) break;
            if (!used.add(type)) continue;
            out.add(new GearAffix(type, rollAffixValue(type, rarity, rng)));
        }
        return out;
    }

    private static int rollAffixValue(AffixType type, GearRarity rarity, RandomSource rng) {
        int[] b = switch (type) {
            case CLOSE_RANGE_DMG, FAR_RANGE_DMG -> switch (rarity) {
                case COMMON -> new int[]{2, 4};
                case UNCOMMON -> new int[]{3, 6};
                case RARE -> new int[]{4, 8};
                case EPIC -> new int[]{6, 10};
            };
            case SKILL_DMG -> switch (rarity) {
                case COMMON -> new int[]{2, 4};
                case UNCOMMON -> new int[]{3, 5};
                case RARE -> new int[]{4, 7};
                case EPIC -> new int[]{5, 9};
            };
            case CRIT_RATE, CDR -> switch (rarity) {
                case COMMON -> new int[]{1, 2};
                case UNCOMMON -> new int[]{2, 4};
                case RARE -> new int[]{3, 5};
                case EPIC -> new int[]{4, 7};
            };
            case CRIT_DMG, UNDEAD_DMG, CRIT_RES -> switch (rarity) {
                case COMMON -> new int[]{3, 6};
                case UNCOMMON -> new int[]{5, 9};
                case RARE -> new int[]{7, 12};
                case EPIC -> new int[]{10, 16};
            };
            case EXECUTE_DMG, STAMINA_REGEN, MANA_REGEN -> switch (rarity) {
                case COMMON -> new int[]{2, 5};
                case UNCOMMON -> new int[]{4, 7};
                case RARE -> new int[]{6, 10};
                case EPIC -> new int[]{8, 14};
            };
            case LIFESTEAL -> switch (rarity) {
                case COMMON -> new int[]{1, 2};
                case UNCOMMON -> new int[]{2, 3};
                case RARE -> new int[]{3, 4};
                case EPIC -> new int[]{4, 6};
            };
            case MANA_COST_CUT, HEAL_RECEIVED, PROJ_CUT, UNDEAD_DEF -> switch (rarity) {
                case COMMON -> new int[]{2, 4};
                case UNCOMMON -> new int[]{3, 6};
                case RARE -> new int[]{5, 8};
                case EPIC -> new int[]{6, 11};
            };
            case SKILL_DMG_CUT, REFLECT -> switch (rarity) {
                case COMMON -> new int[]{1, 3};
                case UNCOMMON -> new int[]{2, 4};
                case RARE -> new int[]{3, 6};
                case EPIC -> new int[]{5, 8};
            };
        };
        return Math.max(1, b[0] + rng.nextInt(b[1] - b[0] + 1));
    }

    /**
     * Rolls main/base stats for Armor/Shield + weapon ASPD (+/-8%) & SP, keeping Weapon flat ATK/MAG
     * untouched as the template reference so rolled Min-Max NBT values produce exact combat deltas.
     */
    private static void applyBaseRollsAndUtilityModifiers(ItemStack stack, List<GearAffix> affixes, GearRarity rarity, RandomSource rng) {
        Item item = stack.getItem();
        if (item instanceof AccessoryItem) {
            return; // PlayerAccessoryData reads rolled_acc & STAMINA_REGEN affixes dynamically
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

        boolean weapon = isWeapon(stack);
        ItemAttributeModifiers base = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, item.getDefaultAttributeModifiers(stack));
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
        boolean sawArmor = false;
        for (ItemAttributeModifiers.Entry e : base.modifiers()) {
            if (e.modifier().id().getNamespace().equals(EpicFightMod.MODID)
                    && e.modifier().id().getPath().startsWith("affix_")) {
                continue;
            }
            double amt = e.modifier().amount();
            if (!weapon) {
                if (e.attribute().equals(Attributes.ARMOR) && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE && amt > 0.0D) {
                    sawArmor = true;
                    amt = Math.max(1.0D, Math.round(amt * rollMult(rarity, rng)));
                } else if (e.attribute().equals(Attributes.MAX_HEALTH) && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE && amt > 0.0D) {
                    amt = Math.max(1.0D, Math.round(amt * rollMult(rarity, rng)));
                } else if (e.attribute().equals(Attributes.ATTACK_DAMAGE) && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE && amt > 0.0D) {
                    amt = Math.max(0.5D, round1(amt * rollMult(rarity, rng)));
                } else if (EpicFightAttributes.MAGIC_DAMAGE != null && e.attribute().equals(EpicFightAttributes.MAGIC_DAMAGE) && amt > 0.0D) {
                    amt = Math.max(0.5D, round1(amt * rollMult(rarity, rng)));
                } else if (e.attribute().equals(Attributes.ATTACK_SPEED) && e.modifier().operation() != AttributeModifier.Operation.ADD_VALUE && amt > 0.0D) {
                    amt = Math.max(0.01D, round2(amt * rollMult(rarity, rng)));
                } else if (e.attribute().equals(Attributes.MOVEMENT_SPEED) && e.modifier().operation() != AttributeModifier.Operation.ADD_VALUE && amt > 0.0D) {
                    amt = Math.max(0.01D, round2(amt * rollMult(rarity, rng)));
                } else if (EpicFightAttributes.SPELL_POWER != null && e.attribute().equals(EpicFightAttributes.SPELL_POWER) && amt > 0.0D) {
                    amt = Math.max(0.01D, round2(amt * rollMult(rarity, rng)));
                } else if (EpicFightAttributes.MAGIC_RESISTANCE != null && e.attribute().equals(EpicFightAttributes.MAGIC_RESISTANCE) && amt > 0.0D) {
                    amt = Math.max(0.01D, round2(amt * rollMult(rarity, rng)));
                } else if (e.attribute().equals(Attributes.KNOCKBACK_RESISTANCE) && amt > 0.0D) {
                    amt = Math.max(0.02D, round2(amt * rollMult(rarity, rng)));
                }
            } else {
                // Roll weapon ASPD (+/-8% around its theme speed) & SP (respecting rarity bounds)
                if (e.attribute().equals(Attributes.ATTACK_SPEED) && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) {
                    double effBase = Math.max(0.4D, 4.0D + amt);
                    double rolledEff = Math.max(0.4D, round2(effBase * (0.92D + rng.nextDouble() * 0.16D)));
                    amt = rolledEff - 4.0D;
                } else if (EpicFightAttributes.SPELL_POWER != null && e.attribute().equals(EpicFightAttributes.SPELL_POWER) && amt > 0.0D) {
                    amt = Math.max(0.01D, round2(amt * rollMult(rarity, rng)));
                }
            }
            builder.add(e.attribute(), new AttributeModifier(e.modifier().id(), amt, e.modifier().operation()), e.slot());
        }
        if (!weapon && item instanceof ArmorItem armor && !sawArmor && armor.getDefense() > 0) {
            double rolledArm = Math.max(1.0D, Math.round(armor.getDefense() * rollMult(rarity, rng)));
            builder.add(Attributes.ARMOR, new AttributeModifier(EpicFightMod.identifier("rolled_base_armor"), rolledArm, AttributeModifier.Operation.ADD_VALUE), group);
        }

        // Only STAMINA_REGEN needs a direct AttributeModifier; all other contextual affixes are evaluated live.
        int idx = 0;
        for (GearAffix a : affixes) {
            if (a.type() == AffixType.STAMINA_REGEN && EpicFightAttributes.STAMINA_REGEN != null) {
                ResourceLocation id = EpicFightMod.identifier("affix_stam_regen_" + (idx++));
                builder.add(EpicFightAttributes.STAMINA_REGEN, new AttributeModifier(id, a.value() / 100.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), group);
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

    private static double round2(double v) {
        return Math.round(v * 100.0D) / 100.0D;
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
