package com.digicube.digimon;

import com.digicube.Constants;
import com.google.gson.JsonObject;
import com.digicube.entity.AttackBox;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Finite native performances: the visual cells and damage volumes share one clock. A definition's {@code effectClip}
 * is the clip of its effect model it plays (forms share one model), {@code key} the movement key a rider holds to pick
 * that form ({@code forward}, {@code left}, {@code right}; none for the first form's default). {@code burn} is the ticks a
 * landed blow sets its victim alight for ({@code burn}; 0: none), a Burn in the fight's terms (Meramon's Fire Fist).
 * {@code flurry}: each hit window after the first strikes through the hurt immunity the one before it left, so blows
 * closer than vanilla's half second all land (Twice Arm's second claw). {@code beatPower} and {@code beatPush} are each hit
 * window's share of the move's damage and of its push ({@code beat_power}, {@code beat_push}; 1 when the entry has none),
 * {@code launch} throws its victims in place of the knockback ({@link Launch}), {@code expose} is the ticks a landed blow
 * leaves its victim Exposed ({@link ExposedMark}; 0: none). {@code contactBeats} are the {@code contactParts} hit window by
 * hit window, when the entry lists them so: each blow's burst shows only if that blow landed.
 */
public final class AuthoredAttacks {
    public record Definition(DigimonAttack attack, String effect, boolean emissive, boolean grounded, int hitInterval, int maxHits,
                             List<String> parts, List<List<String>> visualParts, List<AttackBox[]> frames, int samplesPerTick, List<double[]> hitWindows,
                             List<AttackBox[]> waterFrames, AttackMotion waterMotion, List<AttackBox[]> mirroredFrames, int anchorLockTick, Vec3 anchorApproach, List<String> contactParts,
                             com.digicube.entity.StrikeParticles particles, boolean rootTravel, Leap leap, int charges, AttackVolley volley,
                             List<String> formNames, FormChoice formChoice, String effectClip, String key,
                             double impactTick, com.digicube.entity.ArcDischarge.Spec arc, Map<String, Cue> sounds, int burn, boolean aimed,
                             boolean flurry, float[] beatPower, float[] beatPush, Launch launch, int expose, List<List<String>> contactBeats) {
        /** Hit window {@code beat}'s share of the move's damage; 1 for a move without one of its own. */
        public float power(int beat) { return beat < 0 || beat >= beatPower.length ? 1 : beatPower[beat]; }
        /** Hit window {@code beat}'s share of the move's push; 1 for a move without one of its own. */
        public float push(int beat) { return beat < 0 || beat >= beatPush.length ? 1 : beatPush[beat]; }
        /**
         * Plays the move's own sound for {@code cue} at {@code at}, if its sheet names one ({@code sounds} in
         * {@code authored_attacks.json}: {@code wind_up} as it starts, {@code release} as a dash sets off or a discharge
         * leaves, {@code contact} where a blow lands, {@code struck} on each body a discharge strikes).
         * @return whether it had one
         */
        public boolean cue(net.minecraft.server.level.ServerLevel level, String cue, Vec3 at) {
            Cue c = sounds.get(cue);
            if (c == null) return false;
            var sound = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getOptional(c.sound());
            if (sound.isEmpty()) throw new IllegalStateException("Unknown sound " + c.sound() + " for " + attack.id());
            level.playSound(null, at.x, at.y, at.z, sound.get(), net.minecraft.sounds.SoundSource.NEUTRAL, c.volume(),
                    c.pitch() * (.95F + level.getRandom().nextFloat() * .1F));
            return true;
        }
        /**
         * A travelling blow whose clip has an impact pose at {@code impactTick} ({@code impact_tick}): when the blow lands
         * sooner (a target close by), the client jumps the clip to it, so the squash and the burst meet the real contact.
         */
        public boolean hasImpact() { return impactTick >= 0; }
        /** An electric discharge ({@code arc}, {@link com.digicube.entity.ArcDischarge}) strikes at the hit tick. */
        public boolean discharges() { return arc != null; }
        public boolean hasWaterVariant() { return waterMotion != null; }
        /**
         * A summoned strike: effect and volumes are authored around a landing point instead of the caster's feet.
         * The point follows the target until {@link #anchorLockTick} and then stays, which is the victim's chance to move.
         */
        public boolean anchored() { return anchorLockTick >= 0; }
        /** The server moves the caster along the motion's travel curve, as it does for a horn charge. */
        public boolean travels() { return rootTravel || leap != null; }
        /** The volumes do not strike: parts of the body fly as missiles instead (Gold Rush), see {@link AttackVolley}. */
        public boolean fires() { return volley != null; }
        public AttackMotion motion(boolean water) { return water && waterMotion != null ? waterMotion : attack.motion(); }
        public int beat(double tick) {
            for(int i=0;i<hitWindows.size();i++)if(tick>=hitWindows.get(i)[0] && tick<=hitWindows.get(i)[1])return i;
            return -1;
        }
        public AttackBox[] sample(double tick) {
            return sample(tick, false);
        }
        public AttackBox[] sample(double tick, boolean water) {
            return sample(tick, water, false);
        }
        public AttackBox[] sample(double tick, boolean water, boolean mirrored) {
            var frames = mirrored && !mirroredFrames.isEmpty() ? mirroredFrames
                    : water && !waterFrames.isEmpty() ? waterFrames : this.frames;
            double t=Math.clamp(tick*samplesPerTick,0,frames.size()-1);
            int i=(int)t; double w=t-i;
            AttackBox[] a=frames.get(i), b=frames.get(Math.min(i+1,frames.size()-1)), result=new AttackBox[a.length];
            for(int j=0;j<a.length;j++) {
                if(a[j]==null || b[j]==null) { result[j]=w<.5?a[j]:b[j];continue; }
                result[j]=new AttackBox(a[j].center().lerp(b[j].center(),w),a[j].x().lerp(b[j].x(),w),
                        a[j].y().lerp(b[j].y(),w),a[j].z().lerp(b[j].z(),w));
            }
            return result;
        }
    }
    /** One of a move's own sounds: a sound event (the mod's or the game's), its volume and pitch. */
    public record Cue(Identifier sound, float volume, float pitch) {}
    /**
     * A jumping strike: the caster leaves the ground at {@code launch}, flies a planned arc and lands at {@code land},
     * its feet {@code lead} blocks short of where the target will be. Ticks between are the client's lunge window.
     * @param apex how high the arc rises above the higher of its two ends, in blocks
     * @param edge the lead is measured from the target's side instead of its centre, so a short reach (a claw) lands
     *             as close to a big body as to a small one
     */
    public record Leap(int launch, int land, double lead, double apex, boolean edge) {
        public boolean airborne(int tick) { return tick >= launch && tick < land; }
        /** Blocks between the landing feet and the target's centre. */
        public double lead(net.minecraft.world.entity.LivingEntity target) { return edge && target != null ? lead + target.getBbWidth() / 2 : lead; }
    }
    /**
     * How the AI picks one of a move's forms. {@code COMBO}: the forms are a combo in list order, and the next one
     * follows while the last ended no more than {@link #COMBO_TICKS} ago; otherwise the lightest form that reaches wins
     * (one that does not travel before one that does). {@code REACH}: the forms are one strike at different distances;
     * the one worth most (power times the chance it lands) wins.
     */
    public enum FormChoice { COMBO, REACH }
    /** Ticks after one form of a combo ends in which the next form continues it. */
    public static final int COMBO_TICKS = 24;
    /**
     * A move with forms ({@code forms} in {@code authored_attacks.json}): the species sheet names the first, which is
     * form 0; every cast plays one of them and spends the first's stacked uses. Each form is a complete authored attack
     * (clip, motion, volumes, effect clip); only the first carries the cooldown and the {@code charges}.
     * @param all the forms, the first one first
     */
    public record Forms(List<DigimonAttack> all, FormChoice choice) {
        public int index(DigimonAttack form) { return all.indexOf(form); }
    }
    /** The cues a move may name its own sounds for; before the definitions, which read them as they load. */
    private static final Set<String> CUES = Set.of("wind_up", "release", "contact", "struck");
    private static final Map<Identifier,Definition> DEFINITIONS=load();
    private static final Map<Identifier,Forms> FORMS=new HashMap<>();
    private static final Map<Identifier,DigimonAttack> FIRST_FORMS=new HashMap<>();
    static { linkForms(); }
    private AuthoredAttacks() {}
    public static Collection<Definition> all() { return DEFINITIONS.values(); }
    public static Definition get(DigimonAttack attack) { return DEFINITIONS.get(attack.id()); }
    public static Definition get(Identifier id) { return DEFINITIONS.get(id); }
    /** The forms of a move named on a species sheet, or null when it has only itself. */
    public static Forms forms(DigimonAttack move) { return move == null ? null : FORMS.get(move.id()); }
    /** The move on the sheet a form belongs to (the form itself for anything else): its uses and cooldown are the move's. */
    public static DigimonAttack move(DigimonAttack attack) { return attack == null ? null : FIRST_FORMS.getOrDefault(attack.id(), attack); }
    private static void linkForms() {
        for (var d : DEFINITIONS.values()) {
            if (d.formNames().isEmpty()) continue;
            var list = new ArrayList<DigimonAttack>();
            list.add(d.attack());
            for (String name : d.formNames()) {
                var form = DEFINITIONS.get(Constants.id(name));
                if (form == null || !form.formNames().isEmpty() || form.charges() != 1 || form.attack().alternateSides() || form.attack() == d.attack()
                        || FIRST_FORMS.containsKey(form.attack().id()) || list.size() >= com.digicube.entity.DigimonAnimationEvents.MAX_FORMS)
                    throw new IllegalArgumentException("A form is a plain authored attack of one move " + d.attack().id() + ": " + name);
                list.add(form.attack());
                FIRST_FORMS.put(form.attack().id(), d.attack());
            }
            if (d.attack().alternateSides()) throw new IllegalArgumentException("A move with forms does not alternate " + d.attack().id());
            FORMS.put(d.attack().id(), new Forms(List.copyOf(list), d.formChoice()));
        }
    }

