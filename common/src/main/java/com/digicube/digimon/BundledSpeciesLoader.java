package com.digicube.digimon;

import com.digicube.Constants;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Loads the bundled species catalog identically on client and server at startup.
 * Species content is JSON; attack mechanics are shared references from the bootstrap.
 * This classpath loader does not yet support datapack reloads or server catalog sync.
 */
public final class BundledSpeciesLoader {
    private BundledSpeciesLoader() {}

    /**
     * Parse and validate the whole catalog before publishing any species.
     * @param attacks known shared moves
     * @return species in catalog order
     */
    public static List<DigimonSpecies> load(Map<Identifier, DigimonAttack> attacks) {
        var species = new LinkedHashMap<Identifier, DigimonSpecies>();
        for (var entry : GsonHelper.getAsJsonArray(read("/data/digicube/species.json"), "species")) {
            Identifier id = identifier(GsonHelper.convertToString(entry, "species id"));
            String path = "/data/" + id.getNamespace() + "/species/" + id.getPath() + ".json";
            if (species.putIfAbsent(id, parse(id, read(path), attacks)) != null) {
                throw new IllegalArgumentException("Duplicate species in catalog: " + id);
            }
        }
        for (var definition : species.values()) {
            for (var evolution : definition.evolutions()) {
                if (!species.containsKey(evolution.target())) {
                    throw new IllegalArgumentException(definition.id() + ": unknown evolution target " + evolution.target());
                }
            }
        }
        return List.copyOf(species.values());
    }

    /** @return preferred player-facing command names, keyed by stable species id */
    public static Map<Identifier, Identifier> loadCommandNames() {
        var catalog = read("/data/digicube/species.json");
        Map<Identifier, Identifier> names = new LinkedHashMap<>();
        if (catalog.has("command_names")) {
            for (var entry : catalog.getAsJsonObject("command_names").entrySet()) {
                names.put(identifier(entry.getKey()), identifier(GsonHelper.convertToString(entry.getValue(), "command name")));
            }
        }
        return Map.copyOf(names);
    }

    /**
     * Parse one bundled sheet on its own, as the developer panel does to undo tuning.
     * Evolution targets are not cross-checked here; the full catalog did that at startup.
     */
    public static DigimonSpecies loadOne(Identifier id, Map<Identifier, DigimonAttack> attacks) {
        return parse(id, read("/data/" + id.getNamespace() + "/species/" + id.getPath() + ".json"), attacks);
    }

