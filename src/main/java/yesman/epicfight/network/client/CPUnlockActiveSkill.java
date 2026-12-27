package yesman.epicfight.network.client;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.activeskill.ActiveSkillEvents;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;

public record CPUnlockActiveSkill(String skillId) implements ManagedCustomPacketPayload {
    public static final StreamCodec<ByteBuf, CPUnlockActiveSkill> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,
            CPUnlockActiveSkill::skillId,
            CPUnlockActiveSkill::new
    );

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.SERVER_BOUND_UNLOCK_ACTIVE_SKILL;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (PlayerActiveSkillData.unlockOrUpgradeSkill(player, this.skillId)) {
                int newLvl = PlayerActiveSkillData.getSkillLevel(player, this.skillId);
                player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.75F, 1.05F + newLvl * 0.12F);
                ActiveSkillEvents.sync(player);
            }
        });
    }
}
