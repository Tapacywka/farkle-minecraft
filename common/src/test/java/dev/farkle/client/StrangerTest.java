package dev.farkle.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StrangerTest {
    private static Matrix4f place(ModelPart part) {
        return new Matrix4f().translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot);
    }

    /** Whoever sits across from them sees all of the face, however they nod, lean and turn. */
    @Test void theClothesNeverCoverTheFace() {
        Stranger.model = new PlayerModel<>(LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64)
                .bakeRoot(), false);
        Stranger.shape = Stranger.shape().bakeRoot();
        var body = Stranger.model.body;
        var head = Stranger.model.head;
        AABB[] boxes = {new AABB(-6, .4, -4, 6, 6.4, 4), new AABB(-5, .5, -3, 5, 11.5, 3) };
        String[] names = {"mantle", "robe"};
        for (int lean = -10; lean <= 50; lean += 5) for (int nod = lean - 25; nod <= lean
                + 45; nod += 5) for (int turn = -40; turn <= 40; turn += 10) {
            body.setRotation((float) Math.toRadians(lean), 0, 0);
            head.setRotation((float) Math.toRadians(nod), (float) Math.toRadians(turn), 0);
            new Stranger(BlockPos.ZERO).dress(1, 10);
            Matrix4f dark = place(Stranger.shape.getChild("dark"));
            for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) {
                Vector3f p = dark.transformPosition(new Vector3f(i - 3.5f, j - 7.5f, -3.55f));
                for (int b = 0; b < 2; b++) {
                    Matrix4f in = place(Stranger.shape.getChild(names[b])).invert();
                    Vec3 from = new Vec3(in.transformPosition(new Vector3f(p))),
                            eye = new Vec3(in.transformPosition(new Vector3f(0, -4, -38)));
                    assertFalse(boxes[b].contains(from) || boxes[b].clip(from, eye).isPresent(),
                            names[b] + " over the face, lean " + lean + " nod " + nod + " turn " + turn);
                }
            }
        }
        Stranger.model = null;
        Stranger.shape = null;
    }
}
