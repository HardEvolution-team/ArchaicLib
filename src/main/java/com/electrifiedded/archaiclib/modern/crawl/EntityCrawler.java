package com.electrifiedded.archaiclib.modern.crawl;

import com.electrifiedded.archaiclib.modern.entity.ModernSerializers;
import com.electrifiedded.archaiclib.modern.world.VoxelQuery;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.joml.Vector3d;

/**
 * A creature that moves over floors, walls, ceilings and trees with {@link CrawlBody} instead of vanilla physics.
 * The entity position is the middle of its body, {@link #upVec()} is where its back points. The client poses it with
 * a {@code client.CrawlVisual}. Subclasses drive {@link #body} from {@link #think()}.
 * Register with tracking frequency 1 and no velocity updates.
 */
public abstract class EntityCrawler extends EntityMob {
    private static final DataParameter<Integer> UP = EntityDataManager.createKey(EntityCrawler.class, DataSerializers.VARINT);
    private static final DataParameter<Integer> FWD = EntityDataManager.createKey(EntityCrawler.class, DataSerializers.VARINT);
    private static final DataParameter<Integer> MODE = EntityDataManager.createKey(EntityCrawler.class, DataSerializers.VARINT);
    private static final DataParameter<Integer> WATCH = EntityDataManager.createKey(EntityCrawler.class, DataSerializers.VARINT);
    private static final DataParameter<Vec3d> LOOK = EntityDataManager.createKey(EntityCrawler.class, ModernSerializers.VEC3D);
    private static final DataParameter<Boolean> AIR = EntityDataManager.createKey(EntityCrawler.class, DataSerializers.BOOLEAN);
    private static final Vec3d NOWHERE = new Vec3d(0, -1000, 0);

    /** server only, null on the client */
    public CrawlBody body;
    /** the client's {@code CrawlVisual} */
    public Object visual;
    public final VoxelQuery query;
    /** height over the surface when standing upright / when on all fours on a wall */
    protected float standHeight = 1.6f, crawlHeight = 0.9f;
    private float tall;
    /** client: orientation at the previous and this tick */
    public final Vector3d upPrev = new Vector3d(0, 1, 0), upNow = new Vector3d(0, 1, 0), fwdPrev = new Vector3d(0, 0, 1), fwdNow = new Vector3d(0, 0, 1);
    private boolean oriented;
    /** ticks since {@link #mode()} changed, both sides */
    public int modeTicks;
    private int lastMode;

    protected EntityCrawler(World w, float width, float stand, float crawl) {
        super(w);
        query = new VoxelQuery(w);
        standHeight = tall = stand;
        crawlHeight = crawl;
        if (!w.isRemote) body = new CrawlBody(query);
        noClip = true;
        setNoGravity(true);
        setSize(width, stand);
        setPosition(posX, posY, posZ);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataManager.register(UP, pack(new Vector3d(0, 1, 0)));
        dataManager.register(FWD, pack(new Vector3d(0, 0, 1)));
        dataManager.register(MODE, 0);
        dataManager.register(WATCH, -1);
        dataManager.register(LOOK, NOWHERE);
        dataManager.register(AIR, false);
    }

    // ------------------------------------------------------------------ state

    public int mode() { return dataManager.get(MODE); }

    public void mode(int m) { if (mode() != m) { dataManager.set(MODE, m); modeTicks = 0; lastMode = m; } }

    public boolean airborne() { return dataManager.get(AIR); }

    /** eyes on an entity (null: nothing) */
    public void watch(Entity e) {
        dataManager.set(WATCH, e == null ? -1 : e.getEntityId());
        if (e != null) dataManager.set(LOOK, NOWHERE);
    }

    /** face turned to a point */
    public void watch(Vec3d p) { dataManager.set(WATCH, -1); dataManager.set(LOOK, p == null ? NOWHERE : p); }

