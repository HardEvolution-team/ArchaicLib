package com.electrifiedded.archaiclib.modern.babaika;

import com.electrifiedded.archaiclib.modern.horror.Hearing;
import com.electrifiedded.archaiclib.modern.horror.StalkerSense;
import com.electrifiedded.archaiclib.modern.horror.VictimMemory;
import com.electrifiedded.archaiclib.modern.potion.ModernEffects;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.ai.RandomPositionGenerator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.SoundEvents;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * smart_ai: one mind instead of a pile of independent goals. It plays an encounter in acts:
 * <pre>
 * STALK  follows out of sight, steps in time with yours, puts lights out
 * SHOW   stands where you will see it when you turn; once seen it slips away, plays the staring game or charges
 * STARE  moves only while you do not look
 * CREEP  walks up behind you
 * HUNT   the chase; it only knows where you are while it can see you (plus two seconds)
 * SEARCH goes to where it lost you, checks the corners, listens
 * SLIP   breaks off out of your sight (never blinks out in front of you)
 * LEAVE  the same, for good
 * </pre>
 * After a few acts (fewer once it knows the player) it attacks. Only one creature per player performs at a time.
 */
public final class BabaikaBrain extends EntityAIBase {
    public enum Mode { STALK, SHOW, STARE, CREEP, HUNT, SEARCH, SLIP, LEAVE }

    private static final boolean TRACE = Boolean.getBoolean("archaiclib.babaikaTrace");
    /** who currently performs for a player (weak: a dead or unloaded creature must not block the others) */
    private static final Map<EntityPlayer, EntityBabaika> LEAD = new WeakHashMap<>();

    private final EntityBabaika cd;
    private final Random rnd;
    private Mode mode = Mode.STALK;
    private EntityPlayer victim;
    /** ticks in the current mode */
    private int t;
    private int acts, actsPlanned, showIn, seenTicks, reactAt, repath;
    // STALK
    private int douseIn = 100, lostTicks, blockedTicks;
    private boolean echo;
    private int echoSwitch, stoppedFor;
    private double echoWalk;
    // STARE
    private int looks, looksMax, gaze, gazeMax, noSight;
    private double lookAwayDist;
    private boolean wasLooking;
    // HUNT / SEARCH
    private int huntTicks, windup, unseen, attackIn, leapIn, noProgress, searches, searchLen, lookAround;
    private double bestDist;
    private boolean flanked, retreated, waitAhead, toyed;
    private int stagger, scratch;
    private Vec3d known = Vec3d.ZERO, heading = Vec3d.ZERO;
    private long noiseTime;
    // SLIP
    private int exposedTicks;

    BabaikaBrain(EntityBabaika cd) {
        this.cd = cd;
        this.rnd = cd.getRNG();
        setMutexBits(7);
        resetShow();
    }

    public Mode mode() { return mode; }
    public EntityPlayer victim() { return victim; }

    @Override
    public boolean shouldExecute() {
        // the hound's fights with other mobs use the vanilla melee goal
        return victim != null || pick() != null || !(cd.getAttackTarget() != null && !(cd.getAttackTarget() instanceof EntityPlayer));
    }

    @Override public boolean shouldContinueExecuting() { return shouldExecute(); }

    // ------------------------------------------------------------------ tick

    @Override
    public void updateTask() {
        t++;
        if (attackIn > 0) attackIn--;
        if (leapIn > 0) leapIn--;
        if (cd.isInvisible() && StalkerSense.watcher(cd, 64, 60) == null) cd.setInvisible(false);
        if (mode == Mode.LEAVE) { slip(true); return; }
        if (victim == null || !valid(victim)) {
            boolean had = victim != null, killed = had && !victim.isEntityAlive();
            victim = pick();
            if (killed) { set(Mode.LEAVE); return; }
            if (victim == null) { wander(); return; }
            int met = VictimMemory.get(victim, cd.spec.modid, "hunts");
            actsPlanned = Math.max(0, cd.spec.ACTS_MIN + rnd.nextInt(Math.max(1, cd.spec.ACTS_MAX - cd.spec.ACTS_MIN + 1)) - (met >= 3 ? 1 : 0));
            set(Mode.STALK);
        }
        swipeAtPests();
        switch (mode) {
            case STALK: stalk(); break;
            case SHOW: show(); break;
            case STARE: stare(); break;
            case CREEP: creep(); break;
            case HUNT: hunt(); break;
            case SEARCH: search(); break;
            default: slip(false);
        }
    }

