package com.digicube.entity;

import com.google.gson.Gson;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Collision samples from the flight rig. Model pixels use down and back, world offsets use up and forward. */
public final class WindRig {
    private record Chain(float stiffness, float tip_stiffness, float damping, float drag, float sag,
                         float bend, float root_bend, float hangs) implements TrailingChain.Muscle {
        public float tipStiffness() { return tip_stiffness; }
        public float rootBend() { return root_bend; }
    }
    private record Table(float[] pivot, float[][] rest, float[] plume, float[][] fingers, float[][] edges, float[] mouth, float[] tuft, List<String> markers,
                         Chain chain, Map<String, float[][]> poses) {}

    private static final Map<Identifier, Table> RIGS = new java.util.concurrent.ConcurrentHashMap<>();
    private static Table read(Identifier id) {
        try (var in = WindRig.class.getResourceAsStream("/data/" + id.getNamespace() + "/wind/" + id.getPath() + ".json")) {
            if (in == null) throw new IllegalArgumentException("Missing wind rig for " + id);
            var table = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Table.class);
            if (table.rest.length != 12 || table.poses.values().stream().anyMatch(rows -> rows.length < 2
                    || java.util.Arrays.stream(rows).anyMatch(row -> row.length != 48)))
                throw new IllegalArgumentException("Invalid wind rig for " + id);
            return table;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot load wind rig " + id, ex);
        }
    }

    private final Table table;
    private final float px;
    private final float[] lengths = new float[11];
    private final Vector3f[] points = new Vector3f[12], velocity = new Vector3f[12];
    private Vector3f[] before;
    private Vec3 last;
    private Matrix4f frame;
    private float[] sample;

    public WindRig(Identifier species, float scale) {
        table = RIGS.computeIfAbsent(species, WindRig::read);
        px = scale / 16;
        for (int i = 0; i < 11; i++) lengths[i] = new Vector3f(table.rest[i]).distance(new Vector3f(table.rest[i+1])) * px;
    }

    private void mix(String clip, float t, float weight) {
        if (weight <= 0) return;
        float[][] keys = table.poses.get(clip);
        t = Math.clamp(t, 0, keys.length - 1);
        int i = Math.min(keys.length - 2, (int) t);
        for (int j = 0; j < sample.length; j++) sample[j] += weight * (keys[i][j] + (keys[i+1][j] - keys[i][j]) * (t-i));
    }

    private Vector3f readPoint(int i) { return new Vector3f(sample[3*i], sample[3*i+1], sample[3*i+2]); }

    /** One authoritative step. Positions are relative to the shoulders to preserve precision near the world border. */
    public void step(Vec3 feet, FlightLook look, float yaw, float pitch, float bank, WindPose pose) {
        sample = new float[48];
        float shot = pose.shotBody(), storm = pose.callBody(), left = 1 - shot - storm;
        mix(pose.shot(), pose.needle(), shot);
        mix(pose.storm(), pose.stormTick(), storm);
        float clock = look.wing(1) % 16, dive = look.dive(1)*left;
        left -= dive;
        float brake = look.brake(1)*left;
        left -= brake;
        float dash = look.dash(1)*left;
        left -= dash;
        float cruise = look.cruise(1)*left;
        left -= cruise;
        float near = look.low(1);
        mix("fly_dive", clock, dive);
        mix("fly_brake", clock, brake*(1-near));
        mix("fly_dash", clock, dash);
        mix("fly", clock, cruise);
        mix("fly_low", clock, near*(left+brake));
        mix("fly_hover", clock, (1-near)*left);
        Vector3f pivot = new Vector3f(table.pivot), g = readPoint(15);
        var model = new Matrix4f().rotateY((float)-Math.toRadians(yaw)).scale(px, -px, -px)
                .translate(0, -1.501F*16, 0).translate(pivot)
                .rotateZ((float)Math.toRadians(bank)).rotateX((float)Math.toRadians(pitch)).translate(new Vector3f(pivot).negate());
        frame = new Matrix4f(model).translate(readPoint(0)).rotateZYX(g.z, g.y, g.x);
        Vector3f[] target = new Vector3f[12];
        Vec3 shift = last == null ? Vec3.ZERO : feet.subtract(last);
        boolean reset = before == null || shift.lengthSqr() > 64;
        for (int i = 0; i < points.length; i++) {
            target[i] = model.transformPosition(readPoint(i));
            if (reset) {
                points[i] = new Vector3f(target[i]);
                velocity[i] = new Vector3f();
            } else {
                points[i].sub((float)shift.x, (float)shift.y, (float)shift.z);
                before[i].sub((float)shift.x, (float)shift.y, (float)shift.z);
            }
        }
        // Reach down on a low offensive pass. The visible back flexes toward the ground and is
        // exposed to return blows. At altitude the pilot must still descend to reach anything.
        if (pose.draw()>=0) {
            float reach = Math.clamp((4.8F-look.ground(1))/2,0,1)*Math.clamp(pose.draw()/6,0,1);
            for (int i=1; i<12; i++) {
                float t = i/11F;
                float y = pointsHeight(target[0].y,t);
                target[i].y += reach*(y-target[i].y)*Math.min(1,t*2.5F);
            }
        }
        // A fast shoulder beat must not launch the tip like a spring. The muscle carries the
        // directional change down the spine. Translation still reaches the saddle immediately.
        if (!reset) {
            for (int i=11; i>0; i--) {
                var link = new Vector3f(target[i]).sub(target[i-1]);
                var prior = new Vector3f(before[i]).sub(before[i-1]);
                target[i].set(prior.lerp(link,pose.release()>=0 ? .54F : .31F));
            }
            for (int i=1; i<12; i++) target[i].add(target[i-1]);
        }
        float ground = look.ground(1), hang = table.chain.hangs();
        TrailingChain.simulate(table.chain, points, velocity, reset ? target : before, target, (float)Math.clamp(shift.length(),1,5), lengths,
                hang * TrailingChain.HARD - ground, hang + TrailingChain.HELD - ground);
        // Keep the spring inside a cone about the authored line even after batched movement updates.
        // Use the same rest lengths and joint limits as the passive solver.
        var axis = new Vector3f(target[1]).sub(target[0]).normalize();
        var raw = new Vector3f(points[0]);
        for (int i=1; i<12; i++) {
            var wanted = new Vector3f(target[i]).sub(target[i-1]).normalize();
            var link = new Vector3f(points[i]).sub(raw).normalize().lerp(wanted,.18F).normalize();
            raw.set(points[i]);
            TrailingChain.limit(wanted,link,(float)Math.toRadians(22+i*1.35));
            TrailingChain.limit(axis,link,(float)Math.toRadians(i==1 ? table.chain.rootBend() : table.chain.bend()));
            float floor = hang*TrailingChain.HARD-ground;
            if (points[i-1].y+link.y*lengths[i-1]<floor) {
                float y = Math.clamp((floor-points[i-1].y)/lengths[i-1],-1,1);
                link.y = 0;
                if (link.lengthSquared()<1e-8F) link.set(0,0,1);
                link.normalize((float)Math.sqrt(1-y*y)).y = y;
            }
            points[i].set(link).mul(lengths[i-1]).add(points[i-1]);
            velocity[i].add(new Vector3f(points[i]).sub(raw).mul(.22F));
            axis = link;
        }
        before = target;
        last = feet;
    }

    private static float pointsHeight(float root, float t) {
        return root+(-.55F-root)*t*(2-t);
    }

    void reset() { before = null; last = null; }

    public Vec3 port(int i) { return world(frame.transformPosition(readPoint(12 + i))); }
    public static int markerIndex(Identifier species, String part) {
        return RIGS.computeIfAbsent(species,WindRig::read).markers.indexOf(part);
    }

    /** Visible outer edges of the wing sheets, in the same local frames as the attack markers. */
    public static Vector3f edge(Identifier species, int side) {
        var rig = RIGS.computeIfAbsent(species, WindRig::read);
        return new Vector3f(rig.edges==null ? rig.fingers[side] : rig.edges[side]);
    }

    public static Vector3f marker(Identifier species, int i) {
        var rig = RIGS.computeIfAbsent(species, WindRig::read);
        return new Vector3f(i < 2 ? rig.fingers[i] : i==2 ? rig.mouth : rig.tuft);
    }
    private Vec3 world(Vector3f v) { return last.add(v.x, v.y, v.z); }

    /** The plume is carried by the last bending link. Apply its shortest rotation in the girdle frame just as drawn. */
    public List<Vec3> spine() {
        var line = new ArrayList<Vec3>(13);
        for (Vector3f v : points) line.add(world(v));
        Vector3f rest = new Vector3f(table.rest[11]).sub(new Vector3f(table.rest[10]));
        var direction = new Matrix4f(frame).invert().transformDirection(new Vector3f(points[11]).sub(points[10]));
        Vector3f plume = new Vector3f(table.plume).rotate(new Quaternionf().rotationTo(rest, direction));
        line.add(world(frame.transformDirection(plume).add(points[10])));
        return List.copyOf(line);
    }
}
