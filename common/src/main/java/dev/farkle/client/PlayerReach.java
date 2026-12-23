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
import net.minecraft.world.entity.LivingEntity;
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

/**
 * A visual seat shared by the rival and spectator views. All targets are in the seated player's table space. Whoever is
 * drawn with the model of a player can sit there, also those who live in this world.
 */
public final class PlayerReach {
    static final float SEAT = 1.22f, NECK = .445f, SCALE = .9375f;
    /** How much higher a person gets on the foot rail, and how much further the back may bend from there. */
    static final float RISE = .2f, STRETCH = .36f;
    /** For the furthest dice they also push the hips towards the table, by this much. */
    private static final float FORWARD = .22f;
    private static final float STOOL = 1.25f;
    /** Sitting down and getting up take this long. */
    private static final int MOVE_MS = 760;
    private static Stance current;
    /** The arms of the model that is drawn right now are three pixels wide. */
    private static boolean slim;
    private static final Map<LivingEntity, Chair> CHAIRS = new WeakHashMap<>();

    /**
     * @param feet   where the seated model stands in the world
     * @param seated 0 = standing upright, 1 = in the seat
     * @param moved  0 = where the player really stands, 1 = at the table
     * @param eyes   how far they look at what they do instead of where the player looks, 0..1
     * @param stool  the place of the stool on the floor, or null when they sit on something else
     */
    public record Stance(LivingEntity player, Vec3 feet, float yaw, float seated, float moved, boolean folded, float lean,
                         Torso torso, float pitch, float look, float eyes, Vector3f right, Vector3f left, Vec3 stool) {

        private Stance rising(float amount, boolean far) {
            if (amount >= 1) return this;
            Torso t = new Torso(torso.waist(), new Quaternionf().slerp(torso.turn(), amount), torso.unit());
            return new Stance(player, feet, yaw, amount, far ? amount > 0 ? 1 : 0 : amount, folded, lean, t, pitch, look, amount,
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

        /**
         * Puts a model that some other mod has made larger, smaller or wider into the shape the seat is made for.
         *
         * @param ground the pose the body is drawn from
         * @param model  that of the model, turned already
         */
        public void settle(PoseStack.Pose ground, PoseStack.Pose model, float bodyYaw) {
            if (moved <= 0) return;
            float size = SCALE * player.getScale();
            PoseStack own = new PoseStack();
            own.last().pose().set(ground.pose());
            own.last().normal().set(ground.normal());
            own.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - bodyYaw(bodyYaw)));
            own.scale(-size, -size, size);
            own.translate(0, -1.501f, 0);
            model.pose().lerp(own.last().pose(), moved);
            model.normal().set(own.last().normal());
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
    record Seat(LivingEntity player, Handwork playing, Vec3 middle, Quaternionf turn) {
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
        float near = Math.min(right.z, left.z);
        float far = .9f * PouchMotion.ease(.36f - near, 0, .42f) + .55f * PouchMotion.ease(.14f - near, 0, .15f);
        if (far > rise) {
            lean += .11f*(far - rise);
            rise = far;
        }
        return new Poise.Aim(right, left, grip, support, lean, pitch, look, rise);
    }

    // From the foot rail of the stool the legs lift the body; on the floor it is high enough above the board already.
    private static float neck(boolean grounded, float unit, float rise) {
        return grounded ? 13*unit + .035f : NECK + RISE*Math.min(1, rise);
    }

    static Vector3f waist(boolean grounded, float unit, float rise) {
        return new Vector3f(0, neck(grounded, unit, rise)-12*unit, SEAT - FORWARD*Math.max(0, rise-1));
    }

    /** How the back is best held for what the hands do. */
    static Torso back(Poise.Aim aim, boolean grounded, float unit) {
        Vector3f waist = waist(grounded, unit, aim.rise());
        return Torso.working(waist, unit, aim.lean(), Torso.BEND+STRETCH*aim.rise(), aim.right(), aim.left());
    }

    static Stance stance(Seat seat, Poise poise, float seconds, long now) {
        LivingEntity player = seat.player;
        float unit = SCALE*player.getScale()/16;
        boolean grounded = onFloor(player.level(), seat.place().add(0, .05, 0));
        float person = player.getId();
        Poise.Aim later = aim(seat.playing, grounded, person, now+Poise.LEAD);
        poise.step(aim(seat.playing, grounded, person, now), aim(seat.playing, grounded, person, now+Poise.GLANCE), later,
                back(later, grounded, unit).turn(), seconds);
        float neck = neck(grounded, unit, poise.rise());
        Torso torso = new Torso(waist(grounded, unit, poise.rise()), poise.turn(), unit);
        Vector3f back = seat.turn.transform(new Vector3f(0, 0, 1));
        // The eyes stay on the dice while the back bends further than usual.
        float pitch = poise.pitch() + .45f*Math.max(0, torso.bend()-poise.lean());
        float forward = SEAT - torso.waist().z;
        return new Stance(player, seat.place().add(-back.x*forward, neck-1.501*SCALE*player.getScale(), -back.z*forward),
                (float)Mth.atan2(back.x,-back.z)*Mth.RAD_TO_DEG, 1, 1, grounded, poise.lean(), torso,
                pitch, poise.look(), 1, poise.right(), poise.left(), grounded ? null : stool(player.level(), seat.middle, back));
    }

    /**
     * Somebody on their feet who holds something in front of them.
     *
     * @param up   how far the hands have come up from where they hang, 0..1
     * @param look what they look at
     */
    static Stance standing(LivingEntity player, Vector3f left, Vector3f right, float up, Vector3f look) {
        float unit = SCALE*player.getScale()/16;
        Torso torso = new Torso(waist(false, unit, 0), new Quaternionf(), unit);
        Vector3f way = torso.neck().add(0, 4*unit, 0).sub(look);
        // On the way up they bend instead of cutting through the body.
        float out = .30f*up*(1-up);
        return new Stance(player, Vec3.ZERO, 0, 0, 0, false, 0, torso, (float)Math.atan2(way.y, way.z), (float)Math.atan2(-way.x, way.z), .6f*up,
                right == null ? Stance.hanging(torso, 1) : Stance.hanging(torso, 1).lerp(right, up).add(0, 0, -out),
                Stance.hanging(torso, -1).lerp(left, up).add(0, 0, -out), null);
    }

    /** Turns the space of the player's model into that of the table they sit at, or would sit at. */
    static void toTable(PoseStack pose, AbstractClientPlayer player) {
        float unit = SCALE*player.getScale()/16;
        pose.scale(-1/(16*unit), -1/(16*unit), 1/(16*unit));
        pose.translate(0, -NECK, -SEAT);
    }

    /** Called once for everybody about to be drawn with the model of a player. */
    public static Stance prepare(LivingEntity player, float partialTick) {
        current = null;
        // One who falls, sleeps or has gone far away is shown where they are.
        boolean up = player.isAlive() && !player.isSleeping() && !player.isSpectator();
        Seat seat = up ? FarkleClient.seat(player) : null;
        Chair chair = CHAIRS.get(player);
        if (chair == null) {
            if (seat == null) return current = player instanceof AbstractClientPlayer person ? PouchLook.stance(person) : null;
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

    private static BentLimb[] limbs(int u,int v,int ou,int ov) {
        return new BentLimb[]{new BentLimb(u,v,4,0,64),new BentLimb(ou,ov,4,.25f,64),
                new BentLimb(u,v,3,0,64),new BentLimb(ou,ov,3,.25f,64)};
    }

    static boolean slim(Stance s) {
        return s.player instanceof AbstractClientPlayer person
                ? person.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM : slim;
    }

    /** Right arm, left arm, right leg and left leg in the space of the model. */
    static BentLimb.Bend[] bends(Stance s) {
        return new BentLimb.Bend[]{arm(s, 1), arm(s, -1), leg(s, 1), leg(s, -1)};
    }

    private static BentLimb.Bend limb(Stance s, Vector3f at, Vector3f upper, Vector3f lower) {
        Torso torso = s.torso;
        var pivot = new Vector3f(-at.x,torso.waist().y+12*torso.unit()-at.y,at.z-torso.waist().z).div(16*torso.unit());
        return BentLimb.Bend.between(pivot, upper.mul(-1,-1,1).normalize(), lower.mul(-1,-1,1).normalize());
    }

    private static BentLimb.Bend arm(Stance s, int side) {
        Vector3f hand = side>0 ? s.right : s.left;
        float unit=s.torso.unit();
        Vector3f shoulder=s.torso.shoulder(side,slim(s)?5.5f:6);
        Vector3f axis=new Vector3f(hand).sub(shoulder);
        float span=Mth.clamp(axis.length(),.04f,Torso.ARM*unit-.0001f);
        axis.normalize();
        float drive=CupCycle.ease(s.lean,.065f,.29f);
        Vector3f pole=new Vector3f(side*(.91f+.25f*drive),-.61f+.78f*drive,.32f);
        pole.fma(-pole.dot(axis),axis).normalize();
        float bend=(float)Math.sqrt(25*unit*unit-span*span*.25f);
        Vector3f elbow=new Vector3f(shoulder).fma(span*.5f,axis).fma(bend,pole);
        return limb(s,shoulder,new Vector3f(elbow).sub(shoulder),new Vector3f(shoulder).fma(span,axis).sub(elbow));
    }

    private static BentLimb.Bend leg(Stance s, int side) {
        float unit=s.torso.unit();
        Vector3f hip=new Vector3f(side*.125f,s.torso.waist().y-unit,s.torso.waist().z);
        Vector3f thigh = (s.folded ? new Vector3f(side,.08f,-.36f) : new Vector3f(side*.23f,-.17f,-1)).normalize();
        Vector3f shin = (s.folded ? new Vector3f(-side*.91f,-.06f,-.36f) : new Vector3f(side*.04f,-1,.16f)).normalize();
        float lift = hip.y - (NECK-13*unit);
        if (!s.folded && lift > 0) stretch(thigh, shin, 5*unit, lift, SEAT-hip.z);
        Vector3f straight = new Vector3f(0,-1,0);
        thigh.lerp(straight,1-s.seated).normalize();
        shin.lerp(straight,1-s.seated).normalize();
        return limb(s,hip,thigh,shin);
    }

    /** Straightens a leg whose hip has gone up and forward while the foot stays where it is. */
    static void stretch(Vector3f thigh, Vector3f shin, float length, float lift, float forward) {
        Vector3f foot = new Vector3f(thigh).add(shin).mul(length).add(0, -lift, forward);
        float span = Math.min(foot.length(), 2*length-.0001f);
        Vector3f down = foot.normalize();
        Vector3f knee = new Vector3f(thigh).fma(-thigh.dot(down), down).normalize();
        float out = (float)Math.sqrt(length*length-span*span/4);
        thigh.set(down).mul(span/2).fma(out,knee).div(length);
        shin.set(down).mul(span/2).fma(-out,knee).div(length);
    }

    /** Whether this draws somebody with the model of a player. Only such a body can sit at a table. */
    public static boolean fits(net.minecraft.client.renderer.entity.EntityRenderer<?> renderer) {
        return renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> body
                && body.getModel() instanceof PlayerModel<?>;
    }

    /** The same pose once more, in case somebody else has changed it since. */
    public static void poseAgain(PlayerModel<?> model, Stance s) {
        pose(model, slim, s);
    }

    /** Turns the model's own trunk and head, so whatever is worn on them follows. For the limbs see WornLimbs. */
    public static void pose(HumanoidModel<?> model, boolean narrow, Stance s) {
        slim = narrow;
        Torso torso = s.torso;
        // Model space has x and y the other way round.
        Vector3f neck = torso.neck().sub(torso.waist()).div(torso.unit());
        Quaternionf turn = new Quaternionf(-torso.turn().x, -torso.turn().y, torso.turn().z, torso.turn().w);
        Quaternionf look = new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot)
                .slerp(new Quaternionf().rotationYXZ(s.look, s.pitch, 0), s.eyes);
        place(model.body, neck, turn);
        place(model.head, neck, look);
        model.hat.copyFrom(model.head);
        if (model instanceof PlayerModel<?> skin) skin.jacket.copyFrom(model.body);
        WornLimbs.mark(model);
    }

    static void place(ModelPart part, Vector3f neck, Quaternionf turn) {
        // The quaternion's own method gives a wrong x angle in JOML 1.10.5.
        Vector3f angles = new Matrix3f().rotation(turn).getEulerAnglesZYX(new Vector3f());
        part.setPos(-neck.x, 12 - neck.y, neck.z);
        part.setRotation(angles.x, angles.y, angles.z);
    }

    public static void render(PlayerModel<?> model, Stance s, PoseStack pose, VertexConsumer out,
                              int light, int overlay, int color) {
        BentLimb.Bend[] bends = bends(s);
        int slim = slim(s) ? 2 : 0;
        ModelPart[] skin = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        ModelPart[] cloth = {model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants};
        BentLimb[][] limbs = {RIGHT, LEFT, RIGHT_LEG, LEFT_LEG};
        for (int i = 0; i < 4; i++) {
            int width = i < 2 ? slim : 0;
            if (!skin[i].visible) continue;
            limbs[i][width].draw(bends[i],false,pose.last(),out,light,overlay,color);
            if (cloth[i].visible) limbs[i][width+1].draw(bends[i],false,pose.last(),out,light,overlay,color);
        }
        model.body.render(pose,out,light,overlay,color);
        model.jacket.render(pose,out,light,overlay,color);
        model.head.render(pose,out,light,overlay,color);
        model.hat.render(pose,out,light,overlay,color);
    }
}
