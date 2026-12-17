package com.electrifiedded.archaiclib.modern.babaika;

import com.electrifiedded.archaiclib.modern.entity.EntityGeoMob;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IEntityLivingData;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.pathfinding.PathNavigate;
import net.minecraft.pathfinding.PathNodeType;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.List;

/** CaveDwellerEntity: spawns invisible, stalks, and when spotted stares, flees or charges; leaves after a while. */
public abstract class EntityBabaika extends EntityGeoMob {
    public static final DataParameter<Boolean> FLEEING = EntityDataManager.createKey(EntityBabaika.class, DataSerializers.BOOLEAN);
    public static final DataParameter<Boolean> CROUCHING = EntityDataManager.createKey(EntityBabaika.class, DataSerializers.BOOLEAN);
    public static final DataParameter<Boolean> CRAWLING = EntityDataManager.createKey(EntityBabaika.class, DataSerializers.BOOLEAN);
    public static final DataParameter<Boolean> SPOTTED = EntityDataManager.createKey(EntityBabaika.class, DataSerializers.BOOLEAN);
    public static final DataParameter<Boolean> CLIMBING = EntityDataManager.createKey(EntityBabaika.class, DataSerializers.BOOLEAN);
    /** 1.20 Mob.setAggressive (synced mob flag) */
    public static final DataParameter<Boolean> AGGRESSIVE = EntityDataManager.createKey(EntityBabaika.class, DataSerializers.BOOLEAN);

    public Roll currentRoll = Roll.STROLL;
    public boolean isFleeing, hasSpawned, pleaseStopMoving, targetIsFacingMe;
    private int ticksTillRemove, chaseSoundClock, voidHits;
    /** smart AI: how often it already hid and came back after fleeing */
    public int returns;
    private boolean playedFlee, playedSpotted, startedChaseSound, playedDeath;

    public final BabaikaSpec spec;
    /** 2.17.64: climbing (walls only where they lead somewhere, ladders, vines), real swimming, crawl gaps, ledge mantle, unstuck */
    public final com.electrifiedded.archaiclib.modern.entity.HunterMobility hm;
    public final BabaikaConfig cfg;

