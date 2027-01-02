package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws the things one plays with: dice, cups, pouches, the stool and the viewer's own arms. */
public final class Props {
    private static final Identifier SHADOW = FarkleMod.id("textures/entity/contact.png");
    /** The height of the seat of a stool, and how much of its cube that is. */
    static final float SEAT = 9 / 16f, STOOL = SEAT * 16 / 19;
    /** How far the peg on its side stands out. */
    private static final float PEG = 5 * STOOL / 16;

    private Props() {
    }

    /** A model that is this much larger than it is made, with this point of its cube at the origin of the pose. */
    private static void draw(Identifier model, float scale, float height, PoseStack pose, SubmitNodeCollector buffers,
            int light) {
        pose.pushPose();
        pose.scale(scale, scale, scale);
        pose.translate(-.5f, -height, -.5f);
        TableModels.draw(model, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** A die of one block, or as large as the pose makes it. */
    static void die(DieKind kind, PoseStack pose, SubmitNodeCollector buffers, int light) {
        draw(TableModels.die(kind), 1, .5f, pose, buffers, light);
    }

    /** A die with this edge, at a place relative to the pose. */
    static void die(DieKind kind, Vec3 at, Quaternionf turn, float size, PoseStack pose, SubmitNodeCollector buffers, int light) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.last().rotate(turn);
        pose.scale(size, size, size);
        die(kind, pose, buffers, light);
        pose.popPose();
    }

    /**
     * The pouch as large as on the table, its bottom at the origin of the pose.
     *
     * @param loose 0 = tied, 1 = its mouth is open
     */
    static void pouch(PouchKind make, float loose, PoseStack pose, SubmitNodeCollector buffers, int light) {
        var set = TableModels.SETS.get(make);
        draw(loose < .25f ? set.tied() : loose < .75f ? set.loose() : set.open(), PouchMotion.HEM, 0, pose, buffers, light);
    }

    /** The pouch as somebody holds it who looks into it, around the origin of the pose. */
    static void heldPouch(PouchKind make, float loose, PoseStack pose, SubmitNodeCollector buffers, int light) {
        pose.pushPose();
        pose.translate(0, -PouchGrip.DEEP, 0);
        pose.scale(PouchGrip.LARGE, PouchGrip.LARGE, PouchGrip.LARGE);
        pouch(make, loose, pose, buffers, light);
        pose.popPose();
    }

    /** A cup at this side of the table with the first of these dice in it. */
    static void cup(PouchKind make, TableSide side, Matrix4f cup, PackedDie @Nullable [] dice, int count, PoseStack pose,
            SubmitNodeCollector buffers, int light) {
        shadow(pose, buffers, side.at(cup.getTranslation(new Vector3f())), CupThrow.CUP_W * cup.getScale(new Vector3f()).x, light,
                side.surface());
        pose.pushPose();
        side.enter(pose);
        pose.mulPose(cup);
        cup(make, dice, count, pose, buffers, light);
        pose.popPose();
    }

    /** A cup in its place on the board, with this part of its size. */
    static void standingCup(PouchKind make, TableSide side, PackedDie @Nullable [] dice, float size, PoseStack pose,
            SubmitNodeCollector buffers, int light) {
        if (size <= 0) return;
        Matrix4f cup = CupCycle.parked().translate(0, (size - 1) * CupThrow.CUP_H / 2, 0).scale(size);
        cup(make, side, cup, dice, dice == null ? 0 : dice.length, pose, buffers, light);
    }

    /** The same with the middle of the cup at the origin of the pose, and without a shadow. */
    static void cup(PouchKind make, PackedDie @Nullable [] dice, int count, PoseStack pose, SubmitNodeCollector buffers, int light) {
        for (int i = 0; i < count; i++) {
            Vec3 rest = new Vec3(CupLoad.rest(i, dice.length));
            die(dice[i].kind(), rest, dice[i].rotation(), Board.DIE, pose, buffers, light);
        }
        cup(make, pose, buffers, light);
    }

    static void cup(PouchKind make, PoseStack pose, SubmitNodeCollector buffers, int light) {
        draw(TableModels.SETS.get(make).cup(), CupThrow.CUP_H, .5f, pose, buffers, light);
    }

    /** The stool of a player at a table, whose place on the floor is the origin of the pose. The table is towards -z. */
    static void stool(PoseStack pose, SubmitNodeCollector buffers, int light) {
        draw(TableModels.STOOL, STOOL, 0, pose, buffers, light);
    }

    /** What a pouch with its cord at this place hangs on, from where the stool is drawn. */
    static void peg(Vector3f pouch, PoseStack pose, SubmitNodeCollector buffers, int light) {
        pose.pushPose();
        pose.translate(-STOOL / 2 - PEG / 2, pouch.y + .72f * PouchMotion.SMALL * PouchMotion.HEM + 1, pouch.z - PlayerReach.STOOL);
        draw(TableModels.PEG, STOOL, .5f, pose, buffers, light);
        pose.popPose();
    }

    /** The same in the table space of the viewer. */
    static void arms(TableSide side, @Nullable Matrix4f left, @Nullable Matrix4f right, PoseStack pose, SubmitNodeCollector buffers,
            int light) {
        pose.pushPose();
        side.enter(pose);
        arms(left, right, pose, buffers, light);
        pose.popPose();
    }

    /** The viewer's own arms, each unless it is null. */
    static void arms(@Nullable Matrix4f left, @Nullable Matrix4f right, PoseStack pose, SubmitNodeCollector buffers, int light) {
        if (left == null && right == null) return;
        AbstractClientPlayer player = Minecraft.getInstance().player;
        boolean slim = player.getSkin().model() == PlayerModelType.SLIM;
        if (left != null) arm(player, true, slim ? CupThrow.fitSlim(left, true) : left, pose, buffers, light);
        if (right != null) arm(player, false, slim ? CupThrow.fitSlim(right, false) : right, pose, buffers, light);
    }

    /** Where the arm of the game ends at the shoulder, seen from its joint. */
    private static final float TOP = -2 / 16f;

    // The model belongs to all players and is posed right before it is drawn, so that nobody else has moved it since.
    private static void arm(AbstractClientPlayer player, boolean left, Matrix4f place, PoseStack pose, SubmitNodeCollector buffers,
            int light) {
        PlayerModel model = Game.renderer(player).getModel();
        ModelPart arm = left ? model.leftArm : model.rightArm, sleeve = left ? model.leftSleeve : model.rightSleeve;
        boolean clothed = player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE);
        pose.pushPose();
        pose.mulPose(place);
        buffers.submitCustomGeometry(pose, RenderTypes.entityTranslucent(player.getSkin().body().texturePath()), (at, out) -> {
            arm.resetPose();
            arm.zRot = left ? -.1f : .1f;
            arm.visible = true;
            sleeve.visible = clothed;
            PoseStack own = new PoseStack();
            own.last().set(at);
            arm.render(own, out, light, OverlayTexture.NO_OVERLAY);
            // Beyond the shoulder follows its reflection: the end of it stays out of the picture, and no pixel gets longer for that.
            arm.translateAndRotate(own);
            own.translate(0, TOP, 0);
            own.scale(1, -1, 1);
            own.translate(0, -TOP, 0);
            arm.loadPose(PartPose.ZERO);
            arm.render(own, out, light, OverlayTexture.NO_OVERLAY);
        });
        pose.popPose();
    }

    /** A soft dark spot on the board below something. The higher that is, the larger and fainter. */
    static void shadow(PoseStack pose, SubmitNodeCollector buffers, Vec3 at, float size, int light, float floor) {
        float height = Math.max(0, (float) at.y - floor - size / 2);
        int alpha = Math.round(245 * Math.max(0, 1 - height * 2.4f));
        if (alpha == 0) return;
        float r = size * .96f + height * .12f;
        // This type writes no depth: shadows in one plane blend.
        buffers.submitCustomGeometry(pose, RenderTypes.entityShadow(SHADOW), (spot, out) -> {
            for (int i = 0; i < 4; i++) {
                int u = i / 2, v = (i ^ u) & 1;
                out.addVertex(spot, (float) at.x + (2 * u - 1) * r, floor + .002f, (float) at.z + (2 * v - 1) * r)
                        .setColor(0, 0, 0, alpha).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(spot, 0, 1, 0);
            }
        });
    }
}
