package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.farkle.client.PouchMotion.ease;

/** Inspection in camera coordinates. The hand, die and mouth share one clock. */
record PouchGrip(Vector3f bag, Quaternionf tilt, Vector3f die, Quaternionf wrist,
                 Quaternionf spin, float extension, float lift) {
    static final int CYCLE = 1130;
    static final float SIZE = .151f;

    static PouchGrip sample(long age, float phase, float yaw, float pitch) {
        // Phase zero is the hand inside the bag. Settle the grip before
        // lifting it vertically, then roll the wrist over to show the face.
        float t=Math.abs(phase);
        float lift=ease(t,24,302);
        float reach=ease(t,168,CYCLE/2f);
        float turn=ease(t,225,545);
        float breath=(float)Math.sin(age*.0026);
        float rock=(float)Math.sin(age*.0037);
        Vector3f bag=new Vector3f(-.229f+.028f*(1-lift),-.144f+.006f*breath,.01f);
        var tilt=new Quaternionf().rotateX(.312f+.11f*(1-lift)).rotateZ(-.07f+.017f*rock);
        var die=new Vector3f(0,-.049f+.373f*lift,0).rotate(tilt).add(bag);
        die.lerp(new Vector3f(.138f,.105f-.006f*breath,.126f),reach);
        var wrist=new Quaternionf(tilt).rotateZ((float)Math.PI*.5f)
                .slerp(new Quaternionf().rotateZ(-.19f+.034f*rock).rotateX(.09f),turn);
        var spin=new Quaternionf().slerp(new Quaternionf().rotateX(pitch).rotateY(yaw),turn);
        return new PouchGrip(bag,tilt,die,wrist,spin,turn,lift);
    }

    Vector3f fist() {
        // Rest the die against the flat end of the vanilla arm. Approach the
        // bag from above until the die clears the rim.
        var axis=new Vector3f(.7f,-.62f,.8f).sub(die).normalize();
        var local=new Quaternionf(wrist).mul(spin).transformInverse(new Vector3f(axis));
        float distance=DieHull.extent(local.x,local.y,local.z)*SIZE/FarkleSession.DIE;
        var contact=new Vector3f(die).fma(distance-.009f,axis);
        var above=new Vector3f(.07f,.216f,.04f).rotate(tilt).add(bag);
        return above.lerp(contact,ease(lift,.39f,1));
    }
}
