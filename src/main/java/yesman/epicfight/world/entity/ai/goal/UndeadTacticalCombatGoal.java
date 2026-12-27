package yesman.epicfight.world.entity.ai.goal;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.mob.UndeadMobPatch;
import yesman.epicfight.world.entity.UndeadMobEntity;

import java.util.EnumSet;
import java.util.List;

/**
 * Souls-like Tactical Combat Movement & Behavior AI for custom MMO Undead:
 * - APPROACH: Closes distance dynamically.
 * - CIRCLE_STRAFE: Orbits left/right around the player at stalking range (especially when allies are already attacking!).
 * - INTIMIDATE: Pauses briefly to roar/snarl menacingly (Shambler plays UNDEAD_SCREAM & rallies pack; Ghoul/Crawler snarls).
 * - RETREAT: Backpedals after attacking or getting hit to create realistic spacing instead of brainless face-hugging.
 * - COMMIT_ATTACK: Grants attack permission to AnimatedAttackGoal, rushes in to strike, then transitions back to tactics!
 */
public class UndeadTacticalCombatGoal extends Goal {
    public enum Mode {
        APPROACH,
        CIRCLE_STRAFE,
        RETREAT,
        INTIMIDATE,
        COMMIT_ATTACK
    }

    private final UndeadMobPatch patch;
    private final UndeadMobEntity mob;
    private final double chaseSpeed;
    private final double strafeSpeed;

    private Mode mode = Mode.APPROACH;
    private int modeTicksLeft = 0;
    private int strafeDir = 1;
    private int repathCooldown = 0;
    private int intimidateCooldown = 0;
    private boolean sawAttackActive = false;