    private boolean valid(EntityPlayer p) { return p.world == cd.world && cd.spec.spawner.isValidPlayer(p) && cd.getDistanceSq(p) < 160 * 160; }

    private EntityPlayer pick() { return cd.world.getClosestPlayer(cd.posX, cd.posY, cd.posZ, 96, cd.spec.spawner::isValidPlayer); }

    /** public for the test command */
    public void set(Mode m) {
        if (TRACE) BabaikaFactory.LOG.info("[brain] #{} {} -> {} after {}t dist={} acts={}/{}", cd.getEntityId(), mode, m, t,
                victim == null ? -1 : (int) cd.getDistance(victim), acts, actsPlanned);
        mode = m;
        t = seenTicks = repath = scratch = lookAround = noSight = 0;
        cd.getNavigator().clearPath();
        cd.setAttackTarget(m == Mode.HUNT ? victim : null);
        cd.setAggressive(m == Mode.HUNT);
        cd.setSpotted(false);
        cd.setFleeing(false);
        cd.pleaseStopMoving = false;
        if (victim != null) {
            boolean performing = m != Mode.STALK && m != Mode.LEAVE;
            if (performing) LEAD.put(victim, cd);
            else if (LEAD.get(victim) == cd) LEAD.remove(victim);
        }
        switch (m) {
            case STALK: lostTicks = blockedTicks = 0; cd.currentRoll = Roll.STROLL; break;
            case SHOW: reactAt = 12 + rnd.nextInt(30); cd.currentRoll = Roll.STARE; break;
            case STARE:
                looks = gaze = noSight = 0;
                looksMax = 2 + rnd.nextInt(3);
                gazeMax = 80 + rnd.nextInt(100);
                wasLooking = true;
                cd.setSpotted(true);
                cd.currentRoll = Roll.STARE;
                break;
            case HUNT:
                windup = 0;
                unseen = noProgress = 0;
                bestDist = 1e9;
                if (victim != null) known = victim.getPositionVector();
                cd.currentRoll = Roll.CHASE;
                break;
            case SEARCH: searchLen = 220 + rnd.nextInt(160); lookAround = 0; noiseTime = cd.world.getTotalWorldTime(); cd.currentRoll = Roll.STROLL; break;
            default: exposedTicks = 0; cd.currentRoll = Roll.FLEE;
        }
    }

    private void resetShow() { showIn = 160 + rnd.nextInt(320); }

    /** its time is up: it walks out of sight first */
    void leave() { if (mode != Mode.LEAVE && mode != Mode.HUNT) set(Mode.LEAVE); }

    private boolean mayPerform() {
        EntityBabaika o = LEAD.get(victim);
        return o == null || o == cd || o.isDead || o.world != cd.world || !cd.world.loadedEntityList.contains(o);
    }

    // ------------------------------------------------------------------ STALK

