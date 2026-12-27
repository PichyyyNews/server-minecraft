package yesman.epicfight.world.capabilities.entitypatch.mob;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.entity.UndeadMobEntity;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors.Behavior;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors.BehaviorSeries;
import yesman.epicfight.world.entity.ai.goal.TargetChasingGoal;

/**
 * Aggressive Epic Fight skeletal patch for the 3 custom MMO Undead variants:
 * - Tight melee trigger ranges + forward lunge impulses during attacks so strikes connect reliably!
 * - High chase speed modifiers so all 3 actively pressure players in Open PvPvE.
 * - Crawler & Ghoul use real springing lunge-claw / bite attacks (never stationary ground-eating loops!).
 */
public class UndeadMobPatch extends HumanoidMobPatch<UndeadMobEntity> {
    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> SHAMBLER_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(true)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 1.75D))
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.ZOMBIE_ATTACK2)
                                    .withinEyeHeight().withinDistance(0.0D, 1.75D))
            )
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(75.0F).canBeInterrupted(false).looping(false).cooldown(100)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_NECK_BITE)
                                    .withinEyeHeight().withinDistance(0.0D, 1.95D))
            );

    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> GHOUL_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(true)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 1.70D))
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.ZOMBIE_ATTACK1)
                                    .withinEyeHeight().withinDistance(0.0D, 1.70D))
            )
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(90.0F).canBeInterrupted(false).looping(false).cooldown(80)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_NECK_BITE)
                                    .withinEyeHeight().withinDistance(0.0D, 2.15D))
            );

    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> CRAWLER_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(true)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 1.55D))
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.ZOMBIE_ATTACK3)
                                    .withinEyeHeight().withinDistance(0.0D, 1.55D))
            );

    private boolean lungedThisAnim = false;
    private Object lastAttackAnim = null;

    public UndeadMobPatch(UndeadMobEntity original) {
        super(original, Factions.UNDEAD);
    }

    @Override
    protected CombatBehaviors.Builder<HumanoidMobPatch<?>> getHoldingItemWeaponMotionBuilder() {
        return switch (this.original.getVariant()) {
            case SHAMBLER -> SHAMBLER_COMBAT;
            case GHOUL -> GHOUL_COMBAT;
            case CRAWLER -> CRAWLER_COMBAT;
        };
    }

    @Override
    public void setAIAsInfantry(boolean holdingRangedWeapon) {
        CombatBehaviors.Builder<HumanoidMobPatch<?>> builder = this.getHoldingItemWeaponMotionBuilder();
        if (builder != null) {
            double chaseMult = switch (this.original.getVariant()) {
                case SHAMBLER -> 1.25D;
                case GHOUL -> 1.32D;
                case CRAWLER -> 1.22D;
            };
            this.original.goalSelector.addGoal(0, new AnimatedAttackGoal<>(this, builder.build(this)));
            this.original.goalSelector.addGoal(1, new TargetChasingGoal(this, this.getOriginal(), chaseMult, true));
        }
    }

    @Override
    public void initAnimator(Animator animator) {
        super.initAnimator(animator);
        switch (this.original.getVariant()) {
            case SHAMBLER -> {
                animator.addLivingAnimation(LivingMotions.IDLE, Animations.UNDEAD_IDLE);
                animator.addLivingAnimation(LivingMotions.WALK, Animations.UNDEAD_WALK);
                animator.addLivingAnimation(LivingMotions.CHASE, Animations.UNDEAD_RUN);
                animator.addLivingAnimation(LivingMotions.DEATH, Animations.UNDEAD_DEATH);
            }
            case GHOUL -> {
                animator.addLivingAnimation(LivingMotions.IDLE, Animations.UNDEAD_BITING_IDLE);
                animator.addLivingAnimation(LivingMotions.WALK, Animations.UNDEAD_RUNNING_CRAWL);
                animator.addLivingAnimation(LivingMotions.CHASE, Animations.UNDEAD_RUNNING_CRAWL);
                animator.addLivingAnimation(LivingMotions.DEATH, Animations.UNDEAD_DYING);
            }
            case CRAWLER -> {
                animator.addLivingAnimation(LivingMotions.IDLE, Animations.UNDEAD_BITING_IDLE);
                animator.addLivingAnimation(LivingMotions.WALK, Animations.UNDEAD_CRAWL);
                animator.addLivingAnimation(LivingMotions.CHASE, Animations.UNDEAD_CRAWL);
                animator.addLivingAnimation(LivingMotions.DEATH, Animations.UNDEAD_DYING);
            }
        }
        animator.addLivingAnimation(LivingMotions.FALL, Animations.BIPED_FALL);
        animator.addLivingAnimation(LivingMotions.MOUNT, Animations.BIPED_MOUNT);
    }

    @Override
    public void preTick() {
        super.preTick();
        if (this.original == null || this.original.level().isClientSide() || !this.original.isAlive()) {
            return;
        }
        AnimationPlayer player = this.getAnimator().getPlayerFor(null);
        if (player == null || !(player.getRealAnimation().get() instanceof AttackAnimation)) {
            this.lungedThisAnim = false;
            this.lastAttackAnim = null;
            return;
        }

        Object curAnim = player.getAnimation();
        if (curAnim != this.lastAttackAnim) {
            this.lastAttackAnim = curAnim;
            this.lungedThisAnim = false;
        }

        LivingEntity target = this.original.getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }

        float elapsed = player.getElapsedTime();
        // Smoothly face target during windup so players have to genuinely dodge rather than sidestepping casually
        if (elapsed < 0.70F) {
            Vec3 toTarget = target.position().subtract(this.original.position());
            double horiz = Math.hypot(toTarget.x, toTarget.z);
            if (horiz > 0.1D) {
                float yaw = (float) (Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z)));
                this.original.setYRot(yaw);
                this.original.setYBodyRot(yaw);
                this.original.setYHeadRot(yaw);
            }
        }

        // Apply crisp forward lunge step as the strike swings so in-place Mixamo attacks always reach the target!
        if (!this.lungedThisAnim && elapsed >= 0.30F) {
            this.lungedThisAnim = true;
            Vec3 diff = target.position().subtract(this.original.position());
            double dist = Math.hypot(diff.x, diff.z);
            if (dist > 0.45D && dist < 4.5D) {
                double nx = diff.x / dist;
                double nz = diff.z / dist;
                boolean isBite = curAnim.equals(Animations.UNDEAD_NECK_BITE);
                double lungePower = switch (this.original.getVariant()) {
                    case SHAMBLER -> isBite ? 0.56D : 0.40D;
                    case GHOUL -> isBite ? 0.68D : 0.50D;
                    case CRAWLER -> 0.52D;
                };
                double hopY = (this.original.getVariant() == UndeadMobEntity.Variant.GHOUL && isBite) ? 0.20D : 0.06D;
                this.original.setDeltaMovement(nx * lungePower, Math.max(this.original.getDeltaMovement().y, hopY), nz * lungePower);
                this.original.hurtMarked = true;
            }
        }
    }

    @Override
    public void updateMotion(boolean considerInaction) {
        super.commonAggressiveMobUpdateMotion(considerInaction);
    }

    @Override
    public AttackResult attack(EpicFightDamageSource damageSource, Entity target, InteractionHand hand) {
        AttackResult result = super.attack(damageSource, target, hand);
        if (result.resultType.dealtDamage() && target instanceof LivingEntity living) {
            this.original.applyVariantOnHitEffects(living);
        }
        return result;
    }
}