    /** what the head is turned to, or null */
    public Vector3d lookPoint(float pt) {
        int id = dataManager.get(WATCH);
        if (id >= 0) {
            Entity e = world.getEntityByID(id);
            if (e == null) return null;
            return new Vector3d(e.lastTickPosX + (e.posX - e.lastTickPosX) * pt, e.lastTickPosY + (e.posY - e.lastTickPosY) * pt + e.getEyeHeight(),
                    e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt);
        }
        Vec3d l = dataManager.get(LOOK);
        return l.y < -500 ? null : new Vector3d(l.x, l.y, l.z);
    }

    public Vector3d upVec() { return body != null ? body.up : upNow; }
    public Vector3d fwdVec() { return body != null ? body.fwd : fwdNow; }

    /** a point {@code h} over the surface and {@code f} ahead of the middle */
    public Vec3d bodyPoint(double h, double f) {
        Vector3d u = upVec(), d = fwdVec();
        double k = h - 0.45;
        return new Vec3d(posX + u.x * k + d.x * f, posY + u.y * k + d.y * f, posZ + u.z * k + d.z * f);
    }

    /** how high it holds itself on a floor when nothing is in the way; may depend on {@link #mode()} */
    protected float posture() { return standHeight; }

    /** current height over the surface, for hitbox and eyes */
    public float bodyHeight() { return tall; }

    // ------------------------------------------------------------------ server

    /** the brain: every server tick while alive and not NoAI */
    protected abstract void think();

    @Override
    protected void initEntityAI() {}

    @Override
    protected void updateAITasks() { think(); }

    /** called when it lands after a leap or fall */
    protected void landed(int airTicks) {}

    @Override
    public void travel(float strafe, float vertical, float forward) {
        if (world.isRemote || body == null) return;
        if (body.pos.distanceSquared(posX, posY, posZ) > 0.01) body.place(posX, posY, posZ); // moved from outside
        body.limp = getHealth() <= 0;
        boolean was = body.air;
        int at = body.airTicks;
        body.tick();
        if (was && !body.air) landed(at);
        motionX = motionY = motionZ = 0;
        fallDistance = 0;
        onGround = !body.air;
        if (ticksExisted % 4 == 0) tall = (float) Math.max(0.6, body.up.y > 0.7 ? Math.min(posture(), body.headroom(standHeight + 0.2)) : crawlHeight);
        setPosition(body.pos.x, body.pos.y, body.pos.z);
        rotationYaw = renderYawOffset = rotationYawHead = (float) Math.toDegrees(MathHelper.atan2(-body.fwd.x, body.fwd.z));
        rotationPitch = 0;
        dataManager.set(UP, pack(body.up));
        dataManager.set(FWD, pack(body.fwd));
        dataManager.set(AIR, body.air);
        limbSwingAmount = 0;
    }

    /** ticks from death to disappearing */
    public int deathLength() { return 70; }

    @Override
    protected void onDeathUpdate() {
        if (++deathTime < deathLength()) return;
        if (!world.isRemote && recentlyHit > 0 && canDropLoot() && world.getGameRules().getBoolean("doMobLoot"))
            for (int xp = getExperiencePoints(attackingPlayer); xp > 0; ) {
                int n = EntityXPOrb.getXPSplit(xp);
                xp -= n;
                world.spawnEntity(new EntityXPOrb(world, posX, posY, posZ, n));
            }
        setDead();
    }

    // ------------------------------------------------------------------ both sides

    @Override
    public void onUpdate() {
        super.onUpdate();
        modeTicks++;
        if (!world.isRemote) return;
        if (lastMode != mode()) { lastMode = mode(); modeTicks = 0; }
        upPrev.set(upNow); fwdPrev.set(fwdNow);
        Vector3d u = unpack(dataManager.get(UP)), f = unpack(dataManager.get(FWD));
        if (!oriented) { oriented = true; upNow.set(u); fwdNow.set(f); upPrev.set(u); fwdPrev.set(f); }
        // positions arrive smoothed over three ticks: the orientation keeps the same pace
        upNow.lerp(u, 0.45);
        if (upNow.lengthSquared() < 1e-4) upNow.set(u);
        upNow.normalize();
        fwdNow.lerp(f, 0.45);
        fwdNow.fma(-fwdNow.dot(upNow), upNow);
        if (fwdNow.lengthSquared() < 1e-4) fwdNow.set(f);
        fwdNow.normalize();
        if (ticksExisted % 4 == 0) {
            VoxelQuery.Hit h = query.raycast(new Vector3d(posX, posY, posZ), upNow, standHeight);
            tall = upNow.y > 0.7 ? (float) Math.min(posture(), h == null ? standHeight : h.dist + 0.45) : crawlHeight;
        }
        setPosition(posX, posY, posZ);
    }

