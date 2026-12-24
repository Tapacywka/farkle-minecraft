package dev.farkle;

import dev.farkle.game.MatchSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FarkleConfigTest {
    @TempDir Path folder;

    @AfterEach void usual() {
        FarkleConfig.get().reset(true);
        FarkleConfig.get().reset(false);
        FarkleConfig.get().last = MatchSettings.DEFAULT;
    }

    private void write(String text) throws IOException {
        Files.writeString(folder.resolve("farkle.json"), text);
        FarkleConfig.load(folder);
    }

    @Test void whatIsSavedIsReadAgain() {
        FarkleConfig.load(folder);
        FarkleConfig.get().volume = 25;
        FarkleConfig.get().decision = 0;
        FarkleConfig.get().last = new MatchSettings(1000, MatchSettings.Difficulty.HARD, MatchSettings.Style.BOLD);
        FarkleConfig.save();
        FarkleConfig.get().reset(false);
        FarkleConfig.load(folder);
        assertEquals(25, FarkleConfig.get().volume);
        assertEquals(0, FarkleConfig.get().rules().decision());
        assertEquals(1000, FarkleConfig.get().last.target());
    }

    @Test void aFileWithMistakesDoesNoHarm() throws IOException {
        write("{\"volume\": 900, \"decision\": -4, \"away\": 1, \"distance\": 4000, \"size\": \"HUGE\", \"finds\": null}");
        FarkleConfig read = FarkleConfig.get();
        assertEquals(100, read.volume);
        assertEquals(0, read.decision);
        assertEquals(10, read.away);
        assertEquals(32, read.distance);
        assertEquals(FarkleConfig.Size.NORMAL, read.size);
        assertEquals(FarkleConfig.Finds.USUAL, read.finds);
        write("this is no list of settings {");
        assertEquals(FarkleConfig.Size.NORMAL, FarkleConfig.get().size);
        write("{\"last\": {\"target\": 7}}");
        assertEquals(MatchSettings.DEFAULT, FarkleConfig.get().last);
    }

    @Test void eachSideIsResetByItself() {
        FarkleConfig config = FarkleConfig.get();
        config.keys = false;
        config.locals = false;
        config.reset(true);
        assertTrue(config.locals);
        assertFalse(config.keys);
        config.reset(false);
        assertTrue(config.keys);
    }

    @Test void chestsHoldAsManyDiceAsTheWorldAllows() {
        FarkleConfig config = FarkleConfig.get();
        config.finds = FarkleConfig.Finds.NEVER;
        assertEquals(0, config.chance(.15f));
        config.finds = FarkleConfig.Finds.OFTEN;
        assertEquals(.3f, config.chance(.15f), 1e-6);
        assertEquals(1, config.chance(.8f));
    }
}
