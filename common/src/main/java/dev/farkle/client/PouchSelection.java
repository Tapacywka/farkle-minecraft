package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.List;

import static dev.farkle.client.PickingHands.smooth;

/** Temporary table layout. Each physical die retains its original collection index. */
final class PouchSelection {
    final List<DieKind> collection;
    private final FarkleSession.Die[] hits;
    private final DieHint hint=new DieHint();
    private final int[] slots = new int[6];
    private final long opened, ready;
    private final TrayMotion motion;
    private TrayMotion.Exchange exchange;
    private long closing = -1, moveStart, fullUntil;
    private final float[] lifts;
    private long lastFrame;
    private int hover = -1, moving = -1, inspecting = -1;
    private boolean returning;
    private Vector3f from, to;
    private float yaw, pitch;
    private int contact, landing, finish;
    private static final Vector3f REST = TrayMotion.rest(false);

    PouchSelection(FarkleSession session, List<DieKind> collection) {
        this.collection = List.copyOf(collection);
        Arrays.fill(slots,-1);
        hits = new FarkleSession.Die[collection.size()+6];
        lifts = new float[hits.length];
        Arrays.setAll(hits,i -> new FarkleSession.Die());
        opened = session.frameTime();
        motion=new TrayMotion(collection.size());
        ready=opened+motion.ready;
        session.audio.touch(opened+660,session.fromTable(new Vector3f(0,0,TrayMotion.CENTER)),false);
        session.audio.drawstring(opened+1320,session.fromTable(motion.bag(1320).center()));
        session.audio.drawstring(opened+motion.last+363,session.fromTable(motion.bag(motion.last+363).center()));
        for (int i=0;i<collection.size();i++)
            session.audio.placed(opened+motion.landing(i),session.fromTable(TrayMotion.spot(i)),collection.size());
    }

    private int slot(int die) {
        for (int i=0;i<6;i++) if (slots[i]==die) return i;
        return -1;
    }

    List<DieKind> kit() {
        return Arrays.stream(slots).mapToObj(i -> i<0 ? DieKind.ORDINARY : collection.get(i)).toList();
    }

    int face(int slot) { return slots[slot]<0 ? slot+1 : 1+slots[slot]%6; }

    static Vector3f row(int i) { return TrayMotion.row(i); }

    private boolean inTray(int i) {
        return i<collection.size() ? slot(i)<0 : slots[i-collection.size()]>=0;
    }

    private Vector3f rest(int i) {
        if (i>=collection.size()) {
            int s=i-collection.size();
            return slots[s]<0 ? row(s) : TrayMotion.spot(slots[s]);
        }
        int s=slot(i);
        return s<0 ? TrayMotion.spot(i) : row(s);
    }

    private int hit(double x,double y) {
        double best = .83;
        int target = -1;
        for (int i=0;i<hits.length;i++) {
            var h = hits[i];
            if (h.screenR<=0) continue;
            double distance = Math.hypot(x-h.screenX,y-h.screenY)/h.screenR;
            if (distance<best) { target=i; best=distance; }
        }
        return target;
    }

    private boolean busy(long now) { return now<ready || closing>=0 || now<moveStart+finish || exchange!=null && exchange.active(now); }

    private void carry(int i, Vector3f a, Vector3f b, long now) {
        moving=i;
        moveStart=now;
        from=a;
        to=b;
        contact=returning ? 0 : 176+Math.round(141*REST.distance(a));
        landing=contact+271+Math.round(166*a.distance(b));
        finish=landing+(returning ? 171+Math.round(141*REST.distance(b)) : 0);
        hover=-1;
    }

    void click(FarkleSession session,double x,double y,int button) {
        long now=session.frameTime();
        if (busy(now)) return;
        if (inspecting>=0) {
            if (button==1) putBack(session,now);
            return;
        }
        int i=hit(x,y);
        if (i<0) return;
        Vector3f start=rest(i);
        if (button==1) {
            inspecting=i;
            yaw=pitch=0;
            carry(i,start,new Vector3f(0,.92f,.48f),now);
            session.audio.touch(now+contact,session.fromTable(start),true);
        } else if (button==0) {
            // Clicking a displaced house die also undoes the same exchange.
            if (i>=collection.size()) i=slots[i-collection.size()];
            if (i<0) return;
            int s=slot(i);
            boolean taking=s<0;
            if (taking) s=slot(-1);
            if (s<0) { fullUntil=now+1200; return; }
            exchange=new TrayMotion.Exchange(i,collection.size()+s,s,now,taking);
            slots[s]=taking?i:-1;
            moving=hover=-1;
            for (boolean personal : new boolean[]{true,false}) {
                int pickup=exchange.pickup(personal);
                int drop=exchange.drop(personal);
                session.audio.touch(now+pickup,session.fromTable(exchange.position(personal,now+pickup)),taking);
                session.audio.placed(now+drop,session.fromTable(exchange.position(personal,now+drop)),personal?1:2);
            }
        }
    }

