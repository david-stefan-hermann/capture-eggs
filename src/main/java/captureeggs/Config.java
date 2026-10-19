package captureeggs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** {@code config/captureeggs.json}, read by the server: when a capture egg catches the mob it hits. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Values values = new Values();

    /** Gson fills the fields; missing ones keep these defaults. */
    public static final class Values {
        /**
         * Percent chance that a capture egg catches a mob with no health left; on a miss the mob breaks free and the
         * egg is gone. The chance halves for every {@link #halfChanceHealth} health points the mob has.
         */
        int captureChance = 100;
        /** Health points (2 per heart) that halve a capture egg's chance: with 30 a chicken (4) is caught 91 times in
         *  100, a zombie (20) 63, an iron golem (100) 10. */
        double halfChanceHealth = 30;
        /** Percent chance that an ultra capture egg catches the mob, whatever its health. */
        int ultraCaptureChance = 100;
        /** A mob is only caught at or below this percent of its health; above it the egg bounces off. */
        int maxHealthPercent = 100;
        /** Tamed animals can only be caught by their owner. */
        boolean ownerOnly = true;

        public int captureChance() {
            return Math.clamp(captureChance, 0, 100);
        }

        public double halfChanceHealth() {
            return Math.max(halfChanceHealth, 0.1);
        }

        public int ultraCaptureChance() {
            return Math.clamp(ultraCaptureChance, 0, 100);
        }

        public int maxHealthPercent() {
            return Math.clamp(maxHealthPercent, 1, 100);
        }

        public boolean ownerOnly() {
            return ownerOnly;
        }
    }

    private Config() {
    }

    public static Values get() {
        return values;
    }

    /** For the self-test: other values without touching the file. */
    static void set(Values values) {
        Config.values = values;
    }

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(CaptureEggs.MOD_ID + ".json");
        try {
            if (Files.exists(file)) {
                Values read = GSON.fromJson(Files.readString(file), Values.class);
                if (read != null) {
                    values = read;
                }
            }
            Files.writeString(file, GSON.toJson(values));
        } catch (IOException | RuntimeException e) {
            CaptureEggs.LOGGER.warn("Could not read {}, using defaults: {}", file, e.toString());
        }
    }
}
