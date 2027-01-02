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
import net.minecraft.world.entity.Mob;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;

import java.util.WeakHashMap;

/**
 * Reusable native renderer for ANY Hytale .blockymodel + .blockyanim Mob entity in Minecraft 1.21.1.
 * Handles hierarchical bone animation, negative-stretch mirroring, per-face UV mirror/angle,
 * attached glowing eyes (fullbright), hit flash overlay, and Idle/Walk/Run/Death switching.
 */
public class BlockyEntityRenderer<T extends Mob> extends EntityRenderer<T> {
    private final ResourceLocation modelLoc;
    private final ResourceLocation textureLoc;
    private final ResourceLocation attachModelLoc;
    private final ResourceLocation attachTexLoc;
    private final ResourceLocation idleAnimLoc;
    private final ResourceLocation walkAnimLoc;
    private final ResourceLocation runAnimLoc;
    private final ResourceLocation deathAnimLoc;
    private final ResourceLocation attackAnimLoc;
    private final ResourceLocation attack2AnimLoc;
    private final ResourceLocation attack3AnimLoc;
    private final ResourceLocation hurtAnimLoc;
    private final ResourceLocation spawnAnimLoc;
    private final ResourceLocation alertedAnimLoc;
    private final ResourceLocation stunAnimLoc;
    private final ResourceLocation searchAnimLoc;
    private final float modelScale;

    private BlockyModel model;
    private BlockyAnimation idleAnim;
    private BlockyAnimation walkAnim;
    private BlockyAnimation runAnim;
    private BlockyAnimation deathAnim;
    private BlockyAnimation attackAnim;
    private BlockyAnimation attack2Anim;
    private BlockyAnimation attack3Anim;
    private BlockyAnimation hurtAnim;
    private BlockyAnimation spawnAnim;
    private BlockyAnimation alertedAnim;
    private BlockyAnimation stunAnim;
    private BlockyAnimation searchAnim;
    private boolean loaded = false;

    // Smooth per-entity animation crossfade & hysteresis state (auto-freed when entity is GC'd)
    private enum AnimState { IDLE, SEARCH, WALK, RUN, SPAWN, ALERTED, ATTACK, ATTACK2, ATTACK3, HURT, STUN, DEATH }

    private static final class AnimBlendState {
        AnimState state = AnimState.IDLE;
        BlockyAnimation curAnim;
        float curTime;
        BlockyAnimation prevAnim;
        float prevTime;
        float blendElapsed = 1.0F;
        float blendDuration = 0.20F;
        long lastNanos = 0L;
    }

    private final WeakHashMap<Mob, AnimBlendState> blendStates = new WeakHashMap<>();

    // Reusable scratch vectors/quaternions (render thread only)
    private final Vector3f tmpPos = new Vector3f();
    private final Vector3f tmpPrevPos = new Vector3f();
    private final Quaternionf tmpQuat = new Quaternionf();
    private final Quaternionf tmpPrevQuat = new Quaternionf();
    private final Quaternionf tmpNodeQuat = new Quaternionf();

    public BlockyEntityRenderer(EntityRendererProvider.Context ctx, String folderName, float modelScale,
                                boolean hasAttachment0) {
        this(ctx, folderName, "animations", modelScale, hasAttachment0, false);
    }

    public BlockyEntityRenderer(EntityRendererProvider.Context ctx, String folderName, String animSubdir,
                                float modelScale, boolean hasAttachment0, boolean hasCombatAnims) {
        this(ctx, folderName, animSubdir, modelScale, hasAttachment0, hasCombatAnims, "attachment_0.png");
    }

    public BlockyEntityRenderer(EntityRendererProvider.Context ctx, String folderName, String animSubdir,
                                float modelScale, boolean hasAttachment0, boolean hasCombatAnims,
                                String attachTexFile) {
        super(ctx);
        String base = "blockymodels/" + folderName + "/";
        String animBase = base + animSubdir + "/";
        this.modelLoc = EpicFightMod.identifier(base + folderName + ".blockymodel");
        this.textureLoc = EpicFightMod.identifier(base + folderName + ".png");
        this.attachModelLoc = hasAttachment0 ? EpicFightMod.identifier(base + "attachments/attachment_0.blockymodel") : null;
        this.attachTexLoc = hasAttachment0 ? EpicFightMod.identifier(base + "attachments/" + attachTexFile) : null;
        this.idleAnimLoc = EpicFightMod.identifier(animBase + "Idle.blockyanim");
        this.walkAnimLoc = EpicFightMod.identifier(animBase + "Walk.blockyanim");
        this.runAnimLoc = EpicFightMod.identifier(animBase + "Run.blockyanim");
        this.deathAnimLoc = EpicFightMod.identifier(animBase + "Death.blockyanim");
        this.attackAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Attack.blockyanim") : null;
        this.attack2AnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Attack2.blockyanim") : null;
        this.attack3AnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Attack3.blockyanim") : null;
        this.hurtAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Hurt.blockyanim") : null;
        this.spawnAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Spawn.blockyanim") : null;
        this.alertedAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Alerted.blockyanim") : null;
        this.stunAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Stun.blockyanim") : null;
        this.searchAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Search.blockyanim") : null;
        this.modelScale = modelScale;
        this.shadowRadius = 0.50F;
    }