    private void stalk() {
        double d = cd.getDistance(victim);
        boolean seen = seen(50);
        if (seen) {
            // caught in the open: stock still, then react to having been seen
            stop();
            face();
            if (seenTicks++ == 0) reactAt = 8 + rnd.nextInt(16);
            if (seenTicks == 4 && d < 32) { cd.setSpotted(true); cd.stingSpotted(); }
            if (seenTicks >= reactAt) { if (mayPerform()) react(); else set(Mode.SLIP); }
            return;
        }
        if (seenTicks > 0) { seenTicks = 0; cd.setSpotted(false); repath = 0; }

        double band = Math.max(13, 25 - 5 * acts) + (mayPerform() ? 0 : 10);
        // stumbled into it: it does not wait politely
        if (d < cd.spec.TOO_CLOSE * 0.5 && t > 60 && cd.canEntityBeSeen(victim)) {
            if (mayPerform() && (acts >= actsPlanned || d < 2.5)) startHunt(true);
            else set(Mode.SLIP);
            return;
        }

        echoSteps(d);
        if (--douseIn <= 0) {
            douseIn = 100 + rnd.nextInt(200);
            if (cd.cfg.douse_lights && StalkerSense.lit(cd.world, new BlockPos(cd), 6)) StalkerSense.snuffLights(cd.world, cd, new BlockPos(cd), 5, 1);
        }

        // left behind or walled off: turn up in another dark corner that does connect to the player
        blockedTicks = d > band + 6 && cd.getNavigator().noPath() ? blockedTicks + 1 : Math.max(0, blockedTicks - 1);
        if (d > 48 || blockedTicks > 60) {
            if (++lostTicks % 20 == 0 && relocateHidden(band, band + 10)) lostTicks = blockedTicks = 0;
        }

        if (d < 40 && --showIn <= 0 || loud() && --showIn <= 0) {
            resetShow();
            if (!mayPerform()) return;
            perform();
            return;
        }

        if (--repath > 0) return;
        repath = 15 + rnd.nextInt(15);
        if (d > band + 4) {
            speed(d > band + 14 ? 0.32 : 0.19);
            BlockPos g = StalkerSense.hiddenSpot(cd.world, victim, cd.getPositionVector(), cd.height, band - 3, Math.max(band, d), true, 10);
            if (cd.getNavigator().noPath() || rnd.nextInt(4) == 0) if (g == null || !goAround(g)) goVictim();
        } else if (d < band - 5) {
            speed(0.25);
            if (cd.getNavigator().noPath()) {
                BlockPos g = StalkerSense.hiddenSpot(cd.world, victim, cd.getPositionVector(), cd.height, band - 3, band + 8, false, 8);
                if (g != null) goAround(g);
            }
        } else if (cd.getNavigator().noPath() && rnd.nextInt(5) == 0) {
            // circles instead of standing in one place
            speed(0.12);
            BlockPos g = StalkerSense.hiddenSpot(cd.world, victim, null, cd.height, band - 3, band + 4, false, 6);
            if (g != null) goAround(g);
        } else if (d < band) cd.getNavigator().clearPath();
    }

    private boolean loud() { return t % 20 == 0 && Hearing.loudness(victim, 40) > 1.5f; }

    /** the next act, or the attack once it has teased enough */
    private void perform() {
        boolean attack = acts >= actsPlanned;
        if (attack && cd.canEntityBeSeen(victim)) { startHunt(false); return; }
        if (rnd.nextDouble() < (attack ? 0.6 : cd.spec.CREEP_CHANCE) && cd.getDistance(victim) < 30) { set(Mode.CREEP); return; }
        // in plain sight behind them, or round the corner they are walking towards
        boolean moving = Math.abs(victim.posX - victim.prevPosX) + Math.abs(victim.posZ - victim.prevPosZ) > 0.05;
        for (int i = 0; i < 4; i++) {
            waitAhead = moving != (i > 1);
            BlockPos g = waitAhead
                    ? StalkerSense.hiddenSpot(cd.world, victim, victim.getPositionVector().add(ahead().scale(12)), cd.height, 7, 18, false, 16)
                    : StalkerSense.revealSpot(cd.world, victim, cd.height, 6, 22, 40);
            if (g != null && relocateReachable(g)) { set(Mode.SHOW); return; }
        }
        // no such place here (tiny room): come up behind instead
        if (attack) set(Mode.CREEP); else showIn = 60;
    }

    /** where they are heading, or facing when they stand */
    private Vec3d ahead() {
        Vec3d v = new Vec3d(victim.posX - victim.prevPosX, 0, victim.posZ - victim.prevPosZ);
        if (v.lengthSquared() < 0.0025 || v.lengthSquared() > 1) { Vec3d l = victim.getLookVec(); v = new Vec3d(l.x, 0, l.z); }
        return v.normalize();
    }

