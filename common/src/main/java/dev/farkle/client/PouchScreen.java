package dev.farkle.client;

import dev.farkle.DicePouch;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.table.TableNet;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix4f;

import org.joml.Vector3f;
import java.util.List;

/** First-person inspection, also usable when the player's world camera is in third person. */
public final class PouchScreen extends Screen {
    private boolean hidden;
    private final DieHint hint=new DieHint();
    @Override public void added() {
        var options = net.minecraft.client.Minecraft.getInstance().options;
        hidden = options.hideGui;
        options.hideGui = true;
    }

    @Override public void removed() {
        net.minecraft.client.Minecraft.getInstance().options.hideGui = hidden;
        if (!clock.closing()) tell(false);
    }

    private final InteractionHand hand;
    private List<DieKind> dice = List.of();
    private int index, next;
    private float yaw = -.5f, pitch = .6f;
    private final PouchGrip.Clock clock = new PouchGrip.Clock(Util.getMillis());
    // What those around have been told.
    private int toldDie = -1;
    private float toldYaw, toldPitch;
    private long toldAt;

    @Override public void onClose() {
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

    /** Often enough for the others to follow the turning, and now and then for those who come by. */
    private void tellNews() {
        long since = Util.getMillis() - toldAt;
        boolean turned = Math.abs(yaw - toldYaw) + Math.abs(pitch - toldPitch) > .02f;
        if (!clock.closing() && (toldDie != next || turned && since >= 100 || since >= 1000)) tell(true);
    }

    PouchScreen(InteractionHand hand) {
        super(Component.translatable("item.farkle.dice_pouch"));
        this.hand = hand;
    }

    /** The first picture comes before the first tick. */
    @Override protected void init() {
        lookInside();
    }

    private void lookInside() {
        dice = DicePouch.contents(minecraft.player.getItemInHand(hand));
        if (index >= dice.size() || next >= dice.size()) index = next = 0;
    }

    @Override public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive()
                || !minecraft.player.getItemInHand(hand).is(FarkleMod.POUCH)
                || clock.done(Util.getMillis())) {
            super.onClose();
            return;
        }
        lookInside();
        tellNews();
    }

    static Matrix4f arm(Vector3f at, boolean left) {
        var direction=new Vector3f(at).sub(left ? -.7f : .7f, -.62f, .8f).normalize();
        // Keep the fist at the contact point and the shoulder off camera.
        float length=Math.max(1f,(at.y+.76f)/(CupThrow.ARM_LENGTH*direction.y));
        return CupThrow.reach(at,direction,left).translate(0,.75f,0)
                .scale(1,length,1).translate(0,-.75f,0);
    }

    static void line(GuiGraphics g, net.minecraft.client.gui.Font font, Component text, int width, int y) {
        float scale = Math.min(1f, (width-12f) / Math.max(1,font.width(text)));
        g.pose().pushPose();
        g.pose().translate(width/2f, y, 0);
        g.pose().scale(scale,scale,1);
        int half = font.width(text)/2 + 5;
        g.fill(-half,-3,half,11,0x990c0906);
        g.drawCenteredString(font,text,0,0,FarkleScreen.TEXT);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        long now = Util.getMillis();
        float rise=clock.rise(now);
        if (clock.drawn(now)) index=next;
        var grip=clock.grip(now,yaw,pitch);
        var center=grip.bag();
        var tilt=grip.tilt();
        g.flush();
        var p = g.pose();
        p.pushPose();
        float size = Math.min(height*.83f,width*.7f);
        p.translate(width*.5f,height*(.51f+.65f*(1-rise)),180);
        p.scale(size,-size,size);
        var buffers = minecraft.renderBuffers().bufferSource();
        int light = 0xf000f0;
        p.pushPose();
        p.translate(center.x,center.y,center.z);
        p.mulPose(tilt);
        p.scale(.46f,.374f,.449f);
        DiceTableRenderer.bag(true,p,buffers,light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        p.popPose();
        if (!dice.isEmpty() && !clock.emptyHanded(now)) {
            p.pushPose();
            p.translate(grip.die().x,grip.die().y,grip.die().z);
            p.mulPose(grip.wrist());
            p.mulPose(grip.spin());
            p.scale(PouchGrip.SIZE,PouchGrip.SIZE,PouchGrip.SIZE);
            DiceTableRenderer.die(dice.get(index),p,buffers,light);
            p.popPose();
        }
        DiceTableRenderer.arms(arm(new Vector3f(center).add(-.192f,-.062f,0),true),
                dice.isEmpty()?null:arm(grip.fist(),false),p,buffers,light);
        buffers.endBatch();
        p.popPose();
        // The arms reach towards the camera; keep the text in front of them.
        p.pushPose();
        p.translate(0,0,2000);
        if (dice.isEmpty()) line(g,font,Component.translatable("farkle.pouch.empty"),width,18);
        else hint.draw(g,font,width,height,dice.get(index),"   "+(index+1)+" / "+dice.size(),
                hasShiftDown(),false,now);
        line(g,font,Component.translatable("farkle.pouch.instructions"),width,height-34);
        line(g,font,Component.translatable("farkle.pouch.look"),width,height-17);
        p.popPose();
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        long now = Util.getMillis();
        if (dice.size()>1 && dy!=0 && !clock.closing() && !clock.busy(now)) {
            next = Math.floorMod(index+(dy>0?-1:1),dice.size());
            clock.draw(now);
            tell(true);
        }
        return true;
    }

    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        yaw += (float)dx*.025f;
        pitch -= (float)dy*.025f;
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