    public static boolean handles(DigimonAttack attack) {
        return attack.kind()==DigimonAttack.Kind.BOX_SWEEP || attack.kind()==DigimonAttack.Kind.BOX_BURST;
    }
    private static JsonObject read(String path) {
        try(var in=AuthoredAttacks.class.getResourceAsStream(path)) {
            if(in==null)throw new IllegalStateException("Missing "+path);
            return GsonHelper.parse(new InputStreamReader(in,StandardCharsets.UTF_8));
        } catch(java.io.IOException e) { throw new IllegalStateException(path,e); }
    }
    private static Vec3 vector(com.google.gson.JsonArray a,int i) {
        return new Vec3(a.get(i).getAsDouble(),a.get(i+1).getAsDouble(),a.get(i+2).getAsDouble());
    }
    private static Map<Identifier,Definition> load() {
        var config=read("/data/digicube/authored_attacks.json");
        var volumes=read("/data/digicube/attack_volumes/authored.json");
        int defaultRate=volumes.get("samples_per_tick").getAsInt();
        Map<Identifier,Definition> result=new LinkedHashMap<>();
        for(var entry:config.entrySet()) {
            String name=entry.getKey();var c=entry.getValue().getAsJsonObject();var id=Constants.id(name);
            var attack=new DigimonAttack(id,DigimonAttack.Kind.valueOf(c.get("kind").getAsString()),c.get("power").getAsFloat(),
                    c.get("cooldown").getAsInt(),c.get("duration").getAsInt(),c.get("hit_tick").getAsInt(),
                    c.get("range").getAsDouble(),GsonHelper.getAsBoolean(c,"alternate",false),AttackMotion.load(id),null,c.get("knockback").getAsDouble());
            var v=volumes.getAsJsonObject("attacks").getAsJsonObject(name);
            int rate=GsonHelper.getAsInt(v,"samples_per_tick",defaultRate);
            List<String> parts=new ArrayList<>();v.getAsJsonArray("parts").forEach(p->parts.add(p.getAsString()));
            List<List<String>> visuals=new ArrayList<>();
            if (v.has("visual_parts")) for (var group:v.getAsJsonArray("visual_parts")) {
                var names=new ArrayList<String>();group.getAsJsonArray().forEach(p->names.add(p.getAsString()));
                if(names.isEmpty())throw new IllegalArgumentException("Empty visual group "+id);
                visuals.add(List.copyOf(names));
            }
            if(visuals.isEmpty()) for(String part:parts)visuals.add(List.of(part));
            if(visuals.size()!=parts.size())throw new IllegalArgumentException("Visual volume width "+id);
            List<AttackBox[]> frames=readFrames(v.getAsJsonArray("frames"),parts.size(),id);
            List<AttackBox[]> mirroredFrames=v.has("mirrored_frames")?readFrames(v.getAsJsonArray("mirrored_frames"),parts.size(),id):List.of();
            if (attack.alternateSides() && mirroredFrames.size()!=frames.size())
                throw new IllegalArgumentException("Missing mirrored contact performance "+id);
            List<AttackBox[]> waterFrames=v.has("water_frames")?readFrames(v.getAsJsonArray("water_frames"),parts.size(),id):List.of();
            AttackMotion waterMotion=c.has("water_motion")?AttackMotion.load(Constants.id(c.get("water_motion").getAsString())):null;
            if((waterMotion==null)!=waterFrames.isEmpty() || waterMotion!=null && (waterFrames.size()!=frames.size()
                    || waterMotion.activeFrom()!=attack.motion().activeFrom() || waterMotion.activeUntil()!=attack.motion().activeUntil()))
                throw new IllegalArgumentException("Water performance clock "+id);
            int interval=c.get("hit_interval").getAsInt(),max=c.get("max_hits").getAsInt();
            var windows=new ArrayList<double[]>();
            if(c.has("hit_windows"))for(var window:c.getAsJsonArray("hit_windows")) {
                var w=window.getAsJsonArray();double from=w.get(0).getAsDouble(),until=w.get(1).getAsDouble();
                if(from<0 || until<from || until>attack.durationTicks())throw new IllegalArgumentException("Invalid hit window "+id);
                windows.add(new double[]{from,until});
            }
            if(rate<1 || frames.size()!=attack.durationTicks()*rate+1 || interval<1 || max<1)throw new IllegalArgumentException("Volume clock "+id);
            int anchorLock=GsonHelper.getAsInt(c,"anchor_lock_tick",-1);
            // Where a summoned strike comes from, relative to its landing point: the first place its leading volume hangs.
            Vec3 approach=Vec3.ZERO;
            for(var row:frames)if(row[0]!=null){approach=row[0].center();break;}
            // Effect cells a miss never shows: the hit burst of a fist, as opposed to its smear.
            // One list for the whole move, or a list for each hit window: what that blow alone shows.
            var contactParts=new ArrayList<String>();
            var contactBeats=new ArrayList<List<String>>();
            if(c.has("contact_parts"))for(var p:c.getAsJsonArray("contact_parts")) {
                if(p.isJsonPrimitive()){contactParts.add(p.getAsString());continue;}
                var of=new ArrayList<String>();p.getAsJsonArray().forEach(q->of.add(q.getAsString()));
                contactBeats.add(List.copyOf(of));
            }
            if(!contactBeats.isEmpty() && (!contactParts.isEmpty() || contactBeats.size()!=windows.size()))
                throw new IllegalArgumentException("Contact parts are one list, or one for each hit window "+id);
            contactBeats.forEach(contactParts::addAll);
            if(anchorLock>=0 && (attack.kind()!=DigimonAttack.Kind.BOX_BURST || windows.isEmpty() || anchorLock>windows.getFirst()[0] || waterMotion!=null))
                throw new IllegalArgumentException("A landing point locks before the first hit window of a burst "+id);
            boolean rootTravel=GsonHelper.getAsBoolean(c,"root_travel",false);
            // Uses stacked up, each refilling on its own cooldown (Gold Rush); 1 is an ordinary cooldown.
            int charges=GsonHelper.getAsInt(c,"charges",1);
            if(charges<1 || charges>9)throw new IllegalArgumentException("Charges between 1 and 9 "+id);
            Leap leap=null;
            if(c.has("leap")) {
                var l=c.getAsJsonObject("leap");
                leap=new Leap(l.get("launch").getAsInt(),l.get("land").getAsInt(),l.get("lead").getAsDouble(),GsonHelper.getAsDouble(l,"apex",2.0),
                        GsonHelper.getAsBoolean(l,"edge",false));
                if(leap.launch()<0 || leap.land()<=leap.launch() || leap.land()>=attack.durationTicks() || leap.lead()<0 || leap.apex()<=0
                        || windows.isEmpty() || windows.getFirst()[0]<leap.land()-1 || anchorLock>=0 || rootTravel || waterMotion!=null)
                    throw new IllegalArgumentException("A leap lands before its first hit window and carries nothing else "+id);
            }
            AttackVolley volley=c.has("volley")?AttackVolley.load(name,c.getAsJsonObject("volley"),attack.durationTicks()):null;
            if(volley!=null && (attack.kind()!=DigimonAttack.Kind.BOX_BURST || anchorLock>=0 || leap!=null || rootTravel || waterMotion!=null))
                throw new IllegalArgumentException("A volley is a plain burst "+id);
            result.put(id,new Definition(attack,GsonHelper.getAsString(c,"effect",null),GsonHelper.getAsBoolean(c,"emissive",false),
                    GsonHelper.getAsBoolean(c,"grounded",false),interval,max,
                    List.copyOf(parts),List.copyOf(visuals),List.copyOf(frames),rate,List.copyOf(windows),List.copyOf(waterFrames),waterMotion,List.copyOf(mirroredFrames),anchorLock,approach,List.copyOf(contactParts),
                    com.digicube.entity.StrikeParticles.byId(GsonHelper.getAsString(c,"particles",null)),rootTravel,leap,charges,volley,
                    forms(c),FormChoice.valueOf(GsonHelper.getAsString(c,"form_choice","combo").toUpperCase(Locale.ROOT)),
                    GsonHelper.getAsString(c,"effect_clip","effect"),GsonHelper.getAsString(c,"key",null),
                    impact(c,attack,rootTravel),c.has("arc")?com.digicube.entity.ArcDischarge.Spec.load(c.getAsJsonObject("arc")):null,
                    sounds(c),burn(c,id),aimed(c,attack),GsonHelper.getAsBoolean(c,"flurry",false),
                    shares(c,"beat_power",windows.size(),id),shares(c,"beat_push",windows.size(),id),Launch.parse(c),expose(c,id),List.copyOf(contactBeats)));
        }
        return Collections.unmodifiableMap(result);
    }
    /** A move's own sounds by cue ({@code sounds}: {"cue": "sound id"} or {"cue": {"sound": id, "volume": v, "pitch": p}}). */
    private static Map<String, Cue> sounds(JsonObject c) {
        if (!c.has("sounds")) return Map.of();
        Map<String, Cue> out = new HashMap<>();
        for (var e : c.getAsJsonObject("sounds").entrySet()) {
            if (!CUES.contains(e.getKey())) throw new IllegalArgumentException("Unknown sound cue " + e.getKey() + ": one of " + CUES);
            var v = e.getValue();
            out.put(e.getKey(), v.isJsonPrimitive() ? new Cue(Identifier.parse(v.getAsString()), 1, 1)
                    : new Cue(Identifier.parse(GsonHelper.getAsString(v.getAsJsonObject(), "sound")),
                    GsonHelper.getAsFloat(v.getAsJsonObject(), "volume", 1), GsonHelper.getAsFloat(v.getAsJsonObject(), "pitch", 1)));
        }
        return Map.copyOf(out);
    }
    /**
     * A sweep aimed up and down at its target as a burst is ({@code aimed}, off by default): its volumes and its drawn
     * swing lean about the motion's {@code head} by the cast's aim pitch, as far as the motion's aim weight lets them.
     */
    private static boolean aimed(JsonObject c, DigimonAttack attack) {
        boolean aimed = GsonHelper.getAsBoolean(c, "aimed", false);
        if (aimed && attack.kind() != DigimonAttack.Kind.BOX_SWEEP) throw new IllegalArgumentException("Only a sweep is aimed by its entry (a burst always is) " + attack.id());
        return aimed;
    }
    /** One share a hit window ({@code key}), or none. */
    private static float[] shares(JsonObject c, String key, int windows, Identifier id) {
        if (!c.has(key)) return new float[0];
        var a = c.getAsJsonArray(key);
        if (a.size() != windows) throw new IllegalArgumentException(key + " has one share for each hit window " + id);
        float[] out = new float[windows];
        for (int i = 0; i < windows; i++) {
            out[i] = a.get(i).getAsFloat();
            if (!(out[i] >= 0 && out[i] <= 10) || key.equals("beat_power") && out[i] == 0) throw new IllegalArgumentException("Invalid " + key + " " + id);
        }
        return out;
    }
    /** Ticks a landed blow leaves its victim Exposed (0 to 200; 0: none). */
    private static int expose(JsonObject c, Identifier id) {
        int ticks = GsonHelper.getAsInt(c, "expose", 0);
        if (ticks < 0 || ticks > 200) throw new IllegalArgumentException("A blow exposes for 0 to 200 ticks " + id);
        return ticks;
    }
    /** Ticks a landed blow sets its victim alight for (0 to 400; 0: none). */
    private static int burn(JsonObject c, Identifier id) {
        int ticks = GsonHelper.getAsInt(c, "burn", 0);
        if (ticks < 0 || ticks > 400) throw new IllegalArgumentException("A blow burns 0 to 400 ticks " + id);
        return ticks;
    }
    /** A travelling blow's impact pose, in its clip's ticks (-1: none); inside the performance, only on a blow that travels. */
    private static double impact(JsonObject c, DigimonAttack attack, boolean rootTravel) {
        double tick = GsonHelper.getAsDouble(c, "impact_tick", -1);
        if (tick >= 0 && (!rootTravel || tick >= attack.durationTicks()))
            throw new IllegalArgumentException("An impact pose belongs inside a travelling blow's performance " + attack.id());
        return tick;
    }
    private static List<String> forms(JsonObject c) {
        if (!c.has("forms")) return List.of();
        var names = new ArrayList<String>();
        c.getAsJsonArray("forms").forEach(n -> names.add(n.getAsString()));
        return List.copyOf(names);
    }
    private static List<AttackBox[]> readFrames(com.google.gson.JsonArray rows,int width,Identifier id) {
        List<AttackBox[]> frames=new ArrayList<>();
        for(var row:rows) {
            var cells=row.getAsJsonArray();var boxes=new AttackBox[cells.size()];
            if(cells.size()!=width)throw new IllegalArgumentException("Volume width "+id);
            for(int i=0;i<boxes.length;i++) if(!cells.get(i).isJsonNull()) {
                var a=cells.get(i).getAsJsonArray();if(a.size()!=12)throw new IllegalArgumentException("Cuboid "+id);
                for(var number:a)if(!Double.isFinite(number.getAsDouble()))throw new IllegalArgumentException("Nonfinite cuboid "+id);
                boxes[i]=new AttackBox(vector(a,0),vector(a,3),vector(a,6),vector(a,9));
            }
            frames.add(boxes);
        }
        return frames;
    }
}