    /**
     * Footsteps a little out of step with yours, from its direction, that stop one step after you stop.
     */
    private void echoSteps(double d) {
        if (--echoSwitch <= 0) { echo = rnd.nextInt(5) < 2; echoSwitch = 160 + rnd.nextInt(240); }
        if (!echo || d > 40 || !(victim instanceof EntityPlayerMP)) return;
        double dx = victim.posX - victim.prevPosX, dz = victim.posZ - victim.prevPosZ, v = Math.sqrt(dx * dx + dz * dz);
        if (v > 0.03 && v < 1 && victim.onGround) {
            echoWalk += v;
            stoppedFor = 0;
            if (echoWalk > 2.3) { echoWalk = 0.3 * rnd.nextDouble(); stepBehind(d); }
        } else if (++stoppedFor == 9 && echoWalk > 0) { echoWalk = 0; stepBehind(d); }
    }

    private void stepBehind(double d) {
        Vec3d dir = cd.getPositionVector().subtract(victim.getPositionVector()).normalize().scale(Math.min(d, 9));
        String[] s = cd.spec.STEP;
        double x = victim.posX + dir.x, y = victim.posY, z = victim.posZ + dir.z;
        if (s.length > 0) cd.spec.spawner.playAt((EntityPlayerMP) victim, s[rnd.nextInt(s.length)], SoundCategory.HOSTILE, x, y, z, 0.5f, 0.9f);
        else ((EntityPlayerMP) victim).connection.sendPacket(new net.minecraft.network.play.server.SPacketSoundEffect(
                SoundEvents.BLOCK_STONE_STEP, SoundCategory.HOSTILE, x, y, z, 0.6f, 0.8f));
    }

    // ------------------------------------------------------------------ SHOW

    private void show() {
        double d = cd.getDistance(victim);
        stop();
        face();
        if (d < 3) { startHunt(true); return; }
        if (seen(42)) {
            noSight = 0;
            if (++seenTicks == 3) { cd.setSpotted(true); cd.stingSpotted(); }
            if (seenTicks >= (d < 7 ? 8 : reactAt)) react();
            return;
        }
        if (seenTicks > 0) { // they looked and turned away again: exactly the moment
            if (++noSight > 6) react();
            return;
        }
        noSight = StalkerSense.canSee(victim, head()) ? 0 : noSight + 1;
        if (noSight > (waitAhead ? 220 : 40)) { showIn = 60 + rnd.nextInt(100); set(Mode.STALK); return; }
        if (t == 120) stepBehind(d);
        if (t > 300) set(rnd.nextBoolean() ? Mode.CREEP : Mode.STALK);
    }

    /** it has been seen: slip away, stare back, or come */
    private void react() {
        acts++;
        noSight = 0;
        double d = cd.getDistance(victim);
        double slip = cd.spec.REACT_SLIP, stare = cd.spec.REACT_STARE, charge = cd.spec.REACT_CHARGE;
        if (acts == 1 && actsPlanned > 0) charge *= 0.25; // the first sight is a warning
        if (acts > actsPlanned) { slip *= 0.2; charge *= 2.5; }
        if (d < cd.spec.TOO_CLOSE) { slip *= 0.5; charge *= 2; }
        double r = rnd.nextDouble() * (slip + stare + charge);
        if (r < slip) set(Mode.SLIP);
        else if (r < slip + stare) set(Mode.STARE);
        else startHunt(false);
    }

    // ------------------------------------------------------------------ STARE

    private void stare() {
        double d = cd.getDistance(victim);
        boolean sight = StalkerSense.canSee(victim, head()) || cd.canEntityBeSeen(victim);
        boolean looking = seen(55);
        if (!sight) {
            if (++noSight > 50) { if (rnd.nextInt(3) == 0) startHunt(true); else { showIn = 40 + rnd.nextInt(80); set(Mode.STALK); } return; }
        } else noSight = 0;
        if (looking) {
            stop();
            face();
            if (!wasLooking) {
                looks++;
                gaze = 0;
                if (cd.getDistance(victim) < lookAwayDist - 1.5) cd.stingSpotted();
            }
            wasLooking = true;
            if (d < 5 || looks >= looksMax) { startHunt(false); return; }
            // out-staring it, or walking at it, does not make it go away
            if (++gaze > gazeMax) { if (rnd.nextDouble() < 0.6) startHunt(false); else set(Mode.SLIP); }
            return;
        }
        if (wasLooking) { wasLooking = false; lookAwayDist = d; gaze = 0; repath = 0; }
        gaze++;
        if (d > Math.max(4, lookAwayDist * 0.55)) {
            speed(0.3);
            if (--repath <= 0) { repath = 8; goVictim(); }
        } else { stop(); face(); }
        // right behind them and they still do not turn round
        if (d < 5 && gaze > 50) startHunt(true);
        else if (gaze > 240) set(Mode.CREEP);
    }

