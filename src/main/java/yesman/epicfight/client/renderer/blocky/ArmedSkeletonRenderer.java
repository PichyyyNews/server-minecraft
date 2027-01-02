package yesman.epicfight.client.renderer.blocky;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.entity.ArmedSkeletonEntity;

import java.util.WeakHashMap;

/**
 * Multi-part Hytale armored skeleton renderer for all 5 ArmedSkeletonEntity archetypes.
 * Combines:
 *   - Armored orbis_mobs .blockymodel + armor/robe/boot/eye attachments
 *   - Shared approved Mixamo animation foundation (Spawn/Idle/Walk/Run/Hurt/Stun/Death + Alerted/Search)
 *   - Archetype Mixamo combat clips (SwordSlash, ShieldBash, GreatswordCast, BowShoot, MagicBolt, MagicWave)
 *   - True 3D held Starter weapons & shields attached directly to R-Hand / L-Hand / L-Forearm bones!
 */
public class ArmedSkeletonRenderer extends EntityRenderer<ArmedSkeletonEntity> {
    private static final float BASE_SCALE = 0.0165F;
    private static final String HY = "blockymodels/skeleton/animations_hytale_native/";
    private static final String GS = "blockymodels/skeleton/animations_greatsword/";
    private static final String GS_EFX = "blockymodels/skeleton/animations_greatsword_efx/";
    private static final String SW_EFX = "blockymodels/skeleton/animations_sword_efx/";
    private static final String SH_EFX = "blockymodels/skeleton/animations_shield_efx/";
    private static final String DG_EFX = "blockymodels/skeleton/animations_dodge_efx/";
    private static final String ARMED = "blockymodels/skeleton/animations_armed/";

    private final String modelFolder;
    private final String eyeTexFile;
    private final int extraAttachCount; // attachments 1..N (armor, boots, robe, hood, quiver)
    private final float extraScale;
    private final ArmedSkeletonEntity.Archetype archetype;

    private BlockyModel model;
    private ResourceLocation texLoc;
    private BlockyAnimation idleAnim, searchAnim, walkAnim, runAnim, spawnAnim, alertedAnim, hurtAnim, stunAnim, deathAnim;
    private BlockyAnimation guardWalkAnim;
    private BlockyAnimation stepBackAnim, rollFwdAnim, rollBackAnim;
    private BlockyAnimation primaryAnim, secondaryAnim, tertiaryAnim, fourthAnim, fifthAnim;
    private boolean loaded = false;

    private enum AnimState { IDLE, SEARCH, WALK, GUARD_WALK, RUN, SPAWN, ALERTED, HURT, STUN, STEP_BACK, ROLL_FWD, ROLL_BACK, ATK_PRI, ATK_SEC, ATK_TER, ATK_4, ATK_5, DEATH }

    private static final class BlendState {
        AnimState state = AnimState.IDLE;
        BlockyAnimation curAnim, prevAnim;
        float curTime, prevTime;
        float blendElapsed = 1.0F, blendDuration = 0.18F;
        int lastHurtTime = 0;
        long lastNanos = 0L;
    }

    private final WeakHashMap<ArmedSkeletonEntity, BlendState> states = new WeakHashMap<>();
    private final Vector3f tmpPos = new Vector3f();
    private final Vector3f tmpPrevPos = new Vector3f();
    private final Quaternionf tmpQuat = new Quaternionf();
    private final Quaternionf tmpPrevQuat = new Quaternionf();
    private final Quaternionf tmpNodeQuat = new Quaternionf();

