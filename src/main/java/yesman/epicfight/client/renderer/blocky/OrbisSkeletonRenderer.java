package yesman.epicfight.client.renderer.blocky;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.entity.OrbisSkeletonEntity;

import java.util.WeakHashMap;

/**
 * Dedicated renderer for OrbisSkeletonEntity using all 17 curated Hytale .blockyanim clips:
 *   Idle, Search, Walk, Run, Sprint, Spawn, Alerted, Attack..3, Hurt/Hurt2/HurtHeavy, Death..4.
 * Smooth crossfades, continuous client-clock action playback, no red hurt flash, and silent fade-out corpse.
 */
public class OrbisSkeletonRenderer extends EntityRenderer<OrbisSkeletonEntity> {
    private static final float MODEL_SCALE = 0.0165F;
    private static final String BASE = "blockymodels/orbis_skeleton/";

    private final ResourceLocation modelLoc = EpicFightMod.identifier(BASE + "orbis_skeleton.blockymodel");
    private final ResourceLocation texLoc = EpicFightMod.identifier(BASE + "orbis_skeleton.png");
    private final ResourceLocation attModelLoc = EpicFightMod.identifier(BASE + "attachments/attachment_0.blockymodel");
    private final ResourceLocation attTexLoc = EpicFightMod.identifier(BASE + "attachments/attachment_0.png");

    private BlockyModel model;
    private BlockyAnimation idleAnim, searchAnim, walkAnim, runAnim, sprintAnim;
    private BlockyAnimation spawnAnim, alertedAnim;
    private BlockyAnimation attackAnim, attack2Anim, attack3Anim;
    private BlockyAnimation[] hurtAnims;
    private BlockyAnimation[] deathAnims;
    private boolean loaded = false;

    private enum AnimState {
        IDLE, SEARCH, WALK, RUN, SPRINT,
        SPAWN, ALERTED,
        ATTACK1, ATTACK2, ATTACK3,
        HURT, DEATH
    }

    private static final class BlendState {
        AnimState state = AnimState.IDLE;
        BlockyAnimation curAnim;
        float curTime;
        BlockyAnimation prevAnim;
        float prevTime;
        float blendElapsed = 1.0F;
        float blendDuration = 0.18F;
        long lastNanos = 0L;
    }

    private final WeakHashMap<OrbisSkeletonEntity, BlendState> states = new WeakHashMap<>();
    private final Vector3f tmpPos = new Vector3f();
    private final Vector3f tmpPrevPos = new Vector3f();
    private final Quaternionf tmpQuat = new Quaternionf();
    private final Quaternionf tmpPrevQuat = new Quaternionf();
    private final Quaternionf tmpNodeQuat = new Quaternionf();

