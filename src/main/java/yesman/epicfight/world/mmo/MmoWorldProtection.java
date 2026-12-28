package yesman.epicfight.world.mmo;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.NameTagItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.inventory.MmoInventoryMenu;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side MMORPG World Protection & Anti-Exploit Lockdown:
 * - Blocks all block breaking, placing, trampling, tool modifications, fluid placement, and explosion block damage.
 * - Blocks raw right-click / left-click on blocks; Doors, Fence Gates, Buttons, and Levers are operated strictly via F-key (CPInteractBlock).
 * - Protects decoration/NPC entities (ArmorStands, ItemFrames, Paintings, LeashKnots, Villagers, Vehicles, EndCrystals).
 * - Blocks vanilla GUIs (crafting, chests, furnaces, anvils, villagers, etc.) except MmoInventoryMenu.
 * - Disables natural mob/animal/NPC spawning (keeps Spawner, Spawn Egg, Command, and Summoned spawns).
 * - Blocks Nether/End dimension travel, bed sleeping/spawn changes, and vehicle mounting.
 * - Restricts non-OP commands to messaging & help only (/msg, /w, /tell, /r, /help).
 * - Enforces ItemToss guard (drops only via MmoInventoryMenu DROP slot) and smart Anti-Fly (allows legitimate skill leaps).
 *
 * Players in Creative or Spectator mode bypass restrictions so admins/builders can maintain the map.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class MmoWorldProtection {
    private static final Set<String> ALLOWED_PLAYER_COMMANDS = Set.of("msg", "w", "tell", "r", "help");
    private static final int ANTIFLY_MAX_HOVER_TICKS = 45;
    private static final int SKILL_FLIGHT_GRACE_TICKS = 80;

    /** True only inside CPDropCarriedItem.handle so raw drops / packet exploits are rejected. */
    private static final ThreadLocal<Boolean> ALLOW_DROP_SCOPE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final Map<UUID, Integer> AIRBORNE_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SKILL_GRACE_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Vec3> LAST_SAFE_GROUND = new ConcurrentHashMap<>();

    private MmoWorldProtection() {}

    public static boolean isExempt(Player player) {
        return player != null && (player.isCreative() || player.isSpectator());
    }

    public static boolean isAllowedInteractBlock(BlockState state) {
        if (state == null) return false;
        if (state.getBlock() instanceof DoorBlock door) {
            return door.type() != BlockSetType.IRON;
        }
        return state.getBlock() instanceof FenceGateBlock
                || state.getBlock() instanceof ButtonBlock
                || state.getBlock() instanceof LeverBlock;
    }

    public static void runWithAllowedDrop(Runnable action) {
        ALLOW_DROP_SCOPE.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            ALLOW_DROP_SCOPE.set(Boolean.FALSE);
        }
    }

    public static void markSkillFlightGrace(ServerPlayer player) {
        if (player != null && player.level() != null) {
            SKILL_GRACE_UNTIL.put(player.getUUID(), player.level().getGameTime() + SKILL_FLIGHT_GRACE_TICKS);
            AIRBORNE_TICKS.put(player.getUUID(), 0);
        }
    }

    private static boolean isProtectedDecorationEntity(Entity entity) {
        return entity instanceof ArmorStand
                || entity instanceof HangingEntity
                || entity instanceof ItemFrame
                || entity instanceof LeashFenceKnotEntity
                || entity instanceof AbstractVillager
                || entity instanceof Boat
                || entity instanceof AbstractMinecart
                || entity instanceof EndCrystal;
    }

    private static boolean isForbiddenVanillaItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return item instanceof BlockItem
                || item instanceof BucketItem
                || item instanceof FlintAndSteelItem
                || item instanceof FireChargeItem
                || item instanceof BoneMealItem
                || item instanceof SpawnEggItem
                || item instanceof EnderpearlItem
                || item instanceof BoatItem
                || item instanceof MinecartItem
                || item instanceof ArmorStandItem
                || item instanceof HangingEntityItem
                || item instanceof EndCrystalItem
                || item instanceof LeadItem
                || item instanceof NameTagItem
                || item instanceof EggItem
                || item instanceof FireworkRocketItem
                || item == Items.CHORUS_FRUIT;
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        var rules = event.getServer().getGameRules();
        rules.getRule(GameRules.RULE_MOBGRIEFING).set(false, event.getServer());
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, event.getServer());
        rules.getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, event.getServer());
        rules.getRule(GameRules.RULE_DOINSOMNIA).set(false, event.getServer());
        rules.getRule(GameRules.RULE_DO_PATROL_SPAWNING).set(false, event.getServer());
        rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(false, event.getServer());
        rules.getRule(GameRules.RULE_DO_WARDEN_SPAWNING).set(false, event.getServer());
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, event.getServer());
        rules.getRule(GameRules.RULE_FORGIVE_DEAD_PLAYERS).set(true, event.getServer());
        rules.getRule(GameRules.RULE_UNIVERSAL_ANGER).set(false, event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!isExempt(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player) {
            if (!isExempt(player)) {
                event.setCanceled(true);
            }
        } else {
            // Prevent mobs (Enderman, Wither, Snow Golem, etc.) from altering the built map
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMultiBlockPlace(BlockEvent.EntityMultiPlaceEvent event) {
        if (event.getEntity() instanceof Player player) {
            if (!isExempt(player)) {
                event.setCanceled(true);
            }
        } else {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockToolMod(BlockEvent.BlockToolModificationEvent event) {
        if (event.getPlayer() != null && !isExempt(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFluidPlaceBlock(BlockEvent.FluidPlaceBlockEvent event) {
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        event.getAffectedBlocks().clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!isExempt(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!isExempt(event.getEntity())) {
            // Deny ALL block interaction (chests, furnaces, crafting, doors, beds, levers, etc.)
            // while still allowing shields, bows, and consumables (RightClickItem) unless forbidden.
            event.setUseBlock(TriState.FALSE);
            if (isForbiddenVanillaItem(event.getItemStack())) {
                event.setUseItem(TriState.FALSE);
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!isExempt(event.getEntity()) && isForbiddenVanillaItem(event.getItemStack())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!isExempt(event.getEntity()) && isProtectedDecorationEntity(event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!isExempt(event.getEntity()) && isProtectedDecorationEntity(event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!isExempt(event.getEntity()) && isProtectedDecorationEntity(event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        Player player = event.getEntity();
        if (isExempt(player)) return;
        var container = event.getContainer();
        if (!(container instanceof MmoInventoryMenu) && !(container instanceof InventoryMenu)) {
            player.closeContainer();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMobSpawnPositionCheck(MobSpawnEvent.PositionCheck event) {
        MobSpawnType type = event.getSpawnType();
        if (type == MobSpawnType.NATURAL
                || type == MobSpawnType.CHUNK_GENERATION
                || type == MobSpawnType.PATROL
                || type == MobSpawnType.STRUCTURE
                || type == MobSpawnType.REINFORCEMENT
                || type == MobSpawnType.BREEDING
                || type == MobSpawnType.CONVERSION) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDimensionTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof Player player && !isExempt(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerSetSpawn(PlayerSetSpawnEvent event) {
        if (!isExempt(event.getEntity()) && !event.isForced()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCanPlayerSleep(CanPlayerSleepEvent event) {
        if (!isExempt(event.getEntity())) {
            event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityMount(EntityMountEvent event) {
        if (event.isMounting() && event.getEntityMounting() instanceof Player player && !isExempt(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onItemToss(ItemTossEvent event) {
        Player player = event.getPlayer();
        if (player == null || isExempt(player) || Boolean.TRUE.equals(ALLOW_DROP_SCOPE.get())) {
            return;
        }
        ItemStack stack = event.getEntity().getItem().copy();
        event.setCanceled(true);
        if (!stack.isEmpty() && !player.getInventory().add(stack)) {
            // Inventory full: keep in cursor / backpack safety fallback — never spawn illegally tossed items
            if (player instanceof ServerPlayer sp) {
                sp.inventoryMenu.broadcastChanges();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCommand(CommandEvent event) {
        CommandSourceStack src = event.getParseResults().getContext().getSource();
        if (!(src.getEntity() instanceof ServerPlayer player) || src.hasPermission(2)) {
            return;
        }
        String raw = event.getParseResults().getReader().getString().trim();
        if (raw.startsWith("/")) {
            raw = raw.substring(1);
        }
        if (raw.isEmpty()) return;
        int space = raw.indexOf(' ');
        String root = (space >= 0 ? raw.substring(0, space) : raw).toLowerCase(Locale.ROOT);
        // Strip namespace prefix like minecraft:msg
        int colon = root.indexOf(':');
        if (colon >= 0) {
            root = root.substring(colon + 1);
        }
        if (!ALLOWED_PLAYER_COMMANDS.contains(root)) {
            event.setCanceled(true);
            player.sendSystemMessage(
                    Component.literal("[MMO] ").withStyle(ChatFormatting.GOLD)
                            .append(Component.literal("This command is disabled.").withStyle(ChatFormatting.RED)),
                    true
            );
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        AIRBORNE_TICKS.remove(uuid);
        SKILL_GRACE_UNTIL.remove(uuid);
        LAST_SAFE_GROUND.remove(uuid);
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || !sp.isAlive() || isExempt(sp)) {
            return;
        }
        UUID uuid = sp.getUUID();
        long now = sp.level().getGameTime();

        if (sp.onGround() || sp.isInWater() || sp.isInLava() || sp.onClimbable()
                || sp.isFallFlying() || sp.isPassenger() || sp.isNoGravity()
                || sp.hasEffect(MobEffects.LEVITATION) || sp.hasEffect(MobEffects.SLOW_FALLING)) {
            if (sp.onGround()) {
                LAST_SAFE_GROUND.put(uuid, sp.position());
            }
            AIRBORNE_TICKS.put(uuid, 0);
            return;
        }

        // Allow falling freely or airborne during active skill leaps
        Long graceUntil = SKILL_GRACE_UNTIL.get(uuid);
        if ((graceUntil != null && now <= graceUntil) || sp.getDeltaMovement().y < -0.18D) {
            AIRBORNE_TICKS.put(uuid, 0);
            return;
        }

        int air = AIRBORNE_TICKS.getOrDefault(uuid, 0) + 1;
        AIRBORNE_TICKS.put(uuid, air);
        if (air > ANTIFLY_MAX_HOVER_TICKS) {
            Vec3 safe = LAST_SAFE_GROUND.get(uuid);
            if (safe != null && sp.level() instanceof ServerLevel sl) {
                sp.teleportTo(sl, safe.x, safe.y, safe.z, sp.getYRot(), sp.getXRot());
                sp.setDeltaMovement(Vec3.ZERO);
                sp.resetFallDistance();
            }
            AIRBORNE_TICKS.put(uuid, 0);
        }
    }

    /** Utility used by CPInteractBlock after verifying range and block allowlist. */
    public static boolean isWithinInteractRange(ServerPlayer player, BlockPos pos) {
        return player.blockPosition().distSqr(pos) <= 25.0D
                && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= 22.0D;
    }
}