    public ArmedSkeletonRenderer(EntityRendererProvider.Context ctx, ArmedSkeletonEntity.Archetype archetype) {
        super(ctx);
        this.archetype = archetype;
        this.shadowRadius = (archetype == ArmedSkeletonEntity.Archetype.GREATSWORD) ? 0.56F : 0.50F;
        switch (archetype) {
            case FIGHTER -> {
                this.modelFolder = "skeleton_fighter"; this.eyeTexFile = "attachment_0_red.png";
                this.extraAttachCount = 2; this.extraScale = 1.00F;
            }
            case GREATSWORD -> {
                this.modelFolder = "skeleton_fighter"; this.eyeTexFile = "attachment_0_amber.png";
                this.extraAttachCount = 2; this.extraScale = 1.07F;
            }
            case SHIELD -> {
                this.modelFolder = "skeleton_fighter"; this.eyeTexFile = "attachment_0_orange.png";
                this.extraAttachCount = 2; this.extraScale = 1.02F;
            }
            case ARCHER -> {
                this.modelFolder = "skeleton_archer"; this.eyeTexFile = "attachment_0.png";
                this.extraAttachCount = 4; this.extraScale = 1.00F;
            }
            case MAGE -> {
                this.modelFolder = "skeleton_mage"; this.eyeTexFile = "attachment_0_purple.png";
                this.extraAttachCount = 3; this.extraScale = 1.00F;
            }
            default -> {
                this.modelFolder = "skeleton_fighter"; this.eyeTexFile = "attachment_0_red.png";
                this.extraAttachCount = 2; this.extraScale = 1.00F;
            }
        }
    }

