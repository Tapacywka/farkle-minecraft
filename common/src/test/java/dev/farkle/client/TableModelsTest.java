package dev.farkle.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

class TableModelsTest {
    private static final String ASSETS = "/assets/farkle/";

    private static JsonObject model(String name) throws IOException {
        try (var in = TableModelsTest.class.getResourceAsStream(ASSETS + "models/block/" + name + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static int size(JsonObject model, String key) throws IOException {
        String name = model.getAsJsonObject("textures").get(key.substring(1)).getAsString().replace("farkle:", "");
        try (var in = TableModelsTest.class.getResourceAsStream(ASSETS + "textures/" + name + ".png")) {
            return ImageIO.read(in).getWidth();
        }
    }

    private static double[] numbers(JsonArray array) {
        return array.asList().stream().mapToDouble(n -> n.getAsDouble()).toArray();
    }

    /** One pixel is one unit of the model on every face, as in the blocks of the game, and lies on the grid of its texture. */
    @Test void allPixelsAreOfOneSize() throws IOException {
        for (String name : new String[]{"dice_table_", "dice_board_", "dice_board_ground_"}) for (int i = 0; i < 4; i++) {
            JsonObject model = model(name + i);
            for (var e : model.getAsJsonArray("elements")) {
                double[] from = numbers(e.getAsJsonObject().getAsJsonArray("from")),
                        to = numbers(e.getAsJsonObject().getAsJsonArray("to"));
                assertFalse(e.getAsJsonObject().getAsJsonObject("faces").isEmpty(), "the game reads no box without faces");
                for (var entry : e.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                    JsonObject face = entry.getValue().getAsJsonObject();
                    int u = "up down north south".contains(entry.getKey()) ? 0 : 2, v = "up down".contains(entry.getKey()) ? 2
                            : 1;
                    double[] uv = numbers(face.getAsJsonArray("uv"));
                    boolean lying = face.has("rotation") && face.get("rotation").getAsInt() % 180 != 0;
                    double pixel = size(model, face.get("texture").getAsString()) / 16.;
                    String where = name + i + " " + e + " " + entry.getKey();
                    assertEquals(to[u] - from[u], Math.abs(lying ? uv[3] - uv[1] : uv[2] - uv[0]) * pixel, .002, where);
                    assertEquals(to[v] - from[v], Math.abs(lying ? uv[2] - uv[0] : uv[3] - uv[1]) * pixel, .002, where);
                    for (double at : uv) assertEquals(Math.rint(at * pixel), at * pixel, .002, where);
                }
            }
        }
    }

    /** The corners of the board have the same shape, seen in a mirror. */
    @Test void theCornersOfTheBoardAreAlike() throws IOException {
        TreeSet<String> first = null;
        for (int i = 0; i < 4; i++) {
            var pixels = new TreeSet<String>();
            for (var e : model("dice_board_ground_" + i).getAsJsonArray("elements")) {
                double[] from = numbers(e.getAsJsonObject().getAsJsonArray("from")),
                        to = numbers(e.getAsJsonObject().getAsJsonArray("to"));
                for (int x = (int) from[0]; x < to[0]; x++) for (int y = (int) from[1]; y < to[1]; y++)
                    for (int z = (int) from[2]; z < to[2]; z++)
                        pixels.add(((i & 1) == 1 ? 15 - x : x) + " " + y + " " + (i >> 1 == 1 ? 15 - z : z));
            }
            if (first == null) first = pixels;
            assertEquals(first, pixels, "corner " + i);
        }
        assertEquals(15 * 15 * 2 + 15 * 15 - 13 * 13, first.size());
    }
}
