package yesman.epicfight.world.skilltree;

import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPDamageIndicator;
import yesman.epicfight.network.server.SPSkillTreeSync;
import yesman.epicfight.network.server.SPSkinToneSync;
import yesman.epicfight.world.character.PlayerCharacterData;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class SkillTreeEvents {
    private static final Map<UUID, Boolean> PENDING_CRITS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> SKIP_NEXT_CRIT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ACTIVE_SKILL_HIT_TICK = new ConcurrentHashMap<>();
    public static final double SKILL_CRIT_MULTIPLIER_CAP = 1.35D;

    /** Call immediately before applying Burn/DoT damage so passive ticks never trigger Crit. */
    public static void skipNextCrit(UUID victimId) {
        SKIP_NEXT_CRIT.put(victimId, Boolean.TRUE);
    }

    /** Marks the current server tick as an Active Skill damage calculation so Crit caps cleanly at 1.35x. */
    public static void markActiveSkillHitTick(ServerPlayer caster) {
        if (caster != null && caster.level() != null) {
            ACTIVE_SKILL_HIT_TICK.put(caster.getUUID(), caster.level().getGameTime());
        }
    }

    private static boolean isActiveSkillHitTick(ServerPlayer caster) {
        Long tick = ACTIVE_SKILL_HIT_TICK.get(caster.getUUID());
        return tick != null && caster.level() != null && Math.abs(caster.level().getGameTime() - tick) <= 1L;
    }

    private SkillTreeEvents() {
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            PlayerSkillTreeData.applyAttributes(serverPlayer);
            PlayerCharacterData.applyHeight(serverPlayer);
            sync(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            PlayerSkillTreeData.applyAttributes(serverPlayer);
            PlayerCharacterData.applyHeight(serverPlayer);
            serverPlayer.setHealth(serverPlayer.getMaxHealth());
            serverPlayer.connection.send(new ClientboundSetExperiencePacket(
                    serverPlayer.experienceProgress,
                    serverPlayer.totalExperience,
                    serverPlayer.experienceLevel
            ));
            sync(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().contains("epicfight_character", Tag.TAG_COMPOUND)) {
            event.getEntity().getPersistentData().put(
                    "epicfight_character",
                    event.getOriginal().getPersistentData().getCompound("epicfight_character").copy()
            );
        }
        if (event.getOriginal().getPersistentData().contains("epicfight_skill_tree", Tag.TAG_COMPOUND)) {
            event.getEntity().getPersistentData().put(
                    "epicfight_skill_tree",
                    event.getOriginal().getPersistentData().getCompound("epicfight_skill_tree").copy()
            );
        }
        // Full RPG XP retention: preserve Level, Progress, and Total XP across death
        if (event.isWasDeath()) {
            Player oldPlayer = event.getOriginal();
            Player newPlayer = event.getEntity();
            newPlayer.experienceLevel = oldPlayer.experienceLevel;
            newPlayer.experienceProgress = oldPlayer.experienceProgress;
            newPlayer.totalExperience = oldPlayer.totalExperience;
        }
    }

    @SubscribeEvent
    public static void onLivingExperienceDrop(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof Player) {
            event.setDroppedExperience(0);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLevelChange(PlayerXpEvent.LevelChange event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            int newLevel = serverPlayer.experienceLevel + event.getLevels();
            int lastLevel = PlayerSkillTreeData.getLastTrackedLevel(serverPlayer);
            if (newLevel > lastLevel) {
                PlayerSkillTreeData.addSkillPoints(serverPlayer, newLevel - lastLevel);
                PlayerSkillTreeData.setLastTrackedLevel(serverPlayer, newLevel);
            }
            // Re-apply +1.5% Max HP per level scaling on any XP level change
            PlayerSkillTreeData.applyAttributes(serverPlayer, Math.max(0, newLevel));
            sync(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        // Magic Defense: Shield blocking & MAGIC_RESISTANCE attribute reduce incoming Magic / Indirect Magic damage
        boolean isMagic = event.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC);
        if (isMagic) {
            float dmg = event.getAmount();
            if (victim.isBlocking()) {
                net.minecraft.world.item.ItemStack useItem = victim.getUseItem();
                boolean tower = useItem.getItem() instanceof yesman.epicfight.world.item.MmoShieldItem mmo && mmo.isHeavy();
                dmg *= (tower ? 0.35F : 0.55F);
                if (victim.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                    sl.playSound(null, victim.getX(), victim.getY() + 1.0D, victim.getZ(),
                            net.minecraft.sounds.SoundEvents.SHIELD_BLOCK, net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, tower ? 0.85F : 1.15F);
                }
            }
            if (victim.getAttributes().hasAttribute(yesman.epicfight.registry.entries.EpicFightAttributes.MAGIC_RESISTANCE)) {
                double mres = Math.min(0.75D, Math.max(0.0D,
                        victim.getAttributeValue(yesman.epicfight.registry.entries.EpicFightAttributes.MAGIC_RESISTANCE)));
                if (mres > 0.0D) {
                    dmg *= (float) (1.0D - mres);
                }
            }
            event.setAmount(Math.max(0.0F, dmg));
        }

        // AGI Affinity: reduce incoming projectile damage
        if (victim instanceof ServerPlayer defender && event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
            double mod = PlayerSkillTreeData.getTotals(defender).projectileDamageTakenModifier();
            if (mod != 0.0D) {
                event.setAmount((float) Math.max(0.0D, event.getAmount() * (1.0D + mod)));
            }
        }
        boolean skipCrit = Boolean.TRUE.equals(SKIP_NEXT_CRIT.remove(victim.getUUID()));
        if (event.getSource().getEntity() instanceof ServerPlayer attacker) {
            // PoE Min-Max weapon damage roll for normal melee & bow hits (Active Skills already rolled in ActiveSkillDamage)
            if (!isActiveSkillHitTick(attacker)) {
                double atkDelta = yesman.epicfight.world.gear.MmoGearData.rollWeaponAtkDelta(
                        attacker.getMainHandItem(), attacker.getRandom());
                if (Math.abs(atkDelta) > 1.0E-4D) {
                    event.setAmount((float) Math.max(1.0D, event.getAmount() + atkDelta));
                }
            }
            if (!skipCrit) {
                SkillTreeTotals totals = PlayerSkillTreeData.getTotals(attacker);
                double critRate = totals.critRate();
                if (critRate > 0.0 && attacker.getRandom().nextDouble() < critRate) {
                    double critMultiplier = isActiveSkillHitTick(attacker)
                            ? Math.min(SKILL_CRIT_MULTIPLIER_CAP, totals.critMultiplier())
                            : totals.critMultiplier();
                    event.setAmount((float) (event.getAmount() * critMultiplier));
                    PENDING_CRITS.put(victim.getUUID(), Boolean.TRUE);
                    return;
                }
            }
        }
        PENDING_CRITS.remove(victim.getUUID());
    }

    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) {
            return;
        }
        float dealt = event.getNewDamage();
        boolean wasCrit = Boolean.TRUE.equals(PENDING_CRITS.remove(victim.getUUID()));
        if (dealt <= 0.01F) {
            return;
        }

        boolean isMagic = event.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC);
        byte type;
        if (victim instanceof ServerPlayer) {
            type = SPDamageIndicator.TYPE_PLAYER_HURT;
        } else if (wasCrit) {
            type = isMagic ? SPDamageIndicator.TYPE_MAGIC_CRIT : SPDamageIndicator.TYPE_CRIT;
        } else {
            type = isMagic ? SPDamageIndicator.TYPE_MAGIC : SPDamageIndicator.TYPE_NORMAL;
        }

        sendIndicator(victim, new SPDamageIndicator(
                victim.getX(),
                victim.getY() + victim.getBbHeight() * 0.72D + 0.15D,
                victim.getZ(),
                dealt,
                type
        ));
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        // Apply VIT Healing Received bonus cleanly on all healing received by players
        if (entity instanceof ServerPlayer sp && event.getAmount() > 0.0F) {
            double healRec = PlayerSkillTreeData.getTotals(sp).healingReceived();
            if (healRec > 0.0D) {
                event.setAmount((float) (event.getAmount() * (1.0D + healRec)));
            }
        }
        float amount = event.getAmount();
        if (amount < 0.5F) {
            return;
        }
        sendIndicator(entity, new SPDamageIndicator(
                entity.getX(),
                entity.getY() + entity.getBbHeight() + 0.15D,
                entity.getZ(),
                amount,
                SPDamageIndicator.TYPE_HEAL
        ));
    }

    private static void sendIndicator(LivingEntity entity, SPDamageIndicator packet) {
        if (entity instanceof ServerPlayer serverPlayer) {
            EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(packet, serverPlayer);
        } else {
            EpicFightNetworkManager.sendToAllPlayerTrackingThisEntity(packet, entity);
        }
    }

    public static void sync(ServerPlayer serverPlayer) {
        EpicFightNetworkManager.sendToPlayer(
                new SPSkinToneSync(
                        serverPlayer.getUUID(),
                        PlayerCharacterData.getSkinTone(serverPlayer).getId(),
                        PlayerCharacterData.getFaceStyle(serverPlayer).getId(),
                        PlayerCharacterData.getEyeColor(serverPlayer).getId(),
                        PlayerCharacterData.getHairStyle(serverPlayer).getId(),
                        PlayerCharacterData.getHairColor(serverPlayer).getId(),
                        PlayerCharacterData.getFacialHairStyle(serverPlayer).getId(),
                        PlayerCharacterData.getHeight(serverPlayer).getId(),
                        PlayerCharacterData.getShirtColor(serverPlayer).getId(),
                        PlayerCharacterData.getPantsColor(serverPlayer).getId(),
                        PlayerCharacterData.getShoesColor(serverPlayer).getId(),
                        PlayerCharacterData.isCustomized(serverPlayer),
                        PlayerCharacterData.isHideHelmet(serverPlayer)
                ),
                serverPlayer
        );
        EpicFightNetworkManager.sendToPlayer(
                new SPSkillTreeSync(
                        PlayerSkillTreeData.getSkillPoints(serverPlayer),
                        new ArrayList<>(PlayerSkillTreeData.getAllocatedNodes(serverPlayer))
                ),
                serverPlayer
        );
    }
}
