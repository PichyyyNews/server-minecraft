package yesman.epicfight.world.inventory;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.client.gui.screen.CharacterCreationScreen;
import yesman.epicfight.client.gui.screen.PassiveResetConfirmScreen;
import yesman.epicfight.client.gui.screen.SkillResetConfirmScreen;
import yesman.epicfight.config.ClientConfig;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPPickupNearestItem;
import yesman.epicfight.network.client.CPUseQuickSlot;
import yesman.epicfight.world.item.AppearanceTicketItem;
import yesman.epicfight.world.item.MmoShieldItem;
import yesman.epicfight.world.item.PassiveResetScrollItem;
import yesman.epicfight.world.item.SkillResetScrollItem;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Enforces MMORPG Survival rules:
 * - Auto-pickup is disabled; players walk near items and press F to pick up (with brief kneel pose).
 * - Q dropping is disabled; items are dropped strictly via the DROP slot inside MmoInventoryScreen.
 * - Main Hand stays locked on slot 0 (no scroll-wheel or 1-9 hotbar switching).
 * - Keys 1, 2, 3 hold-to-use Quick Flask / Consumable slots directly.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class MmoInventoryEvents {
    public static final double PICKUP_RANGE = 3.0D;
    private static final int KNEEL_DURATION_TICKS = 7; // ~0.35s

    // Snapshot of player inventory taken on LivingDeathEvent before dropAll() clears it
    private static final java.util.Map<UUID, java.util.List<ItemStack>> PENDING_DEATH_INVENTORIES = new java.util.concurrent.ConcurrentHashMap<>();

    // Client-side manual pickup & crouch animation state (UUID-keyed to avoid client-only imports in common classes)
    private static UUID clientKneelPlayerUuid = null;
    private static int clientKneelTicks = 0;
    private static ItemEntity clientNearestGroundItem = null;

    private MmoInventoryEvents() {}

    public static boolean isClientPickupKneeling(LivingEntity entity) {
        return entity != null
                && clientKneelTicks > 0
                && clientKneelPlayerUuid != null
                && clientKneelPlayerUuid.equals(entity.getUUID());
    }

    public static ItemEntity getClientNearestGroundItem() {
        return clientNearestGroundItem;
    }

    @SubscribeEvent
    public static void onItemPickupPre(ItemEntityPickupEvent.Pre event) {
        Player player = event.getPlayer();
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        // Disable automatic vacuum/walk-over pickup in Survival — must press F manually!
        event.setCanPickup(TriState.FALSE);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Inventory inv = player.getInventory();
            java.util.List<ItemStack> snapshot = new java.util.ArrayList<>(inv.getContainerSize());
            for (int i = 0; i < inv.getContainerSize(); i++) {
                snapshot.add(inv.getItem(i).copy());
            }
            PENDING_DEATH_INVENTORIES.put(player.getUUID(), snapshot);
        }
    }

    @SubscribeEvent
    public static void onPlayerDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof Player) {
            // Keep ALL items & equipment 100% on death
            event.getDrops().clear();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        PlayerAccessoryData.copyTag(event.getOriginal(), event.getEntity());
        if (event.isWasDeath()) {
            Player oldP = event.getOriginal();
            Player newP = event.getEntity();
            java.util.List<ItemStack> snapshot = PENDING_DEATH_INVENTORIES.remove(newP.getUUID());
            if (snapshot != null) {
                Inventory newInv = newP.getInventory();
                int count = Math.min(snapshot.size(), newInv.getContainerSize());
                for (int i = 0; i < count; i++) {
                    newInv.setItem(i, snapshot.get(i));
                }
                newInv.setChanged();
            } else {
                // Fallback if keepInventory was enabled
                newP.getInventory().replaceWith(oldP.getInventory());
            }
            newP.experienceLevel = oldP.experienceLevel;
            newP.experienceProgress = oldP.experienceProgress;
            newP.totalExperience = oldP.totalExperience;
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            PlayerAccessoryData.applyAttributes(sp);
            enforceServerSlotSync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            PlayerAccessoryData.applyAttributes(sp);
            enforceServerSlotSync(sp);
            sp.connection.send(new ClientboundSetExperiencePacket(sp.experienceProgress, sp.totalExperience, sp.experienceLevel));
        }
    }

    @SubscribeEvent
    public static void onServerPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.isCreative() || sp.isSpectator()) return;
        if (sp.getInventory().selected != 0) {
            sp.getInventory().selected = 0;
            sp.connection.send(new ClientboundSetCarriedItemPacket(0));
        }
    }

    private static void enforceServerSlotSync(ServerPlayer sp) {
        if (!sp.isCreative() && !sp.isSpectator()) {
            if (sp.getInventory().selected != 0) {
                sp.getInventory().selected = 0;
            }
            MmoInventoryMenu.enforceOffhandCompatibility(sp.getInventory(), true);
            sp.connection.send(new ClientboundSetCarriedItemPacket(0));
        }
        sp.inventoryMenu.sendAllDataToRemote();
    }

    /**
     * Inserts an ItemEntity strictly into Backpack slots (9..35).
     * Shared by the manual F-pickup server packet handler.
     */
    public static void insertIntoBackpack(Player player, ItemEntity itemEntity) {
        ItemStack stack = itemEntity.getItem();
        if (stack.isEmpty()) {
            return;
        }

        Inventory inv = player.getInventory();
        int before = stack.getCount();

        // Pass 1: merge with matching partial stacks in 9..35
        for (int i = 9; i < 36 && !stack.isEmpty(); i++) {
            ItemStack slotStack = inv.getItem(i);
            if (!slotStack.isEmpty() && ItemStack.isSameItemSameComponents(slotStack, stack)) {
                int space = slotStack.getMaxStackSize() - slotStack.getCount();
                if (space > 0) {
                    int move = Math.min(space, stack.getCount());
                    slotStack.grow(move);
                    stack.shrink(move);
                }
            }
        }
        // Pass 2: place remainder into empty slots in 9..35
        for (int i = 9; i < 36 && !stack.isEmpty(); i++) {
            if (inv.getItem(i).isEmpty()) {
                inv.setItem(i, stack.copy());
                stack.setCount(0);
            }
        }

        int picked = before - stack.getCount();
        if (picked > 0) {
            player.level().playSound(
                    null,
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_PICKUP,
                    SoundSource.PLAYERS,
                    0.25F,
                    ((player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.7F + 1.0F) * 2.0F
            );
            player.take(itemEntity, picked);
            if (stack.isEmpty()) {
                itemEntity.discard();
            } else {
                itemEntity.setItem(stack);
            }
            player.inventoryMenu.broadcastChanges();
            if (player.containerMenu != player.inventoryMenu) {
                player.containerMenu.broadcastChanges();
            }
        }
    }

    @EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
    public static final class Client {
        private Client() {}

        @SubscribeEvent
        public static void onClientTickPre(ClientTickEvent.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            // Always disable debug toggles/hitboxes/advanced tooltips (anti-cheat)
            if (mc.getEntityRenderDispatcher().shouldRenderHitBoxes()) {
                mc.getEntityRenderDispatcher().setRenderHitBoxes(false);
            }
            if (mc.options.advancedItemTooltips) {
                mc.options.advancedItemTooltips = false;
            }
            if (mc.getDebugOverlay().showDebugScreen()) {
                mc.getDebugOverlay().toggleOverlay();
            }

            LocalPlayer player = mc.player;
            if (player != null && !player.isCreative() && !player.isSpectator()) {
                // Force-hide Epic Fight debug & attribute overlays from regular players even if TOML is edited
                ClientConfig.showEpicFightAttributesInTooltip = false;
                ClientConfig.showTargetIndicator = false;
                ClientConfig.enableTargetEntityGuide = false;
                ClientConfig.healthBarVisibility = ClientConfig.HealthBarVisibility.NONE;
                ClientConfig.mineBlockGuideOption = ClientConfig.BlockGuideOptions.NONE;

                // MUST run in Pre tick BEFORE Minecraft.handleKeybinds() processes Q/F/E and 1-9 hotbar keys!
                if (player.getInventory().selected != 0) {
                    player.getInventory().selected = 0;
                }
                for (int i = 0; i < mc.options.keyHotbarSlots.length; i++) {
                    mc.options.keyHotbarSlots[i].setDown(false);
                    while (mc.options.keyHotbarSlots[i].consumeClick()) {}
                }
                mc.options.keyDrop.setDown(false);
                while (mc.options.keyDrop.consumeClick()) {}
                mc.options.keySwapOffhand.setDown(false);
                while (mc.options.keySwapOffhand.consumeClick()) {}
                mc.options.keyInventory.setDown(false);
                while (mc.options.keyInventory.consumeClick()) {}
                if (mc.options.keyChat.getKey().getValue() == GLFW.GLFW_KEY_T) {
                    mc.options.keyChat.setDown(false);
                    while (mc.options.keyChat.consumeClick()) {}
                }
            }
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;

            if (clientKneelTicks > 0) {
                clientKneelTicks--;
                if (clientKneelTicks == 0) {
                    clientKneelPlayerUuid = null;
                }
            }

            if (player != null && !player.isCreative() && !player.isSpectator()) {
                if (player.getInventory().selected != 0) {
                    player.getInventory().selected = 0;
                }
                // Keep draining in Post as well so nothing leaks between ticks
                for (int i = 0; i < mc.options.keyHotbarSlots.length; i++) {
                    while (mc.options.keyHotbarSlots[i].consumeClick()) {}
                }
                while (mc.options.keyDrop.consumeClick()) {}
                while (mc.options.keySwapOffhand.consumeClick()) {}
                while (mc.options.keyInventory.consumeClick()) {}
                if (mc.options.keyChat.getKey().getValue() == GLFW.GLFW_KEY_T) {
                    while (mc.options.keyChat.consumeClick()) {}
                }

                // Track nearest ground item for [F] HUD prompt & manual pickup
                if (mc.screen == null && player.isAlive()) {
                    AABB box = player.getBoundingBox().inflate(PICKUP_RANGE, 1.8D, PICKUP_RANGE);
                    List<ItemEntity> nearby = player.level().getEntitiesOfClass(
                            ItemEntity.class,
                            box,
                            ie -> ie.isAlive() && !ie.isRemoved() && !ie.getItem().isEmpty()
                    );
                    clientNearestGroundItem = nearby.stream()
                            .filter(ie -> player.distanceToSqr(ie) <= PICKUP_RANGE * PICKUP_RANGE)
                            .min(Comparator.comparingDouble(player::distanceToSqr))
                            .orElse(null);
                } else {
                    clientNearestGroundItem = null;
                }

                // Tick or cancel active hold-to-use on Quick Slots 1-3
                int activeSlot = QuickSlotUseManager.getClientActiveSlot();
                if (activeSlot >= 1 && activeSlot <= 3) {
                    int keyCode = GLFW.GLFW_KEY_1 + (activeSlot - 1);
                    boolean keyDown = InputConstants.isKeyDown(mc.getWindow().getWindow(), keyCode);
                    ItemStack activeStack = player.getInventory().getItem(activeSlot);
                    if (mc.screen != null || !keyDown || !QuickSlotUseManager.canHoldConsume(player, activeStack)) {
                        QuickSlotUseManager.cancelClientHold();
                        EpicFightNetworkManager.sendToServer(new CPUseQuickSlot(activeSlot, CPUseQuickSlot.ACTION_CANCEL));
                    } else {
                        QuickSlotUseManager.tickClientHold();
                    }
                }
            } else {
                clientNearestGroundItem = null;
                if (QuickSlotUseManager.getClientActiveSlot() != -1) {
                    QuickSlotUseManager.cancelClientHold();
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.LOW)
        public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (mc.screen == null && player != null && !player.isCreative() && !player.isSpectator()) {
                // Allow third-person camera zoom (handled by CameraZoomClient at HIGH priority);
                // only cancel hotbar scroll in first-person.
                if (mc.options.getCameraType().isFirstPerson()) {
                    event.setCanceled(true);
                } else {
                    player.getInventory().selected = 0;
                }
            }
        }

        @SubscribeEvent
        public static void onKeyInput(InputEvent.Key event) {
            int action = event.getAction();
            if (action != GLFW.GLFW_PRESS && action != GLFW.GLFW_RELEASE) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || player.isCreative() || player.isSpectator()) {
                return;
            }

            int key = event.getKey();
            int scan = event.getScanCode();
            if (mc.screen == null) {
                for (int i = 0; i < mc.options.keyHotbarSlots.length; i++) {
                    if (mc.options.keyHotbarSlots[i].matches(key, scan)) {
                        mc.options.keyHotbarSlots[i].setDown(false);
                        while (mc.options.keyHotbarSlots[i].consumeClick()) {}
                    }
                }
                if (mc.options.keyDrop.matches(key, scan)) {
                    mc.options.keyDrop.setDown(false);
                    while (mc.options.keyDrop.consumeClick()) {}
                }
                if (mc.options.keySwapOffhand.matches(key, scan)) {
                    mc.options.keySwapOffhand.setDown(false);
                    while (mc.options.keySwapOffhand.consumeClick()) {}
                }
                if (mc.options.keyInventory.matches(key, scan)) {
                    mc.options.keyInventory.setDown(false);
                    while (mc.options.keyInventory.consumeClick()) {}
                }
                if (mc.options.keyChat.getKey().getValue() == GLFW.GLFW_KEY_T && mc.options.keyChat.matches(key, scan)) {
                    mc.options.keyChat.setDown(false);
                    while (mc.options.keyChat.consumeClick()) {}
                }
            }

            if (action == GLFW.GLFW_PRESS && mc.screen == null && key == GLFW.GLFW_KEY_F) {
                if (clientNearestGroundItem != null && clientNearestGroundItem.isAlive()) {
                    clientKneelPlayerUuid = player.getUUID();
                    clientKneelTicks = KNEEL_DURATION_TICKS;
                    EpicFightNetworkManager.sendToServer(new CPPickupNearestItem(clientNearestGroundItem.getId()));
                } else if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr
                        && bhr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                        && yesman.epicfight.world.mmo.MmoWorldProtection.isAllowedInteractBlock(player.level().getBlockState(bhr.getBlockPos()))) {
                    EpicFightNetworkManager.sendToServer(new yesman.epicfight.network.client.CPInteractBlock(bhr.getBlockPos()));
                }
                return;
            }

            if (key == GLFW.GLFW_KEY_1 || key == GLFW.GLFW_KEY_2 || key == GLFW.GLFW_KEY_3) {
                int slot = 1 + (key - GLFW.GLFW_KEY_1);
                if (action == GLFW.GLFW_RELEASE) {
                    if (QuickSlotUseManager.getClientActiveSlot() == slot) {
                        QuickSlotUseManager.cancelClientHold();
                        EpicFightNetworkManager.sendToServer(new CPUseQuickSlot(slot, CPUseQuickSlot.ACTION_CANCEL));
                    }
                    return;
                }
                if (mc.screen != null) {
                    return;
                }
                ItemStack stack = player.getInventory().getItem(slot);
                if (!stack.isEmpty() && MmoInventoryMenu.isAllowedInQuickSlot(stack)) {
                    if (stack.getItem() instanceof AppearanceTicketItem) {
                        mc.setScreen(new CharacterCreationScreen());
                    } else if (stack.getItem() instanceof PassiveResetScrollItem) {
                        mc.setScreen(new PassiveResetConfirmScreen());
                    } else if (stack.getItem() instanceof SkillResetScrollItem) {
                        mc.setScreen(new SkillResetConfirmScreen());
                    } else if (QuickSlotUseManager.canHoldConsume(player, stack) && QuickSlotUseManager.getClientActiveSlot() != slot) {
                        int duration = stack.getUseDuration(player);
                        if (duration <= 0) duration = 32;
                        QuickSlotUseManager.startClientHold(player.getUUID(), slot, stack, duration);
                        EpicFightNetworkManager.sendToServer(new CPUseQuickSlot(slot, CPUseQuickSlot.ACTION_START));
                    }
                }
                player.getInventory().selected = 0;
            } else if (action == GLFW.GLFW_PRESS && mc.screen == null && key >= GLFW.GLFW_KEY_4 && key <= GLFW.GLFW_KEY_9) {
                player.getInventory().selected = 0;
            }
        }

        @SubscribeEvent
        public static void onMovementInput(MovementInputUpdateEvent event) {
            Player player = event.getEntity();
            if (player != null && player.isUsingItem() && player.getUseItem().getItem() instanceof MmoShieldItem shield && shield.isHeavy()) {
                // Tower Shield slows player slightly more while actively blocking
                event.getInput().forwardImpulse *= 0.65F;
                event.getInput().leftImpulse *= 0.65F;
            }
        }
    }
}
