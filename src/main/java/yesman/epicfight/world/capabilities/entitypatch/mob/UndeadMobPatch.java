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
import yesman.epicfight.world.entity.ai.goal.UndeadTacticalCombatGoal;

/**
 * Tactical Epic Fight skeletal patch for the 3 custom MMO Undead variants:
 * - Realistic attack cooldowns & Souls-like Tactical AI (Approach / Circle-Strafe / Retreat / Intimidate / Commit)
 * - Grounded prone/crouched attack & death animations for Crawler and Ghoul (NEVER stand up to attack or die!)
 */
public class UndeadMobPatch extends HumanoidMobPatch<UndeadMobEntity> {
    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> SHAMBLER_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(false).cooldown(36)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 1.75D))
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.ZOMBIE_ATTACK2)
                                    .randomChance(0.45F)
                                    .withinEyeHeight().withinDistance(0.0D, 1.75D))
            )
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(70.0F).canBeInterrupted(false).looping(false).cooldown(130)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_NECK_BITE)
                                    .withinEyeHeight().withinDistance(0.0D, 1.90D))
            );

    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> GHOUL_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(false).cooldown(30)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_GHOUL_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 1.70D))
            )
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(70.0F).canBeInterrupted(false).looping(false).cooldown(110)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_NECK_BITE)
                                    .withinEyeHeight().withinDistance(0.0D, 1.85D))
            );

    private static final CombatBehaviors.Builder<HumanoidMobPatch<?>> CRAWLER_COMBAT = CombatBehaviors.<HumanoidMobPatch<?>>builder()
            .newBehaviorSeries(
                    BehaviorSeries.<HumanoidMobPatch<?>>builder().weight(100.0F).canBeInterrupted(true).looping(false).cooldown(40)
                            .nextBehavior(Behavior.<HumanoidMobPatch<?>>builder()
                                    .animationBehavior(Animations.UNDEAD_CRAWLER_ATTACK)
                                    .withinEyeHeight().withinDistance(0.0D, 1.65D))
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
            double chaseMult;
            double strafeSpeed;
            switch (this.original.getVariant()) {
                case SHAMBLER -> { chaseMult = 1.22D; strafeSpeed = 0.65D; }
                case GHOUL -> { chaseMult = 1.30D; strafeSpeed = 0.82D; }
                default -> { chaseMult = 1.18D; strafeSpeed = 0.55D; }
            }
            UndeadTacticalCombatGoal tacticalGoal = new UndeadTacticalCombatGoal(this, this.getOriginal(), chaseMult, strafeSpeed);
            this.original.setTacticalGoal(tacticalGoal);

            // Gate AnimatedAttackGoal by Tactical AI permission so mobs circle/retreat/taunt cleanly instead of spamming!
            AnimatedAttackGoal<HumanoidMobPatch<?>> gatedAttackGoal = new AnimatedAttackGoal<>(this, builder.build(this)) {
                @Override
                public void tick() {
                    if (tacticalGoal.isAllowingAttack() || this.combatBehaviors.hasActivatedMove()) {
                        super.tick();
                    } else {
                        this.combatBehaviors.tick();
                    }
                }
            };

            this.original.goalSelector.addGoal(0, gatedAttackGoal);
            this.original.goalSelector.addGoal(1, tacticalGoal);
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
                animator.addLivingAnimation(LivingMotions.DEATH, Animations.UNDEAD_GHOUL_DEATH);
            }
            case CRAWLER -> {
                animator.addLivingAnimation(LivingMotions.IDLE, Animations.UNDEAD_BITING_IDLE);
                animator.addLivingAnimation(LivingMotions.WALK, Animations.UNDEAD_CRAWL);
                animator.addLivingAnimation(LivingMotions.CHASE, Animations.UNDEAD_CRAWL);
                animator.addLivingAnimation(LivingMotions.DEATH, Animations.UNDEAD_CRAWLER_DEATH);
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

        // Controlled distance-aware step-in: ONLY step forward if target is beyond 1.30m,
        // and brake smoothly inside 1.15m so mobs NEVER overshoot past the player!
        Vec3 diff = target.position().subtract(this.original.position());
        double dist = Math.hypot(diff.x, diff.z);
        if (dist <= 1.15D) {
            Vec3 vel = this.original.getDeltaMovement();
            this.original.setDeltaMovement(vel.x * 0.25D, vel.y, vel.z * 0.25D);
            this.lungedThisAnim = true;
        } else if (!this.lungedThisAnim && elapsed >= 0.25F) {
            this.lungedThisAnim = true;
            if (dist > 1.30D && dist < 3.6D) {
                double nx = diff.x / dist;
                double nz = diff.z / dist;
                double gap = dist - 1.10D;
                boolean isBite = curAnim.equals(Animations.UNDEAD_NECK_BITE);
                double maxStep = isBite ? 0.30D : 0.22D;
                double stepPower = Math.min(maxStep, gap * 0.26D);
                this.original.setDeltaMovement(nx * stepPower, this.original.getDeltaMovement().y, nz * stepPower);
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
