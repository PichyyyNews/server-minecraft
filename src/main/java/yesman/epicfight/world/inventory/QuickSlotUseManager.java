package yesman.epicfight.world.inventory;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ThrowablePotionItem;
import yesman.epicfight.world.item.MmoPotionItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import yesman.epicfight.main.EpicFightMod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side manager for hold-to-use consumables in Quick Slots 1-3.
 * Plays authentic eat/drink sounds and particles while holding the key,
 * and completes consumption only when held for the item's full use duration.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class QuickSlotUseManager {
    private static final class ActiveUse {
        final int slot;
        final ItemStack snapshot;
        final int totalDuration;
        int elapsed;

        ActiveUse(int slot, ItemStack snapshot, int totalDuration) {
            this.slot = slot;
            this.snapshot = snapshot;
            this.totalDuration = Math.max(1, totalDuration);
            this.elapsed = 0;
        }
    }

    private static final Map<UUID, ActiveUse> ACTIVE = new ConcurrentHashMap<>();

    // Client-side mirror for HUD progress overlay, animation, and held-item rendering
    private static UUID clientActivePlayerUuid = null;
    private static int clientActiveSlot = -1;
    private static ItemStack clientActiveStack = ItemStack.EMPTY;
    private static int clientElapsed = 0;
    private static int clientDuration = 1;

    private QuickSlotUseManager() {}

    public static boolean canHoldConsume(Player player, ItemStack stack) {
        if (stack.isEmpty() || !MmoInventoryMenu.isAllowedInQuickSlot(stack)) {
            return false;
        }
        if (stack.getItem() instanceof ThrowablePotionItem) {
            return false;
        }
        if (stack.getItem() instanceof PotionItem || stack.getItem() instanceof MmoPotionItem) {
            return true;
        }
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null) {
            return player.canEat(food.canAlwaysEat());
        }
        return false;
    }

    public static void startServerUse(ServerPlayer player, int slot) {
        if (slot < 1 || slot > 3) return;
        ItemStack stack = player.getInventory().getItem(slot);
        if (!canHoldConsume(player, stack)) return;

        int duration = stack.getUseDuration(player);
        if (duration <= 0) duration = 32;
        ACTIVE.put(player.getUUID(), new ActiveUse(slot, stack.copy(), duration));
    }

    public static void cancelServerUse(ServerPlayer player) {
        ACTIVE.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ActiveUse use = ACTIVE.get(player.getUUID());
        if (use == null) return;

        ItemStack current = player.getInventory().getItem(use.slot);
        if (player.isDeadOrDying() || current.isEmpty() || !ItemStack.isSameItem(current, use.snapshot) || !canHoldConsume(player, current)) {
            ACTIVE.remove(player.getUUID());
            return;
        }

        use.elapsed++;
        boolean isPotion = current.getItem() instanceof PotionItem || current.getItem() instanceof MmoPotionItem;

        // Play authentic eating/drinking sounds & crumbs every 4 ticks
        if (use.elapsed % 4 == 0 && use.elapsed < use.totalDuration) {
            player.level().playSound(
                    null,
                    player.getX(), player.getY(), player.getZ(),
                    isPotion ? SoundEvents.GENERIC_DRINK : SoundEvents.GENERIC_EAT,
                    SoundSource.PLAYERS,
                    0.5F + 0.5F * player.getRandom().nextFloat(),
                    (player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.2F + 1.0F
            );
            if (!isPotion && player.level() instanceof ServerLevel serverLevel) {
                Vec3 look = player.getLookAngle();
                serverLevel.sendParticles(
                        new ItemParticleOption(ParticleTypes.ITEM, current),
                        player.getX() + look.x * 0.45D,
                        player.getEyeY() - 0.15D + look.y * 0.3D,
                        player.getZ() + look.z * 0.45D,
                        4,
                        0.08D, 0.08D, 0.08D,
                        0.05D
                );
            }
        }

        if (use.elapsed >= use.totalDuration) {
            ACTIVE.remove(player.getUUID());
            ItemStack result = current.finishUsingItem(player.level(), player);
            // Never place empty bottles back into Quick Slots 1-3 — always route to Backpack (9..35)!
            if (result.is(Items.GLASS_BOTTLE)) {
                routeEmptyBottleToBackpack(player, result);
                result = ItemStack.EMPTY;
            }
            player.getInventory().setItem(use.slot, result);
            if (!isPotion) {
                player.level().playSound(
                        null,
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.PLAYER_BURP,
                        SoundSource.PLAYERS,
                        0.5F,
                        player.getRandom().nextFloat() * 0.1F + 0.9F
                );
            }
            player.inventoryMenu.broadcastChanges();
            if (player.containerMenu != player.inventoryMenu) {
                player.containerMenu.broadcastChanges();
            }
        }
    }

    /**
     * Inserts an empty bottle strictly into Backpack slots (9..35), merging matching stacks first.
     * Drops on the ground only if the backpack is completely full.
     */
    public static void routeEmptyBottleToBackpack(Player player, ItemStack empty) {
        if (empty.isEmpty()) return;
        var inv = player.getInventory();
        for (int i = 9; i < 36 && !empty.isEmpty(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, empty)) {
                int space = s.getMaxStackSize() - s.getCount();
                if (space > 0) {
                    int move = Math.min(space, empty.getCount());
                    s.grow(move);
                    empty.shrink(move);
                }
            }
        }
        for (int i = 9; i < 36 && !empty.isEmpty(); i++) {
            if (inv.getItem(i).isEmpty()) {
                inv.setItem(i, empty.copy());
                empty.setCount(0);
            }
        }
        if (!empty.isEmpty()) {
            player.drop(empty, false);
        }
        inv.setChanged();
    }

    // --- Client HUD mirror & animation/render helpers (strictly isolated from server ACTIVE map) ---
    public static void startClientHold(UUID playerUuid, int slot, ItemStack stack, int durationTicks) {
        clientActivePlayerUuid = playerUuid;
        clientActiveSlot = slot;
        clientActiveStack = stack.copy();
        clientElapsed = 0;
        clientDuration = Math.max(1, durationTicks);
    }

    public static void tickClientHold() {
        if (clientActiveSlot >= 1 && clientActiveSlot <= 3) {
            clientElapsed++;
            if (clientElapsed >= clientDuration) {
                cancelClientHold();
            }
        }
    }

    public static void cancelClientHold() {
        clientActivePlayerUuid = null;
        clientActiveSlot = -1;
        clientActiveStack = ItemStack.EMPTY;
        clientElapsed = 0;
        clientDuration = 1;
    }

    public static int getClientActiveSlot() {
        return clientActiveSlot;
    }

    public static boolean isClientEntityConsuming(LivingEntity entity) {
        return entity != null
                && clientActivePlayerUuid != null
                && clientActiveSlot >= 1
                && !clientActiveStack.isEmpty()
                && clientActivePlayerUuid.equals(entity.getUUID());
    }

    public static boolean isClientEntityConsumingPotion(LivingEntity entity) {
        return isClientEntityConsuming(entity) && (clientActiveStack.getItem() instanceof PotionItem || clientActiveStack.getItem() instanceof MmoPotionItem);
    }

    public static ItemStack getClientRenderOverride(LivingEntity entity) {
        return isClientEntityConsuming(entity) ? clientActiveStack : ItemStack.EMPTY;
    }

    public static float getClientHoldProgress(int slot) {
        if (clientActiveSlot != slot || clientDuration <= 0) return 0.0F;
        return Math.min(1.0F, clientElapsed / (float) clientDuration);
    }
}
