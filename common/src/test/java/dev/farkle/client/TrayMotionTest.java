package dev.farkle.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrayMotionTest {
    @Test void allPairsExchangeAndUndoWithoutLosingEitherDie() {
        for(int i=0;i<18;i++) for(int j=0;j<6;j++) {
            var take=new TrayMotion.Exchange(i,18+j,j,0,true);
            var undo=new TrayMotion.Exchange(i,18+j,j,0,false);
            int end=take.duration();
            assertTrue(take.position(false,0).distance(TrayMotion.row(j))<.0001f);
            assertTrue(take.position(true,0).distance(TrayMotion.spot(i))<.0001f);
            assertTrue(take.position(false,end).distance(TrayMotion.spot(i))<.0001f);
            assertTrue(take.position(true,end).distance(TrayMotion.row(j))<.0001f);
            for (int t=0;t<=end;t+=5) {
                var a=take.position(true,t);
                var b=take.position(false,t);
                assertEquals(a,undo.position(true,end-t));
                assertEquals(b,undo.position(false,end-t));
                assertTrue(a.distance(b)>.14f);
                assertTrue(take.wrist(true,t).distance(take.wrist(false,t))>.19f);
                for(int k=0;k<6;k++) if(k!=j) {
                    checkClear(a,TrayMotion.row(k));
                    checkClear(b,TrayMotion.row(k));
                }
                for(int k=0;k<18;k++) if(k!=i) {
                    checkClear(a,TrayMotion.spot(k));
                    checkClear(b,TrayMotion.spot(k));
                }
            }
        }
    }

    private static void checkClear(Vector3f at,Vector3f other) {
        var d=other.sub(at).absolute();
        assertTrue(Math.max(d.x,Math.max(d.y,d.z))>=.106f,()->"Clearance: "+d);
    }

    @Test void loadedTrayStaysRigidAndClearsLowerRow() {
        for(int t=0;t<TrayMotion.OUT;t+=5) {
            var tray=TrayMotion.tray(t);
            var front=tray.apply(new Vector3f(0,0,TrayMotion.CENTER+.375f));
            if (front.z>.41f) assertTrue(front.y>.11f);
            var a=TrayMotion.spot(0);
            var b=TrayMotion.spot(17);
            assertEquals(a.distance(b),tray.apply(a).distance(tray.apply(b)),.0001f);
        }
    }

    @Test void everyPourStartsInsideTheBagAndEndsOnTheFelt() {
        for(int n=1;n<=18;n++) {
            var m=new TrayMotion(n);
            for(int i=0;i<n;i++) {
                int release=m.landing(i)-159;
                var p=TrayMotion.spot(i);
                assertFalse(m.visible(i,release-1));
                assertTrue(m.visible(i,release));
                m.pour(i,release,p);
                assertTrue(m.bag(release).center().distance(p)<.12f);
                p=TrayMotion.spot(i);
                assertEquals(0,m.pour(i,m.ready,p));
                assertEquals(TrayMotion.spot(i),p);
            }
        }
    }
}
