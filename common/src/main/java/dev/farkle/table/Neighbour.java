package dev.farkle.table;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.FarkleConfig;
import dev.farkle.FarkleMod;
import dev.farkle.game.MatchSettings.Difficulty;
import dev.farkle.game.MatchSettings.Style;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * Somebody who lives in this world, stands near a table and would play. Which kinds of creatures do is said by the tag {@code
 * farkle:dice_players}. How well and how boldly they play belongs to them for good; the scoreboard tags {@code farkle.hard},
 * {@code farkle.bold} and so on choose it by hand.
 *
 * @param stakes whether they would play for emeralds; they do so once a day
 */
public record Neighbour(UUID id, String name, Difficulty difficulty, Style style, boolean stakes) {
    public static final TagKey<EntityType<?>> PLAYERS = TagKey.create(Registries.ENTITY_TYPE, FarkleMod.id("dice_players"));
    /** One with this scoreboard tag is never asked. */
    private static final String REFUSES = "farkle.none";
    /** Followed by the day on which they have played for something last, and by the age of the world then. */
    private static final String STAKED = "farkle.staked.";
    private static final int DAY = 24000;
    private static final double HEIGHT = 3;
    /** As many as the menu offers. */
    private static final int MOST = 8;

    static final Codec<Neighbour> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Neighbour::id),
            Codec.STRING.fieldOf("name").forGetter(Neighbour::name),
            TableNet.byName(Difficulty.class).fieldOf("difficulty").forGetter(Neighbour::difficulty),
            TableNet.byName(Style.class).fieldOf("style").forGetter(Neighbour::style),
            Codec.BOOL.optionalFieldOf("stakes", false).forGetter(Neighbour::stakes)
    ).apply(i, Neighbour::new));

    public static Neighbour of(Mob mob) {
        Random nature = new Random(mob.getUUID().getMostSignificantBits() ^ mob.getUUID().getLeastSignificantBits());
        // Those who play somehow are the most common, masters are rare.
        int skill = nature.nextInt(20);
        Difficulty difficulty = skill < 7 ? Difficulty.EASY : skill < 15 ? Difficulty.NORMAL : Difficulty.HARD;
        Style style = Style.values()[nature.nextInt(Style.values().length)];
        return new Neighbour(mob.getUUID(), mob.getName().getString(), tagged(mob, difficulty), tagged(mob, style),
                FarkleConfig.get().stakes && !hasStaked(mob));
    }

    // Another day begins with every morning, and where the sun stands still after as long a time.
    private static boolean hasStaked(Mob mob) {
        for (String tag : mob.entityTags()) {
            if (!tag.startsWith(STAKED)) continue;
            String[] when = tag.substring(STAKED.length()).split("\\.");
            try {
                if (Long.parseLong(when[0]) == day(mob) && mob.level().getGameTime() - Long.parseLong(when[1]) < DAY) return true;
            } catch (RuntimeException e) { // somebody has written it by hand
                return true;
            }
        }
        return false;
    }

    private static long day(Mob mob) {
        return Math.floorDiv(mob.level().getOverworldClockTime(), (long) DAY);
    }

    /** They play for something now and will not do so again today. */
    public static void hasPlayedForStakes(Mob mob) {
        List.copyOf(mob.entityTags()).stream().filter(tag -> tag.startsWith(STAKED)).forEach(mob::removeTag);
        mob.addTag(STAKED + day(mob) + '.' + mob.level().getGameTime());
    }

    @SuppressWarnings("unchecked")
    private static <E extends Enum<E>> E tagged(Mob mob, E usual) {
        for (Enum<?> value : usual.getDeclaringClass().getEnumConstants()) {
            if (mob.entityTags().contains("farkle." + value.name().toLowerCase(Locale.ROOT))) return (E) value;
        }
        return usual;
    }

    /** Whether they have nothing else to do right now. */
    static boolean free(Mob mob) {
        return mob.isAlive() && !mob.isRemoved() && !mob.isBaby() && !mob.isSleeping() && !mob.isPassenger() && !mob.isLeashed()
                && mob.getTarget() == null && mob.hurtTime == 0 && !mob.entityTags().contains(REFUSES);
    }

    /** Those who can be asked to this table, the nearest first. */
    public static List<Mob> around(ServerLevel level, BlockPos table) {
        FarkleConfig config = FarkleConfig.get();
        if (!config.locals) return List.of();
        Vec3 middle = Vec3.atLowerCornerOf(table).add(1, 0, 1);
        return level.getEntitiesOfClass(Mob.class, AABB.ofSize(middle, 2 * config.distance, 2 * HEIGHT, 2 * config.distance),
                        mob -> mob.is(PLAYERS) && free(mob) && !Guest.elsewhere(mob, table)).stream()
                .sorted(Comparator.comparingDouble(mob -> mob.distanceToSqr(middle))).limit(MOST).toList();
    }
}
