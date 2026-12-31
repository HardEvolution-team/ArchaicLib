package com.electrifiedded.archaiclib.modern.weapon;

/** A resource that refills (or drains) at a rate per second, independent of the tick rate: ammo, heat, cooldowns. */
public final class RateBank {
    public final double max,rate;
    public double amount;
    public RateBank(double max,double rate,double start) {
        if(!(max>0))throw new IllegalArgumentException();
        this.max=max;this.rate=rate;amount=start;
    }
    public RateBank(double max,double rate) {this(max,rate,max);}
    public void tick(double seconds) {tick(seconds,rate);}
    /** @param rate for this step only, may be negative */
    public void tick(double seconds,double rate) {amount=Math.max(0,Math.min(max,amount+rate*seconds));}
    public boolean has(double cost) {return amount>=cost-1e-6;}
    public boolean spend(double cost) {
        if(!has(cost))return false;
        amount=Math.max(0,amount-cost);return true;
    }
    public double fraction() {return amount/max;}
    public int percent() {return (int)Math.round(100*amount/max);}
}
