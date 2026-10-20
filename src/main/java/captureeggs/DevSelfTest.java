package captureeggs;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Dev-only check, active with {@code -Dcaptureeggs.selftest} ({@code ./gradlew runServer -PselfTest}): throws capture
 * eggs at mobs on platforms high above spawn, releases the spawn eggs again through vanilla's spawn egg, checks what
 * the mobs kept, the rules (bosses, other players' pets, health), ultra eggs on bosses, the chance, a real throw, a
 * caught egg on a spawner, the recipes and the book's keys, writes run/captureeggs-selftest/summary.txt and stops the server.
 */
final class DevSelfTest {
    private static final String PROPERTY = "captureeggs.selftest";
    private static final int Y = 200;
    /** Platforms, one per chunk, every fourth chunk along x. */
    private static final int SLOTS = 24;
    /** The most ticks to wait for the platforms' chunks to generate and tick (software rendering is slow). */
    private static final int WARM_UP = 20 * 120;
    private static int ticks;
    private static boolean done;

    private final ServerLevel level;
    private final FakePlayer alice, bob;
    private final List<String> lines = new ArrayList<>();
    private int failures, checks, slot;

    private DevSelfTest(ServerLevel level) {
        this.level = level;
        alice = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "alice"));
        bob = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "bob"));
    }

    static void register() {
        if (System.getProperty(PROPERTY) == null) {
            return;
        }
        // the platforms' chunks are force-loaded first; entities in them are only found once the chunks have ticked
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            for (int i = 0; i < SLOTS; i++) {
                server.overworld().setChunkForced(i * 4, 0, true);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (done || ++ticks % 20 != 0) {
                return;
            }
            ServerLevel level = server.overworld();
            boolean ready = true;
            for (int i = 0; i < SLOTS; i++) {
                ready &= level.isPositionEntityTicking(new BlockPos(i * 64 + 8, Y, 4));
            }
            if (ready || ticks >= WARM_UP) {
                done = true;
                run(server);
            }
        });
    }

    private static void run(MinecraftServer server) {
        DevSelfTest test = new DevSelfTest(server.overworld());
        Config.Values defaults = Config.get();
        try {
            test.all(server);
        } catch (RuntimeException e) {
            test.check("no exception", false, e.toString());
            CaptureEggs.LOGGER.error("self-test crashed", e);
        } finally {
            Config.set(defaults);
        }
        test.lines.add(String.format("RESULT: %d checks, %d failures", test.checks, test.failures));
        Path out = FabricLoader.getInstance().getGameDir().resolve("captureeggs-selftest");
        try {
            Files.createDirectories(out);
            Files.write(out.resolve("summary.txt"), test.lines);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        test.lines.forEach(l -> System.out.println("[captureeggs-selftest] " + l));
        server.halt(false);
    }

    /** The default config, but every hit of a capture egg catches: for the checks that are not about the chance. */
    private static Config.Values sure() {
        Config.Values sure = new Config.Values();
        sure.halfChanceHealth = 1e9;
        return sure;
    }

    private void all(MinecraftServer server) {
        Config.set(sure());
        lines.add("platform chunks ready after " + ticks + " ticks");
        namedCow();
        sheepColour();
        pets();
        leashedPig();
        uncatchable();
        rules();
        realThrow();
        bosses();
        chance();
        spawner();
        recipes(server);
        bookKeys();
    }

    // ------------------------------------------------------------------ the mobs

    /** A named, hurt cow becomes a cow spawn egg holding name and health, but not the place it was caught. */
    private void namedCow() {
        BlockPos ground = platform();
        Cow cow = spawn(EntityTypes.COW, ground);
        cow.setCustomName(Component.literal("Bessie"));
        cow.setHealth(7);
        Capture.Result result = hit(cow, alice);
        ItemStack egg = droppedNear(ground, Items.COW_SPAWN_EGG);
        check("cow caught", result == Capture.Result.CAUGHT && cow.isRemoved(), "result " + result + ", removed " + cow.isRemoved());
        check("cow spawn egg dropped", !egg.isEmpty(), egg.isEmpty() ? "no egg" : egg.toString());
        if (egg.isEmpty()) {
            return;
        }
        CompoundTag tag = data(egg);
        check("egg keeps name and health, not Pos/UUID/Motion", tag.contains("CustomName") && tag.contains("Health")
                && !tag.contains("Pos") && !tag.contains("UUID") && !tag.contains("Motion"), tag.keySet().toString());
        check("egg has a lore line", egg.has(DataComponents.LORE), String.valueOf(egg.get(DataComponents.LORE)));
        BlockPos there = platform();
        Cow back = release(egg, there, EntityTypes.COW);
        check("released cow", back != null, back == null ? "none spawned" : "");
        if (back != null) {
            String name = back.getCustomName() == null ? "null" : back.getCustomName().getString();
            check("released cow keeps name and health", name.equals("Bessie") && Math.abs(back.getHealth() - 7) < 0.01f,
                    "name " + name + ", health " + back.getHealth());
            check("released cow stands where the egg was used", back.blockPosition().closerThan(there, 3),
                    "at " + back.blockPosition() + ", used on " + there);
            check("released cow is persistent", back.isPersistenceRequired(), "");
            check("released cow has a new UUID", !back.getUUID().equals(cow.getUUID()), "");
        }
    }

    /** A red sheep comes back red. */
    private void sheepColour() {
        BlockPos ground = platform();
        Sheep sheep = spawn(EntityTypes.SHEEP, ground);
        sheep.setColor(DyeColor.RED);
        hit(sheep, alice);
        ItemStack egg = droppedNear(ground, Items.SHEEP_SPAWN_EGG);
        Sheep back = egg.isEmpty() ? null : release(egg, platform(), EntityTypes.SHEEP);
        check("red sheep comes back red", back != null && back.getColor() == DyeColor.RED,
                back == null ? "no sheep" : "colour " + back.getColor());
    }

    /** Alice's wolf: Bob's egg bounces off and drops again, Alice's catches it, and it comes back hers. */
    private void pets() {
        BlockPos ground = platform();
        Wolf wolf = spawn(EntityTypes.WOLF, ground);
        wolf.tame(alice);
        ThrownCaptureEgg bobs = thrown(ground, bob);
        bobs.onHit(new EntityHitResult(wolf));
        ItemStack returned = droppedNear(ground, CaptureEggs.CAPTURE_EGG);
        check("someone else's wolf: not caught, egg drops again", !wolf.isRemoved() && !bobs.used() && !returned.isEmpty(),
                "removed " + wolf.isRemoved() + ", used " + bobs.used() + ", egg back " + !returned.isEmpty());
        Capture.Result result = hit(wolf, alice);
        ItemStack egg = droppedNear(ground, Items.WOLF_SPAWN_EGG);
        check("owner catches own wolf", result == Capture.Result.CAUGHT && !egg.isEmpty(), "result " + result);
        Wolf back = egg.isEmpty() ? null : release(egg, platform(), EntityTypes.WOLF);
        check("released wolf is still tame and Alice's", back != null && back.isTame() && back.getOwnerReference() != null
                && back.getOwnerReference().getUUID().equals(alice.getUUID()), // a fake player is not in the level
                back == null ? "no wolf" : "tame " + back.isTame());
    }

    /** A leashed pig: the lead drops when it is caught, the egg does not keep the leash. */
    private void leashedPig() {
        BlockPos ground = platform();
        Pig pig = spawn(EntityTypes.PIG, ground);
        pig.setLeashedTo(alice, true);
        hit(pig, alice);
        ItemStack lead = droppedNear(ground, Items.LEAD);
        ItemStack egg = droppedNear(ground, Items.PIG_SPAWN_EGG);
        check("leashed pig: lead drops, egg has no leash", !lead.isEmpty() && !egg.isEmpty() && !data(egg).contains("leash"),
                "lead " + !lead.isEmpty() + ", egg " + !egg.isEmpty());
    }

    /** The warden (tag uncatchable), an armor stand (no mob) and the illusioner (no spawn egg) stay. */
    private void uncatchable() {
        BlockPos ground = platform();
        Warden warden = spawn(EntityTypes.WARDEN, ground);
        Capture.Result w = hit(warden, alice);
        ItemStack back = droppedNear(ground, CaptureEggs.CAPTURE_EGG);
        check("warden not caught by a capture egg, egg drops again", w == Capture.Result.NEEDS_ULTRA && !warden.isRemoved() && !back.isEmpty(),
                "result " + w);
        warden.discard();
        ArmorStand stand = spawn(EntityTypes.ARMOR_STAND, platform());
        check("armor stand is no mob", Capture.check(stand, alice, true) == Capture.Result.NOT_A_MOB, "");
        check("ender dragon and wither are in the uncatchable tag", EntityTypes.ENDER_DRAGON.builtInRegistryHolder().is(CaptureEggs.UNCATCHABLE)
                && EntityTypes.WITHER.builtInRegistryHolder().is(CaptureEggs.UNCATCHABLE), "");
        Mob illusioner = spawn(EntityTypes.ILLUSIONER, platform());
        check("illusioner (no spawn egg) not caught, not even by an ultra egg", Capture.check(illusioner, alice, true) == Capture.Result.UNCATCHABLE, "");
        illusioner.discard();
    }

    /** maxHealthPercent 50: a healthy zombie is too strong, a hurt one is caught. captureChance 0: it breaks free. */
    private void rules() {
        Config.Values strict = sure();
        strict.maxHealthPercent = 50;
        Config.set(strict);
        BlockPos ground = platform();
        Mob zombie = spawn(EntityTypes.ZOMBIE, ground);
        Capture.Result healthy = hit(zombie, alice);
        zombie.setHealth(zombie.getMaxHealth() * 0.5f);
        Capture.Result hurt = hit(zombie, alice);
        check("health rule 50%: full health too strong, half health caught",
                healthy == Capture.Result.TOO_HEALTHY && hurt == Capture.Result.CAUGHT, healthy + ", " + hurt);

        Config.Values never = new Config.Values();
        never.captureChance = 0;
        Config.set(never);
        BlockPos ground2 = platform();
        Cow cow = spawn(EntityTypes.COW, ground2);
        ThrownCaptureEgg egg = thrown(ground2, alice);
        egg.onHit(new EntityHitResult(cow));
        ItemStack back = droppedNear(ground2, CaptureEggs.CAPTURE_EGG);
        check("chance 0%: cow breaks free, egg used up", !cow.isRemoved() && egg.used() && back.isEmpty(),
                "removed " + cow.isRemoved() + ", used " + egg.used());
        Config.set(sure());
    }

    /** An egg thrown from four blocks away flies, finds the cow by itself and catches it. */
    private void realThrow() {
        BlockPos ground = platform();
        Cow cow = spawn(EntityTypes.COW, ground.offset(0, 0, 4));
        cow.setNoAi(true);
        ThrownCaptureEgg egg = (ThrownCaptureEgg) ((CaptureEggItem) CaptureEggs.CAPTURE_EGG).asProjectile(level,
                new Vec3(ground.getX() + 0.5, ground.getY() + 0.9, ground.getZ() + 0.5),
                new ItemStack(CaptureEggs.CAPTURE_EGG), Direction.SOUTH);
        egg.shoot(0, 0.02, 1, 1.5f, 0);
        level.addFreshEntity(egg);
        int ticks = 0;
        while (!egg.isRemoved() && ticks < 60) {
            egg.tick();
            ticks++;
        }
        check("real throw catches the cow", cow.isRemoved() && egg.used(),
                "after " + ticks + " ticks: egg removed " + egg.isRemoved() + ", used " + egg.used()
                        + ", cow removed " + cow.isRemoved() + ", egg at " + egg.position());
    }

    /**
     * Ultra capture eggs set to a chance of 100%: the warden, the wither and the ender dragon (hit on a part of
     * its body, as a thrown egg always does) become their spawn eggs; the wither comes back with its health.
     */
    private void bosses() {
        Config.Values always = new Config.Values();
        always.ultraCaptureChance = 100;
        Config.set(always);
        BlockPos ground = platform();
        Warden warden = spawn(EntityTypes.WARDEN, ground);
        Capture.Result w = hit(warden, warden, alice, CaptureEggs.ULTRA_CAPTURE_EGG);
        ItemStack wardenEgg = droppedNear(ground, Items.WARDEN_SPAWN_EGG);
        check("ultra egg catches the warden", w == Capture.Result.CAUGHT && !wardenEgg.isEmpty(), "result " + w);

        BlockPos ground2 = platform();
        WitherBoss wither = spawn(EntityTypes.WITHER, ground2);
        wither.setHealth(123);
        Capture.Result r = hit(wither, wither, alice, CaptureEggs.ULTRA_CAPTURE_EGG);
        ItemStack witherEgg = droppedNear(ground2, Items.WITHER_SPAWN_EGG);
        WitherBoss back = witherEgg.isEmpty() ? null : release(witherEgg, platform(), EntityTypes.WITHER);
        check("ultra egg catches the wither, it comes back with its health", r == Capture.Result.CAUGHT && back != null
                && Math.abs(back.getHealth() - 123) < 0.01f, "result " + r + (back == null ? ", none released" : ", health " + back.getHealth()));
        if (back != null) {
            back.discard();
        }

        BlockPos ground3 = platform();
        EnderDragon dragon = spawn(EntityTypes.ENDER_DRAGON, ground3);
        dragon.setNoAi(true);
        Capture.Result d = hit(dragon, dragon.getSubEntities()[0], alice, CaptureEggs.ULTRA_CAPTURE_EGG);
        ItemStack dragonEgg = droppedNear(ground3, Items.ENDER_DRAGON_SPAWN_EGG);
        check("ultra egg hitting the dragon's head catches the dragon", d == Capture.Result.CAUGHT && dragon.isRemoved()
                && !dragonEgg.isEmpty(), "result " + d + ", removed " + dragon.isRemoved());
        Config.set(sure());
    }

    /**
     * The default chance: a chicken nearly always, a zombie less often, an iron golem seldom, a hurt zombie more
     * easily, an ultra egg 50 in 100 whatever the mob; and 300 capture eggs thrown at zombies catch about as many as the chance says.
     */
    private void chance() {
        Config.set(new Config.Values());
        int chicken = Capture.chance(4), zombie = Capture.chance(20), golem = Capture.chance(100), hurt = Capture.chance(5);
        BlockPos ground = platform();
        Mob probe = spawn(EntityTypes.ZOMBIE, ground);
        int ultra = Capture.chance(probe, true);
        probe.discard();
        check("chance: chicken >= 90, zombie 55-70, iron golem <= 15, zombie at 5 health >= 85, ultra 50",
                chicken >= 90 && zombie >= 55 && zombie <= 70 && golem <= 15 && hurt >= 85 && ultra == 50,
                "chicken " + chicken + ", zombie " + zombie + ", golem " + golem + ", hurt zombie " + hurt + ", ultra " + ultra);
        int caught = 0, tries = 300;
        for (int i = 0; i < tries; i++) {
            Mob z = spawn(EntityTypes.ZOMBIE, ground);
            if (Capture.tryCapture(level, z, alice, false) == Capture.Result.CAUGHT) {
                caught++;
            }
            z.discard();
            droppedNear(ground, Items.ZOMBIE_SPAWN_EGG);
        }
        int percent = caught * 100 / tries;
        check("300 eggs at full-health zombies catch about " + zombie + "%", Math.abs(percent - zombie) <= 10,
                caught + " caught (" + percent + "%)");
        Config.set(sure());
    }

    /** A spawn egg holding a caught mob, used on a spawner, sets the spawner's mob like any spawn egg. */
    private void spawner() {
        BlockPos ground = platform();
        BlockPos block = ground.below();
        level.setBlockAndUpdate(block, Blocks.SPAWNER.defaultBlockState());
        Cow cow = spawn(EntityTypes.COW, ground.offset(0, 0, 3));
        hit(cow, alice);
        ItemStack caught = droppedNear(ground, Items.COW_SPAWN_EGG);
        alice.setItemInHand(InteractionHand.MAIN_HAND, caught);
        InteractionResult result = caught.useOn(new UseOnContext(alice, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(block).add(0, 0.5, 0), Direction.UP, block, false)));
        alice.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        String spawner = level.getBlockEntity(block) == null ? "no spawner"
                : level.getBlockEntity(block).saveWithoutMetadata(level.registryAccess()).toString();
        check("caught cow egg on a spawner makes it a cow spawner", result instanceof InteractionResult.Success
                && spawner.contains("minecraft:cow"), result + ", " + spawner);
    }

    // ------------------------------------------------------------------ recipes and book

    private void recipes(MinecraftServer server) {
        ItemStack e = new ItemStack(Items.EGG), n = ItemStack.EMPTY;
        CraftingInput grid = CraftingInput.of(3, 3, List.of(n, e, n, e, new ItemStack(Items.ENDER_PEARL), e, n, e, n));
        ItemStack out = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                .map(h -> h.value().assemble(grid)).orElse(ItemStack.EMPTY);
        check("4 eggs around an ender pearl give 4 capture eggs", out.is(CaptureEggs.CAPTURE_EGG) && out.getCount() == 4, out.toString());
        CraftingInput book = CraftingInput.of(2, 1, List.of(new ItemStack(Items.EGG), new ItemStack(Items.BOOK)));
        ItemStack guide = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, book, level)
                .map(h -> h.value().assemble(book)).orElse(ItemStack.EMPTY);
        check("an egg and a book give the guide", guide.is(CaptureEggs.GUIDE_BOOK), guide.toString());
        ItemStack d = new ItemStack(Items.DIAMOND_BLOCK), a = new ItemStack(Items.GOLDEN_APPLE);
        CraftingInput ring = CraftingInput.of(3, 3, List.of(d, new ItemStack(Items.END_CRYSTAL), d,
                a, new ItemStack(CaptureEggs.CAPTURE_EGG), a, d, new ItemStack(Items.NETHER_STAR), d));
        ItemStack ultra = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, ring, level)
                .map(h -> h.value().assemble(ring)).orElse(ItemStack.EMPTY);
        check("a capture egg in diamond blocks, golden apples, an end crystal and a nether star gives an ultra capture egg", ultra.is(CaptureEggs.ULTRA_CAPTURE_EGG)
                && ultra.getCount() == 1, ultra.toString());
    }

    /** Every key the book uses, with the default config and with the health and chance rules switched on. */
    private void bookKeys() {
        List<String> missing = new ArrayList<>(GuideBook.BOOK.missingKeys("en_us", "de_de"));
        Config.Values all = new Config.Values();
        all.maxHealthPercent = 50;
        all.halfChanceHealth = 7;
        all.ownerOnly = false;
        Config.set(all);
        missing.addAll(GuideBook.BOOK.missingKeys("en_us", "de_de"));
        Config.set(new Config.Values());
        check("book keys in en_us and de_de", missing.isEmpty(), String.join(", ", missing));
    }

    // ------------------------------------------------------------------ helpers

    private void check(String what, boolean ok, String detail) {
        checks++;
        if (!ok) {
            failures++;
        }
        lines.add((ok ? "ok   " : "FAIL ") + what + (detail.isEmpty() ? "" : " (" + detail + ")"));
    }

    /** A stone platform of its own (7 by 13 blocks, room for a throw), in a force-loaded chunk. */
    private BlockPos platform() {
        if (slot == SLOTS) {
            throw new IllegalStateException("more platforms than SLOTS");
        }
        BlockPos pos = new BlockPos(16 * 4 * slot++ + 8, Y, 4);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 9; dz++) {
                level.setBlockAndUpdate(pos.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        return pos;
    }

    private <T extends Entity> T spawn(EntityType<T> type, BlockPos pos) {
        T entity = type.create(level, EntitySpawnReason.COMMAND);
        entity.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        level.addFreshEntity(entity);
        return entity;
    }

    private ThrownCaptureEgg thrown(BlockPos pos, Entity owner) {
        return thrown(pos, owner, CaptureEggs.CAPTURE_EGG);
    }

    private ThrownCaptureEgg thrown(BlockPos pos, Entity owner, Item item) {
        ThrownCaptureEgg egg = new ThrownCaptureEgg(level, pos.getX() + 0.5, pos.getY() + 2, pos.getZ() + 0.5,
                new ItemStack(item));
        egg.setOwner(owner);
        level.addFreshEntity(egg);
        return egg;
    }

    /** Hands the hit to a thrown egg directly; finding the hit in flight is {@link #realThrow}. */
    private Capture.Result hit(Mob mob, Entity thrower) {
        return hit(mob, mob, thrower, CaptureEggs.CAPTURE_EGG);
    }

    /** Throws {@code item} at {@code target} (the mob itself or a part of it, like the dragon's head). */
    private Capture.Result hit(Mob mob, Entity target, Entity thrower, Item item) {
        Capture.Result before = Capture.check(mob, thrower, item == CaptureEggs.ULTRA_CAPTURE_EGG);
        thrown(mob.blockPosition(), thrower, item).onHit(new EntityHitResult(target));
        return mob.isRemoved() ? Capture.Result.CAUGHT : before;
    }

    /** Takes the first dropped stack of {@code item} near {@code pos} out of the world. */
    private ItemStack droppedNear(BlockPos pos, Item item) {
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6))) {
            if (drop.getItem().is(item)) {
                ItemStack stack = drop.getItem().copy();
                drop.discard();
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static CompoundTag data(ItemStack egg) {
        TypedEntityData<EntityType<?>> data = egg.get(DataComponents.ENTITY_DATA);
        return data == null ? new CompoundTag() : data.copyTagWithoutId();
    }

    /** Uses the spawn egg on the platform at {@code pos} as Alice would and returns the mob that appeared there. */
    @SuppressWarnings("unchecked")
    private <T extends Mob> T release(ItemStack egg, BlockPos pos, EntityType<T> type) {
        alice.setItemInHand(InteractionHand.MAIN_HAND, egg);
        BlockPos block = pos.below();
        egg.useOn(new UseOnContext(alice, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(block).add(0, 0.5, 0), Direction.UP, block, false)));
        alice.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        List<? extends Entity> found = level.getEntities(type, new AABB(pos).inflate(3), e -> true);
        return found.isEmpty() ? null : (T) found.getFirst();
    }
}
