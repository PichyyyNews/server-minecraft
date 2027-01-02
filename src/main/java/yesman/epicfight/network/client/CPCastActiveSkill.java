package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.registry.entries.EpicFightSynchedAnimationVariableKeys;
import yesman.epicfight.world.activeskill.ActiveSkillCatalog;
import yesman.epicfight.world.activeskill.ActiveSkillEvents;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.util.List;

/**
 * Casts an active skill bound to hotbar slot 0..4 (Q, E, R, T, G) immediately,
 * regardless of equipped weapon, deducting Mana, starting the skill's cooldown,
 * and queuing any authentic multi-stage follow-up animations.
 *
 * Also supports hold-to-aim TPS casting for aimed mage skills (`am_fireball`, `am_blazing_barrage`):
 * - action 0: normal instant cast
 * - action 1: begin aim hold (loops wave-hand casting emote on server, no mana/cooldown spent)
 * - action 2: cancel aim hold (stops emote -> idle, no mana/cooldown spent)
 * - action 3: release & fire along exact (aimYaw, aimPitch)
 */
public record CPCastActiveSkill(int slot, int action, float aimYaw, float aimPitch) implements ManagedCustomPacketPayload {
    public static final int ACTION_CAST = 0;
    public static final int ACTION_AIM_START = 1;
    public static final int ACTION_AIM_CANCEL = 2;
    public static final int ACTION_AIM_FIRE = 3;
    public static final int ACTION_DODGE_DIR = 4;
    public static final int ACTION_BOW_AIM_START = 10;
    public static final int ACTION_BOW_AIM_STOP = 11;

    public CPCastActiveSkill(int slot) {
        this(slot, ACTION_CAST, 0.0F, 0.0F);
    }

    public static final StreamCodec<ByteBuf, CPCastActiveSkill> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            CPCastActiveSkill::slot,
            ByteBufCodecs.VAR_INT,
            CPCastActiveSkill::action,
            ByteBufCodecs.FLOAT,
            CPCastActiveSkill::aimYaw,
            ByteBufCodecs.FLOAT,
            CPCastActiveSkill::aimPitch,
            CPCastActiveSkill::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_CAST_ACTIVE_SKILL;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
            yesman.epicfight.world.mmo.MmoWorldProtection.markSkillFlightGrace(player);
            if (this.action == ACTION_BOW_AIM_START) {
                yesman.epicfight.mmo.bow.EFBowAnimations.setBowAim(player.getUUID(), true, this.aimYaw, this.aimPitch);
                return;
            }
            if (this.action == ACTION_BOW_AIM_STOP) {
                yesman.epicfight.mmo.bow.EFBowAnimations.setBowAim(player.getUUID(), false, 0.0F, 0.0F);
                return;
            }
            if (this.action == ACTION_AIM_CANCEL) {
                boolean wasAiming = yesman.epicfight.world.activeskill.AwakenedMageVfxManager.setAimPose(player, false);
                if (wasAiming && this.slot >= 0 && this.slot < ActiveSkillCatalog.SLOT_COUNT) {
                    String cancelSkillId = PlayerActiveSkillData.getSlots(player).get(this.slot);
                    ActiveSkillCatalog.Entry cancelEntry = ActiveSkillCatalog.get(cancelSkillId);
                    if (cancelEntry != null) {
                        double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getCooldownReduction(player);
                        int penalty = Math.max(10, Math.round(cancelEntry.cooldownTicks(cdr) * 0.20F));
                        int[] cdsCancel = PlayerActiveSkillData.getServerCooldowns(player.getUUID());
                        cdsCancel[this.slot] = Math.max(cdsCancel[this.slot], penalty);
                        ActiveSkillEvents.sync(player);
                    }
                }
                return;
            }
            if (yesman.epicfight.world.activeskill.MartialArtistVfxManager.isServerLocked(player)) return;
            if (!player.isCreative()) {
                var safeZone = yesman.epicfight.world.zone.MmoZoneSavedData.findZoneAt(player.level(), player.getX(), player.getY(), player.getZ());
                if (safeZone != null && safeZone.noSkills) {
                    player.displayClientMessage(
                            Component.literal("Skills are disabled in " + safeZone.name).withStyle(ChatFormatting.RED),
                            true
                    );
                    return;
                }
            }
            if (this.slot < 0 || this.slot >= ActiveSkillCatalog.SLOT_COUNT) return;

