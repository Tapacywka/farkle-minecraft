package dev.farkle.client;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.farkle.FarkleMod;
import dev.farkle.block.DiceTableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Draws the dice of the game in progress on top of its table, and the arms of the one who plays with the dice cup. */
public class DiceTableRenderer implements BlockEntityRenderer<DiceTableBlockEntity> {

    private static final ResourceLocation DIE_TEXTURE = FarkleMod.id("textures/entity/carved_die.png");
    private static final ResourceLocation CUP_TEXTURE = FarkleMod.id("textures/entity/leather_beaker.png");
    private static final ResourceLocation GHOST_CUP = FarkleMod.id("textures/entity/ghost_cup.png"), GHOST_DIE = FarkleMod.id("textures/entity/ghost_die.png");
    private static final ResourceLocation POUCH = FarkleMod.id("textures/entity/pouch_leather.png");
    private static final Sack TIED = new Sack(0, 0), OPEN = new Sack(1, 0);
    private static final ResourceLocation SHADOW = FarkleMod.id("textures/entity/contact.png");

    /**
     * Whose cup and dice these are. Those of the stranger have their own colours, and come and go with their owner.
     *
     * @param shown how much of them is here, 0..1
     */
    record Make(boolean ghostly, float shown) {
        static final Make SOLID = new Make(false, 1);

        private void draw(TableMeshes mesh, ResourceLocation texture, PoseStack pose, MultiBufferSource buffers, int light) {
            var type = shown < 1 ? RenderType.entityTranslucent(texture) : RenderType.entityCutout(texture);
            mesh.draw(pose.last(), buffers.getBuffer(type), light, OverlayTexture.NO_OVERLAY, FastColor.ARGB32.color(Math.round(255 * shown), 0xFFFFFF));
        }
    }

    public DiceTableRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** NeoForge asks for this before drawing: dice, cup and arms reach beyond the block of the block entity. */
    public net.minecraft.world.phys.AABB getRenderBoundingBox(DiceTableBlockEntity table) {
        return new net.minecraft.world.phys.AABB(table.getBlockPos()).expandTowards(1, 0, 1).inflate(1.5);
    }

    @Override
    public void render(DiceTableBlockEntity table, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        FarkleSession session = FarkleClient.at(table);
        TableSetup setup = FarkleClient.setup(table);
        if (session == null && setup == null || table.getLevel() == null) {
            return;
        }

        double surface = setup == null ? session.surface() : setup.middle.y;
        int topLight = LevelRenderer.getLightColor(table.getLevel(), surface < 1 ? table.getBlockPos() : table.getBlockPos().above());
        if (setup != null) setup.render(net.minecraft.Util.getMillis(), pose, buffers, topLight);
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
        if (setup != null && setup.busy(now) && session.game.phase == dev.farkle.game.FarkleGame.Phase.START) {
            session.stranger.renderAlone(now, pose, buffers, topLight);
            return;
        }
        Make make = session.make(false);
        for (int i = 0; i < 6; i++) {
            FarkleSession.Die die = session.dice[i];
            if (!session.isVisible(i, now)) {
                die.screenR = 0;
                continue;
            }
            Vec3 p = session.position(i, now);
            pose.pushPose();
            if (!session.inCup(i, now)) shadow(pose, buffers, p, FarkleSession.DIE, topLight, session.surface(), make);
            if (session.game.selected[i]) {
                Vector4f rest = toClip.transform(pose.last().pose().transform(new Vector4f(
                        (float)die.rest.x, (float)die.rest.y, (float)die.rest.z, 1)));
                Window window = Minecraft.getInstance().getWindow();
                die.restX = (rest.x / rest.w + 1) * 0.5f * window.getGuiScaledWidth();
                die.restY = (1 - rest.y / rest.w) * 0.5f * window.getGuiScaledHeight();
            }
            pose.translate(p.x, p.y, p.z);
            project(toClip, pose, die);
            pose.mulPose(session.rotation(i, now));
            pose.scale(FarkleSession.DIE, FarkleSession.DIE, FarkleSession.DIE);
            die(session.visibleKind(i), make, pose, buffers, topLight);
            pose.popPose();
        }
        float fade = session.fade(now);
        if (fade > 0) for (var ghost : session.ghosts) {
            float size = FarkleSession.DIE * fade;
            Vec3 p = ghost.at().subtract(0, (FarkleSession.DIE - size) / 2, 0);
            shadow(pose, buffers, p, size, topLight, session.surface(), ghost.make());
            pose.pushPose();
            pose.translate(p.x, p.y, p.z);
            pose.mulPose(ghost.turn());
            pose.scale(size, size, size);
            die(ghost.kind(), ghost.make(), pose, buffers, topLight);
            pose.popPose();
        }
        Matrix4f cup = session.cup(now);
        if (cup == null && session.parkedCup(false)) parked(session, false, pose, buffers, topLight);
        if (session.parkedCup(true)) parked(session, true, pose, buffers, topLight);
        Matrix4f left = session.arm(true, now);
        Matrix4f right = session.arm(false, now);
        if (cup != null || left != null || right != null) {
            renderHands(session, cup, left, right, pose, buffers, topLight);
        }
        // Last, because everything else can be seen through them.
        session.stranger.render(now, pose, buffers, topLight);
    }

