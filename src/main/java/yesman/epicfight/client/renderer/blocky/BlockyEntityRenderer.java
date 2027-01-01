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
    private boolean loaded = false;

    // Reusable scratch vectors/quaternions (render thread only)
    private final Vector3f tmpPos = new Vector3f();
    private final Quaternionf tmpQuat = new Quaternionf();
    private final Quaternionf tmpNodeQuat = new Quaternionf();

    public BlockyEntityRenderer(EntityRendererProvider.Context ctx, String folderName, float modelScale,
                                boolean hasAttachment0) {
        this(ctx, folderName, "animations", modelScale, hasAttachment0, false);
    }

    public BlockyEntityRenderer(EntityRendererProvider.Context ctx, String folderName, String animSubdir,
                                float modelScale, boolean hasAttachment0, boolean hasCombatAnims) {
        super(ctx);
        String base = "blockymodels/" + folderName + "/";
        String animBase = base + animSubdir + "/";
        this.modelLoc = EpicFightMod.identifier(base + folderName + ".blockymodel");
        this.textureLoc = EpicFightMod.identifier(base + folderName + ".png");
        this.attachModelLoc = hasAttachment0 ? EpicFightMod.identifier(base + "attachments/attachment_0.blockymodel") : null;
        this.attachTexLoc = hasAttachment0 ? EpicFightMod.identifier(base + "attachments/attachment_0.png") : null;
        this.idleAnimLoc = EpicFightMod.identifier(animBase + "Idle.blockyanim");
        this.walkAnimLoc = EpicFightMod.identifier(animBase + "Walk.blockyanim");
        this.runAnimLoc = EpicFightMod.identifier(animBase + "Run.blockyanim");
        this.deathAnimLoc = EpicFightMod.identifier(animBase + "Death.blockyanim");
        this.attackAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Attack.blockyanim") : null;
        this.attack2AnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Attack2.blockyanim") : null;
        this.attack3AnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Attack3.blockyanim") : null;
        this.hurtAnimLoc = hasCombatAnims ? EpicFightMod.identifier(animBase + "Hurt.blockyanim") : null;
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

        // Select animation cleanly based on live entity movement speed (Hytale timeline is 60 FPS -> 3.0 frames per MC tick)
        // Note: MC walkAnimation.speed = clamp(blocksPerTick * 4.0, 0, 1)
        //   ~0.00 = Idle | ~0.35-0.60 = Normal Walk | ~0.72-1.00 = Chase/Run
        BlockyAnimation anim;
        float frameTime;
        if (!entity.isAlive() || entity.deathTime > 0) {
            anim = this.deathAnim;
            frameTime = (entity.deathTime + partialTick) * 3.0F;
        } else if (entity instanceof yesman.epicfight.world.entity.HytaleSkeletonZombieEntity z && z.getAttackTimer() > 0 && this.attackAnim != null) {
            int variant = z.getAttackVariant();
            anim = switch (variant) {
                case 1 -> (this.attack2Anim != null) ? this.attack2Anim : this.attackAnim;
                case 2 -> (this.attack3Anim != null) ? this.attack3Anim : this.attackAnim;
                default -> this.attackAnim;
            };
            float progress = 1.0F - Mth.clamp((z.getAttackTimer() - partialTick) / z.getAttackMaxTicks(), 0.0F, 1.0F);
            frameTime = progress * anim.duration;
        } else if (entity.hurtTime > 0 && this.hurtAnim != null) {
            anim = this.hurtAnim;
            float progress = 1.0F - Mth.clamp((entity.hurtTime - partialTick) / 10.0F, 0.0F, 1.0F);
            frameTime = progress * (anim.duration * 0.65F);
        } else {
            float speed = entity.walkAnimation.speed(partialTick);
            float walkPos = entity.walkAnimation.position(partialTick);
            if (speed > 0.68F || (entity.isAggressive() && speed > 0.56F)) {
                anim = this.runAnim;
                // Sync stride directly to traveled distance
                frameTime = walkPos * (this.runAnim.duration / 8.0F);
            } else if (speed > 0.04F) {
                anim = this.walkAnim;
                // Sync stride directly to traveled distance
                frameTime = walkPos * (this.walkAnim.duration / 10.0F);
            } else {
                anim = this.idleAnim;
                frameTime = (entity.tickCount + partialTick) * 3.0F;
            }
        }
        float t = anim.normalizeTime(frameTime);

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        // Clean render without vanilla red hurt/death flash overlay
        int overlay = OverlayTexture.NO_OVERLAY;

        poseStack.pushPose();
        // MC yaw 0 faces +Z south; Hytale +Z is front -> rotate -bodyYaw so mob walks face-forward!
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.scale(this.modelScale, this.modelScale, this.modelScale);

        for (BlockyModel.Node root : this.model.roots) {
            renderNode(root, anim, t, poseStack, buffers, packedLight, overlay);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffers, packedLight);
    }

    private void renderNode(BlockyModel.Node node, BlockyAnimation anim, float t,
                            PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay) {
        BlockyAnimation.NodeTrack track = anim.getTrack(node.name);
        boolean vis = anim.sampleVisible(track, t, node.visible);

        poseStack.pushPose();

        // 1) Node pivot position + animation delta
        anim.samplePosition(track, t, this.tmpPos);
        poseStack.translate(
                node.position.x + this.tmpPos.x,
                node.position.y + this.tmpPos.y,
                node.position.z + this.tmpPos.z
        );

        // 2) Node rest orientation * animation delta orientation
        anim.sampleOrientation(track, t, this.tmpQuat);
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
            RenderType rt = node.fullbright
                    ? RenderType.eyes(node.texture)
                    : RenderType.entityCutoutNoCull(node.texture);
            VertexConsumer vc = buffers.getBuffer(rt);

            PoseStack.Pose pose = poseStack.last();
            boolean flipNormal = (sx * sy * sz) < 0.0F;

            if (node.shapeType == BlockyModel.ShapeType.BOX) {
                emitBox(vc, pose, node, light, overlay, flipNormal);
            } else if (node.shapeType == BlockyModel.ShapeType.QUAD) {
                emitQuad(vc, pose, node, light, overlay, flipNormal);
            }
            poseStack.popPose();
        }

        // 5) Recurse to children (inheriting position + orientation + shapeOffset)
        for (BlockyModel.Node child : node.children) {
            renderNode(child, anim, t, poseStack, buffers, packedLight, overlay);
        }

        poseStack.popPose();
    }

    private static void emitBox(VertexConsumer vc, PoseStack.Pose pose,
                                BlockyModel.Node node, int light, int overlay, boolean flipNormal) {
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
            emitFace(vc, pose, f, tw, th, wX, wY, light, overlay,
                    -hx,  hy,  hz,   hx,  hy,  hz,   hx, -hy,  hz,  -hx, -hy,  hz,
                    0, 0, ns);
        }
        // BACK (-Z)
        BlockyModel.FaceUv b = node.faces.get("back");
        if (b != null) {
            emitFace(vc, pose, b, tw, th, wX, wY, light, overlay,
                     hx,  hy, -hz,  -hx,  hy, -hz,  -hx, -hy, -hz,   hx, -hy, -hz,
                    0, 0, -ns);
        }
        // RIGHT (-X in Hytale: character's right arm is at X=-15!)
        BlockyModel.FaceUv r = node.faces.get("right");
        if (r != null) {
            emitFace(vc, pose, r, tw, th, wZ, wY, light, overlay,
                    -hx,  hy, -hz,  -hx,  hy,  hz,  -hx, -hy,  hz,  -hx, -hy, -hz,
                    -ns, 0, 0);
        }
        // LEFT (+X in Hytale: character's left arm is at X=+15!)
        BlockyModel.FaceUv l = node.faces.get("left");
        if (l != null) {
            emitFace(vc, pose, l, tw, th, wZ, wY, light, overlay,
                     hx,  hy,  hz,   hx,  hy, -hz,   hx, -hy, -hz,   hx, -hy,  hz,
                    ns, 0, 0);
        }
        // TOP (+Y)
        BlockyModel.FaceUv t = node.faces.get("top");
        if (t != null) {
            emitFace(vc, pose, t, tw, th, wX, wZ, light, overlay,
                    -hx,  hy, -hz,   hx,  hy, -hz,   hx,  hy,  hz,  -hx,  hy,  hz,
                    0, ns, 0);
        }
        // BOTTOM (-Y)
        BlockyModel.FaceUv bt = node.faces.get("bottom");
        if (bt != null) {
            emitFace(vc, pose, bt, tw, th, wX, wZ, light, overlay,
                    -hx, -hy,  hz,   hx, -hy,  hz,   hx, -hy, -hz,  -hx, -hy, -hz,
                    0, -ns, 0);
        }
    }

    private static void emitQuad(VertexConsumer vc, PoseStack.Pose pose,
                                 BlockyModel.Node node, int light, int overlay, boolean flipNormal) {
        BlockyModel.FaceUv f = node.faces.get("front");
        if (f == null) return;
        float hx = node.shapeSize.x * 0.5F;
        float hy = node.shapeSize.y * 0.5F;
        float ns = flipNormal ? -1.0F : 1.0F;
        emitFace(vc, pose, f, node.texWidth, node.texHeight,
                Math.round(node.shapeSize.x), Math.round(node.shapeSize.y), light, overlay,
                -hx,  hy, 0.0F,   hx,  hy, 0.0F,   hx, -hy, 0.0F,  -hx, -hy, 0.0F,
                0, 0, ns);
    }

    private static void emitFace(VertexConsumer vc, PoseStack.Pose pose,
                                 BlockyModel.FaceUv uv, float tw, float th, int faceW, int faceH,
                                 int light, int overlay,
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
        vc.addVertex(pose, x0, y0, z0).setColor(255, 255, 255, 255).setUv(ru[0], rv[0]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(255, 255, 255, 255).setUv(ru[3], rv[3]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(255, 255, 255, 255).setUv(ru[2], rv[2]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(255, 255, 255, 255).setUv(ru[1], rv[1]).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
