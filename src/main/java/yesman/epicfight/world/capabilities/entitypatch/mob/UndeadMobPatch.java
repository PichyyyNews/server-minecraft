package yesman.epicfight.world.capabilities.entitypatch.mob;

import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.entity.UndeadMobEntity;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors.Behavior;
import yesman.epicfight.world.entity.ai.goal.CombatBehaviors.BehaviorSeries;

/**
 * Epic Fight skeletal patch for the 3 custom MMO Undead variants:
 * - Rotting Shambler (Idle / Walk / Run / Claw Swipe + Neck Bite / Fall-back Death)
 * - Feral Ghoul      (Ground Feast Idle / 4-Legged Running Crawl / Claw + Bite / Collapse Death)
 * - Wretched Crawler (Ground Feast Idle / Prone Crawl / Low Ankle Bite / Collapse Death)
 */
public class UndeadMobPatch extends HumanoidMobPatch<UndeadMobEntity> {
    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> SHAMBLER_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(true)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 2.3D))
            )
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(65.0F).canBeInterrupted(false).looping(false).cooldown(160)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_NECK_BITE)
                                    .withinEyeHeight().withinDistance(0.0D, 2.4D))
            );

    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> GHOUL_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(true)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 2.2D))
            )
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(85.0F).canBeInterrupted(true).looping(false).cooldown(80)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_BITING_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 2.0D))
            );

    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> CRAWLER_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(true)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_BITING_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 2.0D))
            );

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
    public void updateMotion(boolean considerInaction) {
        super.commonAggressiveMobUpdateMotion(considerInaction);
    }

    @Override
    public yesman.epicfight.api.utils.AttackResult attack(
            yesman.epicfight.world.damagesource.EpicFightDamageSource damageSource,
            net.minecraft.world.entity.Entity target,
            net.minecraft.world.InteractionHand hand) {
        yesman.epicfight.api.utils.AttackResult result = super.attack(damageSource, target, hand);
        if (result.resultType.dealtDamage() && target instanceof LivingEntity living) {
            this.original.applyVariantOnHitEffects(living);
        }
        return result;
    }
}
