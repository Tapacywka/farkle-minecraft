package dev.farkle.table;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.game.DieKind;
import net.minecraft.core.UUIDUtil;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Somebody who sits at a table before a match has begun.
 *
 * @param facing where they look from their seat, a horizontal direction index
 * @param cup    the dice in their cup: six or none
 * @param pouch  their dice pouch, while it lies on the table
 */
public record Sitter(UUID player, int facing, List<DieKind> cup, Optional<Pouch> pouch) {
    public static final Codec<Sitter> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("player").forGetter(Sitter::player),
            Codec.intRange(0, 3).fieldOf("facing").forGetter(Sitter::facing),
            TableNet.byName(DieKind.class).listOf(0, Pouch.ROW).fieldOf("cup").forGetter(Sitter::cup),
            Pouch.CODEC.optionalFieldOf("pouch").forGetter(Sitter::pouch)
    ).apply(i, Sitter::new));
}