    private static int pack(Vector3d v) {
        return ((int) Math.round(v.x * 511) + 512) << 20 | ((int) Math.round(v.y * 511) + 512) << 10 | (int) Math.round(v.z * 511) + 512;
    }

    private static Vector3d unpack(int i) {
        return new Vector3d(((i >> 20 & 1023) - 512) / 511.0, ((i >> 10 & 1023) - 512) / 511.0, ((i & 1023) - 512) / 511.0).normalize();
    }

    /** the box runs from the surface to the top of the body along {@link #upVec()} */
    @Override
    public void setPosition(double x, double y, double z) {
        posX = x; posY = y; posZ = z;
        if (query == null) { super.setPosition(x, y, z); return; }
        Vector3d u = upVec();
        double r = width / 2, a = -0.45, b = tall - 0.45, rx = r * (1 - Math.abs(u.x)), ry = r * (1 - Math.abs(u.y)), rz = r * (1 - Math.abs(u.z));
        setEntityBoundingBox(new AxisAlignedBB(
                x + Math.min(a * u.x, b * u.x) - rx, y + Math.min(a * u.y, b * u.y) - ry, z + Math.min(a * u.z, b * u.z) - rz,
                x + Math.max(a * u.x, b * u.x) + rx, y + Math.max(a * u.y, b * u.y) + ry, z + Math.max(a * u.z, b * u.z) + rz));
    }

    @Override public void setLocationAndAngles(double x, double y, double z, float yaw, float pitch) {
        super.setLocationAndAngles(x, y, z, yaw, pitch);
        if (body != null) {
            body.place(x, y, z);
            double a = Math.toRadians(yaw);
            body.up.set(0, 1, 0); body.fwd.set(-Math.sin(a), 0, Math.cos(a));
            dataManager.set(UP, pack(body.up));
            dataManager.set(FWD, pack(body.fwd));
        }
    }

    @Override public void move(MoverType type, double x, double y, double z) { setPosition(posX + x, posY + y, posZ + z); }

    @Override public float getEyeHeight() { return query == null ? 0.5f : (float) (upVec().y * (tall * 0.85 - 0.45)); }

    @Override public Vec3d getPositionEyes(float pt) { return bodyPoint(tall * 0.85, 0.4); }

    @Override
    @SideOnly(Side.CLIENT)
    public AxisAlignedBB getRenderBoundingBox() { return getEntityBoundingBox().grow(standHeight); }

    @Override
    @SideOnly(Side.CLIENT)
    public int getBrightnessForRender() {
        BlockPos p = new BlockPos(posX, posY, posZ);
        return world.isBlockLoaded(p) ? world.getCombinedLight(p, 0) : 0;
    }

    @Override public void knockBack(Entity e, float strength, double x, double z) {
        if (body == null) return;
        double l = Math.sqrt(x * x + z * z);
        if (l > 1e-4) body.push(-x / l * strength * 0.5, body.air ? 0.1 : 0, -z / l * strength * 0.5);
        setPosition(body.pos.x, body.pos.y, body.pos.z);
    }

    @Override public boolean isEntityInsideOpaqueBlock() { return false; }
    @Override public void fall(float distance, float multiplier) {}
    @Override public boolean isOnLadder() { return false; }
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public boolean isPushedByWater() { return false; }
    @Override protected void collideWithEntity(Entity e) {}
    @Override public boolean canBePushed() { return false; }
    @Override public boolean isEntityInvulnerable(DamageSource s) {
        return s == DamageSource.IN_WALL || s == DamageSource.CRAMMING || s == DamageSource.FALL || super.isEntityInvulnerable(s);
    }
}
