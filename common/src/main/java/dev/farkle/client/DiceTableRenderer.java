package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.block.DiceTableBlockEntity;
import dev.farkle.game.FarkleGame;
import net.minecraft.Util;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws the match in progress on top of its table: the dice, the cups and the arms of the one who plays. */
public final class DiceTableRenderer implements BlockEntityRenderer<DiceTableBlockEntity> {
    public DiceTableRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** The space that is drawn in: dice, cup and arms reach beyond the block. Called by NeoForge. */
    public AABB getRenderBoundingBox(DiceTableBlockEntity table) {
        return new AABB(table.getBlockPos()).expandTowards(1, 0, 1).inflate(1.5);
    }

    @Override
    public void render(DiceTableBlockEntity table, float partialTick, PoseStack pose, MultiBufferSource block, int light,
            int overlay) {
        FarkleSession session = FarkleClient.at(table);
        TableSetup setup = FarkleClient.setup(table);
        if (session == null && setup == null || table.getLevel() == null) return;

        MultiBufferSource buffers = ShaderPass.likeCreatures(block);

        double surface = setup == null ? session.surface() : setup.middle.y;
        int topLight = LevelRenderer.getLightColor(table.getLevel(), surface < 1 ? table.getBlockPos()
                : table.getBlockPos().above());
        if (setup != null) setup.render(Util.getMillis(), pose, buffers, topLight);
        if (session == null) return;
        // The level renderer puts the view rotation in the model-view matrix; the pose only holds the block offset.
        Matrix4f toClip = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        session.sample();
        if (session.watching()) session.audio.playDue(session.frameTime(), session.table);
        long now = session.frameTime();
        if (session.configuring) {
            session.renderChoice(toClip, pose, buffers, topLight);
            session.stranger.renderAlone(now, pose, buffers, topLight); // on their way in or out
            return;
        }
        // The match begins on the board only once the pouches are off it.
        if (setup != null && setup.busy(now) && session.game.phase == FarkleGame.Phase.START) {
            session.stranger.renderAlone(now, pose, buffers, topLight);
            return;
        }
        dice(session, now, toClip, pose, buffers, topLight);
        session.fading.render(now, pose, buffers, topLight, session.surface());
        Matrix4f cup = session.cup(now);
        if (cup == null && session.parkedCup(false)) parkedCup(session, false, pose, buffers, topLight);
        if (session.parkedCup(true)) parkedCup(session, true, pose, buffers, topLight);
        hands(session, now, cup, pose, buffers, topLight);
        // The translucent one comes last.
        session.stranger.render(now, pose, buffers, topLight);
    }

    private static void dice(FarkleSession session, long now, Matrix4f toClip, PoseStack pose, MultiBufferSource buffers,
            int light) {
        Props.Make make = session.make(false);
        for (int i = 0; i < session.dice.length; i++) {
            TableDie die = session.dice[i];
            if (!session.isVisible(i, now)) {
                die.spot.hide();
                continue;
            }
            Vec3 at = session.position(i, now);
            if (!session.inCup(i, now)) Props.shadow(pose, buffers, at, Board.DIE, light, session.surface(), make);
            if (session.game.selected[i]) die.restSpot.project(toClip, pose, die.rest);
            die.spot.project(toClip, pose, at);
            Props.die(session.visibleKind(i), make, at, session.rotation(i, now), Board.DIE, pose, buffers, light);
        }
    }

    private static void parkedCup(FarkleSession session, boolean opposite, PoseStack pose, MultiBufferSource buffers, int light) {
        TableSide side = session.side(opposite);
        Vec3 at = side.at(CupThrow.REST);
        Props.Make make = session.make(opposite);
        float size = session.cupSize();
        Props.shadow(pose, buffers, at, CupThrow.CUP_W * size, light, side.surface(), make);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(side.turn());
        pose.translate(0, (size - 1) * CupThrow.CUP_H / 2, 0);
        pose.scale(size, size, size);
        PackedDie[] stored = session.parkedLoad(opposite);
        Props.cup(stored, stored == null ? 0 : stored.length, make, pose, buffers, light);
        pose.popPose();
    }

    // Cup and arms are posed in table space (see CupThrow).
    private static void hands(FarkleSession session, long now, @Nullable Matrix4f cup, PoseStack pose, MultiBufferSource buffers,
            int light) {
        TableSide side = session.side(false);
        Props.Make make = session.make(false);
        if (cup != null) {
            Vector3f middle = cup.getTranslation(new Vector3f());
            if (middle.z < .9f) Props.shadow(pose, buffers, side.at(middle), CupThrow.CUP_W, light, side.surface(), make);
        }
        pose.pushPose();
        pose.translate(side.middle().x, side.middle().y, side.middle().z);
        pose.mulPose(side.turn());
        // Another person reaches with the arms of their own body (see PlayerReach).
        if (!session.otherHands()) Props.arms(session.arm(true, now), session.arm(false, now), pose, buffers, light);
        if (cup != null) {
            pose.mulPose(cup);
            for (int i = 0; i < session.dice.length; i++) {
                Matrix4f inside = session.insideCup(i, now);
                if (inside == null) break;
                Vec3 at = new Vec3(inside.getTranslation(new Vector3f()));
                Quaternionf turn = inside.getNormalizedRotation(new Quaternionf());
                Props.die(session.loadedKind(i), make, at, turn, Board.DIE, pose, buffers, light);
            }
            Props.cup(make, pose, buffers, light);
        }
        pose.popPose();
    }
}
