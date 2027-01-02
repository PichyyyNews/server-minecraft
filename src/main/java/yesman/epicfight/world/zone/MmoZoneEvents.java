package yesman.epicfight.world.zone;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPModifyPlayerData;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = EpicFightMod.MODID)
public final class MmoZoneEvents {
    private static final Map<UUID, String> PLAYER_CURRENT_ZONE = new ConcurrentHashMap<>();
    private static int mobPushTick = 0;

    private MmoZoneEvents() {}

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            MmoZoneSavedData.syncToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerDimChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            PLAYER_CURRENT_ZONE.remove(sp.getUUID());
            MmoZoneSavedData.syncToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYER_CURRENT_ZONE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerGameModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && sp.getServer() != null) {
            // Re-sync on next tick once new gamemode is active
            sp.getServer().execute(() -> MmoZoneSavedData.syncToPlayer(sp));
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.getServer() == null) return;
        if (event.isEndConquered()) return;
        MmoZoneSavedData data = MmoZoneSavedData.get(sp.getServer());
        MmoZone spawnZone = data.findRespawnZone(sp);
        if (spawnZone != null && spawnZone.hasSpawnPoint) {
            ServerLevel targetLevel = sp.getServer().getLevel(
                    net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, spawnZone.dimension)
            );
            if (targetLevel != null) {
                sp.teleportTo(targetLevel, spawnZone.spawnX, spawnZone.spawnY, spawnZone.spawnZ, spawnZone.spawnYaw, 0.0F);
                sp.displayClientMessage(
                        Component.literal("Respawned at " + spawnZone.name).withStyle(ChatFormatting.GREEN),
                        true
                );
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 10 != 0) return;

        MmoZone nowZone = MmoZoneSavedData.findZoneAt(sp.level(), sp.getX(), sp.getY(), sp.getZ());
        String nowId = nowZone != null ? nowZone.id : "";
        String prevId = PLAYER_CURRENT_ZONE.getOrDefault(sp.getUUID(), "");

        if (!nowId.equals(prevId)) {
            if (!prevId.isEmpty() && sp.getServer() != null && nowZone == null) {
                MmoZone oldZone = MmoZoneSavedData.get(sp.getServer()).getZone(prevId);
                String oldName = oldZone != null ? oldZone.name : "Zone";
                sp.displayClientMessage(
                        Component.literal("Left: " + oldName).withStyle(ChatFormatting.GRAY),
                        true
                );
            }
            PLAYER_CURRENT_ZONE.put(sp.getUUID(), nowId);
            if (nowZone != null) {
                Component badge = Component.literal(" [" + nowZone.type.tag + "]").withStyle(nowZone.type.chatColor);
                sp.displayClientMessage(
                        Component.literal("Entered: " + nowZone.name).withStyle(ChatFormatting.WHITE).append(badge),
                        true
                );
            }
        }

        // Continuously keep players in Exploration (VANILLA) mode inside noWeapons zones
        if (nowZone != null && nowZone.noWeapons && !sp.isCreative()) {
            EpicFightCapabilities.getUnparameterizedEntityPatch(sp, ServerPlayerPatch.class).ifPresent(pp -> {
                if (pp.getPlayerMode() != PlayerPatch.PlayerMode.VANILLA) {
                    pp.toMode(PlayerPatch.PlayerMode.VANILLA, true);
                    EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(
                            SPModifyPlayerData.setPlayerMode(sp.getId(), PlayerPatch.PlayerMode.VANILLA),
                            sp
                    );
                }
            });
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        Player attacker = event.getEntity();
        if (attacker.isCreative() || attacker.level().isClientSide()) return;

        MmoZone atkZone = MmoZoneSavedData.findZoneAt(attacker.level(), attacker.getX(), attacker.getY(), attacker.getZ());
        if (atkZone != null && atkZone.noWeapons) {
            event.setCanceled(true);
            attacker.displayClientMessage(
                    Component.literal("Combat is disabled in " + atkZone.name).withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }
        if (event.getTarget() instanceof ServerPlayer tgt && attacker instanceof ServerPlayer spAtk) {
            if (!MmoZone.canAttackPlayer(spAtk, tgt)) {
                event.setCanceled(true);
                attacker.displayClientMessage(
                        Component.literal("PvP is disabled here.").withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        Entity sourceEnt = event.getSource().getEntity();
        if (sourceEnt instanceof Projectile proj && proj.getOwner() != null) {
            sourceEnt = proj.getOwner();
        }

        // 1) PvP / PK check (handles direct hits, arrows, spells, projectiles from outside zone!)
        if (event.getEntity() instanceof ServerPlayer victim && sourceEnt instanceof ServerPlayer attacker && attacker != victim) {
            if (!MmoZone.canAttackPlayer(attacker, victim)) {
                event.setCanceled(true);
                return;
            }
        }

        // 2) Safe Zone protects players from ALL monster/mob damage
        if (event.getEntity() instanceof ServerPlayer victim && sourceEnt instanceof Mob) {
            MmoZone vz = MmoZoneSavedData.findZoneAt(victim.level(), victim.getX(), victim.getY(), victim.getZ());
            if (vz != null && vz.noMobs) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onMobTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        if (event.getNewAboutToBeSetTarget() instanceof Player p) {
            MmoZone z = MmoZoneSavedData.findZoneAt(p.level(), p.getX(), p.getY(), p.getZ());
            if (z != null && z.noMobs) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (++mobPushTick % 15 != 0) return;
        var server = event.getServer();
        MmoZoneSavedData data = MmoZoneSavedData.get(server);
        if (data.getAllZones().isEmpty()) return;

        for (ServerLevel sl : server.getAllLevels()) {
            var dim = sl.dimension().location();
            for (MmoZone zone : data.getAllZones()) {
                if (!zone.noMobs || !zone.dimension.equals(dim) || zone.vertices.size() < 3) continue;
                double[] c = zone.getCentroidXZ();
                for (Entity e : sl.getAllEntities()) {
                    if (!(e instanceof Mob mob) || !mob.isAlive()) continue;
                    if (!zone.contains(mob.getX(), mob.getY(), mob.getZ())) continue;

                    // Clear aggro & gently push monster away from the town centroid
                    mob.setTarget(null);
                    mob.setLastHurtByMob(null);
                    Vec3 out = new Vec3(mob.getX() - c[0], 0.0D, mob.getZ() - c[1]);
                    if (out.lengthSqr() < 0.01D) out = new Vec3(1.0D, 0.0D, 0.0D);
                    out = out.normalize();
                    mob.setDeltaMovement(out.x * 0.45D, 0.12D, out.z * 0.45D);
                    mob.hurtMarked = true;
                }
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("mmozone")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("wand").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            sp.getInventory().add(new ItemStack(EpicFightItems.ZONE_WAND.get()));
                            sp.sendSystemMessage(Component.literal("Given Zone Wand. Right-click corners, Shift+Right-click to edit.").withStyle(ChatFormatting.AQUA));
                            return 1;
                        }))
                        .then(Commands.literal("list").executes(ctx -> {
                            MmoZoneSavedData data = MmoZoneSavedData.get(ctx.getSource().getServer());
                            if (data.getAllZones().isEmpty()) {
                                ctx.getSource().sendSuccess(() -> Component.literal("No zones defined."), false);
                                return 1;
                            }
                            for (MmoZone z : data.getAllZones()) {
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "- " + z.name + " [" + z.type.tag + "] pts=" + z.vertices.size()
                                                + (z.hasSpawnPoint ? " (spawn)" : "")
                                ).withStyle(z.type.chatColor), false);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("tp").then(Commands.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            String name = StringArgumentType.getString(ctx, "name");
                            MmoZone z = MmoZoneSavedData.get(ctx.getSource().getServer()).findByName(name);
                            if (z == null) {
                                ctx.getSource().sendFailure(Component.literal("Zone not found: " + name));
                                return 0;
                            }
                            double[] c = z.getCentroidXZ();
                            double tx = z.hasSpawnPoint ? z.spawnX : c[0];
                            double ty = z.hasSpawnPoint ? z.spawnY : z.getDisplayY() + 1.0D;
                            double tz = z.hasSpawnPoint ? z.spawnZ : c[1];
                            sp.teleportTo(tx, ty, tz);
                            return 1;
                        })))
                        .then(Commands.literal("delete").then(Commands.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                            MmoZoneSavedData data = MmoZoneSavedData.get(ctx.getSource().getServer());
                            MmoZone z = data.findByName(StringArgumentType.getString(ctx, "name"));
                            if (z == null) {
                                ctx.getSource().sendFailure(Component.literal("Zone not found."));
                                return 0;
                            }
                            data.removeZone(z.id);
                            MmoZoneSavedData.syncToAllAdmins(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal("Deleted zone: " + z.name).withStyle(ChatFormatting.YELLOW), false);
                            return 1;
                        })))
        );
    }
}
