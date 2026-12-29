package yesman.epicfight.world.inventory;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.item.AccessoryItem;

/**
 * Persistent storage & live AttributeModifier application for the 4 MMO Accessory slots:
 *   0 = Ring 1, 1 = Ring 2, 2 = Amulet, 3 = Bracelet.
 */
public final class PlayerAccessoryData {
    public static final String TAG_ROOT = "epicfight_accessories";
    public static final int SLOT_COUNT = 4;
    public static final int SLOT_RING1 = 0;
    public static final int SLOT_RING2 = 1;
    public static final int SLOT_AMULET = 2;
    public static final int SLOT_BRACELET = 3;

    private static final ResourceLocation MOD_ATK = EpicFightMod.identifier("accessory_atk");
    private static final ResourceLocation MOD_HP = EpicFightMod.identifier("accessory_hp");
    private static final ResourceLocation MOD_ARMOR = EpicFightMod.identifier("accessory_armor");
    private static final ResourceLocation MOD_MAGIC = EpicFightMod.identifier("accessory_magic");
    private static final ResourceLocation MOD_SPELL = EpicFightMod.identifier("accessory_spell_power");
    private static final ResourceLocation MOD_ATK_SPD = EpicFightMod.identifier("accessory_atk_speed");
    private static final ResourceLocation MOD_MOVE_SPD = EpicFightMod.identifier("accessory_move_speed");
    private static final ResourceLocation MOD_MAGIC_RES = EpicFightMod.identifier("accessory_magic_res");

    private PlayerAccessoryData() {}

