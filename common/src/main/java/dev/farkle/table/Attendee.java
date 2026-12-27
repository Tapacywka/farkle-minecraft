package dev.farkle.table;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.farkle.game.PouchKind;
import net.minecraft.core.UUIDUtil;

import java.util.Optional;
import java.util.UUID;

/**
 * Somebody who is at a table right now, known to everybody around.
 *
 * @param pouch the dice pouch they have with them
 */
public record Attendee(UUID id, Optional<PouchKind> pouch) {
    public static final Codec<Attendee> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Attendee::id),
            TableNet.byName(PouchKind.class).optionalFieldOf("pouch").forGetter(Attendee::pouch)
    ).apply(i, Attendee::new));
}
