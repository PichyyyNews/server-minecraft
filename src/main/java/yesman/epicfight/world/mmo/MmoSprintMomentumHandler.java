package yesman.epicfight.world.mmo;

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
 *   gains +12% movement speed (synced automatically via AttributeModifier) and switches to the
 *   full-body Mixamo Running animation (LivingMotions.SPRINT_MOMENTUM).
 * - If the player takes damage while in Momentum Sprint, momentum breaks immediately and the
 *   player stumbles into the full Mixamo Fall Flat animation (2.533s / 51 ticks) until it finishes.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class MmoSprintMomentumHandler {
    public static final ResourceLocation MOD_SPRINT_MOMENTUM = EpicFightMod.identifier("mmo_sprint_momentum");
    private static final double SPEED_BONUS = 0.12D; // +12% movement speed
    private static final int BUILDUP_TICKS = 30;     // 1.5 seconds
    private static final int FALL_FLAT_TICKS = 51;   // ~2.533s full animation duration

    private static final Map<UUID, Integer> SPRINT_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FALL_FLAT_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> LAST_X = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> LAST_Z = new ConcurrentHashMap<>();

    private MmoSprintMomentumHandler() {}

    /**
     * Works identically on BOTH server and client (local + remote players!) because vanilla
     * syncs Attributes.MOVEMENT_SPEED modifiers automatically to all tracking clients.
     */
    public static boolean isMomentumActive(Player player) {
        if (player == null) return false;
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return attr != null && attr.getModifier(MOD_SPRINT_MOMENTUM) != null;
    }

    private static void setMomentumModifier(ServerPlayer sp, boolean active) {
        AttributeInstance attr = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        boolean has = attr.getModifier(MOD_SPRINT_MOMENTUM) != null;
        if (active && !has) {
            attr.addTransientModifier(new AttributeModifier(
                    MOD_SPRINT_MOMENTUM, SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else if (!active && has) {
            attr.removeModifier(MOD_SPRINT_MOMENTUM);
        }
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
            SPRINT_TICKS.remove(uuid);
            FALL_FLAT_UNTIL.remove(uuid);
            setMomentumModifier(sp, false);
            return;
        }

        // Keep player grounded & unable to re-sprint until Fall Flat finishes
        Long fallUntil = FALL_FLAT_UNTIL.get(uuid);
        if (fallUntil != null) {
            if (now < fallUntil) {
                SPRINT_TICKS.put(uuid, 0);
                setMomentumModifier(sp, false);
                if (sp.isSprinting()) {
                    sp.setSprinting(false);
                }
                return;
            } else {
                FALL_FLAT_UNTIL.remove(uuid);
            }
        }

        boolean moving = (dx * dx + dz * dz) > 0.0025D;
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
            if (ticks >= BUILDUP_TICKS) {
                setMomentumModifier(sp, true);
            }
        } else {
            SPRINT_TICKS.put(uuid, 0);
            setMomentumModifier(sp, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onPlayerDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.level().isClientSide() || !sp.isAlive() || sp.isCreative() || sp.isSpectator()) return;
        if (event.getNewDamage() <= 0.01F) return;

        UUID uuid = sp.getUUID();
        long now = sp.level().getGameTime();
        Long existingFall = FALL_FLAT_UNTIL.get(uuid);
        if (existingFall != null && now < existingFall) return;

        if (isMomentumActive(sp)) {
            SPRINT_TICKS.put(uuid, 0);
            setMomentumModifier(sp, false);
            sp.setSprinting(false);
            FALL_FLAT_UNTIL.put(uuid, now + FALL_FLAT_TICKS);

            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(sp, ServerPlayerPatch.class);
            if (patch != null && Animations.MIXAMO_FALL_FLAT != null) {
                patch.playAnimationSynchronized(Animations.MIXAMO_FALL_FLAT, 0.05F);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        SPRINT_TICKS.remove(uuid);
        FALL_FLAT_UNTIL.remove(uuid);
        LAST_X.remove(uuid);
        LAST_Z.remove(uuid);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            UUID uuid = sp.getUUID();
            SPRINT_TICKS.remove(uuid);
            FALL_FLAT_UNTIL.remove(uuid);
            setMomentumModifier(sp, false);
        }
    }

    @EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
    public static final class Client {
        private Client() {}

        @SubscribeEvent
        public static void onMovementInput(MovementInputUpdateEvent event) {
            if (!(event.getEntity() instanceof LocalPlayer lp)) return;
            PlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(lp, PlayerPatch.class);
            if (patch != null && Animations.MIXAMO_FALL_FLAT != null) {
                var currentAnim = patch.getAnimator().getPlayerFor(null).getRealAnimation();
                if (currentAnim == Animations.MIXAMO_FALL_FLAT) {
                    event.getInput().forwardImpulse = 0.0F;
                    event.getInput().leftImpulse = 0.0F;
                    event.getInput().jumping = false;
                    event.getInput().shiftKeyDown = false;
                }
            }
        }
    }
}
