package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.network.server.SPSkillTreeSync;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;

import java.util.ArrayList;
import java.util.Set;

/**
 * Resets a player's Passive Skill Tree and refunds all allocated skill points.
 * Consumes one {@code passive_reset_scroll} unless the player is in Creative mode.
 */
public record CPResetSkillTree() implements ManagedCustomPacketPayload {
    public static final CPResetSkillTree INSTANCE = new CPResetSkillTree();
    public static final StreamCodec<ByteBuf, CPResetSkillTree> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_RESET_SKILL_TREE;
    }

    public void handle(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer serverPlayer)) {
            return;
        }
        Set<String> allocated = PlayerSkillTreeData.getAllocatedNodes(serverPlayer);
        int refund = PlayerSkillTreeData.getSpentPoints(allocated);
        if (refund <= 0) {
            serverPlayer.sendSystemMessage(
                    Component.literal("No passive nodes are allocated to reset.").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }

        if (!serverPlayer.isCreative()) {
            if (!consumeScroll(serverPlayer)) {
                serverPlayer.sendSystemMessage(
                        Component.literal("You need a Passive Reset Scroll.").withStyle(ChatFormatting.RED),
                        true
                );
                return;
            }
        }

        PlayerSkillTreeData.reset(serverPlayer);
        serverPlayer.level().playSound(
                null,
                serverPlayer.blockPosition(),
                SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS,
                1.0F,
                0.9F
        );
        serverPlayer.level().playSound(
                null,
                serverPlayer.blockPosition(),
                SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS,
                0.85F,
                1.2F
        );
        serverPlayer.sendSystemMessage(
                Component.literal("Passive Skill Tree reset! Refunded " + refund + " Skill Point" + (refund == 1 ? "" : "s") + ".")
                        .withStyle(ChatFormatting.AQUA),
                true
        );

        EpicFightNetworkManager.sendToPlayer(
                new SPSkillTreeSync(
                        PlayerSkillTreeData.getSkillPoints(serverPlayer),
                        new ArrayList<>(PlayerSkillTreeData.getAllocatedNodes(serverPlayer))
                ),
                serverPlayer
        );
    }

    private static boolean consumeScroll(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(EpicFightItems.PASSIVE_RESET_SCROLL.get())) {
                stack.shrink(1);
                player.inventoryMenu.broadcastChanges();
                if (player.containerMenu != player.inventoryMenu) {
                    player.containerMenu.broadcastChanges();
                }
                return true;
            }
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(EpicFightItems.PASSIVE_RESET_SCROLL.get())) {
                stack.shrink(1);
                player.inventoryMenu.broadcastChanges();
                if (player.containerMenu != player.inventoryMenu) {
                    player.containerMenu.broadcastChanges();
                }
                return true;
            }
        }
        return false;
    }
}
