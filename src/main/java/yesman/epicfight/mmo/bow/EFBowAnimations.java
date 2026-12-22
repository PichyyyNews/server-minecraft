/*
 * Ported from P1nero's Epic Fight Bow (https://github.com/P1neapplell0/Epic-Bow)
 * Licensed under GNU Lesser General Public License v2.1 (LGPL-2.1)
 * Original authors: P1nero, Merlin204, yzlgdxw
 */
package yesman.epicfight.mmo.bow;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.property.AnimationEvent;
import yesman.epicfight.api.animation.property.AnimationProperty;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.MovementAnimation;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.registry.entries.EpicFightMobEffects;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EFBowAnimations {
    /** Server-side exact TPS aim state for players holding Right-Click with a Bow: {aimYaw, aimPitch}. */
    private static final Map<UUID, float[]> BOW_AIM_STATE = new ConcurrentHashMap<>();

    public static void setBowAim(UUID uuid, boolean aiming, float yaw, float pitch) {
        if (aiming) {
            BOW_AIM_STATE.put(uuid, new float[]{yaw, pitch});
        } else {
            BOW_AIM_STATE.remove(uuid);
        }
    }

    public static boolean isBowAiming(UUID uuid) {
        return BOW_AIM_STATE.containsKey(uuid);
    }

    public static float[] getBowAim(UUID uuid) {
        return BOW_AIM_STATE.get(uuid);
    }

    public static AnimationManager.AnimationAccessor<MovementAnimation> BOW_RUN;
    public static AnimationManager.AnimationAccessor<ScanAttackAnimation> BOW_AUTO1;
    public static AnimationManager.AnimationAccessor<ScanAttackAnimation> BOW_AUTO2;
    public static AnimationManager.AnimationAccessor<ScanAttackAnimation> BOW_AUTO3;
    public static AnimationManager.AnimationAccessor<AttackAnimation> BOW_DASH_ATTACK;
    public static AnimationManager.AnimationAccessor<ScanAttackAnimation> BOW_JUMP_ATTACK;
    public static AnimationManager.AnimationAccessor<AttackAnimation> ELBOW_2;
    public static AnimationManager.AnimationAccessor<AttackAnimation> ELBOW_3;

    public static void buildBowAnimations(AnimationManager.AnimationBuilder builder) {
        BOW_RUN = builder.nextAccessor("biped/bow/bow_run", accessor -> new MovementAnimation(true, accessor, Armatures.BIPED)
                .addProperty(AnimationProperty.StaticAnimationProperty.PLAY_SPEED_MODIFIER, (dynamicAnimation, livingEntityPatch, speed, prev, el) -> speed * 1.25F));
        BOW_AUTO1 = builder.nextAccessor("biped/bow/bow_auto1", accessor ->
                new ScanAttackAnimation(0.15F, 0, 0.15F, 65 / 60F, 65 / 60F,
                        InteractionHand.MAIN_HAND, EFBowColliders.BOW_SCAN, Armatures.BIPED.get().rootJoint, accessor, Armatures.BIPED)
                        .addProperty(AnimationProperty.ActionAnimationProperty.CANCELABLE_MOVE, true)
                        .addProperty(AnimationProperty.StaticAnimationProperty.PLAY_SPEED_MODIFIER, (d, ep, speed, prev, el) -> speed * 0.70F)
                        .addEvents(setFullBowUseTime(15 / 60F), shootIn(30 / 60F)));
        BOW_AUTO2 = builder.nextAccessor("biped/bow/bow_auto2", accessor ->
                new ScanAttackAnimation(0.15F, 0, 0.15F, 65 / 60F, 65 / 60F,
                        InteractionHand.MAIN_HAND, EFBowColliders.BOW_SCAN, Armatures.BIPED.get().rootJoint, accessor, Armatures.BIPED)
                        .addProperty(AnimationProperty.ActionAnimationProperty.CANCELABLE_MOVE, true)
                        .addProperty(AnimationProperty.StaticAnimationProperty.PLAY_SPEED_MODIFIER, (d, ep, speed, prev, el) -> speed * 0.70F)
                        .addEvents(setFullBowUseTime(15 / 60F), shootIn(30 / 60F)));
        BOW_AUTO3 = builder.nextAccessor("biped/bow/bow_auto3", accessor ->
                new ScanAttackAnimation(0.15F, 0, 0.15F, 100 / 60F, 120 / 60F,
                        InteractionHand.MAIN_HAND, EFBowColliders.BOW_SCAN, Armatures.BIPED.get().rootJoint, accessor, Armatures.BIPED)
                        .addProperty(AnimationProperty.ActionAnimationProperty.CANCELABLE_MOVE, true)
                        .addProperty(AnimationProperty.StaticAnimationProperty.PLAY_SPEED_MODIFIER, (d, ep, speed, prev, el) -> speed * 0.75F)
                        .addEvents(setFullBowUseTime(45 / 60F), shootIn(60 / 60F),
                                setFullBowUseTime(75 / 60F), shootIn(90 / 60F)));
        BOW_DASH_ATTACK = builder.nextAccessor("biped/bow/bow_dash_attack", accessor ->
                new AttackAnimation(0.15F, 0, 0, 40 / 60F, 60 / 60F,
                        EFBowColliders.BOW_DASH, Armatures.BIPED.get().rootJoint, accessor, Armatures.BIPED)
                        .addProperty(AnimationProperty.AttackPhaseProperty.STUN_TYPE, StunType.KNOCKDOWN)
                        .addProperty(AnimationProperty.AttackPhaseProperty.DAMAGE_MODIFIER, ValueModifier.multiplier(2.0F))
                        .addProperty(AnimationProperty.AttackAnimationProperty.FIXED_MOVE_DISTANCE, true));
        BOW_JUMP_ATTACK = builder.nextAccessor("biped/bow/bow_jump_attack", accessor ->
                new ScanAttackAnimation(0.15F, 0, 0.15F, 20 / 60F, 80 / 60F,
                        InteractionHand.MAIN_HAND, EFBowColliders.BOW_SCAN, Armatures.BIPED.get().rootJoint, accessor, Armatures.BIPED)
                        .addEvents(setFullBowUseTime(8 / 60F), shootIn(16 / 60F)));
        ELBOW_2 = builder.nextAccessor("biped/bow/elbow_2", accessor ->
                new AttackAnimation(0.15F, 20 / 60F, 20 / 60F, 40 / 60F, 50 / 60F,
                        EFBowColliders.BOW_ELBOW, Armatures.BIPED.get().rootJoint, accessor, Armatures.BIPED)
                        .addProperty(AnimationProperty.AttackPhaseProperty.STUN_TYPE, StunType.FALL)
                        .addProperty(AnimationProperty.AttackPhaseProperty.DAMAGE_MODIFIER, ValueModifier.multiplier(2.2F))
                        .addProperty(AnimationProperty.AttackPhaseProperty.IMPACT_MODIFIER, ValueModifier.multiplier(8.0F))
                        .addProperty(AnimationProperty.AttackAnimationProperty.FIXED_MOVE_DISTANCE, true));
        ELBOW_3 = builder.nextAccessor("biped/bow/elbow_3", accessor ->
                new AttackAnimation(0.15F, 20 / 60F, 20 / 60F, 40 / 60F, 50 / 60F,
                        EFBowColliders.BOW_ELBOW, Armatures.BIPED.get().handR, accessor, Armatures.BIPED)
                        .addProperty(AnimationProperty.AttackPhaseProperty.STUN_TYPE, StunType.KNOCKDOWN)
                        .addProperty(AnimationProperty.AttackPhaseProperty.DAMAGE_MODIFIER, ValueModifier.multiplier(2.0F)));
    }

    private static AnimationEvent.InTimeEvent<AnimationEvent.E0> setFullBowUseTime(float time) {
        return AnimationEvent.InTimeEvent.create(time, (livingEntityPatch, self, params) -> {
            ItemStack itemStack = livingEntityPatch.getOriginal().getMainHandItem();
            if (itemStack.getItem() instanceof BowItem) {
                EFBowItemState.setFull(itemStack, true);
            }
        }, AnimationEvent.Side.BOTH);
    }

    private static AnimationEvent.InTimeEvent<AnimationEvent.E0> shootIn(float time) {
        return AnimationEvent.InTimeEvent.create(time, (livingEntityPatch, self, params) -> {
            ItemStack itemStack = livingEntityPatch.getOriginal().getMainHandItem();
            if (itemStack.getItem() instanceof BowItem bowItem) {
                EFBowItemState.setFull(itemStack, false);
                if (livingEntityPatch.getOriginal() instanceof ServerPlayer serverPlayer) {
                    boolean doubleArrow = serverPlayer.hasEffect(EpicFightMobEffects.DOUBLE_ARROW);
                    // DOUBLE_ARROW: fire 2 arrows fanned ±2.5° so they are visibly separate shots
                    releaseArrow(serverPlayer, livingEntityPatch, bowItem, itemStack, 3.0F, doubleArrow ? -2.5F : 0.0F);
                    if (doubleArrow) {
                        releaseArrow(serverPlayer, livingEntityPatch, bowItem, itemStack, 2.75F, 2.5F);
                    }
                }
            }
        }, AnimationEvent.Side.SERVER);
    }

    private static void releaseArrow(ServerPlayer player, LivingEntityPatch<?> livingEntityPatch,
                                     BowItem bowItem, ItemStack itemStack, float speed, float spreadYawDeg) {
        Level level = player.level();
        ItemStack ammoStack = player.getProjectile(itemStack);
        boolean hasInfiniteAmmo = hasInfiniteAmmo(player, itemStack);
        if (ammoStack.isEmpty() && !hasInfiniteAmmo) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("No arrows in inventory!").withStyle(net.minecraft.ChatFormatting.RED), true);
            return;
        }

        int charge = EventHooks.onArrowLoose(itemStack, level, player, 20, !ammoStack.isEmpty());
        if (charge < 0) {
            yesman.epicfight.main.EpicFightMod.LOGGER.warn("Bow shoot canceled by onArrowLoose event for {}", player.getName().getString());
            return;
        }

        float power = BowItem.getPowerForTime(charge);
        if (power < 0.1F) {
            return;
        }

        LivingEntity target = ScanAttackAnimation.getTarget(livingEntityPatch);
        ItemStack ammoToFire = ammoStack.isEmpty() ? new ItemStack(Items.ARROW) : ammoStack;
        if (!level.isClientSide()) {
            shootArrow(player, bowItem, itemStack, ammoToFire, target, speed * power, power, spreadYawDeg);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS,
                1.0F, 1.0F / (level.getRandom().nextFloat() * 0.4F + 1.2F) + power * 0.5F);
        itemStack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(InteractionHand.MAIN_HAND));
        if (shouldConsumeAmmo(player, itemStack, ammoToFire)) {
            ammoToFire.shrink(1);
            if (ammoToFire.isEmpty()) {
                player.getInventory().removeItem(ammoToFire);
            }
        }
        player.awardStat(Stats.ITEM_USED.get(bowItem));
    }

    private static boolean hasInfiniteAmmo(ServerPlayer player, ItemStack weaponStack) {
        if (player.hasInfiniteMaterials()) {
            return true;
        }
        HolderLookup.RegistryLookup<Enchantment> enchantments = player.serverLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        return EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.INFINITY), weaponStack) > 0;
    }

    private static boolean shouldConsumeAmmo(ServerPlayer player, ItemStack weaponStack, ItemStack ammoStack) {
        if (player.hasInfiniteMaterials()) {
            return false;
        }
        return !(ammoStack.is(Items.ARROW) && hasInfiniteAmmo(player, weaponStack));
    }

    private static void shootArrow(ServerPlayer player, BowItem bowItem, ItemStack weaponStack, ItemStack ammoStack,
                                   LivingEntity target, float speed, float power, float spreadYawDeg) {
        ArrowItem arrowItem = ammoStack.getItem() instanceof ArrowItem arrow ? arrow : (ArrowItem) Items.ARROW;
        AbstractArrow abstractArrow = arrowItem.createArrow(player.level(), ammoStack, player, weaponStack);
        abstractArrow = bowItem.customArrow(abstractArrow, ammoStack, weaponStack);
        // Scale arrow base damage with player's Physical Attack Damage (STR tree + bow/gear ATK)
        double bonusAtk = Math.max(0.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1.0D);
        abstractArrow.setBaseDamage(abstractArrow.getBaseDamage() + bonusAtk * 0.40D * power);

        ServerPlayerPatch serverPlayerPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        Vec3 eyePos = player.getEyePosition();
        Vec3 spawnPos = eyePos;
        if (serverPlayerPatch != null) {
            Vec3 jointPos = getJointWorldPos(serverPlayerPatch, Armatures.BIPED.get().toolL);
            // Keep arrow safely above floor/waist so it never clips into ground right in front of the player
            double safeY = Math.max(jointPos.y, player.getY() + 1.25D);
            spawnPos = new Vec3(jointPos.x, safeY, jointPos.z);
        }
        abstractArrow.setPos(spawnPos);
        float[] aim = getBowAim(player.getUUID());
        boolean manualAim = aim != null || player.isUsingItem();
        Vec3 finalDir;
        Vec3 finalStart;

        if (manualAim) {
            // Manual TPS aim: IGNORE auto-target completely and shoot EXACTLY where player aims!
            float aimYaw = aim != null ? aim[0] : player.getYRot();
            float aimPitch = aim != null ? aim[1] : player.getXRot();
            finalDir = Vec3.directionFromRotation(aimPitch, aimYaw).normalize();
            if (serverPlayerPatch != null) {
                serverPlayerPatch.setYRot(aimYaw);
            }
            finalStart = player.position().add(0.0D, 1.38D, 0.0D);
        } else if (target == null) {
            // Quick left-click combo with no enemy in scan range: face & shoot horizontally straight ahead!
            // ServerPlayer.yBodyRot lags in TPS; use player.getYRot() for accurate facing.
            float facingYaw = player.getYRot();
            if (serverPlayerPatch != null) {
                serverPlayerPatch.setYRot(facingYaw);
            }
            Vec3 flat = Vec3.directionFromRotation(0.0F, facingYaw);
            finalDir = new Vec3(flat.x, 0.03D, flat.z).normalize();
            finalStart = player.position().add(0.0D, 1.35D, 0.0D);
        } else {
            finalDir = target.getEyePosition().subtract(spawnPos).normalize();
            finalStart = spawnPos;
        }

        if (Math.abs(spreadYawDeg) > 0.01F) {
            finalDir = finalDir.yRot((float) Math.toRadians(-spreadYawDeg));
        }

        // Ambush active buff: transform all bow shots into Awakened Archer model arrows until duration expires!
        if (yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.isAmbushActive(player)
                && player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.fireAmbushArrow(player, sl, finalStart, finalDir, power);
            return;
        }

        abstractArrow.setPos(finalStart.add(finalDir.scale(0.65D)));
        abstractArrow.shoot(finalDir.x, finalDir.y, finalDir.z, Math.max(2.7F, speed), 0.0F);
        // Disable vanilla white star crit particles on flying arrows
        abstractArrow.setCritArrow(false);
        if (!shouldConsumeAmmo(player, weaponStack, ammoToFireOrEmpty(ammoStack))) {
            abstractArrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        }
        player.level().addFreshEntity(abstractArrow);
    }

    private static ItemStack ammoToFireOrEmpty(ItemStack s) {
        return s == null ? ItemStack.EMPTY : s;
    }

    public static Vec3 getJointWorldPos(LivingEntityPatch<?> entityPatch, Joint joint) {
        LivingEntity entity = entityPatch.getOriginal();
        OpenMatrix4f transformMatrix = entityPatch.getArmature().getBoundTransformFor(entityPatch.getAnimator().getPose(0.1f), joint);
        OpenMatrix4f rotation = new OpenMatrix4f().rotate(-(float) Math.toRadians(entity.yBodyRotO + 180.0F), new Vec3f(0.0F, 1.0F, 0.0F));
        OpenMatrix4f.mul(rotation, transformMatrix, transformMatrix);
        return new Vec3(transformMatrix.m30 + (float) entity.getX(), transformMatrix.m31 + (float) entity.getY(), transformMatrix.m32 + (float) entity.getZ());
    }
}
