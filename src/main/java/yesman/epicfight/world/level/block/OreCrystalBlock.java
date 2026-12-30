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
 * Decorative & mineable MMO Crystal Ore Rock node block (1x1 small & 2x2 large).
 * Places flush against any clicked surface (floor, ceiling, or wall) like an amethyst cluster/log,
 * and rotates 0/90/180/270° around the normal axis when placed on floors or ceilings.
 */
public class OreCrystalBlock extends DirectionalBlock {
    public static final MapCodec<OreCrystalBlock> CODEC = RecordCodecBuilder.mapCodec(instance ->
        instance.group(
            Codec.BOOL.fieldOf("large").forGetter(b -> b.large),
            propertiesCodec()
        ).apply(instance, OreCrystalBlock::new)
    );

    public static final IntegerProperty SPIN = IntegerProperty.create("spin", 0, 3);

    private static final VoxelShape SMALL_UP    = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 15.0D, 14.0D);
    private static final VoxelShape SMALL_DOWN  = Block.box(2.0D, 1.0D, 2.0D, 14.0D, 16.0D, 14.0D);
    private static final VoxelShape SMALL_NORTH = Block.box(2.0D, 2.0D, 1.0D, 14.0D, 14.0D, 16.0D);
    private static final VoxelShape SMALL_SOUTH = Block.box(2.0D, 2.0D, 0.0D, 14.0D, 14.0D, 15.0D);
    private static final VoxelShape SMALL_EAST  = Block.box(0.0D, 2.0D, 2.0D, 15.0D, 14.0D, 14.0D);
    private static final VoxelShape SMALL_WEST  = Block.box(1.0D, 2.0D, 2.0D, 16.0D, 14.0D, 14.0D);

    // Large 2x2 crystal cluster: generous selection hitbox while keeping collision safe inside 1x1x1.5 bounds
    private static final VoxelShape LARGE_SELECT_UP    = Block.box(-4.0D, 0.0D, -4.0D, 20.0D, 24.0D, 20.0D);
    private static final VoxelShape LARGE_SELECT_DOWN  = Block.box(-4.0D, -8.0D, -4.0D, 20.0D, 16.0D, 20.0D);
    private static final VoxelShape LARGE_SELECT_NORTH = Block.box(-4.0D, -4.0D, -8.0D, 20.0D, 20.0D, 16.0D);
    private static final VoxelShape LARGE_SELECT_SOUTH = Block.box(-4.0D, -4.0D, 0.0D, 20.0D, 20.0D, 24.0D);
    private static final VoxelShape LARGE_SELECT_EAST  = Block.box(0.0D, -4.0D, -4.0D, 24.0D, 20.0D, 20.0D);
    private static final VoxelShape LARGE_SELECT_WEST  = Block.box(-8.0D, -4.0D, -4.0D, 16.0D, 20.0D, 20.0D);
    private static final VoxelShape LARGE_COLLIDE      = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D);

    private final boolean large;

    public OreCrystalBlock(boolean large, Properties properties) {
        super(properties);
        this.large = large;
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
        if (this.large) {
            return switch (f) {
                case UP -> LARGE_SELECT_UP;
                case DOWN -> LARGE_SELECT_DOWN;
                case NORTH -> LARGE_SELECT_NORTH;
                case SOUTH -> LARGE_SELECT_SOUTH;
                case EAST -> LARGE_SELECT_EAST;
                case WEST -> LARGE_SELECT_WEST;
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
        return this.large ? LARGE_COLLIDE : this.getShape(state, level, pos, context);
    }
}