    // ------------------------------------------------------------------ CREEP

    private void creep() {
        double d = cd.getDistance(victim);
        if (seen(48)) {
            stop();
            face();
            if (++seenTicks == 2) { cd.setSpotted(true); cd.stingSpotted(); }
            if (seenTicks > (d < 9 ? 7 : 14)) react();
            return;
        }
        seenTicks = 0;
        cd.setSpotted(false);
        if (d < 3.6 && cd.canEntityBeSeen(victim)) {
            // at their back: stand there and wait for them to turn
            stop();
            face();
            if (++lookAround > 50) { lookAround = 0; if (acts >= actsPlanned) startHunt(true); else { acts++; cd.stingSpotted(); set(Mode.SLIP); } }
            return;
        }
        lookAround = 0;
        // a wall between them: it scratches at it
        if (d < 6 && cd.getNavigator().noPath() || scratch > 0) {
            if (++scratch % 18 == 0 && rnd.nextInt(3) > 0) cd.world.playSound(null, cd.posX, cd.posY + 1, cd.posZ, SoundEvents.BLOCK_STONE_HIT, SoundCategory.HOSTILE, 0.9f, 0.5f + rnd.nextFloat() * 0.2f);
            face();
            if (scratch > 160) { scratch = 0; showIn = 200 + rnd.nextInt(300); set(Mode.SLIP); }
            return;
        }
        speed(d > 20 ? 0.3 : d > 9 ? 0.23 : 0.17);
        if (--repath <= 0) { repath = 8; goVictim(); }
        if (t > 500) { showIn = 60 + rnd.nextInt(120); set(Mode.STALK); }
    }

    // ------------------------------------------------------------------ HUNT

    /** @param sudden no warning scream and stand-off, straight at them */
    private void startHunt(boolean sudden) {
        huntTicks = 0;
        flanked = false;
        VictimMemory.add(victim, cd.spec.modid, "hunts", 1);
        set(Mode.HUNT);
        stagger = 0;
        cd.stingSpotted();
        windup = sudden ? 0 : 8 + rnd.nextInt(10);
        if (cd.cfg.douse_lights && cd.getDistance(victim) < 14) StalkerSense.snuffLights(cd.world, cd, new BlockPos(victim), 6, 2);
    }

