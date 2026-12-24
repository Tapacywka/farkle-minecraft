package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.farkle.FarkleMod;
import dev.farkle.game.FarkleGame;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * The bot at the table: a ghost. An empty hood with two lights in its darkness, a worn cloak that ends in rags above the
 * floor, and pale hands. They need neither a stool nor room: where a wall stands behind the table, they lean out of the
 * wall. Smoke brings them and takes them away.
 */
final class Stranger {
    private static final int COME = 3200, GO = 1200;
    private static final ResourceLocation SHROUD = texture("stranger"), LIGHTS = texture("stranger_lights"),
            MIST = texture("stranger_mist");
    /** An arm like that of a player, and the sleeve it is seen through. */
    private static final BentLimb ARM = new BentLimb(64, 20, 4, 0, 128, 128), SLEEVE = new BentLimb(80, 20, 4, .45f, 128, 128);
    private static final PackedDie[] DICE = PackedDie.fresh(FarkleGame.ORDINARY);
    static PlayerModel<LivingEntity> model;
    static ModelPart shape;
    private static ModelPart mist;
    private final BlockPos table;
    private BooleanSupplier wanted = () -> false;
    private Function<LivingEntity, PlayerReach.Seat> seat;
    private final Poise poise = new Poise();
    private boolean here, room = true;
    private float from, hanging = 12, mood = .6f, wavers = 1, amount;
    private float late, lateNod, swing, lids = 1;
    private long changed = Long.MIN_VALUE / 2, drawn;
    /** Whose seat it is for the game's own calculations. Never put into the world. */
    private LivingEntity body;
    private static final int ATLAS = 128;
    /** Each piece of the tail: its corner in the texture, then its width, height and depth. */
    private static final int[][] TAIL = {{0, 69, 10, 4, 7}, {34, 69, 10, 5, 6}, {66, 69, 9, 5, 5}, {94, 69, 7, 5, 4},
            {0, 80, 5, 5, 3}};
    /** Where ribbons hang from the waist: to the left, backwards, and the way they face. */
    private static final float[][] RIBBONS = {{-4.6f, 1.5f, 1.2f}, {4.6f, 1.2f, -1.2f}, {-2.4f, 3.2f, .3f}, {2.6f, 3.2f, -.3f}};

    Stranger(BlockPos table) {
        this.table = table;
    }

    /** @param wanted whether they are to be here now  @param seat their place at the table and what they do there */
    void follow(BooleanSupplier wanted, Function<LivingEntity, PlayerReach.Seat> seat) {
        this.wanted = wanted;
        this.seat = seat;
    }

    private static ResourceLocation texture(String name) {
        return FarkleMod.id("textures/entity/" + name + ".png");
    }

    /** How much of them is here, 0..1. */
    float presence(long now) {
        return Mth.lerp(Ease.soft(now - changed, 0, here ? COME : GO), from, here ? 1f : 0f);
    }

    /** They have been here for a moment and one has had a look at them. */
    boolean settled(long now) {
        return here && now - changed > COME + 200;
    }

    boolean gone(long now) {
        return !here && presence(now) <= 0;
    }

    // --- smoke and cold ---

    /** Called 20 times a second by the table. */
    void tick() {
        long now = Util.getMillis();
        ClientLevel level = Minecraft.getInstance().level;
        boolean wish = wanted.getAsBoolean();
        if (level == null || seat == null || !wish && gone(now)) return;
        Vec3 at = seat(level).place();
        if (wish != here) {
            from = presence(now);
            changed = now;
            here = wish;
            if (here && from <= 0) lookAround(level, at);
            level.playLocalSound(at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, .55f, here ? .62f : .85f,
                    false);
        }
        float amount = presence(now);
        var random = level.random;
        double angle = random.nextFloat() * Mth.TWO_PI, out = .14 + .24 * random.nextFloat();
        if (amount > 0 && amount < (here ? .6f : 1)) { // the smoke ends before the eyes light up
            for (int i = 0; i < 4; i++) {
                // It gathers along the floor first and around the hood last.
                double height = Mth.lerp(random.nextFloat(), -.85, -.5 + 1.5 * amount), turn = angle + i * 1.05;
                level.addParticle(i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, at.x + Math.cos(turn) * out,
                        at.y + height, at.z + Math.sin(turn) * out, 0, here ? .012 : .035, 0);
            }
        }
    }

