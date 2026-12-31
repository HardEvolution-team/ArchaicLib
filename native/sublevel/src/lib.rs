//! JNI bridge between `com.electrifiedded.archaiclib.modern.sublevel.NativePhysics` and Rapier.
//!
//! A moving body carries its blocks as voxel colliders placed around its centre of mass. The terrain is one voxel
//! collider per surface kind, edited voxel by voxel, so chunk section borders leave no seams. Blocks that are not full
//! cubes are separate cuboids.

use jni::objects::{JClass, JDoubleArray, JIntArray};
use jni::sys::{jboolean, jdouble, jint, jlong};
use jni::JNIEnv;
use rapier3d_f64::prelude::*;
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};

/// Friction of a moving body and of the terrain before the blocks' own factors.
const BODY_FRICTION: f64 = 0.525;
const TERRAIN_FRICTION: f64 = 0.5;
const SLEEP_THRESHOLD: f64 = 0.15;

type Surface = (u32, u32);

struct Scene {
    world: PhysicsWorld,
    drag: f64,
    bodies: HashMap<i32, RigidBodyHandle>,
    terrain: HashMap<Surface, ColliderHandle>,
    terrain_boxes: HashMap<(i32, i32, i32), ColliderHandle>,
}

struct BlockSurfaces;

/// A block's friction factor and restitution travel in the collider's user data.
fn pack(friction: f64, restitution: f64) -> u128 {
    ((friction as f32).to_bits() as u128) << 32 | (restitution as f32).to_bits() as u128
}

fn unpack(data: u128) -> (f64, f64) {
    (f32::from_bits((data >> 32) as u32) as f64, f32::from_bits(data as u32) as f64)
}

impl PhysicsHooks for BlockSurfaces {
    fn modify_solver_contacts(&self, context: &mut ContactModificationContext) {
        let (fa, ra) = unpack(context.colliders[context.collider1].user_data);
        let (fb, rb) = unpack(context.colliders[context.collider2].user_data);
        if let Some(contacts) = context.rigid_mut() {
            *contacts.friction *= fa * fb;
            *contacts.restitution = contacts.restitution.max(ra).max(rb);
        }
    }
}

fn surface(base: f64, friction: f64, restitution: f64, shape: SharedShape) -> ColliderBuilder {
    ColliderBuilder::new(shape)
        .friction(base)
        .density(0.0)
        .user_data(pack(friction, restitution))
        .active_hooks(ActiveHooks::MODIFY_SOLVER_CONTACTS)
}

unsafe fn scene<'a>(handle: jlong) -> &'a mut Scene {
    assert!(handle != 0, "no physics scene");
    &mut *(handle as *mut Scene)
}

/// A Rust panic must not cross into Java, it becomes an exception there.
fn guard<T: Default>(env: &mut JNIEnv, f: impl FnOnce(&mut JNIEnv) -> T) -> T {
    match catch_unwind(AssertUnwindSafe(|| f(env))) {
        Ok(value) => value,
        Err(cause) => {
            let text = cause
                .downcast_ref::<&str>()
                .map(|s| s.to_string())
                .or_else(|| cause.downcast_ref::<String>().cloned())
                .unwrap_or_else(|| "native physics panic".into());
            let _ = env.throw_new("java/lang/IllegalStateException", text);
            T::default()
        }
    }
}

fn doubles<const N: usize>(env: &mut JNIEnv, array: &JDoubleArray) -> [f64; N] {
    let mut out = [0.0; N];
    env.get_double_array_region(array, 0, &mut out).expect("short array");
    out
}

fn double_vec(env: &mut JNIEnv, array: &JDoubleArray) -> Vec<f64> {
    let mut out = vec![0.0; env.get_array_length(array).expect("array") as usize];
    env.get_double_array_region(array, 0, &mut out).expect("array");
    out
}

fn int_vec(env: &mut JNIEnv, array: &JIntArray) -> Vec<i32> {
    let mut out = vec![0; env.get_array_length(array).expect("array") as usize];
    env.get_int_array_region(array, 0, &mut out).expect("array");
    out
}

macro_rules! native {
    ($name:ident ($($arg:ident: $ty:ty),*) -> $ret:ty |$env:ident| $body:block) => {
        #[no_mangle]
        pub extern "system" fn $name<'l>(mut env: JNIEnv<'l>, _class: JClass<'l>, $($arg: $ty),*) -> $ret {
            guard(&mut env, |$env| $body)
        }
    };
}

