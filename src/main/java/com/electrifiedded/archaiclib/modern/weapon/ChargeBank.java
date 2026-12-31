package com.electrifiedded.archaiclib.modern.weapon;

/** Tick-driven fractional magazine. Replenishes one unit in period ticks, even when holstered. */
public final class ChargeBank {
    private final int capacity,period;
    private double amount;
    public ChargeBank(int capacity,int period) {
        if(capacity<1 || period<1)throw new IllegalArgumentException();
        this.capacity=capacity;this.period=period;amount=capacity;
    }
    public boolean ready() {return amount>=1;}
    public double amount() {return amount;}
    public int percent() {return (int)(100*amount/capacity);}
    public boolean spend(double cost) {
        if(!(cost>0 && amount>=cost))return false;
        amount-=cost;return true;
    }
    /** True on the tick a whole charge becomes available. */
    public boolean tick() {
        int before=(int)amount;
        amount=Math.min(capacity,amount+1.0/period);
        if(Math.abs(Math.rint(amount)-amount)<1e-9)amount=Math.rint(amount);
        return (int)amount>before;
    }
}
