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
        cup(start, 0.045f, "leather", 0.065f, toBoard);
        cup(start, CupThrow.SHAKE_UP, inside, 0.31f * load, toBoard);
        cup(start, CupThrow.SHAKE_BACK, inside, 0.40f * load, toBoard);
        cup(start, CupThrow.SECOND_UP, inside, 0.34f * load, toBoard);
        cup(start, CupThrow.SECOND_BACK, inside, 0.26f * load, toBoard);
        cup(start, CupThrow.FLIP, inside, 0.24f * load, toBoard);
        cup(start, CupThrow.SLAM, "slam", 0.46f + 0.13f * load, toBoard);
        // The rim hits first. The load then settles under the inverted cup.
        cup(start, CupThrow.SLAM + 0.032f, inside, 0.29f * load, toBoard);
        cup(start, CupThrow.SWEEP, "rim", 0.052f, toBoard);
        cup(start, CupThrow.TURN, "single", 0.11f * load, toBoard);
        if (count > 1) {
            add(start + Math.round(CupThrow.SPILL_START * 1000), "spill",
                    toBoard.apply(new Vector3f(CupThrow.SPILL)), 0.24f * load);
        }
        cup(start, CupThrow.SET_DOWN, "down", 0.20f, toBoard);
        cup(start, CupThrow.RELEASE, "leather", 0.038f, toBoard);
    }

    private void cup(long start, float t, String sound, float volume, Function<Vector3f, Vec3> toBoard) {
        Vector3f center = CupThrow.cup(t).getTranslation(new Vector3f());
        add(start + Math.round(t * 1000), sound, toBoard.apply(center), volume);
    }

    void impacts(long start, DiceMotion motion, int count, Function<Vector3f, Vec3> toBoard) {
        float load = 1f / (float)Math.sqrt(1 + .30f * (count - 1));
        boolean rolling = false;
        for (var hit : motion.impacts) {
            float gain = switch (hit.kind()) {
                case BOARD -> .42f;
                case DIE -> .27f;
                case RAIL -> .32f;
            };
            float volume = Math.min(.54f, gain * hit.speed()) * load;
            Vec3 point = toBoard.apply(new Vector3f(hit.x(), FarkleSession.DIE / 2, hit.z()));
            // Only one rolling tail, triggered by the first softer rebound.
            if (!motion.fromCup && !rolling && hit.kind() == DiceMotion.Contact.BOARD && hit.speed() < 1.6f) {
                add(start + hit.ms(), "roll", point, .12f + count * .018f);
                rolling = true;
            }
            add(start + hit.ms(), "clack", point, volume);
        }
    }

    void drawstring(long time, Vec3 point) {
        add(time, "leather", point, .19f);
    }

    void touch(long time, Vec3 point, boolean selecting) {
        add(time, "slide", point, selecting ? 0.28f : 0.20f);
    }

    void gather(long time, Vec3 point, int count) {
        add(time, count == 1 ? "slide" : "gather", point, 0.24f + count * 0.035f);
    }

    void load(DiceGather gather, Function<Vector3f, Vec3> toBoard) {
        for (int i = 0; i < gather.count; i++) {
            int ms = gather.landing(i);
            Vector3f p = gather.position(gather.die(i), ms);
            add(gather.start + ms, i < 2 ? "single" : "clack", toBoard.apply(p),
                    i == 0 ? .24f : .155f - .009f * i);
        }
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

    // Impacts falling in the same frame would otherwise start identical
    // samples in phase. Mix their energy at the weighted contact point.
    static Cue mergeImpacts(Cue a, Cue b) {
        float e1 = a.volume * a.volume, e2 = b.volume * b.volume;
        return new Cue(Math.max(a.time, b.time), "clack", a.point.lerp(b.point, e2 / (e1 + e2)),
                (float)Math.sqrt(e1 + e2));
    }

    void playDue(long now, BlockPos table) {
        Cue impact = null;
        Cue cue;
        while ((cue = poll(now)) != null) {
            if (cue.sound.equals("clack")) {
                if (now - cue.time <= 65) impact = impact == null ? cue : mergeImpacts(impact, cue);
            } else {
                play(cue, table);
            }
        }
        if (impact != null) play(impact, table);
    }

    private void play(Cue cue, BlockPos table) {
        Vec3 pos = cue.point.add(table.getX(), table.getY(), table.getZ());
        // Audio randomness must never advance the dice generator.
        float pitch = 1 + ThreadLocalRandom.current().nextFloat(-0.035f, 0.035f);
        float gain = Math.min(0.58f, cue.volume);
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
                FarkleMod.id("table." + cue.sound), SoundSource.BLOCKS, gain, pitch,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.LINEAR,
                pos.x, pos.y, pos.z, false));
    }
}
