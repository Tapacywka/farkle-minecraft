package dev.farkle.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import static java.lang.Math.*;

/** Rigid transforms shared by the tray, its occupants and both grips. Times in ms. */
final class TrayMotion {
    static final float FLOOR=.036f, CENTER=-.196f, HALF=FarkleSession.DIE/2;
    static final int OUT=1660, FIRST=1510, STEP=83;
    static final float SIZE=.335f;
    private final int[] release;
    private final float passEnd;
    final int last, ready;

    TrayMotion(int count) {
        release=new int[count];
        int order=0;
        // Tip along the long edge. Neighbouring dice land in different rows.
        int delay=FIRST;
        for(int x=0;x<6;x++) for(int i=x;i<count;i+=6) {
            release[i]=delay;
            // Small clusters separated by a pause as the next handful shifts.
            delay+=STEP+switch (order++%5) {
                case 0 -> 9;
                case 1 -> -20;
                case 2 -> 34;
                case 3 -> -14;
                default -> -9;
            };
        }
        passEnd=.647f*(min(count,6)-1)/5f;
        last=java.util.Arrays.stream(release).max().orElse(FIRST);
        ready=last+1040;
    }

    static float ease(float t,float a,float b) {
        float u=Math.clamp((t-a)/(b-a),0,1);
        return u*u*u*(10+u*(6*u-15));
    }

    static Vector3f row(int i) { return new Vector3f((i-2.5f)*.171f,HALF,.47f); }

    static Vector3f spot(int i) {
        return new Vector3f((i%6-2.5f)*.183f+.009f*(float)sin(i*37),
                FLOOR+HALF,CENTER+(i/6-1)*.19f+.015f*(float)cos(i*13.7));
    }

    static Vector3f rest(boolean left) {
        return left ? new Vector3f(-.54f,.183f,.864f) : new Vector3f(.54f,.183f,.836f);
    }

    record Tray(Vector3f origin, Quaternionf rotation) {
        Vector3f apply(Vector3f p) {
            return new Vector3f(p).sub(0,0,CENTER).rotate(rotation).add(origin);
        }
        Vector3f grip(boolean left) {
            return apply(new Vector3f(left?-.697f:.697f,.115f,CENTER+.075f));
        }
    }

    // Clear the six dice before pulling the tray across their row.
    static Tray tray(int ms) {
        float up=ease(ms,310,795);
        float draw=ease(ms,545,1430);
        float lean=(float)sin(PI*draw);
        return new Tray(new Vector3f(.035f*lean,.245f*up+.047f*lean,CENTER+2.01f*draw),
                new Quaternionf().rotateX(-.048f*lean).rotateZ(.017f*lean));
    }

    static Vector3f grip(int ms, boolean left) {
        float contact=ease(ms,left?0:38,left?335:364);
        float retreat=ease(ms,1360,OUT);
        float weight=contact*(1-retreat);
        return rest(left).lerp(tray(ms).grip(left),weight).add(0,.41f*weight*(1-weight),0);
    }

    record Bag(Vector3f center,Quaternionf rotation) {
        Vector3f at(float x,float y,float z) {
            return new Vector3f(x,y,z).rotate(rotation).add(center);
        }
    }

    Bag bag(int ms) {
        float enter=ease(ms,820,1420);
        float tilt=ease(ms,1120,FIRST)*(1-ease(ms,last+115,last+535));
        float pass=ease(ms,FIRST-260,last+290);
        float withdraw=ease(ms,last+310,last+870);
        float wave=(float)sin((ms-FIRST)*.014)*tilt;
        float x=-.574f+passEnd*pass-(passEnd+.14f)*withdraw;
        var center=new Vector3f(x,.465f+.025f*wave+.066f*tilt,
                CENTER+.018f*wave+1.93f*(1-enter+withdraw));
        return new Bag(center,new Quaternionf().rotateZ(-2.31f*tilt+.049f*wave).rotateX(.1f*tilt));
    }

    Vector3f pouringHand(int ms,Bag bag) {
        float w=ease(ms,774,1030)*(1-ease(ms,last+776,ready));
        return rest(true).lerp(bag.at(-.062f,-.176f,.073f),w);
    }

