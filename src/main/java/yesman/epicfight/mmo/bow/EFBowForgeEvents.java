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
        if (!(event.getEntity() instanceof AbstractArrow arrow)) return;
        if (arrow.getOwner() instanceof Player) {
            // Remove vanilla white crit-star trail from all player-shot arrows (manual aim & combo)
            arrow.setCritArrow(false);
        }
        // Vanilla RMB draw-and-release during Ambush state -> replace with Awakened Archer model arrow!
        if (!event.getLevel().isClientSide()
                && event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl
                && arrow.getOwner() instanceof net.minecraft.server.level.ServerPlayer sp
                && yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.isAmbushActive(sp)) {
            net.minecraft.world.phys.Vec3 vel = arrow.getDeltaMovement();
            if (vel.lengthSqr() > 0.01D) {
                float power = (float) Math.min(1.0D, Math.max(0.45D, vel.length() / 2.8D));
                yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.fireAmbushArrow(
                        sp, sl, sp.position().add(0.0D, 1.35D, 0.0D), vel.normalize(), power);
                event.setCanceled(true);
            }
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
