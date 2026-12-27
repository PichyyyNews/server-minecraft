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
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.registry.entries.EpicFightItems;
import yesman.epicfight.world.activeskill.ActiveSkillEvents;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;

/**
 * Resets a player's Active Skills (levels, unlocks, hotbar bindings, cooldowns)
 * and refunds all spent Active Skill Points.
 * Consumes one {@code skill_reset_scroll} unless the player is in Creative mode.
 */
public record CPResetActiveSkills() implements ManagedCustomPacketPayload {
    public static final CPResetActiveSkills INSTANCE = new CPResetActiveSkills();
    public static final StreamCodec<ByteBuf, CPResetActiveSkills> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_RESET_ACTIVE_SKILLS;
    }

    public void handle(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer serverPlayer)) {
            return;
        }
        int refund = PlayerActiveSkillData.getSpentPoints(serverPlayer);
        if (refund <= 0) {
            serverPlayer.sendSystemMessage(
                    Component.literal("No active skills are unlocked to reset.").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }

        if (!serverPlayer.isCreative()) {
            if (!consumeScroll(serverPlayer)) {
                serverPlayer.sendSystemMessage(
                        Component.literal("You need a Skill Reset Scroll.").withStyle(ChatFormatting.RED),
                        true
                );
                return;
            }
        }

        int refunded = PlayerActiveSkillData.resetAllSkills(serverPlayer);
        serverPlayer.level().playSound(
                null,
                serverPlayer.blockPosition(),
                SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS,
                1.0F,
                1.05F
        );
        serverPlayer.level().playSound(
                null,
                serverPlayer.blockPosition(),
                SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS,
                0.85F,
                1.25F
        );
        serverPlayer.sendSystemMessage(
                Component.literal("Active Skills reset! Refunded " + refunded + " Active Skill Point" + (refunded == 1 ? "" : "s") + ".")
                        .withStyle(ChatFormatting.GOLD),
                true
        );

        ActiveSkillEvents.sync(serverPlayer);
    }

    private static boolean consumeScroll(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(EpicFightItems.SKILL_RESET_SCROLL.get())) {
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
            if (stack.is(EpicFightItems.SKILL_RESET_SCROLL.get())) {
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
