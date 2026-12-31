package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;
import java.util.function.*;
import net.minecraft.util.math.*;

/** Fuel spilled over surfaces of one world: stains share cells of a coarse grid, a burning cell lights the ones around it. */
public final class FuelField<O> {
    public static final class Cell<O> {
        public final Vec3i key;public final Vec3d center;public final List<Vec3d> stains=new ArrayList<>();
        /** Who spilled last. */
        public O owner;
        double burning=-1;
        Cell(Vec3i key,Vec3d center) {this.key=key;this.center=center;}
        public boolean burning() {return burning>=0;}
    }
    private final double size,burn,fade;
    private final int spread;
    private final Map<Vec3i,Cell<O>> cells=new HashMap<>();
    private final Set<Vec3i> pending=new LinkedHashSet<>();
    /** @param size edge of a cell in blocks @param burn seconds at full strength @param fade seconds of dying out @param spread cells the fire jumps in one step */
    public FuelField(double size,double burn,double fade,int spread) {this.size=size;this.burn=burn;this.fade=fade;this.spread=spread;}

    private Vec3i key(Vec3d v) {return new Vec3i(Math.floor(v.x/size),Math.floor(v.y/size),Math.floor(v.z/size));}
    public boolean isEmpty() {return cells.isEmpty();}
    public Collection<Cell<O>> cells() {return Collections.unmodifiableCollection(cells.values());}
    /** 1 while burning, falls to 0 while dying out. */
    public double strength(Cell<O> cell) {return !cell.burning()?0:Math.max(0,Math.min(1,1-(cell.burning-burn)/fade));}

    /** Fuel next to a fire goes up at once, fuel on a fire feeds it. */
    public Cell<O> spill(Vec3d at,O owner) {
        Vec3i k=key(at);
        Cell<O> c=cells.computeIfAbsent(k,n->new Cell<>(n,new Vec3d((n.getX()+.5)*size,(n.getY()+.5)*size,(n.getZ()+.5)*size)));
        c.owner=owner;c.stains.add(at);
        if(c.burning())c.burning=0;
        else around(k,1,other->{if(other.burning())pending.add(k);});
        return c;
    }
    private void around(Vec3i k,int reach,Consumer<Cell<O>> action) {
        for(int x=-reach;x<=reach;x++)for(int y=-reach;y<=reach;y++)for(int z=-reach;z<=reach;z++) {
            Cell<O> c=cells.get(new Vec3i(k.getX()+x,k.getY()+y,k.getZ()+z));
            if(c!=null)action.accept(c);
        }
    }
    /** Lights every cell within reach of the point. @return true when something caught fire */
    public boolean ignite(Vec3d at,int reach) {
        if(cells.isEmpty())return false;
        boolean[] any={false};
        around(key(at),reach,c->{if(!c.burning() && pending.add(c.key))any[0]=true;});
        return any[0];
    }
    /**
     * @param lit asked when a cell catches fire; false removes it at once, for fuel that explodes instead
     * @param burning called for every burning cell @param out called when a cell is gone
     */
    public void tick(double seconds,Predicate<Cell<O>> lit,Consumer<Cell<O>> burning,Consumer<Cell<O>> out) {
        if(!pending.isEmpty()) {
            List<Vec3i> now=new ArrayList<>(pending);pending.clear();
            for(Vec3i k:now) {
                Cell<O> c=cells.get(k);
                if(c==null || c.burning())continue;
                c.burning=0;
                around(k,spread,other->{if(!other.burning())pending.add(other.key);});
                if(!lit.test(c)) {cells.remove(k);out.accept(c);}
            }
        }
        for(Cell<O> c:new ArrayList<>(cells.values()))if(c.burning()) {
            if((c.burning+=seconds)>=burn+fade) {cells.remove(c.key);out.accept(c);}
            else burning.accept(c);
        }
    }
}
