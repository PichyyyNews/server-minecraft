package yesman.epicfight.world.zone;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Arbitrary 2D XZ polygon zone with vertical bounds [minY, maxY].
 * Supports city walls, L-shapes, courtyards, roads, and concave multi-corner polygons.
 * Includes ZoneType & Spawn Point metadata designed to plug cleanly into future
 * Yellow/Red Skull PK and Party systems.
 */
public class MmoZone {
    public enum ZoneType {
        SAFE("SAFE", ChatFormatting.GREEN, 0xFF34D399, 0.18F, 0.90F, 0.58F),
        NEUTRAL("NEUTRAL", ChatFormatting.YELLOW, 0xFFFBBF24, 0.98F, 0.78F, 0.22F),
        PK_ZONE("PK", ChatFormatting.RED, 0xFFF87171, 0.96F, 0.34F, 0.34F);

        public final String tag;
        public final ChatFormatting chatColor;
        public final int argb;
        public final float r, g, b;

        ZoneType(String tag, ChatFormatting chatColor, int argb, float r, float g, float b) {
            this.tag = tag;
            this.chatColor = chatColor;
            this.argb = argb;
            this.r = r;
            this.g = g;
            this.b = b;
        }

        public static ZoneType byName(String s) {
            for (ZoneType t : values()) {
                if (t.name().equalsIgnoreCase(s)) return t;
            }
            return SAFE;
        }

        public ZoneType next() {
            ZoneType[] v = values();
            return v[(this.ordinal() + 1) % v.length];
        }
    }

    public String id;
    public String name;
    public ResourceLocation dimension;
    public ZoneType type = ZoneType.SAFE;
    public List<BlockPos> vertices = new ArrayList<>();
    public int minY = -64;
    public int maxY = 320;

    // Zone rules
    public boolean noSkills = true;
    public boolean noWeapons = true;
    public boolean noPvp = true;
    public boolean noMobs = true;

    // Optional town / zone player spawn / respawn point
    public boolean hasSpawnPoint = false;
    public double spawnX, spawnY, spawnZ;
    public float spawnYaw = 0.0F;
    public boolean defaultRespawn = false;

    public MmoZone(String id, String name, ResourceLocation dimension) {
        this.id = id;
        this.name = name;
        this.dimension = dimension;
    }

    public void applyTypeDefaults(ZoneType newType) {
        this.type = newType;
        if (newType == ZoneType.SAFE) {
            this.noSkills = true;
            this.noWeapons = true;
            this.noPvp = true;
            this.noMobs = true;
        } else if (newType == ZoneType.NEUTRAL) {
            this.noSkills = false;
            this.noWeapons = false;
            this.noPvp = false;
            this.noMobs = false;
        } else {
            this.noSkills = false;
            this.noWeapons = false;
            this.noPvp = false;
            this.noMobs = false;
        }
    }

    /**
     * Exact ray-casting point-in-polygon check in XZ plane + Y bounds.
     * Supports arbitrary convex & concave polygons with 3+ vertices.
     */
    public boolean contains(double x, double y, double z) {
        if (this.vertices.size() < 3) return false;
        if (y < this.minY || y > this.maxY) return false;
        return containsXZ(x, z);
    }

    public boolean containsXZ(double x, double z) {
        int n = this.vertices.size();
        if (n < 3) return false;
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = this.vertices.get(i).getX() + 0.5D;
            double zi = this.vertices.get(i).getZ() + 0.5D;
            double xj = this.vertices.get(j).getX() + 0.5D;
            double zj = this.vertices.get(j).getZ() + 0.5D;

            boolean intersect = ((zi > z) != (zj > z))
                    && (x < (xj - xi) * (z - zi) / ((zj - zi) + 1e-9D) + xi);
            if (intersect) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** Approximate polygon area (shoelace formula) so nested inner zones take precedence over large outer zones. */
    public double getArea() {
        int n = this.vertices.size();
        if (n < 3) return Double.MAX_VALUE;
        double sum = 0.0D;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = this.vertices.get(i).getX();
            double zi = this.vertices.get(i).getZ();
            double xj = this.vertices.get(j).getX();
            double zj = this.vertices.get(j).getZ();
            sum += (xj * zi - xi * zj);
        }
        return Math.abs(sum) * 0.5D;
    }

    public double[] getCentroidXZ() {
        if (this.vertices.isEmpty()) return new double[]{0.0D, 0.0D};
        double sx = 0.0D, sz = 0.0D;
        for (BlockPos p : this.vertices) {
            sx += p.getX() + 0.5D;
            sz += p.getZ() + 0.5D;
        }
        return new double[]{sx / this.vertices.size(), sz / this.vertices.size()};
    }

