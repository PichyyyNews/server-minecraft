package yesman.epicfight.network;

import com.google.common.collect.Maps;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.client.*;
import yesman.epicfight.network.common.BiDirectionalAnimationVariable;
import yesman.epicfight.network.common.BiDirectionalSyncAnimationPositionPacket;
import yesman.epicfight.network.common.BiDirectionalSyncEmoteSlots;
import yesman.epicfight.network.server.*;

import java.util.Map;
import java.util.NoSuchElementException;

public interface ManagedCustomPacketPayload extends CustomPacketPayload {
	Map<Class<? extends CustomPacketPayload>, CustomPacketPayload.Type<?>> PAYLOAD_TYPES = Maps.newHashMap();
	
	// Client bound payloads
	CustomPacketPayload.Type<SPAbsorption> CLIENT_BOUND_ABSORPTION = registerPayloadType(SPAbsorption.class, EpicFightMod.MODID, "client_bound_absorption");
	CustomPacketPayload.Type<SPAddLearnedSkill> CLIENT_BOUND_ADD_LEARNED_SKILL = registerPayloadType(SPAddLearnedSkill.class, EpicFightMod.MODID, "client_bound_add_learned_skill");
	CustomPacketPayload.Type<SPHandleSkillData> CLIENT_BOUND_HANDLE_SKILL_DATA = registerPayloadType(SPHandleSkillData.class, EpicFightMod.MODID, "client_bound_register_or_remove_skill_data");
	CustomPacketPayload.Type<SPAnimatorControl> CLIENT_BOUND_ANIMATOR_CONTROL = registerPayloadType(SPAnimatorControl.class, EpicFightMod.MODID, "client_bound_animator_control");
	CustomPacketPayload.Type<SPChangeGamerule> CLIENT_BOUND_CHANGE_GAMERULE = registerPayloadType(SPChangeGamerule.class, EpicFightMod.MODID, "client_bound_change_gamerule");
	CustomPacketPayload.Type<SPChangeLivingMotion> CLIENT_BOUND_CHANGE_LIVING_MOTION = registerPayloadType(SPChangeLivingMotion.class, EpicFightMod.MODID, "client_bound_change_living_motion");
	CustomPacketPayload.Type<SPChangePlayerMode> CLIENT_BOUND_CHANGE_PLAYER_MODE = registerPayloadType(SPChangePlayerMode.class, EpicFightMod.MODID, "client_bound_change_player_mode");
	CustomPacketPayload.Type<SPChangeSkill> CLIENT_BOUND_CHANGE_SKILL = registerPayloadType(SPChangeSkill.class, EpicFightMod.MODID, "client_bound_change_skill");
	CustomPacketPayload.Type<SPClearSkills> CLIENT_BOUND_CLEAR_SKILLS = registerPayloadType(SPClearSkills.class, EpicFightMod.MODID, "client_bound_clear_skills");
	CustomPacketPayload.Type<SPDatapackSync> CLIENT_BOUND_DATAPACK_SYNC = registerPayloadType(SPDatapackSync.class, EpicFightMod.MODID, "client_bound_sycn_datapack");
	CustomPacketPayload.Type<SPEntityPairingPacket> CLIENT_BOUND_ENTITY_PAIRING = registerPayloadType(SPEntityPairingPacket.class, EpicFightMod.MODID, "client_bound_entity_pairing");
	CustomPacketPayload.Type<SPCreateTerrainFracture> CLIENT_BOUND_CREATE_FRACTURE = registerPayloadType(SPCreateTerrainFracture.class, EpicFightMod.MODID, "client_bound_create_terrain_fracture");
	CustomPacketPayload.Type<SPMobEffectControl> CLIENT_BOUND_MOB_EFFECT = registerPayloadType(SPMobEffectControl.class, EpicFightMod.MODID, "client_bound_share_mob_effect_to_tracking_players");
	CustomPacketPayload.Type<SPModifyExpandedEntityData> CLIENT_BOUND_MODIFY_EXPANDED_ENTITY_DATA = registerPayloadType(SPModifyExpandedEntityData.class, EpicFightMod.MODID, "client_bound_modify_expanded_entity_data");
	CustomPacketPayload.Type<SPModifyPlayerData.DisablePlayerYRot> CLIENT_BOUND_DISABLE_Y_ROT = registerPayloadType(SPModifyPlayerData.DisablePlayerYRot.class, EpicFightMod.MODID, "client_bound_disable_player_y_rot");
	CustomPacketPayload.Type<SPModifyPlayerData.SetGrapplingTarget> CLIENT_BOUND_SET_GRAPPLING_TARGET = registerPayloadType(SPModifyPlayerData.SetGrapplingTarget.class, EpicFightMod.MODID, "client_bound_set_grappling_target");
	CustomPacketPayload.Type<SPModifyPlayerData.SetLastAttackResult> CLIENT_BOUND_SET_LAST_ATTACK_RESULT = registerPayloadType(SPModifyPlayerData.SetLastAttackResult.class, EpicFightMod.MODID, "client_bound_set_lasst_attack_result");
	CustomPacketPayload.Type<SPModifyPlayerData.SetPlayerMode> CLIENT_BOUND_SET_PLAYER_MODE = registerPayloadType(SPModifyPlayerData.SetPlayerMode.class, EpicFightMod.MODID, "client_bound_set_player_mode");
	CustomPacketPayload.Type<SPModifyPlayerData.SetPlayerYRot> CLIENT_BOUND_SET_PLAYER_Y_ROT = registerPayloadType(SPModifyPlayerData.SetPlayerYRot.class, EpicFightMod.MODID, "client_bound_set_player_y_rot");
	CustomPacketPayload.Type<SPPlayUISound> CLIENT_BOUND_PLAY_UI_SOUND = registerPayloadType(SPPlayUISound.class, EpicFightMod.MODID, "client_bound_play_ui_sound");
	CustomPacketPayload.Type<SPRemoveSkillAndLearn> CLIENT_BOUND_REMOVE_SKILL = registerPayloadType(SPRemoveSkillAndLearn.class, EpicFightMod.MODID, "client_bound_remove_skill");
	CustomPacketPayload.Type<SPSetAttackTarget> CLIENT_BOUND_SET_ATTACK_TARGET = registerPayloadType(SPSetAttackTarget.class, EpicFightMod.MODID, "client_bound_set_target");
	CustomPacketPayload.Type<SPSetRemotePlayerSkill> CLIENT_BOUND_SET_REMOTE_PLAYER_SKILL = registerPayloadType(SPSetRemotePlayerSkill.class, EpicFightMod.MODID, "client_bound_set_remote_player_skill");
	CustomPacketPayload.Type<SPSetSkillContainerValue> CLIENT_BOUND_SET_SKILL_CONTAINER_VALUE = registerPayloadType(SPSetSkillContainerValue.class, EpicFightMod.MODID, "client_bound_set_skill_container_values");
	CustomPacketPayload.Type<SPSkillFeedback> CLIENT_BOUND_SKILL_FEEDBACK = registerPayloadType(SPSkillFeedback.class, EpicFightMod.MODID, "client_bound_skill_feedback");
	CustomPacketPayload.Type<SPUpdatePlayerInput> CLIENT_BOUND_UPDATE_PLAYER_INPUT = registerPayloadType(SPUpdatePlayerInput.class, EpicFightMod.MODID, "client_bound_update_player_input");
	CustomPacketPayload.Type<SPInitSkills> CLIENT_BOUND_INIT_SKILLS = registerPayloadType(SPInitSkills.class, EpicFightMod.MODID, "client_bound_init_skills");
	
