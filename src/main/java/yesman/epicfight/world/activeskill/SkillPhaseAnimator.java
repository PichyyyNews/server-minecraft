package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Coordinates per-phase Epic Fight player animations with exact skill VFX timelines.
 *
 * Each cast receives a monotonically increasing token so overlapping re-casts,
 * deaths, or logouts never fire stale phase transitions or premature idle cutoffs.
 */
public final class SkillPhaseAnimator {
    public static final float DEFAULT_TRANSITION = 0.05F;
    public static final float IDLE_CUTOFF_TRANSITION = 0.15F;

    private static final AtomicLong NEXT_TOKEN = new AtomicLong(1L);
    private static final Map<UUID, Long> ACTIVE_TOKEN = new ConcurrentHashMap<>();

    private SkillPhaseAnimator() {}

    /** Starts a new animation timeline for the player and invalidates any previous cast's pending cutoffs. */
    public static long begin(ServerPlayer player) {
        long token = NEXT_TOKEN.getAndIncrement();
        ACTIVE_TOKEN.put(player.getUUID(), token);
        return token;
    }

    /** Returns true if the given token is still the player's latest active skill timeline. */
    public static boolean isActive(ServerPlayer player, long token) {
        if (player == null || !player.isAlive() || player.isRemoved()) {
            return false;
        }
        Long current = ACTIVE_TOKEN.get(player.getUUID());
        return current != null && current == token;
    }

    /** Plays an Epic Fight animation phase only if this cast token is still active. */
    public static void playPhase(ServerPlayer player, long token,
                                 AnimationAccessor<? extends StaticAnimation> anim,
                                 float transitionTime) {
        if (anim == null || anim.get() == null || !isActive(player, token)) return;
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch == null) return;
        patch.playAnimationSynchronized(anim, transitionTime);
    }

    /** Smoothly cuts off any overrunning attack/stance animation back to BIPED_IDLE. */
    public static void stopToIdle(ServerPlayer player, long token, float transitionTime) {
        if (!isActive(player, token)) return;
        if (ACTIVE_TOKEN.remove(player.getUUID(), token)) {
            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
            if (patch != null && Animations.BIPED_IDLE != null) {
                patch.playAnimationSynchronized(Animations.BIPED_IDLE, transitionTime);
            }
        }
    }

    /** Invalidates any pending animation phases for this player (e.g. on death/logout). */
    public static void clear(UUID playerId) {
        ACTIVE_TOKEN.remove(playerId);
    }
}
