package yesman.epicfight.world.activeskill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reliable server-side Stun and Freeze crowd-control enforcer for both Mobs and Players.
 * Combines Epic Fight StunType animations with hard movement, jump, AI-navigation,
 * and velocity locking so stunned or frozen targets cannot walk or attack through CC.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class SkillCrowdControl {
    private static final class LockState {
        final ServerLevel level;
        final LivingEntity entity;
        final double anchorX;
        final double anchorZ;
        int ticksLeft;
        boolean freeze;

        LockState(ServerLevel level, LivingEntity entity, int ticksLeft, boolean freeze) {
            this.level = level;
            this.entity = entity;
            this.anchorX = entity.getX();
            this.anchorZ = entity.getZ();
            this.ticksLeft = ticksLeft;
            this.freeze = freeze;
        }
    }

    private static final Map<UUID, LockState> LOCKED = new ConcurrentHashMap<>();
    /** Open PvP anti-stunlock: after a Player is Knocked Down, grant 5s (100 ticks) of Knockdown immunity. */
    private static final Map<UUID, Long> PLAYER_KD_IMMUNE_UNTIL = new ConcurrentHashMap<>();
    private static final long PLAYER_KD_IMMUNITY_TICKS = 100L;

    private SkillCrowdControl() {}

    public static void applyStun(LivingEntity target, StunType stunType, int durationTicks) {
        if (target == null || !target.isAlive() || durationTicks <= 0) return;
        if (target instanceof net.minecraft.world.entity.player.Player && target.level() != null) {
            long now = target.level().getGameTime();
            long immuneUntil = PLAYER_KD_IMMUNE_UNTIL.getOrDefault(target.getUUID(), 0L);
            if (now < immuneUntil) {
                return;
            }
            PLAYER_KD_IMMUNE_UNTIL.put(target.getUUID(), now + durationTicks + PLAYER_KD_IMMUNITY_TICKS);
        }
        LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        if (ep != null) {
            // Use authentic Epic Fight KNOCKDOWN stun so stunned enemies visibly fall flat to the ground
            ep.applyStun(StunType.KNOCKDOWN, durationTicks / 20.0F);
        }
        applyLock(target, durationTicks, false);
    }

    public static void applyFreeze(LivingEntity target, int durationTicks) {
        if (target == null || !target.isAlive() || durationTicks <= 0) return;
        LivingEntityPatch<?> ep = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        if (ep != null) {
            ep.applyStun(StunType.LONG, durationTicks / 20.0F);
        }
        target.setTicksFrozen(Math.max(target.getTicksFrozen(), durationTicks + 60));
        applyLock(target, durationTicks, true);
    }

    private static void applyLock(LivingEntity target, int durationTicks, boolean freeze) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, durationTicks, 127, false, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.JUMP, durationTicks, 128, false, false, false));
        target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, durationTicks, 127, false, false, false));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, durationTicks, 4, false, false, false));

        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
        }
        Vec3 cur = target.getDeltaMovement();
        target.setDeltaMovement(0.0D, Math.min(0.0D, cur.y), 0.0D);
        target.hurtMarked = true;

        if (target.level() instanceof ServerLevel sl) {
            LOCKED.compute(target.getUUID(), (id, prev) -> {
                if (prev == null) {
                    return new LockState(sl, target, durationTicks, freeze);
                }
                prev.ticksLeft = Math.max(prev.ticksLeft, durationTicks);
                prev.freeze = prev.freeze || freeze;
                return prev;
            });
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (LOCKED.isEmpty()) return;
        Iterator<Map.Entry<UUID, LockState>> it = LOCKED.entrySet().iterator();
        while (it.hasNext()) {
            LockState st = it.next().getValue();
            LivingEntity e = st.entity;
            if (e == null || !e.isAlive() || e.isRemoved() || st.ticksLeft <= 0) {
                it.remove();
                continue;
            }
            st.ticksLeft--;
            if (e instanceof Mob mob) {
                mob.getNavigation().stop();
            }
            Vec3 v = e.getDeltaMovement();
            if (Math.abs(v.x) > 1.0E-3D || Math.abs(v.z) > 1.0E-3D || v.y > 0.0D) {
                e.setDeltaMovement(0.0D, Math.min(0.0D, v.y), 0.0D);
                e.hurtMarked = true;
            }
            if (st.freeze) {
                e.setTicksFrozen(Math.max(e.getTicksFrozen(), 140));
                double dx = e.getX() - st.anchorX;
                double dz = e.getZ() - st.anchorZ;
                if (dx * dx + dz * dz > 0.04D) {
                    e.teleportTo(st.anchorX, e.getY(), st.anchorZ);
                }
            }
        }
    }
}
