package yesman.epicfight.world.activeskill;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Shared floor anchoring for skill VFX and impact positions. */
public final class SkillGrounding {
    private static final double FLOOR_EPSILON = 0.025D;

    private SkillGrounding() {}

    /** Returns the same X/Z on the highest solid surface below the skill column. */
    public static Vec3 floor(ServerLevel level, Vec3 position) {
        int x = Mth.floor(position.x);
        int z = Mth.floor(position.z);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight()) {
            return position;
        }
        return new Vec3(position.x, y + FLOOR_EPSILON, position.z);
    }

    public static Vec3 playerFloor(ServerLevel level, ServerPlayer player) {
        return floor(level, player.position());
    }

    /** Keeps a model/impact offset above the floor instead of above an airborne player. */
    public static Vec3 playerFloorOffset(ServerLevel level, ServerPlayer player, double yOffset) {
        return playerFloor(level, player).add(0.0D, yOffset, 0.0D);
    }

    public static BlockPos floorBlock(ServerLevel level, Vec3 position) {
        Vec3 grounded = floor(level, position);
        return BlockPos.containing(grounded.x, grounded.y - FLOOR_EPSILON, grounded.z);
    }
}
