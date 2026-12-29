package yesman.epicfight.world.mmo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Momentum Sprint system:
 * - After sprinting continuously for 1.5 seconds (30 ticks), the player enters Momentum Sprint:
 *   gains +15% movement speed (synced automatically via AttributeModifier) and switches to the
 *   full-body Mixamo Running animation (LivingMotions.SPRINT_MOMENTUM).
 * - Includes a small grace buffer so brief jump-sprints / bumps never cancel buildup prematurely.
 * - Taking damage during Momentum Sprint breaks momentum immediately and chains:
 *     MIXAMO_FALL_FLAT (2.53s / 51 ticks) -> MIXAMO_STANDING_UP (~2.18s / 44 ticks at 2.15x speed)
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class MmoSprintMomentumHandler {
    public static final ResourceLocation MOD_SPRINT_MOMENTUM = EpicFightMod.identifier("mmo_sprint_momentum");
    private static final double MAX_SPEED_BONUS = 0.15D; // Ramps smoothly 0% -> +15%
    private static final int BUILDUP_TICKS = 40;         // 2.0 seconds
    private static final int SPEED_STEP_TICKS = 4;       // Update modifier smoothly every 0.2s (10 steps)
    private static final int GRACE_TICKS = 6;            // brief bump / jump tolerance
    private static final int FALL_FLAT_TICKS = 50;       // ~2.50s before chaining into Standing Up
    private static final int STANDING_UP_TICKS = 44;     // 4.70s / 2.15x = ~2.18s

    private static final Map<UUID, Integer> SPRINT_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> GRACE_LEFT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> STAND_UP_AT_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LOCK_UNTIL_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> LAST_X = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> LAST_Z = new ConcurrentHashMap<>();

    // Local client prediction mirror so animation switches immediately at 1.5s without waiting for attribute packet
    private static volatile int clientSprintTicks = 0;
    private static volatile int clientGraceLeft = 0;
    private static volatile boolean clientMomentumActive = false;

    private MmoSprintMomentumHandler() {}

    /**
     * Checks server AttributeModifier (automatically synced to all tracking clients for remote players)
     * plus local client prediction so the local player sees MIXAMO_SPRINT_RUNNING immediately.
     */
    public static boolean isMomentumActive(Player player) {
        if (player == null) return false;
        if (player.level().isClientSide() && Client.isLocalMomentum(player)) {
            return true;
        }
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeModifier mod = attr != null ? attr.getModifier(MOD_SPRINT_MOMENTUM) : null;
        return mod != null && mod.amount() >= MAX_SPEED_BONUS - 0.005D;
    }

    /** True while the player is locked in Fall Flat or Standing Up (blocks standing flinch hit reactions). */
    public static boolean isPlayingFallOrGetup(PlayerPatch<?> patch) {
        if (patch == null) return false;
        if (patch.getOriginal() != null && !patch.getOriginal().level().isClientSide()) {
            Long lockUntil = LOCK_UNTIL_TICK.get(patch.getOriginal().getUUID());
            if (lockUntil != null && patch.getOriginal().level().getGameTime() < lockUntil) {
                return true;
            }
        }
        var currentAnim = patch.getAnimator().getPlayerFor(null).getRealAnimation();
        return (Animations.MIXAMO_FALL_FLAT != null && currentAnim == Animations.MIXAMO_FALL_FLAT)
                || (Animations.MIXAMO_STANDING_UP != null && currentAnim == Animations.MIXAMO_STANDING_UP);
    }

    private static void setMomentumSpeed(ServerPlayer sp, double bonus) {
        AttributeInstance attr = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        AttributeModifier existing = attr.getModifier(MOD_SPRINT_MOMENTUM);
        if (bonus <= 0.001D) {
            if (existing != null) {
                attr.removeModifier(MOD_SPRINT_MOMENTUM);
            }
            return;
        }
        if (existing != null && Math.abs(existing.amount() - bonus) < 0.001D) {
            return;
        }
        attr.removeModifier(MOD_SPRINT_MOMENTUM);
        attr.addTransientModifier(new AttributeModifier(
                MOD_SPRINT_MOMENTUM, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID uuid = sp.getUUID();
        long now = sp.level().getGameTime();

        double prevX = LAST_X.getOrDefault(uuid, sp.getX());
        double prevZ = LAST_Z.getOrDefault(uuid, sp.getZ());
        double dx = sp.getX() - prevX;
        double dz = sp.getZ() - prevZ;
        LAST_X.put(uuid, sp.getX());
        LAST_Z.put(uuid, sp.getZ());

        if (!sp.isAlive() || sp.isSpectator()) {
            clearPlayer(uuid, sp);
            return;
        }

        // Chain Fall Flat -> Standing Up smoothly once Fall Flat completes
        Long standAt = STAND_UP_AT_TICK.get(uuid);
        if (standAt != null && now >= standAt) {
            STAND_UP_AT_TICK.remove(uuid);
            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(sp, ServerPlayerPatch.class);
            if (patch != null && Animations.MIXAMO_STANDING_UP != null) {
                patch.playAnimationSynchronized(Animations.MIXAMO_STANDING_UP, 0.10F);
            }
        }

        // Keep player grounded & unable to sprint until BOTH Fall Flat + Standing Up finish
        Long lockUntil = LOCK_UNTIL_TICK.get(uuid);
        if (lockUntil != null) {
            if (now < lockUntil) {
                SPRINT_TICKS.put(uuid, 0);
                GRACE_LEFT.put(uuid, 0);
                setMomentumSpeed(sp, 0.0D);
                if (sp.isSprinting()) {
                    sp.setSprinting(false);
                }
                return;
            } else {
                LOCK_UNTIL_TICK.remove(uuid);
                STAND_UP_AT_TICK.remove(uuid);
            }
        }

        boolean moving = (dx * dx + dz * dz) > 0.0008D;
        boolean validSprint = sp.isSprinting()
                && moving
                && !sp.isCrouching()
                && !sp.isUsingItem()
                && !sp.isInWater()
                && !sp.isInLava()
                && !sp.isPassenger()
                && !sp.isFallFlying();

        if (validSprint) {
            int ticks = SPRINT_TICKS.getOrDefault(uuid, 0) + 1;
            SPRINT_TICKS.put(uuid, ticks);
            GRACE_LEFT.put(uuid, GRACE_TICKS);
            if (ticks >= BUILDUP_TICKS) {
                setMomentumSpeed(sp, MAX_SPEED_BONUS);
            } else if (ticks % SPEED_STEP_TICKS == 0) {
                double frac = Math.min(1.0D, ticks / (double) BUILDUP_TICKS);
                setMomentumSpeed(sp, MAX_SPEED_BONUS * frac);
            }
        } else {
            int grace = GRACE_LEFT.getOrDefault(uuid, 0);
            if (grace > 0 && sp.isSprinting()) {
                GRACE_LEFT.put(uuid, grace - 1);
            } else {
                SPRINT_TICKS.put(uuid, 0);
                GRACE_LEFT.put(uuid, 0);
                setMomentumSpeed(sp, 0.0D);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onPlayerDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.level().isClientSide() || !sp.isAlive() || sp.isCreative() || sp.isSpectator()) return;
        if (event.getNewDamage() <= 0.01F) return;

        UUID uuid = sp.getUUID();
        long now = sp.level().getGameTime();
        Long existingLock = LOCK_UNTIL_TICK.get(uuid);
        if (existingLock != null && now < existingLock) return;

        boolean hasMomentum = isMomentumActive(sp) || SPRINT_TICKS.getOrDefault(uuid, 0) >= BUILDUP_TICKS;
        if (hasMomentum) {
            SPRINT_TICKS.put(uuid, 0);
            GRACE_LEFT.put(uuid, 0);
            setMomentumSpeed(sp, 0.0D);
            sp.setSprinting(false);
            STAND_UP_AT_TICK.put(uuid, now + FALL_FLAT_TICKS);
            LOCK_UNTIL_TICK.put(uuid, now + FALL_FLAT_TICKS + STANDING_UP_TICKS);

            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(sp, ServerPlayerPatch.class);
            if (patch != null && Animations.MIXAMO_FALL_FLAT != null) {
                patch.playAnimationSynchronized(Animations.MIXAMO_FALL_FLAT, 0.05F);
            }
        }
    }

    private static void clearPlayer(UUID uuid, ServerPlayer sp) {
        SPRINT_TICKS.remove(uuid);
        GRACE_LEFT.remove(uuid);
        STAND_UP_AT_TICK.remove(uuid);
        LOCK_UNTIL_TICK.remove(uuid);
        LAST_X.remove(uuid);
        LAST_Z.remove(uuid);
        if (sp != null) {
            setMomentumSpeed(sp, 0.0D);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getUUID(), null);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            clearPlayer(sp.getUUID(), sp);
        }
    }

    @EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
    public static final class Client {
        private Client() {}

        public static boolean isLocalMomentum(Player player) {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.player == player && clientMomentumActive;
        }

        private static boolean isPlayingKnockdownOrGetup(LocalPlayer lp) {
            PlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(lp, PlayerPatch.class);
            if (patch == null) return false;
            var currentAnim = patch.getAnimator().getPlayerFor(null).getRealAnimation();
            return (Animations.MIXAMO_FALL_FLAT != null && currentAnim == Animations.MIXAMO_FALL_FLAT)
                    || (Animations.MIXAMO_STANDING_UP != null && currentAnim == Animations.MIXAMO_STANDING_UP);
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer lp = mc.player;
            if (lp == null || !lp.isAlive() || lp.isSpectator() || isPlayingKnockdownOrGetup(lp)) {
                clientSprintTicks = 0;
                clientGraceLeft = 0;
                clientMomentumActive = false;
                return;
            }
            boolean moving = lp.input != null && (lp.input.forwardImpulse > 0.1F);
            boolean valid = lp.isSprinting()
                    && moving
                    && !lp.isCrouching()
                    && !lp.isUsingItem()
                    && !lp.isInWater()
                    && !lp.isInLava()
                    && !lp.isPassenger()
                    && !lp.isFallFlying();
            if (valid) {
                clientSprintTicks++;
                clientGraceLeft = GRACE_TICKS;
                if (clientSprintTicks >= BUILDUP_TICKS) {
                    clientMomentumActive = true;
                }
            } else {
                if (clientGraceLeft > 0 && lp.isSprinting()) {
                    clientGraceLeft--;
                } else {
                    clientSprintTicks = 0;
                    clientGraceLeft = 0;
                    clientMomentumActive = false;
                }
            }
        }

        @SubscribeEvent
        public static void onMovementInput(MovementInputUpdateEvent event) {
            if (!(event.getEntity() instanceof LocalPlayer lp)) return;
            if (isPlayingKnockdownOrGetup(lp)) {
                event.getInput().forwardImpulse = 0.0F;
                event.getInput().leftImpulse = 0.0F;
                event.getInput().jumping = false;
                event.getInput().shiftKeyDown = false;
            }
        }
    }
}
