package dev.farkle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class ResourcesTest {
    private static final Path RESOURCES = Path.of("src/main/resources");
    /** Those, and what only this game and some others read. */
    private static final List<Path> ALL = Stream.of(System.getProperty("farkle.resources").split(File.pathSeparator)).map(Path::of).toList();
    /** Whatever fits into a line of this length stays in it. */
    private static final int LINE = 100;

    private static String read(Path file) throws IOException {
        return Files.readString(file).replace("\r", "");
    }

    /** All JSON is laid out the same way. */
    @Test void everyFileHasTheSameFormat() throws IOException {
        for (Path root : List.of(Path.of("src"), Path.of("../fabric/src"))) try (var files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().matches(".*\\.(json|mcmeta)")).toList()) {
                String text = read(file);
                assertEquals(format(JsonParser.parseString(text), "", true) + "\n", text, file.toString());
            }
        }
    }

    private static String format(JsonElement value, String indent, boolean top) {
        if (value.isJsonPrimitive()) return value.toString();
        boolean list = value.isJsonArray();
        String deeper = indent + "  ", line = String.join(", ", parts(value, ""));
        if (line.isEmpty()) return list ? "[]" : "{}";
        boolean names = list && value.getAsJsonArray().size() > 3 && value.getAsJsonArray().get(0).toString().startsWith("\"");
        if (!top && !names && !line.contains("\n") && indent.length() + line.length() <= LINE) {
            return list ? "[" + line + "]" : "{ " + line + " }";
        }
        return (list ? "[" : "{") + "\n" + deeper + String.join(",\n" + deeper, parts(value, deeper)) + "\n" + indent
                + (list ? "]" : "}");
    }

    private static List<String> parts(JsonElement value, String indent) {
        List<String> parts = new ArrayList<>();
        if (value instanceof JsonArray list) list.forEach(v -> parts.add(format(v, indent, false)));
        else ((JsonObject) value).entrySet()
                .forEach(e -> parts.add("\"" + e.getKey() + "\": " + format(e.getValue(), indent, false)));
        return parts;
    }

    /** Every language says the same things in the same order, with the same gaps to fill. */
    @Test void theLanguagesAreAlike() throws IOException {
        JsonObject english = language("en_us"), russian = language("ru_ru");
        assertEquals(List.copyOf(english.keySet()), List.copyOf(russian.keySet()));
        for (String key : english.keySet()) {
            assertEquals(gaps(english.get(key).getAsString()), gaps(russian.get(key).getAsString()), key);
            assertFalse(russian.get(key).getAsString().isBlank(), key);
        }
        for (DieKind kind : DieKind.values()) {
            assertTrue(english.has("item.farkle." + kind.id()) && english.has("farkle.die." + kind.id()), kind.id());
        }
        for (PouchKind kind : PouchKind.values()) assertTrue(english.has("item.farkle." + kind.id()), kind.id());
    }

    private static JsonObject language(String name) throws IOException {
        return json("assets/farkle/lang/" + name + ".json");
    }

    private static Path find(String path) {
        return ALL.stream().map(root -> root.resolve(path)).filter(Files::exists).findFirst().orElseThrow();
    }

    private static JsonObject json(String path) throws IOException {
        return JsonParser.parseString(read(find(path))).getAsJsonObject();
    }

    private static List<String> names(String folder) throws IOException {
        try (var files = Files.list(find(folder))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    /** The recipe book learns every recipe. */
    @Test void everyRecipeIsUnlocked() throws IOException {
        assertEquals(names("data/farkle/recipe"), names("data/farkle/advancement/recipes/misc"));
        for (String name : names("data/farkle/recipe")) {
            assertEquals("farkle:" + name.replace(".json", ""), json("data/farkle/advancement/recipes/misc/" + name)
                    .getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString());
        }
    }

    /** The game looks up how a thing looks by its name, and then finds the model of it. */
    @Test void everyThingHasALook() throws IOException {
        List<String> looks = names("assets/farkle/items"), things = new ArrayList<>(List.of("dice_table", "dice_board", "stool", "stool_peg",
                "emerald"));
        for (DieKind kind : DieKind.values()) things.add(kind.id());
        for (PouchKind kind : PouchKind.values()) {
            things.addAll(List.of(kind.id(), kind.part("cup"), kind.part("loose_pouch"), kind.part("open_pouch")));
        }
        assertEquals(things.stream().map(thing -> thing + ".json").sorted().toList(), looks);
        for (String look : looks) {
            JsonObject whole = json("assets/farkle/items/" + look).getAsJsonObject("model");
            // The last of several parts is our own.
            String model = (whole.has("models") ? whole.getAsJsonArray("models").asList().getLast().getAsJsonObject() : whole)
                    .get("model").getAsString();
            assertEquals("farkle:item/" + look.replace(".json", ""), model);
            assertTrue(Files.exists(find("assets/farkle/models/" + model.substring(7) + ".json")), model);
        }
    }

    private static List<String> gaps(String text) {
        return Pattern.compile("%(\\d\\$)?s").matcher(text).results().map(r -> r.group()).toList();
    }
}