    public UndeadTacticalCombatGoal(UndeadMobPatch patch, UndeadMobEntity mob, double chaseSpeed, double strafeSpeed) {
        this.patch = patch;
        this.mob = mob;
        this.chaseSpeed = chaseSpeed;
        this.strafeSpeed = strafeSpeed;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public boolean isAllowingAttack() {
        return this.mode == Mode.COMMIT_ATTACK;
    }

    public boolean isCommittingAttack() {
        return this.mode == Mode.COMMIT_ATTACK;
    }

    /** Called when the mob takes damage while circling/intimidating so it reacts smartly! */
    public void onDamaged() {
        if (this.mode == Mode.INTIMIDATE) {
            enterMode(Mode.COMMIT_ATTACK, 35);
        } else if (this.mode == Mode.COMMIT_ATTACK && this.mob.getRandom().nextFloat() < 0.25F) {
            enterMode(Mode.RETREAT, 18 + this.mob.getRandom().nextInt(12));
        }
    }

    @Override
    public boolean canUse() {
        LivingEntity target = this.mob.getTarget();
        if (target == null || !target.isAlive()) return false;
        return !(target instanceof Player p) || (!p.isCreative() && !p.isSpectator());
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        this.strafeDir = this.mob.getRandom().nextBoolean() ? 1 : -1;
        this.sawAttackActive = false;
        this.intimidateCooldown = 40 + this.mob.getRandom().nextInt(60);
        // Opening behavior: slight chance to intimidate or circle first if not point-blank
        LivingEntity t = this.mob.getTarget();
        double dist = t != null ? this.mob.distanceTo(t) : 10.0D;
        if (dist > 3.2D && dist < 8.0D && this.mob.getRandom().nextFloat() < 0.35F) {
            enterMode(Mode.INTIMIDATE, 28);
        } else {
            enterMode(Mode.APPROACH, 40);
        }
    }

    @Override
    public void stop() {
        this.mob.getNavigation().stop();
        this.mob.getMoveControl().strafe(0.0F, 0.0F);
        this.mode = Mode.APPROACH;
        this.sawAttackActive = false;
    }

    private void enterMode(Mode next, int durationTicks) {
        this.mode = next;
        this.modeTicksLeft = durationTicks;
        if (next == Mode.CIRCLE_STRAFE || next == Mode.RETREAT) {
            this.mob.getNavigation().stop();
            if (this.mob.getRandom().nextFloat() < 0.45F) {
                this.strafeDir = -this.strafeDir;
            }
        } else if (next == Mode.INTIMIDATE) {
            this.mob.getNavigation().stop();
            this.mob.getMoveControl().strafe(0.0F, 0.0F);
            this.intimidateCooldown = 260 + this.mob.getRandom().nextInt(140);
            triggerIntimidateAction();
        }
    }

    private void triggerIntimidateAction() {
        if (!(this.mob.level() instanceof ServerLevel sl)) return;
        UndeadMobEntity.Variant v = this.mob.getVariant();
        if (v == UndeadMobEntity.Variant.SHAMBLER && !this.patch.getEntityState().inaction()) {
            this.patch.playAnimationSynchronized(Animations.UNDEAD_SCREAM, 0.08F);
            this.mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 110, 0, false, false));
            sl.playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(),
                    SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.35F, 0.55F);
            sl.sendParticles(ParticleTypes.SMOKE, this.mob.getX(), this.mob.getY() + 1.55D, this.mob.getZ(),
                    8, 0.30D, 0.25D, 0.30D, 0.02D);
            // Rally nearby undead within 12m!
            LivingEntity target = this.mob.getTarget();
            AABB box = this.mob.getBoundingBox().inflate(12.0D, 4.0D, 12.0D);
            for (UndeadMobEntity ally : sl.getEntitiesOfClass(UndeadMobEntity.class, box, e -> e != this.mob && e.isAlive())) {
                if (ally.getTarget() == null && target != null) {
                    ally.setTarget(target);
                }
                ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 0, false, false));
            }
        } else {
            // Ghoul & Crawler: tense low predatory growl/snarl while sizing up prey
            sl.playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(),
                    SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.05F, v == UndeadMobEntity.Variant.GHOUL ? 1.40F : 0.62F);
        }
    }

    private int countNearbyCommittedAllies(LivingEntity target) {
        AABB box = target.getBoundingBox().inflate(3.0D, 2.0D, 3.0D);
        List<UndeadMobEntity> allies = this.mob.level().getEntitiesOfClass(
                UndeadMobEntity.class, box, e -> e != this.mob && e.isAlive() && e.getTarget() == target);
        int count = 0;
        for (UndeadMobEntity ally : allies) {
            if (ally.isActivelyPressuring()) {
                count++;
            }
        }
        return count;
    }

    private void pickNextTacticalState(LivingEntity target, double dist) {
        var rng = this.mob.getRandom();
        int crowdedAllies = countNearbyCommittedAllies(target);

        // If player is far away, close the gap first
        if (dist > 5.2D) {
            enterMode(Mode.APPROACH, 35 + rng.nextInt(25));
            return;
        }

        // Pack coordination: if 2+ allies are already right on the player, circle/flank or intimidate instead of dogpiling!
        if (crowdedAllies >= 2) {
            float r = rng.nextFloat();
            if (r < 0.60F) {
                enterMode(Mode.CIRCLE_STRAFE, 28 + rng.nextInt(24));
            } else if (r < 0.80F && this.intimidateCooldown <= 0 && dist > 2.4D) {
                enterMode(Mode.INTIMIDATE, 28);
            } else {
                enterMode(Mode.COMMIT_ATTACK, 36 + rng.nextInt(16));
            }
            return;
        }

        // Normal 1v1 / 1v2 tactical variety
        float r = rng.nextFloat();
        if (this.intimidateCooldown <= 0 && dist >= 2.8D && dist <= 5.5D && r < 0.22F) {
            enterMode(Mode.INTIMIDATE, 28);
        } else if (dist >= 1.9D && r < 0.55F) {
            enterMode(Mode.CIRCLE_STRAFE, 24 + rng.nextInt(22));
        } else if (dist < 1.9D && r < 0.30F) {
            enterMode(Mode.RETREAT, 18 + rng.nextInt(14));
        } else {
            enterMode(Mode.COMMIT_ATTACK, 42 + rng.nextInt(20));
        }
    }

    @Override
    public void tick() {
        LivingEntity target = this.mob.getTarget();
        if (target == null || !target.isAlive()) return;

        if (this.intimidateCooldown > 0) this.intimidateCooldown--;
        if (this.repathCooldown > 0) this.repathCooldown--;
        this.modeTicksLeft--;

        this.mob.getLookControl().setLookAt(target, 32.0F, 32.0F);
        double dist = this.mob.distanceTo(target);
        boolean inAction = this.patch.getEntityState().inaction();

        // Detect when an attack just finished -> immediately transition into Retreat or Circle Strafe!
        if (this.mode == Mode.COMMIT_ATTACK) {
            if (inAction) {
                this.sawAttackActive = true;
            } else if (this.sawAttackActive) {
                this.sawAttackActive = false;
                float roll = this.mob.getRandom().nextFloat();
                if (roll < 0.42F) {
                    enterMode(Mode.RETREAT, 20 + this.mob.getRandom().nextInt(14));
                } else if (roll < 0.82F) {
                    enterMode(Mode.CIRCLE_STRAFE, 26 + this.mob.getRandom().nextInt(22));
                } else {
                    // Occasional relentless follow-up strike
                    this.modeTicksLeft = 30;
                }
                return;
            }
        }

        // Don't override movement while playing an action/attack/scream animation
        if (inAction) {
            this.mob.getNavigation().stop();
            this.mob.getMoveControl().strafe(0.0F, 0.0F);
            return;
        }

        switch (this.mode) {
            case APPROACH -> {
                if (this.repathCooldown <= 0) {
                    this.mob.getNavigation().moveTo(target, this.chaseSpeed);
                    this.repathCooldown = 6;
                }
                if (dist <= 3.6D || this.modeTicksLeft <= 0) {
                    pickNextTacticalState(target, dist);
                }
            }
            case CIRCLE_STRAFE -> {
                // Orbit smoothly around the player at ~2.8-3.6m while keeping eyes locked!
                float ideal = this.mob.getVariant() == UndeadMobEntity.Variant.CRAWLER ? 2.4F : 3.1F;
                float fwd = 0.0F;
                if (dist > ideal + 0.7D) fwd = 0.45F;
                else if (dist < ideal - 0.6D) fwd = -0.45F;
                this.mob.getMoveControl().strafe(fwd, (float) (this.strafeDir * this.strafeSpeed));
                // If player rushes right into our face while circling, snap into attack!
                if (dist < 1.35D && this.mob.getRandom().nextFloat() < 0.25F) {
                    enterMode(Mode.COMMIT_ATTACK, 36);
                } else if (dist > 6.5D) {
                    enterMode(Mode.APPROACH, 35);
                } else if (this.modeTicksLeft <= 0) {
                    enterMode(Mode.COMMIT_ATTACK, 44);
                }
            }
            case RETREAT -> {
                // Backpedal while keeping eyes locked on player
                this.mob.getMoveControl().strafe(-0.62F, (float) (this.strafeDir * this.strafeSpeed * 0.45D));
                if (dist > 4.6D || this.modeTicksLeft <= 0) {
                    pickNextTacticalState(target, dist);
                }
            }
            case INTIMIDATE -> {
                this.mob.getMoveControl().strafe(0.0F, 0.0F);
                if (this.modeTicksLeft <= 0) {
                    enterMode(Mode.COMMIT_ATTACK, 46);
                }
            }
            case COMMIT_ATTACK -> {
                if (dist > 1.35D) {
                    if (this.repathCooldown <= 0) {
                        this.mob.getNavigation().moveTo(target, this.chaseSpeed);
                        this.repathCooldown = 5;
                    }
                } else {
                    this.mob.getNavigation().stop();
                }
                if (this.modeTicksLeft <= 0) {
                    pickNextTacticalState(target, dist);
                }
            }
        }
    }
}
