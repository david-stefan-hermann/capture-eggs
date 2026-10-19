package captureeggs;

import bcf.guidebook.Book;
import bcf.guidebook.BookTheme;
import bcf.guidebook.Chapter;
import bcf.guidebook.Section;
import bcf.guidebook.Section.Break;
import bcf.guidebook.Section.Heading;
import bcf.guidebook.Section.ItemLine;
import bcf.guidebook.Section.Quote;
import bcf.guidebook.Section.Text;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The content of the guide book, as data: chapters of sections, which the screen of bcf-guide-book-lib wraps and
 * breaks into pages. Texts are translation keys {@code captureeggs.book.<key>} in the language files; the self-test
 * checks every key the book uses against both of them.
 */
public final class GuideBook {
    /** A dark ender-pearl teal panel with a warm eggshell page. */
    public static final Book BOOK = Book.of(CaptureEggs.MOD_ID, BookTheme.builder()
            .panel(0xFF1F6B63, 0xFF5FB3A6, 0xFF0F3F3A).tabs(0xFF14504A, 0xFF2B8A7E)
            .page(0xFFF7F0E1, 0xFFC9BC9E).ink(0xFF14504A, 0xFF1F7A6E, 0xFF2A2620, 0xFF6E6656)
            .slots(0xFFEDE4CF, 0xFFA89A7C, 0xFF4F8F86)
            .buttons(0xFF1F7A6E, 0xFF35A393, 0xFF7C8F8B, 0xFF0B302C, 0xFF7CCABD, 0xFF14504A, 0xFFFFFFFF, 0xFFC8D6D3)
            .build(), GuideBook::chapters);

    private GuideBook() {
    }

    public static String key(String name) {
        return BOOK.key(name);
    }

    /** A capture egg's chance in percent against a mob of {@code type} at full health. */
    private static int chance(EntityType<? extends LivingEntity> type) {
        return Capture.chance((float) DefaultAttributes.getSupplier(type).getValue(Attributes.MAX_HEALTH));
    }

    /** Built when the book opens: item stacks need the registries. */
    public static List<Chapter> chapters() {
        ItemStack egg = new ItemStack(CaptureEggs.CAPTURE_EGG);
        ItemStack cowEgg = new ItemStack(Items.COW_SPAWN_EGG);
        ItemStack ultra = new ItemStack(CaptureEggs.ULTRA_CAPTURE_EGG);
        Config.Values config = Config.get();
        double hearts = config.halfChanceHealth() / 2;
        List<Section> rules = new ArrayList<>(List.of(new Text(key("catching.text")),
                new Heading(key("heading.kept")), new Text(key("catching.kept")),
                new Heading(key("heading.rules")),
                new ItemLine(List.of(ultra), key("catching.bosses")),
                new ItemLine(List.of(new ItemStack(Items.BONE)), key(config.ownerOnly() ? "catching.pets" : "catching.pets_any"))));
        if (config.maxHealthPercent() < 100) {
            rules.add(new ItemLine(List.of(new ItemStack(Items.IRON_SWORD)), key("catching.health"), config.maxHealthPercent()));
        }
        return List.of(
                new Chapter(key("start"), new ItemStack(CaptureEggs.GUIDE_BOOK), Chapter.Side.RIGHT, List.of(
                        new Text(key("start.text")), new Quote(key("start.motto")),
                        new Heading(key("heading.steps")),
                        new ItemLine(List.of(egg), key("start.step1")),
                        new ItemLine(List.of(new ItemStack(Items.LEAD)), key("start.step2")),
                        new ItemLine(List.of(cowEgg), key("start.step3")),
                        new Heading(key("heading.crafting")), BOOK.recipe("guide_book"),
                        new Text(key("start.recipe")))),
                new Chapter(key("capture_egg"), egg, Chapter.Side.LEFT, List.of(
                        new Text(key("capture_egg.text")), new Quote(key("capture_egg.motto")),
                        new Heading(key("heading.crafting")), BOOK.recipe("capture_egg"),
                        new Text(key("capture_egg.recipe")),
                        new Break(),
                        new Heading(key("heading.use")),
                        new Text(key("capture_egg.use")),
                        new ItemLine(List.of(cowEgg), key("capture_egg.release")),
                        new ItemLine(List.of(new ItemStack(Items.DISPENSER)), key("capture_egg.dispenser")),
                        new Text(key("capture_egg.miss")))),
                new Chapter(key("ultra_capture_egg"), ultra, Chapter.Side.LEFT, List.of(
                        new Text(key("ultra_capture_egg.text")), new Quote(key("ultra_capture_egg.motto")),
                        new Heading(key("heading.crafting")), BOOK.recipe("ultra_capture_egg"),
                        new Text(key("ultra_capture_egg.recipe")),
                        new Break(),
                        new Heading(key("heading.use")),
                        new Text(key("ultra_capture_egg.use"), config.ultraCaptureChance()),
                        new ItemLine(List.of(new ItemStack(Items.DRAGON_HEAD)), key("ultra_capture_egg.dragon")))),
                new Chapter(key("catching"), cowEgg, Chapter.Side.RIGHT, rules),
                new Chapter(key("chance"), new ItemStack(Items.EGG), Chapter.Side.RIGHT, List.of(
                        new Text(key("chance.text"), hearts == Math.rint(hearts) ? String.valueOf((long) hearts) : String.valueOf(hearts)),
                        new ItemLine(List.of(new ItemStack(Items.CHICKEN_SPAWN_EGG)), key("chance.chicken"), chance(EntityTypes.CHICKEN)),
                        new ItemLine(List.of(new ItemStack(Items.ZOMBIE_SPAWN_EGG)), key("chance.zombie"), chance(EntityTypes.ZOMBIE)),
                        new ItemLine(List.of(new ItemStack(Items.IRON_GOLEM_SPAWN_EGG)), key("chance.golem"), chance(EntityTypes.IRON_GOLEM)),
                        new Text(key("chance.weaken")),
                        new ItemLine(List.of(ultra), key("chance.ultra"), config.ultraCaptureChance()))));
    }
}