    private static void parked(FarkleSession session, boolean opposite, PoseStack pose, MultiBufferSource buffers, int light) {
        Vector3f center = new Vector3f(CupThrow.REST);
        if (opposite) center.mul(-1,1,-1);
        Vec3 at = session.fromTable(center);
        Make make = session.make(opposite);
        shadow(pose,buffers,at,CupThrow.CUP_W * session.cupSize(),light,session.surface(),make);
        pose.pushPose();
        pose.translate(at.x,at.y,at.z);
        var facing = session.tableRotation();
        if (opposite) facing.rotateY(net.minecraft.util.Mth.PI);
        pose.mulPose(facing);
        float size = session.cupSize();
        pose.translate(0, (size - 1) * CupThrow.CUP_H / 2, 0);
        pose.scale(size, size, size);
        var stored = session.parkedLoad(opposite);
        filledCup(stored,stored == null ? 0 : stored.length,make,pose,buffers,light);
        pose.popPose();
    }

    private static void cupMesh(Make make, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.scale(CupThrow.CUP_W, CupThrow.CUP_H, CupThrow.CUP_W);
        make.draw(TableMeshes.CUP, make.ghostly ? GHOST_CUP : CUP_TEXTURE, pose, buffers, light);
    }

    // Cup and forearm are posed in table space (see CupThrow): origin at the middle of the table top.
    static void renderHands(FarkleSession session, Matrix4f cup, Matrix4f left, Matrix4f arm,
                                    PoseStack pose, MultiBufferSource buffers, int light) {
        if (cup != null) {
            Vector3f center = cup.getTranslation(new Vector3f());
            if (center.z < 0.9f) shadow(pose, buffers, session.fromTable(center), CupThrow.CUP_W, light, session.surface(), session.make(false));
        }
        Vec3 top = session.fromTable(new Vector3f());
        pose.pushPose();
        pose.translate(top.x, top.y, top.z);
        pose.mulPose(session.tableRotation());

        // Another person reaches with the arms of their own body (see PlayerReach).
        if (!session.otherHands()) arms(left, arm, pose, buffers, light);
        if (cup != null) {
            pose.pushPose();
            pose.mulPose(cup);
            for (int i = 0; i < session.dice.length; i++) {
                Matrix4f inside = session.insideCup(i, session.frameTime());
                if (inside == null) break;
                pose.pushPose();
                pose.mulPose(inside);
                pose.scale(FarkleSession.DIE, FarkleSession.DIE, FarkleSession.DIE);
                die(session.loadedKind(i), session.make(false), pose, buffers, light);
                pose.popPose();
            }
            cupMesh(session.make(false),pose,buffers,light);
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * The pouch as a thing, in a cube of one block around the origin.
     *
     * @param open with its neck loose, for the hand that takes dice out of it
     */
    public static void bag(boolean open, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(0, -.45, 0);
        pose.scale(3.3f, 3.3f, 3.3f);
        bag(open ? OPEN : TIED, pose, buffers, light, overlay);
        pose.popPose();
    }

    static void bag(Sack sack, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        sack.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(POUCH)), light, overlay);
    }

    /** A cup in table space with the first of these dice in it. */
    static void cup(PouchSpread.Side side, Matrix4f cup, FarkleSession.PackedDie[] dice, int count,
                    PoseStack pose, MultiBufferSource buffers, int light) {
        cup(side, cup, dice, count, Make.SOLID, pose, buffers, light);
    }

    static void cup(PouchSpread.Side side, Matrix4f cup, FarkleSession.PackedDie[] dice, int count, Make make,
                    PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 at = side.at(cup.getTranslation(new Vector3f()));
        shadow(pose,buffers,at,CupThrow.CUP_W,light,(float)side.middle().y,make);
        pose.pushPose();
        pose.translate(side.middle().x,side.middle().y,side.middle().z);
        pose.mulPose(side.turn());
        pose.mulPose(cup);
        filledCup(dice,count,make,pose,buffers,light);
        pose.popPose();
    }