    private void ensureLoaded() {
        if (this.loaded) return;
        this.loaded = true;
        String base = "blockymodels/" + this.modelFolder + "/";
        this.texLoc = EpicFightMod.identifier(base + this.modelFolder + ".png");
        this.model = BlockyModel.load(EpicFightMod.identifier(base + this.modelFolder + ".blockymodel"), this.texLoc);
        // Eyes attachment (index 0)
        this.model.attach(
                EpicFightMod.identifier(base + "attachments/attachment_0.blockymodel"),
                EpicFightMod.identifier(base + "attachments/" + this.eyeTexFile)
        );
        // Armor / robe / boots / hood attachments (indices 1..N)
        for (int i = 1; i <= this.extraAttachCount; i++) {
            this.model.attach(
                    EpicFightMod.identifier(base + "attachments/attachment_" + i + ".blockymodel"),
                    EpicFightMod.identifier(base + "attachments/attachment_" + i + ".png")
            );
        }

        // Pure native Hytale Skeleton animations (100% rig-matched, zero skull/chest clipping!)
        this.idleAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Idle.blockyanim"));
        this.walkAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Walk.blockyanim"));
        this.runAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Run.blockyanim"));
        this.searchAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Search.blockyanim"));
        this.spawnAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Spawn.blockyanim"));
        this.alertedAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Alerted.blockyanim"));
        this.hurtAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Hurt.blockyanim"));
        this.stunAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Stun.blockyanim"));
        this.deathAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "Death.blockyanim"));
        this.stepBackAnim = BlockyAnimation.load(EpicFightMod.identifier(DG_EFX
                + (this.archetype == ArmedSkeletonEntity.Archetype.GREATSWORD ? "StepBackGS.blockyanim" : "StepBack.blockyanim")));
        this.rollFwdAnim = BlockyAnimation.load(EpicFightMod.identifier(DG_EFX + "RollForward.blockyanim"));
        this.rollBackAnim = BlockyAnimation.load(EpicFightMod.identifier(DG_EFX + "RollBackward.blockyanim"));

        // Native Hytale combat clips (Greatsword & Shield use clean native swings as temporary placeholder until custom anims are added)
        switch (this.archetype) {
            case FIGHTER -> {
                // Exact epicfightx 1H Sword stance + full 5-hit left-click combo loop (Tool_R -> R-Hand)
                this.idleAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Idle.blockyanim"));
                this.walkAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Walk.blockyanim"));
                this.runAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Run.blockyanim"));
                this.primaryAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Auto1.blockyanim"));
                this.secondaryAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Auto2.blockyanim"));
                this.tertiaryAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Auto3.blockyanim"));
                this.fourthAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Auto4.blockyanim"));
                this.fifthAnim = BlockyAnimation.load(EpicFightMod.identifier(SW_EFX + "Auto5.blockyanim"));
            }
            case SHIELD -> {
                // Exact epicfightx Sword + Shield stance (shield_offhand layered onto L-Arm) + GuardWalk + 5-hit combo loop
                this.idleAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Idle.blockyanim"));
                this.walkAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Walk.blockyanim"));
                this.guardWalkAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "GuardWalk.blockyanim"));
                this.runAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Run.blockyanim"));
                this.primaryAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Auto1.blockyanim"));
                this.secondaryAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Auto2.blockyanim"));
                this.tertiaryAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Auto3.blockyanim"));
                this.fourthAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Auto4.blockyanim"));
                this.fifthAnim = BlockyAnimation.load(EpicFightMod.identifier(SH_EFX + "Auto5.blockyanim"));
            }
            case GREATSWORD -> {
                // Exact epicfightx player Greatsword stance + full 5-hit left-click combo loop (Tool_R -> R-Hand)
                // Hybrid with Great_Sword_Pack for Alerted/Search/Hurt/Stun/Death + shared Spawn stand_up_1!
                this.idleAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Idle.blockyanim"));
                this.walkAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Walk.blockyanim"));
                this.runAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Run.blockyanim"));
                this.searchAnim = BlockyAnimation.load(EpicFightMod.identifier(GS + "Search.blockyanim"));
                this.alertedAnim = BlockyAnimation.load(EpicFightMod.identifier(GS + "Alerted.blockyanim"));
                this.hurtAnim = BlockyAnimation.load(EpicFightMod.identifier(GS + "Hurt.blockyanim"));
                this.stunAnim = BlockyAnimation.load(EpicFightMod.identifier(GS + "Stun.blockyanim"));
                // All 5 armed skeletons use the native Hytale Death animation per user preference!
                this.primaryAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Auto1.blockyanim"));
                this.secondaryAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Auto2.blockyanim"));
                this.tertiaryAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Auto3.blockyanim"));
                this.fourthAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Auto4.blockyanim"));
                this.fifthAnim = BlockyAnimation.load(EpicFightMod.identifier(GS_EFX + "Auto5.blockyanim"));
            }
            case ARCHER -> {
                this.primaryAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "BowShoot.blockyanim"));
                this.secondaryAnim = this.primaryAnim;
                this.tertiaryAnim = this.primaryAnim;
            }
            case MAGE -> {
                this.primaryAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "WandCharge.blockyanim"));
                this.secondaryAnim = BlockyAnimation.load(EpicFightMod.identifier(ARMED + "MagicWave.blockyanim"));
                this.tertiaryAnim = BlockyAnimation.load(EpicFightMod.identifier(HY + "WandCast.blockyanim"));
            }
        }
    }

    @Override
    public ResourceLocation getTextureLocation(ArmedSkeletonEntity entity) {
        ensureLoaded();
        return this.texLoc;
    }

    @Override
    public void render(ArmedSkeletonEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        ensureLoaded();
        if (this.model == null || this.model.roots.isEmpty()) {
            super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
            return;
        }

        BlendState bs = this.states.computeIfAbsent(entity, k -> new BlendState());
        long now = System.nanoTime();
        long elapsedNanos = (bs.lastNanos == 0L) ? 16_000_000L : (now - bs.lastNanos);
        float dt = (elapsedNanos < 1_000_000L) ? 0.0F : Mth.clamp(elapsedNanos * 1.0e-9F, 0.0F, 0.05F);
        if (dt > 0.0F || bs.lastNanos == 0L) bs.lastNanos = now;

        boolean freshHit = (entity.hurtTime > bs.lastHurtTime && entity.hurtTime > 0);
        bs.lastHurtTime = entity.hurtTime;

        int act = entity.getAction();
        AnimState nextState;
        if (!entity.isAlive() || entity.deathTime > 0) {
            nextState = AnimState.DEATH;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_SPAWN) {
            nextState = AnimState.SPAWN;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_STUN) {
            nextState = AnimState.STUN;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ALERTED) {
            nextState = AnimState.ALERTED;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_STEP_BACK) {
            nextState = AnimState.STEP_BACK;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ROLL_FWD) {
            nextState = AnimState.ROLL_FWD;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ROLL_BACK) {
            nextState = AnimState.ROLL_BACK;
        } else if (entity.getActionTimer() > 0 && (act == ArmedSkeletonEntity.ACTION_ATK_PRIMARY
                || act == ArmedSkeletonEntity.ACTION_SUMMON)) {
            nextState = AnimState.ATK_PRI;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ATK_SECONDARY) {
            nextState = AnimState.ATK_SEC;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ATK_TERTIARY) {
            nextState = AnimState.ATK_TER;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ATK_FOURTH) {
            nextState = AnimState.ATK_4;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_ATK_FIFTH) {
            nextState = AnimState.ATK_5;
        } else if (entity.getActionTimer() > 0 && act == ArmedSkeletonEntity.ACTION_SEARCH
                && entity.walkAnimation.speed(partialTick) < 0.05F) {
            nextState = AnimState.SEARCH;
        } else if (entity.hurtTime > 0 && (freshHit || bs.state != AnimState.HURT || bs.curAnim == null || bs.curTime < bs.curAnim.duration - 0.5F)) {
            nextState = AnimState.HURT;
        } else {
            // Combine walkAnimation.speed with actual horizontal delta so legs ALWAYS stride whenever moving
            float speed = Math.max(entity.walkAnimation.speed(partialTick),
                    (float) entity.getDeltaMovement().horizontalDistance() * 4.5F);
            boolean aggro = entity.isAggressive();
            if (bs.state == AnimState.RUN) {
                if (speed < 0.02F) nextState = AnimState.IDLE;
                else if (speed < 0.44F && !(aggro && speed > 0.34F)) nextState = AnimState.WALK;
                else nextState = AnimState.RUN;
            } else if (bs.state == AnimState.WALK || bs.state == AnimState.GUARD_WALK) {
                if (speed < 0.02F) nextState = AnimState.IDLE;
                else if (speed > 0.78F || (aggro && speed > 0.60F)) nextState = AnimState.RUN;
                else nextState = AnimState.WALK;
            } else {
                if (speed > 0.78F || (aggro && speed > 0.62F)) nextState = AnimState.RUN;
                else if (speed > 0.03F) nextState = AnimState.WALK;
                else nextState = AnimState.IDLE;
            }
        }

        BlockyAnimation nextAnim = switch (nextState) {
            case DEATH -> this.deathAnim;
            case SPAWN -> this.spawnAnim;
            case ALERTED -> this.alertedAnim;
            case STUN -> this.stunAnim;
            case STEP_BACK -> (this.stepBackAnim != null) ? this.stepBackAnim : this.idleAnim;
            case ROLL_FWD -> (this.rollFwdAnim != null) ? this.rollFwdAnim : this.runAnim;
            case ROLL_BACK -> (this.rollBackAnim != null) ? this.rollBackAnim : this.stepBackAnim;
            case SEARCH -> this.searchAnim;
            case ATK_PRI -> this.primaryAnim;
            case ATK_SEC -> this.secondaryAnim;
            case ATK_TER -> this.tertiaryAnim;
            case ATK_4 -> (this.fourthAnim != null) ? this.fourthAnim : this.primaryAnim;
            case ATK_5 -> (this.fifthAnim != null) ? this.fifthAnim : this.primaryAnim;
            case HURT -> this.hurtAnim;
            case RUN -> this.runAnim;
            case GUARD_WALK -> (this.guardWalkAnim != null) ? this.guardWalkAnim : this.walkAnim;
            case WALK -> this.walkAnim;
            default -> this.idleAnim;
        };

        if (bs.curAnim == null) {
            bs.curAnim = nextAnim;
            bs.state = nextState;
            bs.blendElapsed = 1.0F;
        } else if (nextState != bs.state || nextAnim != bs.curAnim) {
            bs.prevAnim = bs.curAnim;
            bs.prevTime = bs.curTime;
            bs.curAnim = nextAnim;
            bs.state = nextState;
            bs.blendElapsed = 0.0F;
            boolean oneShot = (nextState == AnimState.SPAWN || nextState == AnimState.ALERTED
                    || nextState == AnimState.STUN || nextState == AnimState.HURT
                    || nextState == AnimState.STEP_BACK || nextState == AnimState.ROLL_FWD || nextState == AnimState.ROLL_BACK
                    || nextState == AnimState.ATK_PRI || nextState == AnimState.ATK_SEC
                    || nextState == AnimState.ATK_TER || nextState == AnimState.ATK_4 || nextState == AnimState.ATK_5);
            bs.blendDuration = (nextState == AnimState.DEATH) ? 0.14F
                    : ((nextState == AnimState.SPAWN || nextState == AnimState.STEP_BACK
                        || nextState == AnimState.ROLL_FWD || nextState == AnimState.ROLL_BACK) ? 0.05F : (oneShot ? 0.08F : 0.18F));
            if (oneShot || nextState == AnimState.DEATH || nextState == AnimState.SEARCH) {
                bs.curTime = 0.0F;
            }
        } else if (nextState == AnimState.HURT && freshHit) {
            // Re-trigger flinch cleanly on consecutive hits instead of freezing on last frame
            bs.prevAnim = bs.curAnim;
            bs.prevTime = bs.curTime;
            bs.blendElapsed = 0.0F;
            bs.blendDuration = 0.06F;
            bs.curTime = 0.0F;
        }

        bs.blendElapsed = Math.min(bs.blendDuration, bs.blendElapsed + dt);
        float blendAlpha = (bs.blendDuration > 1e-4F) ? (bs.blendElapsed / bs.blendDuration) : 1.0F;
        blendAlpha = blendAlpha * blendAlpha * (3.0F - 2.0F * blendAlpha);

        if (nextState == AnimState.DEATH) {
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F);
        } else if (nextState == AnimState.SPAWN || nextState == AnimState.ALERTED
                || nextState == AnimState.STUN || nextState == AnimState.STEP_BACK
                || nextState == AnimState.ROLL_FWD || nextState == AnimState.ROLL_BACK
                || nextState == AnimState.ATK_PRI || nextState == AnimState.ATK_SEC
                || nextState == AnimState.ATK_TER || nextState == AnimState.ATK_4 || nextState == AnimState.ATK_5) {
            float durSec = Math.max(0.35F, entity.getActionMaxTicks() / 20.0F);
            float playRate = bs.curAnim.duration / (durSec * 60.0F);
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F * playRate);
        } else if (nextState == AnimState.HURT) {
            // Crisp recoil + fast recovery (~0.35s) so HURT never lingers past hurtTime!
            float hurtRate = (this.archetype == ArmedSkeletonEntity.Archetype.GREATSWORD) ? 2.35F : 1.25F;
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F * hurtRate);
        } else if (nextState == AnimState.WALK || nextState == AnimState.GUARD_WALK) {
            float mvSpd = Math.max(entity.walkAnimation.speed(partialTick),
                    (float) entity.getDeltaMovement().horizontalDistance() * 4.5F);
            float spd = Mth.clamp(mvSpd / 0.50F, 0.70F, 1.35F);
            bs.curTime += dt * 60.0F * spd;
        } else if (nextState == AnimState.RUN) {
            float mvSpd = Math.max(entity.walkAnimation.speed(partialTick),
                    (float) entity.getDeltaMovement().horizontalDistance() * 4.5F);
            float spd = Mth.clamp(mvSpd / 0.78F, 0.80F, 1.40F);
            bs.curTime += dt * 60.0F * spd;
        } else {
            bs.curTime += dt * 60.0F;
        }

        if (bs.prevAnim != null && !bs.prevAnim.holdLastKeyframe) {
            bs.prevTime += dt * 60.0F;
        }

        float tCur = bs.curAnim.normalizeTime(bs.curTime);
        float tPrev = (bs.prevAnim != null) ? bs.prevAnim.normalizeTime(bs.prevTime) : 0.0F;
        BlockyAnimation prevForBlend = (blendAlpha < 0.999F) ? bs.prevAnim : null;

        float alpha = 1.0F;
        if (entity.deathTime > 0) {
            float dp = entity.deathTime + partialTick;
            if (dp > ArmedSkeletonEntity.DEATH_FADE_START_TICKS) {
                float u = Mth.clamp((dp - ArmedSkeletonEntity.DEATH_FADE_START_TICKS)
                        / (float) (ArmedSkeletonEntity.DEATH_REMOVE_TICKS - ArmedSkeletonEntity.DEATH_FADE_START_TICKS), 0.0F, 1.0F);
                alpha = 1.0F - u * u * (3.0F - 2.0F * u);
            }
        }
        this.shadowStrength = alpha;
        if (alpha <= 0.01F) return;
        int alphaByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);

        float scale = BASE_SCALE * this.extraScale;
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.scale(scale, scale, scale);

        for (BlockyModel.Node root : this.model.roots) {
            renderNode(entity, root, bs.curAnim, tCur, prevForBlend, tPrev, blendAlpha,
                    poseStack, buffers, packedLight, OverlayTexture.NO_OVERLAY, alphaByte, alpha, scale);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
    }

    private void renderNode(ArmedSkeletonEntity entity, BlockyModel.Node node,
                            BlockyAnimation anim, float t,
                            BlockyAnimation prevAnim, float tPrev, float blendAlpha,
                            PoseStack poseStack, MultiBufferSource buffers,
                            int packedLight, int overlay, int alphaByte, float alpha, float worldScale) {
        BlockyAnimation.NodeTrack track = anim.getTrack(node.name);
        boolean vis = anim.sampleVisible(track, t, node.visible);

        poseStack.pushPose();
        anim.samplePosition(track, t, this.tmpPos);
        anim.sampleOrientation(track, t, this.tmpQuat);
        if (prevAnim != null) {
            BlockyAnimation.NodeTrack prevTrack = prevAnim.getTrack(node.name);
            prevAnim.samplePosition(prevTrack, tPrev, this.tmpPrevPos);
            prevAnim.sampleOrientation(prevTrack, tPrev, this.tmpPrevQuat);
            this.tmpPrevPos.lerp(this.tmpPos, blendAlpha, this.tmpPos);
            this.tmpPrevQuat.slerp(this.tmpQuat, blendAlpha, this.tmpQuat);
        }
        poseStack.translate(
                node.position.x + this.tmpPos.x,
                node.position.y + this.tmpPos.y,
                node.position.z + this.tmpPos.z
        );
        this.tmpNodeQuat.set(node.orientation).mul(this.tmpQuat);
        poseStack.mulPose(this.tmpNodeQuat);
        poseStack.translate(node.shapeOffset.x, node.shapeOffset.y, node.shapeOffset.z);

        // Shield bearer subtle guard raise pose on L-Arm/L-Forearm? Handled nicely by shield attachment position!
        if (vis && node.shapeType != BlockyModel.ShapeType.NONE && !node.faces.isEmpty()) {
            poseStack.pushPose();
            float sx = node.shapeStretch.x, sy = node.shapeStretch.y, sz = node.shapeStretch.z;
            poseStack.scale(sx, sy, sz);

            int light = node.fullbright ? LightTexture.FULL_BRIGHT : packedLight;
            boolean fading = alphaByte < 252;
            RenderType rt = node.fullbright
                    ? RenderType.eyes(node.texture)
                    : (fading ? RenderType.entityTranslucent(node.texture) : RenderType.entityCutoutNoCull(node.texture));
            VertexConsumer vc = buffers.getBuffer(rt);
            int rgb = node.fullbright ? alphaByte : 255;

            PoseStack.Pose pose = poseStack.last();
            boolean flipNormal = (sx * sy * sz) < 0.0F;
            if (node.shapeType == BlockyModel.ShapeType.BOX) {
                BlockyEntityRenderer.emitBox(vc, pose, node, light, overlay, flipNormal, rgb, rgb, rgb, alphaByte);
            } else if (node.shapeType == BlockyModel.ShapeType.QUAD) {
                BlockyEntityRenderer.emitQuad(vc, pose, node, light, overlay, flipNormal, rgb, rgb, rgb, alphaByte);
            }
            poseStack.popPose();
        }

        // Render true 3D held Starter weapons/bow/shield attached directly to skeletal hand/forearm bones!
        if (alpha > 0.25F) {
            if ("R-Hand".equals(node.name)) {
                ItemStack main = entity.getMainHandItem();
                if (!main.isEmpty()) {
                    renderHeldItem(entity, main, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                            0.0F, 0.0F, 0.0F, poseStack, buffers, packedLight, overlay, worldScale, alpha,
                            false, this.archetype == ArmedSkeletonEntity.Archetype.GREATSWORD);
                }
            } else if ("L-Hand".equals(node.name) && this.archetype == ArmedSkeletonEntity.Archetype.ARCHER) {
                ItemStack off = entity.getOffhandItem();
                if (!off.isEmpty()) {
                    renderHeldItem(entity, off, ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                            0.0F, 0.0F, 0.0F, poseStack, buffers, packedLight, overlay, worldScale, alpha, false, false);
                }
            } else if ("L-Forearm".equals(node.name) && this.archetype == ArmedSkeletonEntity.Archetype.SHIELD) {
                ItemStack off = entity.getOffhandItem();
                if (!off.isEmpty()) {
                    renderHeldItem(entity, off, ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                            4.5F, 0.0F, 0.0F, poseStack, buffers, packedLight, overlay, worldScale, alpha, true, false);
                }
            }
        }

        for (BlockyModel.Node child : node.children) {
            renderNode(entity, child, anim, t, prevAnim, tPrev, blendAlpha,
                    poseStack, buffers, packedLight, overlay, alphaByte, alpha, worldScale);
        }
        poseStack.popPose();
    }

    private static void renderHeldItem(ArmedSkeletonEntity entity, ItemStack stack, ItemDisplayContext ctx,
                                       float ox, float oy, float oz, PoseStack poseStack, MultiBufferSource buffers,
                                       int light, int overlay, float worldScale, float alpha,
                                       boolean isShield, boolean isGreatsword) {
        poseStack.pushPose();
        poseStack.translate(ox, oy, oz);
        float inv = (1.0F / worldScale) * (alpha < 0.99F ? alpha : 1.0F);
        poseStack.scale(inv, inv, inv);
        // Verified exact matrix transform (det=+1) converting MC ItemInHandLayer frame into Hytale hand bone space:
        //   - Weapons/Bow/Greatsword (Tool_R -> R-Hand): Rx(+90) * Ry(180) maps item blade-tip (+Y) -> Hytale +Z forward, spine (+Z) -> +Y up.
        //   - Shield on L-Forearm: ItemTransform.apply(leftHand=true) negates thirdperson_lefthand Ry(-90) -> Ry(+90),
        //     putting #front on -X (inward!). Applying Ry(180) as well flips #front cleanly back to +X (outward!).
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        Minecraft.getInstance().getItemRenderer().renderStatic(
                entity, stack, ctx, ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                poseStack, buffers, entity.level(), light, overlay, entity.getId()
        );
        poseStack.popPose();
    }
}