    protected EntityBabaika(World w, BabaikaSpec spec) {
        super(w);
        this.spec = spec;
        this.cfg = spec.cfg;
        // applyEntityAttributes runs inside super(), before spec is set
        getEntityAttribute(SharedMonsterAttributes.ARMOR).setBaseValue(spec.ARMOR);
        setSize(spec.WIDTH, spec.HEIGHT);
        hm = new com.electrifiedded.archaiclib.modern.entity.HunterMobility(this).clear(1).swim(spec.WILD ? 1.4 : 1.2);
        hm.canClimb = cfg.can_climb;
        hm.climbGate = () -> !isCrawling();
        hm.pursuing = () -> isAggressive() && !isFleeing && getAttackTarget() != null;
        initBabaikaAI();
        stepHeight = 1.0f; // 0.6 + STEP_HEIGHT_ADDITION 0.4
        ticksTillRemove = cfg.time_until_leave * 20;
        setPathPriority(PathNodeType.RAIL, 0f);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataManager.register(FLEEING, false);
        dataManager.register(CROUCHING, false);
        dataManager.register(CRAWLING, false);
        dataManager.register(SPOTTED, false);
        dataManager.register(CLIMBING, false);
        dataManager.register(AGGRESSIVE, false);
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getAttributeMap().registerAttribute(SharedMonsterAttributes.ATTACK_SPEED);
        getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(60);
        getEntityAttribute(SharedMonsterAttributes.ATTACK_DAMAGE).setBaseValue(6);
        getEntityAttribute(SharedMonsterAttributes.ATTACK_SPEED).setBaseValue(0.35);
        getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).setBaseValue(0.3);
        getEntityAttribute(SharedMonsterAttributes.FOLLOW_RANGE).setBaseValue(100);
    }

    @Nullable
    @Override
    public IEntityLivingData onInitialSpawn(DifficultyInstance diff, @Nullable IEntityLivingData data) {
        set(SharedMonsterAttributes.MAX_HEALTH, cfg.maximum_health);
        set(SharedMonsterAttributes.ATTACK_DAMAGE, cfg.attack_damage);
        set(SharedMonsterAttributes.ATTACK_SPEED, cfg.attack_speed);
        set(SharedMonsterAttributes.MOVEMENT_SPEED, cfg.movement_speed);
        set(SharedMonsterAttributes.ARMOR, cfg.maximum_armor);
        return super.onInitialSpawn(diff, data);
    }

    private void set(net.minecraft.entity.ai.attributes.IAttribute a, double v) {
        IAttributeInstance i = getEntityAttribute(a);
        if (i == null) return;
        i.setBaseValue(v);
        if (a == SharedMonsterAttributes.MAX_HEALTH) setHealth((float) v);
        else if (a == SharedMonsterAttributes.MOVEMENT_SPEED) setAIMoveSpeed((float) v);
    }

    /** EntityLiving calls this from its constructor, before spec exists: the goals are added by initBabaikaAI */
    @Override
    protected void initEntityAI() {}

    protected void initBabaikaAI() {
        if (spec.BREAK_BLOCKS) tasks.addTask(1, new BabaikaAI.BreakBlocks(this));
        else if (cfg.can_break_door) tasks.addTask(2, new BabaikaAI.BreakDoor(this));
        tasks.addTask(1, new BabaikaAI.Chase(this));
        tasks.addTask(1, new BabaikaAI.Flee(this, spec.FLEE_SECONDS, spec.FLEE_SPEED));
        tasks.addTask(2, new BabaikaAI.BreakInvis(this));
        tasks.addTask(2, new BabaikaAI.Stare(this));
        if (cfg.smart_ai && !spec.STALKER && !spec.WILD) tasks.addTask(3, new BabaikaAI.Creep(this));
        tasks.addTask(spec.STALKER ? 3 : 4, spec.STALKER ? new BabaikaAI.Stalk(this, 0.35) : new BabaikaAI.Stroll(this, 0.35));
        if (spec.UPSTREAM_16) targetTasks.addTask(0, new BabaikaAI.HurtBy(this));
        targetTasks.addTask(1, new BabaikaAI.TargetTooClose(this, spec.TOO_CLOSE));
        targetTasks.addTask(2, new BabaikaAI.TargetSeesMe(this));
        if (spec.WILD) {
            // the hound also hunts other mobs; the chase goal only handles player targets it has been seen by
            targetTasks.addTask(3, new net.minecraft.entity.ai.EntityAINearestAttackableTarget<>(this, net.minecraft.entity.EntityLiving.class, 10, true, false,
                    e -> !(e instanceof EntityBabaika)));
            tasks.addTask(4, new net.minecraft.entity.ai.EntityAIAttackMelee(this, 1.0, true) {
                @Override public boolean shouldExecute() { return !(getAttackTarget() instanceof EntityPlayer) && currentRoll != Roll.FLEE && super.shouldExecute(); }
            });
        }
    }

    /** ServerConfig.CAN_DISABLE_SHIELDS: the hit knocks a raised shield down like an axe does */
    @Override
    public boolean attackEntityAsMob(Entity target) {
        boolean hit = super.attackEntityAsMob(target);
        if (cfg.can_disable_shields && target instanceof EntityPlayer) {
            EntityPlayer p = (EntityPlayer) target;
            if (p.isActiveItemStackBlocking() && p.getActiveItemStack().getItem() == net.minecraft.init.Items.SHIELD) {
                p.getCooldownTracker().setCooldown(net.minecraft.init.Items.SHIELD, 100);
                p.resetActiveHand();
                world.setEntityState(p, (byte) 30);
            }
        }
        return hit;
    }

    @Override
    protected PathNavigate createNavigator(World w) { return new BabaikaNavigate(this, w); }

    // ---- state ----

    public boolean isAggressive() { return dataManager.get(AGGRESSIVE); }
    public void setAggressive(boolean b) { dataManager.set(AGGRESSIVE, b); }
    public boolean isCrawling() { return dataManager.get(CRAWLING); }
    public boolean isCrouchingCD() { return dataManager.get(CROUCHING); }
    public boolean isFleeingSynced() { return dataManager.get(FLEEING); }
    public boolean isSpotted() { return dataManager.get(SPOTTED); }

    public void setCrawling(boolean b) {
        if (b) dataManager.set(CROUCHING, false);
        dataManager.set(CRAWLING, b);
        refreshDimensions();
    }

    public void refreshDimensions() {
        float h = isCrawling() ? 0.5f : isCrouchingCD() ? 1.7f : spec.HEIGHT;
        if (h != height) setSize(spec.WIDTH, h);
    }

    @Override
    public void notifyDataManagerChange(DataParameter<?> key) {
        super.notifyDataManagerChange(key);
        if (CRAWLING.equals(key) || CROUCHING.equals(key)) refreshDimensions();
    }

    public double getSpeedModifier() { return isCrawling() ? 0.35 : isCrouchingCD() ? 0.6 : 0.85; }

    public void reRoll() { currentRoll = Roll.values()[rand.nextInt(3)]; }

    public void pickRoll(List<Roll> rolls) { currentRoll = rolls.get(rand.nextInt(rolls.size())); }

    /** moves to a spot (teleport, no effects) and forgets the current path */
    public void relocate(BlockPos p) {
        getNavigator().clearPath();
        setPositionAndUpdate(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
    }

    /**
     * Smart AI: while the player looks away it is suddenly nearer, on the line towards them, outside their view
     * cone, so it is just there when they look back. Needs a free standing spot; false when none.
     */
    public boolean creepCloser(EntityPlayer p, double factor, double minDist) {
        double d = getDistance(p);
        if (d * factor < minDist) return false;
        for (int i = 0; i < 6; i++) {
            double f = factor + (rand.nextDouble() - 0.5) * 0.2, side = (rand.nextDouble() - 0.5) * 4;
            Vec3d dir = new Vec3d(posX - p.posX, 0, posZ - p.posZ).normalize();
            double x = p.posX + dir.x * d * f - dir.z * side, z = p.posZ + dir.z * d * f + dir.x * side;
            BlockPos g = com.electrifiedded.archaiclib.modern.horror.StalkerSense.ground(world, new BlockPos(x, posY, z), 6, height);
            if (g == null) continue;
            Vec3d head = new Vec3d(g.getX() + 0.5, g.getY() + height * 0.9, g.getZ() + 0.5);
            if (com.electrifiedded.archaiclib.modern.horror.StalkerSense.inCone(p, head, 70)) continue;
            relocate(g);
            return true;
        }
        return false;
    }

    /**
     * Smart AI: instead of leaving after a flee it hides out of sight 18-32 blocks from the player and starts
     * stalking again (once per creature, flee_return_chance).
     */
    public boolean tryRegroup() {
        EntityLivingBase t = getAttackTarget();
        if (!cfg.smart_ai || returns > 0 || !(t instanceof EntityPlayer) || rand.nextDouble() >= cfg.flee_return_chance) return false;
        BlockPos g = com.electrifiedded.archaiclib.modern.horror.StalkerSense.hiddenSpot(world, (EntityPlayer) t, null, height, 18, 32, false, 20);
        if (g == null) return false;
        returns++;
        relocate(g);
        currentRoll = Roll.STROLL;
        isFleeing = false;
        playedFlee = playedSpotted = startedChaseSound = false;
        dataManager.set(FLEEING, false);
        dataManager.set(SPOTTED, false);
        setAggressive(false);
        setAttackTarget(null);
        ticksTillRemove = Math.max(ticksTillRemove, 90 * 20);
        return true;
    }

    public void disappear() {
        playAround(spec.DISAPPEAR);
        setDead();
    }

    // ---- tick ----

    @Override
    public void onUpdate() {
        if (!world.isRemote && --ticksTillRemove <= 0) disappear();
        EntityLivingBase target = getAttackTarget();
        if (target != null) targetIsFacingMe = isLookingAtMe(target, false);

        if (!world.isRemote) {
            if (!pleaseStopMoving) hm.tick();
            BlockPos pos = new BlockPos(this);
            boolean above1 = solid(pos.up()), above2 = solid(pos.up(2)), above3 = solid(pos.up(3));
            EnumFacing facing = getHorizontalFacing();
            BlockPos offset = new BlockPos(facing.getXOffset(), facing.getYOffset(), facing.getZOffset());
            boolean facingSolid = solid(pos.offset(facing));
            if (facingSolid) offset = offset.up();
            BlockPos o = pos.add(offset);
            boolean oSolid = solid(o), oAbove = solid(o.up()), oAbove2 = solid(o.up(2));
            boolean crouch = above2 || !oSolid && !oAbove && (oAbove2 || facingSolid && above3);
            boolean crawl = hm.gapAhead() && !hm.isClimbing() || above1 || !oSolid && oAbove || facingSolid && above2;
            if (isAggressive() || isFleeing) dataManager.set(SPOTTED, false);
            dataManager.set(CLIMBING, hm.isClimbing());
            dataManager.set(CROUCHING, crouch);
            setCrawling(crawl);
        }
        if (isSpotted()) playSpottedSound();
        refreshDimensions();
        getNavigator().setSpeed(getSpeedModifier());
        super.onUpdate();
    }

    /** 1.20 BlockState.isSolid (legacy "material is solid") */
    public boolean solid(BlockPos p) { return world.getBlockState(p).getMaterial().blocksMovement(); }

    public boolean isMovingFast() { return (Math.abs(motionX) + Math.abs(motionZ)) / 2.0 > 0.03; }

    // ---- climbing / movement ----

    @Override
    public boolean isOnLadder() { return hm == null ? super.isOnLadder() : hm.onLadder(super.isOnLadder()); }

    public boolean isClimbing() { return hm != null && hm.isClimbing() || world.isRemote && dataManager.get(CLIMBING); }

    @Override
    public void travel(float strafe, float vertical, float forward) {
        if (pleaseStopMoving) return; // MixinLivingEntity.pleaseStopMoving
        super.travel(strafe, vertical, forward);
    }

    /** MixinLivingEntity.fakeDepthStrider: the depth strider bonus is applied to the water slowdown */
    @Override
    protected float getWaterSlowDown() {
        float f1 = super.getWaterSlowDown();
        float f3 = (float) Math.min(3, cfg.depth_strider_bonus);
        if (!onGround) f3 *= 0.5f;
        return f1 + (0.54600006f - f1) * f3 / 3f;
    }

    @Override
    public boolean startRiding(Entity e, boolean force) { return cfg.allow_riding && super.startRiding(e, force); }

    @Override
    public void knockBack(Entity src, float strength, double x, double z) {
        if (!isClimbing()) super.knockBack(src, strength, x, z);
    }

    // ---- damage (ForgeEvents.handleHurt) ----

    @Override
    public boolean attackEntityFrom(DamageSource src, float amount) {
        boolean voidLike = src == DamageSource.DROWN || src == DamageSource.OUT_OF_WORLD;
        if (voidLike || src == DamageSource.IN_WALL) {
            if (voidLike && !world.isRemote && ++voidHits > 5) {
                voidHits = 0;
                if (!teleportToTarget()) {
                    int dim = world.provider.getDimension();
                    if (cfg.isValidDimension(dim))
                        spec.spawner.speedUpTimers(dim, (int) (cfg.can_spawn_min * 0.3), (int) (cfg.reset_noise_min * 0.3));
                    disappear();
                }
            }
            return false;
        }
        if (src == DamageSource.FALL) return false;
        return super.attackEntityFrom(src, amount);
    }

    @Override
    public void fall(float distance, float mult) {}

    public boolean isLookingAtMe(Entity target, boolean directly) {
        if (!spec.spawner.isValidTarget(target)) return false;
        if (target.getPositionEyes(1f).distanceTo(getPositionVector()) > cfg.spotting_range) return false;
        Vec3d view = target.getLook(1f).normalize();
        Vec3d diff = new Vec3d(posX - target.posX, posY + getEyeHeight() - (target.posY + target.getEyeHeight()), posZ - target.posZ).normalize();
        double dot = view.dotProduct(diff);
        return directly && target instanceof EntityPlayer ? dot > 0.99 && ((EntityPlayer) target).canEntityBeSeen(this) : dot > 0.3;
    }

    public boolean teleportToTarget() {
        EntityLivingBase t = getAttackTarget();
        if (t == null) return false;
        double r = 16, x, y, z;
        if (spec.STALKER) {
            // Hydra: a random point on a 8..16 block ring around the target
            double a = rand.nextDouble() * Math.PI * 2, dist = r * 0.5 + rand.nextDouble() * r * 0.5;
            x = t.posX + Math.cos(a) * dist;
            y = t.posY + (rand.nextInt((int) r) - r / 2);
            z = t.posZ + Math.sin(a) * dist;
        } else {
            Vec3d d = new Vec3d(posX - t.posX, posY + height * 0.5 - (t.posY + t.getEyeHeight()), posZ - t.posZ).normalize();
            x = posX + (rand.nextDouble() - 0.5) * (r / 2) - d.x * r;
            y = posY + (rand.nextInt((int) r) - r / 2) - d.y * r;
            z = posZ + (rand.nextDouble() - 0.5) * (r / 2) - d.z * r;
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(new BlockPos(x, y, z));
        while (p.getY() > 0 && !world.getBlockState(p).getMaterial().blocksMovement()) p.move(EnumFacing.DOWN);
        setPositionAndUpdate(p.getX(), p.getY(), p.getZ());
        return true;
    }

    // ---- sounds ----

    private SoundEvent sound(String n) { return SoundEvent.REGISTRY.getObject(new ResourceLocation(spec.modid, n)); }

    private String pick(String[] a) { return a[rand.nextInt(a.length)]; }

    private void playEntity(String n, float vol, float pitch) {
        SoundEvent ev = sound(n);
        if (ev != null) world.playSound(null, posX, posY, posZ, ev, SoundCategory.HOSTILE, vol, pitch);
    }

    /** playBlockPosSound: sent to every player within 60 blocks and played at the player (Goatman);
     *  upstream 1.6: within 32 blocks, played at the creature */
    private void playAround(String n) {
        if (world.isRemote) return;
        int radius = spec.UPSTREAM_16 ? 32 : 60;
        for (EntityPlayer p : world.playerEntities)
            if (p instanceof EntityPlayerMP && p.getDistanceSq(this) <= radius * radius) {
                if (spec.UPSTREAM_16) spec.spawner.playAt((EntityPlayerMP) p, n, SoundCategory.AMBIENT, posX, posY, posZ, 2f, 1f);
                else spec.spawner.playTo((EntityPlayerMP) p, n, SoundCategory.AMBIENT, 2f, 1f);
            }
    }

    public void playChaseSound() {
        if (!startedChaseSound && !isMovingFast()) return;
        if (chaseSoundClock <= 0) {
            playEntity(pick(spec.CHASE), 3f, 1f);
            startedChaseSound = true;
            chaseSoundClock = 5 * 20;
        }
        chaseSoundClock--;
    }

    public void playFleeSound() {
        if (playedFlee) return;
        playEntity(pick(spec.FLEE), 3f, 1f);
        playedFlee = true;
    }

    private void playSpottedSound() {
        if (playedSpotted || world.isRemote) return;
        playEntity(spec.SPOTTED, 3f, 1f);
        playedSpotted = true;
    }

    @Override
    protected void playStepSound(BlockPos pos, Block block) {
        super.playStepSound(pos, block);
        if (spec.STEP.length > 0) playEntity(pick(spec.STEP), 1f, 1f);
    }

    @Override
    protected void playHurtSound(DamageSource src) { playEntity(pick(spec.HURT), 2f, 1f); }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) { return sound(pick(spec.HURT)); }

    @Override
    protected SoundEvent getDeathSound() { return sound(spec.DEATH); }

    @Override
    protected float getSoundVolume() { return 0.4f; }

    // Pale Hound wolf noises (volume 2, every ~20 s)
    @Override
    public int getTalkInterval() { return spec.AMBIENT_INTERVAL; }

    @Override
    public void playLivingSound() {
        if (spec.AMBIENT.length > 0) playEntity(pick(spec.AMBIENT), 2f, 1f);
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() { return spec.AMBIENT.length > 0 ? sound(pick(spec.AMBIENT)) : null; }

    @Override
    protected void onDeathUpdate() {
        super.onDeathUpdate();
        if (!playedDeath) { playAround(spec.DEATH); playedDeath = true; }
    }

    @Override
    protected boolean canDespawn() { return false; }
}