    /**
     * Decode a species sheet. Unqualified references use the mod namespace.
     * @param id species identifier from its resource path
     * @param json species data
     * @param attacks known shared moves
     * @return validated immutable definition
     */
    public static DigimonSpecies parse(Identifier id, JsonObject json, Map<Identifier, DigimonAttack> attacks) {
        int health = GsonHelper.getAsInt(json, "base_health");
        int attack = GsonHelper.getAsInt(json, "base_attack");
        int defence = GsonHelper.getAsInt(json, "base_defence");
        float speed = GsonHelper.getAsFloat(json, "base_speed");
        if (health <= 0 || attack < 0 || defence < 0 || !Float.isFinite(speed) || speed <= 0) {
            throw new IllegalArgumentException(id + ": invalid base stats");
        }
        var moves = new ArrayList<DigimonAttack>();
        for (var entry : GsonHelper.getAsJsonArray(json, "attacks")) {
            Identifier moveId = identifier(GsonHelper.convertToString(entry, "attack id"));
            DigimonAttack move = attacks.get(moveId);
            if (move == null) throw new IllegalArgumentException(id + ": unknown attack " + moveId);
            if (moves.stream().anyMatch(previous -> previous.id().equals(moveId)))
                throw new IllegalArgumentException(id + ": duplicate attack " + moveId);
            // Shared mechanics may have a different authored muzzle on each species.
            if (json.has("attack_motion") && json.getAsJsonObject("attack_motion").has(moveId.getPath())) {
                var motion = AttackMotion.load(identifier(json.getAsJsonObject("attack_motion").get(moveId.getPath()).getAsString()));
                if (motion.frames().size() != move.durationTicks() * motion.samplesPerTick() + 1)
                    throw new IllegalArgumentException(id + ": mismatched species attack clock " + moveId);
                move = new DigimonAttack(move.id(), move.kind(), move.power(), move.cooldownTicks(), move.durationTicks(),
                        move.hitTick(), move.range(), move.alternateSides(), motion, move.fuel(), move.knockback());
            }
            moves.add(move);
        }
        // The moves and the forms their compounds cast share the start events' attack indices.
        if (CompoundAttacks.castableCount(moves) > com.digicube.entity.DigimonAnimationEvents.MAX_ATTACKS)
            throw new IllegalArgumentException(id + ": its moves and their compounds' forms exceed "
                    + com.digicube.entity.DigimonAnimationEvents.MAX_ATTACKS + " attacks");
        var evolutions = new ArrayList<Evolution>();
        for (var entry : GsonHelper.getAsJsonArray(json, "evolutions")) {
            JsonObject e = GsonHelper.convertToJsonObject(entry, "evolution");
            int level = GsonHelper.getAsInt(e, "min_level");
            int bond = GsonHelper.getAsInt(e, "min_bond", 0);
            int weight = GsonHelper.getAsInt(e, "max_weight", -1);
            int training = GsonHelper.getAsInt(e, "min_training", 0);
            if (level < 1 || bond < 0 || bond > 100 || weight < -1 || training < 0) {
                throw new IllegalArgumentException(id + ": invalid evolution conditions");
            }
            RaisingCondition raising = null;
            if (e.has("raising")) {
                JsonObject r = GsonHelper.getAsJsonObject(e, "raising");
                raising = new RaisingCondition(DigimonAttribute.byId(GsonHelper.getAsString(r, "foe")), RaisingPlace.byId(GsonHelper.getAsString(r, "place")));
            }
            evolutions.add(new Evolution(identifier(GsonHelper.getAsString(e, "target")), level, bond, weight, training,
                    e.has("required_item") ? identifier(GsonHelper.getAsString(e, "required_item")) : null, raising));
        }
        return new DigimonSpecies(id, DigimonStage.byId(GsonHelper.getAsString(json, "stage")),
                DigimonAttribute.byId(GsonHelper.getAsString(json, "attribute")), health, attack, defence, speed,
                evolutions, moves, json.has("body") ? body(GsonHelper.getAsJsonObject(json, "body")) : DigimonBody.DEFAULT,
                json.has("locomotion") ? locomotion(GsonHelper.getAsJsonObject(json, "locomotion")) : DigimonLocomotion.DEFAULT,
                (json.has("tactics") ? tactics(GsonHelper.getAsJsonObject(json, "tactics")) : DigimonTactics.DEFAULT).overridden(id.getPath()));
    }

    private static DigimonTactics tactics(JsonObject json) {
        var knobs = new java.util.HashMap<String, Object>();
        for (var entry : json.entrySet()) {
            if (entry.getKey().equals("hold_range")) {
                var range = entry.getValue().getAsJsonArray();
                knobs.put("hold_min", range.get(0).getAsDouble());
                knobs.put("hold_max", range.get(1).getAsDouble());
            } else if (!DigimonTactics.DEFAULT.describe().containsKey(entry.getKey())) {
                throw new IllegalArgumentException("unknown tactics key " + entry.getKey());
            } else {
                var value = entry.getValue().getAsJsonPrimitive();
                knobs.put(entry.getKey(), value.isBoolean() ? (Object) value.getAsBoolean() : value.getAsDouble());
            }
        }
        return DigimonTactics.of(knobs);
    }

