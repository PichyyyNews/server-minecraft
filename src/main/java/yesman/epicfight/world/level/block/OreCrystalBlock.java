package yesman.epicfight.world.level.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Low-poly vanilla-like MMO Crystal Ore Rock node block (size: 0 = 1x1, 1 = 2x2, 2 = 3x3).
 * Places flush against any clicked surface (floor, ceiling, or wall) like a log/amethyst cluster,
 * and rotates 0/90/180/270° around the normal axis when placed on floors or ceilings.
 */
public class OreCrystalBlock extends DirectionalBlock {
    public static final MapCodec<OreCrystalBlock> CODEC = RecordCodecBuilder.mapCodec(instance ->
        instance.group(
            Codec.INT.fieldOf("size").forGetter(b -> b.size),
            propertiesCodec()
        ).apply(instance, OreCrystalBlock::new)
    );

    public static final IntegerProperty SPIN = IntegerProperty.create("spin", 0, 3);

    // 1x1 small
    private static final VoxelShape SMALL_UP    = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 15.0D, 14.0D);
    private static final VoxelShape SMALL_DOWN  = Block.box(2.0D, 1.0D, 2.0D, 14.0D, 16.0D, 14.0D);
    private static final VoxelShape SMALL_NORTH = Block.box(2.0D, 2.0D, 1.0D, 14.0D, 14.0D, 16.0D);
    private static final VoxelShape SMALL_SOUTH = Block.box(2.0D, 2.0D, 0.0D, 14.0D, 14.0D, 15.0D);
    private static final VoxelShape SMALL_EAST  = Block.box(0.0D, 2.0D, 2.0D, 15.0D, 14.0D, 14.0D);
    private static final VoxelShape SMALL_WEST  = Block.box(1.0D, 2.0D, 2.0D, 16.0D, 14.0D, 14.0D);

    // 2x2 large
    private static final VoxelShape LARGE_UP    = Block.box(-4.0D, 0.0D, -4.0D, 20.0D, 24.0D, 20.0D);
    private static final VoxelShape LARGE_DOWN  = Block.box(-4.0D, -8.0D, -4.0D, 20.0D, 16.0D, 20.0D);
    private static final VoxelShape LARGE_NORTH = Block.box(-4.0D, -4.0D, -8.0D, 20.0D, 20.0D, 16.0D);
    private static final VoxelShape LARGE_SOUTH = Block.box(-4.0D, -4.0D, 0.0D, 20.0D, 20.0D, 24.0D);
    private static final VoxelShape LARGE_EAST  = Block.box(0.0D, -4.0D, -4.0D, 24.0D, 20.0D, 20.0D);
    private static final VoxelShape LARGE_WEST  = Block.box(-8.0D, -4.0D, -4.0D, 16.0D, 20.0D, 20.0D);

    // 3x3 huge
    private static final VoxelShape HUGE_UP    = Block.box(-10.0D, 0.0D, -10.0D, 26.0D, 30.0D, 26.0D);
    private static final VoxelShape HUGE_DOWN  = Block.box(-10.0D, -14.0D, -10.0D, 26.0D, 16.0D, 26.0D);
    private static final VoxelShape HUGE_NORTH = Block.box(-10.0D, -10.0D, -14.0D, 26.0D, 26.0D, 16.0D);
    private static final VoxelShape HUGE_SOUTH = Block.box(-10.0D, -10.0D, 0.0D, 26.0D, 26.0D, 30.0D);
    private static final VoxelShape HUGE_EAST  = Block.box(0.0D, -10.0D, -10.0D, 30.0D, 26.0D, 26.0D);
    private static final VoxelShape HUGE_WEST  = Block.box(-14.0D, -10.0D, -10.0D, 16.0D, 26.0D, 26.0D);

    private static final VoxelShape CORE_COLLIDE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D);

    private final int size;

    public OreCrystalBlock(int size, Properties properties) {
        super(properties);
        this.size = size;
        this.registerDefaultState(this.stateDefinition.any()
            .setValue(FACING, Direction.UP)
            .setValue(SPIN, 0));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SPIN);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        int spin = face.getAxis().isVertical()
            ? context.getHorizontalDirection().getOpposite().get2DDataValue()
            : 0;
        return this.defaultBlockState()
            .setValue(FACING, face)
            .setValue(SPIN, spin);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        Direction facing = state.getValue(FACING);
        if (facing.getAxis().isVertical()) {
            int nextSpin = (state.getValue(SPIN) + rotation.ordinal()) & 3;
            return state.setValue(SPIN, nextSpin);
        }
        return state.setValue(FACING, rotation.rotate(facing));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        if (this.size == 2) {
            return switch (f) {
                case UP -> HUGE_UP;
                case DOWN -> HUGE_DOWN;
                case NORTH -> HUGE_NORTH;
                case SOUTH -> HUGE_SOUTH;
                case EAST -> HUGE_EAST;
                case WEST -> HUGE_WEST;
            };
        }
        if (this.size == 1) {
            return switch (f) {
                case UP -> LARGE_UP;
                case DOWN -> LARGE_DOWN;
                case NORTH -> LARGE_NORTH;
                case SOUTH -> LARGE_SOUTH;
                case EAST -> LARGE_EAST;
                case WEST -> LARGE_WEST;
            };
        }
        return switch (f) {
            case UP -> SMALL_UP;
            case DOWN -> SMALL_DOWN;
            case NORTH -> SMALL_NORTH;
            case SOUTH -> SMALL_SOUTH;
            case EAST -> SMALL_EAST;
            case WEST -> SMALL_WEST;
        };
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return this.size > 0 ? CORE_COLLIDE : this.getShape(state, level, pos, context);
    }
}