    // How far the floor is and whether there is a wall in the place of the shroud.
    private void lookAround(ClientLevel level, Vec3 at) {
        BlockPos chest = BlockPos.containing(at.add(0, .4, 0));
        room = level.getBlockState(chest).getCollisionShape(level, chest).isEmpty();
        hanging = 0;
        for (BlockPos below; hanging < 1.5f; hanging += .125f) {
            below = BlockPos.containing(at.add(0, -hanging - .05, 0));
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) break;
        }
    }

    private PlayerReach.Seat seat(ClientLevel level) {
        if (body == null || body.level() != level) body = new ArmorStand(level, 0, 0, 0);
        var place = seat.apply(body);
        Vec3 at = place.place();
        body.setPos(at.x, at.y - 1, at.z);
        return place;
    }

    // They drift above the floor, while the hands stay where the dice are.
    private Stance adrift(Stance s, PlayerReach.Seat place, float t) {
        var drift = new Vector3f(0, .05f + .024f * Mth.sin(t * 1.31f) + .008f * Mth.sin(t * 2.9f),
                .014f * Mth.sin(t * .57f) - (room ? .02f : .11f));
        var torso = new Torso(new Vector3f(s.torso().waist()).add(drift), s.torso().turn(), s.torso().unit());
        Vector3f way = place.turn().transform(new Vector3f(drift));
        return new Stance(s.player(), s.feet().add(way.x, way.y, way.z), s.yaw(), 1, 1, s.folded(), s.lean(), torso,
                s.pitch(), s.look() + .05f * Mth.sin(t * .43f), 1, free(s.right()), free(s.left()), null);
    }

    // Their hands rest just above the rim.
    private Vector3f free(Vector3f hand) {
        return new Vector3f(hand.x, hand.y + .05f * Mth.clamp((hand.z - .74f) / .1f, 0, 1), room ? hand.z
                : Math.min(hand.z, .85f));
    }

    // --- the shape ---

    private static CubeListBuilder at(int u, int v) {
        return CubeListBuilder.create().texOffs(u, v);
    }

    /** Boxes like those of any mob, one pixel of the texture for each of theirs. */
    static LayerDefinition shape() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        var zero = PartPose.ZERO;
        // The hood has a hem in front of its opening, a seam along the top and a tip in three pieces.
        var hood = root.addOrReplaceChild("hood", at(0, 0).addBox(-5, -9.5f, -5, 10, 11, 10)
                .texOffs(40, 0).addBox(-2, -10.2f, -4.5f, 4, 1, 9)
                .texOffs(40, 10).addBox(-5, -9.8f, -6, 10, 2, 1)
                .texOffs(62, 10).addBox(-5.2f, -7.8f, -5.8f, 1, 9, 1).texOffs(66, 10).addBox(4.2f, -7.8f, -5.8f, 1, 9, 1),
                zero);
        hood.addOrReplaceChild("tip", at(66, 0).addBox(-3.5f, -3.5f, -.5f, 7, 7, 3), PartPose.offset(0, -5, 5))
                .addOrReplaceChild("tip", at(86, 0).addBox(-2.5f, -2.5f, -.5f, 5, 5, 3), PartPose.offset(0, -.5f, 2.5f))
                .addOrReplaceChild("tip", at(102, 0).addBox(-1.5f, -1.5f, -.5f, 3, 3, 4), PartPose.offset(0, 0, 2.5f));
        root.addOrReplaceChild("dark", at(0, 21).addBox(-4, -8, -3.5f, 8, 9, 8), zero);
        root.addOrReplaceChild("eyes0", at(32, 21).addBox(-1.5f, -1, 0, 3, 2, 0), zero);
        root.addOrReplaceChild("eyes1", at(38, 21).addBox(-1.5f, -1, 0, 3, 2, 0), zero);
        // A cape over the shoulders, a die on a cord, the robe and the chain around it.
        root.addOrReplaceChild("mantle", at(0, 38).addBox(-6, .4f, -4, 12, 6, 8), zero);
        root.addOrReplaceChild("neck", at(64, 96).addBox(-3.5f, -2, -2.5f, 7, 4, 6), zero);
        root.addOrReplaceChild("die", at(40, 33).addBox(-1.5f, 0, -1, 3, 3, 1), PartPose.ZERO);
        root.addOrReplaceChild("robe", at(0, 52).addBox(-5, .5f, -3, 10, 11, 6), zero);
        root.addOrReplaceChild("chain", at(40, 38).addBox(-5.5f, 8, -3.5f, 11, 2, 7), zero);
        root.addOrReplaceChild("links", at(76, 38).addBox(-1, 0, 0, 2, 7, 0), zero);
        root.addOrReplaceChild("cuff", at(32, 52).addBox(-3, -.5f, -3, 6, 4, 6), zero);
        root.addOrReplaceChild("drape", at(56, 52).addBox(-2.5f, 0, 0, 5, 6, 0), zero);
        root.addOrReplaceChild("iron", at(66, 52).addBox(-2.5f, 3.2f, -2.5f, 5, 1, 5), zero);
        for (int i = 0; i < TAIL.length; i++) {
            int[] c = TAIL[i];
            root.addOrReplaceChild("tail" + i, at(c[0], c[1]).addBox(-c[2] / 2f, 0, -c[4] / 2f, c[2], c[3], c[4]), zero);
        }
        for (int i = 0; i < RIBBONS.length; i++) {
            root.addOrReplaceChild("ribbon" + i, at(16 + 8 * i, 80).addBox(-1.5f, 0, 0, 3, 6, 0), zero)
                    .addOrReplaceChild("end", at(16 + 8 * i, 86).addBox(-1.5f, 0, 0, 3, 6, 0), PartPose.offset(0, 6, 0));
        }
        return LayerDefinition.create(mesh, ATLAS, ATLAS);
    }

    /** Two flat pictures of mist. */
    private static LayerDefinition mist() {
        var mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("mist", CubeListBuilder.create().texOffs(-24, 0).addBox(-12, 0, -12, 24, 0, 24),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 48, 24);
    }

    /** While they come, the tail is there first and the hood last. */
    private int color(float height, float dense) {
        float formed = here ? Mth.clamp(amount * 1.8f - .8f * height, 0, 1) : amount;
        return FastColor.ARGB32.color(Math.round(255 * Mth.clamp(dense * wavers * formed, 0, 1)), 0xFFFFFF);
    }

    private static int bright(float power) {
        int c = Math.round(255 * Mth.clamp(power, 0, 1));
        return FastColor.ARGB32.color(255, c, c, c);
    }

    private static ModelPart part(String name) {
        return shape.getChild(name);
    }

    private static Vector3f on(ModelPart part, float x, float y, float z) {
        return new Matrix4f().translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot)
                .transformPosition(new Vector3f(x, y, z));
    }

    private static void put(ModelPart part, Vector3f at, float xRot, float yRot, float zRot) {
        part.setPos(at.x, at.y, at.z);
        part.setRotation(xRot, yRot, zRot);
    }

    // The rags follow each other. Where the floor is near, they trail behind instead of going through it.
    private void tail(PoseStack pose, VertexConsumer out, int light, Vector3f from, float room, float back, float t) {
        float straight = (float) Math.acos(Mth.clamp(room / 18, .1f, .99f));
        for (int i = 0; i < TAIL.length; i++) {
            var part = part("tail" + i);
            put(part, from, Mth.lerp((i + 1f) / TAIL.length, back, straight) + (.05f + .045f * i) * Mth.sin(t * 1.5f - i * .9f),
                    0, (.03f + .035f * i) * Mth.sin(t * 1.05f - i * .8f));
            part.render(pose, out, light, OverlayTexture.NO_OVERLAY, color(.35f - .08f * i, .56f - .07f * i));
            from = on(part, 0, TAIL[i][3] - 1, 0);
        }
    }

    private static void along(ModelPart part, BentLimb.Bend bend) {
        Vector3f angles = new Matrix3f().rotation(bend.lower()).getEulerAnglesZYX(new Vector3f());
        put(part, new Vector3f(bend.joint()).mul(16), angles.x, angles.y, angles.z);
    }

    // --- what is seen ---

    /** With their cup in front of them, while no match is shown that would do that. */
    void renderAlone(long now, PoseStack pose, MultiBufferSource buffers, int atTable) {
        ClientLevel level = Minecraft.getInstance().level;
        if (presence(now) <= 0 || level == null || seat == null) return;
        var place = seat(level);
        var side = new TableSide(place.middle().subtract(Vec3.atLowerCornerOf(table)), place.turn());
        Props.cup(side, CupCycle.parked(), DICE, DICE.length, new Props.Make(true, presence(now)), pose,
                buffers, atTable);
        render(now, pose, buffers, atTable);
    }

    /** @param pose at the corner of the table's block */
    void render(long now, PoseStack pose, MultiBufferSource buffers, int atTable) {
        float t = now % 1_000_000 / 1000f;
        amount = presence(now);
        ClientLevel level = Minecraft.getInstance().level;
        if (amount <= 0 || level == null || seat == null) return;
        if (model == null) {
            model = new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            shape = shape().bakeRoot();
            mist = mist().bakeRoot().getChild("mist");
        }
        var place = seat(level);
        float seconds = Math.min(.1f, (now - drawn) / 1000f);
        var stance = adrift(PlayerReach.stance(place, poise, (now - drawn) / 1000f, now), place, t);
        drawn = now;
        mood += ((place.playing() != null ? 1 : .62f) - mood) * Math.min(1, seconds * 3);
        // It never gets quite dark around them.
        int around = room ? stance.light(0) : atTable,
                light = LightTexture.pack(Math.max(12, LightTexture.block(around)), LightTexture.sky(around));
        // Now and then they are a little less here than usual.
        wavers = 1 - .8f * Math.max(0, Mth.sin(t * .71f) * Mth.sin(t * 1.93f + 1) - .7f);

        Vec3 feet = stance.feet().subtract(Vec3.atLowerCornerOf(table));
        pose.pushPose();
        pose.translate(feet.x, feet.y, feet.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - stance.yaw()));
        pose.scale(-PlayerReach.SCALE, -PlayerReach.SCALE, PlayerReach.SCALE);
        pose.translate(0, -1.501f, 0);
        SeatedModel.pose(model, false, stance);
        var bends = SeatedModel.bends(stance);
        dress(t, seconds);

        // One buffer for all of it, whose faces the game sorts.
        var out = buffers.getBuffer(RenderType.entityTranslucent(SHROUD));
        int none = OverlayTexture.NO_OVERLAY;
        part("dark").render(pose, out, light, none, color(1, 1));
        part("hood").render(pose, out, light, none, color(1, .72f));
        part("neck").render(pose, out, light, none, color(.85f, .8f));
        part("mantle").render(pose, out, light, none, color(.75f, .6f));
        part("die").render(pose, out, light, none, color(.75f, .95f));
        part("robe").render(pose, out, light, none, color(.6f, .5f));
        part("chain").render(pose, out, light, none, color(.5f, .85f));
        part("links").render(pose, out, light, none, color(.5f, .85f));
        for (int i = 0; i < 2; i++) {
            ARM.draw(bends[i], i == 1, pose.last(), out, light, none, color(.8f, .8f));
            SLEEVE.draw(bends[i], i == 1, pose.last(), out, light, none, color(.8f, .5f));
            for (String name : i == 0 ? new String[]{"cuff"} : new String[]{"cuff", "iron"}) {
                along(part(name), bends[i]);
                part(name).render(pose, out, light, none, color(.8f, name.equals("iron") ? .9f : .6f));
            }
            // Loose cloth hangs down from the elbows, whatever the arms do.
            var elbow = new Vector3f(bends[i].joint()).mul(16);
            put(part("drape"), elbow.add(0, 1.5f, 0), .12f * Mth.sin(t * 1.7f + i) + swing, (i == 0 ? .5f : -.5f),
                    .1f * Mth.sin(t * 1.3f + 2 * i));
            part("drape").render(pose, out, light, none, color(.7f, .55f));
        }
        var robe = part("robe");
        Vector3f waist = on(robe, 0, 10.5f, 0);
        float floor = 12 + (stance.torso().waist().y + hanging) / stance.torso().unit(), space = floor - 2 - waist.y;
        for (int i = 0; i < RIBBONS.length; i++) {
            float[] r = RIBBONS[i];
            var ribbon = part("ribbon" + i);
            float lift = (float) Math.acos(Mth.clamp(space / 12, .15f, .97f));
            put(ribbon, on(robe, r[0], 9.8f, r[1]), lift * .8f + .15f + .12f * Mth.sin(t * 1.4f + i * 1.7f) + swing, r[2],
                    .1f * Mth.sin(t * 1.1f + i * 2.1f));
            ribbon.getChild("end").xRot = .2f + .28f * Mth.sin(t * 1.4f + i * 1.7f - .9f);
            ribbon.render(pose, out, light, none, color(.25f, .55f));
        }
        tail(pose, out, light, waist, space, .5f * robe.xRot, t);
        if (room && hanging < 1.5f) mist(pose, buffers.getBuffer(RenderType.entityTranslucent(MIST)), light, floor, t);

        // What shines lies on top of the finished body: the seams, the die on the cord, and the eyes, which light up last
        // and go out last.
        if (buffers instanceof MultiBufferSource.BufferSource all) all.endBatch();
        var shine = buffers.getBuffer(RenderType.eyes(LIGHTS));
        float breath = .75f + .25f * Mth.sin(t * 1.6f), there = here ? Ease.soft(amount, .5f, .9f) : amount;
        for (String name : new String[]{"mantle", "robe"}) {
            part(name).render(pose, shine, LightTexture.FULL_BRIGHT, none, bright(there * mood * breath * .8f));
        }
        part("die").render(pose, shine, LightTexture.FULL_BRIGHT, none, bright(there * breath));
        float eyes = (here ? Ease.soft(amount, .7f, 1) : Ease.soft(amount, 0, .3f)) * (.6f + .4f * mood);
        part("dark").render(pose, shine, LightTexture.FULL_BRIGHT, none, bright(eyes * breath * lids));
        for (int i = 0; i < 2; i++) part("eyes" + i).render(pose, shine, LightTexture.FULL_BRIGHT, none, bright(eyes));
        pose.popPose();
    }

    // Puts the pieces where the body is. What hangs from it is a little late whenever it moves.
    void dress(float t, float seconds) {
        for (String name : new String[]{"robe", "chain", "mantle", "neck"}) part(name).copyFrom(model.body);
        float lean = model.body.xRot, nod = model.head.xRot;
        // The face stays clear of the clothes: the head sits on a neck and comes forward when it looks down or aside.
        float down = Math.max(0, Mth.sin(nod - lean)), aside = Math.abs(Mth.sin(model.head.yRot - model.body.yRot)),
                bent = Math.max(0, Mth.sin(lean));
        Vector3f head = on(model.body, 0, -1 - 3.5f * down - 2 * aside * bent, -1.2f - 3 * down - 2.4f * aside);
        for (String name : new String[]{"hood", "dark"}) {
            part(name).copyFrom(model.head);
            part(name).setPos(head.x, head.y, head.z);
        }
        late += (lean - late) * Math.min(1, seconds * 3.5f);
        lateNod += (nod - lateNod) * Math.min(1, seconds * 4);
        swing = Mth.clamp((late - lean) * .9f, -.6f, .6f);
        // They breathe, although there is nothing to breathe with.
        float breath = 1 + .015f * Mth.sin(t * 1.6f);
        var mantle = part("mantle");
        mantle.xScale = mantle.zScale = breath;
        Vector3f cord = on(model.body, 0, 4.4f, -4 * breath);
        put(part("die"), cord, lean * .4f + swing * .8f + .04f * Mth.sin(t * 1.9f), 0, .07f * Mth.sin(t * 1.2f));
        put(part("links"), on(model.body, 3.6f, 9.5f, -3.6f), swing + .06f * Mth.sin(t * 2.1f), .2f, .08f * Mth.sin(t * 1.4f));
        // The tip of the hood droops and floats.
        float droop = Mth.clamp((lateNod - nod) * .5f, -.35f, .35f);
        ModelPart tip = part("hood");
        for (int i = 0; i < 3; i++) {
            tip = tip.getChild("tip");
            tip.setRotation(-.22f - .1f * i + droop + .05f * (i + 1) * Mth.sin(t * 1.1f - i * .8f),
                    .06f * (i + 1) * Mth.sin(t * .8f - i * .7f), 0);
        }
        // The eyes wander over the table and blink; while their owner plays they narrow.
        long beat = Math.round(t * 1000) % 5300;
        lids = beat < 70 ? .5f : beat < 170 ? .12f : beat < 240 ? .5f : 1.12f - .24f * mood;
        float side = .45f * Mth.sin(t * .37f) * Mth.sin(t * .9f + 1), low = .3f * Mth.sin(t * .53f + 2);
        for (int i = 0; i < 2; i++) {
            var eye = part("eyes" + i);
            put(eye, on(part("dark"), (i == 0 ? -2.3f : 2.3f) + side, -4 + low, -3.56f), model.head.xRot, model.head.yRot,
                    model.head.zRot);
            eye.yScale = lids;
        }
    }

    // What the cold makes of the air lies on the floor below them.
    private void mist(PoseStack pose, VertexConsumer out, int light, float floor, float t) {
        for (int i = 0; i < 3; i++) {
            mist.setPos((i - 1) * 4 * Mth.sin(t * .31f + i), floor - .5f - .8f * i, 2 + (i - 1) * 4 * Mth.cos(t * .27f + i));
            mist.setRotation(0, i * Mth.HALF_PI, 0);
            mist.render(pose, out, light, OverlayTexture.NO_OVERLAY, color(0, .5f + .3f * Mth.sin(t * .8f + i * 2.1f)));
        }
    }
}
