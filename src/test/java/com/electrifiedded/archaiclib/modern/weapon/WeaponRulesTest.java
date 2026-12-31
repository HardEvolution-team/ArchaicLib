package com.electrifiedded.archaiclib.modern.weapon;

import java.util.List;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WeaponRulesTest {
    @Test void fireRunsAlongTheSpillAndDies() {
        FuelField<String> f=new FuelField<>(1,.5,.5,2);
        for(int x=0;x<10;x++)f.spill(new Vec3d(x+.5,0,.5),"a");
        f.spill(new Vec3d(20.5,0,.5),"far");
        assertFalse(f.ignite(new Vec3d(-5,0,0),1));
        assertTrue(f.ignite(new Vec3d(.5,0,.5),1));
        int[] lit={0},out={0};
        for(int i=0;i<40;i++)f.tick(.05,c->{lit[0]++;return true;},c->{},c->out[0]++);
        assertEquals(10,lit[0]);assertEquals(10,out[0]);
        assertEquals(1,f.cells().size());
    }
    @Test void explodingFuelIsGoneAtOnce() {
        FuelField<String> f=new FuelField<>(1,5,1,2);
        f.spill(Vec3d.ZERO,"a");f.ignite(Vec3d.ZERO,0);
        f.tick(.05,c->false,c->fail(),c->{});
        assertTrue(f.isEmpty());
    }
    @Test void freeMovesDoNotWearWeapons() {
        var t=new StyleMeter.Tuning(List.of(new StyleMeter.Rank("D",200,1),new StyleMeter.Rank("C",300,1)),
            List.of(new StyleMeter.Band("OLD",0,.5),new StyleMeter.Band("NEW",5,2)),10,1,0,1,0,15);
        StyleMeter m=new StyleMeter(t);
        var gun=new StyleMeter.Weapon(0,0);var other=new StyleMeter.Weapon(1,0);
        assertEquals(20,m.add(10,gun,3,1));assertEquals(9,m.freshness(gun));
        assertEquals(20,m.add(10,1,other,3,0,1));
        assertEquals(10,m.freshness(gun));assertEquals(10,m.freshness(other));
        assertEquals(30,m.add(10,1.5,other,3,.1,.1));assertEquals(9.9,m.freshness(other),1e-9);
    }
}
