package dev.farkle.client;

import dev.farkle.FarkleMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/** Client-only cues on the same millisecond clock as the cup and dice. */
final class TableAudio {
    record Cue(long time, String sound, Vec3 point, float volume) {}
    private final PriorityQueue<Cue> pending = new PriorityQueue<>(Comparator.comparingLong(Cue::time));

    void clear() {
        pending.clear();
    }

    private void add(long time, String sound, Vec3 point, float volume) {
        pending.add(new Cue(time, sound, point, volume));
    }

    void throwCup(long start, int count, Function<Vector3f, Vec3> toBoard) {
        String inside = count == 1 ? "single" : "rattle";
        float load = 0.45f + 0.09f * count;
        cup(start, 0.08f, "leather", 0.18f, toBoard);
        cup(start, 0.23f, inside, 0.32f * load, toBoard);
        cup(start, 0.51f, inside, 0.41f * load, toBoard);
        if (count > 2) cup(start, 0.63f, inside, 0.24f * load, toBoard);
        cup(start, CupThrow.SLAM, "slam", 0.82f, toBoard);
        cup(start, CupThrow.SLAM + 0.018f, inside, 0.47f * load, toBoard);
        cup(start, 0.95f, "leather", 0.15f, toBoard);
        cup(start, 1.10f, inside, 0.31f * load, toBoard);
        cup(start, 1.24f, "leather", 0.14f, toBoard);
        cup(start, CupThrow.REVEAL, "leather", 0.10f, toBoard);
        cup(start, CupThrow.SET_DOWN, "down", 0.44f, toBoard);
        cup(start, CupThrow.RELEASE, "leather", 0.11f, toBoard);
    }

    private void cup(long start, float t, String sound, float volume, Function<Vector3f, Vec3> toBoard) {
        Vector3f center = CupThrow.cup(t).getTranslation(new Vector3f());
        add(start + Math.round(t * 1000), sound, toBoard.apply(center), volume);
    }

    void land(long start, int duration, Vec3 from, Vec3 rest, boolean cup, int count) {
        // The cup's small hops meet the wood at 48%, 80% and 100%.
        // A toss from across the board strikes at 1/3 and tumbles to rest.
        float hit = cup ? 0.48f : 1f / 3;
        float force = cup ? 0.40f * 350 / duration : 0.56f;
        float volume = force / (float)Math.sqrt(1 + 0.30f * (count - 1));
        Vec3 first = from.lerp(rest, 1 - Math.pow(1 - hit, 3));
        add(start + Math.round(duration * hit), "clack", first, volume);
        if (cup) {
            add(start + Math.round(duration * 0.8f), "clack", rest, volume * 0.45f);
            add(start + duration, "clack", rest, volume * 0.19f);
        } else {
            add(start + Math.round(duration * 0.64f), "roll", rest, volume * 0.52f);
        }
    }

    void touch(long time, Vec3 point, boolean selecting) {
        add(time, "slide", point, selecting ? 0.28f : 0.20f);
    }

    void gather(long time, Vec3 point, int count) {
        add(time, count == 1 ? "slide" : "gather", point, 0.24f + count * 0.035f);
    }

    void placed(long time, Vec3 point, int count) {
        add(time, "clack", point, 0.26f / (float)Math.sqrt(count));
    }

    Cue poll(long now) {
        // Don't replay a backlog of impacts after a stalled frame.
        while (!pending.isEmpty() && pending.peek().time <= now) {
            Cue cue = pending.remove();
            if (now - cue.time <= 145) return cue;
        }
        return null;
    }

    void playDue(long now, BlockPos table) {
        Cue cue;
        while ((cue = poll(now)) != null) {
            Vec3 pos = cue.point.add(table.getX(), table.getY(), table.getZ());
            // Audio randomness must never advance the dice generator.
            float pitch = 0.955f + ThreadLocalRandom.current().nextFloat() * 0.09f;
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
                    FarkleMod.id("table." + cue.sound), SoundSource.BLOCKS, cue.volume, pitch,
                    SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.LINEAR,
                    pos.x, pos.y, pos.z, false));
        }
    }
}
