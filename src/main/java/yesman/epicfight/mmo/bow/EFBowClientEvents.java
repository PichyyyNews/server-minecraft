/*
 * Ported from P1nero's Epic Fight Bow (https://github.com/P1neapplell0/Epic-Bow)
 * Licensed under GNU Lesser General Public License v2.1 (LGPL-2.1)
 * Original authors: P1nero, Merlin204, yzlgdxw
 */
package yesman.epicfight.mmo.bow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.client.camera.EpicFightCameraAPI;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPCastActiveSkill;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public class EFBowClientEvents {
    private static boolean bowAimActive = false;
    private static float lastSentYaw = Float.NaN;
    private static float lastSentPitch = Float.NaN;

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemPropertyFunction pull = (itemStack, clientLevel, livingEntity, seed) -> {
                if (livingEntity == null) {
                    return 0.0F;
                }
                LivingEntityPatch<?> livingEntityPatch = EpicFightCapabilities.getEntityPatch(livingEntity, LivingEntityPatch.class);
                if (livingEntityPatch != null && EFBowItemState.isFull(itemStack)) {
                    return 0.9F;
                }
                return livingEntity.getUseItem() != itemStack ? 0.0F : (float) (itemStack.getUseDuration(livingEntity) - livingEntity.getUseItemRemainingTicks()) / 20.0F;
            };
            ItemPropertyFunction pulling = (itemStack, clientLevel, livingEntity, seed) -> {
                if (livingEntity == null) {
                    return 0.0F;
                }
                LivingEntityPatch<?> livingEntityPatch = EpicFightCapabilities.getEntityPatch(livingEntity, LivingEntityPatch.class);
                if (livingEntityPatch != null && EFBowItemState.isFull(itemStack)) {
                    return 1.0F;
                }
                return livingEntity.isUsingItem() && livingEntity.getUseItem() == itemStack ? 1.0F : 0.0F;
            };
            ItemProperties.register(EpicFightItems.MORTIS_BOW.get(), EpicFightMod.identifier("pull"), pull);
            ItemProperties.register(EpicFightItems.MORTIS_BOW.get(), EpicFightMod.identifier("pulling"), pulling);
            ItemProperties.register(EpicFightItems.STARTER_BOW.get(), EpicFightMod.identifier("pull"), pull);
            ItemProperties.register(EpicFightItems.STARTER_BOW.get(), EpicFightMod.identifier("pulling"), pulling);
            ItemProperties.register(Items.BOW, EpicFightMod.identifier("pull"), pull);
            ItemProperties.register(Items.BOW, EpicFightMod.identifier("pulling"), pulling);
        });
    }

    /**
     * Keeps TPS aim camera locked the entire time Right-Click is held with a Bow,
     * so rapid left-click combo shots NEVER kick the player out of aim mode.
     */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean shouldAim = mc.player != null
                && mc.player.isAlive()
                && mc.screen == null
                && mc.player.getMainHandItem().getItem() instanceof BowItem
                && GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;

        EpicFightCameraAPI cam = EpicFightCameraAPI.getInstance();
        if (shouldAim) {
            boolean justStarted = !bowAimActive;
            if (justStarted) {
                bowAimActive = true;
                cam.setForceSkillZoom(true);
                cam.setCouplingState(true);
            }
            // Continuously sync exact TPS aim (yaw, pitch) to server when started or moved > 0.25°
            float yaw = cam.getForwardYRot();
            float pitch = cam.getForwardXRot();
            EFBowAnimations.setBowAim(mc.player.getUUID(), true, yaw, pitch);
            if (justStarted || Float.isNaN(lastSentYaw)
                    || Math.abs(yaw - lastSentYaw) > 0.25F
                    || Math.abs(pitch - lastSentPitch) > 0.25F) {
                lastSentYaw = yaw;
                lastSentPitch = pitch;
                EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(-1, CPCastActiveSkill.ACTION_BOW_AIM_START, yaw, pitch));
            }
        } else if (bowAimActive) {
            bowAimActive = false;
            lastSentYaw = Float.NaN;
            lastSentPitch = Float.NaN;
            cam.setForceSkillZoom(false);
            cam.setCouplingState(false);
            if (mc.player != null) {
                EFBowAnimations.setBowAim(mc.player.getUUID(), false, 0.0F, 0.0F);
            }
            EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(-1, CPCastActiveSkill.ACTION_BOW_AIM_STOP, 0.0F, 0.0F));
        }
    }
}
