package dev.farkle.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class TableModelsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/farkle");
    /** The pack for those who want finer textures than the game's own, with pixels half as large. */
    private static final Path PACK = Path.of("src/main/resources/resourcepacks/32x/assets/farkle");
    /** The one for those who want larger pixels on dice, cups and pouches. */
    private static final Path LARGE = Path.of("src/main/resources/resourcepacks/8x/assets/farkle");
    /** So many of them lie side by side on a die, and each takes so many pixels of the file. */
    private static final int LARGE_FACE = 9, LARGE_PIXEL = 16;
    /** So many pixels of the pack lie on a unit of a model, and on a face as large as a block. The mod itself has half as many. */
    private static final int PIXELS = 2, FACE = 32;
    /** The top of the rail for the feet, in blocks of its model. */
    static final float FOOT_REST = 9.5f / 16;
    /** More than the grain of the leather and the bone when nearby pixels are taken together, less than any of the patterns. */
    private static final int GRAIN = 24;

    /** A model with what it has from its parent. */
    private static JsonObject model(Identifier id) {
        try {
            String path = id.getPath().contains("/") ? id.getPath() : "item/" + id.getPath(); // how a thing looks has its name
            JsonObject own = JsonParser.parseString(Files.readString(ASSETS.resolve("models/" + path + ".json"))).getAsJsonObject();
            Identifier parent = own.has("parent") ? Identifier.parse(own.get("parent").getAsString()) : null;
            if (parent == null || !parent.getNamespace().equals(FarkleMod.ID)) return own;
            JsonObject whole = model(parent);
            own.asMap().forEach(whole::add);
            return whole;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage image(Path assets, JsonObject model, String key) throws IOException {
        String texture = model.getAsJsonObject("textures").get(key.substring(1)).getAsString();
        return read(assets, "textures/" + texture.split(":")[1] + ".png");
    }

    /** The pixels that players see: those of the large dice are drawn from many. */
    private static BufferedImage read(Path assets, String name) throws IOException {
        BufferedImage image = ImageIO.read(assets.resolve(name).toFile());
        if (assets != LARGE || !name.contains("_die/")) return image;
        assertEquals(List.of(LARGE_FACE * LARGE_PIXEL, LARGE_FACE * LARGE_PIXEL), List.of(image.getWidth(), image.getHeight()), name);
        var seen = new BufferedImage(LARGE_FACE, LARGE_FACE, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int column = x / LARGE_PIXEL, row = y / LARGE_PIXEL;
            if (x % LARGE_PIXEL == 0 && y % LARGE_PIXEL == 0) seen.setRGB(column, row, image.getRGB(x, y));
            assertEquals(seen.getRGB(column, row), image.getRGB(x, y), name + " at " + x + ", " + y);
        }
        return seen;
    }

    private static float[] numbers(JsonElement array) {
        JsonArray from = array.getAsJsonArray();
        float[] out = new float[from.size()];
        for (int i = 0; i < out.length; i++) out[i] = from.get(i).getAsFloat();
        return out;
    }

    /** The smallest and the largest corner of all the boxes of a model. */
    private static float[][] bounds(Identifier id) {
        float[][] out = {{99, 99, 99}, {-99, -99, -99}};
        for (JsonElement box : model(id).getAsJsonArray("elements")) for (int axis = 0; axis < 3; axis++) {
            out[0][axis] = Math.min(out[0][axis], numbers(box.getAsJsonObject().get("from"))[axis]);
            out[1][axis] = Math.max(out[1][axis], numbers(box.getAsJsonObject().get("to"))[axis]);
        }
        return out;
    }

    /** How far a model reaches to the side from its middle, in each of its rows of pixels from below, in blocks. */
    static float[] widths(Identifier id) {
        float[] out = new float[FACE];
        for (JsonElement element : model(id).getAsJsonArray("elements")) {
            float[] from = numbers(element.getAsJsonObject().get("from")), to = numbers(element.getAsJsonObject().get("to"));
            for (int row = Math.round(from[1] * PIXELS); row < to[1] * PIXELS; row++) {
                out[row] = Math.max(out[row], (to[0] - 8) / 16);
            }
        }
        return out;
    }

    /** All models that have boxes, those of the table and the board too. */
    private static List<Identifier> models() throws IOException {
        try (var files = Files.walk(ASSETS.resolve("models"))) {
            return files.filter(f -> f.toString().endsWith(".json")).map(f -> ASSETS.resolve("models").relativize(f).toString())
                    .map(name -> FarkleMod.id(name.replace('\\', '/').replace(".json", "")))
                    .filter(id -> model(id).has("elements") && model(id).has("textures")).sorted().toList();
        }
    }

    /** Every face shows a painted piece of a texture exactly as large as itself: pixels are square and of one size everywhere. */
    @Test void theTexturesFitTheModels() throws IOException {
        for (Identifier id : models()) {
            if (id.getPath().equals("item/emerald")) continue; // the game has the picture of that
            JsonObject model = model(id);
            for (JsonElement element : model.getAsJsonArray("elements")) {
                JsonObject box = element.getAsJsonObject();
                assertFalse(box.has("rotation"), id + " has only upright boxes");
                float[] from = numbers(box.get("from")), to = numbers(box.get("to"));
                for (var entry : box.getAsJsonObject("faces").entrySet()) {
                    String side = entry.getKey(), where = id + " " + side + " of " + box.get("from");
                    JsonObject face = entry.getValue().getAsJsonObject();
                    BufferedImage image = image(PACK, model, face.get("texture").getAsString());
                    int across = "west east".contains(side) ? 2 : 0, down = "up down".contains(side) ? 2 : 1;
                    float[] uv = numbers(face.get("uv"));
                    float[] at = new float[4];
                    for (int i = 0; i < 4; i++) at[i] = uv[i] * image.getWidth() / 16;
                    assertEquals((to[across] - from[across]) * PIXELS, at[2] - at[0], 1e-3f, where);
                    assertEquals((to[down] - from[down]) * PIXELS, at[3] - at[1], 1e-3f, where);
                    // Only what ends between two pixels itself may cut one.
                    if (whole(from[across]) && whole(to[across])) assertTrue(whole(uv[0] * 2) && whole(uv[2] * 2), where + ": whole pixels");
                    if (whole(from[down]) && whole(to[down])) assertTrue(whole(uv[1] * 2) && whole(uv[3] * 2), where + ": whole pixels");
                    BufferedImage small = image(ASSETS, model, face.get("texture").getAsString());
                    for (int x = (int) at[0]; x < at[2]; x++) for (int y = (int) at[1]; y < at[3]; y++) {
                        assertEquals(255, image.getRGB(x, y) >>> 24, where + " at " + x + ", " + y);
                        assertEquals(255, small.getRGB(x / 2, y / 2) >>> 24, where + " of the mod at " + x + ", " + y);
                    }
                }
            }
        }
    }

    /** The table and the board have no pieces of pixels, which would look like small ones: only between two quarters one goes on. */
    @Test void theTableHasWholePixels() throws IOException {
        List<Identifier> blocks = models().stream().filter(id -> id.getPath().startsWith("block/")).toList();
        assertEquals(12, blocks.size());
        for (Identifier id : blocks) for (JsonElement element : model(id).getAsJsonArray("elements")) {
            JsonObject box = element.getAsJsonObject();
            float[] from = numbers(box.get("from")), to = numbers(box.get("to"));
            for (var entry : box.getAsJsonObject("faces").entrySet()) {
                String side = entry.getKey(), where = id + " " + side + " of " + box.get("from");
                float[] uv = numbers(entry.getValue().getAsJsonObject().get("uv"));
                int[] axes = {"west east".contains(side) ? 2 : 0, "up down".contains(side) ? 2 : 1};
                for (int i = 0; i < 2; i++) {
                    boolean begins = whole(uv[i]), ends = whole(uv[i + 2]), seam = axes[i] != 1 && (from[axes[i]] == 0 || to[axes[i]] == 16);
                    assertTrue(begins && ends || seam && (begins || ends), where + ": " + uv[i] + " to " + uv[i + 2]);
                }
            }
        }
    }

    /** Whether this place in a model is between two pixels. */
    private static boolean whole(float units) {
        return Math.abs(units * PIXELS - Math.round(units * PIXELS)) < 1e-3f;
    }

    /** The bands around the legs of the table are brass from above and from below as well, not only from the side. */
    @Test void theBandsAreBrassAllAround() throws IOException {
        for (Path assets : List.of(ASSETS, PACK)) for (int corner = 0; corner < 4; corner++) {
            JsonObject model = model(FarkleMod.id("block/dice_table_" + corner));
            int bands = 0;
            for (JsonElement element : model.getAsJsonArray("elements")) {
                JsonObject box = element.getAsJsonObject();
                float[] from = numbers(box.get("from")), to = numbers(box.get("to"));
                if (to[0] - from[0] != 4 || to[1] - from[1] != 1) continue;
                bands++;
                for (var face : box.getAsJsonObject("faces").entrySet()) {
                    BufferedImage image = image(assets, model, face.getValue().getAsJsonObject().get("texture").getAsString());
                    float[] uv = numbers(face.getValue().getAsJsonObject().get("uv"));
                    int colour = image.getRGB((int) (uv[0] * image.getWidth() / 16), (int) (uv[1] * image.getHeight() / 16));
                    assertTrue((colour >> 16 & 255) > 150 && (colour >> 8 & 255) > 90, assets + " " + corner + " " + face.getKey());
                }
            }
            assertEquals(2, bands);
        }
    }

    /** One pack has every texture of the things in the world, the other one those of the dice, the cups and the pouches. */
    @Test void thePacksHaveAllTextures() throws IOException {
        List<String> names = textures(ASSETS);
        assertEquals(names, textures(PACK));
        assertEquals(names.stream().filter(name -> name.matches(".*(_die/.|cup|pouch)\\.png")).toList(), textures(LARGE));
        for (String name : names) {
            BufferedImage own = read(ASSETS, name), fine = read(PACK, name);
            assertEquals(List.of(2 * own.getWidth(), 2 * own.getHeight()), List.of(fine.getWidth(), fine.getHeight()), name);
        }
        for (String name : textures(LARGE)) if (!name.contains("_die/")) {
            BufferedImage own = read(ASSETS, name), few = read(LARGE, name);
            assertEquals(List.of(own.getWidth(), own.getHeight()), List.of(2 * few.getWidth(), 2 * few.getHeight()), name);
            // Whatever is painted there is painted here.
            for (int y = 0; y < own.getHeight(); y++) for (int x = 0; x < own.getWidth(); x++) {
                if (own.getRGB(x, y) >>> 24 != 0) assertEquals(255, few.getRGB(x / 2, y / 2) >>> 24, name + " at " + x + ", " + y);
            }
        }
    }

    /** The game halves the textures of all blocks and things four times for the distance, unless one of them does not allow it. */
    @Test void everyTextureCanBeHalved() throws IOException {
        for (Path assets : List.of(ASSETS, PACK, LARGE)) for (String name : textures(assets)) {
            if (name.startsWith("textures/entity/")) continue;
            BufferedImage image = ImageIO.read(assets.resolve(name).toFile());
            assertEquals(List.of(0, 0), List.of(image.getWidth() % 16, image.getHeight() % 16), assets.resolve(name).toString());
        }
    }

    /** Without those of the interface, which have the pixels of the game already. */
    private static List<String> textures(Path assets) throws IOException {
        try (var files = Files.walk(assets.resolve("textures"))) {
            return files.filter(f -> f.toString().endsWith(".png")).map(f -> assets.relativize(f).toString().replace('\\', '/'))
                    .filter(name -> !name.startsWith("textures/gui/")).sorted().toList();
        }
    }

    /** Each face of a die has a texture of its own, 16 by 16, and 32 by 32 or 9 by 9 in the packs; opposite ones make seven. */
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
                BufferedImage image = image(PACK, model, "#" + n);
                assertEquals(List.of(FACE, FACE), List.of(image.getWidth(), image.getHeight()));
                assertCentred(image, FACE, FACE, true, "fine " + kind + " " + n);
                assertCentred(image(ASSETS, model, "#" + n), FACE / 2, FACE / 2, true, kind + " " + n);
                assertCentred(image(LARGE, model, "#" + n), LARGE_FACE, LARGE_FACE, true, "large " + kind + " " + n);
            }
        }
    }

    /** Whatever is drawn on a side of the cup or the pouch looks the same from its left and from its right. */
    @Test void thePatternsAreInTheMiddle() throws IOException {
        var plain = TableModels.SETS.get(PouchKind.PLAIN);
        assertCentred(image(PACK, model(plain.cup()), "#all"), 24, FACE, false, "fine cup");
        assertCentred(image(PACK, model(plain.tied()), "#all"), 28, FACE, false, "fine pouch");
        assertCentred(image(ASSETS, model(plain.cup()), "#all"), 12, FACE / 2, false, "cup");
        assertCentred(image(ASSETS, model(plain.tied()), "#all"), 14, FACE / 2, false, "pouch");
        assertCentred(image(LARGE, model(plain.cup()), "#all"), 6, FACE / 4, false, "large cup");
        assertCentred(image(LARGE, model(plain.tied()), "#all"), 7, FACE / 4, false, "large pouch");
    }

    /** The cup and the pouch of a set show the same emblem, and it is the same picture on both. */
    @Test void aSetHasOneEmblem() throws IOException {
        for (PouchKind make : PouchKind.values()) if (make != PouchKind.PLAIN) for (Path assets : List.of(ASSETS, PACK)) {
            var set = TableModels.SETS.get(make);
            BufferedImage cup = image(assets, model(set.cup()), "#all"), pouch = image(assets, model(set.tied()), "#all");
            // It fills six by six pixels of the coarse sheet. Only the ground that shows through differs.
            int scale = assets == PACK ? 2 : 1, size = 6 * scale, same = 0;
            for (int x = 0; x < size; x++) for (int y = 0; y < size; y++) {
                if (cup.getRGB(3 * scale + x, 5 * scale + y) == pouch.getRGB(4 * scale + x, 8 * scale + y)) same++;
            }
            assertTrue(same > .7f * size * size, make + " in " + assets + ": " + same + " of " + size * size);
        }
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
        for (Path assets : List.of(ASSETS, PACK, LARGE)) for (String name : textures(assets)) {
            if (name.startsWith("textures/entity/")) continue;
            BufferedImage image = read(assets, name);
            for (int y = 1; y < image.getHeight(); y++) for (int x = 1; x < image.getWidth(); x++) {
                int a = image.getRGB(x, y), b = image.getRGB(x - 1, y);
                boolean flat = a >>> 24 != 0 && a == b && a == image.getRGB(x, y - 1) && a == image.getRGB(x - 1, y - 1);
                assertFalse(flat, assets.resolve(name) + " at " + x + ", " + y);
            }
        }
    }

    /** Whoever looks into the cup or a pouch sees its inside, never what is behind it. */
    @Test void nothingShowsThroughTheBottoms() {
        for (Identifier id : TableModels.SETS.values().stream().flatMap(TableModels.Set::all).toList()) {
            List<Box> boxes = boxes(id);
            List<Face> faces = boxes.stream().flatMap(Box::faces).toList();
            // The mouth is what is open in the plane of the brim.
            for (float x = 1.13f; x < 15; x += .37f) for (float z = 1.17f; z < 15; z += .37f) {
                if (!within(boxes, x, 15.9f, z)) continue;
                for (float dx = -1.5f; dx <= 1.5f; dx += .3f) for (float dz = -1.5f; dz <= 1.5f; dz += .3f) {
                    float[] from = {x, 15.9f, z}, way = {dx, -1, dz};
                    assertTrue(faces.stream().anyMatch(f -> f.seen(from, way)), id + " from " + x + ", " + z + " towards " + dx + ", " + dz);
                }
            }
        }
    }

    /** Two sides in one plane would flicker. */
    @Test void noTwoSidesShareAPlace() throws IOException {
        for (Identifier id : models()) {
            List<Face> faces = boxes(id).stream().flatMap(Box::faces).toList();
            for (int i = 0; i < faces.size(); i++) for (int k = 0; k < i; k++) {
                assertFalse(faces.get(i).covers(faces.get(k)), id + ": " + faces.get(i) + " and " + faces.get(k));
            }
        }
    }

    /** One side of a box: where it is on this axis, which way it looks, and its corners. */
    private record Face(int axis, float at, int sign, float[] from, float[] to) {
        boolean covers(Face other) {
            return axis == other.axis && sign == other.sign && at == other.at && IntStream.range(0, 3)
                    .allMatch(i -> i == axis || Math.min(to[i], other.to[i]) - Math.max(from[i], other.from[i]) > 1e-3f);
        }

        @Override public String toString() {
            return Box.SIDES.get(axis + (sign < 0 ? 0 : 3)) + " of " + Arrays.toString(from) + " - " + Arrays.toString(to);
        }

        /** Faces are only drawn for those they look to. */
        boolean seen(float[] eye, float[] way) {
            if (way[axis] * sign >= 0) return false;
            float far = (at - eye[axis]) / way[axis];
            if (far < 0) return false;
            for (int i = 0; i < 3; i++) {
                float p = eye[i] + far * way[i];
                if (i != axis && (p < from[i] - 1e-3f || p > to[i] + 1e-3f)) return false;
            }
            return true;
        }
    }

    private record Box(float[] from, float[] to, List<Integer> sides) {
        private static final List<String> SIDES = List.of("west", "down", "north", "east", "up", "south");

        Stream<Face> faces() {
            return sides.stream().map(n -> new Face(n % 3, (n < 3 ? from : to)[n % 3], n < 3 ? -1 : 1, from, to));
        }

        boolean holds(float... at) {
            return IntStream.range(0, 3).allMatch(i -> from[i] <= at[i] && at[i] <= to[i]);
        }
    }

    private static List<Box> boxes(Identifier id) {
        return model(id).getAsJsonArray("elements").asList().stream().map(JsonElement::getAsJsonObject)
                .map(box -> new Box(numbers(box.get("from")), numbers(box.get("to")),
                        box.getAsJsonObject("faces").keySet().stream().map(Box.SIDES::indexOf).toList())).toList();
    }

    /** Whether this place is free and has walls on all of its four sides. */
    private static boolean within(List<Box> boxes, float x, float y, float z) {
        if (boxes.stream().anyMatch(box -> box.holds(x, y, z))) return false;
        for (int side = 0; side < 4; side++) {
            float dx = side < 2 ? 2 * side - 1 : 0, dz = side < 2 ? 0 : 2 * side - 5;
            if (IntStream.range(0, 80).mapToObj(i -> i * .2f).noneMatch(far -> boxes.stream()
                    .anyMatch(box -> box.holds(x + far * dx, y, z + far * dz)))) return false;
        }
        return true;
    }

    /** The bar of the stool has the same rows of pixels all around, so that they meet at its ends. */
    @Test void theFootRestGoesAroundItsCorners() {
        JsonObject bar = model(TableModels.STOOL).getAsJsonArray("elements").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(box -> numbers(box.get("to"))[1] == FOOT_REST * 16 && numbers(box.get("from"))[0] == 0).findFirst().orElseThrow();
        JsonObject faces = bar.getAsJsonObject("faces");
        float[] front = numbers(faces.getAsJsonObject("north").get("uv"));
        for (String side : List.of("south", "west", "east")) {
            float[] uv = numbers(faces.getAsJsonObject(side).get("uv"));
            assertArrayEquals(new float[]{front[1], front[3]}, new float[]{uv[1], uv[3]}, side);
        }
    }

    /** The things move as if they were as large as their models. */
    @Test void theModelsAreAsLargeAsTheThings() {
        for (DieKind kind : DieKind.values()) {
            assertTrue(Arrays.deepEquals(new float[][]{{0, 0, 0}, {16, 16, 16}}, bounds(TableModels.die(kind))), kind.id());
        }
        float wide = CupThrow.CUP_W / CupThrow.CUP_H * 8;
        for (TableModels.Set set : TableModels.SETS.values()) {
            assertTrue(Arrays.deepEquals(new float[][]{{8 - wide, 0, 8 - wide}, {8 + wide, 16, 8 + wide}}, bounds(set.cup())),
                    set.cup().toString());
            for (Identifier id : List.of(set.tied(), set.loose(), set.open())) {
                assertEquals(0, bounds(id)[0][1]);
                assertEquals(16, bounds(id)[1][1]);
            }
        }
        assertEquals(Props.SEAT, bounds(TableModels.STOOL)[1][1] / 16 * Props.STOOL, 1e-6f);
        assertTrue(model(TableModels.STOOL).getAsJsonArray("elements").asList().stream()
                .anyMatch(box -> numbers(box.getAsJsonObject().get("to"))[1] == FOOT_REST * 16));
    }
}