    private void hunt() {
        huntTicks++;
        if (windup > 0) { windup--; stop(); face(); return; }
        if (stagger > 0) { stagger--; stop(); face(); return; }
        double d = cd.getDistance(victim);
        boolean sees = cd.canEntityBeSeen(victim);
        unseen = sees ? 0 : unseen + 1;
        if (sees || unseen < 40 || d < 4) {
            known = victim.getPositionVector();
            Vec3d v = new Vec3d(victim.posX - victim.prevPosX, 0, victim.posZ - victim.prevPosZ);
            if (v.lengthSquared() > 0.0025 && v.lengthSquared() < 1) heading = v.normalize();
        }
        // close behind them it only just gains: breath on the neck instead of an instant kill
        double run = Math.sqrt(Math.pow(victim.posX - victim.prevPosX, 2) + Math.pow(victim.posZ - victim.prevPosZ, 2));
        if (d < 7 && run > 0.15) speed(Math.max(0.29, Math.min(run, 0.5) * 1.07)); else speed(-1);
        if (sees) cd.playChaseSound();
        cd.getLookHelper().setLookPositionWithEntity(victim, 60f, 60f);

        if (d * d <= reachSq() && sees) {
            if (attackIn <= 0) {
                attackIn = 24;
                stagger = 14;
                cd.swingArm(EnumHand.MAIN_HAND);
                cd.attackEntityAsMob(victim);
                // plays with its food: the first time it leaves them bleeding in the dark
                if (!toyed && victim.isEntityAlive() && victim.getHealth() < victim.getMaxHealth() * 0.45f) {
                    toyed = true;
                    if (rnd.nextDouble() < cd.spec.TOY_CHANCE) { showIn = 240 + rnd.nextInt(300); set(Mode.SLIP); return; }
                }
            }
        } else if (sees && d > 3.2 && d < 6.5 && leapIn <= 0 && cd.onGround && !cd.isCrawling() && !cd.isCrouchingCD()
                && Math.abs(victim.posY - cd.posY) < 2 && huntTicks > 25) {
            leapIn = 70 + rnd.nextInt(50);
            Vec3d a = StalkerSense.intercept(victim, 6).subtract(cd.getPositionVector());
            double l = Math.max(0.1, Math.sqrt(a.x * a.x + a.z * a.z));
            cd.motionX = a.x / l * 0.55;
            cd.motionZ = a.z / l * 0.55;
            cd.motionY = 0.32;
        }

        // around the corner they are running to
        if (!flanked && unseen == 50 && d > 14) {
            flanked = true;
            BlockPos g = StalkerSense.hiddenSpot(cd.world, victim, StalkerSense.intercept(victim, 40), cd.height, 8, 16, false, 14);
            if (g != null && !seen(60) && relocateReachable(g)) { unseen = 0; repath = 0; }
        }

        if (--repath <= 0 || cd.getNavigator().noPath() && repath < 6) {
            repath = d < 8 ? 4 : d < 20 ? 8 : 14;
            if (unseen < 40) goVictim();
            else {
                BlockPos g = StalkerSense.ground(cd.world, new BlockPos(known.add(heading.scale(6))), 4, 1);
                if (g == null || !go(g)) go(new BlockPos(known));
                repath = 30;
            }
        }
        if (unseen > 40 && (cd.getDistanceSq(known.x, known.y, known.z) < 9 || unseen > 140)) { set(Mode.SEARCH); return; }

        // walled in or out of reach: no pushing against the wall for ever, it backs off and waits for them
        if (d < bestDist - 1 || d < 3.2) { bestDist = d; noProgress = 0; }
        else if (++noProgress > 60) { bestDist = d; if (noProgress > 180 && !reaches()) { showIn = 100 + rnd.nextInt(200); set(Mode.SLIP); return; } }

        int limit = cd.cfg.time_until_leave_chase * 20;
        if (huntTicks > limit && (d > 8 || huntTicks > limit * 3 / 2)) breakOff();
    }

    private void breakOff() {
        acts = 0;
        if (++searches > 2) set(Mode.LEAVE); else { showIn = 300 + rnd.nextInt(300); set(Mode.SLIP); }
    }

    private double reachSq() { return cd.width * 4 * cd.width * 4 + 1.3; }

    private boolean reaches() {
        Path p = cd.getNavigator().getPathToEntityLiving(victim);
        return cd.spec.spawner.canReach(p, victim);
    }

    // ------------------------------------------------------------------ SEARCH

    private void search() {
        double d = cd.getDistance(victim);
        double eyes = victim.isSneaking() ? 10 : 26;
        boolean front = cd.getLookVec().dotProduct(victim.getPositionEyes(1f).subtract(cd.getPositionEyes(1f)).normalize()) > 0.2;
        if (cd.canEntityBeSeen(victim) && (d < 4 || front && d < eyes)) {
            set(Mode.HUNT);
            cd.stingSpotted();
            return;
        }
        Hearing.Noise n = Hearing.heard(cd.world, cd.getPositionVector(), cd.cfg.hearing_range, 40);
        if (n != null && n.time > noiseTime && n.who == victim) {
            noiseTime = n.time;
            known = new Vec3d(n.pos.getX() + 0.5, n.pos.getY(), n.pos.getZ() + 0.5);
            lookAround = 0;
            speed(0.3);
            go(n.pos);
            return;
        }
        if (cd.getNavigator().noPath()) {
            // stop, look left, look right
            if (++lookAround < 28) {
                double a = Math.toRadians(cd.renderYawOffset + (lookAround < 14 ? -70 : 70));
                cd.getLookHelper().setLookPosition(cd.posX - Math.sin(a) * 6, cd.posY + cd.getEyeHeight() - 0.4, cd.posZ + Math.cos(a) * 6, 12f, 20f);
                return;
            }
            lookAround = 0;
            speed(0.2);
            // corners around the place it lost them, first of all the way they were running
            for (int i = 0; i < 6; i++) {
                double a = rnd.nextDouble() * Math.PI * 2, r = 4 + rnd.nextDouble() * 8;
                Vec3d c = t < 80 ? known.add(heading.scale(8)) : known;
                BlockPos g = StalkerSense.ground(cd.world, new BlockPos(c.x + Math.cos(a) * r, c.y, c.z + Math.sin(a) * r), 4, 1);
                if (g != null && go(g)) break;
            }
        }
        if (t > searchLen) breakOff();
    }

