package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The models of the things on and at a table: ordinary ones like those of items, each as large as a block.
 */
public final class TableModels {
    /** What is of the same make: a cup, and a pouch that is tied, loose or has its mouth open. */
    record Set(Identifier cup, Identifier tied, Identifier loose, Identifier open) {
        private Set(PouchKind make) {
            this(FarkleMod.id(make.part("cup")), FarkleMod.id(make.id()), FarkleMod.id(make.part("loose_pouch")),
                    FarkleMod.id(make.part("open_pouch")));
        }

        Stream<Identifier> all() {
            return Stream.of(cup, tied, loose, open);
        }
    }

    /** What a model looks like, until the resources of the game are loaded anew. */
    private record Look(ItemModel model, ItemStackRenderState state) {
    }

    static final Map<PouchKind, Set> SETS = new EnumMap<>(PouchKind.class);

    static {
        for (PouchKind make : PouchKind.values()) SETS.put(make, new Set(make));
    }

    static final Identifier STOOL = FarkleMod.id("stool"), PEG = FarkleMod.id("stool_peg");
    private static final Map<Identifier, Look> LOOKS = new HashMap<>();

    private TableModels() {
    }

    static Identifier die(DieKind kind) {
        return FarkleMod.id(kind.id());
    }

    /** The texture of one face. */
    static Identifier texture(DieKind kind, int face) {
        return FarkleMod.id("textures/item/" + kind.id() + "/" + face + ".png");
    }

    /** Draws a model, or how an item of this name looks, in the cube of one block it is made for. */
    static void draw(Identifier id, PoseStack pose, SubmitNodeCollector buffers, int light, int overlay) {
        Minecraft game = Minecraft.getInstance();
        ItemModel model = game.getModelManager().getItemModel(id);
        Look look = LOOKS.get(id);
        if (look == null || look.model != model) {
            // Any item can look like any of them.
            ItemStack stack = new ItemStack(Items.STICK);
            stack.set(DataComponents.ITEM_MODEL, id);
            look = new Look(model, state(stack));
            LOOKS.put(id, look);
        }
        pose.pushPose();
        pose.translate(.5f, .5f, .5f);
        look.state.submit(pose, buffers, light, overlay, 0);
        pose.popPose();
    }

    private static ItemStackRenderState state(ItemStack stack) {
        Minecraft game = Minecraft.getInstance();
        ItemStackRenderState state = new ItemStackRenderState();
        game.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.NONE, game.level, null, 0);
        return state;
    }
}