    private static void filledCup(FarkleSession.PackedDie[] dice, int count, Make make, PoseStack pose, MultiBufferSource buffers, int light) {
        for (int i=0; i<count; i++) {
            var atRest = CupLoad.rest(i,dice.length);
            pose.pushPose();
            pose.translate(atRest.x,atRest.y,atRest.z);
            pose.mulPose(dice[i].rotation());
            pose.scale(FarkleSession.DIE, FarkleSession.DIE, FarkleSession.DIE);
            die(dice[i].kind(),make,pose,buffers,light);
            pose.popPose();
        }
        cupMesh(make,pose,buffers,light);
    }

    static void stool(PoseStack pose, MultiBufferSource buffers, int light) {
        TableMeshes.STOOL.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(
                FarkleMod.id("textures/block/tavern_frame.png"))), light, OverlayTexture.NO_OVERLAY);
    }

    static ResourceLocation dieTexture(dev.farkle.game.DieKind kind) {
        return kind == dev.farkle.game.DieKind.ORDINARY ? DIE_TEXTURE
                : FarkleMod.id("textures/entity/" + kind.id() + ".png");
    }

    static void die(dev.farkle.game.DieKind kind, PoseStack pose, MultiBufferSource buffers, int light) {
        die(kind, pose, buffers, light, OverlayTexture.NO_OVERLAY);
    }

    public static void die(dev.farkle.game.DieKind kind, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        TableMeshes.DIE.draw(pose.last(), buffers.getBuffer(RenderType.entityCutout(dieTexture(kind))), light, overlay);
    }

    private static void die(dev.farkle.game.DieKind kind, Make make, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!make.ghostly) {
            die(kind, pose, buffers, light);
            return;
        }
        make.draw(TableMeshes.DIE, GHOST_DIE, pose, buffers, light);
    }

    static void arms(Matrix4f left, Matrix4f arm, PoseStack pose, MultiBufferSource buffers, int light) {
        AbstractClientPlayer player = Minecraft.getInstance().player;
        var renderer = (PlayerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        if (left != null) {
            pose.pushPose();
            pose.mulPose(slim ? CupThrow.fitSlim(left, true) : left);
            renderer.renderLeftHand(pose, buffers, light, player);
            pose.popPose();
        }
        if (arm != null) {
            pose.pushPose();
            pose.mulPose(slim ? CupThrow.fitSlim(arm, false) : arm);
            renderer.renderRightHand(pose, buffers, light, player);
            pose.popPose();
        }
    }

    static void project(Matrix4f toClip, PoseStack pose, FarkleSession.Die die) {
        Vector4f clip = toClip.transform(pose.last().pose().transform(new Vector4f(0, 0, 0, 1)));
        if (clip.w <= 0.01f) {
            die.screenR = 0;
            return;
        }
        Window window = Minecraft.getInstance().getWindow();
        die.screenX = (clip.x / clip.w * 0.5f + 0.5f) * window.getGuiScaledWidth();
        die.screenY = (0.5f - clip.y / clip.w * 0.5f) * window.getGuiScaledHeight();
        // m11 = 1 / tan(fov / 2): converts the die size at this depth to screen height
        die.screenR = Math.max(6, FarkleSession.DIE * RenderSystem.getProjectionMatrix().m11() / clip.w * 0.5f * window.getGuiScaledHeight());
    }

    static void shadow(PoseStack pose, MultiBufferSource buffers, Vec3 p, float size, int light, float floor) {
        shadow(pose, buffers, p, size, light, floor, Make.SOLID);
    }

    private static void shadow(PoseStack pose, MultiBufferSource buffers, Vec3 p, float size, int light, float floor, Make make) {
        float height = Math.max(0, (float)p.y - floor - size/2);
        int alpha = Math.round(245 * make.shown * Math.max(0, 1 - height * 2.4f));
        if (alpha == 0) return;
        float r = size * 0.96f + height * 0.12f;
        // Shadows lie in one plane: this type leaves the depth alone, so they blend instead of flickering.
        VertexConsumer out = buffers.getBuffer(RenderType.entityShadow(SHADOW));
        for (int i=0; i<4; i++) {
            int u = i/2, v = (i ^ u) & 1;
            out.addVertex(pose.last(), (float)p.x + (2*u-1)*r, floor+.002f, (float)p.z + (2*v-1)*r)
                    .setColor(0,0,0,alpha).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose.last(),0,1,0);
        }
    }
}