    public OrbisSkeletonRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.50F;
    }

    private void ensureLoaded() {
        if (this.loaded) return;
        this.loaded = true;
        this.model = BlockyModel.load(this.modelLoc, this.texLoc);
        this.model.attach(this.attModelLoc, this.attTexLoc);
        String a = BASE + "animations/";
        this.idleAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Idle.blockyanim"));
        this.searchAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Search.blockyanim"));
        this.walkAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Walk.blockyanim"));
        this.runAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Run.blockyanim"));
        this.sprintAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Sprint.blockyanim"));
        this.spawnAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Spawn.blockyanim"));
        this.alertedAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Alerted.blockyanim"));
        this.attackAnim = BlockyAnimation.load(EpicFightMod.identifier(a + "Attack.blockyanim"));
        this.attack2Anim = BlockyAnimation.load(EpicFightMod.identifier(a + "Attack2.blockyanim"));
        this.attack3Anim = BlockyAnimation.load(EpicFightMod.identifier(a + "Attack3.blockyanim"));
        this.hurtAnims = new BlockyAnimation[] {
                BlockyAnimation.load(EpicFightMod.identifier(a + "Hurt.blockyanim")),
                BlockyAnimation.load(EpicFightMod.identifier(a + "Hurt2.blockyanim")),
                BlockyAnimation.load(EpicFightMod.identifier(a + "HurtHeavy.blockyanim")),
        };
        this.deathAnims = new BlockyAnimation[] {
                BlockyAnimation.load(EpicFightMod.identifier(a + "Death.blockyanim")),
                BlockyAnimation.load(EpicFightMod.identifier(a + "Death2.blockyanim")),
                BlockyAnimation.load(EpicFightMod.identifier(a + "Death3.blockyanim")),
                BlockyAnimation.load(EpicFightMod.identifier(a + "Death4.blockyanim")),
        };
    }

    @Override
    public ResourceLocation getTextureLocation(OrbisSkeletonEntity entity) {
        return this.texLoc;
    }

    @Override
    public void render(OrbisSkeletonEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        ensureLoaded();
        if (this.model == null || this.model.roots.isEmpty()) {
            super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
            return;
        }

        BlendState bs = this.states.computeIfAbsent(entity, k -> new BlendState());
        long nowNanos = System.nanoTime();
        long elapsedNanos = (bs.lastNanos == 0L) ? 16_000_000L : (nowNanos - bs.lastNanos);
        float dt = (elapsedNanos < 1_000_000L) ? 0.0F : Mth.clamp(elapsedNanos * 1.0e-9F, 0.0F, 0.05F);
        if (dt > 0.0F || bs.lastNanos == 0L) {
            bs.lastNanos = nowNanos;
        }

        AnimState nextState;
        int action = entity.getAction();
        if (!entity.isAlive() || entity.deathTime > 0) {
            nextState = AnimState.DEATH;
        } else if (entity.getActionTimer() > 0 && action == OrbisSkeletonEntity.ACTION_SPAWN) {
            nextState = AnimState.SPAWN;
        } else if (entity.getActionTimer() > 0 && action == OrbisSkeletonEntity.ACTION_ALERTED) {
            nextState = AnimState.ALERTED;
        } else if (entity.getActionTimer() > 0 && action == OrbisSkeletonEntity.ACTION_ATTACK1) {
            nextState = AnimState.ATTACK1;
        } else if (entity.getActionTimer() > 0 && action == OrbisSkeletonEntity.ACTION_ATTACK2) {
            nextState = AnimState.ATTACK2;
        } else if (entity.getActionTimer() > 0 && action == OrbisSkeletonEntity.ACTION_ATTACK3) {
            nextState = AnimState.ATTACK3;
        } else if (entity.hurtTime > 0) {
            nextState = AnimState.HURT;
        } else {
            float speed = entity.walkAnimation.speed(partialTick);
            boolean aggro = entity.isAggressive();
            if (speed < 0.05F) {
                nextState = (entity.getActionTimer() > 0 && action == OrbisSkeletonEntity.ACTION_SEARCH)
                        ? AnimState.SEARCH : AnimState.IDLE;
            } else if (aggro && speed > 0.85F) {
                nextState = AnimState.SPRINT;
            } else if (aggro || speed > 0.65F) {
                nextState = (bs.state == AnimState.SPRINT && speed > 0.72F) ? AnimState.SPRINT : AnimState.RUN;
            } else {
                nextState = AnimState.WALK;
            }
        }

        BlockyAnimation nextAnim = switch (nextState) {
            case DEATH -> this.deathAnims[Mth.clamp(entity.getDeathVariant(), 0, this.deathAnims.length - 1)];
            case SPAWN -> this.spawnAnim;
            case ALERTED -> this.alertedAnim;
            case ATTACK1 -> this.attackAnim;
            case ATTACK2 -> this.attack2Anim;
            case ATTACK3 -> this.attack3Anim;
            case HURT -> this.hurtAnims[Mth.clamp(entity.getHurtVariant(), 0, this.hurtAnims.length - 1)];
            case SEARCH -> this.searchAnim;
            case SPRINT -> this.sprintAnim;
            case RUN -> this.runAnim;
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
                    || nextState == AnimState.ATTACK1 || nextState == AnimState.ATTACK2
                    || nextState == AnimState.ATTACK3 || nextState == AnimState.HURT);
            bs.blendDuration = (nextState == AnimState.DEATH) ? 0.14F : (oneShot ? 0.09F : 0.20F);
            if (oneShot || nextState == AnimState.DEATH || nextState == AnimState.SEARCH) {
                bs.curTime = 0.0F;
            }
        }

        bs.blendElapsed = Math.min(bs.blendDuration, bs.blendElapsed + dt);
        float blendAlpha = (bs.blendDuration > 1e-4F) ? (bs.blendElapsed / bs.blendDuration) : 1.0F;
        blendAlpha = blendAlpha * blendAlpha * (3.0F - 2.0F * blendAlpha);

        if (nextState == AnimState.DEATH) {
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F);
        } else if (nextState == AnimState.ATTACK1 || nextState == AnimState.ATTACK2
                || nextState == AnimState.ATTACK3 || nextState == AnimState.SPAWN || nextState == AnimState.ALERTED) {
            float durSec = Math.max(0.35F, entity.getActionMaxTicks() / 20.0F);
            float playRate = bs.curAnim.duration / (durSec * 60.0F);
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F * playRate);
        } else if (nextState == AnimState.HURT) {
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F);
        } else if (nextState == AnimState.WALK) {
            float spd = Mth.clamp(entity.walkAnimation.speed(partialTick) / 0.45F, 0.70F, 1.30F);
            bs.curTime += dt * 60.0F * spd;
        } else if (nextState == AnimState.RUN || nextState == AnimState.SPRINT) {
            float spd = Mth.clamp(entity.walkAnimation.speed(partialTick) / 0.80F, 0.85F, 1.35F);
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

        // Smooth corpse fade-out without vanilla smoke
        float alpha = 1.0F;
        if (entity.deathTime > 0) {
            float dp = entity.deathTime + partialTick;
            float fStart = OrbisSkeletonEntity.DEATH_FADE_START_TICKS;
            float fEnd = OrbisSkeletonEntity.DEATH_REMOVE_TICKS;
            if (dp > fStart) {
                float u = Mth.clamp((dp - fStart) / (fEnd - fStart), 0.0F, 1.0F);
                alpha = 1.0F - u * u * (3.0F - 2.0F * u);
            }
        }
        this.shadowStrength = alpha;
        if (alpha <= 0.01F) {
            return;
        }
        int alphaByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);

        for (BlockyModel.Node root : this.model.roots) {
            renderNode(root, bs.curAnim, tCur, prevForBlend, tPrev, blendAlpha,
                    poseStack, buffers, packedLight, OverlayTexture.NO_OVERLAY, alphaByte);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
    }

    private void renderNode(BlockyModel.Node node,
                            BlockyAnimation anim, float t,
                            BlockyAnimation prevAnim, float tPrev, float blendAlpha,
                            PoseStack poseStack, MultiBufferSource buffers,
                            int packedLight, int overlay, int alphaByte) {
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

        if (vis && node.shapeType != BlockyModel.ShapeType.NONE && !node.faces.isEmpty()) {
            poseStack.pushPose();
            float sx = node.shapeStretch.x;
            float sy = node.shapeStretch.y;
            float sz = node.shapeStretch.z;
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

        for (BlockyModel.Node child : node.children) {
            renderNode(child, anim, t, prevAnim, tPrev, blendAlpha,
                    poseStack, buffers, packedLight, overlay, alphaByte);
        }
        poseStack.popPose();
    }
}
