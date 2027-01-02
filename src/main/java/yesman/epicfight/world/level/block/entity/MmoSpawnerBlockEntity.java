package yesman.epicfight.world.level.block.entity;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.registry.entries.EpicFightBlockEntities;
import yesman.epicfight.world.entity.ArmedSkeletonEntity;
import yesman.epicfight.world.entity.HytaleSkeletonZombieEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MmoSpawnerBlockEntity extends BlockEntity {
    public record SpawnEntry(String entityId, int weight, int count) {
        public SpawnEntry {
            weight = Math.max(1, Math.min(1000, weight));
            count = Math.max(0, Math.min(50, count));
        }
        public SpawnEntry(String entityId, int weight) {
            this(entityId, weight, 0);
        }
    }

    // Configurable MMO settings
    private boolean enabled = true;
    private double spawnRadius = 6.0D;
    private double leashRadius = 20.0D;
    private double activationRange = 48.0D;
    private int respawnSeconds = 15;
    private int maxAlive = 3;
    private int minLevel = 1;
    private int maxLevel = 5;
    private final List<SpawnEntry> entries = new ArrayList<>();

    // Server-side live state
    private final List<UUID> spawnedUuids = new ArrayList<>();
    private int respawnTimerTicks = 40; // 2s grace on fresh placement
    private int tickCounter = 0;

    // Synced display snapshot for client admin renderer/GUI
    private int syncedAliveCount = 0;
    private int syncedRespawnTicks = 40;

    public MmoSpawnerBlockEntity(BlockPos pos, BlockState state) {
        super(EpicFightBlockEntities.MMO_SPAWNER.get(), pos, state);
        loadDefaultSkeletonPreset();
    }

    public void loadDefaultSkeletonPreset() {
        this.entries.clear();
        this.entries.add(new SpawnEntry("epicfight:hytale_skeleton_zombie", 30));
        this.entries.add(new SpawnEntry("epicfight:skeleton_fighter", 25));
        this.entries.add(new SpawnEntry("epicfight:skeleton_greatsword", 12));
        this.entries.add(new SpawnEntry("epicfight:skeleton_shield", 15));
        this.entries.add(new SpawnEntry("epicfight:skeleton_archer", 15));
        this.entries.add(new SpawnEntry("epicfight:skeleton_mage", 8));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MmoSpawnerBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        be.tickCounter++;

        // Every 10 ticks: prune dead mobs & enforce leash / pull-back distance
        if (be.tickCounter % 10 == 0) {
            be.maintainSpawnedMobs(sl);
        }

        // Countdown & spawn new mobs (only if enabled, pool non-empty, and a player is nearby)
        int cap = be.getEffectiveMaxAlive();
        if (be.enabled && !be.entries.isEmpty() && be.spawnedUuids.size() < cap) {
            if (be.tickCounter % 20 == 0 && !be.hasNearbyPlayer(sl)) {
                return;
            }
            if (be.hasNearbyPlayerCached(sl)) {
                if (be.respawnTimerTicks > 0) {
                    be.respawnTimerTicks--;
                }
                if (be.respawnTimerTicks <= 0) {
                    boolean spawned = be.spawnOneMob(sl);
                    be.respawnTimerTicks = spawned ? be.respawnSeconds * 20 : 40;
                    be.pushSyncIfChanged(sl);
                }
            }
        } else if (be.spawnedUuids.size() >= cap) {
            be.respawnTimerTicks = be.respawnSeconds * 20;
        }

        // Periodic sync every 20 ticks so admin overlay shows live alive count & countdown
        if (be.tickCounter % 20 == 0) {
            be.pushSyncIfChanged(sl);
        }
    }

    private boolean lastNearbyPlayer = false;
    private int nearbyCheckTimer = 0;

    private boolean hasNearbyPlayerCached(ServerLevel sl) {
        if (--this.nearbyCheckTimer <= 0) {
            this.nearbyCheckTimer = 20;
            this.lastNearbyPlayer = hasNearbyPlayer(sl);
        }
        return this.lastNearbyPlayer;
    }

    private boolean hasNearbyPlayer(ServerLevel sl) {
        double cx = this.worldPosition.getX() + 0.5D;
        double cy = this.worldPosition.getY() + 0.5D;
        double cz = this.worldPosition.getZ() + 0.5D;
        double rangeSq = this.activationRange * this.activationRange;
        for (ServerPlayer sp : sl.players()) {
            if (!sp.isSpectator() && sp.distanceToSqr(cx, cy, cz) <= rangeSq) {
                return true;
            }
        }
        return false;
    }

    private void maintainSpawnedMobs(ServerLevel sl) {
        double cx = this.worldPosition.getX() + 0.5D;
        double cy = this.worldPosition.getY() + 0.5D;
        double cz = this.worldPosition.getZ() + 0.5D;
        double leashSq = this.leashRadius * this.leashRadius;
        double hardTeleportDist = this.leashRadius + 10.0D;
        double hardSq = hardTeleportDist * hardTeleportDist;
        boolean changed = false;

        var it = this.spawnedUuids.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            Entity e = sl.getEntity(id);
            if (e == null || !e.isAlive()) {
                it.remove();
                changed = true;
                continue;
            }
            if (!(e instanceof Mob mob)) continue;

            double dx = mob.getX() - cx;
            double dz = mob.getZ() - cz;
            double horizSq = dx * dx + dz * dz;
            double dy = Math.abs(mob.getY() - cy);

            if (horizSq > hardSq || dy > 16.0D) {
                pullMobToHome(sl, mob, true);
            } else if (horizSq > leashSq) {
                mob.setTarget(null);
                mob.setLastHurtByMob(null);
                mob.getNavigation().moveTo(cx, cy, cz, 1.35D);
            }
        }

        if (changed) {
            setChanged();
            // If we just dropped from full to not-full, start timer smoothly
            int cap = getEffectiveMaxAlive();
            if (this.spawnedUuids.size() == cap - 1 && this.respawnTimerTicks > this.respawnSeconds * 20) {
                this.respawnTimerTicks = this.respawnSeconds * 20;
            }
        }
    }

    private void pullMobToHome(ServerLevel sl, Mob mob, boolean fullHeal) {
        double[] homePos = findSafeSpawnPos(sl, sl.random, Math.max(1.0D, Math.min(3.5D, this.spawnRadius * 0.5D)));
        mob.setTarget(null);
        mob.setLastHurtByMob(null);
        mob.getNavigation().stop();
        mob.teleportTo(homePos[0], homePos[1], homePos[2]);
        mob.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (fullHeal) {
            mob.setHealth(mob.getMaxHealth());
        }
        sl.sendParticles(ParticleTypes.PORTAL, homePos[0], homePos[1] + 0.8D, homePos[2], 12, 0.3D, 0.5D, 0.3D, 0.08D);
    }

    public int recallAllMobs() {
        if (!(this.level instanceof ServerLevel sl)) return 0;
        int recalled = 0;
        var it = this.spawnedUuids.iterator();
        while (it.hasNext()) {
            Entity e = sl.getEntity(it.next());
            if (e == null || !e.isAlive()) {
                it.remove();
                continue;
            }
            if (e instanceof Mob mob) {
                pullMobToHome(sl, mob, true);
                recalled++;
            }
        }
        setChanged();
        pushSyncIfChanged(sl);
        return recalled;
    }

    public int clearSpawnedMobs() {
        if (!(this.level instanceof ServerLevel sl)) return 0;
        int cleared = 0;
        for (UUID id : this.spawnedUuids) {
            Entity e = sl.getEntity(id);
            if (e != null && e.isAlive()) {
                sl.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY() + 0.8D, e.getZ(), 8, 0.3D, 0.4D, 0.3D, 0.02D);
                e.discard();
                cleared++;
            }
        }
        this.spawnedUuids.clear();
        this.respawnTimerTicks = this.respawnSeconds * 20;
        setChanged();
        pushSyncIfChanged(sl);
        return cleared;
    }

    public boolean forceSpawnOne() {
        if (!(this.level instanceof ServerLevel sl)) return false;
        maintainSpawnedMobs(sl);
        boolean ok = spawnOneMob(sl);
        setChanged();
        pushSyncIfChanged(sl);
        return ok;
    }

    public int getEffectiveMaxAlive() {
        int quotaSum = 0;
        boolean hasAuto = false;
        for (SpawnEntry e : this.entries) {
            if (e.count() > 0) quotaSum += e.count();
            else hasAuto = true;
        }
        if (hasAuto) return Math.max(this.maxAlive, quotaSum);
        return quotaSum > 0 ? quotaSum : this.maxAlive;
    }

    private boolean spawnOneMob(ServerLevel sl) {
        SpawnEntry chosen = pickNextEntry(sl);
        if (chosen == null) return false;
        ResourceLocation id = ResourceLocation.tryParse(chosen.entityId());
        if (id == null) return false;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null) return false;

        Entity created = type.create(sl);
        if (!(created instanceof Mob mob)) return false;

        double[] pos = findSafeSpawnPos(sl, sl.random, this.spawnRadius);
        float yaw = sl.random.nextFloat() * 360.0F;
        mob.moveTo(pos[0], pos[1], pos[2], yaw, 0.0F);
        mob.setPersistenceRequired();

        int lo = Math.min(this.minLevel, this.maxLevel);
        int hi = Math.max(this.minLevel, this.maxLevel);
        int lvl = lo + sl.random.nextInt(Math.max(1, hi - lo + 1));
        applyMobLevel(mob, lvl);

        sl.addFreshEntity(mob);
        if (mob instanceof HytaleSkeletonZombieEntity z) {
            z.startAction(HytaleSkeletonZombieEntity.ACTION_SPAWN, 48);
        }
        this.spawnedUuids.add(mob.getUUID());
        sl.sendParticles(ParticleTypes.SOUL, pos[0], pos[1] + 0.5D, pos[2], 10, 0.3D, 0.45D, 0.3D, 0.04D);
        setChanged();
        return true;
    }

    private void applyMobLevel(Mob mob, int level) {
        if (mob instanceof ArmedSkeletonEntity as) {
            as.setMmoLevel(level);
            return;
        }
        if (mob instanceof HytaleSkeletonZombieEntity hz) {
            hz.setMmoLevel(level);
            return;
        }
        // Generic scaling for any other mob type picked in the spawner pool
        double mult = 1.0D + Math.max(0, level - 1) * 0.10D;
        AttributeInstance hp = mob.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) {
            double newMax = Math.round(hp.getBaseValue() * mult);
            hp.setBaseValue(newMax);
            mob.setHealth((float) newMax);
        }
        AttributeInstance dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmg != null) {
            dmg.setBaseValue(dmg.getBaseValue() * mult);
        }
        Component base = mob.getType().getDescription();
        mob.setCustomName(Component.literal("[Lv." + level + "] ").withStyle(ChatFormatting.GOLD)
                .append(base.copy().withStyle(ChatFormatting.WHITE)));
    }

    @Nullable
    private SpawnEntry pickNextEntry(ServerLevel sl) {
        // 1) Count live mobs per entityId currently owned by this spawner
        java.util.Map<String, Integer> aliveByType = new java.util.HashMap<>();
        for (UUID id : this.spawnedUuids) {
            Entity e = sl.getEntity(id);
            if (e != null && e.isAlive()) {
                ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
                String keyStr = key.toString();
                aliveByType.put(keyStr, aliveByType.getOrDefault(keyStr, 0) + 1);
            }
        }

        // 2) Prioritize any entry with a fixed quota (count > 0) that hasn't reached its quota yet
        List<SpawnEntry> deficient = new ArrayList<>();
        List<SpawnEntry> autoPool = new ArrayList<>();
        for (SpawnEntry entry : this.entries) {
            if (entry.count() > 0) {
                if (aliveByType.getOrDefault(entry.entityId(), 0) < entry.count()) {
                    deficient.add(entry);
                }
            } else {
                autoPool.add(entry);
            }
        }
        if (!deficient.isEmpty()) {
            return pickWeightedFromList(deficient, sl.random);
        }
        // 3) Fill any remaining slots up to maxAlive from auto (count == 0) weighted pool
        if (!autoPool.isEmpty() && this.spawnedUuids.size() < this.maxAlive) {
            return pickWeightedFromList(autoPool, sl.random);
        }
        return null;
    }

    @Nullable
    private static SpawnEntry pickWeightedFromList(List<SpawnEntry> list, RandomSource rand) {
        if (list.isEmpty()) return null;
        int total = 0;
        for (SpawnEntry e : list) total += Math.max(1, e.weight());
        int roll = rand.nextInt(Math.max(1, total));
        int acc = 0;
        for (SpawnEntry e : list) {
            acc += Math.max(1, e.weight());
            if (roll < acc) return e;
        }
        return list.get(0);
    }

    private double[] findSafeSpawnPos(ServerLevel sl, RandomSource rand, double radius) {
        double cx = this.worldPosition.getX() + 0.5D;
        double cy = this.worldPosition.getY();
        double cz = this.worldPosition.getZ() + 0.5D;

        for (int attempt = 0; attempt < 16; attempt++) {
            double ang = rand.nextDouble() * Math.PI * 2.0D;
            double dist = Math.sqrt(rand.nextDouble()) * Math.max(0.5D, radius);
            double tx = cx + Math.cos(ang) * dist;
            double tz = cz + Math.sin(ang) * dist;
            int bx = Mth.floor(tx);
            int bz = Mth.floor(tz);

            for (int dy = 4; dy >= -5; dy--) {
                BlockPos ground = new BlockPos(bx, Mth.floor(cy) + dy - 1, bz);
                BlockPos feet = ground.above();
                BlockPos head = feet.above();
                boolean solidGround = sl.getBlockState(ground).blocksMotion();
                boolean freeFeet = !sl.getBlockState(feet).blocksMotion();
                boolean freeHead = !sl.getBlockState(head).blocksMotion();
                if (solidGround && freeFeet && freeHead) {
                    return new double[]{tx, feet.getY() + 0.05D, tz};
                }
            }
        }
        return new double[]{cx, cy + 0.25D, cz};
    }

    private void pushSyncIfChanged(ServerLevel sl) {
        int aliveNow = this.spawnedUuids.size();
        int timerSecNow = Math.max(0, (this.respawnTimerTicks + 19) / 20);
        int prevTimerSec = Math.max(0, (this.syncedRespawnTicks + 19) / 20);
        if (aliveNow != this.syncedAliveCount || timerSecNow != prevTimerSec) {
            this.syncedAliveCount = aliveNow;
            this.syncedRespawnTicks = this.respawnTimerTicks;
            sl.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void applyConfigTag(CompoundTag tag) {
        if (tag.contains("Enabled")) this.enabled = tag.getBoolean("Enabled");
        if (tag.contains("SpawnRadius")) this.spawnRadius = Mth.clamp(tag.getDouble("SpawnRadius"), 1.0D, 32.0D);
        if (tag.contains("LeashRadius")) this.leashRadius = Mth.clamp(tag.getDouble("LeashRadius"), Math.max(4.0D, this.spawnRadius + 1.0D), 64.0D);
        if (tag.contains("ActivationRange")) this.activationRange = Mth.clamp(tag.getDouble("ActivationRange"), 12.0D, 96.0D);
        if (tag.contains("RespawnSeconds")) this.respawnSeconds = Mth.clamp(tag.getInt("RespawnSeconds"), 1, 600);
        if (tag.contains("MaxAlive")) this.maxAlive = Mth.clamp(tag.getInt("MaxAlive"), 1, 50);
        if (tag.contains("MinLevel")) this.minLevel = Mth.clamp(tag.getInt("MinLevel"), 1, 100);
        if (tag.contains("MaxLevel")) this.maxLevel = Mth.clamp(tag.getInt("MaxLevel"), 1, 100);
        if (this.maxLevel < this.minLevel) {
            int tmp = this.minLevel;
            this.minLevel = this.maxLevel;
            this.maxLevel = tmp;
        }
        if (tag.contains("Entries", Tag.TAG_LIST)) {
            this.entries.clear();
            ListTag list = tag.getList("Entries", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag et = list.getCompound(i);
                String id = et.getString("Id");
                int w = et.getInt("Weight");
                int c = et.contains("Count") ? et.getInt("Count") : 0;
                if (!id.isEmpty()) {
                    this.entries.add(new SpawnEntry(id, Math.max(1, w), Math.max(0, c)));
                }
            }
        }
        if (this.respawnTimerTicks > this.respawnSeconds * 20) {
            this.respawnTimerTicks = this.respawnSeconds * 20;
        }
        setChanged();
        if (this.level instanceof ServerLevel sl) {
            this.syncedAliveCount = this.spawnedUuids.size();
            this.syncedRespawnTicks = this.respawnTimerTicks;
            sl.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public CompoundTag buildSyncTag() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Enabled", this.enabled);
        tag.putDouble("SpawnRadius", this.spawnRadius);
        tag.putDouble("LeashRadius", this.leashRadius);
        tag.putDouble("ActivationRange", this.activationRange);
        tag.putInt("RespawnSeconds", this.respawnSeconds);
        tag.putInt("MaxAlive", this.maxAlive);
        tag.putInt("MinLevel", this.minLevel);
        tag.putInt("MaxLevel", this.maxLevel);
        tag.putInt("AliveCount", (this.level != null && !this.level.isClientSide()) ? this.spawnedUuids.size() : this.syncedAliveCount);
        tag.putInt("RespawnTimer", (this.level != null && !this.level.isClientSide()) ? this.respawnTimerTicks : this.syncedRespawnTicks);

        ListTag list = new ListTag();
        for (SpawnEntry e : this.entries) {
            CompoundTag et = new CompoundTag();
            et.putString("Id", e.entityId());
            et.putInt("Weight", e.weight());
            et.putInt("Count", e.count());
            list.add(et);
        }
        tag.put("Entries", list);
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.merge(buildSyncTag());
        ListTag uuidList = new ListTag();
        for (UUID id : this.spawnedUuids) {
            uuidList.add(NbtUtils.createUUID(id));
        }
        tag.put("SpawnedMobs", uuidList);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        applyConfigTag(tag);
        if (tag.contains("AliveCount")) this.syncedAliveCount = tag.getInt("AliveCount");
        if (tag.contains("RespawnTimer")) {
            this.respawnTimerTicks = Math.max(0, tag.getInt("RespawnTimer"));
            this.syncedRespawnTicks = this.respawnTimerTicks;
        }
        this.spawnedUuids.clear();
        if (tag.contains("SpawnedMobs", Tag.TAG_LIST)) {
            ListTag uuidList = tag.getList("SpawnedMobs", Tag.TAG_INT_ARRAY);
            for (int i = 0; i < uuidList.size(); i++) {
                this.spawnedUuids.add(NbtUtils.loadUUID(uuidList.get(i)));
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return buildSyncTag();
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // Client-side getters for Renderer & GUI
    public boolean isEnabled() { return this.enabled; }
    public double getSpawnRadius() { return this.spawnRadius; }
    public double getLeashRadius() { return this.leashRadius; }
    public double getActivationRange() { return this.activationRange; }
    public int getRespawnSeconds() { return this.respawnSeconds; }
    public int getMaxAlive() { return this.maxAlive; }
    public int getMinLevel() { return this.minLevel; }
    public int getMaxLevel() { return this.maxLevel; }
    public int getSyncedAliveCount() { return this.syncedAliveCount; }
    public int getSyncedRespawnTicks() { return this.syncedRespawnTicks; }
    public List<SpawnEntry> getEntries() { return this.entries; }
}
