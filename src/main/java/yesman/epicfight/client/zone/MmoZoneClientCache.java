package yesman.epicfight.client.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import yesman.epicfight.world.zone.MmoZone;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side cache of synced MMO polygon zones + admin draft vertices.
 * Populated strictly for Creative/OP admins; cleared whenever leaving Creative/OP.
 */
public final class MmoZoneClientCache {
    public static final List<MmoZone> ZONES = new ArrayList<>();
    public static final List<BlockPos> DRAFT_VERTICES = new ArrayList<>();
    public static boolean showAllZones = true;

    private MmoZoneClientCache() {}

    public static void applySyncTag(CompoundTag tag) {
        ZONES.clear();
        if (tag == null || !tag.contains("Zones", Tag.TAG_LIST)) return;
        ListTag list = tag.getList("Zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ZONES.add(MmoZone.fromTag(list.getCompound(i)));
        }
    }

    public static void addDraftVertex(BlockPos pos) {
        if (!DRAFT_VERTICES.isEmpty() && DRAFT_VERTICES.get(DRAFT_VERTICES.size() - 1).equals(pos)) {
            return;
        }
        DRAFT_VERTICES.add(pos.immutable());
    }

    public static void undoDraftVertex() {
        if (!DRAFT_VERTICES.isEmpty()) {
            DRAFT_VERTICES.remove(DRAFT_VERTICES.size() - 1);
        }
    }

    public static void clearDraft() {
        DRAFT_VERTICES.clear();
    }
}