// create(gravity, drag, {solver, pgs, stabilization, frequency, damping})
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_create
    (gx: jdouble, gy: jdouble, gz: jdouble, drag: jdouble, config: JDoubleArray<'l>) -> jlong |env| {
    let [solver, pgs, stabilization, frequency, damping] = doubles::<5>(env, &config);
    let mut world = PhysicsWorld::new();
    world.gravity = Vector::new(gx, gy, gz);
    let p = &mut world.integration_parameters;
    p.num_solver_iterations = solver as usize;
    p.num_internal_pgs_iterations = pgs as usize;
    p.num_internal_stabilization_iterations = stabilization as usize;
    p.contact_softness.natural_frequency = frequency;
    p.contact_softness.damping_ratio = damping;
    p.static_contact_softness = p.contact_softness;
    p.max_ccd_substeps = 3;
    p.normalized_prediction_distance = 0.005;
    p.normalized_max_corrective_velocity = 50.0;
    p.normalized_allowed_linear_error = 0.0025;
    Box::into_raw(Box::new(Scene {
        world,
        drag,
        bodies: HashMap::new(),
        terrain: HashMap::new(),
        terrain_boxes: HashMap::new(),
    })) as jlong
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_destroy
    (handle: jlong) -> () |_env| {
    if handle != 0 {
        drop(unsafe { Box::from_raw(handle as *mut Scene) });
    }
});

// pose: x, y, z of the centre of mass, then the quaternion x, y, z, w
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_addBody
    (handle: jlong, id: jint, pose: JDoubleArray<'l>) -> () |env| {
    let p = doubles::<7>(env, &pose);
    let s = unsafe { scene(handle) };
    let mut body = RigidBodyBuilder::dynamic()
        .ccd_enabled(true)
        .translation(Vector::new(p[0], p[1], p[2]))
        .linear_damping(s.drag)
        .angular_damping(s.drag)
        .build();
    body.set_rotation(Rotation::from_xyzw(p[3], p[4], p[5], p[6]), false);
    body.enable_gyroscopic_forces(true);
    let activation = body.activation_mut();
    activation.normalized_linear_threshold = SLEEP_THRESHOLD;
    activation.angular_threshold = SLEEP_THRESHOLD;
    let body = s.world.insert_body(body);
    s.bodies.insert(id, body);
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_removeBody
    (handle: jlong, id: jint) -> () |_env| {
    let s = unsafe { scene(handle) };
    if let Some(body) = s.bodies.remove(&id) {
        s.world.remove_body(body);
    }
});

// inertia: 3x3 by columns, about the centre of mass
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_setMass
    (handle: jlong, id: jint, mass: jdouble, inertia: JDoubleArray<'l>) -> () |env| {
    let m = doubles::<9>(env, &inertia);
    let s = unsafe { scene(handle) };
    let matrix = Matrix::from_cols(
        Vector::new(m[0], m[1], m[2]),
        Vector::new(m[3], m[4], m[5]),
        Vector::new(m[6], m[7], m[8]),
    );
    let body = &mut s.world.bodies[s.bodies[&id]];
    body.set_additional_mass_properties(MassProperties::with_inertia_matrix(Vector::ZERO, mass, matrix), true);
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_clearShapes
    (handle: jlong, id: jint) -> () |_env| {
    let s = unsafe { scene(handle) };
    let colliders: Vec<ColliderHandle> = s.world.bodies[s.bodies[&id]].colliders().to_vec();
    for collider in colliders {
        s.world.remove_collider(collider);
    }
});

// voxels: x, y, z triples; the voxel (0,0,0) has its corner at (ox, oy, oz) from the centre of mass
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_addVoxels
    (handle: jlong, id: jint, voxels: JIntArray<'l>, ox: jdouble, oy: jdouble, oz: jdouble,
     friction: jdouble, restitution: jdouble) -> () |env| {
    let cells: Vec<IVector> = int_vec(env, &voxels).chunks_exact(3).map(|c| IVector::new(c[0] as _, c[1] as _, c[2] as _)).collect();
    if cells.is_empty() {
        return;
    }
    let s = unsafe { scene(handle) };
    let shape = SharedShape::voxels(Vector::new(1.0, 1.0, 1.0), &cells);
    let collider = surface(BODY_FRICTION, friction, restitution, shape).translation(Vector::new(ox, oy, oz));
    let body = s.bodies[&id];
    s.world.insert_collider(collider, Some(body));
});

// boxes: minimum then maximum corner, six numbers each, from the centre of mass
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_addBoxes
    (handle: jlong, id: jint, boxes: JDoubleArray<'l>, friction: jdouble, restitution: jdouble) -> () |env| {
    let values = double_vec(env, &boxes);
    let s = unsafe { scene(handle) };
    let body = s.bodies[&id];
    for b in values.chunks_exact(6) {
        let shape = SharedShape::cuboid((b[3] - b[0]) * 0.5, (b[4] - b[1]) * 0.5, (b[5] - b[2]) * 0.5);
        let centre = Vector::new((b[0] + b[3]) * 0.5, (b[1] + b[4]) * 0.5, (b[2] + b[5]) * 0.5);
        s.world.insert_collider(surface(BODY_FRICTION, friction, restitution, shape).translation(centre), Some(body));
    }
});

