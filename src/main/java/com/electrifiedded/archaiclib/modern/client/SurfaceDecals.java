package com.electrifiedded.archaiclib.modern.client;

import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.opengl.GL11;

/**
 * Pictures of any size on the ground and walls (bullet holes, pools of blood): cut to the faces that really are there,
 * so nothing hangs over an edge. A piece goes with its block; the oldest pictures make room for new ones.
 */
@SideOnly(Side.CLIENT)
public final class SurfaceDecals {
    private SurfaceDecals() {}
    public static int limit=600;

    /** Corners of one face: x y z u v each. */
    private record Piece(BlockPos on,IBlockState state,double[] corners) {}
    private static final class Decal {ResourceLocation texture;final List<Piece> pieces=new ArrayList<>();float light,alpha;double x,y,z;boolean whole;}
    private static final ArrayDeque<Decal> DECALS=new ArrayDeque<>();
    private static World world;
    private static boolean listening;
    private static long checked;

    /**
     * @param radius blocks from the middle to the side of the square picture
     * @param turn angle of the picture
     * @param uv left, top, right, bottom in 0-1
     * @param premultiplied the texture has premultiplied alpha
     */
    public static void paste(ResourceLocation texture,RayTraceResult hit,float radius,float turn,float[] uv,float alpha,boolean premultiplied) {
        if(!listening) {listening=true;MinecraftForge.EVENT_BUS.register(SurfaceDecals.class);}
        World w=Minecraft.getMinecraft().world;
        if(w!=world) {DECALS.clear();world=w;}
        if(w==null || hit==null || hit.typeOfHit!=RayTraceResult.Type.BLOCK)return;
        EnumFacing face=hit.sideHit;
        EnumFacing.Axis axis=face.getAxis();
        int n=axis.ordinal(),a=(n+1)%3,c=(n+2)%3;
        double[] at={hit.hitVec.x,hit.hitVec.y,hit.hitVec.z};
        Decal d=new Decal();
        d.texture=texture;d.alpha=Math.min(1,alpha);d.whole=premultiplied;
        Vec3i out=face.getDirectionVec();
        d.x=at[0]+out.getX()*.1;d.y=at[1]+out.getY()*.1;d.z=at[2]+out.getZ()*.1;
        d.light=XnaParticles.light(d.x,d.y,d.z);
        double cos=Math.cos(turn)*radius,sin=Math.sin(turn)*radius,reach=Math.abs(cos)+Math.abs(sin);
        // a, c, u, v around the square
        double[] square={at[a]-cos+sin,at[c]-sin-cos,uv[0],uv[3], at[a]+cos+sin,at[c]+sin-cos,uv[2],uv[3],
            at[a]+cos-sin,at[c]+sin+cos,uv[2],uv[1], at[a]-cos-sin,at[c]-sin+cos,uv[0],uv[1]};
        int depth=(n==0?hit.getBlockPos().getX():n==1?hit.getBlockPos().getY():hit.getBlockPos().getZ());
        double lift=.002+(DECALS.size()&15)*.0003;
        for(int i=MathHelper.floor(at[a]-reach);i<=MathHelper.floor(at[a]+reach);i++)for(int j=MathHelper.floor(at[c]-reach);j<=MathHelper.floor(at[c]+reach);j++) {
            int[] cell=new int[3];
            cell[n]=depth;cell[a]=i;cell[c]=j;
            BlockPos p=new BlockPos(cell[0],cell[1],cell[2]);
            if(!w.isBlockLoaded(p))continue;
            IBlockState s=w.getBlockState(p);
            AxisAlignedBB box=s.getCollisionBoundingBox(w,p);
            if(box==null || w.getBlockState(p.offset(face)).isOpaqueCube())continue;
            double[] low={box.minX,box.minY,box.minZ},high={box.maxX,box.maxY,box.maxZ};
            double plane=cell[n]+(face.getAxisDirection()==EnumFacing.AxisDirection.POSITIVE?high[n]:low[n]);
            if(Math.abs(plane-at[n])>.02)continue;
            double[] poly=cut(cut(cut(cut(square,0,i+low[a],1),0,i+high[a],-1),1,j+low[c],1),1,j+high[c],-1);
            int count=poly.length/4;
            if(count<3)continue;
            double[] corners=new double[count*5];
            for(int k=0;k<count;k++) {
                corners[k*5+n]=plane+face.getAxisDirection().getOffset()*lift;
                corners[k*5+a]=poly[k*4];corners[k*5+c]=poly[k*4+1];corners[k*5+3]=poly[k*4+2];corners[k*5+4]=poly[k*4+3];
            }
            d.pieces.add(new Piece(p,s,corners));
        }
        if(d.pieces.isEmpty())return;
        DECALS.add(d);
        while(DECALS.size()>limit)DECALS.poll();
    }

