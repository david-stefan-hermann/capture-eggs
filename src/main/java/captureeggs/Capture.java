package captureeggs;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.storage.TagValueOutput;

import java.util.List;
import java.util.Optional;

/**
 * What happens when a capture egg hits an entity: the mob becomes its vanilla spawn egg, which carries everything the
 * mob saves (name, health, variant, owner, trades, inventory, ...). Placing the egg spawns the same mob again
 * ({@link CaughtMob}).
 */
public final class Capture {
    /**
     * Saved data that belongs to the place and moment of the capture, not to the mob. A spawn egg loads its data over
     * the new mob, so a kept {@code Pos} would put the mob back where it was caught.
     */
    private static final List<String> PLACE_KEYS = List.of("Pos", "Motion", "Rotation", "UUID", "fall_distance",
            "Fire", "OnGround", "PortalCooldown", "TicksFrozen", "Passengers", "leash");

    /** How a hit ends. Only {@link #ESCAPED} and {@link #CAUGHT} use the egg up; the others drop it again. */
    public enum Result {
        CAUGHT, ESCAPED, NOT_A_MOB, UNCATCHABLE, NEEDS_ULTRA, NOT_YOURS, TOO_HEALTHY;

        public boolean usesEgg() {
            return this == CAUGHT || this == ESCAPED;
        }
    }

    private Capture() {
    }

    /**
     * Catches {@code target} if the rules allow it and the chance roll succeeds; {@code thrower} may be null (a
     * dispenser). An ultra capture egg also catches bosses.
     */
    public static Result tryCapture(ServerLevel level, Entity target, Entity thrower, boolean ultra) {
        if (target instanceof EnderDragonPart part) { // an egg hits the dragon's head, body or wings, never the dragon
            target = part.parentMob;
        }
        Result result = check(target, thrower, ultra);
        int chance = result == Result.CAUGHT ? chance((Mob) target, ultra) : 0;
        if (result == Result.CAUGHT && level.getRandom().nextInt(100) >= chance) {
            result = Result.ESCAPED;
        }
        if (result == Result.CAUGHT) {
            ItemStack egg = spawnEgg((Mob) target).orElseThrow();
            catchMob(level, (Mob) target, egg);
        } else if (result == Result.ESCAPED) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_BREAK.value(),
                    SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        if (thrower instanceof Player player && result != Result.CAUGHT && result != Result.NOT_A_MOB) {
            player.sendOverlayMessage(message(result, target, chance));
        }
        return result;
    }

    /**
     * Percent chance that a hit catches {@code mob}: with a capture egg {@code captureChance}, halved for every
     * {@code halfChanceHealth} health points the mob has left, so a chicken is nearly always caught, a zombie less
     * often and a hurt mob more easily; with an ultra capture egg {@code ultraCaptureChance}.
     */
    public static int chance(LivingEntity mob, boolean ultra) {
        return ultra ? Config.get().ultraCaptureChance() : chance(mob.getHealth());
    }

    /** The capture egg's chance against a mob with {@code health} health points left. */
    public static int chance(float health) {
        Config.Values config = Config.get();
        return (int) Math.round(config.captureChance() * Math.pow(0.5, Math.max(health, 0) / config.halfChanceHealth()));
    }

    /** Whether the rules let {@code target} be caught, leaving out the chance. */
    public static Result check(Entity target, Entity thrower, boolean ultra) {
        if (!(target instanceof Mob mob) || !mob.isAlive()) {
            return Result.NOT_A_MOB;
        }
        if (SpawnEggItem.byId(mob.getType()).isEmpty()) {
            return Result.UNCATCHABLE;
        }
        if (!ultra && mob.getType().builtInRegistryHolder().is(CaptureEggs.UNCATCHABLE)) {
            return Result.NEEDS_ULTRA;
        }
        if (Config.get().ownerOnly() && mob instanceof OwnableEntity pet && pet.getOwnerReference() != null
                && !(thrower instanceof LivingEntity owner && pet.getOwnerReference().matches(owner))) {
            return Result.NOT_YOURS;
        }
        if (mob.getHealth() * 100 > mob.getMaxHealth() * Config.get().maxHealthPercent() + 0.001f) {
            return Result.TOO_HEALTHY;
        }
        return Result.CAUGHT;
    }

    /** The vanilla spawn egg of the mob's type, holding the mob; empty if the type has no spawn egg. */
    public static Optional<ItemStack> spawnEgg(Mob mob) {
        Optional<Holder<Item>> item = SpawnEggItem.byId(mob.getType());
        if (item.isEmpty()) {
            return Optional.empty();
        }
        mob.setPersistenceRequired(); // a caught zombie set free again stays
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, mob.registryAccess());
        mob.saveWithoutId(out);
        CompoundTag tag = out.buildResult();
        PLACE_KEYS.forEach(tag::remove);
        ItemStack egg = new ItemStack(item.get());
        EntityType<?> type = mob.getType();
        egg.set(DataComponents.ENTITY_DATA, TypedEntityData.of(type, tag));
        Component name = mob.hasCustomName()
                ? Component.translatable("item.captureeggs.spawn_egg.named", mob.getCustomName(), type.getDescription())
                : type.getDescription();
        egg.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable(CaughtMob.HOLDS,
                name).withStyle(ChatFormatting.GRAY).withStyle(s -> s.withItalic(false)))));
        return Optional.of(egg);
    }

    private static void catchMob(ServerLevel level, Mob mob, ItemStack egg) {
        if (mob instanceof Leashable leashable && leashable.isLeashed()) {
            leashable.dropLeash(); // the lead drops, as when the mob dies
        }
        mob.ejectPassengers();
        mob.stopRiding();
        if (mob instanceof EnderDragon dragon && dragon.getDragonFight() != null) {
            dragon.getDragonFight().setDragonKilled(dragon); // caught counts as beaten: exit portal and dragon egg
        }
        level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(), 12,
                mob.getBbWidth() / 2, mob.getBbHeight() / 3, mob.getBbWidth() / 2, 0.02);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CHICKEN_EGG, SoundSource.PLAYERS, 1.0f,
                1.4f);
        mob.spawnAtLocation(level, egg, mob.getBbHeight() / 2);
        mob.discard();
    }

    private static Component message(Result result, Entity target, int chance) {
        String key = "message.captureeggs." + result.name().toLowerCase(java.util.Locale.ROOT);
        return switch (result) {
            case TOO_HEALTHY -> Component.translatable(key, target.getDisplayName(), Config.get().maxHealthPercent());
            case ESCAPED -> Component.translatable(key, target.getDisplayName(), chance);
            default -> Component.translatable(key, target.getDisplayName());
        };
    }
}