    private void ensureLoaded() {
        if (this.loaded) return;
        this.loaded = true;
        this.model = BlockyModel.load(this.modelLoc, this.textureLoc);
        if (this.attachModelLoc != null && this.attachTexLoc != null) {
            this.model.attach(this.attachModelLoc, this.attachTexLoc);
        }
        this.idleAnim = BlockyAnimation.load(this.idleAnimLoc);
        this.walkAnim = BlockyAnimation.load(this.walkAnimLoc);
        this.runAnim = BlockyAnimation.load(this.runAnimLoc);
        this.deathAnim = BlockyAnimation.load(this.deathAnimLoc);
        if (this.attackAnimLoc != null) this.attackAnim = BlockyAnimation.load(this.attackAnimLoc);
        if (this.attack2AnimLoc != null) this.attack2Anim = BlockyAnimation.load(this.attack2AnimLoc);
        if (this.attack3AnimLoc != null) this.attack3Anim = BlockyAnimation.load(this.attack3AnimLoc);
        if (this.hurtAnimLoc != null) this.hurtAnim = BlockyAnimation.load(this.hurtAnimLoc);
        if (this.spawnAnimLoc != null) this.spawnAnim = BlockyAnimation.load(this.spawnAnimLoc);
        if (this.alertedAnimLoc != null) this.alertedAnim = BlockyAnimation.load(this.alertedAnimLoc);
        if (this.stunAnimLoc != null) this.stunAnim = BlockyAnimation.load(this.stunAnimLoc);
        if (this.searchAnimLoc != null) this.searchAnim = BlockyAnimation.load(this.searchAnimLoc);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return this.textureLoc;
    }