    void drag(double dx,double dy) {
        if (inspecting>=0 && !returning) {
            yaw+=(float)dx*.025f;
            pitch+=(float)dy*.025f;
        }
    }

    private void putBack(FarkleSession session,long now) {
        returning=true;
        carry(inspecting,to,rest(inspecting),now);
        session.audio.placed(now+landing,session.fromTable(to),1);
    }

    void key(FarkleSession session,int key) {
        long now=session.frameTime();
        if (closing>=0) return;
        if (key==GLFW.GLFW_KEY_ESCAPE) {
            if (inspecting>=0) {
                if (!busy(now)) putBack(session,now);
            } else {
                session.audio.clear();
                session.selection=null;
            }
        } else if ((key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER)
                && inspecting<0 && !busy(now)) {
            closing=now;
            hover=-1;
            var center=session.fromTable(new Vector3f(0,0,TrayMotion.CENTER));
            session.audio.touch(now+336,center,false);
            session.audio.gather(now+562,center,2);
        }
    }

    boolean done(long now) { return closing>=0 && now>=closing+TrayMotion.OUT; }

    void hud(GuiGraphics g,Font font,int w,int h,int x,int y,boolean shift,long now) {
        if (now<ready || closing>=0) return;
        hover=busy(now)||inspecting>=0 ? -1 : hit(x,y);
        int target=inspecting>=0 ? inspecting : hover;
        if (hover>=0) {
            var die=hits[hover];
            FarkleScreen.marker(g,Math.round(die.screenX),Math.round(die.screenY),
                    Math.round(.78f*die.screenR),false,true);
        }
        DieKind kind=target<0 ? null : target<collection.size()?collection.get(target):DieKind.ORDINARY;
        hint.draw(g,font,w,h,kind,"",shift,inspecting<0,now);
        if (inspecting>=0) {
            PouchScreen.line(g,font,Component.translatable("farkle.pouch.rotate"),w,h-18);
            return;
        }
        int count=(int)Arrays.stream(slots).filter(i->i>=0).count();
        if (exchange!=null && now-exchange.start()<exchange.drop(true)) count+=exchange.taking()?-1:1;
        PouchScreen.line(g,font,Component.translatable(now<fullUntil?"farkle.pouch.full":"farkle.pouch.choose"),w,h-33);
        g.drawString(font,Component.translatable("farkle.pouch.count",count),8,h-15,FarkleScreen.GOLD);
        var label=Component.translatable("farkle.pouch.start");
        g.drawString(font,label,w-font.width(label)-8,h-15,FarkleScreen.TEXT);
    }

    private static Matrix4f reach(Vector3f at,boolean left) {
        return reach(at,new Vector3f(at).sub(left?-.78f:.78f,.55f,1.62f).normalize(),left);
    }

    private static Matrix4f reach(Vector3f at, Vector3f direction, boolean left) {
        Matrix4f arm=CupThrow.reach(at,direction,left);
        // Keep the fist fixed and extend the sleeve past the near edge of
        // the overhead view. At the gather handoff both arms are at full rest.
        float extra=.56f*smooth((.33f-at.z)/.79f);
        return arm.translate(0,.75f,0).scale(1,1+extra,1).translate(0,-.75f,0);
    }