// A full terrain block appears or disappears.
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_setTerrainVoxel
    (handle: jlong, x: jint, y: jint, z: jint, filled: jboolean, friction: jdouble, restitution: jdouble) -> () |_env| {
    let s = unsafe { scene(handle) };
    let key: Surface = ((friction as f32).to_bits(), (restitution as f32).to_bits());
    let cell = IVector::new(x as _, y as _, z as _);
    match s.terrain.get(&key) {
        Some(&handle) => {
            if let Some(voxels) = s.world.colliders[handle].shape_mut().as_voxels_mut() {
                voxels.set_voxel(cell, filled != 0);
            }
        }
        None if filled != 0 => {
            let shape = SharedShape::voxels(Vector::new(1.0, 1.0, 1.0), &[cell]);
            let handle = s.world.insert_collider(surface(TERRAIN_FRICTION, friction, restitution, shape), None);
            s.terrain.insert(key, handle);
        }
        None => {}
    }
});

// The cuboids of one terrain block that is not a full cube; no boxes removes them. World coordinates.
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_setTerrainBoxes
    (handle: jlong, x: jint, y: jint, z: jint, boxes: JDoubleArray<'l>, friction: jdouble, restitution: jdouble) -> () |env| {
    let values = double_vec(env, &boxes);
    let s = unsafe { scene(handle) };
    if let Some(old) = s.terrain_boxes.remove(&(x, y, z)) {
        s.world.remove_collider(old);
    }
    if values.is_empty() {
        return;
    }
    let parts: Vec<(Pose, SharedShape)> = values
        .chunks_exact(6)
        .map(|b| {
            let centre = Vector::new((b[0] + b[3]) * 0.5, (b[1] + b[4]) * 0.5, (b[2] + b[5]) * 0.5);
            let shape = SharedShape::cuboid((b[3] - b[0]) * 0.5, (b[4] - b[1]) * 0.5, (b[5] - b[2]) * 0.5);
            (Pose::from_translation(centre), shape)
        })
        .collect();
    let collider = surface(TERRAIN_FRICTION, friction, restitution, SharedShape::compound(parts));
    let handle = s.world.insert_collider(collider, None);
    s.terrain_boxes.insert((x, y, z), handle);
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_step
    (handle: jlong, dt: jdouble) -> () |_env| {
    let s = unsafe { scene(handle) };
    s.world.integration_parameters.dt = dt;
    s.world.step_with_events(&BlockSurfaces, &());
});

// out: position, quaternion, linear velocity, angular velocity, sleeping (14 numbers)
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_read
    (handle: jlong, id: jint, out: JDoubleArray<'l>) -> () |env| {
    let s = unsafe { scene(handle) };
    let body = &s.world.bodies[s.bodies[&id]];
    let (t, r, v, w) = (body.translation(), *body.rotation(), body.linvel(), body.angvel());
    let state = [t.x, t.y, t.z, r.x, r.y, r.z, r.w, v.x, v.y, v.z, w.x, w.y, w.z, if body.is_sleeping() { 1.0 } else { 0.0 }];
    env.set_double_array_region(&out, 0, &state).expect("short array");
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_teleport
    (handle: jlong, id: jint, pose: JDoubleArray<'l>) -> () |env| {
    let p = doubles::<7>(env, &pose);
    let s = unsafe { scene(handle) };
    let body = &mut s.world.bodies[s.bodies[&id]];
    body.set_position(
        Pose::from_parts(Vector::new(p[0], p[1], p[2]), Rotation::from_xyzw(p[3], p[4], p[5], p[6])),
        true,
    );
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_addVelocity
    (handle: jlong, id: jint, x: jdouble, y: jdouble, z: jdouble, ax: jdouble, ay: jdouble, az: jdouble) -> () |_env| {
    let s = unsafe { scene(handle) };
    let body = &mut s.world.bodies[s.bodies[&id]];
    let linear = body.linvel() + Vector::new(x, y, z);
    let angular = body.angvel() + Vector::new(ax, ay, az);
    body.set_linvel(linear, true);
    body.set_angvel(angular, true);
});

// An impulse at a point given from the centre of mass in world axes.
native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_impulse
    (handle: jlong, id: jint, px: jdouble, py: jdouble, pz: jdouble, x: jdouble, y: jdouble, z: jdouble) -> () |_env| {
    let s = unsafe { scene(handle) };
    let body = &mut s.world.bodies[s.bodies[&id]];
    let point = body.translation() + Vector::new(px, py, pz);
    body.apply_impulse_at_point(Vector::new(x, y, z), point, true);
});

native!(Java_com_electrifiedded_archaiclib_modern_sublevel_NativePhysics_wakeUp
    (handle: jlong, id: jint) -> () |_env| {
    let s = unsafe { scene(handle) };
    let body = s.bodies[&id];
    s.world.wake_up(body, true);
});
