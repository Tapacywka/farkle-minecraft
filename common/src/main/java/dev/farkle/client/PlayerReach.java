package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/** A visual seat shared by the rival and spectator views. All targets are in the seated player's table space. */
public final class PlayerReach {
    static final float SEAT = 1.22f, NECK = .445f, SCALE = .9375f;
    /** How much higher a person gets on the foot rail, and how much further the back may bend from there. */
    static final float RISE = .2f, STRETCH = .36f;
    private static final float STOOL = 1.25f;
    /** Sitting down and getting up take this long. */
    private static final int MOVE_MS = 760;
    private static Stance current;
    private static Stance armor;
    private static final Map<AbstractClientPlayer, Chair> CHAIRS = new WeakHashMap<>();

    public static void armorFor(Object player) { armor = of(player); }
    public static Stance armor() { return armor; }

    /**
     * @param feet   where the seated model stands in the world
     * @param seated 0 = standing upright, 1 = in the seat
     * @param moved  0 = where the player really stands, 1 = at the table
     * @param stool  the place of the stool on the floor, or null when they sit on something else
     */
    public record Stance(AbstractClientPlayer player, Vec3 feet, float yaw, float seated, float moved, boolean folded, float lean,
                         Torso torso, float pitch, float look, Vector3f right, Vector3f left, Vec3 stool) {

        private Stance rising(float amount, boolean far) {
            if (amount >= 1) return this;
            Torso t = new Torso(torso.waist(), new Quaternionf().slerp(torso.turn(), amount), torso.unit());
            return new Stance(player, feet, yaw, amount, far ? amount > 0 ? 1 : 0 : amount, folded, lean, t, pitch, look,
                    hanging(t, 1).lerp(right, amount), hanging(t, -1).lerp(left, amount), stool);
        }

        /** Draws the stool from the place the model is drawn from. It is pushed up from the floor as its owner sits down. */
        public void drawStool(PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, Vec3 standing, float partialTick) {
            if (stool == null || seated <= 0) return;
            Vec3 at = stool.subtract(player.getPosition(partialTick).add(offset(standing, partialTick)));
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - yaw));
            float size = PickingHands.smooth(seated * 1.6f);
            pose.scale(size, size, size);
            DiceTableRenderer.stool(pose, buffers, LevelRenderer.getLightColor(player.level(), BlockPos.containing(stool.add(0, .6, 0))));
            pose.popPose();
        }

        private static Vector3f hanging(Torso torso, int side) {
            return torso.shoulder(side, 6).sub(0, Torso.ARM * torso.unit(), 0);
        }

        public Vec3 offset(Vec3 standing, float partialTick) {
            return standing.lerp(feet.subtract(player.getPosition(partialTick)), moved);
        }

        public float bodyYaw(float standing) {
            return Mth.rotLerp(moved, standing, yaw);
        }

        /** The light at the table, not where the player really is. */
        public int light(int standing) {
            return moved < .5f ? standing : LevelRenderer.getLightColor(player.level(), BlockPos.containing(feet.add(0, 1.4, 0)));
        }
    }

    /** Remembers the seat, so its owner can get up from it when the match is no longer there. */
    private static final class Chair {
        Stance seat;
        boolean taken;
        float from;
        long changed;
        boolean far;    // they do not glide through the table to a seat on its other side
        long posed;
        Poise poise = new Poise();
        Vec3 place;

        /** Goes on from the pose of the last frame, unless they sit somewhere else now. */
        void sit(Seat next, long now) {
            if (!next.place().equals(place)) poise = new Poise();
            place = next.place();
            seat = stance(next, poise, (now - posed) / 1000f, now);
            posed = now;
        }

        float amount(long now) {
            return Mth.lerp(PouchMotion.ease(now - changed, 0, MOVE_MS), from, taken ? 1f : 0f);
        }
    }

    private static float ease(float t, float a, float b) {
        return PickingHands.smooth((t-a)/(b-a));
    }

    // A board laid directly on the floor leaves no space for dangling legs. Stairs beside a table are a chair, not a floor.
    private static boolean onFloor(Level level, Vec3 seat) {
        BlockPos below = BlockPos.containing(seat).below();
        BlockState state = level.getBlockState(below);
        var shape = state.getCollisionShape(level, below);
        return !shape.isEmpty() && !(state.getBlock() instanceof StairBlock)
                && shape.min(Direction.Axis.X) <= 0 && shape.max(Direction.Axis.X) >= 1
                && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1
                && seat.y - below.getY() - shape.max(Direction.Axis.Y) < .5;
    }

    // A stool stands on the floor of a table, unless there is something else to sit on in that place.
    private static Vec3 stool(Level level, Vec3 middle, Vector3f back) {
        Vec3 at = middle.add(back.x*STOOL, -1, back.z*STOOL);
        BlockPos place = BlockPos.containing(at.add(0, .5, 0));
        return level.getBlockState(place).getCollisionShape(level, place).isEmpty() ? at : null;
    }

    /** Where hands lie that have nothing to do: one over the other on the edge of the table. */
    static Vector3f rest(boolean left) {
        return left ? new Vector3f(-.152f,.149f,.864f) : new Vector3f(.138f,.146f,.853f);
    }

    /** Where they lean on the edge of the table when their owner has got up to see better. */
    static Vector3f support(boolean left) {
        return left ? new Vector3f(-.41f,.125f,.90f) : new Vector3f(.37f,.125f,.90f);
    }

    /** Somebody at a table, and what they do there. */
    record Seat(AbstractClientPlayer player, Handwork playing, Vec3 middle, Quaternionf turn) {
        Vec3 place() {
            Vector3f back = turn.transform(new Vector3f(0, 0, SEAT));
            return middle.add(back.x, 0, back.z);
        }
    }

    // What the hands, the back and the head are meant to do at this moment, as if they weighed nothing.
    static Poise.Aim aim(Handwork playing, boolean grounded, float person, long now) {
        float rise = playing == null ? 0 : playing.rise(now);
        float t = playing == null ? -1 : playing.cycleTime(now);
        Matrix4f cup = playing == null ? null : playing.cup(now);
        DiceGather gather = playing == null ? null : playing.gathering(now);
        int ms = gather == null ? 0 : gather.elapsed(now);
        float collect = gather == null ? 0 : ease(ms,0,gather.contact(gather.first()))
                * (1-ease(ms,gather.pour,gather.withdraw));
        float press = ease(t,.43f,CupThrow.SLAM)*(1-ease(t,CupThrow.REVEAL,1.93f));
        float breath = (float)Math.sin(now*.0018 + person);
        float lean = (grounded ? .225f : .037f) + .012f*breath + .255f*press + .178f*collect;
        float look = .036f*breath, pitch = (grounded ? .315f : .17f) + .022f*breath + .24f*press + .16f*collect;
        Vector3f right = playing == null ? rest(false) : playing.hand(false, now);
        Vector3f left = playing == null ? rest(true) : playing.hand(true, now);
        float grip = 0, support = 0;
        lean += .11f*rise;
        pitch += .10f*rise;
        if (cup != null) {
            Vector3f center = cup.getTranslation(new Vector3f());
            float take = gather == null ? ease(t,-CupCycle.PICKUP_MS/1000f,-CupCycle.LIFT_MS/1000f)
                    : ease(ms,0,gather.retreat);
            float release = ease(t,CupThrow.RELEASE-.07f,CupThrow.DURATION-.055f);
            if (gather != null && gather.stowing) release = ease(ms,gather.down,gather.duration);
            grip = take*(1-release);
            float cover = ease(t,.48f,CupThrow.SLAM)*(1-ease(t,CupThrow.REVEAL,1.83f));
            // Approach the near wall, curl over the base during inversion and arc back around the rim.
            Vector3f fist = new Vector3f(center).add(.10f*(1-cover), .028f+.142f*cover, .197f-.014f*cover);
            right.lerp(fist,grip);
            float arc = 4*grip*(1-grip);
            right.add(0, .084f*arc, .112f*arc);
            support = (gather == null ? ease(t,-.40f,-.04f) : ease(ms,gather.withdraw,gather.duration))
                    * (1-ease(t,.32f,.69f));
            if (gather != null) {
                float follow = gather.reaching(ms);
                if (gather.stowing) support = 0;
                left.lerp(gather.fist(ms),follow);
            }
            left.lerp(new Vector3f(center).add(-.192f,.067f,.117f),support);
            float free = 4*support*(1-support);
            left.add(-.06f*free,.079f*free,.02f*free);
            look += (center.x*.42f - .04f*breath)*grip;
            pitch += .098f*grip;
        }
        // The eyes rest on the die that is dealt with.
        Vector3f gaze = playing == null || cup != null ? null : playing.gaze(now);
        if (gaze != null) {
            look += .55f * (float)Math.atan2(gaze.x, SEAT - gaze.z);
            pitch += .20f + .12f * Math.max(0, gaze.z);
        }
        // For what lies far away they get up a little and sit down again right after.
        float far = .9f * PouchMotion.ease(.36f - Math.min(right.z, left.z), 0, .42f);
        if (far > rise) {
            lean += .11f*(far - rise);
            rise = far;
        }
        return new Poise.Aim(right, left, grip, support, lean, pitch, look, rise);
    }

    // From the foot rail of the stool the legs lift the body; on the floor it is high enough above the board already.
    private static float neck(boolean grounded, float unit, float rise) {
        return grounded ? 13*unit + .035f : NECK + RISE*rise;
    }

    /** How the back is best held for what the hands do. */
    static Torso back(Poise.Aim aim, boolean grounded, float unit) {
        Vector3f waist = new Vector3f(0, neck(grounded, unit, aim.rise())-12*unit, SEAT);
        return Torso.working(waist, unit, aim.lean(), Torso.BEND+STRETCH*aim.rise(), aim.right(), aim.left());
    }

    private static Stance stance(Seat seat, Poise poise, float seconds, long now) {
        AbstractClientPlayer player = seat.player;
        float unit = SCALE*player.getScale()/16;
        boolean grounded = onFloor(player.level(), seat.place().add(0, .05, 0));
        float person = player.getId();
        Poise.Aim later = aim(seat.playing, grounded, person, now+Poise.LEAD);
        poise.step(aim(seat.playing, grounded, person, now), aim(seat.playing, grounded, person, now+Poise.GLANCE), later,
                back(later, grounded, unit).turn(), seconds);
        float neck = neck(grounded, unit, poise.rise());
        Torso torso = new Torso(new Vector3f(0, neck-12*unit, SEAT), poise.turn(), unit);
        Vector3f back = seat.turn.transform(new Vector3f(0, 0, 1));
        // The eyes stay on the dice while the back bends further than usual.
        float pitch = poise.pitch() + .45f*Math.max(0, torso.bend()-poise.lean());
        return new Stance(player, seat.place().add(0, neck-1.501*SCALE*player.getScale(), 0),
                (float)Mth.atan2(back.x,-back.z)*Mth.RAD_TO_DEG, 1, 1, grounded, poise.lean(), torso,
                pitch, poise.look(), poise.right(), poise.left(), grounded ? null : stool(player.level(), seat.middle, back));
    }

    /** Called once for every player about to be drawn. */
    public static Stance prepare(AbstractClientPlayer player, float partialTick) {
        current = null;
        // One who falls, sleeps or has gone far away is shown where they are.
        boolean up = player.isAlive() && !player.isSleeping() && !player.isSpectator();
        Seat seat = up ? FarkleClient.seat(player) : null;
        Chair chair = CHAIRS.get(player);
        if (chair == null) {
            if (seat == null) return null;
            CHAIRS.put(player, chair = new Chair());
            if (player.tickCount < 40) chair.from = 1; // was sitting there already when they came into sight
        }
        long now = Util.getMillis();
        if (chair.taken != (seat != null)) {
            chair.from = chair.seat == null ? chair.from : chair.amount(now);
            chair.changed = now;
            chair.taken = seat != null;
        }
        if (seat != null) chair.sit(seat, now);
        if (chair.changed == now) {
            Vec3 way = chair.seat.feet.subtract(player.position());
            chair.far = way.x*way.x + way.z*way.z > 1.5*1.5;
        }
        float amount = chair.amount(now);
        if (!up || amount <= 0 && !chair.taken || chair.seat.feet.distanceToSqr(player.position()) > 14*14) {
            CHAIRS.remove(player);
            return null;
        }
        return current = chair.seat.rising(amount, chair.far);
    }

    public static Stance of(Object player) {
        return current != null && current.player == player ? current : null;
    }

    /** Whether the one sitting at a table is in view, wherever the game believes them to be. */
    public static boolean inSight(AbstractClientPlayer player, Frustum frustum) {
        Seat seat = player.isAlive() ? FarkleClient.seat(player) : null;
        if (seat == null) return false;
        Vec3 place = seat.place();
        return frustum.isVisible(new AABB(place.add(0, -1.1, 0), place.add(0, 1.1, 0)).inflate(.9, 0, .9));
    }

    private static final BentLimb[] RIGHT = limbs(40,16,40,32);
    private static final BentLimb[] LEFT = limbs(32,48,48,48);
    private static final BentLimb[] RIGHT_LEG = limbs(0,16,0,32);
    private static final BentLimb[] LEFT_LEG = limbs(16,48,0,48);

    // Armor textures use the same right-side UV strip for both limbs on a 64 by 32 sheet.
    private static final BentLimb ARMOR_ARM = new BentLimb(40,16,4,1,32);
    private static final BentLimb BOOT = new BentLimb(0,16,4,1,32);
    private static final BentLimb LEGGING = new BentLimb(0,16,4,.5f,32);

    private static BentLimb[] limbs(int u,int v,int ou,int ov) {
        return new BentLimb[]{new BentLimb(u,v,4,0,64),new BentLimb(ou,ov,4,.25f,64),
                new BentLimb(u,v,3,0,64),new BentLimb(ou,ov,3,.25f,64)};
    }

    private record Draw(PoseStack pose, VertexConsumer out, int light, int overlay, int color, Stance s, float neck, boolean armor) {
        void limb(Vector3f at, Vector3f upper, Vector3f lower, BentLimb skin, BentLimb layer, int side) {
            var pivot = new Vector3f(-at.x,neck-at.y,at.z-SEAT).div(16*s.torso.unit());
            var bend = BentLimb.Bend.between(pivot, upper.mul(-1,-1,1).normalize(), lower.mul(-1,-1,1).normalize());
            skin.draw(bend,armor && side<0,pose.last(),out,light,overlay,color);
            if (layer!=null) layer.draw(bend,false,pose.last(),out,light,overlay,color);
        }

        void arm(int side, Vector3f hand, int index, boolean sleeve) {
            BentLimb[] parts = side>0 ? RIGHT : LEFT;
            float unit=s.torso.unit();
            Vector3f shoulder=s.torso.shoulder(side,index==0?6:5.5f);
            Vector3f axis=new Vector3f(hand).sub(shoulder);
            float span=Mth.clamp(axis.length(),.04f,Torso.ARM*unit-.0001f);
            axis.normalize();
            float drive=CupCycle.ease(s.lean,.065f,.29f);
            Vector3f pole=new Vector3f(side*(.91f+.25f*drive),-.61f+.78f*drive,.32f);
            pole.fma(-pole.dot(axis),axis).normalize();
            float bend=(float)Math.sqrt(25*unit*unit-span*span*.25f);
            Vector3f elbow=new Vector3f(shoulder).fma(span*.5f,axis).fma(bend,pole);
            BentLimb skin = armor ? ARMOR_ARM : parts[index];
            limb(shoulder,new Vector3f(elbow).sub(shoulder),new Vector3f(shoulder).fma(span,axis).sub(elbow),
                    skin,sleeve?parts[index+1]:null,side);
        }

        void leg(int side, boolean pants, boolean inner) {
            BentLimb[] parts=side>0?RIGHT_LEG:LEFT_LEG;
            Vector3f hip=new Vector3f(side*.125f,neck-13*s.torso.unit(),SEAT);
            Vector3f thigh = (s.folded ? new Vector3f(side,.08f,-.36f) : new Vector3f(side*.23f,-.17f,-1)).normalize();
            Vector3f shin = (s.folded ? new Vector3f(-side*.91f,-.06f,-.36f) : new Vector3f(side*.04f,-1,.16f)).normalize();
            float lift = hip.y - (NECK-13*s.torso.unit());
            if (!s.folded && lift > 0) stretch(thigh, shin, 5*s.torso.unit(), lift);
            Vector3f straight = new Vector3f(0,-1,0);
            thigh.lerp(straight,1-s.seated).normalize();
            shin.lerp(straight,1-s.seated).normalize();
            BentLimb skin = armor ? (inner ? LEGGING : BOOT) : parts[0];
            limb(hip,thigh,shin,skin,pants?parts[1]:null,side);
        }
    }

    /** Straightens a leg whose hip has gone up while the foot stays where it is. */
    static void stretch(Vector3f thigh, Vector3f shin, float length, float lift) {
        Vector3f foot = new Vector3f(thigh).add(shin).mul(length).sub(0, lift, 0);
        float span = Math.min(foot.length(), 2*length-.0001f);
        Vector3f down = foot.normalize();
        Vector3f knee = new Vector3f(thigh).fma(-thigh.dot(down), down).normalize();
        float out = (float)Math.sqrt(length*length-span*span/4);
        thigh.set(down).mul(span/2).fma(out,knee).div(length);
        shin.set(down).mul(span/2).fma(-out,knee).div(length);
    }

    /** Turns the model's own trunk and head, so whatever is worn on them follows. The limbs are drawn by render. */
    public static void pose(HumanoidModel<?> model, Stance s) {
        Torso torso = s.torso;
        // Model space has x and y the other way round.
        Vector3f neck = torso.neck().sub(torso.waist()).div(torso.unit());
        Quaternionf turn = new Quaternionf(-torso.turn().x, -torso.turn().y, torso.turn().z, torso.turn().w);
        Quaternionf look = new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot)
                .slerp(new Quaternionf().rotationYXZ(s.look, s.pitch, 0), s.seated);
        place(model.body, neck, turn);
        place(model.head, neck, look);
        model.hat.copyFrom(model.head);
        if (model instanceof PlayerModel<?> skin) skin.jacket.copyFrom(model.body);
    }

    static void place(ModelPart part, Vector3f neck, Quaternionf turn) {
        // The quaternion's own method gives a wrong x angle in JOML 1.10.5.
        Vector3f angles = new Matrix3f().rotation(turn).getEulerAnglesZYX(new Vector3f());
        part.setPos(-neck.x, 12 - neck.y, neck.z);
        part.setRotation(angles.x, angles.y, angles.z);
    }

    public static void render(HumanoidModel<?> model, Stance s, PoseStack pose, VertexConsumer out,
                              int light, int overlay, int color) {
        PlayerModel<?> skin = model instanceof PlayerModel<?> p ? p : null;
        Draw draw=new Draw(pose,out,light,overlay,color,s,s.torso.waist().y+12*s.torso.unit(),skin==null);
        int slim=s.player.getSkin().model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM?2:0;
        if (model.rightLeg.visible) draw.leg(1,skin!=null && skin.rightPants.visible,model.body.visible);
        if (model.leftLeg.visible) draw.leg(-1,skin!=null && skin.leftPants.visible,model.body.visible);
        if (model.rightArm.visible) draw.arm(1,s.right,slim,skin!=null && skin.rightSleeve.visible);
        if (model.leftArm.visible) draw.arm(-1,s.left,slim,skin!=null && skin.leftSleeve.visible);
        model.body.render(pose,out,light,overlay,color);
        if (skin != null) skin.jacket.render(pose,out,light,overlay,color);
        model.head.render(pose,out,light,overlay,color);
        model.hat.render(pose,out,light,overlay,color);
    }
}
