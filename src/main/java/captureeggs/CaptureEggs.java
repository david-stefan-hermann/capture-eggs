package captureeggs;

import bcf.guidebook.GuideBookItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.DispenserBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

public final class CaptureEggs implements ModInitializer {
    public static final String MOD_ID = "captureeggs";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Everything the mod adds in one book; given once to every player. */
    public static final Item GUIDE_BOOK = item("guide_book", props -> new GuideBookItem(props.stacksTo(1), GuideBook.BOOK));

    /** Thrown at a mob, it turns the mob into its spawn egg. */
    public static final Item CAPTURE_EGG = item("capture_egg", props -> new CaptureEggItem(props.stacksTo(16)));

    /** A capture egg in diamond blocks, golden apples, an end crystal and a nether star: catches bosses too. */
    public static final Item ULTRA_CAPTURE_EGG = item("ultra_capture_egg", props -> new CaptureEggItem(props.stacksTo(16)
            .rarity(Rarity.EPIC).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)));

    public static final EntityType<ThrownCaptureEgg> CAPTURE_EGG_ENTITY = Registry.register(BuiltInRegistries.ENTITY_TYPE,
            id("capture_egg"), EntityType.Builder.<ThrownCaptureEgg>of(ThrownCaptureEgg::new, MobCategory.MISC)
                    .noLootTable().sized(0.25f, 0.25f).clientTrackingRange(4).updateInterval(10)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id("capture_egg"))));

    /**
     * Mobs only an ultra capture egg catches; a capture egg bounces off them: bosses and the warden
     * (data/captureeggs/tags/entity_type/uncatchable.json).
     */
    public static final TagKey<EntityType<?>> UNCATCHABLE = TagKey.create(Registries.ENTITY_TYPE, id("uncatchable"));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        Config.load();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("main"), FabricCreativeModeTab.builder()
                .icon(() -> new ItemStack(CAPTURE_EGG))
                .title(Component.translatable("itemGroup." + MOD_ID))
                .displayItems((params, out) -> {
                    out.accept(GUIDE_BOOK);
                    out.accept(CAPTURE_EGG);
                    out.accept(ULTRA_CAPTURE_EGG);
                })
                .build());
        DispenserBlock.registerProjectileBehavior(CAPTURE_EGG);
        DispenserBlock.registerProjectileBehavior(ULTRA_CAPTURE_EGG);
        DevSelfTest.register();
        LOGGER.info("Capture Eggs ready (chance {}% halved every {} health, ultra {}%, mobs at or below {}% health)",
                Config.get().captureChance(), Config.get().halfChanceHealth(), Config.get().ultraCaptureChance(),
                Config.get().maxHealthPercent());
    }

    private static Item item(String name, Function<Item.Properties, Item> factory) {
        Identifier id = id(name);
        return Registry.register(BuiltInRegistries.ITEM, id, factory.apply(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))));
    }
}
