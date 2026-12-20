package yesman.epicfight.world.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Invisible mod-native solid body for Bell of Absolution. */
public final class BellCollisionEntity extends Entity {
    public BellCollisionEntity(EntityType<? extends BellCollisionEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
    }

    @Override
    public boolean canBeCollidedWith() {
        return this.isAlive();
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    @Override
    public void push(Entity entity) {
        // The body blocks movement but never moves away from the Bell.
    }

    @Override
    public void push(double x, double y, double z) {
        // Keep the collision body anchored at the Bell center.
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(Vec3.ZERO);
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
