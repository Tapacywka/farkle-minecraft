package dev.farkle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.TableMatch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The settings of the mod, kept in config/farkle.json. Some change what one player sees and hears. The others are the rules
 * of a world and hold for everybody on a server.
 */
public final class FarkleConfig {
    public enum Size { SMALL, NORMAL, LARGE }

    /** How often special dice lie in chests. */
    public enum Finds {
        NEVER(0), RARE(.5f), USUAL(1), OFTEN(2);

        final float share;

        Finds(float share) {
            this.share = share;
        }
    }

    /**
     * What a server tells everybody who sits down.
     *
     * @param decision seconds for a decision between two people, or 0 for as long as they like
     * @param away     seconds to come back to a match
     * @param stakes   whether one may play for something
     */
    public record Rules(int decision, int away, boolean stakes) {
        public static final Rules USUAL = new Rules(TableMatch.DECISION_SECONDS, TableMatch.RETURN_SECONDS, true);
        public static final Codec<Rules> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("decision").forGetter(Rules::decision),
                Codec.INT.fieldOf("away").forGetter(Rules::away),
                Codec.BOOL.optionalFieldOf("stakes", false).forGetter(Rules::stakes)
        ).apply(i, Rules::new));
    }

    public static final int[] VOLUMES = {0, 25, 50, 75, 100}, DECISIONS = {10, 20, 40, 60, 0}, RETURNS = {30, 60, 120, 300},
            DISTANCES = {5, 10, 16, 24};
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static FarkleConfig current = new FarkleConfig();
    private static Path file;

    // What one player sees and hears.
    public Size size = Size.NORMAL;
    public int volume = 100;
    /** The keys are shown beside the board. */
    public boolean keys = true;

    /** The view follows the throw. */
    public boolean sway = true;
    /** Everybody at a table shows what they feel, the viewer's own hands too. */
    public boolean feelings = true;
    /** The rules open by themselves before the first match. */
    public boolean help = true;
    /** The menu opens with the match that was played last. */
    public boolean remember = true;
    public MatchSettings last = MatchSettings.DEFAULT;

    // The rules of a world.
    public int decision = Rules.USUAL.decision, away = Rules.USUAL.away;
    /** How far away the people of a world hear an invitation, in blocks, and whether they play at all. */
    public int distance = 10;
    public boolean locals = true;
    public Finds finds = Finds.USUAL;
    /** People play for emeralds and dice. */
    public boolean stakes = true;

    public static FarkleConfig get() {
        return current;
    }

    /** Called once by the loader. */
    public static void load(Path folder) {
        file = folder.resolve("farkle.json");
        if (!Files.exists(file)) return;
        try {
            FarkleConfig read = GSON.fromJson(Files.readString(file), FarkleConfig.class);
            if (read != null) current = read.repaired();
        } catch (IOException | RuntimeException e) {
            FarkleMod.LOG.warn("The settings in {} cannot be read, so the usual ones are used", file, e);
        }
    }

    public static void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(current));
        } catch (IOException e) {
            FarkleMod.LOG.warn("The settings cannot be written to {}", file, e);
        }
    }

    // Whatever somebody has written into the file by hand becomes something the mod can use.
    FarkleConfig repaired() {
        var usual = new FarkleConfig();
        if (size == null) size = usual.size;
        if (finds == null) finds = usual.finds;
        volume = Math.clamp(volume, 0, 100);
        decision = decision <= 0 ? 0 : Math.clamp(decision, 5, 600);
        away = Math.clamp(away, 10, 3600);
        distance = Math.clamp(distance, 3, 32);
        if (last == null || !MatchSettings.TARGETS.contains(last.target()) || last.difficulty() == null || last.style() == null) {
            last = usual.last;
        }
        return this;
    }

    /** The place of the nearest of these values. */
    public static int nearest(int[] values, int value) {
        int best = 0;
        for (int i = 0; i < values.length; i++) if (Math.abs(values[i] - value) < Math.abs(values[best] - value)) best = i;
        return best;
    }

    public Rules rules() {
        return new Rules(decision, away, stakes);
    }

    /** What chests get out of this chance to hold a die. */
    public float chance(float usual) {
        return Math.min(1, usual * finds.share);
    }

    /** The own settings, or the rules of the world, as they were in the beginning. */
    public void reset(boolean world) {
        var usual = new FarkleConfig();
        if (world) {
            decision = usual.decision;
            away = usual.away;
            distance = usual.distance;
            locals = usual.locals;
            finds = usual.finds;
            stakes = usual.stakes;
        } else {
            size = usual.size;
            volume = usual.volume;
            keys = usual.keys;

            sway = usual.sway;
            feelings = usual.feelings;
            help = usual.help;
            remember = usual.remember;
        }
    }
}
