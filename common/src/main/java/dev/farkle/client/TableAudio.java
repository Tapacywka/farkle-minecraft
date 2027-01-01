package dev.farkle.client;

import dev.farkle.FarkleConfig;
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

/** The sounds of a table, on the clock of the cup and the dice. */
final class TableAudio {
    record Cue(long time, String sound, Vec3 point, float volume) {
    }

    private final PriorityQueue<Cue> pending = new PriorityQueue<>(Comparator.comparingLong(Cue::time));

    void clear() {
        pending.clear();
    }

    private void add(long time, String sound, Vec3 point, float volume) {
        pending.add(new Cue(time, sound, point, volume));
    }

    void pickup(long lift, Vec3 point) {
        add(lift - 55, "leather", point, .095f);
        add(lift, "rim", point, .043f);
    }

    void putAway(long down, Vec3 point) {
        add(down, "down", point, .22f);
        add(down + 75, "leather", point, .064f);
    }

    /**
     * @param longer how much longer the cup is shaken, see CupCycle
     * @param held   how much longer it stays on the dice
     */
    void throwCup(long start, int count, Function<Vector3f, Vec3> toBoard, boolean outside, boolean reloaded, float longer,
            float held) {
        Moments cup = (t, sound, volume) -> add(start + Math.round(CupCycle.shown(t, outside, longer, held) * 1000), sound,
                toBoard.apply(CupCycle.throwPose(t, reloaded, outside).getTranslation(new Vector3f())), volume);
        String inside = count == 1 ? "single" : "rattle";
        float load = .45f + .09f * count;
        cup.add(.045f, "leather", .065f);
        cup.add(CupThrow.SHAKE_UP, inside, .31f * load);
        if (longer > 0) for (int i = 1; i < 8; i++) {
            long time = start + Math.round(1000 * Tempo.time(CupThrow.SHAKE_UP + longer * i / 8));
            add(time, inside, toBoard.apply(CupCycle.throwPose(CupThrow.SHAKE_BACK, reloaded, outside)
                    .getTranslation(new Vector3f())), (i % 2 == 0 ? .38f : .32f) * load);
        }
        cup.add(CupThrow.SHAKE_BACK, inside, .4f * load);
        cup.add(CupThrow.SECOND_UP, inside, .34f * load);
        cup.add(CupThrow.SECOND_BACK, inside, .26f * load);
        cup.add(CupThrow.FLIP, inside, .24f * load);
        cup.add(CupThrow.SLAM, "slam", .46f + .13f * load);
        // The rim hits first. The load then settles under the inverted cup.
        cup.add(CupThrow.SLAM + .032f, inside, .29f * load);
        cup.add(CupThrow.SWEEP, "rim", .052f);
        cup.add(CupThrow.TURN, "single", .11f * load);
        if (count > 1) {
            add(start + Math.round(CupCycle.shown(CupThrow.SPILL_START, outside, longer, held) * 1000), "spill",
                    toBoard.apply(new Vector3f(CupThrow.SPILL)), .24f * load);
        }
        cup.add(CupThrow.SET_DOWN, "down", .235f);
        cup.add(CupThrow.RELEASE, "leather", .068f);
    }

    /** Sounds of the cup at some moments of a throw. */
    private interface Moments {
        void add(float t, String sound, float volume);
    }

    void impacts(long start, DiceMotion motion, int count, Function<Vector3f, Vec3> toBoard) {
        float load = 1f / (float) Math.sqrt(1 + .3f * (count - 1));
        for (var hit : motion.impacts) {
            float gain = switch (hit.kind()) {
                case BOARD -> .42f;
                case DIE -> .27f;
                case RAIL -> .32f;
            };
            float volume = Math.min(.54f, gain * hit.speed()) * load;
            Vec3 point = toBoard.apply(new Vector3f(hit.x(), Board.DIE / 2, hit.z()));
            add(start + hit.ms(), "clack", point, volume);
        }
    }

    void pouch(long time, Vec3 point, float volume) {
        add(time, "leather", point, volume);
    }

    /** Dice pour out of the pouch. */
    void pour(long time, Vec3 point, int count) {
        add(time, "spill", point, .16f + .012f * count);
    }

    /** A hand or a fist comes down on something. */
    void gesture(long time, String sound, Vec3 point, float volume) {
        add(time, sound, point, volume);
    }

    void touch(long time, Vec3 point, boolean selecting) {
        add(time, "slide", point, selecting ? .28f : .2f);
    }

    void gather(long time, Vec3 point, int count) {
        add(time, count == 1 ? "slide" : "gather", point, .24f + count * .035f);
    }

    /** Dice go into the cup and either stay there or are thrown next. */
    void gather(DiceGather gather, Function<Vector3f, Vec3> toBoard) {
        Vec3 cup = toBoard.apply(CupThrow.REST);
        pickup(gather.at(gather.leave), cup);
        gather(gather.at(gather.contact(gather.first())), toBoard.apply(gather.source(gather.first())), gather.count);
        load(gather, toBoard);
        if (gather.stowing) putAway(gather.at(gather.down), cup);
    }

    void load(DiceGather gather, Function<Vector3f, Vec3> toBoard) {
        for (int i = 0; i < gather.count; i++) {
            int ms = gather.landing(i);
            Vector3f p = gather.position(gather.die(i), ms);
            add(gather.at(ms), i < 2 ? "single" : "clack", toBoard.apply(p),
                    i == 0 ? .24f : .155f - .009f * i);
        }
    }

    void placed(long time, Vec3 point, int count) {
        add(time, "clack", point, .26f / (float) Math.sqrt(count));
    }

    /** Emeralds are laid down or taken up. */
    void gems(long time, Vec3 point, int count) {
        if (count > 0) add(time, "gems", point, .16f + .02f * (float) Math.sqrt(count));
    }

    Cue poll(long now) {
        // Cues older than 145 milliseconds are dropped.
        while (!pending.isEmpty() && pending.peek().time <= now) {
            Cue cue = pending.remove();
            if (now - cue.time <= 145) return cue;
        }
        return null;
    }

    // Two impacts of one frame as one: their energy is added, at the weighted contact point.
    static Cue mergeImpacts(Cue a, Cue b) {
        float e1 = a.volume * a.volume, e2 = b.volume * b.volume;
        return new Cue(Math.max(a.time, b.time), "clack", a.point.lerp(b.point, e2 / (e1 + e2)),
                (float) Math.sqrt(e1 + e2));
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
        float pitch = 1 + ThreadLocalRandom.current().nextFloat(-.035f, .035f);
        float gain = Math.min(.58f, cue.volume) * FarkleConfig.get().volume / 100;
        if (gain <= 0) return;
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
                FarkleMod.id("table." + cue.sound), SoundSource.BLOCKS, gain, pitch,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.LINEAR,
                pos.x, pos.y, pos.z, false));
    }
}