    // ------------------------------------------------------------------ SLIP / LEAVE

    private void slip(boolean forGood) {
        cd.setFleeing(true);
        if (victim != null && !valid(victim)) victim = null;
        EntityPlayer w = StalkerSense.watcher(cd, 64, 60);
        if (w == null && t > 15) {
            if (forGood) { cd.disappear(); return; }
            exposedTicks = 0;
            // out of sight but still at their heels is not gone
            if (victim == null || cd.getDistance(victim) > 13 || t > 200) { showIn = Math.max(showIn, 160 + rnd.nextInt(320)); set(Mode.STALK); return; }
        }
        if (w != null) exposedTicks++;
        EntityPlayer from = w != null ? w : victim;
        speed(-1);
        if (from != null && (--repath <= 0 || cd.getNavigator().noPath())) {
            repath = 25;
            BlockPos g = StalkerSense.hiddenSpot(cd.world, from, cd.getPositionVector(), cd.height, 8, 34, false, 14);
            if (g == null || !goAround(g)) {
                Vec3d v = RandomPositionGenerator.findRandomTargetBlockAwayFrom(cd, 16, 7, from.getPositionVector());
                if (v != null) go(new BlockPos(v));
            }
        }
        if (exposedTicks == 12) cd.playFleeSound();
        // nowhere to hide: cornered
        if (!forGood && exposedTicks > 110 && victim != null) startHunt(true);
        else if (forGood && t > 600) cd.disappear();
    }

    // ------------------------------------------------------------------ no victim

    private void wander() {
        if (!cd.getNavigator().noPath() || --repath > 0) return;
        repath = 40 + rnd.nextInt(60);
        speed(0.13);
        Hearing.Noise n = Hearing.heard(cd.world, cd.getPositionVector(), cd.cfg.hearing_range, 200);
        if (n != null) { go(n.pos); return; }
        Vec3d v = RandomPositionGenerator.findRandomTarget(cd, 14, 6);
        if (v != null) go(new BlockPos(v));
    }

    // ------------------------------------------------------------------ events

    void hurt(Entity by) {
        if (mode == Mode.LEAVE || !(by instanceof EntityPlayer) || !valid((EntityPlayer) by)) return;
        victim = (EntityPlayer) by;
        if (!retreated && cd.getHealth() < cd.getMaxHealth() * 0.35f) {
            // it comes back, once
            retreated = true;
            if (cd.spec.WILD) victim.addPotionEffect(new PotionEffect(ModernEffects.DARKNESS, 120, 1));
            showIn = 200 + rnd.nextInt(200);
            set(Mode.SLIP);
            cd.heal(cd.getMaxHealth() * 0.15f);
            return;
        }
        if (mode == Mode.HUNT) { windup = 0; known = victim.getPositionVector(); unseen = 0; return; }
        if (mode == Mode.SLIP && t < 60 && retreated) return;
        if (cd.getDistance(victim) > 24) set(Mode.SLIP); else startHunt(true);
    }

    /** a zombie or golem hitting it gets one back, but does not distract it */
    private void swipeAtPests() {
        EntityLivingBase r = cd.getRevengeTarget();
        if (r == null || r instanceof EntityPlayer || attackIn > 0 || !r.isEntityAlive() || cd.getDistanceSq(r) > 7) return;
        attackIn = 20;
        cd.swingArm(EnumHand.MAIN_HAND);
        cd.attackEntityAsMob(r);
    }

