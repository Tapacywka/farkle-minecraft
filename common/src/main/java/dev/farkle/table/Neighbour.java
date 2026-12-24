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
 */
public record Neighbour(UUID id, String name, Difficulty difficulty, Style style) {
    public static final TagKey<EntityType<?>> PLAYERS = TagKey.create(Registries.ENTITY_TYPE, FarkleMod.id("dice_players"));
    /** One with this scoreboard tag is never asked. */
    private static final String REFUSES = "farkle.none";
    private static final double HEIGHT = 3;
    /** As many as the menu offers. */
    private static final int MOST = 8;

    static final Codec<Neighbour> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Neighbour::id),
            Codec.STRING.fieldOf("name").forGetter(Neighbour::name),
            TableNet.byName(Difficulty.class).fieldOf("difficulty").forGetter(Neighbour::difficulty),
            TableNet.byName(Style.class).fieldOf("style").forGetter(Neighbour::style)
    ).apply(i, Neighbour::new));

    public static Neighbour of(Mob mob) {
        Random nature = new Random(mob.getUUID().getMostSignificantBits() ^ mob.getUUID().getLeastSignificantBits());
        // Those who play somehow are the most common, masters are rare.
        int skill = nature.nextInt(20);
        Difficulty difficulty = skill < 7 ? Difficulty.EASY : skill < 15 ? Difficulty.NORMAL : Difficulty.HARD;
        Style style = Style.values()[nature.nextInt(Style.values().length)];
        return new Neighbour(mob.getUUID(), mob.getName().getString(), tagged(mob, difficulty), tagged(mob, style));
    }

    @SuppressWarnings("unchecked")
    private static <E extends Enum<E>> E tagged(Mob mob, E usual) {
        for (Enum<?> value : usual.getDeclaringClass().getEnumConstants()) {
            if (mob.getTags().contains("farkle." + value.name().toLowerCase(Locale.ROOT))) return (E) value;
        }
        return usual;
    }

    /** Whether they have nothing else to do right now. */
    static boolean free(Mob mob) {
        return mob.isAlive() && !mob.isRemoved() && !mob.isBaby() && !mob.isSleeping() && !mob.isPassenger() && !mob.isLeashed()
                && mob.getTarget() == null && mob.hurtTime == 0 && !mob.getTags().contains(REFUSES);
    }

    /** Those who can be asked to this table, the nearest first. */
    public static List<Mob> around(ServerLevel level, BlockPos table) {
        FarkleConfig config = FarkleConfig.get();
        if (!config.locals) return List.of();
        Vec3 middle = Vec3.atLowerCornerOf(table).add(1, 0, 1);
        return level.getEntitiesOfClass(Mob.class, AABB.ofSize(middle, 2 * config.distance, 2 * HEIGHT, 2 * config.distance),
                        mob -> mob.getType().is(PLAYERS) && free(mob) && !Guest.elsewhere(mob, table)).stream()
                .sorted(Comparator.comparingDouble(mob -> mob.distanceToSqr(middle))).limit(MOST).toList();
    }
}