    void render(FarkleSession session,long now,Matrix4f clip,PoseStack pose,MultiBufferSource buffers,int light) {
        float age=now-opened;
        float ease=1-(float)Math.exp(-Math.max(0,now-lastFrame)/62f);
        lastFrame=now;
        if (returning && now>=moveStart+finish) {
            inspecting=moving=-1;
            returning=false;
        }
        int ms=(int)age;
        int trayTime=closing>=0?(int)(now-closing):Math.max(0,TrayMotion.OUT-ms*2);
        var tray=TrayMotion.tray(trayTime);
        Vector3f left=TrayMotion.grip(trayTime,true);
        Vector3f right=TrayMotion.grip(trayTime,false);
        var origin=session.fromTable(new Vector3f());
        pose.pushPose();
        pose.translate(origin.x,origin.y,origin.z);
        pose.mulPose(session.tableRotation());
        pose.pushPose();
        pose.translate(tray.origin().x,tray.origin().y,tray.origin().z);
        pose.mulPose(tray.rotation());
        DiceTableRenderer.tray(pose,buffers,light);
        pose.popPose();
        if (ms>=774 && ms<motion.ready) {
            var bag=motion.bag(ms);
            left=motion.pouringHand(ms,bag);
            pose.pushPose();
            pose.translate(bag.center().x,bag.center().y,bag.center().z);
            pose.mulPose(bag.rotation());
            pose.scale(TrayMotion.SIZE,TrayMotion.SIZE,TrayMotion.SIZE);
            DiceTableRenderer.bag(pose,buffers,light);
            pose.popPose();
        }
        pose.popPose();
        if (exchange!=null && !exchange.active(now)) exchange=null;
        if (exchange!=null) {
            boolean personalLeft=exchange.left(true);
            left=exchange.wrist(personalLeft,now);
            right=exchange.wrist(!personalLeft,now);
        }

        for (int i=0;i<hits.length;i++) {
            var hit=hits[i];
            hit.screenR=0;
            boolean ordinary=i>=collection.size();
            int s=ordinary?i-collection.size():slot(i);
            boolean onTray=inTray(i);
            if (!ordinary && !motion.visible(i,ms)) continue;
            Vector3f p=rest(i);
            float roll=ordinary?0:motion.pour(i,ms,p);
            float twist=ordinary?0:.32f*(float)Math.sin(i*7);
            if (exchange!=null && (i==exchange.special() || i==exchange.ordinary())) {
                p=exchange.position(!ordinary,now);
                float progress=exchange.amount(!ordinary,now);
                twist*=1-progress;
                onTray=ordinary ? progress>.5f : progress<.5f;
            } else if (!onTray) twist=0;
            if (onTray && trayTime>0) p=tray.apply(p);
            float inspect=0;
            if (i==moving && (i==inspecting || now-moveStart<finish)) {
                float t=now-moveStart;
                float u=smooth((t-contact)/(landing-contact));
                p=new Vector3f(from).lerp(to,u).add(0,.56f*u*(1-u),0);
                if (i==inspecting) inspect=returning?1-u:u;
                float approach=returning ? 1 : smooth(t/contact);
                float withdraw=finish==landing ? 0 : smooth((t-landing)/(finish-landing));
                float hand=approach*(1-withdraw);
                right.lerp(new Vector3f(p).add(.103f,.135f-.181f*inspect,.035f-.052f*inspect),hand);
                right.y+=.47f*hand*(1-hand);
            }
            lifts[i]+=((hover==i?.018f:0)-lifts[i])*ease;
            p.y+=lifts[i];
            var pos=session.fromTable(p);
            if (onTray) {
                pose.pushPose();
                pose.translate(origin.x,origin.y,origin.z);
                pose.mulPose(session.tableRotation());
                pose.translate(tray.origin().x,tray.origin().y,tray.origin().z);
                pose.mulPose(tray.rotation());
                Vector3f local=new Vector3f(p).sub(tray.origin()).rotate(tray.rotation().conjugate(new org.joml.Quaternionf()));
                DiceTableRenderer.shadow(pose,buffers,new net.minecraft.world.phys.Vec3(local.x,local.y,local.z),
                        FarkleSession.DIE,light,TrayMotion.FLOOR);
                pose.popPose();
            } else DiceTableRenderer.shadow(pose,buffers,pos,FarkleSession.DIE,light,session.surface());
            pose.pushPose();
            pose.translate(pos.x,pos.y,pos.z);
            DiceTableRenderer.project(clip,pose,hit);
            pose.mulPose(session.tableRotation());
            if (onTray) pose.mulPose(tray.rotation());
            pose.mulPose(new org.joml.Quaternionf().rotateY(twist).rotateX(roll).slerp(new org.joml.Quaternionf().rotateY(yaw).rotateX(pitch),inspect));
            pose.mulPose(FarkleSession.FACE_UP[ordinary?s:i%6]);
            pose.scale(FarkleSession.DIE,FarkleSession.DIE,FarkleSession.DIE);
            DiceTableRenderer.die(ordinary?DieKind.ORDINARY:collection.get(i),pose,buffers,light);
            pose.popPose();
        }
        DiceTableRenderer.renderHands(session,null,reach(left,true),reach(right,false),pose,buffers,light);
    }
}
