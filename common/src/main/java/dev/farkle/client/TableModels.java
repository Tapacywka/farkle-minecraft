package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The models of the things on and at a table: ordinary ones like those of items, each as large as a block. See
 * tools/things.mjs.
 */
public final class TableModels {
    static final ResourceLocation CUP = model("cup"), POUCH = model("dice_pouch"), LOOSE_POUCH = model("loose_pouch"),
            OPEN_POUCH = model("open_pouch"), STOOL = model("stool");
    private static final Direction[] SIDES = Stream.concat(Stream.of((Direction) null), Arrays.stream(Direction.values()))
            .toArray(Direction[]::new);
    private static final RandomSource RANDOM = RandomSource.create();
    /** Gives a model after all have been loaded. */
    public static Function<ResourceLocation, BakedModel> loaded;

    private TableModels() {
    }

    private static ResourceLocation model(String name) {
        return FarkleMod.id("item/" + name);
    }

    static ResourceLocation die(DieKind kind) {
        return model(kind.id());
    }

    /** The texture of one face. */
    static ResourceLocation texture(DieKind kind, int face) {
        return FarkleMod.id("textures/item/" + kind.id() + "/" + face + ".png");
    }

    /** Those the game has to load. */
    public static List<ResourceLocation> all() {
        return Stream.concat(Stream.of(CUP, POUCH, LOOSE_POUCH, OPEN_POUCH, STOOL),
                Arrays.stream(DieKind.values()).map(TableModels::die)).toList();
    }

    /** Draws a model in the cube of one block it is made for. */
    static void draw(ResourceLocation id, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BakedModel model = loaded.apply(id);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
        for (Direction side : SIDES) for (BakedQuad quad : model.getQuads(null, side, RANDOM)) {
            out.putBulkData(pose.last(), quad, 1, 1, 1, 1, light, overlay);
        }
    }
}
