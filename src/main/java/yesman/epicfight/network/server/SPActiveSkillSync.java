package yesman.epicfight.network.server;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yesman.epicfight.network.ManagedCustomPacketPayload;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record SPActiveSkillSync(
        int points,
        float mana,
        float maxMana,
        List<String> unlocked,
        Map<String, Integer> levels,
        List<String> slots,
        List<Integer> cooldowns,
        List<Integer> maxCooldowns,
        List<Integer> charges
) implements ManagedCustomPacketPayload {
    private static final StreamCodec<ByteBuf, Map<String, Integer>> LEVELS_CODEC =
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT);

    public static final StreamCodec<ByteBuf, SPActiveSkillSync> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SPActiveSkillSync decode(ByteBuf buf) {
            return new SPActiveSkillSync(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).decode(buf),
                    LEVELS_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).decode(buf),
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).decode(buf),
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).decode(buf),
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).decode(buf)
            );
        }

        @Override
        public void encode(ByteBuf buf, SPActiveSkillSync v) {
            ByteBufCodecs.VAR_INT.encode(buf, v.points);
            ByteBufCodecs.FLOAT.encode(buf, v.mana);
            ByteBufCodecs.FLOAT.encode(buf, v.maxMana);
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).encode(buf, v.unlocked);
            LEVELS_CODEC.encode(buf, v.levels);
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).encode(buf, v.slots);
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).encode(buf, v.cooldowns);
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).encode(buf, v.maxCooldowns);
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).encode(buf, v.charges);
        }
    };

    @Override
    public CustomPacketPayload.Type<?> type() {
        return ManagedCustomPacketPayload.CLIENT_BOUND_ACTIVE_SKILL_SYNC;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() ->
                PlayerActiveSkillData.updateClient(
                        this.points,
                        this.mana,
                        this.maxMana,
                        this.unlocked,
                        this.levels,
                        this.slots,
                        this.cooldowns,
                        this.maxCooldowns,
                        this.charges
                )
        );
    }
}
