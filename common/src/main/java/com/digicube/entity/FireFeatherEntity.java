package com.digicube.entity;

import com.digicube.digimon.DigimonAttack;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** A swept burning quill. A heat front shares its short-lived burst renderer and the caster attribution. */
public final class FireFeatherEntity extends Projectile {
    public enum Phase { FALLING, PLANTED, BURST, WAVE }
    private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(FireFeatherEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(FireFeatherEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> OPEN = SynchedEntityData.defineId(FireFeatherEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3fc> AXIS =
            SynchedEntityData.defineId(FireFeatherEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> LEAN = SynchedEntityData.defineId(FireFeatherEntity.class, EntityDataSerializers.FLOAT);
    public static final int LIFE = 110, WAVE_TICKS = 10, BURST_TICKS = 7;
    public static final double RADIUS = 7.5, BLAST = 2.55, SPEED = .84;
    private static final double GRAVITY = .032;
    private static final double[] FAN = {.044, .119, .217, .322};
    private static final double[] LIFT = {-.027, .069, -.098, .037};

    private DigimonAttack move;
    // One budget per cast and per victim. Successive feathers add less, even on a large target.
    private Map<Integer, Integer> hits;
    private Set<Integer> swept;

    public FireFeatherEntity(EntityType<? extends FireFeatherEntity> type, Level level) { super(type, level); }

    private FireFeatherEntity(ServerLevel level, DigimonEntity bird, DigimonAttack attack, Vec3 at, Map<Integer, Integer> hits) {
        this(DCEntityTypes.FIRE_FEATHER, level);
        setOwner(bird);
        setPos(at);
        this.move = attack;
        this.hits = hits;
        phase(Phase.FALLING);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(STATE, (byte) 0).define(START, 0L).define(LEAN, 0F).define(OPEN, -1).define(AXIS, new org.joml.Vector3f());
    }

    public Phase phase() { return Phase.values()[entityData.get(STATE)]; }
    public int openSectors() { return entityData.get(OPEN); }
    public float lean() { return entityData.get(LEAN); }
    public int age() { return (int) Math.max(0, level().getGameTime() - entityData.get(START)); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < DCEntityTypes.ATTACK_RENDER_DISTANCE_SQR; }

    private void phase(Phase phase) {
        entityData.set(STATE, (byte) phase.ordinal());
        entityData.set(START, level().getGameTime());
        if (phase != Phase.FALLING) setDeltaMovement(Vec3.ZERO);
    }

    public static Vec3 muzzle(Vec3 feet) { return feet.add(0, 2.07, 0); }

    /** Each pair peels from opposite wings. Elevation alternates across the fan, including on a vertical dive. */
    static void cast(ServerLevel level, DigimonEntity bird, DigimonAttack attack, Vec3 aim) {
        Vec3 origin = muzzle(bird.position());
        Vec3 ray = aim.subtract(origin);
        Vec3 side = Vec3.directionFromRotation(0, bird.yBodyRot + 90);
        if (ray.horizontalDistance() > .01) side = new Vec3(-ray.z, 0, ray.x).normalize();
        double reach = Math.clamp(ray.length(), 1, 10);
        double ticks = reach / SPEED;
        Vec3 forward = ray.normalize().scale(reach).add(0, GRAVITY * ticks * (ticks - 1) * .5, 0).normalize();
        if (forward.lengthSqr() < .01) forward = Vec3.directionFromRotation(0, bird.yBodyRot);
        Vec3 up = side.cross(forward).normalize();
        Map<Integer, Integer> hits = new HashMap<>();
        for (int wing : new int[]{-1, 1}) for (int i = 0; i < FAN.length; i++) {
            double jitter = (bird.getRandom().nextDouble() - .5) * .032;
            Vec3 out = side.scale(wing * (.12 + .19 * i)).add(up.scale(.055 * i));
            Vec3 start = origin.add(out);
            if (!clear(bird, origin, start)) start = origin;
            Vec3 dir = forward.add(side.scale(wing * FAN[i] + jitter)).add(up.scale(LIFT[i] * wing - jitter)).normalize();
            var feather = new FireFeatherEntity(level, bird, attack, start, hits);
            feather.setDeltaMovement(dir.scale(SPEED * (1 - .017 * i)));
            feather.entityData.set(LEAN, (float) Math.atan2(dir.x, dir.z));
            level.addFreshEntity(feather);
        }
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, .88F, .83F);
    }

    /** A low downstroke spreads over the floor. In free space both the rim and hits follow a spherical cap. */
    public record Front(Vec3 axis, Vec3 right, Vec3 up) {
        public static Front along(Vec3 axis) {
            var normal = axis.normalize();
            var right = new Vec3(0, 1, 0).cross(normal);
            if (right.lengthSqr() < .001) right = new Vec3(1, 0, 0);
            right = right.normalize();
            return new Front(normal, right, normal.cross(right));
        }

        public boolean ring() { return axis.lengthSqr() < .01; }

        public boolean contains(Vec3 offset) {
            return ring() || offset.lengthSqr() < .01 || axis.dot(offset) >= .57 * offset.length();
        }

        public Vec3 ray(int i) {
            if (ring()) return new Vec3(Math.sin(i * Math.PI / 16), 0, Math.cos(i * Math.PI / 16));
            if (i == 0) return axis;
            double a = i < 12 ? (i - 1) * 2 * Math.PI / 11 : (i - 12) * Math.PI / 10;
            double bend = i < 12 ? .44 : .92;
            return axis.scale(Math.cos(bend)).add(right.scale(Math.cos(a) * Math.sin(bend)))
                    .add(up.scale(Math.sin(a) * Math.sin(bend)));
        }
    }

    public Front front() {
        var a = entityData.get(AXIS);
        return Front.along(new Vec3(a.x(), a.y(), a.z()));
    }

    static void wave(ServerLevel level, DigimonEntity bird, DigimonAttack attack, Vec3 axis) {
        Vec3 at = bird.position().add(0, axis.lengthSqr() < .01 ? .42 : 1.1, 0);
        var front = new FireFeatherEntity(level, bird, attack, at, new HashMap<>());
        front.entityData.set(AXIS, axis.toVector3f());
        front.phase(Phase.WAVE);
        front.swept = new HashSet<>();
        level.addFreshEntity(front);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_SHOOT, SoundSource.NEUTRAL, 1F, .6F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, .65F, .55F);
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (phase() == Phase.FALLING) advance();
            return;
        }
        if (!(level() instanceof ServerLevel server) || !(getOwner() instanceof DigimonEntity bird)
                || !bird.isAlive() || move == null) { discard(); return; }
        switch (phase()) {
            case FALLING -> fly(server, bird);
            case PLANTED -> {
                if (age() >= LIFE || isInWater() || !supported()) {
                    server.sendParticles(ParticleTypes.SMALL_FLAME, getX(), getY() + .2, getZ(), 4, .08, .17, .08, .015);
                    discard();
                }
            }
            case BURST -> { if (age() >= BURST_TICKS) discard(); }
            case WAVE -> sweep(server, bird);
        }
    }

    private void advance() {
        setPos(position().add(getDeltaMovement()));
        setDeltaMovement(getDeltaMovement().add(0, -GRAVITY, 0));
    }

    private BlockHitResult block(Vec3 start, Vec3 end) {
        return level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
    }

    private boolean supported() {
        var hit = block(position(), position().add(0, -.15, 0));
        return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP
                && level().getFluidState(hit.getBlockPos()).isEmpty();
    }

    static boolean clear(DigimonEntity bird, Vec3 from, Vec3 to) {
        return bird.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bird))
                .getType() == HitResult.Type.MISS;
    }

    private static boolean enemy(DigimonEntity bird, LivingEntity other) {
        return other != bird && other.isAlive() && !other.isSpectator() && !bird.hasPassenger(other)
                && !bird.isAllyOf(other) && bird.canStrike(other);
    }

    private void fly(ServerLevel level, DigimonEntity bird) {
        if (age() > 54 || isInWater() || !level.getWorldBorder().isWithinBounds(getBoundingBox())) { discard(); return; }
        Vec3 a = position(), b = a.add(getDeltaMovement());
        var block = block(a, b);
        double nearest = a.distanceToSqr(block.getLocation()) + (block.getType() == HitResult.Type.MISS ? .00001 : 0);
        LivingEntity victim = null;
        Vec3 point = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(2), e -> enemy(bird, e))) {
            for (AABB part : HitParts.of(e)) {
                var volume = part.inflate(.16);
                Vec3 p = volume.contains(a) ? a : volume.clip(a, b).orElse(null);
                if (p != null && a.distanceToSqr(p) < nearest) {
                    victim = e;
                    point = p;
                    nearest = a.distanceToSqr(p);
                }
            }
        }
        if (victim != null) {
            setPos(point);
            int n = hits.merge(victim.getId(), 1, Integer::sum);
            bird.hitWithAttack(level, move, victim, point, n == 1 ? 1 : n <= 4 ? .42F : .16F, 0);
            burst(level, n == 1);
        } else if (block.getType() == HitResult.Type.MISS) advance();
        else if (!level.getFluidState(block.getBlockPos()).isEmpty()) discard();
        else if (block.getDirection() == Direction.UP) {
            setPos(block.getLocation().add(0, .045, 0));
            phase(Phase.PLANTED);
        } else {
            // A wall strips the forward motion. The quill drops down its near face.
            setPos(block.getLocation().subtract(getDeltaMovement().normalize().scale(.045)));
            setDeltaMovement(0, -.18, 0);
        }
    }

    private void burst(ServerLevel level, boolean sound) {
        phase(Phase.BURST);
        if (sound) level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, .5F, 1.32F);
        level.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 5, .18, .22, .18, .055);
    }

    /** The front crosses each annulus once. A fresh feather behind the wave cannot catch up to it. */
    private void sweep(ServerLevel level, DigimonEntity bird) {
        int t = age();
        if (t > WAVE_TICKS) { discard(); return; }
        double radius = RADIUS * t / WAVE_TICKS;
        // A single bit per sector keeps the rim from showing through cover. Damage uses exact victim rays below.
        Front front = front();
        int open = 0;
        for (int i = 0; i < 32; i++) {
            Vec3 rim = position().add(front.ray(i).scale(radius));
            if (clear(bird, position(), rim)) open |= 1 << i;
        }
        entityData.set(OPEN, open);
        AABB area = getBoundingBox().inflate(radius, front.ring() ? 2.5 : radius, radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, e -> enemy(bird, e))) {
            double distance = Math.sqrt(e.getBoundingBox().distanceToSqr(position()));
            if (swept.contains(e.getId()) || distance > radius || distance < radius - RADIUS / WAVE_TICKS - .45
                    || !front.contains(AttackGeometry.chest(e.getBoundingBox()).subtract(position()))
                    || !clear(bird, position(), AttackGeometry.chest(e.getBoundingBox()))) continue;
            swept.add(e.getId());
            bird.hitWithAttack(level, move, e, position(), 1, 0);
        }
        for (var quill : level.getEntitiesOfClass(FireFeatherEntity.class, area, f -> f.phase() == Phase.PLANTED && f.getOwner() == bird)) {
            double d = quill.distanceTo(this);
            if (d > radius || d < radius - RADIUS / WAVE_TICKS || quill.age() >= LIFE || !quill.supported()
                    || !front.contains(quill.position().subtract(position()))
                    || !clear(bird, position(), quill.position().add(0, .22, 0))) continue;
            boolean sound = false;
            Vec3 center = quill.position().add(0, .35, 0);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, quill.getBoundingBox().inflate(BLAST), e -> enemy(bird, e))) {
                if (e.getBoundingBox().distanceToSqr(center) > BLAST * BLAST
                        || !clear(bird, center, AttackGeometry.chest(e.getBoundingBox()))) continue;
                int n = hits.merge(e.getId(), 1, Integer::sum);
                sound |= n == 1;
                bird.hitWithAttack(level, quill.move, e, center, n == 1 ? 1.55F : n <= 4 ? .48F : .12F, 0);
            }
            quill.burst(level, sound || (quill.getId() & 3) == 0);
        }
    }
}