    private static DigimonLocomotion locomotion(JsonObject json) {
        return new DigimonLocomotion(GsonHelper.getAsFloat(json, "follow_start_distance"),
                GsonHelper.getAsFloat(json, "follow_stop_distance"),
                GsonHelper.getAsDouble(json, "walk_speed"), GsonHelper.getAsDouble(json, "run_speed"),
                GsonHelper.getAsDouble(json, "swim_speed", 0),
                json.has("flight") ? flight(GsonHelper.getAsJsonObject(json, "flight")) : null,
                json.has("ground_gait") ? new DigimonGait(
                        GsonHelper.getAsFloat(json.getAsJsonObject("ground_gait"), "cycle_ticks"),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "stride"),
                        GsonHelper.getAsFloat(json.getAsJsonObject("ground_gait"), "max_playback_rate", Float.MAX_VALUE),
                        GsonHelper.getAsFloat(json.getAsJsonObject("ground_gait"), "run_cycle_ticks", GsonHelper.getAsFloat(json.getAsJsonObject("ground_gait"), "cycle_ticks")),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "run_stride", GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "stride")),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "side_stride", GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "stride")),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "back_stride", GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "stride")),
                        GsonHelper.getAsBoolean(json.getAsJsonObject("ground_gait"), "footfalls", false),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "run_from", 0),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "run_until", 0),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "pivot_reach", 0),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "pivot_stride",
                                GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "side_stride", GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "stride"))),
                        GsonHelper.getAsFloat(json.getAsJsonObject("ground_gait"), "pivot_cadence", DigimonGait.PIVOT_CADENCE),
                        GsonHelper.getAsBoolean(json.getAsJsonObject("ground_gait"), "pivot_walk", false),
                        GsonHelper.getAsBoolean(json.getAsJsonObject("ground_gait"), "run_lattice", false),
                        GsonHelper.getAsDouble(json.getAsJsonObject("ground_gait"), "cadence_rise", 0)) : null,
                json.has("hover") ? GsonHelper.getAsDouble(json.getAsJsonObject("hover"), "fall_speed") : 0,
                json.has("jet") ? jet(json.getAsJsonObject("jet")) : null,
                json.has("travel_facing") ? travelFacing(json.getAsJsonObject("travel_facing")) : null,
                GsonHelper.getAsDouble(json, "ice_grip", 0), GsonHelper.getAsDouble(json, "stroll_pace", 0),
                GsonHelper.getAsBoolean(json, "party_glide", false),
                GsonHelper.getAsBoolean(json, "soft_wingbeats", false));
    }

    private static TravelFacing travelFacing(JsonObject json) {
        return new TravelFacing(GsonHelper.getAsDouble(json, "side_on_from"), GsonHelper.getAsDouble(json, "face_target_within", 0),
                GsonHelper.getAsFloat(json, "turn_rate", 15));
    }

    private static JetSwim jet(JsonObject json) {
        float pulse = GsonHelper.getAsFloat(json, "pulse_ticks");
        return new JetSwim(pulse, GsonHelper.getAsFloat(json, "surge_pulse_ticks", pulse), GsonHelper.getAsFloat(json, "squeeze"),
                GsonHelper.getAsFloat(json, "glide", 0), GsonHelper.getAsFloat(json, "hover_rate", .35F), GsonHelper.getAsFloat(json, "clip_ticks", pulse));
    }

    private static DigimonFlight flight(JsonObject json) {
        return new DigimonFlight(GsonHelper.getAsDouble(json, "speed"),
                GsonHelper.getAsInt(json, "capacity_ticks"), GsonHelper.getAsInt(json, "recharge_ticks"),
                GsonHelper.getAsInt(json, "rest_ticks"), GsonHelper.getAsDouble(json, "restart_fraction"),
                GsonHelper.getAsInt(json, "landing_reserve_ticks"), GsonHelper.getAsInt(json, "minimum_flight_ticks"),
                GsonHelper.getAsDouble(json, "start_distance"), GsonHelper.getAsDouble(json, "stop_distance"),
                GsonHelper.getAsDouble(json, "cruise_height"), GsonHelper.getAsFloat(json, "clearance_width"),
                GsonHelper.getAsFloat(json, "clearance_height"),
                json.has("costs") ? flightCosts(GsonHelper.getAsJsonObject(json, "costs")) : DigimonFlight.Costs.STEADY,
                flightTiming(json), json.has("sortie") ? flightSortie(GsonHelper.getAsJsonObject(json, "sortie")) : null,
                GsonHelper.getAsBoolean(json, "endless", false),
                json.has("aloft") ? flightAloft(GsonHelper.getAsJsonObject(json, "aloft")) : null);
    }

    /** A body that never lands (DigimonFlight.Aloft): its hover beside its tamer and its travelling height. */
    private static DigimonFlight.Aloft flightAloft(JsonObject json) {
        return new DigimonFlight.Aloft(GsonHelper.getAsDouble(json, "low"), GsonHelper.getAsDouble(json, "travel"));
    }

    /** An unridden flyer's takeoff and landing clocks (DigimonFlight.Timing), each defaulting to the shared ones. */
    private static DigimonFlight.Timing flightTiming(JsonObject json) {
        var d = DigimonFlight.Timing.DEFAULT;
        return new DigimonFlight.Timing(GsonHelper.getAsInt(json, "lift_tick", d.liftTick()), GsonHelper.getAsInt(json, "takeoff_ticks", d.takeoffTicks()),
                GsonHelper.getAsInt(json, "landing_ticks", d.landingTicks()), GsonHelper.getAsInt(json, "loop_ticks", d.loopTicks()),
                GsonHelper.getAsBoolean(json, "quick_landing", false));
    }

    /** How an unridden flyer fights on the wing (DigimonFlight.Sortie). */
    private static DigimonFlight.Sortie flightSortie(JsonObject json) {
        var range = GsonHelper.getAsJsonArray(json, "range");
        return new DigimonFlight.Sortie(GsonHelper.getAsDouble(json, "height"), range.get(0).getAsDouble(), range.get(1).getAsDouble(),
                GsonHelper.getAsFloat(json, "reserve"), GsonHelper.getAsInt(json, "linger", 20),
                GsonHelper.getAsBoolean(json, "hold", false), GsonHelper.getAsDouble(json, "strike", 0));
    }

    /** What flying hard and fighting on the wing take from the flight reserve (DigimonFlight.Costs). */
    private static DigimonFlight.Costs flightCosts(JsonObject json) {
        var steady = DigimonFlight.Costs.STEADY;
        return new DigimonFlight.Costs(GsonHelper.getAsFloat(json, "boost", steady.boost()), GsonHelper.getAsFloat(json, "climb", steady.climb()),
                GsonHelper.getAsFloat(json, "glide", steady.glide()), GsonHelper.getAsFloat(json, "roll", steady.roll()),
                GsonHelper.getAsFloat(json, "takeoff", steady.takeoff()), GsonHelper.getAsFloat(json, "attack", steady.attack()),
                GsonHelper.getAsFloat(json, "combat_recharge", steady.combatRecharge()), GsonHelper.getAsInt(json, "combat_ticks", steady.combatTicks()));
    }

    private static DigimonBody body(JsonObject json) {
        float width = GsonHelper.getAsFloat(json, "width");
        float height = GsonHelper.getAsFloat(json, "height");
        float eye = GsonHelper.getAsFloat(json, "eye_height");
        if (!Float.isFinite(width) || width <= 0 || !Float.isFinite(height) || height <= 0
                || !Float.isFinite(eye) || eye < 0 || eye > height) {
            throw new IllegalArgumentException("Invalid species dimensions");
        }
        Optional<DigimonBody.Mount> mount = Optional.empty();
        if (json.has("mount")) {
            JsonObject m = GsonHelper.getAsJsonObject(json, "mount");
            JsonArray seat = GsonHelper.getAsJsonArray(m, "seat");
            if (seat.size() != 3) throw new IllegalArgumentException("A mount seat needs three coordinates");
            mount = Optional.of(new DigimonBody.Mount(new Vec3(seat.get(0).getAsDouble(),
                    seat.get(1).getAsDouble(), seat.get(2).getAsDouble()),
                    GsonHelper.getAsFloat(m, "speed", 0), GsonHelper.getAsFloat(m, "step_height"),
                    GsonHelper.getAsBoolean(m, "standing", false),
                    m.has("water_seat_offset") ? vector(GsonHelper.getAsJsonArray(m, "water_seat_offset")) : Vec3.ZERO,
                    m.has("flight") ? aerialMount(GsonHelper.getAsJsonObject(m, "flight")) : null,
                    riderAttacks(m), GsonHelper.getAsFloat(m, "turn_rate", 0), GsonHelper.getAsFloat(m, "sprint", 1),
                    // a swimmer under a rider: how fast it turns to the view in water, and its surge on the sprint key
                    GsonHelper.getAsFloat(m, "water_turn_rate", 0), GsonHelper.getAsFloat(m, "water_sprint", 1),
                    GsonHelper.getAsFloat(m, "jump", 0), GsonHelper.getAsBoolean(m, "turn_to_travel", false),
                    GsonHelper.getAsFloat(m, "camera_distance", 0),
                    GsonHelper.getAsFloat(m, "sprint_build", DigimonBody.Mount.SPRINT_BUILD),
                    new DigimonBody.Sea(GsonHelper.getAsFloat(m, "float_line", DigimonBody.Sea.DEFAULT.floatLine()),
                            GsonHelper.getAsFloat(m, "surface_dive", 0), GsonHelper.getAsFloat(m, "water_roll", 0)),
                    GsonHelper.getAsFloat(m, "leap_carry", 0)));
        }
        var hitParts = new java.util.ArrayList<DigimonBody.HitPart>();
        if (json.has("hit_parts")) {
            // Each entry is [x, y, z, width, height]: a box bottom-centre in blocks at yaw zero, +Z forward.
            for (var element : GsonHelper.getAsJsonArray(json, "hit_parts")) {
                JsonArray part = element.getAsJsonArray();
                if (part.size() != 5) throw new IllegalArgumentException("A hit part needs x, y, z, width and height");
                hitParts.add(new DigimonBody.HitPart(new Vec3(part.get(0).getAsDouble(), part.get(1).getAsDouble(),
                        part.get(2).getAsDouble()), part.get(3).getAsFloat(), part.get(4).getAsFloat()));
            }
        }
        DigimonBody.Serpent serpent = null;
        if (json.has("serpent")) {
            JsonObject s = GsonHelper.getAsJsonObject(json, "serpent");
            DigimonBody.Coil coil = null;
            if (s.has("coil")) {
                JsonObject c = GsonHelper.getAsJsonObject(s, "coil");
                coil = new DigimonBody.Coil(GsonHelper.getAsFloat(c, "girth"), GsonHelper.getAsFloat(c, "neck"),
                        GsonHelper.getAsFloat(c, "tail"), GsonHelper.getAsFloat(c, "loops"));
            }
            serpent = new DigimonBody.Serpent(GsonHelper.getAsFloat(s, "swim_height"), GsonHelper.getAsFloat(s, "turn_radius"),
                    GsonHelper.getAsFloat(s, "swim_turn_radius"), GsonHelper.getAsFloat(s, "standing_turn"),
                    GsonHelper.getAsFloat(s, "swim_head_drop", 0), GsonHelper.getAsFloat(s, "neck_turn", 180),
                    GsonHelper.getAsFloat(s, "climb_share", 0), coil);
            if (hitParts.isEmpty()) throw new IllegalArgumentException("A serpent's body needs hit parts along it");
        }
        return new DigimonBody(GsonHelper.getAsFloat(json, "model_scale"),
                EntityDimensions.scalable(width, height).withEyeHeight(eye), mount, hitParts,
                GsonHelper.getAsFloat(json, "head_turn", DigimonBody.HEAD_TURN), serpent, GsonHelper.getAsBoolean(json, "fireproof", false),
                GsonHelper.getAsFloat(json, "step_height", 0), json.has("leap") ? leap(GsonHelper.getAsJsonObject(json, "leap")) : null,
                json.has("crouch") ? crouch(GsonHelper.getAsJsonObject(json, "crouch"), height, eye) : null);
    }

    /** {@code body.leap}: the body's own leap, for a body with no mount that leaps. */
    static DigimonBody.Leap leap(JsonObject json) {
        return new DigimonBody.Leap(GsonHelper.getAsFloat(json, "jump"), GsonHelper.getAsFloat(json, "carry", 0));
    }

    /** {@code body.crouch}: the crouched box (its eye lowered with it by default), the crouched walk and the roll at a run. */
    static DigimonBody.Crouch crouch(JsonObject json, float standingHeight, float standingEye) {
        float height = GsonHelper.getAsFloat(json, "height");
        float eye = GsonHelper.getAsFloat(json, "eye_height", standingEye * height / standingHeight);
        return new DigimonBody.Crouch(height, eye, GsonHelper.getAsFloat(json, "pace", .45F),
                json.has("roll") ? roll(GsonHelper.getAsJsonObject(json, "roll"), height, eye) : null);
    }

    /** {@code body.crouch.roll}: the combat roll a crouch at a run becomes, its tucked box and window, and its momentum. */
    static DigimonBody.Roll roll(JsonObject json, float crouchHeight, float crouchEye) {
        int ticks = GsonHelper.getAsInt(json, "ticks", 16);
        float height = GsonHelper.getAsFloat(json, "height");
        return new DigimonBody.Roll(ticks, height, GsonHelper.getAsFloat(json, "eye_height", crouchEye * height / crouchHeight),
                GsonHelper.getAsInt(json, "low_from", Math.round(ticks * .2F)), GsonHelper.getAsInt(json, "low_until", Math.round(ticks * .75F)),
                GsonHelper.getAsFloat(json, "push", .05F), GsonHelper.getAsFloat(json, "keep", .97F), GsonHelper.getAsFloat(json, "from", 0),
                GsonHelper.getAsFloat(json, "speed", 0));
    }

    private static AerialMount aerialMount(JsonObject j) {
        return new AerialMount(GsonHelper.getAsDouble(j,"cruise_speed"),
                GsonHelper.getAsDouble(j,"acceleration"), GsonHelper.getAsDouble(j,"braking"),
                GsonHelper.getAsDouble(j,"climb_speed"), GsonHelper.getAsDouble(j,"descend_speed"),
                GsonHelper.getAsFloat(j,"turn_degrees"), GsonHelper.getAsInt(j,"takeoff_ticks"),
                GsonHelper.getAsInt(j,"lift_tick"), GsonHelper.getAsInt(j,"landing_ticks"),
                GsonHelper.getAsInt(j,"wing_loop_ticks"),
                j.has("dive") ? aerialDive(GsonHelper.getAsJsonObject(j,"dive")) : null,
                j.has("agility") ? agility(GsonHelper.getAsJsonObject(j,"agility")) : null,
                GsonHelper.getAsBoolean(j,"feathered",false));
    }

    /** Agile flight: the view-led dive, the boost, the banked slide, the barrel roll (AerialMount.Agility). */
    private static AerialMount.Agility agility(JsonObject j) {
        return new AerialMount.Agility(GsonHelper.getAsFloat(j, "boost"), GsonHelper.getAsFloat(j, "strafe"),
                GsonHelper.getAsDouble(j, "gravity"), GsonHelper.getAsDouble(j, "drag"), GsonHelper.getAsDouble(j, "max_speed"),
                GsonHelper.getAsFloat(j, "fast_turn"), GsonHelper.getAsFloat(j, "bank"), GsonHelper.getAsFloat(j, "roll_speed"),
                GsonHelper.getAsInt(j, "roll_ticks"), GsonHelper.getAsDouble(j, "hard_landing"),
                j.has("soar") ? soar(GsonHelper.getAsJsonObject(j, "soar")) : null);
    }

    /** Soaring flight: the coast, the rolled-in turn, the flare, the zoom (AerialMount.Soar). */
    private static AerialMount.Soar soar(JsonObject j) {
        var d = AerialMount.Soar.DEFAULT;
        return new AerialMount.Soar(GsonHelper.getAsDouble(j, "coast", d.coast()), GsonHelper.getAsDouble(j, "sink", d.sink()),
                GsonHelper.getAsInt(j, "turn_in", d.turnIn()), GsonHelper.getAsDouble(j, "flare", d.flare()),
                GsonHelper.getAsFloat(j, "zoom", d.zoom()), GsonHelper.getAsDouble(j, "hover", d.hover()));
    }

    private static AerialMount.Dive aerialDive(JsonObject j) {
        return new AerialMount.Dive(GsonHelper.getAsDouble(j, "max_speed"),
                GsonHelper.getAsDouble(j, "acceleration"), GsonHelper.getAsDouble(j, "drag"),
                GsonHelper.getAsDouble(j, "climb_drag"), GsonHelper.getAsDouble(j, "turn_drag"));
    }

    private static Identifier identifier(String value) {
        return value.contains(":") ? Identifier.parse(value) : Constants.id(value);
    }

    private static Vec3 vector(JsonArray coordinates) {
        if (coordinates.size() != 3) throw new IllegalArgumentException("A mount offset needs three coordinates");
        return new Vec3(coordinates.get(0).getAsDouble(), coordinates.get(1).getAsDouble(), coordinates.get(2).getAsDouble());
    }

    private static JsonObject read(String path) {
        try (var input = BundledSpeciesLoader.class.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("Missing bundled species resource " + path);
            return GsonHelper.parse(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read bundled species resource " + path, e);
        }
    }

    /** {@code body.mount.rider_attacks}: what the rider casts, in slot order, and how each is aimed without a target. */
    private static java.util.List<RiderAttack> riderAttacks(com.google.gson.JsonObject mount) {
        var list = new java.util.ArrayList<RiderAttack>();
        if (!mount.has("rider_attacks")) return list;
        for (var element : GsonHelper.getAsJsonArray(mount, "rider_attacks")) {
            var entry = GsonHelper.convertToJsonObject(element, "rider attack");
            list.add(new RiderAttack(Constants.id(GsonHelper.getAsString(entry, "attack")),
                    RiderAttack.parse(RiderAttack.Aim.class, GsonHelper.getAsString(entry, "aim")),
                    RiderAttack.parse(RiderAttack.Input.class, GsonHelper.getAsString(entry, "input", "tap")),
                    GsonHelper.getAsFloat(entry, "cone", 0), GsonHelper.getAsFloat(entry, "reach", 0),
                    GsonHelper.getAsBoolean(entry, "move", false), GsonHelper.getAsBoolean(entry, "air", false)));
        }
        return list;
    }
}