    @Override
    public void render(T entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        ensureLoaded();
        if (this.model == null || this.model.roots.isEmpty()) {
            super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
            return;
        }

        AnimBlendState bs = this.blendStates.computeIfAbsent(entity, k -> new AnimBlendState());
        long nowNanos = System.nanoTime();
        long elapsedNanos = (bs.lastNanos == 0L) ? 16_000_000L : (nowNanos - bs.lastNanos);
        // Guard against double-advancing when rendered twice in the same frame (e.g. world + Target HUD portrait)
        float dt = (elapsedNanos < 1_000_000L) ? 0.0F : Mth.clamp(elapsedNanos * 1.0e-9F, 0.0F, 0.05F);
        if (dt > 0.0F || bs.lastNanos == 0L) {
            bs.lastNanos = nowNanos;
        }

        // Choose target animation state with hysteresis to eliminate flickering on speed thresholds
        AnimState nextState;
        if (!entity.isAlive() || entity.deathTime > 0) {
            nextState = AnimState.DEATH;
        } else if (entity instanceof yesman.epicfight.world.entity.HytaleSkeletonZombieEntity z && z.getActionTimer() > 0) {
            int act = z.getAction();
            if (act == yesman.epicfight.world.entity.HytaleSkeletonZombieEntity.ACTION_SPAWN && this.spawnAnim != null) {
                nextState = AnimState.SPAWN;
            } else if (act == yesman.epicfight.world.entity.HytaleSkeletonZombieEntity.ACTION_STUN && this.stunAnim != null) {
                nextState = AnimState.STUN;
            } else if (act == yesman.epicfight.world.entity.HytaleSkeletonZombieEntity.ACTION_ALERTED && this.alertedAnim != null) {
                nextState = AnimState.ALERTED;
            } else if (act == yesman.epicfight.world.entity.HytaleSkeletonZombieEntity.ACTION_SEARCH && this.searchAnim != null
                    && entity.walkAnimation.speed(partialTick) < 0.05F) {
                nextState = AnimState.SEARCH;
            } else {
                nextState = AnimState.IDLE;
            }
        } else if (entity instanceof yesman.epicfight.world.entity.HytaleSkeletonZombieEntity z
                && z.getAttackTimer() > 0 && this.attackAnim != null) {
            nextState = switch (z.getAttackVariant()) {
                case 1 -> (this.attack2Anim != null) ? AnimState.ATTACK2 : AnimState.ATTACK;
                case 2 -> (this.attack3Anim != null) ? AnimState.ATTACK3 : AnimState.ATTACK;
                default -> AnimState.ATTACK;
            };
        } else if (entity.hurtTime > 0 && this.hurtAnim != null) {
            nextState = AnimState.HURT;
        } else {
            float speed = entity.walkAnimation.speed(partialTick);
            boolean aggro = entity.isAggressive();
            if (bs.state == AnimState.RUN) {
                if (speed < 0.03F) nextState = AnimState.IDLE;
                else if (speed < 0.52F && !(aggro && speed > 0.44F)) nextState = AnimState.WALK;
                else nextState = AnimState.RUN;
            } else if (bs.state == AnimState.WALK) {
                if (speed < 0.03F) nextState = AnimState.IDLE;
                else if (speed > 0.72F || (aggro && speed > 0.58F)) nextState = AnimState.RUN;
                else nextState = AnimState.WALK;
            } else {
                if (speed > 0.72F || (aggro && speed > 0.62F)) nextState = AnimState.RUN;
                else if (speed > 0.08F) nextState = AnimState.WALK;
                else nextState = AnimState.IDLE;
            }
        }

        BlockyAnimation nextAnim = switch (nextState) {
            case DEATH -> this.deathAnim;
            case SPAWN -> this.spawnAnim;
            case ALERTED -> this.alertedAnim;
            case STUN -> this.stunAnim;
            case SEARCH -> this.searchAnim;
            case ATTACK -> this.attackAnim;
            case ATTACK2 -> this.attack2Anim;
            case ATTACK3 -> this.attack3Anim;
            case HURT -> this.hurtAnim;
            case RUN -> this.runAnim;
            case WALK -> this.walkAnim;
            default -> this.idleAnim;
        };

        // Start smooth crossfade when state changes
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
            boolean isAction = (nextState == AnimState.ATTACK || nextState == AnimState.ATTACK2
                    || nextState == AnimState.ATTACK3 || nextState == AnimState.HURT
                    || nextState == AnimState.SPAWN || nextState == AnimState.ALERTED
                    || nextState == AnimState.STUN);
            bs.blendDuration = (nextState == AnimState.DEATH) ? 0.14F
                    : (nextState == AnimState.SPAWN ? 0.05F : (isAction ? 0.10F : 0.22F));
            if (isAction || nextState == AnimState.DEATH || nextState == AnimState.SEARCH) {
                bs.curTime = 0.0F;
            }
        }

        // Advance blend timer and continuous animation timelines smoothly (60 FPS Hytale units)
        bs.blendElapsed = Math.min(bs.blendDuration, bs.blendElapsed + dt);
        float blendAlpha = (bs.blendDuration > 1e-4F) ? (bs.blendElapsed / bs.blendDuration) : 1.0F;
        // Smoothstep crossfade curve
        blendAlpha = blendAlpha * blendAlpha * (3.0F - 2.0F * blendAlpha);