    /** The part of a polygon on one side of a line across axis 0 or 1. */
    private static double[] cut(double[] p,int axis,double edge,int side) {
        double[] out=new double[p.length+8];
        int n=p.length/4,used=0;
        for(int i=0;i<n;i++) {
            int a=i*4,b=(i+1)%n*4;
            double da=(p[a+axis]-edge)*side,db=(p[b+axis]-edge)*side;
            if(da>=0) {System.arraycopy(p,a,out,used,4);used+=4;}
            if(da>=0!=db>=0) {
                double f=da/(da-db);
                for(int k=0;k<4;k++)out[used++]=p[a+k]+(p[b+k]-p[a+k])*f;
            }
        }
        return Arrays.copyOf(out,used);
    }

    @SubscribeEvent public static void draw(RenderWorldLastEvent event) {
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.world!=world)DECALS.clear();
        Entity eye=mc.getRenderViewEntity();
        if(DECALS.isEmpty() || eye==null)return;
        long now=world.getTotalWorldTime();
        if(now/10!=checked) {
            checked=now/10;
            for(Iterator<Decal> i=DECALS.iterator();i.hasNext();) {
                Decal d=i.next();
                d.pieces.removeIf(p->world.isBlockLoaded(p.on) && world.getBlockState(p.on)!=p.state);
                if(d.pieces.isEmpty())i.remove(); else d.light=XnaParticles.light(d.x,d.y,d.z);
            }
        }
        float t=event.getPartialTicks();
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        GlStateManager.disableLighting();GlStateManager.disableCull();GlStateManager.depthMask(false);GlStateManager.enableBlend();GlStateManager.disableAlpha();
        GlStateManager.color(1,1,1,1);
        GlStateManager.enablePolygonOffset();GlStateManager.doPolygonOffset(-1,-2);
        ResourceLocation bound=null;boolean whole=false;
        b.setTranslation(-eye.lastTickPosX-(eye.posX-eye.lastTickPosX)*t,-eye.lastTickPosY-(eye.posY-eye.lastTickPosY)*t,-eye.lastTickPosZ-(eye.posZ-eye.lastTickPosZ)*t);
        for(Decal d:DECALS) {
            if(eye.getDistanceSq(d.x,d.y,d.z)>96*96)continue;
            if(!d.texture.equals(bound) || whole!=d.whole) {
                if(bound!=null)Tessellator.getInstance().draw();
                XnaParticles.smooth(bound=d.texture);whole=d.whole;
                GlStateManager.blendFunc(whole?GL11.GL_ONE:GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
                b.begin(GL11.GL_TRIANGLES,DefaultVertexFormats.POSITION_TEX_COLOR);
            }
            float c=whole?d.light*d.alpha:d.light;
            for(Piece p:d.pieces)for(int k=1;k<p.corners.length/5-1;k++)for(int v:new int[]{0,k,k+1})
                b.pos(p.corners[v*5],p.corners[v*5+1],p.corners[v*5+2]).tex(p.corners[v*5+3],p.corners[v*5+4]).color(c,c,c,d.alpha).endVertex();
        }
        if(bound!=null)Tessellator.getInstance().draw();
        b.setTranslation(0,0,0);
        GlStateManager.doPolygonOffset(0,0);GlStateManager.disablePolygonOffset();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableBlend();GlStateManager.enableAlpha();GlStateManager.depthMask(true);GlStateManager.enableCull();
    }
}
