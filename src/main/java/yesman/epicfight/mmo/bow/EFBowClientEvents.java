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
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public class EFBowClientEvents {
    private static boolean bowAimActive = false;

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

        if (shouldAim && !bowAimActive) {
            bowAimActive = true;
            EpicFightCameraAPI cam = EpicFightCameraAPI.getInstance();
            cam.setForceSkillZoom(true);
            cam.setCouplingState(true);
        } else if (!shouldAim && bowAimActive) {
            bowAimActive = false;
            EpicFightCameraAPI cam = EpicFightCameraAPI.getInstance();
            cam.setForceSkillZoom(false);
            cam.setCouplingState(false);
        }
    }
}
