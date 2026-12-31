package com.electrifiedded.archaiclib.modern.weapon;

import com.electrifiedded.archaiclib.modern.model.BakedSkin;
import net.minecraft.entity.*;
import net.minecraft.util.math.*;

/**
 * Hit spheres that hang on the bones of a BakedSkin and follow its animation on both sides. Parts gives them to
 * everything else in Minecraft (swords, arrows, the crosshair) as small boxes.
 */
public final class BoneSpheres {
    private final int[] bones;
    private final float[][] places;
    private final float[] radii;
    /** @param places x y z on each bone; @param radii in units of the model */
    public BoneSpheres(int[] bones,float[][] places,float[] radii) {this.bones=bones;this.places=places;this.radii=radii;}
    public int count() {return bones.length;}
    public float radius(int i) {return radii[i];}

    /** World position of a point on a bone, for a model drawn at the entity and turned by yaw. */
    public static Vec3d point(BakedSkin skin,int frame,int bone,float x,float y,float z,Vec3d at,float yaw,float scale) {
        double[] p=new double[3];
        skin.point(frame,bone,x,y,z,p);
        double a=Math.toRadians(yaw),c=Math.cos(a)*scale,s=Math.sin(a)*scale;
        return new Vec3d(at.x+p[0]*c-p[2]*s,at.y+p[1]*scale,at.z+p[0]*s+p[2]*c);
    }
    public Vec3d center(int i,BakedSkin skin,int frame,Vec3d at,float yaw,float scale) {
        return point(skin,frame,bones[i],places[i][0],places[i][1],places[i][2],at,yaw,scale);
    }

    /** Distance to the front of a sphere along a unit direction; negative: missed or behind. Inside: 0. */
    public static double ray(Vec3d from,Vec3d dir,Vec3d center,double radius) {
        Vec3d d=center.subtract(from);
        double along=d.dotProduct(dir),off=d.lengthSquared()-along*along,r=radius*radius;
        if(d.lengthSquared()<=r)return 0;
        return along<0 || off>r?-1:along-Math.sqrt(r-off);
    }
    /** @param sizes radii in place of the own ones, or null */
    public HitShapes.Strike strike(Vec3d from,Vec3d to,BakedSkin skin,int frame,Vec3d at,float yaw,float scale,float[] sizes) {
        Vec3d dir=to.subtract(from);
        double near=dir.length();
        dir=dir.normalize();
        HitShapes.Strike best=null;
        for(int i=0;i<bones.length;i++) {
            Vec3d c=center(i,skin,frame,at,yaw,scale);
            double d=ray(from,dir,c,(sizes==null?radii:sizes)[i]*scale);
            if(d<0 || d>=near)continue;
            near=d;best=new HitShapes.Strike(from.add(dir.scale(d)),c,i);
        }
        return best;
    }

    /** The boxes: the entity returns array from getParts(), says false to canBeCollidedWith() and calls place each tick. */
    public static final class Parts {
        public final Entity[] array;
        private final Box[] boxes;
        /** Call in the constructor of the entity: the ids of the parts have to follow its own on both sides. */
        public Parts(IEntityMultiPart parent,int count) {
            array=new Entity[count];boxes=new Box[count];
            for(int i=0;i<count;i++)array[i]=boxes[i]=new Box(parent,i);
        }
        public static int index(MultiPartEntityPart part) {return part instanceof Box b?b.index:-1;}
        public void place(int i,Vec3d center,double radius) {boxes[i].place(center,(float)(radius*1.7));}
    }
    private static final class Box extends MultiPartEntityPart {
        final int index;
        Box(IEntityMultiPart parent,int index) {super(parent,"sphere"+index,.5f,.5f);this.index=index;}
        void place(Vec3d c,float size) {
            if(Math.abs(size-width)>.01f)setSize(size,size);
            boolean first=ticksExisted++==0;
            prevPosX=lastTickPosX=posX;prevPosY=lastTickPosY=posY;prevPosZ=lastTickPosZ=posZ;
            setPosition(c.x,c.y-size/2,c.z);
            if(first) {prevPosX=lastTickPosX=posX;prevPosY=lastTickPosY=posY;prevPosZ=lastTickPosZ=posZ;}
        }
    }
}
