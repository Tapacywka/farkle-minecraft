package dev.farkle;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ResourcesTest {
    private static final Path ROOT = Path.of("src/main/resources");

    private static JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(ROOT.resolve(path))).getAsJsonObject();
    }

    private static List<String> names(String folder) throws IOException {
        try (var files = Files.list(ROOT.resolve(folder))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    /** Every language has the same texts in the same order, with as many gaps to fill in. */
    @Test void theLanguagesSayTheSame() throws IOException {
        JsonObject english = read("assets/farkle/lang/en_us.json"), russian = read("assets/farkle/lang/ru_ru.json");
        assertEquals(List.copyOf(english.keySet()), List.copyOf(russian.keySet()));
        for (String key : english.keySet()) {
            assertEquals(english.get(key).getAsString().split("%s", -1).length,
                    russian.get(key).getAsString().split("%s", -1).length, key);
        }
    }

    /** The recipe book learns every recipe. */
    @Test void everyRecipeIsUnlocked() throws IOException {
        assertEquals(names("data/farkle/recipe"), names("data/farkle/advancement/recipes/misc"));
        for (String name : names("data/farkle/recipe")) {
            assertEquals("farkle:" + name.replace(".json", ""), read("data/farkle/advancement/recipes/misc/" + name)
                    .getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString());
        }
    }
}