    // ------------------------------------------------------------------ helpers

    private Vec3d head() { return new Vec3d(cd.posX, cd.posY + cd.height * 0.9, cd.posZ); }

    private boolean seen(double halfFov) { return cd.getDistanceSq(victim) < 64 * 64 && StalkerSense.seenBy(victim, cd, halfFov); }

    private void stop() {
        cd.getNavigator().clearPath();
        cd.motionX *= 0.3;
        cd.motionZ *= 0.3;
    }

    private void face() {
        cd.getLookHelper().setLookPositionWithEntity(victim, 40f, 40f);
        float yaw = (float) (MathHelper.atan2(victim.posZ - cd.posZ, victim.posX - cd.posX) * 180 / Math.PI) - 90f;
        float turn = MathHelper.clamp(MathHelper.wrapDegrees(yaw - cd.renderYawOffset), -25f, 25f);
        cd.rotationYaw = cd.renderYawOffset = cd.renderYawOffset + turn;
    }

    /**
     * Walking speed in blocks per tick (a player walks 0.216, sprints 0.28); negative = its configured chase
     * speed. A mob's ground speed grows with the square of its speed value.
     */
    private void speed(double v) {
        double attr = Math.max(0.05, cd.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MOVEMENT_SPEED).getAttributeValue());
        double limit = cd.cfg.chase_speed_limit <= 0 ? 0.85 : Math.min(0.85, Math.sqrt(cd.cfg.chase_speed_limit / 20 / 2.16) / attr);
        cd.brainSpeed = v < 0 ? limit : Math.min(limit, Math.sqrt(v / 2.16) / attr);
    }

    private boolean go(BlockPos p) {
        Path path = cd.getNavigator().getPathToPos(p);
        return path != null && cd.getNavigator().setPath(path, cd.getSpeedModifier());
    }

    /** like go, but never past the player: a retreat that leads between their legs is no retreat */
    private boolean goAround(BlockPos p) {
        Path path = cd.getNavigator().getPathToPos(p);
        if (path == null) return false;
        double keep = victim == null ? 0 : Math.min(5, cd.getDistance(victim) - 1);
        if (keep > 0)
            for (int i = 0; i < path.getCurrentPathLength(); i++) {
                PathPoint q = path.getPathPointFromIndex(i);
                if (victim.getDistanceSq(q.x + 0.5, q.y, q.z + 0.5) < keep * keep) return false;
            }
        return cd.getNavigator().setPath(path, cd.getSpeedModifier());
    }

    private void goVictim() {
        Path path = cd.getNavigator().getPathToEntityLiving(victim);
        // a fresh path starts at the block centre: skip the node it already stands on, or it twitches back
        if (path != null && path.getCurrentPathLength() > 1 && path.getCurrentPathIndex() == 0) {
            PathPoint a = path.getPathPointFromIndex(0), b = path.getPathPointFromIndex(1);
            if (a.y == b.y && cd.getDistanceSq(a.x + 0.5, a.y, a.z + 0.5) < 0.8) path.setCurrentPathIndex(1);
        }
        cd.getNavigator().setPath(path, cd.getSpeedModifier());
    }

    private boolean relocateHidden(double min, double max) {
        if (StalkerSense.watcher(cd, 64, 70) != null) return false;
        BlockPos g = StalkerSense.hiddenSpot(cd.world, victim, null, cd.height, min, max, false, 14);
        return g != null && relocateReachable(g);
    }

    /** teleports only to places that are connected to the player: next door in a sealed cave is not "closer" */
    private boolean relocateReachable(BlockPos g) {
        double x = cd.posX, y = cd.posY, z = cd.posZ;
        boolean ground = cd.onGround;
        cd.setPosition(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
        cd.onGround = true;
        cd.getNavigator().clearPath();
        boolean ok = reaches();
        cd.setPosition(x, y, z);
        cd.onGround = ground;
        if (ok) cd.relocate(g);
        return ok;
    }
}