    public int getDisplayY() {
        if (this.hasSpawnPoint) return (int) Math.floor(this.spawnY);
        if (this.vertices.isEmpty()) return 64;
        int sum = 0;
        for (BlockPos p : this.vertices) sum += p.getY();
        return sum / this.vertices.size();
    }

    /**
     * Centralized PvP / PK authorization hook.
     * Future Yellow/Red Skull & Party systems plug right into this single method!
     */
    public static boolean canAttackPlayer(ServerPlayer attacker, ServerPlayer target) {
        if (attacker == null || target == null || attacker == target) return false;
        if (attacker.isCreative() && attacker.hasPermissions(2)) return true;

        MmoZone atkZone = MmoZoneSavedData.findZoneAt(attacker.level(), attacker.getX(), attacker.getY(), attacker.getZ());
        MmoZone tgtZone = MmoZoneSavedData.findZoneAt(target.level(), target.getX(), target.getY(), target.getZ());

        if ((atkZone != null && atkZone.noPvp) || (tgtZone != null && tgtZone.noPvp)) {
            return false;
        }
        // TODO (Future Party System): if (MmoPartyData.sameParty(attacker, target)) return false;
        // TODO (Future PK Skull System): evaluate ZoneType (NEUTRAL vs PK_ZONE) & flag attacker Yellow/Red on unprovoked hit.
        return true;
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", this.id);
        tag.putString("Name", this.name);
        tag.putString("Dim", this.dimension.toString());
        tag.putString("Type", this.type.name());
        tag.putInt("MinY", this.minY);
        tag.putInt("MaxY", this.maxY);
        tag.putBoolean("NoSkills", this.noSkills);
        tag.putBoolean("NoWeapons", this.noWeapons);
        tag.putBoolean("NoPvp", this.noPvp);
        tag.putBoolean("NoMobs", this.noMobs);
        tag.putBoolean("HasSpawn", this.hasSpawnPoint);
        tag.putDouble("SpawnX", this.spawnX);
        tag.putDouble("SpawnY", this.spawnY);
        tag.putDouble("SpawnZ", this.spawnZ);
        tag.putFloat("SpawnYaw", this.spawnYaw);
        tag.putBoolean("DefaultRespawn", this.defaultRespawn);

        ListTag vList = new ListTag();
        for (BlockPos p : this.vertices) {
            CompoundTag pt = new CompoundTag();
            pt.putInt("X", p.getX());
            pt.putInt("Y", p.getY());
            pt.putInt("Z", p.getZ());
            vList.add(pt);
        }
        tag.put("Vertices", vList);
        return tag;
    }

    public static MmoZone fromTag(CompoundTag tag) {
        String id = tag.getString("Id");
        String name = tag.getString("Name");
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("Dim"));
        if (dim == null) dim = ResourceLocation.withDefaultNamespace("overworld");
        MmoZone z = new MmoZone(id.isEmpty() ? java.util.UUID.randomUUID().toString().substring(0, 8) : id,
                name.isEmpty() ? "Zone" : name, dim);
        z.type = ZoneType.byName(tag.getString("Type"));
        z.minY = tag.contains("MinY") ? tag.getInt("MinY") : -64;
        z.maxY = tag.contains("MaxY") ? tag.getInt("MaxY") : 320;
        z.noSkills = !tag.contains("NoSkills") || tag.getBoolean("NoSkills");
        z.noWeapons = !tag.contains("NoWeapons") || tag.getBoolean("NoWeapons");
        z.noPvp = !tag.contains("NoPvp") || tag.getBoolean("NoPvp");
        z.noMobs = !tag.contains("NoMobs") || tag.getBoolean("NoMobs");
        z.hasSpawnPoint = tag.getBoolean("HasSpawn");
        z.spawnX = tag.getDouble("SpawnX");
        z.spawnY = tag.getDouble("SpawnY");
        z.spawnZ = tag.getDouble("SpawnZ");
        z.spawnYaw = tag.getFloat("SpawnYaw");
        z.defaultRespawn = tag.getBoolean("DefaultRespawn");

        ListTag vList = tag.getList("Vertices", Tag.TAG_COMPOUND);
        for (int i = 0; i < vList.size(); i++) {
            CompoundTag pt = vList.getCompound(i);
            z.vertices.add(new BlockPos(pt.getInt("X"), pt.getInt("Y"), pt.getInt("Z")));
        }
        return z;
    }
}