	// Server bound payloads
	CustomPacketPayload.Type<CPAnimatorControl> SERVER_BOUND_ANIMATOR_CONTROL = registerPayloadType(CPAnimatorControl.class, EpicFightMod.MODID, "server_bound_animator_control");
	CustomPacketPayload.Type<CPChangePlayerMode> SERVER_BOUND_CHANGE_PLAYER_MODE = registerPayloadType(CPChangePlayerMode.class, EpicFightMod.MODID, "server_bound_change_player_mode");
	CustomPacketPayload.Type<CPAllocateSkillNode> SERVER_BOUND_ALLOCATE_SKILL_NODE = registerPayloadType(CPAllocateSkillNode.class, EpicFightMod.MODID, "server_bound_allocate_skill_node");
	CustomPacketPayload.Type<CPAllocateSkillNodes> SERVER_BOUND_ALLOCATE_SKILL_NODES = registerPayloadType(CPAllocateSkillNodes.class, EpicFightMod.MODID, "server_bound_allocate_skill_nodes");
	CustomPacketPayload.Type<CPResetSkillTree> SERVER_BOUND_RESET_SKILL_TREE = registerPayloadType(CPResetSkillTree.class, EpicFightMod.MODID, "server_bound_reset_skill_tree");
	CustomPacketPayload.Type<CPResetActiveSkills> SERVER_BOUND_RESET_ACTIVE_SKILLS = registerPayloadType(CPResetActiveSkills.class, EpicFightMod.MODID, "server_bound_reset_active_skills");
	CustomPacketPayload.Type<CPOpenMmoInventory> SERVER_BOUND_OPEN_MMO_INVENTORY = registerPayloadType(CPOpenMmoInventory.class, EpicFightMod.MODID, "server_bound_open_mmo_inventory");
	CustomPacketPayload.Type<CPUseQuickSlot> SERVER_BOUND_USE_QUICK_SLOT = registerPayloadType(CPUseQuickSlot.class, EpicFightMod.MODID, "server_bound_use_quick_slot");
	CustomPacketPayload.Type<CPPickupNearestItem> SERVER_BOUND_PICKUP_NEAREST_ITEM = registerPayloadType(CPPickupNearestItem.class, EpicFightMod.MODID, "server_bound_pickup_nearest_item");
	CustomPacketPayload.Type<CPInteractBlock> SERVER_BOUND_INTERACT_BLOCK = registerPayloadType(CPInteractBlock.class, EpicFightMod.MODID, "server_bound_interact_block");
	CustomPacketPayload.Type<CPDropCarriedItem> SERVER_BOUND_DROP_CARRIED_ITEM = registerPayloadType(CPDropCarriedItem.class, EpicFightMod.MODID, "server_bound_drop_carried_item");
	CustomPacketPayload.Type<CPUnlockActiveSkill> SERVER_BOUND_UNLOCK_ACTIVE_SKILL = registerPayloadType(CPUnlockActiveSkill.class, EpicFightMod.MODID, "server_bound_unlock_active_skill");
	CustomPacketPayload.Type<CPEquipActiveSkill> SERVER_BOUND_EQUIP_ACTIVE_SKILL = registerPayloadType(CPEquipActiveSkill.class, EpicFightMod.MODID, "server_bound_equip_active_skill");
	CustomPacketPayload.Type<CPCastActiveSkill> SERVER_BOUND_CAST_ACTIVE_SKILL = registerPayloadType(CPCastActiveSkill.class, EpicFightMod.MODID, "server_bound_cast_active_skill");
	CustomPacketPayload.Type<SPActiveSkillSync> CLIENT_BOUND_ACTIVE_SKILL_SYNC = registerPayloadType(SPActiveSkillSync.class, EpicFightMod.MODID, "client_bound_active_skill_sync");
	CustomPacketPayload.Type<SPPlayBbModelVfx> CLIENT_BOUND_PLAY_BBMODEL_VFX = registerPayloadType(SPPlayBbModelVfx.class, EpicFightMod.MODID, "client_bound_play_bbmodel_vfx");
	CustomPacketPayload.Type<SPStopBbModelVfx> CLIENT_BOUND_STOP_BBMODEL_VFX = registerPayloadType(SPStopBbModelVfx.class, EpicFightMod.MODID, "client_bound_stop_bbmodel_vfx");
	CustomPacketPayload.Type<SPUpdateBbModelVfx> CLIENT_BOUND_UPDATE_BBMODEL_VFX = registerPayloadType(SPUpdateBbModelVfx.class, EpicFightMod.MODID, "client_bound_update_bbmodel_vfx");
	CustomPacketPayload.Type<SPCameraShake> CLIENT_BOUND_CAMERA_SHAKE = registerPayloadType(SPCameraShake.class, EpicFightMod.MODID, "client_bound_camera_shake");
	CustomPacketPayload.Type<SPSkillTreeSync> CLIENT_BOUND_SKILL_TREE_SYNC = registerPayloadType(SPSkillTreeSync.class, EpicFightMod.MODID, "client_bound_skill_tree_sync");
	CustomPacketPayload.Type<CPSetSkinTone> SERVER_BOUND_SET_SKIN_TONE = registerPayloadType(CPSetSkinTone.class, EpicFightMod.MODID, "server_bound_set_skin_tone");
	CustomPacketPayload.Type<CPToggleHideHelmet> SERVER_BOUND_TOGGLE_HIDE_HELMET = registerPayloadType(CPToggleHideHelmet.class, EpicFightMod.MODID, "server_bound_toggle_hide_helmet");
	CustomPacketPayload.Type<SPSkinToneSync> CLIENT_BOUND_SKIN_TONE_SYNC = registerPayloadType(SPSkinToneSync.class, EpicFightMod.MODID, "client_bound_skin_tone_sync");
	CustomPacketPayload.Type<SPDamageIndicator> CLIENT_BOUND_DAMAGE_INDICATOR = registerPayloadType(SPDamageIndicator.class, EpicFightMod.MODID, "client_bound_damage_indicator");
	CustomPacketPayload.Type<SPOpenMmoSpawner> CLIENT_BOUND_OPEN_MMO_SPAWNER = registerPayloadType(SPOpenMmoSpawner.class, EpicFightMod.MODID, "client_bound_open_mmo_spawner");
	CustomPacketPayload.Type<CPMmoSpawnerAction> SERVER_BOUND_MMO_SPAWNER_ACTION = registerPayloadType(CPMmoSpawnerAction.class, EpicFightMod.MODID, "server_bound_mmo_spawner_action");
	CustomPacketPayload.Type<SPZoneSync> CLIENT_BOUND_ZONE_SYNC = registerPayloadType(SPZoneSync.class, EpicFightMod.MODID, "client_bound_zone_sync");
	CustomPacketPayload.Type<CPMmoZoneAction> SERVER_BOUND_MMO_ZONE_ACTION = registerPayloadType(CPMmoZoneAction.class, EpicFightMod.MODID, "server_bound_mmo_zone_action");
	CustomPacketPayload.Type<CPChangeSkill> SERVER_BOUND_CHANGE_SKILL = registerPayloadType(CPChangeSkill.class, EpicFightMod.MODID, "server_bound_change_skill");
	CustomPacketPayload.Type<CPSkillRequest> SERVER_BOUND_EXECUTE_SKILL = registerPayloadType(CPSkillRequest.class, EpicFightMod.MODID, "server_bound_skill_request");
	CustomPacketPayload.Type<CPModifyEntityModelYRot> SERVER_BOUND_MODIFY_ENTITY_PATCH_Y_ROT = registerPayloadType(CPModifyEntityModelYRot.class, EpicFightMod.MODID, "server_bound_modify_entitypatch_y_rot");
	CustomPacketPayload.Type<CPHandleSkillData> SERVER_BOUND_MODIFY_SKILL_DATA = registerPayloadType(CPHandleSkillData.class, EpicFightMod.MODID, "server_bound_modify_skill_data");
	CustomPacketPayload.Type<CPPairingAnimationRegistry> SERVER_BOUND_PAIRING_ANIMATION_REGISTRY = registerPayloadType(CPPairingAnimationRegistry.class, EpicFightMod.MODID, "server_bound_pairing_animation_registry");
	CustomPacketPayload.Type<CPSetPlayerTarget> SERVER_BOUND_SET_PLAYER_TARGET = registerPayloadType(CPSetPlayerTarget.class, EpicFightMod.MODID, "server_bound_set_player_target");
	CustomPacketPayload.Type<CPSetStamina> SERVER_BOUND_SET_STAMINA = registerPayloadType(CPSetStamina.class, EpicFightMod.MODID, "server_bound_set_stamina");
	CustomPacketPayload.Type<CPUpdatePlayerInput> SERVER_BOUND_UPDATE_PLAYER_INPUT = registerPayloadType(CPUpdatePlayerInput.class, EpicFightMod.MODID, "server_bound_update_player_input");
	
