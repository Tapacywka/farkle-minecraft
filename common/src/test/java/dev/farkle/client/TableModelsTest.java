package dev.farkle.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.farkle.game.DieKind;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TableModelsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/farkle");
    /** So many pixels lie on a unit of a model, and on a face as large as a block. */
    private static final int PIXELS = 2, FACE = 32;
    /** The top of the rail for the feet, in blocks of its model. */
    static final float FOOT_REST = 9.5f / 16;
    /** More than the grain of the leather and the bone when nearby pixels are taken together, less than any of the patterns. */
    private static final int GRAIN = 24;

    private static JsonObject model(ResourceLocation id) {
        try {
            return JsonParser.parseString(Files.readString(ASSETS.resolve("models/" + id.getPath() + ".json"))).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage image(JsonObject model, String key) throws IOException {
        String texture = model.getAsJsonObject("textures").get(key.substring(1)).getAsString();
        return ImageIO.read(ASSETS.resolve("textures/" + texture.split(":")[1] + ".png").toFile());
    }

    private static float[] numbers(JsonElement array) {
        JsonArray from = array.getAsJsonArray();
        float[] out = new float[from.size()];
        for (int i = 0; i < out.length; i++) out[i] = from.get(i).getAsFloat();
        return out;
    }

    /** The smallest and the largest corner of all the boxes of a model. */
    private static float[][] bounds(ResourceLocation id) {
        float[][] out = {{99, 99, 99}, {-99, -99, -99}};
        for (JsonElement box : model(id).getAsJsonArray("elements")) for (int axis = 0; axis < 3; axis++) {
            out[0][axis] = Math.min(out[0][axis], numbers(box.getAsJsonObject().get("from"))[axis]);
            out[1][axis] = Math.max(out[1][axis], numbers(box.getAsJsonObject().get("to"))[axis]);
        }
        return out;
    }

    /** How far a model reaches to the side from its middle, in each of its rows of pixels from below, in blocks. */
    static float[] widths(ResourceLocation id) {
        float[] out = new float[FACE];
        for (JsonElement element : model(id).getAsJsonArray("elements")) {
            float[] from = numbers(element.getAsJsonObject().get("from")), to = numbers(element.getAsJsonObject().get("to"));
            for (int row = Math.round(from[1] * PIXELS); row < to[1] * PIXELS; row++) {
                out[row] = Math.max(out[row], (to[0] - 8) / 16);
            }
        }
        return out;
    }

    /** Every face shows a painted piece of a texture as large as itself. */
    @Test void theTexturesFitTheModels() throws IOException {
        for (ResourceLocation id : TableModels.all()) {
            JsonObject model = model(id);
            for (JsonElement element : model.getAsJsonArray("elements")) {
                JsonObject box = element.getAsJsonObject();
                assertFalse(box.has("rotation"), id + " has only upright boxes");
                float[] from = numbers(box.get("from")), to = numbers(box.get("to"));
                for (var entry : box.getAsJsonObject("faces").entrySet()) {
                    String side = entry.getKey(), where = id + " " + side + " of " + box.get("from");
                    JsonObject face = entry.getValue().getAsJsonObject();
                    BufferedImage image = image(model, face.get("texture").getAsString());
                    int across = "west east".contains(side) ? 2 : 0, down = "up down".contains(side) ? 2 : 1;
                    float[] uv = numbers(face.get("uv"));
                    int[] at = new int[4];
                    for (int i = 0; i < 4; i++) {
                        at[i] = Math.round(uv[i] * image.getWidth() / 16);
                        assertEquals(at[i], uv[i] * image.getWidth() / 16, 1e-4f, where + ": whole pixels");
                    }
                    assertEquals((to[across] - from[across]) * PIXELS, at[2] - at[0], 1, where);
                    assertEquals((to[down] - from[down]) * PIXELS, at[3] - at[1], 1, where);
                    for (int x = at[0]; x < at[2]; x++) for (int y = at[1]; y < at[3]; y++) {
                        assertEquals(255, image.getRGB(x, y) >>> 24, where + " at " + x + ", " + y);
                    }
                }
            }
        }
    }

    /** Each face of a die has a texture of its own, 32 by 32; opposite ones make seven. */
    @Test void aDieHasSixTextures() throws IOException {
        List<String> order = List.of("up", "south", "east", "west", "north", "down");
        for (DieKind kind : DieKind.values()) {
            JsonObject model = model(TableModels.die(kind));
            JsonObject faces = model.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces");
            for (int n = 1; n <= 6; n++) {
                JsonObject face = faces.getAsJsonObject(order.get(n - 1));
                assertEquals("#" + n, face.get("texture").getAsString());
                assertArrayEquals(new float[]{0, 0, 16, 16}, numbers(face.get("uv")));
                assertTrue(TableModels.texture(kind, n).getPath()
                        .contains(model.getAsJsonObject("textures").get("" + n).getAsString().split(":")[1] + ".png"));
                BufferedImage image = image(model, "#" + n);
                assertEquals(List.of(FACE, FACE), List.of(image.getWidth(), image.getHeight()));
                assertCentred(image, FACE, FACE, true, kind + " " + n);
            }
        }
    }

    /** Whatever is drawn on a side of the cup or the pouch looks the same from its left and from its right. */
    @Test void thePatternsAreInTheMiddle() throws IOException {
        assertCentred(image(model(TableModels.CUP), "#all"), 24, FACE, false, "cup");
        assertCentred(image(model(TableModels.POUCH), "#all"), 28, FACE, false, "pouch");
    }

    /** @param turned whether it is turned around instead of mirrored */
    private static void assertCentred(BufferedImage image, int w, int h, boolean turned, String name) {
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) for (int shift = 0; shift < 24; shift += 8) {
            float a = around(image, x, y, shift), b = around(image, w - 1 - x, turned ? h - 1 - y : y, shift);
            assertTrue(Math.abs(a - b) < GRAIN, name + " at " + x + ", " + y + ": " + a + ", " + b);
        }
    }

    private static float around(BufferedImage image, int x, int y, int shift) {
        int sum = 0;
        for (int i = 0; i < 9; i++) sum += image.getRGB(x + i % 3 - 1, y + i / 3 - 1) >> shift & 255;
        return sum / 9f;
    }

    /** Nowhere do four pixels of one colour look like a single large one. */
    @Test void everyPixelIsSeen() throws IOException {
        for (String folder : List.of("block", "item")) try (var files = Files.walk(ASSETS.resolve("textures/" + folder))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".png")).toList()) {
                BufferedImage image = ImageIO.read(file.toFile());
                for (int y = 1; y < image.getHeight(); y++) for (int x = 1; x < image.getWidth(); x++) {
                    int a = image.getRGB(x, y), b = image.getRGB(x - 1, y);
                    boolean flat = a >>> 24 != 0 && a == b && a == image.getRGB(x, y - 1) && a == image.getRGB(x - 1, y - 1);
                    assertFalse(flat, file + " at " + x + ", " + y);
                }
            }
        }
    }

    /** The things move as if they were as large as their models. */
    @Test void theModelsAreAsLargeAsTheThings() {
        for (DieKind kind : DieKind.values()) {
            assertTrue(Arrays.deepEquals(new float[][]{{0, 0, 0}, {16, 16, 16}}, bounds(TableModels.die(kind))), kind.id());
        }
        float wide = CupThrow.CUP_W / CupThrow.CUP_H * 8;
        assertTrue(Arrays.deepEquals(new float[][]{{8 - wide, 0, 8 - wide}, {8 + wide, 16, 8 + wide}}, bounds(TableModels.CUP)));
        for (ResourceLocation id : List.of(TableModels.POUCH, TableModels.OPEN_POUCH)) {
            assertEquals(0, bounds(id)[0][1]);
            assertEquals(16, bounds(id)[1][1]);
        }
        assertEquals(Props.SEAT, bounds(TableModels.STOOL)[1][1] / 16 * Props.STOOL, 1e-6f);
        assertTrue(model(TableModels.STOOL).getAsJsonArray("elements").asList().stream()
                .anyMatch(box -> numbers(box.getAsJsonObject().get("to"))[1] == FOOT_REST * 16));
    }
}