            List<String> slots = PlayerActiveSkillData.getSlots(player);
            String skillId = slots.get(this.slot);
            if (skillId.isEmpty()) return;

            ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(skillId);
            if (entry == null || !PlayerActiveSkillData.getUnlocked(player).contains(skillId)) return;

            boolean isDodge = this.action == ACTION_DODGE_DIR
                    || entry.id().contains("roll")
                    || entry.id().contains("step")
                    || entry.id().contains("dodge");
            if (!isDodge && yesman.epicfight.world.gear.MmoGearData.isWeapon(player.getMainHandItem())) {
                if (!yesman.epicfight.world.gear.MmoGearData.isIdentified(player.getMainHandItem())) {
                    player.sendSystemMessage(
                            net.minecraft.network.chat.Component.literal("Identify your weapon first!")
                                    .withStyle(net.minecraft.ChatFormatting.RED),
                            true
                    );
                    return;
                }
                if (!yesman.epicfight.world.gear.MmoGearRequirements.meets(player, player.getMainHandItem())) {
                    player.sendSystemMessage(
                            net.minecraft.network.chat.Component.literal("Requires " + yesman.epicfight.world.gear.MmoGearRequirements.formatShort(player.getMainHandItem()))
                                    .withStyle(net.minecraft.ChatFormatting.RED),
                            true
                    );
                    return;
                }
            }

