package yesman.epicfight.world.inventory;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.registry.entries.EpicFightMenuTypes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.item.AppearanceTicketItem;
import yesman.epicfight.world.item.DaggerItem;
import yesman.epicfight.world.item.GloveItem;
import yesman.epicfight.world.item.GreatswordItem;
import yesman.epicfight.world.item.LongswordItem;
import yesman.epicfight.world.item.MmoPotionItem;
import yesman.epicfight.world.item.PassiveResetScrollItem;
import yesman.epicfight.world.item.SkillResetScrollItem;
import yesman.epicfight.world.item.AccessoryItem;
import net.minecraft.world.SimpleContainer;
import yesman.epicfight.world.item.SpearItem;
import yesman.epicfight.world.item.TachiItem;
import yesman.epicfight.world.item.TieredWeaponItem;
import yesman.epicfight.world.item.WeaponItem;

/**
 * PoE2-style MMORPG Equipment & Inventory container backed by the player's real Inventory.
 * Layout (220x222) flanks a central 3D Player Display Entity with:
 * - Left: Helmet, Leggings, Main Weapon (locked hand slot 0 — weapons only)
 * - Right: Chestplate, Boots, Off-Hand/Shield (slot 40 — Epic Fight weapon-type rules)
 * - Bottom: Quick Flask slots (1, 2, 3 -> inv slots 1..3 — consumables only) and 27-slot Backpack (inv slots 9..35)
 */
public class MmoInventoryMenu extends AbstractContainerMenu {
    public static final int IDX_WEAPON = 0;
    public static final int IDX_OFFHAND = 1;
    public static final int IDX_HELMET = 2;
    public static final int IDX_CHEST = 3;
    public static final int IDX_LEGS = 4;
    public static final int IDX_BOOTS = 5;
    public static final int IDX_QUICK_START = 6;   // 6, 7, 8 -> inv slots 1, 2, 3
    public static final int IDX_QUICK_END = 9;
    public static final int IDX_BAG_START = 9;     // 9..35 -> inv slots 9..35
    public static final int IDX_BAG_END = 36;
    public static final int IDX_ACC_START = 36;    // 36=Ring1, 37=Ring2, 38=Amulet, 39=Bracelet
    public static final int IDX_RING1 = 36;
    public static final int IDX_RING2 = 37;
    public static final int IDX_AMULET = 38;
    public static final int IDX_BRACELET = 39;
    public static final int IDX_ACC_END = 40;

    // Symmetrical item coordinates matched 1:1 to inventory_frame.png (640x640 -> 224x224, k=0.35)
    public static final int WEAPON_X = 49;
    public static final int WEAPON_Y = 64;
    public static final int OFFHAND_X = 159;
    public static final int OFFHAND_Y = 64;

    public static final int HELMET_X = 14;
    public static final int HELMET_Y = 35;
    public static final int LEGS_X = 14;
    public static final int LEGS_Y = 58;

    public static final int CHEST_X = 194;
    public static final int CHEST_Y = 35;
    public static final int BOOTS_X = 194;
    public static final int BOOTS_Y = 58;

    // Persistent accessory slot positions (16x16 inner coordinates matching left/right armor columns)
    public static final int RING1_X = 14;
    public static final int RING1_Y = 96;
    public static final int AMULET_X = 14;
    public static final int AMULET_Y = 119;
    public static final int RING2_X = 194;
    public static final int RING2_Y = 96;
    public static final int BRACELET_X = 194;
    public static final int BRACELET_Y = 119;

    public static final int PORTRAIT_X = 82;
    public static final int PORTRAIT_Y = 32;
    public static final int PORTRAIT_W = 60;
    public static final int PORTRAIT_H = 77;

    public static final int[] QUICK_COLS = { 81, 104, 127 };
    public static final int QUICK_X = 81;
    public static final int QUICK_Y = 118;

    public static final int[] BAG_COLS = { 14, 37, 59, 81, 104, 126, 149, 171, 194 };
    public static final int[] BAG_ROWS = { 151, 174, 197 };
    public static final int BAG_X = 14;
    public static final int BAG_Y = 151;

    public static final int SHEATHE_X = 48;
    public static final int SHEATHE_Y = 117;
    public static final int SHEATHE_SIZE = 16;

