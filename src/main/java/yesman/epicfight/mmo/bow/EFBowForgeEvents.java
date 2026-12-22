/*
 * Ported from P1nero's Epic Fight Bow (https://github.com/P1neapplell0/Epic-Bow)
 * Licensed under GNU Lesser General Public License v2.1 (LGPL-2.1)
 * Original authors: P1nero, Merlin204, yzlgdxw
 */
package yesman.epicfight.mmo.bow;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@EventBusSubscriber(modid = EpicFightMod.MODID)
public class EFBowForgeEvents {

    @SubscribeEvent
    public static void startUsing(LivingEntityUseItemEvent.Start event) {
        if (event.getItem().getItem() instanceof net.minecraft.world.item.BowItem) {
            return;
        }
        LivingEntityPatch<?> livingEntityPatch = EpicFightCapabilities.getEntityPatch(event.getEntity(), LivingEntityPatch.class);
        if (livingEntityPatch != null && livingEntityPatch.isLogicalClient() && livingEntityPatch.getEntityState().inaction()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onArrowJoin(EntityJoinLevelEvent event) {
        // Remove vanilla white crit-star trail from all player-shot arrows (manual aim & combo)
        if (event.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof Player) {
            arrow.setCritArrow(false);
        }
    }

    @SubscribeEvent
    public static void onArrowImpact(ProjectileImpactEvent event) {
        HitResult rayTraceResult = event.getRayTraceResult();
        if (rayTraceResult instanceof EntityHitResult result) {
            Projectile projectile = event.getProjectile();
            if (result.getEntity() instanceof LivingEntity livingEntity && projectile instanceof AbstractArrow) {
                livingEntity.invulnerableTime = 0;
            }
        }
    }
}
