package captureeggs;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PostSpawnProcessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Lets a caught mob out of its spawn egg. Vanilla first rolls a new mob (held item, armour, riders, baby or not, ...)
 * and then loads the egg's data over it, so whatever the caught mob did <em>not</em> have stays as rolled. A processor
 * wrapped in this record tells {@link captureeggs.mixin.EntityTypeMixin} to leave the rolling out.
 */
public record CaughtMob<T extends Entity>(PostSpawnProcessor<T> load) implements PostSpawnProcessor<T> {
    /** The lore line of an egg that holds a mob; every version of the mod has written it, so old eggs count too. */
    static final String HOLDS = "item.captureeggs.spawn_egg.holds";

    @Override
    public void apply(T entity) {
        load.apply(entity);
    }

    /** Whether {@code stack} is a spawn egg holding a caught mob, not a plain one. */
    public static boolean isIn(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        return lore != null && stack.has(DataComponents.ENTITY_DATA) && lore.lines().stream()
                .anyMatch(line -> line.getContents() instanceof TranslatableContents text && text.getKey().equals(HOLDS));
    }

    /**
     * Releases the mob in {@code stack} where {@code clicked}, a mob of the same kind, stands. Returns whether it
     * appeared; if not (monsters in peaceful difficulty), the egg is kept.
     */
    public static boolean release(ServerLevel level, Player player, Mob clicked, ItemStack stack) {
        EntityType<?> type = clicked.getType();
        Entity mob = type.create(level, new CaughtMob<>(EntityType.createDefaultStackConfig(level, stack, player)),
                clicked.blockPosition(), EntitySpawnReason.SPAWN_ITEM_USE, false, false);
        if (mob == null) {
            return false;
        }
        mob.snapTo(clicked.getX(), clicked.getY(), clicked.getZ(), mob.getYRot(), mob.getXRot());
        level.addFreshEntityWithPassengers(mob);
        if (mob instanceof Mob released) {
            released.playAmbientSound();
        }
        stack.consume(1, player);
        return true;
    }
}