            if (this.action == ACTION_AIM_START) {
                if (yesman.epicfight.world.activeskill.AwakenedMageVfxManager.isAimableSkill(entry.id())) {
                    int[] cdsCheck = PlayerActiveSkillData.getServerCooldowns(player.getUUID());
                    if (cdsCheck[this.slot] <= 0 && PlayerActiveSkillData.getMana(player) >= entry.manaCost()) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.setAimPose(player, true, entry.id());
                    }
                }
                return;
            }

            if (this.action == ACTION_AIM_FIRE) {
                yesman.epicfight.world.activeskill.AwakenedMageVfxManager.setAimPose(player, false);
            }

            int[] cds = PlayerActiveSkillData.getServerCooldowns(player.getUUID());
            int[] charges = PlayerActiveSkillData.getServerCharges(player);
            int[] delays = PlayerActiveSkillData.getServerCastDelays(player.getUUID());
            boolean isCharged = entry.maxCharges() > 1;
            if (isCharged) {
                if (charges[this.slot] <= 0 || delays[this.slot] > 0) {
                    return;
                }
            } else if (cds[this.slot] > 0) {
                return;
            }

            // Record skill level damage/heal multiplier (+10% per level above Lv.1, up to 140% at Lv.5)
            int skillLvl = Math.max(1, PlayerActiveSkillData.getSkillLevel(player, entry.id()));
            yesman.epicfight.world.activeskill.ActiveSkillDamage.setActiveSkillLevel(player, skillLvl);

            // Bloodmoon Vampire skills pay HP (Blood Pact) instead of Mana, and own their SkillPhaseAnimator timelines.
            if (entry.id().startsWith("bv_")) {
                if (!yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.payBloodCost(player, entry.id())) {
                    return;
                }
                double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getCooldownReduction(player);
                cds[this.slot] = entry.cooldownTicks(cdr, skillLvl);
                if (player.level() instanceof ServerLevel sl) {
                    switch (entry.id()) {
                        case "bv_bloodbending" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castBloodbending(player, sl);
                        case "bv_blades" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castBlades(player, sl);
                        case "bv_needles" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castNeedles(player, sl);
                        case "bv_grimoire" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castGrimoire(player, sl);
                        case "bv_scythe" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castScythe(player, sl);
                        case "bv_bloodmoon_combo" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castBloodmoonCombo(player, sl);
                        case "bv_vampiric_surge" -> yesman.epicfight.world.activeskill.BloodmoonVampireVfxManager.castVampiricSurge(player, sl);
                    }
                }
                ActiveSkillEvents.sync(player);
                return;
            }

            float mana = PlayerActiveSkillData.getMana(player);
            double manaCut = Math.min(0.50D, yesman.epicfight.world.gear.MmoGearData.getEquippedAffixSum(
                    player, yesman.epicfight.world.gear.MmoGearData.AffixType.MANA_COST_CUT) / 100.0D);
            int effManaCost = entry.manaCost() > 0
                    ? Math.max(1, (int) Math.round(entry.manaCost() * (1.0D - manaCut)))
                    : 0;
            if (mana < effManaCost) {
                player.sendSystemMessage(Component.literal("Not enough Mana (" + effManaCost + ")").withStyle(ChatFormatting.AQUA), true);
                return;
            }

            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
            if (patch == null) return;

            AnimationAccessor<? extends StaticAnimation> anim = entry.firstAnim().get();
            if (anim == null) return;

            PlayerActiveSkillData.setMana(player, mana - effManaCost);
            double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getCooldownReduction(player);
            if (isCharged) {
                charges[this.slot]--;
                if (charges[this.slot] <= 0) {
                    // Exhausted all 3 charges -> full lockout cooldown (with passive CDR + skill level CDR)
                    cds[this.slot] = entry.fullLockoutTicks(cdr, skillLvl);
                    delays[this.slot] = 0;
                } else {
                    // Reset recharge timer (with passive CDR + skill level CDR) and apply anti-spam delay
                    cds[this.slot] = entry.cooldownTicks(cdr, skillLvl);
                    delays[this.slot] = "aa_blasting_combo".equals(entry.id()) ? 0 : PlayerActiveSkillData.CHARGED_CAST_DELAY_TICKS;
                }
            } else {
                cds[this.slot] = entry.cooldownTicks(cdr, skillLvl);
            }

            switch (entry.id()) {
                case "step" -> {
                    int dirCode = (this.action == ACTION_DODGE_DIR) ? Math.round(this.aimPitch) : 0;
                    float targetYaw = (this.action == ACTION_DODGE_DIR) ? this.aimYaw : player.getYRot();
                    AnimationAccessor<? extends StaticAnimation> stepAnim = resolveExtraStepAnim(dirCode);
                    patch.setModelYRot(targetYaw, true);
                    patch.playAnimationSynchronized(stepAnim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castStep(player, sl);
                    }
                }
                case "roll" -> {
                    int dirCode = (this.action == ACTION_DODGE_DIR) ? Math.round(this.aimPitch) : 0;
                    float targetYaw = (this.action == ACTION_DODGE_DIR) ? this.aimYaw : player.getYRot();
                    AnimationAccessor<? extends StaticAnimation> rollAnim = resolveExtraRollAnim(dirCode);
                    patch.setModelYRot(targetYaw, true);
                    patch.playAnimationSynchronized(rollAnim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castRoll(player, sl);
                    }
                }
                case "sword_dash" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castSwordDash(player, sl);
                    }
                }
                case "phantom_ascent" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castPhantomAscent(player, sl);
                    }
                }
                case "demolition_leap" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_SWING_TO_LAND_AIR, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castDemolitionLeap(player, sl);
                    }
                }
                case "battojutsu" -> {
                    patch.playAnimationSynchronized(Animations.BATTOJUTSU, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castBattojutsu(player, sl);
                    }
                }
                case "grasping_spire" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    ActiveSkillEvents.queueChain(player.getUUID(), entry.chain(), 10);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castGraspingSpire(player, sl);
                    }
                }
                case "blade_rush" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    ActiveSkillEvents.queueChain(player.getUUID(), entry.chain(), 8);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castBladeRush(player, sl);
                    }
                }
                case "the_guillotine" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castTheGuillotine(player, sl);
                    }
                }
                case "wrathful_lighting" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_HAILPIERCER, 0.08F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.CoreSkillVfxManager.castWrathfulLightning(player, sl);
                    }
                }
                case "ma_evasion" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castEvasion(player, sl);
                    }
                }
                case "ma_double_strike" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    ActiveSkillEvents.queueChain(player.getUUID(), entry.chain(), 6);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castDoubleStrike(player, sl);
                    }
                }
                case "ma_agile_strike" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castAgileStrike(player, sl);
                    }
                }
                case "ma_uppercut" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castUppercut(player, sl);
                    }
                }
                case "ma_diving_strike" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castDivingStrike(player, sl);
                    }
                }
                case "ma_deadly_squash" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castDeadlySquash(player, sl);
                    }
                }
                case "ma_multi_strike" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    ActiveSkillEvents.queueChain(player.getUUID(), entry.chain(), 6);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.MartialArtistVfxManager.castMultiStrike(player, sl);
                    }
                }
                case "ac_sacred_combo" -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    ActiveSkillEvents.queueChain(player.getUUID(), entry.chain(), 6);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castSacredCombo(player, sl);
                    }
                }
                case "ac_divine_revelation" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_FIREBALL, 0.06F);
                    if (player.level() instanceof ServerLevel sl) {
                        if (this.action == ACTION_AIM_FIRE) {
                            yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castDivineRevelationAimed(player, sl, this.aimYaw, this.aimPitch);
                        } else {
                            yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castDivineRevelation(player, sl);
                        }
                    }
                }
                case "ac_orbs_of_benediction" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_CRYO_PRISON, 0.08F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castOrbsOfBenediction(player, sl);
                    }
                }
                case "ac_cruciform_judgement" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_FIREBALL, 0.06F);
                    if (player.level() instanceof ServerLevel sl) {
                        if (this.action == ACTION_AIM_FIRE) {
                            yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castCruciformJudgementAimed(player, sl, this.aimYaw, this.aimPitch);
                        } else {
                            yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castCruciformJudgement(player, sl);
                        }
                    }
                }
                case "ac_bell_of_absolution" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_HAILPIERCER, 0.08F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castBellOfAbsolution(player, sl);
                    }
                }
                case "ac_sanctuary_beam" -> {
                    patch.playAnimationSynchronized(Animations.MIXAMO_CRYO_PRISON, 0.08F);
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castSanctuaryBeam(player, sl);
                    }
                }
                case "ac_divine_cathedral" -> {
                    // Stationary holy cross summon — no forward/upward Tsunami lunge.
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedClericVfxManager.castDivineCathedral(player, sl);
                    }
                }
                case "aw_berserkers_leap" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castBerserkersLeap(player, sl);
                    }
                }
                case "aw_bloodbound_barrier" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castBloodboundBarrier(player, sl);
                    }
                }
                case "aw_brutal_combo" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castBrutalCombo(player, sl);
                    }
                }
                case "aw_bulwark_instinct" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castBulwarkInstinct(player, sl);
                    }
                }
                case "aw_relentless_whirlwind" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castRelentlessWhirlwind(player, sl);
                    }
                }
                case "aw_strike_of_fury" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castStrikeOfFury(player, sl);
                    }
                }
                case "aw_vicious_strike" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedWarriorVfxManager.castViciousStrike(player, sl);
                    }
                }
                case "am_mana_barrier" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castManaBarrier(player, sl);
                    }
                }
                case "am_fireball" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        if (this.action == ACTION_AIM_FIRE) {
                            yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castFireballAimed(player, sl, this.aimYaw, this.aimPitch);
                        } else {
                            yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castFireball(player, sl);
                        }
                    }
                }
                case "am_glacial_spikes" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castGlacialSpikes(player, sl);
                    }
                }
                case "am_thunder_strike" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castThunderStrike(player, sl);
                    }
                }
                case "am_teleport_strike" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castTeleportStrike(player, sl);
                    }
                }
                case "am_cryo_prison" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castCryoPrison(player, sl);
                    }
                }
                case "am_hailpiercer" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castHailpiercer(player, sl);
                    }
                }
                case "am_blazing_barrage" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        if (this.action == ACTION_AIM_FIRE) {
                            yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castBlazingBarrageAimed(player, sl, this.aimYaw, this.aimPitch);
                        } else {
                            yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castBlazingBarrage(player, sl);
                        }
                    }
                }
                case "am_meteor_of_doom" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castMeteorOfDoom(player, sl);
                    }
                }
                case "am_thunder_storm" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedMageVfxManager.castThunderStorm(player, sl);
                    }
                }
                case "aa_ambush" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castAmbush(player, sl);
                    }
                }
                case "aa_evasive_shot" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castEvasiveShot(player, sl);
                    }
                }
                case "aa_blasting_combo" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castBlastingCombo(player, sl);
                    }
                }
                case "aa_rapid_arrows" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castRapidArrows(player, sl);
                    }
                }
                case "aa_volley_of_arrows" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castVolleyOfArrows(player, sl);
                    }
                }
                case "aa_piercing_skyfall" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castPiercingSkyfall(player, sl);
                    }
                }
                case "aa_shot_of_destruction" -> {
                    if (player.level() instanceof ServerLevel sl) {
                        yesman.epicfight.world.activeskill.AwakenedArcherVfxManager.castShotOfDestruction(player, sl);
                    }
                }
                default -> {
                    patch.playAnimationSynchronized(anim, 0.0F);
                    if (entry.chain().size() > 1) {
                        int delayTicks = Math.max(6, Math.round(anim.get().getTotalTime() * 17.5F));
                        ActiveSkillEvents.queueChain(player.getUUID(), entry.chain(), delayTicks);
                    }
                }
            }

            ActiveSkillEvents.sync(player);
        });
    }

    private static AnimationAccessor<? extends StaticAnimation> resolveExtraStepAnim(int dirCode) {
        String key = switch (dirCode) {
            case 1 -> "epicfightx:biped/skill/step_backward";
            case 2 -> "epicfightx:biped/skill/step_left";
            case 3 -> "epicfightx:biped/skill/step_right";
            default -> "epicfightx:biped/skill/step_forward";
        };
        AnimationAccessor<? extends StaticAnimation> extra = yesman.epicfight.api.animation.AnimationManager.byKey(key);
        if (extra != null && extra.get() != null) {
            return extra;
        }
        return switch (dirCode) {
            case 1 -> Animations.BIPED_STEP_BACKWARD;
            case 2 -> Animations.BIPED_STEP_LEFT;
            case 3 -> Animations.BIPED_STEP_RIGHT;
            default -> Animations.BIPED_STEP_FORWARD;
        };
    }

    private static AnimationAccessor<? extends StaticAnimation> resolveExtraRollAnim(int dirCode) {
        String key = (dirCode == 1) ? "epicfightx:biped/skill/roll_backward" : "epicfightx:biped/skill/roll_forward";
        AnimationAccessor<? extends StaticAnimation> extra = yesman.epicfight.api.animation.AnimationManager.byKey(key);
        if (extra != null && extra.get() != null) {
            return extra;
        }
        return (dirCode == 1) ? Animations.BIPED_ROLL_BACKWARD : Animations.BIPED_ROLL_FORWARD;
    }
}
