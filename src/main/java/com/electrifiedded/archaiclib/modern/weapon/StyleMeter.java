package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;

/** Ranked combo meter with per-weapon freshness. Server side, stepped in seconds. */
public final class StyleMeter {
    public record Rank(String name,int size,double drain) {}
    /** Freshness from {@code min} up to the next band multiplies points by {@code scale}. Bands go from stale to fresh. */
    public record Band(String name,double min,double scale) {}
    /** @param drain meter lost per second is rank.drain * drain */
    public record Tuning(List<Rank> ranks,List<Band> bands,double fresh,double decayMove,double decaySecond,double regenMove,double regenSecond,double drain) {}
    /** Weapons of one slot share their wear: switching between them does not freshen the first. */
    public record Weapon(Object slot,int variant) {}
    private final Tuning tuning;
    private final Map<Weapon,Double> freshness=new HashMap<>();
    private int rank,total;
    private double meter;

    public StyleMeter(Tuning tuning) {this.tuning=tuning;}
    public int rank() {return rank;}
    public int total() {return total;}
    public double meter() {return meter;}
    public boolean active() {return meter>0 || rank>0;}
    public double fraction() {return Math.min(1,meter/tuning.ranks.get(rank).size);}
    public double freshness(Weapon weapon) {return freshness.getOrDefault(weapon,tuning.fresh);}
    public int band(Weapon weapon) {
        double f=freshness(weapon);int found=0;
        for(int i=0;i<tuning.bands.size();i++)if(f>=tuning.bands.get(i).min)found=i;
        return found;
    }
    /** Lowest freshness with this number of weapons at hand: a single gun cannot go stale. */
    private double floor(int weapons) {
        if(weapons<=1)return tuning.fresh;
        int band=Math.max(0,tuning.bands.size()-weapons);
        return tuning.bands.get(band).min+.01;
    }
    /**
     * @param weapon null for moves that do not wear a weapon out
     * @param weapons number of weapons the player owns
     * @param decay weight of this move, 1 is a normal one
     * @return points really given
     */
    public int add(double points,Weapon weapon,int weapons,double decay) {return add(points,1,weapon,weapons,decay,decay);}
    /**
     * @param boost multiplies the points after freshness, as for a boss
     * @param decay how much the weapon wears out, 0 for a move that is always fresh
     * @param regen how much the weapons of the other slots recover
     */
    public int add(double points,double boost,Weapon weapon,int weapons,double decay,double regen) {
        double gain=points*boost;
        if(weapon!=null && points>0) {
            gain*=tuning.bands.get(band(weapon)).scale;
            for(Weapon key:new ArrayList<>(freshness.keySet()))
                if(!key.slot.equals(weapon.slot))freshness.put(key,Math.min(tuning.fresh,freshness.get(key)+tuning.regenMove*regen));
            freshness.put(weapon,Math.max(floor(weapons),freshness(weapon)-tuning.decayMove*decay));
        }
        int result=(int)Math.round(gain);
        total+=result;meter+=result;
        int size=tuning.ranks.get(rank).size;
        if(meter>=size && rank<tuning.ranks.size()-1) {
            while(rank<tuning.ranks.size()-1 && meter>=tuning.ranks.get(rank).size) {meter-=tuning.ranks.get(rank).size;rank++;}
            meter=Math.max(meter,tuning.ranks.get(rank).size/4);
        }
        meter=Math.min(meter,tuning.ranks.get(rank).size);
        return result;
    }
    public void descend() {
        if(rank>0) {rank--;int size=tuning.ranks.get(rank).size;meter=size-size/4;}
        else meter=0;
    }
    /** @param held weapon in hand: it wears out, the others recover */
    public void tick(double seconds,Weapon held) {
        if(meter>0 || rank>0) {
            meter-=seconds*tuning.ranks.get(rank).drain*tuning.drain;
            if(meter<0)descend();
        }
        for(Weapon key:new ArrayList<>(freshness.keySet())) {
            double by=key.equals(held)?-tuning.decaySecond:tuning.regenSecond;
            freshness.put(key,Math.max(0,Math.min(tuning.fresh,freshness.get(key)+by*seconds)));
        }
    }
}
