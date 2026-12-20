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
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShieldItem;
import yesman.epicfight.registry.entries.EpicFightMenuTypes;
import yesman.epicfight.world.item.AppearanceTicketItem;
import yesman.epicfight.world.item.MmoPotionItem;
import yesman.epicfight.world.item.PassiveResetScrollItem;

/**
 * PoE2-style MMORPG Equipment & Inventory container backed by the player's real Inventory.
 * Layout (220x222) flanks a central 3D Player Display Entity with:
 * - Left: Helmet, Leggings, Main Weapon (locked hand slot 0) + placeholder Ring 1 & Amulet
 * - Right: Chestplate, Boots, Off-Hand/Shield (slot 40) + placeholder Ring 2 & Bracelet
 * - Bottom: Quick Flask slots (1, 2, 3 -> inv slots 1..3) and 27-slot Backpack (inv slots 9..35)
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

    // Symmetrical item coordinates (top-left of 16x16 item, relative to leftPos/topPos)
    public static final int WEAPON_X = 44;
    public static final int WEAPON_Y = 48;
    public static final int OFFHAND_X = 160;
    public static final int OFFHAND_Y = 48;

    public static final int HELMET_X = 13;
    public static final int HELMET_Y = 29;
    public static final int LEGS_X = 13;
    public static final int LEGS_Y = 51;

    public static final int CHEST_X = 191;
    public static final int CHEST_Y = 29;
    public static final int BOOTS_X = 191;
    public static final int BOOTS_Y = 51;

    // Placeholder accessory visual slot positions (drawn by MmoInventoryScreen)
    public static final int RING1_X = 12;
    public static final int RING1_Y = 76;
    public static final int AMULET_X = 12;
    public static final int AMULET_Y = 98;
    public static final int RING2_X = 190;
    public static final int RING2_Y = 76;
    public static final int BRACELET_X = 190;
    public static final int BRACELET_Y = 98;

    public static final int PORTRAIT_X = 74;
    public static final int PORTRAIT_Y = 26;
    public static final int PORTRAIT_W = 72;
    public static final int PORTRAIT_H = 92;

    public static final int QUICK_X = 82;
    public static final int QUICK_Y = 133;
    public static final int BAG_X = 30;
    public static final int BAG_Y = 160;

    public static final int SHEATHE_X = 55;
    public static final int SHEATHE_Y = 132;
    public static final int SHEATHE_SIZE = 18;

    public static final int DROP_X = 147;
    public static final int DROP_Y = 132;
    public static final int DROP_W = 18;
    public static final int DROP_H = 18;

    public MmoInventoryMenu(int containerId, Inventory playerInventory) {
        super(EpicFightMenuTypes.MMO_INVENTORY.get(), containerId);

        // 0: Main Weapon (real inventory slot 0 — locked hand!)
        this.addSlot(new Slot(playerInventory, 0, WEAPON_X, WEAPON_Y));

        // 1: Off-Hand / Shield (real inventory slot 40)
        this.addSlot(new Slot(playerInventory, 40, OFFHAND_X, OFFHAND_Y));

        // 2: Helmet (39) — Left top
        this.addSlot(makeArmorSlot(playerInventory, 39, HELMET_X, HELMET_Y, EquipmentSlot.HEAD));
        // 3: Chestplate (38) — Right top
        this.addSlot(makeArmorSlot(playerInventory, 38, CHEST_X, CHEST_Y, EquipmentSlot.CHEST));
        // 4: Leggings (37) — Left second
        this.addSlot(makeArmorSlot(playerInventory, 37, LEGS_X, LEGS_Y, EquipmentSlot.LEGS));
        // 5: Boots (36) — Right second
        this.addSlot(makeArmorSlot(playerInventory, 36, BOOTS_X, BOOTS_Y, EquipmentSlot.FEET));

        // 6..8: Quick Flask / Consumable slots (real inventory slots 1, 2, 3 — NO weapons/armor allowed!)
        for (int i = 0; i < 3; i++) {
            this.addSlot(new Slot(playerInventory, 1 + i, QUICK_X + i * 20, QUICK_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isAllowedInQuickSlot(stack);
                }
            });
        }

        // 9..35: Backpack 9x3 grid (real inventory slots 9..35)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, 9 + row * 9 + col, BAG_X + col * 18, BAG_Y + row * 18));
            }
        }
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
                return equipable != null && equipable.getEquipmentSlot() == eq;
            }
        };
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
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < IDX_BAG_START) {
            if (!this.moveItemStackTo(stack, IDX_BAG_START, IDX_BAG_END, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            Equipable equipable = Equipable.get(stack);
            if (stack.getItem() instanceof ArmorItem && equipable != null) {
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
                if (!this.moveItemStackTo(stack, IDX_OFFHAND, IDX_OFFHAND + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.PICKAXES)) {
                if (!this.moveItemStackTo(stack, IDX_WEAPON, IDX_WEAPON + 1, false)) {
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
        return copy;
    }
}