    public static ItemStack[] loadStacks(Player player) {
        ItemStack[] stacks = new ItemStack[SLOT_COUNT];
        for (int i = 0; i < SLOT_COUNT; i++) stacks[i] = ItemStack.EMPTY;
        if (player == null) return stacks;

        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(TAG_ROOT, Tag.TAG_COMPOUND)) {
            return stacks;
        }
        CompoundTag root = persistent.getCompound(TAG_ROOT);
        ListTag list = root.getList("items", Tag.TAG_COMPOUND);
        var provider = player.registryAccess();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getInt("slot");
            if (slot >= 0 && slot < SLOT_COUNT && entry.contains("stack", Tag.TAG_COMPOUND)) {
                stacks[slot] = ItemStack.parseOptional(provider, entry.getCompound("stack"));
            }
        }
        return stacks;
    }

    public static void saveStacks(Player player, ItemStack[] stacks) {
        if (player == null) return;
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        var provider = player.registryAccess();
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack st = (i < stacks.length && stacks[i] != null) ? stacks[i] : ItemStack.EMPTY;
            if (!st.isEmpty()) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("slot", i);
                Tag encoded = st.saveOptional(provider);
                if (encoded instanceof CompoundTag ct) {
                    entry.put("stack", ct);
                    list.add(entry);
                }
            }
        }
        root.put("items", list);
        player.getPersistentData().put(TAG_ROOT, root);
    }

    public static void copyTag(Player from, Player to) {
        if (from.getPersistentData().contains(TAG_ROOT, Tag.TAG_COMPOUND)) {
            to.getPersistentData().put(TAG_ROOT, from.getPersistentData().getCompound(TAG_ROOT).copy());
        }
    }

    public static void clear(Player player) {
        if (player == null) return;
        player.getPersistentData().remove(TAG_ROOT);
        applyAttributes(player);
    }

    /** Creates a 4-slot container live-backed by the player's persistent NBT and attribute modifiers. */
    public static SimpleContainer createContainer(Player player) {
        SimpleContainer container = new SimpleContainer(SLOT_COUNT) {
            private boolean loading = true;

            {
                ItemStack[] loaded = loadStacks(player);
                for (int i = 0; i < SLOT_COUNT; i++) {
                    this.setItem(i, loaded[i]);
                }
                this.loading = false;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public void setChanged() {
                super.setChanged();
                if (this.loading || player == null) return;
                ItemStack[] arr = new ItemStack[SLOT_COUNT];
                for (int i = 0; i < SLOT_COUNT; i++) {
                    arr[i] = this.getItem(i);
                }
                saveStacks(player, arr);
                if (!player.level().isClientSide()) {
                    applyAttributes(player);
                }
            }
        };
        return container;
    }

    public static boolean isAllowedInSlot(int accSlot, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (!(stack.getItem() instanceof AccessoryItem acc)) return false;
        return switch (accSlot) {
            case SLOT_RING1, SLOT_RING2 -> acc.getAccessoryType() == AccessoryItem.Type.RING;
            case SLOT_AMULET -> acc.getAccessoryType() == AccessoryItem.Type.AMULET;
            case SLOT_BRACELET -> acc.getAccessoryType() == AccessoryItem.Type.BRACELET;
            default -> false;
        };
    }

    public static void applyAttributes(Player player) {
        if (player == null || player.level().isClientSide()) return;
        ItemStack[] stacks = loadStacks(player);
        double atk = 0, hp = 0, armor = 0, magic = 0, spell = 0, aspd = 0, mspd = 0, mres = 0, kb = 0;
        for (ItemStack st : stacks) {
            if (st != null && !st.isEmpty() && st.getItem() instanceof AccessoryItem acc) {
                if (!yesman.epicfight.world.gear.MmoGearData.isIdentified(st)) {
                    continue;
                }
                atk += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "atk", acc.getFlatAtk())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.ADDED_PHYS);
                hp += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "hp", acc.getFlatHp())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.FLAT_HP);
                armor += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "armor", acc.getFlatArmor())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.FLAT_ARMOR);
                magic += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "magic", acc.getFlatMagic())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.ADDED_MAG);
                spell += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "spell", acc.getSpellPower())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.SPELL_POWER_PCT) / 100.0D;
                aspd += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "aspd", acc.getAtkSpeedPct())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.ATK_SPD_PCT) / 100.0D;
                mspd += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "mspd", acc.getMoveSpeedPct())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.MOVE_SPD_PCT) / 100.0D;
                mres += yesman.epicfight.world.gear.MmoGearData.getRolledAccessoryStat(st, "mres", acc.getMagicResist())
                        + yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.MAGIC_RES_PCT) / 100.0D;
                kb += yesman.epicfight.world.gear.MmoGearData.getAffixSum(st, yesman.epicfight.world.gear.MmoGearData.AffixType.KB_RESIST_PCT) / 100.0D;
            }
        }
        updateMod(player.getAttribute(Attributes.ATTACK_DAMAGE), MOD_ATK, atk, AttributeModifier.Operation.ADD_VALUE);
        updateMod(player.getAttribute(Attributes.MAX_HEALTH), MOD_HP, hp, AttributeModifier.Operation.ADD_VALUE);
        updateMod(player.getAttribute(Attributes.ARMOR), MOD_ARMOR, armor, AttributeModifier.Operation.ADD_VALUE);
        updateMod(player.getAttribute(Attributes.ATTACK_SPEED), MOD_ATK_SPD, aspd, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateMod(player.getAttribute(Attributes.MOVEMENT_SPEED), MOD_MOVE_SPD, mspd, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateMod(player.getAttribute(Attributes.KNOCKBACK_RESISTANCE), EpicFightMod.identifier("accessory_kb_res"), kb, AttributeModifier.Operation.ADD_VALUE);
        if (EpicFightAttributes.MAGIC_DAMAGE != null) {
            updateMod(player.getAttribute(EpicFightAttributes.MAGIC_DAMAGE), MOD_MAGIC, magic, AttributeModifier.Operation.ADD_VALUE);
        }
        if (EpicFightAttributes.SPELL_POWER != null) {
            updateMod(player.getAttribute(EpicFightAttributes.SPELL_POWER), MOD_SPELL, spell, AttributeModifier.Operation.ADD_VALUE);
        }
        if (EpicFightAttributes.MAGIC_RESISTANCE != null) {
            updateMod(player.getAttribute(EpicFightAttributes.MAGIC_RESISTANCE), MOD_MAGIC_RES, mres, AttributeModifier.Operation.ADD_VALUE);
        }
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    private static void updateMod(AttributeInstance inst, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        if (inst == null) return;
        inst.removeModifier(id);
        if (Math.abs(amount) > 1.0E-5D) {
            inst.addPermanentModifier(new AttributeModifier(id, amount, op));
        }
    }
}
