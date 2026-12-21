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

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            MartialArtistVfxManager.clearPlayerLocks(sp.getUUID());
            AwakenedWarriorVfxManager.clearPlayer(sp.getUUID());
            AwakenedMageVfxManager.clearPlayer(sp.getUUID());
            SkillPhaseAnimator.clear(sp.getUUID());
            PENDING_CHAINS.remove(sp.getUUID());
            sync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        PlayerActiveSkillData.clearServerCooldowns(uuid);
        MartialArtistVfxManager.clearPlayerLocks(uuid);
        AwakenedWarriorVfxManager.clearPlayer(uuid);
        AwakenedMageVfxManager.clearPlayer(uuid);
        SkillPhaseAnimator.clear(uuid);
        PENDING_CHAINS.remove(uuid);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            PENDING_CHAINS.remove(sp.getUUID());
            MartialArtistVfxManager.clearPlayerLocks(sp.getUUID());
            AwakenedWarriorVfxManager.clearPlayer(sp.getUUID());
            AwakenedMageVfxManager.clearPlayer(sp.getUUID());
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
                int earned = (newLevel / 4) - (lastLevel / 4);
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
            } else if (entry.maxCharges() > 1 && charges.get(i) <= 0) {
                maxCds.add(entry.fullLockoutTicks(cdr));
            } else {
                maxCds.add(entry.cooldownTicks(cdr));
            }
        }
        EpicFightNetworkManager.sendToPlayer(
                new SPActiveSkillSync(
                        PlayerActiveSkillData.getPoints(sp),
                        PlayerActiveSkillData.getMana(sp),
                        PlayerActiveSkillData.getMaxMana(sp),
                        new ArrayList<>(PlayerActiveSkillData.getUnlocked(sp)),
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
        private Client() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                PlayerActiveSkillData.tickClient();
            }
        }

        @SubscribeEvent
        public static void onKeyInput(InputEvent.Key event) {
            if (event.getAction() != GLFW.GLFW_PRESS) return;
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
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
                String skillId = PlayerActiveSkillData.getClientSlotSkill(slot);
                ActiveSkillCatalog.Entry entry = ActiveSkillCatalog.get(skillId);
                boolean ready = entry != null && (entry.maxCharges() > 1
                        ? (PlayerActiveSkillData.getClientSlotCharges(slot) > 0 && PlayerActiveSkillData.getClientSlotCastDelay(slot) <= 0)
                        : PlayerActiveSkillData.getClientSlotCooldown(slot) <= 0);
                if (ready && PlayerActiveSkillData.getClientMana() >= entry.manaCost()) {
                    // Always draw weapons/shields from back immediately before executing skill!
                    yesman.epicfight.world.inventory.WeaponSheatheManager.markCombatActivity();
                    if (yesman.epicfight.world.inventory.WeaponSheatheManager.isClientSheathed()) {
                        yesman.epicfight.world.inventory.WeaponSheatheManager.unsheathe(true);
                    }
                    PlayerActiveSkillData.predictClientCast(slot, entry);
                    EpicFightNetworkManager.sendToServer(new CPCastActiveSkill(slot));
                }
            }
        }
    }
}
