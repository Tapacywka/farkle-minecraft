package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.FarkleGame;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Util;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/** Draws the match in progress on top of its table: the dice, the cups and the arms of the one who plays. */
public final class DiceTableRenderer implements BlockEntityRenderer<DiceTableBlockEntity, DiceTableRenderer.Picture> {
    /** All is worked out while it is drawn, by the clock of the table. */
    public static final class Picture extends BlockEntityRenderState {
        private @Nullable DiceTableBlockEntity table;
    }

    public DiceTableRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** The space that is drawn in: dice, cup and arms reach beyond the block. Called by NeoForge. */
    public AABB getRenderBoundingBox(DiceTableBlockEntity table) {
        return new AABB(table.getBlockPos()).expandTowards(1, 0, 1).inflate(1.5);
    }

    @Override
    public Picture createRenderState() {
        return new Picture();
    }

    @Override
    public void extractRenderState(DiceTableBlockEntity table, Picture picture, float partialTick, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(table, picture, partialTick, camera, cracks);
        picture.table = table;
    }

    @Override
    public void submit(Picture picture, PoseStack pose, SubmitNodeCollector buffers, CameraRenderState camera) {
        DiceTableBlockEntity table = picture.table;
        if (table == null) return;
        FarkleSession session = FarkleClient.at(table);
        TableSetup setup = FarkleClient.setup(table);
        if (session == null && setup == null || table.getLevel() == null) return;

        double surface = setup == null ? session.surface() : setup.middle.y;
        int topLight = Game.light(table.getLevel(), surface < 1 ? table.getBlockPos()
                : table.getBlockPos().above());
        if (setup != null) {
            if (session != null) session.handOver(setup);
            else setup.playing(Set.of());
            setup.render(Util.getMillis(), pose, buffers, topLight);
        }
        if (session == null) return;
        // The pose only holds the offset of the block from the camera.
        Matrix4f toClip = new Matrix4f(camera.projectionMatrix).mul(camera.viewRotationMatrix);
        session.sample();
        if (session.watching()) session.audio.playDue(session.frameTime(), session.table);
        long now = session.frameTime();
        if (session.configuring) {
            session.renderChoice(toClip, pose, buffers, topLight);
            arms(session, now, pose, buffers, topLight);
            return;
        }
        // The match begins on the board only once the pouches are off it.
        if (setup != null && setup.busy() && session.game.phase == FarkleGame.Phase.START) return;
        session.renderStakes(now, pose, buffers, topLight);
        dice(session, now, toClip, pose, buffers, topLight);
        session.fading.render(now, pose, buffers, topLight, session.surface());
        Matrix4f cup = session.cup(now);
        if (cup == null && session.parkedCup(false)) parkedCup(session, false, pose, buffers, topLight);
        if (session.parkedCup(true)) parkedCup(session, true, pose, buffers, topLight);
        if (cup != null) heldCup(session, now, cup, pose, buffers, topLight);
        arms(session, now, pose, buffers, topLight);
    }

    private static void arms(FarkleSession session, long now, PoseStack pose, SubmitNodeCollector buffers, int light) {
        Props.arms(session.ownSide(), session.ownArm(true, now), session.ownArm(false, now), pose, buffers, light);
    }

    private static void dice(FarkleSession session, long now, Matrix4f toClip, PoseStack pose, SubmitNodeCollector buffers,
            int light) {
        for (int i = 0; i < session.dice.length; i++) {
            TableDie die = session.dice[i];
            if (!session.isVisible(i, now)) {
                die.spot.hide();
                continue;
            }
            Vec3 at = session.position(i, now);
            float size = Board.DIE * session.size(i, now);
            if (!session.inCup(i, now)) Props.shadow(pose, buffers, at, size, light, session.surface());
            if (session.game.selected[i]) die.restSpot.project(toClip, pose, die.rest);
            die.spot.project(toClip, pose, at);
            Props.die(session.visibleKind(i), at, session.rotation(i, now), size, pose, buffers, light);
        }
    }

    private static void parkedCup(FarkleSession session, boolean opposite, PoseStack pose, SubmitNodeCollector buffers, int light) {
        Props.standingCup(session.cupMake(opposite), session.side(opposite), session.parkedLoad(opposite), session.cupSize(), pose,
                buffers, light);
    }

    // The cup is posed in table space (see CupThrow).
    private static void heldCup(FarkleSession session, long now, Matrix4f cup, PoseStack pose, SubmitNodeCollector buffers,
            int light) {
        TableSide side = session.side(false);
        Vector3f middle = cup.getTranslation(new Vector3f());
        if (middle.z < .9f) Props.shadow(pose, buffers, side.at(middle), CupThrow.CUP_W, light, side.surface());
        pose.pushPose();
        side.enter(pose);
        pose.mulPose(cup);
        for (int i = 0; i < session.dice.length; i++) {
            Matrix4f inside = session.insideCup(i, now);
            if (inside == null) break;
            Vec3 at = new Vec3(inside.getTranslation(new Vector3f()));
            Quaternionf turn = inside.getNormalizedRotation(new Quaternionf());
            Props.die(session.loadedKind(i), at, turn, Board.DIE, pose, buffers, light);
        }
        Props.cup(session.cupMake(false), pose, buffers, light);
        pose.popPose();
    }
}
