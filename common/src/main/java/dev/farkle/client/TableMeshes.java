package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor;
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
        draw(pose, out, light, overlay, -1);
    }

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int tint) {
        for (Vertex v : vertices) {
            Vector3f p = v.pos, n = v.normal;
            out.addVertex(pose,p.x,p.y,p.z).setColor(FastColor.ARGB32.multiply(v.color, tint)).setUv(v.u,v.v)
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

    /** Drawn under a player at a table. Its origin is on the floor below the seat, the table is towards -z. */
    static final TableMeshes STOOL = stool();
    /** The rail for the feet, and the top of the seat, above the floor. */
    static final float FOOT_REST = .286f, STOOL_SEAT = .563f;

    private static TableMeshes stool() {
        var mesh = new TableMeshes();
        float top = 9/16f, leg = 2/16f, spread = 2.6f/16;
        mesh.beam(0,top-1/16f,0,7.6f/16,2/16f,7/16f,0xffe8d9cd);
        for (int x : new int[]{-1,1}) {
            for (int z : new int[]{-1,1}) mesh.beam(x*spread,(top-leg)/2,z*spread*.9f,leg,top-leg,leg,-1);
            mesh.beam(x*spread,.17f,0,1.2f/16,1.2f/16,3.2f/16,0xffd8c8bc);
            mesh.beam(x*spread,FOOT_REST-.03f,-.215f,1.2f/16,1.2f/16,1.6f/16,0xffd8c8bc);
        }
        mesh.beam(0,.17f,spread*.9f,3.4f/16,1.2f/16,1.2f/16,0xffd8c8bc);
        // The brass-bound rail under the feet.
        mesh.box(0,FOOT_REST-.034f,-.262f,7.4f/16,1.1f/16,1.2f/16,0,.127f,.45f,.18f,-1);
        return mesh;
    }

    /** A piece of dark table wood, 64 texels to the block, with its grain along the longer side of every face. */
    private void beam(float x,float y,float z,float w,float h,float d,int tint) {
        float[] size = {w,h,d};
        int shift = Math.floorMod(Math.round((x*3+z*5+y)*64),24);
        for (int axis=0;axis<3;axis++) for (int sign : new int[]{-1,1}) {
            var c = new Vector3f[4];
            for (int j=0;j<4;j++) c[j]=point(axis,sign,j==0||j==3?-.5f:.5f,j<2?-.5f:.5f).mul(w,h,d).add(x,y,z);
            float across=size[(axis+1)%3], along=size[(axis+2)%3];
            int turn=0;
            if (across>along) {
                float swap=across; across=along; along=swap;
                turn=1;
            }
            float u=shift/64f;
            quad(c[turn],c[turn+1],c[(turn+2)%4],c[(turn+3)%4],new Vector3f().setComponent(axis,sign),
                    u,.5f,u+across,.5f+Math.min(.5f,along),tint);
        }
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
