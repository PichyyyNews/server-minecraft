/*
 * Ported from P1nero's Epic Fight Bow (https://github.com/P1neapplell0/Epic-Bow)
 * Licensed under GNU Lesser General Public License v2.1 (LGPL-2.1)
 * Original authors: P1nero, Merlin204, yzlgdxw
 */
package yesman.epicfight.mmo.bow;

import net.minecraft.world.item.Item;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.event.types.registry.WeaponCapabilityPresetRegistryEvent;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.RangedWeaponCapability;

import java.util.function.Function;

public class EFBowWeaponPresets {
    public static final Function<Item, CapabilityItem.Builder<?>> EPIC_BOW =
            (item) -> RangedWeaponCapability.builder()
                    .zoomInType(CapabilityItem.ZoomInType.USE_TICK)
                    .addAnimationsModifier(LivingMotions.AIM, Animations.BIPED_BOW_AIM)
                    .addAnimationsModifier(LivingMotions.SHOT, Animations.BIPED_BOW_SHOT)
                    .constructor(BowCapability::new);

    public static final Function<Item, CapabilityItem.Builder<?>> MORTIS =
            (item) -> RangedWeaponCapability.builder()
                    .zoomInType(CapabilityItem.ZoomInType.USE_TICK)
                    .addAnimationsModifier(LivingMotions.RUN, EFBowAnimations.BOW_RUN)
                    .addAnimationsModifier(LivingMotions.CHASE, EFBowAnimations.BOW_RUN)
                    .addAnimationsModifier(LivingMotions.AIM, Animations.BIPED_BOW_AIM)
                    .addAnimationsModifier(LivingMotions.SHOT, Animations.BIPED_BOW_SHOT)
                    .constructor(MortisBowCapability::new);

    public static void register(WeaponCapabilityPresetRegistryEvent event) {
        event.getTypeEntry().put(EpicFightMod.identifier("epic_bow"), EPIC_BOW);
        event.getTypeEntry().put(EpicFightMod.identifier("mortis"), MORTIS);
    }
}
