package com.electrifiedded.archaiclib.modern.weapon;

/** Server-side combo meter. Uses game ticks, independent of frame rate. */
public final class CombatChain {
    private int meter, total, repeat, idle;
    private String previous="";
    public int meter() { return meter; }
    public int total() { return total; }
    public String last() { return previous; }

    public void award(String move,int points) {
        repeat=previous.equals(move)?Math.min(3,repeat+1):0;
        previous=move;
        int gain=Math.max(1,points>>repeat);
        total+=gain;
        meter=Math.min(1000,meter+gain);
        idle=40;
    }
    public void hurt() { meter/=2; idle=0; }
    public void tick() {
        if(idle>0) idle--;
        else if(meter>0) {
            meter=Math.max(0,meter-3);
            if(meter==0) previous="";
        }
    }
}
