package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.example.ree.ReeSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.HashMap;
import java.util.Map;

/**
 * Looping sounds of burning discharges: each arc buzzes (milliamp HV arc) or roars (power arc) from
 * the middle of its channel, louder with power, and falls silent when it breaks. Corona hisses from
 * the centre of the live conductors while present.
 */
@SideOnly(Side.CLIENT)
final class ArcSounds {

    private static final Map<Integer, Loop> PLAYING = new HashMap<>();
    private static Loop corona;

    private ArcSounds() {}

    static void update(Minecraft mc) {
        if (mc.getSoundHandler() == null) return;
        double t = ClientReeFx.now();
        for (ClientReeFx.ArcView v : ClientReeFx.ARCS.values()) {
            if (v.kind != 1 || PLAYING.containsKey(v.id)) continue;
            // A power arc roars; a mains-fed HV arc buzzes at 100 Hz; a DC or RF arc only hisses.
            boolean quiet = Math.abs(v.polarity) > 0.7 || v.driveHz > 1000;
            Loop l = new Loop(v.amps > 0.5 ? ReeSounds.ARC_ROAR : quiet ? ReeSounds.CORONA : ReeSounds.ARC_BUZZ, v.id);
            PLAYING.put(v.id, l);
            l.follow(t);
            mc.getSoundHandler().playSound(l);
        }
        PLAYING.values().removeIf(Loop::isDonePlaying);
        if (!ClientReeFx.CORONA.isEmpty() && (corona == null || corona.isDonePlaying())) {
            corona = new Loop(ReeSounds.CORONA, Integer.MIN_VALUE);
            corona.follow(t);
            mc.getSoundHandler().playSound(corona);
        }
    }

    private static final class Loop extends MovingSound {
        private final int arcId;

        Loop(SoundEvent e, int arcId) {
            super(e, SoundCategory.BLOCKS);
            this.arcId = arcId;
            this.repeat = true;
            this.repeatDelay = 0;
            this.volume = 0.01f;
        }

        void follow(double t) {
            if (arcId == Integer.MIN_VALUE) {
                if (ClientReeFx.CORONA.isEmpty()) { donePlaying = true; return; }
                float sx = 0, sy = 0, sz = 0, s = 0;
                for (float[] c : ClientReeFx.CORONA) { sx += c[0]; sy += c[1]; sz += c[2]; s = Math.max(s, c[3]); }
                int n = ClientReeFx.CORONA.size();
                xPosF = sx / n; yPosF = sy / n; zPosF = sz / n;
                volume = Math.min(0.8f, 0.15f + 0.1f * s + 0.01f * n);
                pitch = 1f;
                return;
            }
            ClientReeFx.ArcView v = ClientReeFx.ARCS.get(arcId);
            if (v == null || v.alive(t) <= 0) { donePlaying = true; return; }
            float[] p = v.at(t);
            int m = p.length / 6;
            xPosF = p[m * 3]; yPosF = p[m * 3 + 1]; zPosF = p[m * 3 + 2];
            double w = Math.max(1, v.watts);
            volume = (float) Math.min(2.5, 0.25 + Math.log10(w) * 0.35) * v.alive(t);
            pitch = (float) Math.max(0.6, Math.min(1.4, 1.25 - Math.log10(w) * 0.08));
        }

        @Override
        public void update() { follow(ClientReeFx.now()); }
    }
}
