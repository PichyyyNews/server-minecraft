package yesman.epicfight.world.activeskill;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPCastActiveSkill;
import yesman.epicfight.network.server.SPActiveSkillSync;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Handles Active Skill Point progression (start with 1 free, +1 every 4 XP levels),
 * server-side Mana regeneration (+8/s up to 100), cooldown ticking, multi-stage
 * follow-up combo chaining, and Q/E/R/T/G hotkeys.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class ActiveSkillEvents {
    private static final class PendingChain {
        final List<Supplier<AnimationAccessor<? extends StaticAnimation>>> chain;
        int nextStage;
        int ticksLeft;

        PendingChain(List<Supplier<AnimationAccessor<? extends StaticAnimation>>> chain, int nextStage, int ticksLeft) {
            this.chain = chain;
            this.nextStage = nextStage;
            this.ticksLeft = ticksLeft;
        }
    }

    private static final Map<UUID, PendingChain> PENDING_CHAINS = new ConcurrentHashMap<>();

    private ActiveSkillEvents() {}

    public static void queueChain(UUID uuid, List<Supplier<AnimationAccessor<? extends StaticAnimation>>> chain, int firstAnimTicks) {
        if (chain.size() <= 1) {
            PENDING_CHAINS.remove(uuid);
            return;
        }
        PENDING_CHAINS.put(uuid, new PendingChain(chain, 1, Math.max(6, firstAnimTicks)));
    }

    public static void clearPlayerRuntime(ServerPlayer sp) {
        UUID uuid = sp.getUUID();
        sp.setNoGravity(false);
        ActiveSkillDamage.clearPlayer(uuid);
        PlayerActiveSkillData.clearServerCooldowns(uuid);
        MartialArtistVfxManager.clearPlayerLocks(uuid);
        AwakenedWarriorVfxManager.clearPlayer(uuid);
        AwakenedMageVfxManager.clearPlayer(uuid);
        AwakenedArcherVfxManager.clearPlayer(uuid);
        yesman.epicfight.mmo.bow.EFBowAnimations.setBowAim(uuid, false, 0.0F, 0.0F);
        SkillPhaseAnimator.clear(uuid);
        PENDING_CHAINS.remove(uuid);
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            sp.setNoGravity(false);
            MartialArtistVfxManager.clearPlayerLocks(sp.getUUID());
            AwakenedWarriorVfxManager.clearPlayer(sp.getUUID());
            AwakenedMageVfxManager.clearPlayer(sp.getUUID());
            AwakenedArcherVfxManager.clearPlayer(sp.getUUID());
            yesman.epicfight.mmo.bow.EFBowAnimations.setBowAim(sp.getUUID(), false, 0.0F, 0.0F);
            SkillPhaseAnimator.clear(sp.getUUID());
            PENDING_CHAINS.remove(sp.getUUID());
            sync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        ActiveSkillDamage.clearPlayer(uuid);
        PlayerActiveSkillData.clearServerCooldowns(uuid);
        MartialArtistVfxManager.clearPlayerLocks(uuid);
        AwakenedWarriorVfxManager.clearPlayer(uuid);
        AwakenedMageVfxManager.clearPlayer(uuid);
        AwakenedArcherVfxManager.clearPlayer(uuid);
        yesman.epicfight.mmo.bow.EFBowAnimations.setBowAim(uuid, false, 0.0F, 0.0F);
        SkillPhaseAnimator.clear(uuid);
        PENDING_CHAINS.remove(uuid);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            sp.setNoGravity(false);
            PENDING_CHAINS.remove(sp.getUUID());
            MartialArtistVfxManager.clearPlayerLocks(sp.getUUID());
            AwakenedWarriorVfxManager.clearPlayer(sp.getUUID());
            AwakenedMageVfxManager.clearPlayer(sp.getUUID());
            AwakenedArcherVfxManager.clearPlayer(sp.getUUID());
            yesman.epicfight.mmo.bow.EFBowAnimations.setBowAim(sp.getUUID(), false, 0.0F, 0.0F);
            SkillPhaseAnimator.clear(sp.getUUID());
            PlayerActiveSkillData.setMana(sp, PlayerActiveSkillData.getMaxMana(sp));
            sync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().contains(PlayerActiveSkillData.TAG_ROOT, Tag.TAG_COMPOUND)) {
            event.getEntity().getPersistentData().put(
                    PlayerActiveSkillData.TAG_ROOT,
                    event.getOriginal().getPersistentData().getCompound(PlayerActiveSkillData.TAG_ROOT).copy()
            );
        }
    }

    @SubscribeEvent
    public static void onLevelChange(PlayerXpEvent.LevelChange event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            int newLevel = sp.experienceLevel + event.getLevels();
            int lastLevel = PlayerActiveSkillData.getLastTrackedLevel(sp);
            if (newLevel > lastLevel) {
                int earned = newLevel - lastLevel; // +1 Active Skill Point per Minecraft XP level
                if (earned > 0) {
                    PlayerActiveSkillData.addPoints(sp, earned);
                }
                PlayerActiveSkillData.setLastTrackedLevel(sp, newLevel);
                sync(sp);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID uuid = sp.getUUID();
        PlayerActiveSkillData.tickServerCooldowns(sp);

        // Advance multi-stage follow-up skill combos automatically
        PendingChain pc = PENDING_CHAINS.get(uuid);
        if (pc != null) {
            if (!sp.isAlive()) {
                PENDING_CHAINS.remove(uuid);
            } else {
                pc.ticksLeft--;
                if (pc.ticksLeft <= 0) {
                    AnimationAccessor<? extends StaticAnimation> nextAnim = pc.chain.get(pc.nextStage).get();
                    ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(sp, ServerPlayerPatch.class);
                    if (patch != null && nextAnim != null) {
                        patch.playAnimationSynchronized(nextAnim, 0.0F);
                        int nextDelay = Math.max(6, Math.round(nextAnim.get().getTotalTime() * 17.5F));
                        pc.nextStage++;
                        if (pc.nextStage >= pc.chain.size()) {
                            PENDING_CHAINS.remove(uuid);
                        } else {
                            pc.ticksLeft = nextDelay;
                        }
                    } else {
                        PENDING_CHAINS.remove(uuid);
                    }
                }
            }
        }

        float mana = PlayerActiveSkillData.getMana(sp);
        float maxMana = PlayerActiveSkillData.getMaxMana(sp);
        if (mana < maxMana) {
            PlayerActiveSkillData.setMana(sp, mana + PlayerActiveSkillData.getManaRegenPerTick(sp));
        }
        // Periodic lightweight sync every 10 ticks (0.5s) to prevent any drift
        if (sp.tickCount % 10 == 0) {
            sync(sp);
        }
    }

    public static void sync(ServerPlayer sp) {
        List<String> slots = PlayerActiveSkillData.getSlots(sp);
        List<Integer> cds = PlayerActiveSkillData.getServerCooldownList(sp.getUUID());
        List<Integer> charges = PlayerActiveSkillData.getServerChargeList(sp);
        List<Integer> maxCds = new ArrayList<>(ActiveSkillCatalog.SLOT_COUNT);
        double cdr = yesman.epicfight.world.skilltree.PlayerSkillTreeData.getCooldownReduction(sp);
        for (int i = 0; i < ActiveSkillCatalog.SLOT_COUNT; i++) {
            ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(slots.get(i));
            if (entry == null) {
                maxCds.add(1);
            } else {
                int lvl = Math.max(1, PlayerActiveSkillData.getSkillLevel(sp, entry.id()));
                if (entry.maxCharges() > 1 && charges.get(i) <= 0) {
                    maxCds.add(entry.fullLockoutTicks(cdr, lvl));
                } else {
                    maxCds.add(entry.cooldownTicks(cdr, lvl));
                }
            }
        }
        EpicFightNetworkManager.sendToPlayer(
                new SPActiveSkillSync(
                        PlayerActiveSkillData.getPoints(sp),
                        PlayerActiveSkillData.getMana(sp),
                        PlayerActiveSkillData.getMaxMana(sp),
                        new ArrayList<>(PlayerActiveSkillData.getUnlocked(sp)),
                        PlayerActiveSkillData.getAllSkillLevels(sp),
                        slots,
                        cds,
                        maxCds,
                        charges
                ),
                sp
        );
    }

    @EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
    public static final class Client {
        private static final long HOLD_AIM_THRESHOLD_MS = 180L;
        private static int aimingSlot = -1;
        private static int aimingKey = -1;
        private static long aimPressMs = 0L;
        private static boolean aimActivated = false;
        private static long rootInputUntilMs = 0L;

        private Client() {}

        private static void applyCastRoot(String skillId) {
            if ("am_thunder_storm".equals(skillId)) {
                rootInputUntilMs = System.currentTimeMillis() + 5000L; // 100 ticks
            } else if ("am_blazing_barrage".equals(skillId)) {
                rootInputUntilMs = System.currentTimeMillis() + 3350L; // 67 ticks
            }
        }

        private static void stopAimVisuals() {
            if (aimActivated) {
                yesman.epicfight.api.client.camera.EpicFightCameraAPI cam = yesman.epicfight.api.client.camera.EpicFightCameraAPI.getInstance();
                cam.setForceSkillZoom(false);
                cam.setCouplingState(false);
            }
            aimingSlot = -1;
            aimingKey = -1;
            aimPressMs = 0L;
            aimActivated = false;
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                PlayerActiveSkillData.tickClient();
                if (aimingSlot >= 0) {
                    if (mc.screen != null || !mc.player.isAlive()) {
                        int slot = aimingSlot;
                        boolean wasActive = aimActivated;
                        stopAimVisuals();
                        if (wasActive) {
                            EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot, CPCastActiveSkill.ACTION_AIM_CANCEL, 0.0F, 0.0F));
                        }
                    } else if (!aimActivated && (System.currentTimeMillis() - aimPressMs) >= HOLD_AIM_THRESHOLD_MS) {
                        // Player held past tap threshold -> enter TPS bow-aim camera + looping wave emote + casting aura!
                        aimActivated = true;
                        yesman.epicfight.api.client.camera.EpicFightCameraAPI cam = yesman.epicfight.api.client.camera.EpicFightCameraAPI.getInstance();
                        cam.setForceSkillZoom(true);
                        cam.setCouplingState(true);
                        EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(aimingSlot, CPCastActiveSkill.ACTION_AIM_START, 0.0F, 0.0F));
                    }
                }
            } else if (aimingSlot >= 0) {
                stopAimVisuals();
            }
        }

        @SubscribeEvent
        public static void onMovementInput(MovementInputUpdateEvent event) {
            if (aimActivated || System.currentTimeMillis() < rootInputUntilMs) {
                // Stand still while aiming OR channeling Thunder Storm / Blazing Barrage (zero FOV zoom!).
                event.getInput().forwardImpulse = 0.0F;
                event.getInput().leftImpulse = 0.0F;
                event.getInput().up = false;
                event.getInput().down = false;
                event.getInput().left = false;
                event.getInput().right = false;
                event.getInput().jumping = false;
                event.getInput().shiftKeyDown = false;
            }
        }

        @SubscribeEvent
        public static void onMouseButton(InputEvent.MouseButton.Pre event) {
            if (aimActivated && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && event.getAction() == GLFW.GLFW_PRESS) {
                int slot = aimingSlot;
                stopAimVisuals();
                // Canceling incurs 20% cooldown penalty on the server (no mana spent).
                EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot, CPCastActiveSkill.ACTION_AIM_CANCEL, 0.0F, 0.0F));
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onKeyInput(InputEvent.Key event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;

            // Release held aim key: quick tap fires straight forward normally; hold fires along exact TPS crosshair!
            if (event.getAction() == GLFW.GLFW_RELEASE && aimingSlot >= 0 && event.getKey() == aimingKey) {
                int slot = aimingSlot;
                boolean wasAimed = aimActivated;
                yesman.epicfight.api.client.camera.EpicFightCameraAPI cam = yesman.epicfight.api.client.camera.EpicFightCameraAPI.getInstance();
                float aimYaw = cam.getForwardYRot();
                float aimPitch = cam.getForwardXRot();
                stopAimVisuals();
                if (player != null && player.isAlive() && mc.screen == null) {
                    String skillId = PlayerActiveSkillData.getClientSlotSkill(slot);
                    ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(skillId);
                    if (entry != null && PlayerActiveSkillData.getClientSlotCooldown(slot) <= 0
                            && PlayerActiveSkillData.getClientMana() >= entry.manaCost()) {
                        yesman.epicfight.world.inventory.WeaponSheatheManager.markCombatActivity();
                        if (yesman.epicfight.world.inventory.WeaponSheatheManager.isClientSheathed()) {
                            yesman.epicfight.world.inventory.WeaponSheatheManager.unsheathe(true);
                        }
                        PlayerActiveSkillData.predictClientCast(slot, entry);
                        applyCastRoot(entry.id());
                        if (wasAimed) {
                            EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot, CPCastActiveSkill.ACTION_AIM_FIRE, aimYaw, aimPitch));
                        } else {
                            // Quick tap -> normal forward cast straight in front of player (no zoom, no pitch).
                            EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot));
                        }
                    } else if (wasAimed) {
                        EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot, CPCastActiveSkill.ACTION_AIM_CANCEL, 0.0F, 0.0F));
                    }
                } else if (wasAimed) {
                    EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot, CPCastActiveSkill.ACTION_AIM_CANCEL, 0.0F, 0.0F));
                }
                return;
            }

            if (event.getAction() != GLFW.GLFW_PRESS) return;
            if (mc.screen != null || player == null || player.isCreative() || player.isSpectator() || player.isInvisible()) {
                return;
            }
            int slot = switch (event.getKey()) {
                case GLFW.GLFW_KEY_Q -> 0;
                case GLFW.GLFW_KEY_E -> 1;
                case GLFW.GLFW_KEY_R -> 2;
                case GLFW.GLFW_KEY_T -> 3;
                case GLFW.GLFW_KEY_G -> 4;
                default -> -1;
            };
            if (slot >= 0) {
                if (aimingSlot >= 0) return;
                String skillId = PlayerActiveSkillData.getClientSlotSkill(slot);
                ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(skillId);
                boolean ready = entry != null && (entry.maxCharges() > 1
                        ? (PlayerActiveSkillData.getClientSlotCharges(slot) > 0 && PlayerActiveSkillData.getClientSlotCastDelay(slot) <= 0)
                        : PlayerActiveSkillData.getClientSlotCooldown(slot) <= 0);
                if (ready && PlayerActiveSkillData.getClientMana() >= entry.manaCost()) {
                    // Wait HOLD_AIM_THRESHOLD_MS before entering TPS aim zoom so quick taps cast straight ahead cleanly!
                    if (AwakenedMageVfxManager.isAimableSkill(entry.id())) {
                        aimingSlot = slot;
                        aimingKey = event.getKey();
                        aimPressMs = System.currentTimeMillis();
                        aimActivated = false;
                        return;
                    }
                    // Always draw weapons/shields from back immediately before executing skill!
                    yesman.epicfight.world.inventory.WeaponSheatheManager.markCombatActivity();
                    if (yesman.epicfight.world.inventory.WeaponSheatheManager.isClientSheathed()) {
                        yesman.epicfight.world.inventory.WeaponSheatheManager.unsheathe(true);
                    }
                    PlayerActiveSkillData.predictClientCast(slot, entry);
                    applyCastRoot(entry.id());
                    if ("step".equals(entry.id()) || "roll".equals(entry.id())) {
                        int vertic = (mc.options.keyUp.isDown() ? 1 : 0) + (mc.options.keyDown.isDown() ? -1 : 0);
                        int horizon = (mc.options.keyLeft.isDown() ? 1 : 0) + (mc.options.keyRight.isDown() ? -1 : 0);
                        float camYaw = yesman.epicfight.api.client.camera.EpicFightCameraAPI.getInstance().getForwardYRot();
                        float dodgeYaw = camYaw;
                        int dirCode = 0; // 0=fwd, 1=back, 2=left, 3=right
                        if ("step".equals(entry.id())) {
                            if (vertic > 0 && horizon == 0) {
                                dirCode = 0;
                            } else if (vertic < 0 && horizon == 0) {
                                dirCode = 1;
                            } else if (vertic == 0 && horizon > 0) {
                                dirCode = 2;
                            } else if (vertic == 0 && horizon < 0) {
                                dirCode = 3;
                            } else if (vertic != 0 && horizon != 0) {
                                dodgeYaw = net.minecraft.util.Mth.wrapDegrees(-(45.0F * vertic * horizon) + camYaw);
                                dirCode = vertic >= 0 ? 0 : 1;
                            }
                        } else {
                            // Roll: 8-way WASD matching Epic Fight DodgeSkill
                            dodgeYaw = net.minecraft.util.Mth.wrapDegrees(-(90.0F * horizon * (1 - Math.abs(vertic)) + 45.0F * vertic * horizon) + camYaw);
                            dirCode = vertic >= 0 ? 0 : 1;
                        }
                        EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot, CPCastActiveSkill.ACTION_DODGE_DIR, dodgeYaw, (float) dirCode));
                    } else {
                        EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot));
                    }
                }
            }
        }
    }
}
