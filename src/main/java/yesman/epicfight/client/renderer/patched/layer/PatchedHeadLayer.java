package yesman.epicfight.client.renderer.patched.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.client.renderer.hair.GltfHairModel;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.character.CharacterRace;
import yesman.epicfight.world.character.FacialHairStyle;
import yesman.epicfight.world.character.HairColor;
import yesman.epicfight.world.character.HairStyle;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.character.SkinTone;

public class PatchedHeadLayer<E extends LivingEntity, T extends LivingEntityPatch<E>, M extends EntityModel<E> & HeadedModel> extends PatchedLayer<E, T, M, CustomHeadLayer<E, M>> {
	@Override
	protected void renderLayer(T entitypatch, E entityliving, CustomHeadLayer<E, M> vanillaLayer, PoseStack postStack, MultiBufferSource buffer, int packedLightIn, OpenMatrix4f[] poses, float bob, float yRot, float xRot, float partialTicks) {
		ItemStack itemstack = entityliving.getItemBySlot(EquipmentSlot.HEAD);
		boolean hideHelmet = (entityliving instanceof AbstractClientPlayer p)
				&& PlayerCharacterData.isClientHideHelmet(p.getUUID());
		
		if (!hideHelmet && !itemstack.isEmpty()) {
			ModelPart model = vanillaLayer.getParentModel().getHead();
			E entity = entitypatch.getOriginal();
			OpenMatrix4f modelMatrix = new OpenMatrix4f();
			modelMatrix.scale(new Vec3f(-1.0F, -1.0F, 1.0F)).mulFront(poses[9]).translate(0, 0.02F, 0);
			model.x = 0;
			model.y = 0;
			model.z = 0;
			model.xRot = 0;
			model.yRot = 0;
			model.zRot = 0;
			postStack.pushPose();
			
			MathUtils.mulStack(postStack, modelMatrix);
			
			if (entitypatch.getOriginal().isBaby()) {
				postStack.translate(0.0F, -1.2F, 0.0F);
				postStack.scale(1.6F, 1.6F, 1.6F);
			}
			
			vanillaLayer.render(postStack, buffer, packedLightIn, entity, entity.walkAnimation.position(), entity.walkAnimation.speed(), packedLightIn, entity.tickCount, yRot, xRot);
			postStack.popPose();
		}

		if (entityliving instanceof AbstractClientPlayer player && !player.isInvisible()) {
			SkinTone skinTone = PlayerCharacterData.getClientSkinTone(player.getUUID());
			CharacterRace race = CharacterRace.fromSkinTone(skinTone);
			HairStyle hair = PlayerCharacterData.getClientHairStyle(player.getUUID());
			FacialHairStyle facialHair = PlayerCharacterData.getClientFacialHairStyle(player.getUUID());
			if (hair.getModelLocation() != null || facialHair.getModelLocation() != null
					|| race.getEarsModel() != null || race.getHornsModel() != null) {
				HairColor hairColor = PlayerCharacterData.getClientHairColor(player.getUUID());
				Joint headJoint = entitypatch.getArmature().searchJointByName("Head");
				int headIdx = headJoint != null ? headJoint.getId() : 9;
				if (headIdx >= 0 && headIdx < poses.length) {
					postStack.pushPose();
					MathUtils.mulStack(postStack, poses[headIdx]);
					postStack.translate(0.0F, 0.24F, 0.0F);
					postStack.mulPose(Axis.YP.rotationDegrees(180.0F));
					// Locked racial features (ears tinted to SkinTone, horns use original dark obsidian texture)
					if (race.getEarsModel() != null) {
						GltfHairModel.getOrLoad(race.getEarsModel()).renderWithSkinTone(postStack, buffer, packedLightIn, skinTone);
					}
					if (race.getHornsModel() != null) {
						GltfHairModel.getOrLoad(race.getHornsModel()).render(postStack, buffer, packedLightIn);
					}
					if ((itemstack.isEmpty() || hideHelmet) && hair.getModelLocation() != null) {
						GltfHairModel.getOrLoad(hair.getModelLocation()).render(postStack, buffer, packedLightIn, hairColor);
					}
					if (facialHair.getModelLocation() != null) {
						GltfHairModel.getOrLoad(facialHair.getModelLocation()).render(postStack, buffer, packedLightIn, hairColor);
					}
					postStack.popPose();
				}
			}
		}
	}
}