package yesman.epicfight.world.zone;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPZoneSync;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Authoritative server-side storage for all MMO polygon zones.
 * Saved in Overworld DimensionDataStorage so all dimensions share a single clean registry.
 * Full vertex geometry is synced STRICTLY to admin/Creative clients — never leaked to regular Survival players.
 */
public class MmoZoneSavedData extends SavedData {
    private static final String DATA_NAME = "epicfight_mmo_zones";
    private final Map<String, MmoZone> zones = new LinkedHashMap<>();

    public static MmoZoneSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(MmoZoneSavedData::new, MmoZoneSavedData::load),
                DATA_NAME
        );
    }

    public static MmoZoneSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        MmoZoneSavedData data = new MmoZoneSavedData();
        ListTag list = tag.getList("Zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            MmoZone z = MmoZone.fromTag(list.getCompound(i));
            data.zones.put(z.id, z);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("Zones", serializeZonesList());
        return tag;
    }

    public ListTag serializeZonesList() {
        ListTag list = new ListTag();
        for (MmoZone z : this.zones.values()) {
            list.add(z.toTag());
        }
        return list;
    }

    public CompoundTag buildSyncTag() {
        CompoundTag tag = new CompoundTag();
        tag.put("Zones", serializeZonesList());
        return tag;
    }

    public Collection<MmoZone> getAllZones() {
        return this.zones.values();
    }

    @Nullable
    public MmoZone getZone(String id) {
        return this.zones.get(id);
    }

    @Nullable
    public MmoZone findByName(String name) {
        for (MmoZone z : this.zones.values()) {
            if (z.name.equalsIgnoreCase(name)) return z;
        }
        return null;
    }

    public void putZone(MmoZone zone) {
        if (zone.defaultRespawn) {
            for (MmoZone other : this.zones.values()) {
                if (!other.id.equals(zone.id)) {
                    other.defaultRespawn = false;
                }
            }
        }
        this.zones.put(zone.id, zone);
        setDirty();
    }

    public boolean removeZone(String id) {
        boolean removed = this.zones.remove(id) != null;
        if (removed) setDirty();
        return removed;
    }

    @Nullable
    public static MmoZone findZoneAt(Level level, double x, double y, double z) {
        if (!(level instanceof ServerLevel sl) || sl.getServer() == null) return null;
        MmoZoneSavedData data = get(sl.getServer());
        ResourceLocation dim = sl.dimension().location();
        MmoZone best = null;
        double bestArea = Double.MAX_VALUE;
        for (MmoZone zone : data.zones.values()) {
            if (!zone.dimension.equals(dim)) continue;
            if (zone.contains(x, y, z)) {
                double a = zone.getArea();
                if (a < bestArea) {
                    bestArea = a;
                    best = zone;
                }
            }
        }
        return best;
    }

    @Nullable
    public MmoZone findRespawnZone(ServerPlayer player) {
        MmoZone firstWithSpawn = null;
        for (MmoZone z : this.zones.values()) {
            if (!z.hasSpawnPoint) continue;
            if (z.defaultRespawn) return z;
            if (firstWithSpawn == null && z.dimension.equals(player.level().dimension().location())) {
                firstWithSpawn = z;
            }
        }
        return firstWithSpawn;
    }

    public static void syncToPlayer(ServerPlayer sp) {
        if (sp == null || sp.getServer() == null) return;
        if (sp.isCreative() || sp.hasPermissions(2)) {
            MmoZoneSavedData data = get(sp.getServer());
            EpicFightNetworkManager.sendToPlayer(new SPZoneSync(data.buildSyncTag()), sp);
        } else {
            // Clear any cached zones on non-admin clients so Survival players never receive polygon coordinates
            EpicFightNetworkManager.sendToPlayer(new SPZoneSync(new CompoundTag()), sp);
        }
    }

    public static void syncToAllAdmins(MinecraftServer server) {
        CompoundTag payload = get(server).buildSyncTag();
        CompoundTag empty = new CompoundTag();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (sp.isCreative() || sp.hasPermissions(2)) {
                EpicFightNetworkManager.sendToPlayer(new SPZoneSync(payload), sp);
            } else {
                EpicFightNetworkManager.sendToPlayer(new SPZoneSync(empty), sp);
            }
        }
    }
}