	// Bi-directional payloads
	CustomPacketPayload.Type<BiDirectionalAnimationVariable> BI_DIRECTIONAL_MODIFY_ANIMATION_VARIABLE = registerPayloadType(BiDirectionalAnimationVariable.class, EpicFightMod.MODID, "bi_directional_modify_animation_variable");
	CustomPacketPayload.Type<BiDirectionalSyncAnimationPositionPacket> BI_DIRECTIONAL_SYNC_ANIMATION_POSITION = registerPayloadType(BiDirectionalSyncAnimationPositionPacket.class, EpicFightMod.MODID, "bi_directional_update_player_input");
    CustomPacketPayload.Type<BiDirectionalSyncEmoteSlots> BI_DIRECTIONAL_SYNC_EMOTE_SLOTS = registerPayloadType(BiDirectionalSyncEmoteSlots.class, EpicFightMod.MODID, "bi_directional_emote_slots");

	static <T extends ManagedCustomPacketPayload> CustomPacketPayload.Type<T> registerPayloadType(Class<T> type, String modid, String payloadId) {
		CustomPacketPayload.Type<T> packet = new CustomPacketPayload.Type<T> (ResourceLocation.fromNamespaceAndPath(modid, payloadId));
		PAYLOAD_TYPES.put(type, packet);
		
		return packet;
	}
	
	@Override
	default CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		if (!PAYLOAD_TYPES.containsKey(this.getClass())) {
			throw new NoSuchElementException("Unregistered packet: " + this.getClass());
		}
		
		return PAYLOAD_TYPES.get(this.getClass());
	}
}
