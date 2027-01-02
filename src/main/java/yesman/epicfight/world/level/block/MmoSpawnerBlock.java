package yesman.epicfight.world.level.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPOpenMmoSpawner;
import yesman.epicfight.registry.entries.EpicFightBlockEntities;
import yesman.epicfight.world.level.block.entity.MmoSpawnerBlockEntity;

/**
 * Invisible MMO Mob Spawner block visible and interactive ONLY to admins (OP >= 2 or Creative).
 * Normal players see nothing, walk straight through it, and cannot break or interact with it.
 */
public class MmoSpawnerBlock extends BaseEntityBlock {
    public static final MapCodec<MmoSpawnerBlock> CODEC = simpleCodec(MmoSpawnerBlock::new);

    public MmoSpawnerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        // Always invisible in vanilla block mesh; admin-only wireframe/rings/label are drawn by MmoSpawnerBlockEntityRenderer
        return RenderShape.INVISIBLE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext ecc && ecc.getEntity() instanceof Player p) {
            if (canView(p)) {
                return Shapes.block();
            }
        }
        return Shapes.empty();
    }

    /** Visible/targetable/clickable strictly in Creative mode so Survival tests hide spawners even for OP accounts. */
    public static boolean canView(@Nullable Player player) {
        return player != null && player.isCreative();
    }

    /** Server-side admin authorization for spawner packets/edits. */
    public static boolean isAdmin(@Nullable Player player) {
        return player != null && (player.isCreative() || player.hasPermissions(2));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!canView(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            if (level.getBlockEntity(pos) instanceof MmoSpawnerBlockEntity be) {
                EpicFightNetworkManager.sendToPlayer(new SPOpenMmoSpawner(pos, be.buildSyncTag()), sp);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MmoSpawnerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, EpicFightBlockEntities.MMO_SPAWNER.get(), MmoSpawnerBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide()) {
            if (level.getBlockEntity(pos) instanceof MmoSpawnerBlockEntity be) {
                be.clearSpawnedMobs();
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
