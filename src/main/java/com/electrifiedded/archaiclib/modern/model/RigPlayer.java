package com.electrifiedded.archaiclib.modern.model;

/** Plays the clips of one UnityRig and fades between them, like an Animator with transitions. Times in seconds. */
public final class RigPlayer {
    public final UnityRig rig;
    private UnityRig.Clip clip;
    private double start;
    private float fade;
    private final float[] pose;
    private float[] from;
    public RigPlayer(UnityRig rig) {this.rig=rig;clip=rig.clip("rest");pose=clip.sample(0,null);}

    public boolean playing(String name) {return clip.name.equals(name);}
    public boolean done(double now) {return !clip.loop && now-start>=clip.duration;}
    /** Starts a clip from its first frame; an unknown name is ignored. */
    public void restart(String name,double now,float fadeSeconds) {
        UnityRig.Clip next=rig.clip(name);
        if(next==null)return;
        if(fadeSeconds>0)from=pose(now).clone();
        clip=next;start=now;fade=fadeSeconds;
    }
    /** Goes to a clip unless it is playing already. */
    public void play(String name,double now,float fadeSeconds) {if(!playing(name))restart(name,now,fadeSeconds);}
    /** Bone matrices now; the array is reused. */
    public float[] pose(double now) {
        float t=(float)(now-start);
        clip.sample(t,pose);
        if(from!=null && fade>0 && t<fade) {
            float f=Math.max(0,t/fade);
            for(int i=0;i<pose.length;i++)pose[i]=from[i]+(pose[i]-from[i])*f;
        }
        return pose;
    }
}
