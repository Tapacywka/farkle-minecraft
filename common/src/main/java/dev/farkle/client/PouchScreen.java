package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.DicePouch;
import dev.farkle.game.DieKind;
import dev.farkle.table.TableNet;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** First-person inspection, also usable when the player's world camera is in third person. */
public final class PouchScreen extends DrawnScreen {
    private boolean hidden;
    private final DieHint hint = new DieHint();
    private final InteractionHand hand;
    private List<DieKind> dice = List.of();
    private int index, next;
    private float yaw = -.5f, pitch = .6f;
    private final PouchGrip.Clock clock = new PouchGrip.Clock(Util.getMillis());
    // What those around have been told.
    private int toldDie = -1;
    private float toldYaw, toldPitch;
    private long toldAt;

    PouchScreen(InteractionHand hand) {
        super(Component.translatable("item.farkle.dice_pouch"));
        this.hand = hand;
    }

    @Override
    public void added() {
        hidden = Game.hidesHud();
        Game.hideHud(true);
    }

    @Override
    public void removed() {
        Game.hideHud(hidden);
        if (!clock.closing()) tell(false);
    }

    @Override
    public void onClose() {
        if (clock.closing()) return;
        clock.close(Util.getMillis());
        tell(false);
    }

    private void tell(boolean open) {
        if (minecraft == null || minecraft.getConnection() == null) return;
        toldDie = next;
        toldYaw = yaw;
        toldPitch = pitch;
        toldAt = Util.getMillis();
        TableNet.toServer.accept(new TableNet.Inspect(hand == InteractionHand.OFF_HAND, open, next, yaw, pitch));
    }

    /** Tells the others: up to ten times a second while the die is turned, and once a second. */
    private void tellNews() {
        long since = Util.getMillis() - toldAt;
        boolean turned = Math.abs(yaw - toldYaw) + Math.abs(pitch - toldPitch) > .02f;
        if (!clock.closing() && (toldDie != next || turned && since >= 100 || since >= 1000)) tell(true);
    }

    /** Called before the first picture. */
    @Override
    protected void init() {
        lookInside();
    }

    private void lookInside() {
        dice = DicePouch.contents(minecraft.player.getItemInHand(hand));
        if (index >= dice.size() || next >= dice.size()) index = next = 0;
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive()
                || !DicePouch.is(minecraft.player.getItemInHand(hand))
                || clock.done(Util.getMillis())) {
            super.onClose();
            return;
        }
        lookInside();
        tellNews();
    }

    static Matrix4f arm(Vector3f at, boolean left) {
        var direction = new Vector3f(at).sub(left ? -.7f : .7f, -.62f, .8f).normalize();
        // The fist is at the contact point, the shoulder off camera.
        float length = Math.max(1f, (at.y + .76f) / (CupThrow.ARM_LENGTH * direction.y));
        return CupThrow.reach(at, direction, left).translate(0, .75f, 0)
                .scale(1, length, 1).translate(0, -.75f, 0);
    }

    @Override
    protected void draw(GuiGraphicsExtractor g, int x, int y) {
        long now = Util.getMillis();
        if (clock.drawn(now)) index = next;
        float size = Math.min(height * .83f, width * .7f);
        g.guiRenderState.addPicturesInPictureState(new HandPicture(width, height, size,
                (pose, buffers) -> hands(pose, buffers, height / size, now)));
        // The text is in front of the arms.
        g.nextStratum();
        Canvas canvas = Canvas.of(font, width, height);
        int wide = canvas.width(), high = canvas.height();
        canvas.begin(g);
        if (dice.isEmpty()) Hud.line(g, font, Component.translatable("farkle.pouch.empty"), wide, 18);
        else hint.draw(g, font, wide, dice.get(index), "   " + (index + 1) + " / " + dice.size(),
                minecraft.hasShiftDown(), false, now);
        Hud.line(g, font, Component.translatable("farkle.pouch.instructions"), wide, high - 34);
        Hud.line(g, font, Component.translatable("farkle.pouch.look"), wide, high - 17);
        canvas.end(g);
    }

    /** @param high how high the window is, compared to one block */
    private void hands(PoseStack pose, SubmitNodeCollector buffers, float high, long now) {
        if (minecraft.player == null) return;
        float rise = clock.rise(now);
        var grip = clock.grip(now, yaw, pitch);
        var center = grip.bag();
        int light = LightCoordsUtil.FULL_BRIGHT;
        // It comes from where the game draws it in the hand, as large as it is there.
        boolean left = (hand == InteractionHand.MAIN_HAND) == (minecraft.player.getMainArm() == HumanoidArm.LEFT);
        Vector3f at = new Vector3f((left ? -.594f : .594f) * high, -.33f * high, 0).lerp(center, rise);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.last().rotate(PouchGrip.held(left).slerp(grip.tilt(), rise));
        float grown = Mth.lerp(rise, .92f * high, 1);
        pose.scale(grown, grown, grown);
        Props.heldPouch(DicePouch.make(minecraft.player.getItemInHand(hand)), PouchGrip.loose(rise), pose, buffers, light);
        pose.popPose();
        // The arms come up from below and take hold of it on the way.
        pose.translate(at.x - center.x, at.y - center.y - .5f * (1 - rise), 0);
        if (index < dice.size() && !clock.emptyHanded(now)) {
            pose.pushPose();
            pose.translate(grip.die().x, grip.die().y, grip.die().z);
            pose.last().rotate(grip.wrist());
            pose.last().rotate(grip.spin());
            pose.scale(PouchGrip.SIZE, PouchGrip.SIZE, PouchGrip.SIZE);
            Props.die(dice.get(index), pose, buffers, light);
            pose.popPose();
        }
        Props.arms(arm(new Vector3f(center).add(-.192f, -.062f, 0), true), dice.isEmpty() ? null : arm(grip.fist(), false), pose,
                buffers, light);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        long now = Util.getMillis();
        if (dice.size() > 1 && dy != 0 && !clock.closing() && !clock.busy(now)) {
            next = Math.floorMod(index + (dy > 0 ? -1 : 1), dice.size());
            clock.draw(now);
            tell(true);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        yaw += (float) dx * .025f;
        pitch -= (float) dy * .025f;
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