        if (nextState == AnimState.DEATH) {
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F);
        } else if ((nextState == AnimState.SPAWN || nextState == AnimState.ALERTED || nextState == AnimState.STUN)
                && entity instanceof yesman.epicfight.world.entity.HytaleSkeletonZombieEntity z) {
            float actDurSec = Math.max(0.4F, z.getActionMaxTicks() / 20.0F);
            float playRate = bs.curAnim.duration / (actDurSec * 60.0F);
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F * playRate);
        } else if ((nextState == AnimState.ATTACK || nextState == AnimState.ATTACK2 || nextState == AnimState.ATTACK3)
                && entity instanceof yesman.epicfight.world.entity.HytaleSkeletonZombieEntity z) {
            // Pure client-clock playback scaled smoothly to attack duration (zero network tick sawtooth!)
            float atkDurSec = Math.max(0.4F, z.getAttackMaxTicks() / 20.0F);
            float playRate = bs.curAnim.duration / (atkDurSec * 60.0F);
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F * playRate);
        } else if (nextState == AnimState.HURT) {
            // Play hurt flinch cleanly on client clock (~0.5s) without hurtTime packet stutter
            float playRate = (bs.curAnim.duration * 0.65F) / 30.0F;
            bs.curTime = Math.min(bs.curAnim.duration, bs.curTime + dt * 60.0F * playRate);
        } else if (nextState == AnimState.WALK) {
            float speed = Mth.clamp(entity.walkAnimation.speed(partialTick) / 0.50F, 0.65F, 1.35F);
            bs.curTime += dt * 60.0F * speed;
        } else if (nextState == AnimState.RUN) {
            float speed = Mth.clamp(entity.walkAnimation.speed(partialTick) / 0.78F, 0.75F, 1.40F);
            bs.curTime += dt * 60.0F * speed;
        } else {
            bs.curTime += dt * 60.0F;
        }

        if (bs.prevAnim != null && !bs.prevAnim.holdLastKeyframe) {
            bs.prevTime += dt * 60.0F;
        }

        float tCur = bs.curAnim.normalizeTime(bs.curTime);
        float tPrev = (bs.prevAnim != null) ? bs.prevAnim.normalizeTime(bs.prevTime) : 0.0F;
        BlockyAnimation prevForBlend = (blendAlpha < 0.999F) ? bs.prevAnim : null;

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        // Clean render without vanilla red hurt/death flash overlay
        int overlay = OverlayTexture.NO_OVERLAY;

        // Smooth corpse fade-out for Skeleton (no vanilla death smoke)
        float alpha = 1.0F;
        if (entity instanceof yesman.epicfight.world.entity.HytaleSkeletonZombieEntity && entity.deathTime > 0) {
            float deathProgress = entity.deathTime + partialTick;
            float fadeStart = yesman.epicfight.world.entity.HytaleSkeletonZombieEntity.DEATH_FADE_START_TICKS;
            float fadeEnd = yesman.epicfight.world.entity.HytaleSkeletonZombieEntity.DEATH_REMOVE_TICKS;
            if (deathProgress > fadeStart) {
                float u = Mth.clamp((deathProgress - fadeStart) / (fadeEnd - fadeStart), 0.0F, 1.0F);
                alpha = 1.0F - u * u * (3.0F - 2.0F * u);
            }
        }
        this.shadowStrength = alpha;
        if (alpha <= 0.01F) {
            return;
        }
        int alphaByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);

        poseStack.pushPose();
        // MC yaw 0 faces +Z south; Hytale +Z is front -> rotate -bodyYaw so mob walks face-forward!
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.scale(this.modelScale, this.modelScale, this.modelScale);

        for (BlockyModel.Node root : this.model.roots) {
            renderNode(root, bs.curAnim, tCur, prevForBlend, tPrev, blendAlpha, poseStack, buffers, packedLight, overlay, alphaByte);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
    }

    private void renderNode(BlockyModel.Node node,
                            BlockyAnimation anim, float t,
                            BlockyAnimation prevAnim, float tPrev, float blendAlpha,
                            PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay, int alphaByte) {
        BlockyAnimation.NodeTrack track = anim.getTrack(node.name);
        boolean vis = anim.sampleVisible(track, t, node.visible);

        poseStack.pushPose();

        // 1) Node pivot position + smoothly crossfaded animation delta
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

        // 2) Node rest orientation * crossfaded animation delta orientation
        this.tmpNodeQuat.set(node.orientation).mul(this.tmpQuat);
        poseStack.mulPose(this.tmpNodeQuat);

        // 3) Hytale spec: shapeOffset shifts BOTH this node's shape AND all child node pivots!
        //    (shapeStretch ONLY scales this node's shape, NOT its children.)
        poseStack.translate(node.shapeOffset.x, node.shapeOffset.y, node.shapeOffset.z);

        // 4) Render geometry (if visible)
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

            // For additive fullbright eyes, scale RGB alongside alpha so glow fades cleanly to zero
            int rCol = node.fullbright ? alphaByte : 255;
            int gCol = node.fullbright ? alphaByte : 255;
            int bCol = node.fullbright ? alphaByte : 255;

            PoseStack.Pose pose = poseStack.last();
            boolean flipNormal = (sx * sy * sz) < 0.0F;

            if (node.shapeType == BlockyModel.ShapeType.BOX) {
                emitBox(vc, pose, node, light, overlay, flipNormal, rCol, gCol, bCol, alphaByte);
            } else if (node.shapeType == BlockyModel.ShapeType.QUAD) {
                emitQuad(vc, pose, node, light, overlay, flipNormal, rCol, gCol, bCol, alphaByte);
            }
            poseStack.popPose();
        }

        // 5) Recurse to children (inheriting position + orientation + shapeOffset)
        for (BlockyModel.Node child : node.children) {
            renderNode(child, anim, t, prevAnim, tPrev, blendAlpha, poseStack, buffers, packedLight, overlay, alphaByte);
        }

        poseStack.popPose();
    }

    static void emitBox(VertexConsumer vc, PoseStack.Pose pose,
                                BlockyModel.Node node, int light, int overlay, boolean flipNormal,
                                int rCol, int gCol, int bCol, int aCol) {
        float hx = node.shapeSize.x * 0.5F;
        float hy = node.shapeSize.y * 0.5F;
        float hz = node.shapeSize.z * 0.5F;
        float tw = node.texWidth;
        float th = node.texHeight;
        int wX = Math.round(node.shapeSize.x);
        int wY = Math.round(node.shapeSize.y);
        int wZ = Math.round(node.shapeSize.z);
        float ns = flipNormal ? -1.0F : 1.0F;

        // FRONT (+Z)
        BlockyModel.FaceUv f = node.faces.get("front");
        if (f != null) {
            emitFace(vc, pose, f, tw, th, wX, wY, light, overlay, rCol, gCol, bCol, aCol,
                    -hx,  hy,  hz,   hx,  hy,  hz,   hx, -hy,  hz,  -hx, -hy,  hz,
                    0, 0, ns);
        }
        // BACK (-Z)
        BlockyModel.FaceUv b = node.faces.get("back");
        if (b != null) {
            emitFace(vc, pose, b, tw, th, wX, wY, light, overlay, rCol, gCol, bCol, aCol,
                     hx,  hy, -hz,  -hx,  hy, -hz,  -hx, -hy, -hz,   hx, -hy, -hz,
                    0, 0, -ns);
        }
        // RIGHT (-X in Hytale: character's right arm is at X=-15!)
        BlockyModel.FaceUv r = node.faces.get("right");
        if (r != null) {
            emitFace(vc, pose, r, tw, th, wZ, wY, light, overlay, rCol, gCol, bCol, aCol,
                    -hx,  hy, -hz,  -hx,  hy,  hz,  -hx, -hy,  hz,  -hx, -hy, -hz,
                    -ns, 0, 0);
        }
        // LEFT (+X in Hytale: character's left arm is at X=+15!)
        BlockyModel.FaceUv l = node.faces.get("left");
        if (l != null) {
            emitFace(vc, pose, l, tw, th, wZ, wY, light, overlay, rCol, gCol, bCol, aCol,
                     hx,  hy,  hz,   hx,  hy, -hz,   hx, -hy, -hz,   hx, -hy,  hz,
                    ns, 0, 0);
        }
        // TOP (+Y)
        BlockyModel.FaceUv t = node.faces.get("top");
        if (t != null) {
            emitFace(vc, pose, t, tw, th, wX, wZ, light, overlay, rCol, gCol, bCol, aCol,
                    -hx,  hy, -hz,   hx,  hy, -hz,   hx,  hy,  hz,  -hx,  hy,  hz,
                    0, ns, 0);
        }
        // BOTTOM (-Y)
        BlockyModel.FaceUv bt = node.faces.get("bottom");
        if (bt != null) {
            emitFace(vc, pose, bt, tw, th, wX, wZ, light, overlay, rCol, gCol, bCol, aCol,
                    -hx, -hy,  hz,   hx, -hy,  hz,   hx, -hy, -hz,  -hx, -hy, -hz,
                    0, -ns, 0);
        }
    }

    static void emitQuad(VertexConsumer vc, PoseStack.Pose pose,
                                 BlockyModel.Node node, int light, int overlay, boolean flipNormal,
                                 int rCol, int gCol, int bCol, int aCol) {
        BlockyModel.FaceUv f = node.faces.get("front");
        if (f == null) return;
        float hx = node.shapeSize.x * 0.5F;
        float hy = node.shapeSize.y * 0.5F;
        int fw = Math.round(node.shapeSize.x);
        int fh = Math.round(node.shapeSize.y);
        // Honor Hytale shape.settings.normal (+Z, -Z, +X, -X, +Y, -Y) so side skirt panels
        // (e.g. Mage L_Side_Cloth_1/2 [+X], R_Side_Cloth_1/2 [-X]) wrap properly around the hips!
        // Note: pose's normal matrix already carries scale sign inversion, so pass unflipped axis normals.
        switch (node.quadNormal) {
            case "+X" -> emitFace(vc, pose, f, node.texWidth, node.texHeight, fw, fh, light, overlay, rCol, gCol, bCol, aCol,
                    0.0F,  hy,  hx,   0.0F,  hy, -hx,   0.0F, -hy, -hx,   0.0F, -hy,  hx,   1,  0,  0);
            case "-X" -> emitFace(vc, pose, f, node.texWidth, node.texHeight, fw, fh, light, overlay, rCol, gCol, bCol, aCol,
                    0.0F,  hy, -hx,   0.0F,  hy,  hx,   0.0F, -hy,  hx,   0.0F, -hy, -hx,  -1,  0,  0);
            case "-Z" -> emitFace(vc, pose, f, node.texWidth, node.texHeight, fw, fh, light, overlay, rCol, gCol, bCol, aCol,
                     hx,  hy, 0.0F,   -hx,  hy, 0.0F,   -hx, -hy, 0.0F,    hx, -hy, 0.0F,   0,  0, -1);
            case "+Y" -> emitFace(vc, pose, f, node.texWidth, node.texHeight, fw, fh, light, overlay, rCol, gCol, bCol, aCol,
                    -hx, 0.0F, -hy,    hx, 0.0F, -hy,    hx, 0.0F,  hy,   -hx, 0.0F,  hy,   0,  1,  0);
            case "-Y" -> emitFace(vc, pose, f, node.texWidth, node.texHeight, fw, fh, light, overlay, rCol, gCol, bCol, aCol,
                    -hx, 0.0F,  hy,    hx, 0.0F,  hy,    hx, 0.0F, -hy,   -hx, 0.0F, -hy,   0, -1,  0);
            default   -> emitFace(vc, pose, f, node.texWidth, node.texHeight, fw, fh, light, overlay, rCol, gCol, bCol, aCol,
                    -hx,  hy, 0.0F,    hx,  hy, 0.0F,    hx, -hy, 0.0F,   -hx, -hy, 0.0F,   0,  0,  1);
        }
    }

    private static void emitFace(VertexConsumer vc, PoseStack.Pose pose,
                                 BlockyModel.FaceUv uv, float tw, float th, int faceW, int faceH,
                                 int light, int overlay, int rCol, int gCol, int bCol, int aCol,
                                 float x0, float y0, float z0,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 float x3, float y3, float z3,
                                 float nx, float ny, float nz) {
        int ang = ((uv.angle() % 360) + 360) % 360;
        // Official Hytale .blockymodel UV basis formula (pixel space, Y-down):
        //   mirrorX/mirrorY negate the signed UV span FROM the anchor (ox, oy)
        //   so a mirrored face extends to (ox - w, oy) or (ox, oy - h), NOT past the right/bottom edge!
        //   angle rotates the signed (u, v) basis vectors around the anchor (ox, oy).
        float ux = uv.mirrorX() ? -faceW : faceW;
        float uy = 0.0F;
        float vx = 0.0F;
        float vy = uv.mirrorY() ? -faceH : faceH;
        float rx, ry, qx, qy;
        switch (ang) {
            case 90  -> { rx = -uy; ry =  ux; qx = -vy; qy =  vx; }
            case 180 -> { rx = -ux; ry = -uy; qx = -vx; qy = -vy; }
            case 270 -> { rx =  uy; ry = -ux; qx =  vy; qy = -vx; }
            default  -> { rx =  ux; ry =  uy; qx =  vx; qy =  vy; }
        }
        float ox = uv.ox();
        float oy = uv.oy();
        // 4 corners in TL, TR, BR, BL order normalized by texture dimensions
        float[] ru = {
            ox / tw,
            (ox + rx) / tw,
            (ox + rx + qx) / tw,
            (ox + qx) / tw
        };
        float[] rv = {
            oy / th,
            (oy + ry) / th,
            (oy + ry + qy) / th,
            (oy + qy) / th
        };

        // Emit counter-clockwise quad (MC default front face)
        vc.addVertex(pose, x0, y0, z0).setColor(rCol, gCol, bCol, aCol).setUv(ru[0], rv[0]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(rCol, gCol, bCol, aCol).setUv(ru[3], rv[3]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(rCol, gCol, bCol, aCol).setUv(ru[2], rv[2]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(rCol, gCol, bCol, aCol).setUv(ru[1], rv[1]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
