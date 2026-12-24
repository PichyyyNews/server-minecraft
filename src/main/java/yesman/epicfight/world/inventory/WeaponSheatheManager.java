package yesman.epicfight.world.inventory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.client.animation.ClientAnimator;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.client.world.capabilites.entitypatch.player.AbstractClientPlayerPatch;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.model.armature.types.ToolHolderArmature;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

/**
 * Manages weapon & shield sheathing (Z key + 6s out-of-combat auto-sheathe + auto-unsheathe on attack/block).
 * Visually moves BOTH Main Hand and Off-Hand items to the player's back ({@code backToolJoint})
 * and temporarily swaps base living animations to bare hands WITHOUT overwriting default animations.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class WeaponSheatheManager {
    private static final long AUTO_SHEATHE_DELAY_MS = 6000L;
    private static final ResourceLocation SHEATHE_SPEED_RESTORE_ID = EpicFightMod.identifier("sheathe_speed_restore");

    private static boolean sheathed = false;
    private static long lastCombatMs = System.currentTimeMillis();
    private static boolean lastAppliedSheathed = false;
    private static Item lastMainHandItem = Items.AIR;
    private static Item lastOffHandItem = Items.AIR;

    private WeaponSheatheManager() {}

    public static boolean isClientSheathed() {
        return sheathed;
    }

    public static boolean hasEquippedWeaponOrShield(LocalPlayer player) {
        return player != null && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty());
    }

    public static void markCombatActivity() {
        lastCombatMs = System.currentTimeMillis();
    }

    public static void toggleSheathe() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!hasEquippedWeaponOrShield(player)) {
            return;
        }
        if (sheathed) {
            unsheathe(true);
        } else {
            sheathe(true);
        }
    }

    public static void sheathe(boolean playSound) {
        if (sheathed) return;
        sheathed = true;
        if (playSound) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.78F, 0.45F)
            );
        }
        applyVisualState(Minecraft.getInstance().player);
    }

    public static void unsheathe(boolean playSound) {
        lastCombatMs = System.currentTimeMillis();
        if (!sheathed) return;
        sheathed = false;
        if (playSound) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 1.25F, 0.48F)
            );
        }
        applyVisualState(Minecraft.getInstance().player);
    }

    private static void clearSavedAnimations() {
    }

    private static void applyVisualState(LocalPlayer player) {
        if (player == null) return;
        AbstractClientPlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(player, AbstractClientPlayerPatch.class);
        if (patch == null) return;

        if (patch.getArmature() instanceof ToolHolderArmature toolArmature) {
            patch.setParentJointOfHand(
                    InteractionHand.MAIN_HAND,
                    (sheathed && !player.getMainHandItem().isEmpty()) ? toolArmature.backToolJoint() : toolArmature.rightToolJoint()
            );
            patch.setParentJointOfHand(
                    InteractionHand.OFF_HAND,
                    (sheathed && !player.getOffhandItem().isEmpty()) ? toolArmature.backToolJoint() : toolArmature.leftToolJoint()
            );
        }

        if (sheathed != lastAppliedSheathed) {
            lastAppliedSheathed = sheathed;
            ClientAnimator animator = patch.getClientAnimator();
            animator.resetLivingAnimations();
            if (sheathed) {
                // Turn off any lingering upper-body weapon hold pose (Greatsword/Spear/Bow) so arms swing freely
                animator.iterAllLayers(layer -> {
                    if (layer != animator.baseLayer) {
                        layer.off(patch);
                    }
                });
            } else {
                CapabilityItem mainCap = patch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
                CapabilityItem offCap = patch.getHoldingItemCapability(InteractionHand.OFF_HAND);
                mainCap.getLivingMotionModifier(patch, InteractionHand.MAIN_HAND).forEach(animator::addLivingAnimation);
                offCap.getLivingMotionModifier(patch, InteractionHand.OFF_HAND).forEach(animator::addLivingAnimation);
            }
            updateSheathedSpeedModifier(player, sheathed);
            // Immediately blend into the updated base motion (e.g., bare-handed RUN/WALK/IDLE)
            var nextBase = animator.getLivingMotion(patch.currentLivingMotion);
            if (nextBase != null) {
                animator.playAnimation(nextBase, 0.15F);
            }
        }
    }

    private static void updateSheathedSpeedModifier(LocalPlayer player, boolean isSheathed) {
        var speedAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttr == null) return;
        speedAttr.removeModifier(SHEATHE_SPEED_RESTORE_ID);
        if (!isSheathed) return;
        // Offset any negative movement speed penalty from heavy main-hand weapons (e.g. Greatsword -0.02)
        double[] penalty = { 0.0D };
        player.getMainHandItem().forEachModifier(EquipmentSlotGroup.MAINHAND, (attr, mod) -> {
            if (attr.equals(Attributes.MOVEMENT_SPEED)
                    && mod.operation() == AttributeModifier.Operation.ADD_VALUE
                    && mod.amount() < 0.0D) {
                penalty[0] += -mod.amount();
            }
        });
        if (penalty[0] > 0.0D) {
            speedAttr.addTransientModifier(new AttributeModifier(
                    SHEATHE_SPEED_RESTORE_ID,
                    penalty[0],
                    AttributeModifier.Operation.ADD_VALUE
            ));
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        Item currentMain = player.getMainHandItem().getItem();
        Item currentOff = player.getOffhandItem().getItem();
        if (currentMain != lastMainHandItem || currentOff != lastOffHandItem) {
            lastMainHandItem = currentMain;
            lastOffHandItem = currentOff;
            sheathed = false;
            lastAppliedSheathed = false;
            clearSavedAnimations();
            lastCombatMs = System.currentTimeMillis();

            AbstractClientPlayerPatch<?> patch = EpicFightCapabilities.getEntityPatch(player, AbstractClientPlayerPatch.class);
            if (patch != null) {
                if (patch.getArmature() instanceof ToolHolderArmature toolArmature) {
                    patch.setParentJointOfHand(InteractionHand.MAIN_HAND, toolArmature.rightToolJoint());
                    patch.setParentJointOfHand(InteractionHand.OFF_HAND, toolArmature.leftToolJoint());
                }
                updateSheathedSpeedModifier(player, false);
                if (currentMain == Items.AIR && currentOff == Items.AIR) {
                    // Explicitly revert to bare-handed pose when both hands are empty
                    patch.getClientAnimator().resetLivingAnimations();
                }
            }
        }

        if (currentMain == Items.AIR && currentOff == Items.AIR) {
            return;
        }

        long now = System.currentTimeMillis();
        if (QuickSlotUseManager.isClientEntityConsuming(player)) {
            // Keep weapon & shield neatly on back during Quick Slot eat/drink without triggering auto-unsheathe
            lastCombatMs = now;
        } else if (player.swinging || player.hurtTime > 0 || player.isUsingItem()) {
            lastCombatMs = now;
            if (sheathed && (player.swinging || player.isUsingItem())) {
                unsheathe(true);
            }
        } else if (!player.isCreative() && !player.isSpectator()
                && mc.screen == null && !sheathed
                && (now - lastCombatMs >= AUTO_SHEATHE_DELAY_MS)) {
            sheathe(true);
        }

        applyVisualState(player);
    }

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) return;

        if (EpicFightKeyMappings.TOGGLE_SHEATHE.matches(event.getKey(), event.getScanCode())) {
            toggleSheathe();
        }
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) return;

        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT || event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            markCombatActivity();
            if (sheathed && hasEquippedWeaponOrShield(mc.player)) {
                unsheathe(true);
            }
        }
    }
}
