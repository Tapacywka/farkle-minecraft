package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Static, flat-shaded meshes in local unit coordinates. Each consecutive four vertices form a quad. */
final class TableMeshes {
    static final float CUT = 1 / 16f;
    static final TableMeshes DIE = die();
    private record Vertex(Vector3f pos, Vector3f normal, float u, float v, int color) {}
    private final List<Vertex> vertices = new ArrayList<>();

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        for (Vertex v : vertices) {
            Vector3f p = v.pos, n = v.normal;
            out.addVertex(pose,p.x,p.y,p.z).setColor(v.color).setUv(v.u,v.v)
                    .setOverlay(overlay).setLight(light).setNormal(pose,n.x,n.y,n.z);
        }
    }

    private void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f outward,
                      float u, float v, float endU, float endV, int color) {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize();
        if (n.dot(outward) < 0) {
            n.negate();
            Vector3f swap = a; a = b; b = swap;
            swap = c; c = d; d = swap;
        }
        vertices.add(new Vertex(a,n,u,endV,color));
        vertices.add(new Vertex(b,n,endU,endV,color));
        vertices.add(new Vertex(c,n,endU,v,color));
        vertices.add(new Vertex(d,n,u,v,color));
    }

    // Each face is an octagon with just one texel cut from each corner.
    private static Vector3f point(int axis, int sign, float u, float v) {
        return new Vector3f().setComponent(axis,sign*0.5f)
                .setComponent((axis+1)%3,u).setComponent((axis+2)%3,v);
    }

    private static TableMeshes die() {
        TableMeshes mesh = new TableMeshes();
        int[] slots = {2,3,0,5,1,4};
        float a = 0.5f, b = a - CUT;
        float[] x = {-b,b,a,a,b,-b,-a,-a};
        float[] y = {-a,-a,-b,b,a,a,b,-b};
        // Three coplanar quads per face, with continuous UVs across the joins.
        int[] indices = {0,1,2,3, 0,3,4,5, 0,5,6,7};
        for (int i=0; i<6; i++) {
            int k=i/2, sign=1-2*(i%2);
            Vector3f normal = new Vector3f().setComponent(k,sign);
            for (int n : indices) {
                mesh.vertices.add(new Vertex(point(k,sign,sign*x[n],y[n]),normal,
                        (slots[i]+a+x[n])/6, a-y[n], -1));
            }
        }
        for (int sx=-1; sx<=1; sx+=2) for (int sy=-1; sy<=1; sy+=2) for (int sz=-1; sz<=1; sz+=2) {
            Vector3f p = new Vector3f(sx*b,sy*a,sz*a);
            Vector3f q = new Vector3f(sx*a,sy*b,sz*a);
            Vector3f r = new Vector3f(sx*a,sy*a,sz*b);
            mesh.quad(p,q,r,r,p,0.005f,0.03f,0.005f,0.03f,-1);
        }
        return mesh;
    }

    // One corner coordinate is inset, keeping the four main sides slightly wider.
    private static final float[] RIM_X = {1,0.5f,-0.5f,-1,-1,-0.5f,0.5f,1};
    static final int CUP_SIDES = 8;
    static Vector3f rim(int i,float r,float y) {
        return new Vector3f(RIM_X[i%CUP_SIDES]*r,y,RIM_X[(i+6)%CUP_SIDES]*r);
    }

    static final TableMeshes CUP = cup();

    private static final float[] BAG_RADIUS={.32f,.47f,.515f,.467f,.357f,.302f,.301f,.355f,.304f,.273f,.411f,0};
    private static final float[] BAG_HEIGHT={-.5f,-.383f,-.18f,.035f,.154f,.208f,.255f,.417f,.417f,.205f,-.19f,-.414f};
    private static final float[] BAG_FOLD={.003f,.009f,.009f,.02f,.029f,.006f,.006f,.025f,.021f,.004f,.008f,0};
    static final TableMeshes BAG = bag();
    static final TableMeshes TRAY = tray();

    // The hem alternates raised pleats and recessed folds. The bag retains
    // this shape when tipped over the tray or held for inspection.
    private static Vector3f fold(int i, int k) {
        float angle = (i & 15) * (float)Math.PI / 8;
        float pleat = (i & 1)==0 ? 1 : -1;
        float r = BAG_RADIUS[k] + pleat * BAG_FOLD[k];
        float y = BAG_HEIGHT[k] + (k==7 || k==8 ? .009f*pleat+.018f*(float)Math.sin(angle*3)+.011f*(float)Math.cos(angle*5) : 0);
        return new Vector3f((float)Math.cos(angle)*r,y,(float)Math.sin(angle)*r*.94f);
    }

    private static TableMeshes bag() {
        TableMeshes mesh = new TableMeshes();
        float[] v = {24,21,17,11,8,7,3,1,0,26,29,31};
        for (int i=0;i<16;i++) {
            for (int k=0;k<BAG_RADIUS.length-1;k++) {
                Vector3f n=fold(i,k);
                if (k>=8) n.negate();
                if (k==7) n.set(0,1,0);
                int color=k==5?0xff57301a : k>=8?0xff996f54 : -1;
                mesh.quad(fold(i,k),fold(i+1,k),fold(i+1,k+1),fold(i,k+1),n,
                        i/16f,k>=8?.76f:v[k+1]/32,(i+1)/16f,k>=8?.98f:v[k]/32,color);
            }
            Vector3f bottom = new Vector3f(0,-.5f,0);
            mesh.quad(fold(i,0),fold(i+1,0),bottom,bottom,new Vector3f(0,-1,0),0,.46f,.2f,.7f,-1);
            // Twisted cord around the neck.
            mesh.quad(fold(i,5).mul(1.09f,1,1.09f),fold(i+1,5).mul(1.09f,1,1.09f),
                    fold(i+1,6).mul(1.09f,1,1.09f),fold(i,6).mul(1.09f,1,1.09f),
                    fold(i,5),0,.13f,.19f,.18f,-1);
        }
        // Knot, two loose tails and their dark leather tips.
        mesh.knot(0,.224f,.34f,.116f,.098f,.12f,0xffedce91);
        mesh.knot(0,.221f,.41f,.062f,.068f,.036f,0xffc69463);
        for (int side : new int[]{-1,1}) {
            mesh.knot(side*.05f,.175f,.381f,.045f,.096f,.055f,-1);
            mesh.knot(side*.077f,.105f,.435f,.045f,.095f,.071f,-1);
            mesh.knot(side*.09f,.036f,.49f,.043f,.088f,.061f,-1);
            mesh.knot(side*.09f,-.044f,.53f,.04f,.092f,.04f,-1);
            float len=side<0?.075f:.162f;
            mesh.knot(side*.09f,-.083f-len/2,.53f,.04f,len,.04f,-1);
            mesh.knot(side*.09f,-.105f-len,.53f,.061f,.063f,.06f,0xff885335);
        }
        return mesh;
    }

    private void knot(float x,float y,float z,float w,float h,float d,int tint) {
        box(x,y,z,w,h,d,0,.13f,.09f,.18f,tint);
    }

    private void box(float x,float y,float z,float w,float h,float d,
                     float u,float v,float u1,float v1,int tint) {
        for(int axis=0;axis<3;axis++) for(int sign : new int[]{-1,1}) {
            Vector3f[] c=new Vector3f[4];
            for(int j=0;j<4;j++) c[j]=point(axis,sign,j==0||j==3?-.5f:.5f,j<2?-.5f:.5f)
                    .mul(w,h,d).add(x,y,z);
            quad(c[0],c[1],c[2],c[3],new Vector3f().setComponent(axis,sign),u,v,u1,v1,tint);
        }
    }

    // A single continuous lining with a raised, bevelled rim. The top UVs
    // use one atlas rectangle so the bindings meet exactly at the corners.
    private static TableMeshes tray() {
        var mesh = new TableMeshes();
        float[] inset = {0,0,1,3,4};
        float[] height = {.003f,.072f,.086f,.086f,TrayMotion.FLOOR};
        for (int i=0;i<4;i++) {
            for (int k=0;k<4;k++) {
                var a=corner(i,inset[k],height[k]);
                var b=corner(i+1,inset[k],height[k]);
                var c=corner(i+1,inset[k+1],height[k+1]);
                var d=corner(i,inset[k+1],height[k+1]);
                if (k==0) mesh.quad(a,b,c,d,new Vector3f(a).add(b),.12f,0,.87f,.042f,0xffbc976f);
                else mesh.trayFace(a,b,c,d);
            }
        }
        mesh.trayFace(corner(0,4,TrayMotion.FLOOR),corner(1,4,TrayMotion.FLOOR),
                corner(2,4,TrayMotion.FLOOR),corner(3,4,TrayMotion.FLOOR));
        mesh.quad(corner(0,0,.003f),corner(1,0,.003f),corner(2,0,.003f),corner(3,0,.003f),
                new Vector3f(0,-1,0),0,0,1,.04f,-1);
        return mesh;
    }

    private static Vector3f corner(int i,float inset,float y) {
        return new Vector3f(((i+1)&2)==0?-1:1,0,(i&2)==0?-1:1)
                .mul((40-inset)/64,1,(24-inset)/64).add(0,y,0);
    }

    private void trayFace(Vector3f a,Vector3f b,Vector3f c,Vector3f d) {
        var normal=new Vector3f(d).sub(a).cross(new Vector3f(b).sub(a)).normalize();
        for (var p : new Vector3f[]{a,d,c,b}) {
            vertices.add(new Vertex(p,normal,.5f+p.x*.8f,.5f+p.z*4/3,-1));
        }
    }

    private static TableMeshes cup() {
        TableMeshes mesh = new TableMeshes();
        for (int i=0;i<CUP_SIDES;i++) {
            int j=i+1;
            float u=(i/2*14+i%2*6)/56f, v=u+(i%2==0?6:8)/56f;
            Vector3f a=rim(i,0.5f,0.5f), b=rim(j,0.5f,0.5f);
            Vector3f c=rim(i,0.414f,-0.5f), d=rim(j,0.414f,-0.5f);
            Vector3f e=rim(i,0.445f,0.5f), f=rim(j,0.445f,0.5f);
            Vector3f g=rim(i,CupLoad.BASE_RADIUS,-0.43f), h=rim(j,CupLoad.BASE_RADIUS,-0.43f);
            Vector3f up=new Vector3f(0,1,0), down=new Vector3f(0,-1,0);
            mesh.quad(d,c,a,b,a,u,0,v,0.5f,-1);
            mesh.quad(g,h,f,e,new Vector3f(a).negate(),u,0.5f,v,1,-1);
            mesh.quad(a,b,f,e,up,u,0,v,0.03f,-1);
            Vector3f base=rim(i,0,-0.5f), inside=rim(i,0,-0.43f);
            mesh.quad(c,d,base,base,down,u,0.81f,v,0.84f,-1);
            mesh.quad(g,h,inside,inside,up,u,0.81f,v,0.84f,0xFFBDA694);
        }
        return mesh;
    }
}
