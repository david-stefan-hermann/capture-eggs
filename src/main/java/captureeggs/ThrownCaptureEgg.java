package captureeggs;

import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A thrown capture egg or ultra capture egg (told apart by its item). It flies like an egg; a mob it hits is caught
 * ({@link Capture}). An egg that catches nothing (a block, a boss, someone else's pet) drops as an item again, unless
 * a player in creative mode threw it.
 */
public class ThrownCaptureEgg extends ThrowableItemProjectile {
    /** Entity event that shows the break particles on the clients (the egg uses the same). */
    private static final byte BREAK = 3;
    /** Set when a hit used the egg up. */
    private boolean used;

    public ThrownCaptureEgg(EntityType<? extends ThrownCaptureEgg> type, Level level) {
        super(type, level);
    }

    public ThrownCaptureEgg(Level level, LivingEntity owner, ItemStack stack) {
        super(CaptureEggs.CAPTURE_EGG_ENTITY, owner, level, stack);
    }

    public ThrownCaptureEgg(Level level, double x, double y, double z, ItemStack stack) {
        super(CaptureEggs.CAPTURE_EGG_ENTITY, x, y, z, level, stack);
    }

    @Override
    protected Item getDefaultItem() {
        return CaptureEggs.CAPTURE_EGG;
    }

    @Override
    public void handleEntityEvent(byte event) {
        if (event != BREAK) {
            super.handleEntityEvent(event);
            return;
        }
        ItemStack stack = getItem().isEmpty() ? new ItemStack(getDefaultItem()) : getItem();
        ItemParticleOption particle = new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(stack));
        for (int i = 0; i < 8; i++) {
            level().addParticle(particle, getX(), getY(), getZ(), 0.0, 0.0, 0.0);
        }
    }

    /** A breeze turns every thrown thing away, except these eggs; anything else it deflects as before. */
    @Override
    protected ProjectileDeflection hitTargetOrDeflectSelf(HitResult hit) {
        if (hit instanceof EntityHitResult target && target.getEntity() instanceof Breeze) {
            onHit(hit);
            return ProjectileDeflection.NONE;
        }
        return super.hitTargetOrDeflectSelf(hit);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            used = Capture.tryCapture(server, hit.getEntity(), getOwner(), getItem().is(CaptureEggs.ULTRA_CAPTURE_EGG))
                    .usesEgg();
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level() instanceof ServerLevel server) {
            if (used) {
                server.broadcastEntityEvent(this, BREAK);
            } else if (!(getOwner() instanceof Player player && player.isCreative())) {
                ItemStack back = getItem().isEmpty() ? new ItemStack(getDefaultItem()) : getItem().copyWithCount(1);
                spawnAtLocation(server, back);
            }
            discard();
        }
    }

    /** Whether the last hit used the egg up (for the self-test). */
    boolean used() {
        return used;
    }
}