    int landing(int i) { return release[i]+159; }
    boolean visible(int i,int ms) { return ms>=release[i]; }

    /** The release point follows the actual tilted mouth. After the first
     * impact two smaller rebounds dissipate the remaining vertical motion. */
    float pour(int i,int ms,Vector3f p) {
        int age=ms-release[i];
        if(age>=548) return 0;
        var a=bag(release[i]).at(0,.109f,0);
        var b=spot(i);
        float u=Math.clamp(age/548f,0,1);
        float along=1-(1-u)*(1-u)*(1-u);
        p.set(a).lerp(b,along);
        float spin=1-along;
        if(age<159) {
            float t=age/159f;
            p.y=b.y+(a.y-b.y)*(1-t)*(1+.52f*t);
        } else {
            float t=age<292?(age-159)/133f:(age-292)/84f;
            float height=age<292?.047f:.014f;
            p.y=b.y+(t<1?4*height*t*(1-t):0);
        }
        float angle=spin*(i%2==0?5.4f:-4.7f);
        p.y=max(p.y,b.y+HALF*((float)(abs(sin(angle))+abs(cos(angle)))-1));
        return angle;
    }

    /** Hold the house die clear until the other wrist has withdrawn. Undo
     * retraces the same paths so even a corner-to-corner trade stays readable. */
    record Exchange(int special,int ordinary,int place,long start,boolean taking) {
        static final int END=1610;
        private static final int HOUSE_UP=248, PERSONAL_UP=363, PERSONAL_DOWN=832, HOUSE_DOWN=1278;

        // Give a long reach more time while retaining the same contact phases.
        int duration() {
            return 1390+Math.round(356*spot(special).distance(row(place)));
        }

        boolean active(long now) { return now-start<duration(); }

        private int millis(int phase) { return Math.round(phase*(float)duration()/END); }

        boolean left(boolean personal) {
            return personal==(spot(special).x<row(place).x);
        }

        int pickup(boolean personal) {
            return millis(taking ? (personal?PERSONAL_UP:HOUSE_UP) : END-(personal?PERSONAL_DOWN:HOUSE_DOWN));
        }

        int drop(boolean personal) {
            return millis(taking ? (personal?PERSONAL_DOWN:HOUSE_DOWN) : END-(personal?PERSONAL_UP:HOUSE_UP));
        }

        private int time(long now) {
            int span=duration();
            long age=taking ? now-start : start+span-now;
            return (int)Math.round(age*(double)END/span);
        }

        float amount(boolean personal,long now) {
            int t=time(now);
            return personal ? ease(t,PERSONAL_UP,PERSONAL_DOWN) : ease(t,641,HOUSE_DOWN);
        }

        Vector3f position(boolean personal,long now) {
            int t=time(now);
            float side=left(personal)?-1:1;
            var top=spot(special);
            var low=row(place);
            if (personal) {
                float travel=ease(t,PERSONAL_UP+82,PERSONAL_DOWN-82);
                float rise=ease(t,PERSONAL_UP,PERSONAL_UP+154)*(1-ease(t,PERSONAL_DOWN-154,PERSONAL_DOWN));
                float arc=4*travel*(1-travel);
                return top.lerp(low,travel).add(.054f*side*arc,.142f*rise+.048f*arc,0);
            }
            float rise=ease(t,HOUSE_UP,439)*(1-ease(t,1090,HOUSE_DOWN));
            float held=ease(t,352,664)*(1-ease(t,751,1110));
            float advance=ease(t,775,1187);
            return low.lerp(top,advance)
                    .add(.152f*side*held,.128f*rise+.047f*4*advance*(1-advance),-.051f*held);
        }

        Vector3f wrist(boolean personal,long now) {
            boolean left=left(personal);
            int t=time(now);
            float w=personal ? ease(t,22,PERSONAL_UP)*(1-ease(t,PERSONAL_DOWN,1086))
                    : ease(t,0,HOUSE_UP)*(1-ease(t,HOUSE_DOWN,END));
            Vector3f target=position(personal,now).add(left?-.104f:.104f,.096f,.019f);
            return rest(left).lerp(target,w).add(0,.65f*w*(1-w),0);
        }
    }
}