    public static final int DROP_X = 159;
    public static final int DROP_Y = 118;
    public static final int DROP_W = 16;
    public static final int DROP_H = 16;

    private final Inventory playerInventory;
    private final SimpleContainer accessoryContainer;

    public MmoInventoryMenu(int containerId, Inventory playerInventory) {
        super(EpicFightMenuTypes.MMO_INVENTORY.get(), containerId);
        this.playerInventory = playerInventory;
        this.accessoryContainer = PlayerAccessoryData.createContainer(playerInventory.player);

        // 0: Main Weapon (real inventory slot 0 — locked hand, weapons ONLY!)
        this.addSlot(new Slot(playerInventory, 0, WEAPON_X, WEAPON_Y) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return isWeaponItem(stack)
                        && yesman.epicfight.world.gear.MmoGearData.isIdentified(stack)
                        && yesman.epicfight.world.gear.MmoGearRequirements.meets(playerInventory.player, stack);
            }
        });

        // 1: Off-Hand / Shield (real inventory slot 40 — follows Epic Fight offhand rules!)
        this.addSlot(new Slot(playerInventory, 40, OFFHAND_X, OFFHAND_Y) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return isAllowedInOffhand(playerInventory.getItem(0), stack)
                        && yesman.epicfight.world.gear.MmoGearData.isIdentified(stack)
                        && yesman.epicfight.world.gear.MmoGearRequirements.meets(playerInventory.player, stack);
            }
        });

        // 2: Helmet (39) — Left top
        this.addSlot(makeArmorSlot(playerInventory, 39, HELMET_X, HELMET_Y, EquipmentSlot.HEAD));
        // 3: Chestplate (38) — Right top
        this.addSlot(makeArmorSlot(playerInventory, 38, CHEST_X, CHEST_Y, EquipmentSlot.CHEST));
        // 4: Leggings (37) — Left second
        this.addSlot(makeArmorSlot(playerInventory, 37, LEGS_X, LEGS_Y, EquipmentSlot.LEGS));
        // 5: Boots (36) — Right second
        this.addSlot(makeArmorSlot(playerInventory, 36, BOOTS_X, BOOTS_Y, EquipmentSlot.FEET));

        // 6..8: Quick Flask / Consumable slots (real inventory slots 1, 2, 3 — NO weapons/armor/shields allowed!)
        for (int i = 0; i < 3; i++) {
            this.addSlot(new Slot(playerInventory, 1 + i, QUICK_COLS[i], QUICK_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isAllowedInQuickSlot(stack);
                }
            });
        }

        // 9..35: Backpack 9x3 grid (real inventory slots 9..35)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, 9 + row * 9 + col, BAG_COLS[col], BAG_ROWS[row]));
            }
        }

        // 36..39: Persistent Accessory Slots (Ring 1, Ring 2, Amulet, Bracelet)
        this.addSlot(makeAccessorySlot(this.accessoryContainer, PlayerAccessoryData.SLOT_RING1, RING1_X, RING1_Y));
        this.addSlot(makeAccessorySlot(this.accessoryContainer, PlayerAccessoryData.SLOT_RING2, RING2_X, RING2_Y));
        this.addSlot(makeAccessorySlot(this.accessoryContainer, PlayerAccessoryData.SLOT_AMULET, AMULET_X, AMULET_Y));
        this.addSlot(makeAccessorySlot(this.accessoryContainer, PlayerAccessoryData.SLOT_BRACELET, BRACELET_X, BRACELET_Y));
    }

    private static Slot makeAccessorySlot(SimpleContainer acc, int accIndex, int x, int y) {
        return new Slot(acc, accIndex, x, y) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return PlayerAccessoryData.isAllowedInSlot(accIndex, stack)
                        && yesman.epicfight.world.gear.MmoGearData.isIdentified(stack);
            }
        };
    }

    private static Slot makeArmorSlot(Inventory inv, int invIndex, int x, int y, EquipmentSlot eq) {
        return new Slot(inv, invIndex, x, y) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                Equipable equipable = Equipable.get(stack);
                return equipable != null && equipable.getEquipmentSlot() == eq
                        && yesman.epicfight.world.gear.MmoGearData.isIdentified(stack)
                        && yesman.epicfight.world.gear.MmoGearRequirements.meets(inv.player, stack);
            }
        };
    }

    /**
     * Main Weapon slot (0) strictly accepts weapons (melee, ranged, catalysts, tools registered as weapons).
     * Potions, food, armor, shields, scrolls, and blocks are rejected.
     */
    public static boolean isWeaponItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof ShieldItem) return false;
        if (isAllowedInQuickSlot(stack)) return false;
        Item item = stack.getItem();
        if (item instanceof SwordItem || item instanceof TieredWeaponItem || item instanceof WeaponItem
                || item instanceof GloveItem || item instanceof BowItem || item instanceof CrossbowItem
                || item instanceof TridentItem) {
            return true;
        }
        if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) {
            return true;
        }
        CapabilityItem cap = EpicFightCapabilities.getItemCapability(stack).orElse(null);
        return cap instanceof WeaponCapability;
    }

    /**
     * Epic Fight two-handed weapons that completely disable the off-hand slot.
     * Note: Longsword and Spear support 1H + Shield in Epic Fight, so they are NOT locked here.
     */
    public static boolean isTwoHandedWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item instanceof GreatswordItem || item instanceof TachiItem
                || item instanceof BowItem || item instanceof CrossbowItem
                || stack.is(EpicFightItems.STARTER_STAFF.get())
                || stack.is(EpicFightItems.UCHIGATANA.get())) {
            return true;
        }
        CapabilityItem cap = EpicFightCapabilities.getItemCapability(stack).orElse(null);
        if (cap instanceof WeaponCapability wc) {
            CapabilityItem.WeaponCategories cat = wc.getWeaponCategory() instanceof CapabilityItem.WeaponCategories c ? c : null;
            if (cat == CapabilityItem.WeaponCategories.GREATSWORD
                    || cat == CapabilityItem.WeaponCategories.TACHI
                    || cat == CapabilityItem.WeaponCategories.UCHIGATANA
                    || cat == CapabilityItem.WeaponCategories.RANGED) {
                return true;
            }
        }
        return false;
    }

    /**
     * Authentic Epic Fight off-hand rules:
     * - Strictly two-handed main weapons (Greatsword, Tachi, Uchigatana, Bow, Crossbow, Staff): off-hand DISABLED.
     * - Regular Swords, Daggers, Gloves: Shield OR matching dual-wield weapon (Sword+Sword, Dagger+Dagger, Glove+Glove).
     * - Longsword, Spear, Grimoire, Axe, bare hand: Shield (plus any weapon whose Epic Fight capability allows off-hand pairing).
     */
    public static boolean isAllowedInOffhand(ItemStack mainHand, ItemStack candidate) {
        if (candidate.isEmpty()) return true;
        if (isTwoHandedWeapon(mainHand)) return false;
        if (candidate.getItem() instanceof ShieldItem) return true;
        if (isTwoHandedWeapon(candidate)) return false;

        if (!mainHand.isEmpty()) {
            CapabilityItem mainCap = EpicFightCapabilities.getItemCapability(mainHand).orElse(null);
            CapabilityItem candCap = EpicFightCapabilities.getItemCapability(candidate).orElse(null);
            if (mainHand.getItem() instanceof DaggerItem && candidate.getItem() instanceof DaggerItem) {
                return true;
            }
            if (mainHand.getItem() instanceof GloveItem && candidate.getItem() instanceof GloveItem) {
                return true;
            }
            if (mainCap != null && candCap != null
                    && mainCap.getWeaponCategory() == CapabilityItem.WeaponCategories.SWORD
                    && candCap.getWeaponCategory() == CapabilityItem.WeaponCategories.SWORD) {
                return true;
            }
            if (mainHand.getItem() instanceof SwordItem && !(mainHand.getItem() instanceof LongswordItem)
                    && candidate.getItem() instanceof SwordItem && !(candidate.getItem() instanceof LongswordItem)) {
                return true;
            }
            if (candCap != null && candCap.canBePlacedOffhand()
                    && mainCap != null && mainCap.getWeaponCategory() == candCap.getWeaponCategory()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Quick Slots (1-3) strictly accept consumables (food, potions) and custom utility scrolls.
     * Weapons, tools, armor, shields, and blocks are explicitly forbidden.
     */
    public static boolean isAllowedInQuickSlot(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.has(DataComponents.FOOD)) return true;
        if (stack.getItem() instanceof PotionItem) return true;
        if (stack.getItem() instanceof MmoPotionItem) return true;
        if (stack.getItem() instanceof AppearanceTicketItem) return true;
        if (stack.getItem() instanceof PassiveResetScrollItem) return true;
        if (stack.getItem() instanceof SkillResetScrollItem) return true;
        return false;
    }

    /**
     * Ensures the off-hand slot complies with the current main-hand weapon rule.
     * Safely moves any incompatible off-hand item into Backpack slots (9..35).
     * Returns false if backpack is completely full and could not move the item.
     */
    public static boolean enforceOffhandCompatibility(Inventory inv, boolean allowDropOnFull) {
        ItemStack main = inv.getItem(0);
        ItemStack off = inv.getItem(40);
        if (off.isEmpty() || isAllowedInOffhand(main, off)) {
            return true;
        }
        // Try to place into empty backpack slot (9..35)
        for (int i = 9; i < 36; i++) {
            if (inv.getItem(i).isEmpty()) {
                inv.setItem(i, off.copy());
                inv.setItem(40, ItemStack.EMPTY);
                inv.setChanged();
                return true;
            }
        }
        if (allowDropOnFull && inv.player != null) {
            inv.player.drop(off.copy(), false);
            inv.setItem(40, ItemStack.EMPTY);
            inv.setChanged();
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!player.isCreative() && !player.isSpectator()) {
            // Disable Q / Ctrl+Q throwing inside Inventory
            if (clickType == ClickType.THROW) {
                return;
            }
            // Disable accidental click-outside-window dropping in Survival
            if (slotId == -999 && !this.getCarried().isEmpty()) {
                return;
            }
        }

        // Identify Scroll click (both LEFT & RIGHT click) onto any Unidentified gear slot!
        if (slotId >= 0 && slotId < this.slots.size() && clickType == ClickType.PICKUP && !this.getCarried().isEmpty()
                && this.getCarried().getItem() instanceof yesman.epicfight.world.item.IdentifyScrollItem) {
            Slot targetSlot = this.slots.get(slotId);
            if (targetSlot.hasItem() && yesman.epicfight.world.gear.MmoGearData.isEquippableGear(targetSlot.getItem())
                    && !yesman.epicfight.world.gear.MmoGearData.isIdentified(targetSlot.getItem())) {
                if (!player.level().isClientSide()) {
                    boolean ok = yesman.epicfight.world.gear.MmoGearData.identify(targetSlot.getItem(), player);
                    if (ok) {
                        this.getCarried().shrink(1);
                        targetSlot.setChanged();
                        player.level().playSound(null, player.blockPosition(),
                                net.minecraft.sounds.SoundEvents.ENCHANTMENT_TABLE_USE,
                                net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, 1.25F);
                        player.level().playSound(null, player.blockPosition(),
                                net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                                net.minecraft.sounds.SoundSource.PLAYERS, 0.75F, 1.35F);
                        yesman.epicfight.world.gear.MmoGearData.GearRarity rarity =
                                yesman.epicfight.world.gear.MmoGearData.getRarity(targetSlot.getItem());
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.literal("Identified ")
                                        .withStyle(net.minecraft.ChatFormatting.GRAY)
                                        .append(targetSlot.getItem().getHoverName().copy())
                                        .append(net.minecraft.network.chat.Component.literal(" [" + rarity.name() + "]")
                                                .withStyle(switch (rarity) {
                                                    case UNCOMMON -> net.minecraft.ChatFormatting.GREEN;
                                                    case RARE -> net.minecraft.ChatFormatting.YELLOW;
                                                    case EPIC -> net.minecraft.ChatFormatting.LIGHT_PURPLE;
                                                    default -> net.minecraft.ChatFormatting.WHITE;
                                                })),
                                true
                        );
                        this.playerInventory.setChanged();
                        this.broadcastChanges();
                    }
                }
                return;
            }
        }

        // Prevent hotbar SWAP (keys 1-9) from putting forbidden items into Weapon/Offhand/Quick Slots
        if (clickType == ClickType.SWAP) {
            return;
        }

        // If placing an incompatible main-hand weapon while holding an off-hand item, safely eject offhand to bag first
        if (slotId == IDX_WEAPON && clickType == ClickType.PICKUP && !this.getCarried().isEmpty() && isWeaponItem(this.getCarried())) {
            ItemStack futureMain = this.getCarried();
            ItemStack currentOff = this.playerInventory.getItem(40);
            if (!currentOff.isEmpty() && !isAllowedInOffhand(futureMain, currentOff)) {
                boolean moved = false;
                for (int i = 9; i < 36; i++) {
                    if (this.playerInventory.getItem(i).isEmpty()) {
                        this.playerInventory.setItem(i, currentOff.copy());
                        this.playerInventory.setItem(40, ItemStack.EMPTY);
                        moved = true;
                        break;
                    }
                }
                if (!moved) {
                    // Backpack full — block equipping 2H weapon rather than losing offhand item
                    return;
                }
                this.playerInventory.setChanged();
            }
        }

        super.clicked(slotId, button, clickType, player);
        this.playerInventory.setChanged();
        this.broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < IDX_BAG_START || (index >= IDX_ACC_START && index < IDX_ACC_END)) {
            if (!this.moveItemStackTo(stack, IDX_BAG_START, IDX_BAG_END, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (yesman.epicfight.world.gear.MmoGearData.isEquippableGear(stack)
                    && (!yesman.epicfight.world.gear.MmoGearData.isIdentified(stack)
                    || !yesman.epicfight.world.gear.MmoGearRequirements.meets(player, stack))) {
                return ItemStack.EMPTY;
            }
            Equipable equipable = Equipable.get(stack);
            if (stack.getItem() instanceof AccessoryItem acc) {
                boolean moved = false;
                if (acc.getAccessoryType() == AccessoryItem.Type.RING) {
                    moved = this.moveItemStackTo(stack, IDX_RING1, IDX_RING2 + 1, false);
                } else if (acc.getAccessoryType() == AccessoryItem.Type.AMULET) {
                    moved = this.moveItemStackTo(stack, IDX_AMULET, IDX_AMULET + 1, false);
                } else if (acc.getAccessoryType() == AccessoryItem.Type.BRACELET) {
                    moved = this.moveItemStackTo(stack, IDX_BRACELET, IDX_BRACELET + 1, false);
                }
                if (!moved) return ItemStack.EMPTY;
            } else if (stack.getItem() instanceof ArmorItem && equipable != null) {
                int target = switch (equipable.getEquipmentSlot()) {
                    case HEAD -> IDX_HELMET;
                    case CHEST -> IDX_CHEST;
                    case LEGS -> IDX_LEGS;
                    case FEET -> IDX_BOOTS;
                    default -> -1;
                };
                if (target < 0 || !this.moveItemStackTo(stack, target, target + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (stack.getItem() instanceof ShieldItem) {
                if (!isAllowedInOffhand(this.playerInventory.getItem(0), stack)
                        || !this.moveItemStackTo(stack, IDX_OFFHAND, IDX_OFFHAND + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (isWeaponItem(stack)) {
                // If main weapon slot is empty -> equip there (eject incompatible offhand if needed)
                if (!this.slots.get(IDX_WEAPON).hasItem()) {
                    ItemStack currentOff = this.playerInventory.getItem(40);
                    if (!currentOff.isEmpty() && !isAllowedInOffhand(stack, currentOff)) {
                        boolean moved = false;
                        for (int i = 9; i < 36; i++) {
                            if (this.playerInventory.getItem(i).isEmpty()) {
                                this.playerInventory.setItem(i, currentOff.copy());
                                this.playerInventory.setItem(40, ItemStack.EMPTY);
                                moved = true;
                                break;
                            }
                        }
                        if (!moved) {
                            return ItemStack.EMPTY;
                        }
                    }
                    if (!this.moveItemStackTo(stack, IDX_WEAPON, IDX_WEAPON + 1, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!this.slots.get(IDX_OFFHAND).hasItem()
                        && isAllowedInOffhand(this.playerInventory.getItem(0), stack)) {
                    if (!this.moveItemStackTo(stack, IDX_OFFHAND, IDX_OFFHAND + 1, false)) {
                        return ItemStack.EMPTY;
                    }
                } else {
                    return ItemStack.EMPTY;
                }
            } else if (isAllowedInQuickSlot(stack)) {
                if (!this.moveItemStackTo(stack, IDX_QUICK_START, IDX_QUICK_END, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == copy.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        this.playerInventory.setChanged();
        this.broadcastChanges();
        return copy;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        enforceOffhandCompatibility(player.getInventory(), true);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }
}
