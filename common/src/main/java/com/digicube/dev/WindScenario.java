package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.HitParts;
import com.digicube.entity.WindCombat;
import com.digicube.entity.WindFrame;
import com.digicube.entity.WindPath;
import com.digicube.entity.ai.AerialInput;
import com.digicube.entity.ai.FlightPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/** Actual collisions, damage, pressure, rider input and autonomous flight on the same level. */
final class WindScenario {
    private static final Vec3 START = new Vec3(.5, 250, .5);
    private static final AABB BOX = new AABB(-18, 247, -16, 19, 302, 40);
    private static final String[] CASES = {"hover","miss","wall","tap","stream","high","two","curve","broken","dry","dive",
            "left","right","s_bend","upturn","return","tail","fade","delayed","held","long_run","loop","reverse","resistance","edge","stone","chain","crowd","stack",
            "needle_core","needle_edge","needle_out","needle_armour","storm_core","storm_edge","storm_out","tap_edge","aim"};
    private static int index, time, delay, hits, partCount, cuts, bursts, failures, sign;
    private static boolean done, released, concurrent;
    private static DigimonEntity bird, target, ally;
    private static ServerPlayer rider;
    private static double needlePower, needlePush, stormPower, shove;
    private static double before, length, low, displacement, drift, closest, peak;
    private static Vec3 start, last, emission, sideways;
    private static WindPath locked;
    private static com.digicube.entity.WindVortex front, second;
    private static DigimonEntity extra;
    private static double bank, lateral, lift, minY, maxY, maxX, minX;
    private static boolean follow, controlled;

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (bird == null) {
                for (int x = -2; x <= 1; x++) for (int z = -1; z <= 2; z++) level.setChunkForced(x, z, true);
                for (int x = -17; x <= 17; x++) for (int z = -14; z <= 38; z++)
                    level.setBlock(new BlockPos(x, 249, z), Blocks.STONE.defaultBlockState(), 2);
                level.getServer().tickRateManager().requestGameToSprint(CASES.length*150+300);
                start(level);
            }
            run(level, CASES[index]);
        } catch (RuntimeException | AssertionError e) {
            Constants.LOG.error("[scenario] FAIL wind_checks {} t={}", CASES[index], time, e);
            finish(level);
        }
    }

    static DigimonEntity spawn(ServerLevel level, String name, Vec3 pos, int side) {
        var mob = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id(name)), 20, pos);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        mob.setHealth(mob.getMaxHealth());
        mob.setPersistenceRequired();
        mob.joinBattleSide(side);
        mob.setYRot(0);
        mob.yBodyRot = mob.yHeadRot = 0;
        return mob;
    }

    private static void start(ServerLevel level) {
        String name = CASES[index];
        time = delay = hits = partCount = cuts = bursts = sign = 0;
        length = displacement = drift = peak = shove = 0;
        low = closest = 100;
        released = concurrent = false;
        emission = null;
        extra = null;
        front = second = null;
        bank = lateral = lift = 0;
        minY = minX = 999;
        maxY = maxX = -999;
        follow = controlled = false;
        locked = null;
        for (int x=-7; x<=7; x++) for (int y=250; y<=257; y++)
            level.setBlock(new BlockPos(x,y,3), (name.equals("wall") || name.equals("stone") ? Blocks.STONE : Blocks.AIR).defaultBlockState(),2);
        double height = name.equals("high") ? 12 : name.equals("upturn") ? 13 : name.equals("left") || name.equals("right") ? 6 : name.equals("dive") ? 5.85 : 2.45;
        bird = spawn(level,"airdramon",START.add(0,height,0),1);
        bird.setFlightPhase(FlightPhase.FLYING);
        bird.setNoGravity(true);
        bird.setDeltaMovement(Vec3.ZERO);
        rider = LocomotionScenario.join(level,"WindCheck",bird.position());
        rider.setGameMode(GameType.CREATIVE);
        bird.seatScenarioRider(rider);
        check(rider.startRiding(bird,true,true),"mount");
        bird.driveScenarioRider(true,false);
        start = last = START.add(0,0,switch (name) {
            case "miss" -> 10;
            case "tap","return","delayed","held","stack" -> 2.5;
            case "left","right","fade","needle_core","needle_edge","needle_out","needle_armour" -> 20;
            case "loop","reverse","stone","chain","edge","crowd","resistance" -> 4.4;
            case "stream", "high", "two", "curve", "dive" -> 9;
            case "long_run" -> 16;
            case "hover" -> 3.1;
            case "wall" -> 4.35;
            default -> 4;
        });
        if (name.equals("aim")) start = start.add(.83,0,0);
        target = spawn(level,name.equals("tail") ? "golemon" : "agumon",start,2);
        // Separate resistance from any collision with the bystander during the carry.
        ally = spawn(level,"agumon",start.add(name.equals("resistance") ? 3 : 1,0,0),1);
        for (var e : List.of(target,ally)) {
            e.removeAllGoals(goal -> true);
            e.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        }
        if (name.equals("resistance") || name.equals("needle_armour")) target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(.85);
        if (name.equals("crowd")) {
            extra = spawn(level,"greymon",start.add(-.5,0,3.2),2);
            extra.removeAllGoals(goal -> true);
        }
        if (switch (name) {
            case "loop","reverse","stone","chain","edge","crowd","resistance" -> true;
            default -> false;
        }) {
            Vec3 a = start.add(-.62,1,0);
            if (name.equals("stone")) a = a.add(0,0,-2.12);
            if (name.equals("edge")) a = a.add(-1.9,0,0);
            var path = new WindPath(name.equals("stone") || name.equals("edge") ? List.of(a,a.add(.14,0,0)) :
                    List.of(a,a.add(0,0,3.2),a.add(1,0,4.4),a.add(1.4,0,1),a));
            front = new com.digicube.entity.WindVortex(bird,bird.speciesAttacks().get(1),path,name.equals("reverse") ? -1 : 1,false);
            if (name.equals("chain")) second = new com.digicube.entity.WindVortex(bird,bird.speciesAttacks().get(1),path,-1,false);
        }
        if (name.startsWith("storm_") || name.equals("tap_edge")) {
            // Sweep *past* the target. The front first touches every target at its weakest edge.
            double gap = switch (name) {
                case "storm_edge" -> 2.1;
                case "storm_out" -> 2.7;
                case "tap_edge" -> 1.32;
                default -> 0;
            };
            Vec3 a = start.add(gap+target.getBbWidth()*.5,1,0);
            var path = new WindPath(List.of(a.add(0,0,-3),a.add(0,0,3)));
            front = new com.digicube.entity.WindVortex(bird,bird.speciesAttacks().get(1),path,1,name.equals("tap_edge"));
        }
        before = target.getHealth();
    }

    private static void run(ServerLevel level, String name) {
        // The sprint spans multiple spawn cycles. A wandering mob can intercept a real shot or push the mount.
        for (Mob mob : level.getEntitiesOfClass(Mob.class,BOX,
                e -> e!=bird && e!=target && e!=ally && e!=extra)) mob.discard();
        int t = ++time;
        boolean banked = name.equals("left") || name.equals("right");
        boolean flight = switch (name) { case "left","right","s_bend","upturn","stream","high","two","curve","dive","long_run" -> true; default -> false; };
        boolean needleProbe = name.startsWith("needle_");
        boolean shot = banked || needleProbe || name.equals("aim") || switch (name) { case "hover","wall","miss","dive","fade","stack" -> true; default -> false; };
        boolean dive = name.equals("dive");
        boolean curve = name.equals("curve");
        int side = name.equals("left") ? -1 : 1;
        rider.setYRot(curve ? -Math.min(110,Math.max(0,t-14)*6) :
                banked ? side*Math.min(95,Math.max(0,t-6)*7) :
                name.equals("s_bend") ? (float)(62*Math.sin((t-8)*.18)) : 0);
        rider.setXRot(dive ? 68 : flight || needleProbe || name.equals("miss") || name.equals("fade") ? 0 : (float)Math.toDegrees(
                Math.atan2(rider.getEyeY()-target.getY(.5),Math.max(.01,target.getZ()-rider.getZ()))));
        if (name.equals("two") && t>=17 && t<=25) rider.setXRot((float)Math.toDegrees(
                Math.atan2(rider.getEyeY()-target.getY(.5),Math.max(.01,target.getZ()-rider.getZ()))));
        if (name.equals("upturn")) rider.setXRot(t<23 ? 72 : -71);
        rider.zza = flight && t >= (banked ? 1 : 8) && t < (name.equals("long_run") ? 78 : 55) ? 1 : 0;
        bird.aerialRiding().accept(new AerialInput(false,false,false,false));
        bird.positionRider(rider);
        if (front!=null && t>=8) {
            if (name.equals("edge") && t<18) target.setDeltaMovement(.14,0,0);
            if (!front.done()) front.tick(level);
            if (second!=null && t>=10 && !second.done()) second.tick(level);
            controlled |= target.windGrace();
        }
        if (t == 8 && front==null) {
            if (dive) bird.setDeltaMovement(0,-.42,.23);
            if (name.equals("upturn")) bird.setDeltaMovement(0,-.67,.19);
            bird.readyAttacks();
            if (name.equals("dry")) bird.flightReserve().spend(bird.flightReserve().charge());
            double charge = bird.flightReserve().charge();
            boolean started = bird.startRiderAttack(rider,shot ? 0 : 1);
            check(started != name.equals("dry"),"attack start, wind="+charge+" phase="+bird.getFlightPhase());
            if (started) {
                check(bird.flightReserve().charge() < charge-50,"free attack");
                check(!bird.startRiderAttack(rider,shot ? 0 : 1),"no cooldown");
            }
            if (name.equals("tap") || name.equals("return")) bird.stopRiderAttack(rider);
        }
        if (t==12 && name.equals("stack")) {
            check(bird.startRiderAttack(rider,1),"tap in the upstroke");
            bird.stopRiderAttack(rider);
        }
        if (t==16 && name.equals("delayed") || t==23 && name.equals("held")) bird.stopRiderAttack(rider,true);
        if (name.equals("return") && !follow && bird.windCombat().predictedExit(target)!=null) {
            follow = bird.startRiderAttack(rider,0);
        }
        if (t==17 && name.equals("two")) check(bird.startRiderAttack(rider,0),"concurrent shot");
        if (t==20 && name.equals("broken")) bird.hurtServer(level,target.damageSources().mobAttack(target),40);
        if (t==47 && (name.equals("stream") || name.equals("two") || name.equals("upturn") || name.equals("s_bend"))) bird.stopRiderAttack(rider);
        if (t==39 && curve) bird.stopRiderAttack(rider);
        var f = bird.windFrame();
        if (name.equals("tail")) {
            if (t==18) {
                Vec3 rear = f.spine().get(9);
                var base = com.digicube.entity.TectonicWave.base(2);
                target.snapTo(rear.x-base.x,START.y,rear.z-base.z,0,0);
                target.setTarget(bird);
                target.setYRot(0);
                target.setDeltaMovement(Vec3.ZERO);
                var wave = new com.digicube.entity.TectonicWaveEntity(level,target,target.speciesAttacks().getFirst());
                check(wave.distanceToSqr(bird)>100,"shoulders in reach");
                level.addFreshEntity(wave);
            }
            if (bird.getHealth()<before) hits++;
            before = bird.getHealth();
        }
        if (f!=null) {
            partCount = Math.max(partCount,HitParts.of(bird).size());
            concurrent |= f.pose().draw() >= 0 && !f.needles().isEmpty();
            if (f.pose().draw() >= WindCombat.STREAM) {
                check(f.path().knots().getLast().distanceTo(f.spine().getLast()) < .002,"detached plume");
                check(f.path().length() <= 28.001,"unbounded");
                Vec3 tip = f.spine().getLast();
                minY = Math.min(minY,tip.y);
                maxY = Math.max(maxY,tip.y);
                minX = Math.min(minX,tip.x);
                maxX = Math.max(maxX,tip.x);
                low = Math.min(low,tip.y-250);
                length = Math.max(length,f.path().length());
                if (!name.equals("two")) check(target.getHealth()==target.getMaxHealth(),"damage while drawing");
            }
            if (f.pose().release() >= 0 && !f.path().empty()) {
                if (!released) {
                    if (name.equals("long_run")) {
                        check(t>=77 && t<=79,"incorrect timeout "+t);
                        check(f.path().length()>27.9,"short draw");
                        check(com.digicube.entity.WindVortex.height(false,f.path().length())==6,"full height");
                        check(com.digicube.entity.WindVortex.radius(false,f.path().length())==2.5,"full width");
                        check(bird.readyIn(bird.speciesAttacks().get(1))>=88,"early cooldown");
                    }
                    locked = f.path();
                    sign = f.pose().turn();
                    check(f.recovery()==WindCombat.RECOVER,"no brake");
                    int count = bird.rolls();
                    bird.noteRiderSwimRoll(rider,1);
                    check(bird.rolls()==count,"roll during recovery");
                }
                released = true;
                check(f.path()==locked,"moving warning");
                if (f.distance()<0) delay++;
                else {
                    if (name.equals("long_run") && peak>0 && f.distance()<=locked.length())
                        check(Math.abs(f.distance()-peak-.70)<.019,"front speed");
                    peak = Math.max(peak,f.distance());
                }
            }
            if (f.needles().size()==2) {
                Vec3 a = f.needles().getFirst().to(), b = f.needles().getLast().to();
                if (emission==null) {
                    emission = f.origin();
                    bank = f.bank();
                }
                if (name.equals("aim") && f.needles().getFirst().age()==1 && f.needles().getFirst().impact()==0) {
                    Vec3 chest = AttackGeometry.chest(target.getBoundingBox());
                    for (var needle : f.needles()) {
                        Vec3 startPoint = needle.from();
                        Vec3 dir = needle.to().subtract(startPoint).normalize();
                        check(startPoint.add(dir.scale(chest.distanceTo(startPoint))).distanceTo(chest)<.06,"missed focus");
                    }
                }
                if ((banked || needleProbe || name.equals("fade")) && f.needles().getFirst().age()==1 && f.needles().getFirst().impact()==0) {
                    Vec3 u = a.subtract(f.needles().getFirst().from()).normalize();
                    Vec3 v = b.subtract(f.needles().getLast().from()).normalize();
                    Vec3 w = a.subtract(b);
                    double dot = u.dot(v);
                    Vec3 crossing = a.add(u.scale((v.dot(w)*dot-u.dot(w))/(1-dot*dot)));
                    Vec3 direction = crossing.subtract(emission.add(0,.8,0)).normalize();
                    Vec3 point = name.equals("fade") ? crossing.add(u.scale(2.34/u.dot(direction))) : crossing;
                    // Move a small body into the live sweep after release to bypass crosshair assistance.
                    if (name.equals("needle_edge") || name.equals("needle_out"))
                        point = point.add(0,target.getBbHeight()*.5+(name.equals("needle_edge") ? .91 : 1.55),0);
                    start = point.add(0,-target.getBbHeight()*.5,0);
                    sideways = new Vec3(-direction.z,0,direction.x).normalize().scale(side);
                    target.snapTo(start.x,start.y,start.z,0,0);
                    target.setNoGravity(true);
                    target.setDeltaMovement(Vec3.ZERO);
                    displacement = 0;
                }
                if (a.distanceTo(b) < closest) {
                    closest = a.distanceTo(b);
                    drift = a.lerp(b,.5).distanceTo(emission.add(0,.8,0));
                }
                for (var n : f.needles()) if (n.age()==0) {
                    if (n.impact()==1) cuts++;
                    if (n.impact()==4) bursts++;
                }
            }
        }
        if (!name.equals("tail") && before > target.getHealth()) {
            hits++;
            if (needleProbe && hits==1) shove = target.getDeltaMovement().horizontalDistance();
            if (banked) {
                double sideSpeed = target.getDeltaMovement().dot(sideways);
                Constants.LOG.info("[wind-contact] {} t={} hit={} side={} offset={} v={}",name,t,hits,sideSpeed,
                        target.position().subtract(start).dot(sideways),target.getDeltaMovement());
                if (hits==1) lateral = sideSpeed;
                // The mount can brush the target between hits. Check the direction of the first
                // impulse and the actual offset on every contact, including the second needle.
                check(target.position().subtract(start).dot(sideways) > .025,"moved against bank");
            }
        }
        if (t==13 && (name.equals("loop") || name.equals("reverse"))) lateral = target.getZ()-start.z;
        lift = Math.max(lift,target.getY()-start.y);
        if (!name.equals("tail")) before = target.getHealth();
        displacement = Math.max(displacement,target.position().distanceTo(start));
        last = target.position();
        if (t < 147) return;
        double damage = target.getMaxHealth()-target.getHealth();
        if (name.equals("storm_core")) stormPower = damage;
        if (name.equals("needle_core")) { needlePower = damage; needlePush = shove; }
        if (needleProbe || name.startsWith("storm_") || name.equals("tap_edge"))
            Constants.LOG.info("[wind-zone] {} damage={} impulse={} carried={}",name,damage,shove,controlled);
        boolean pass = f==null && bird.isFlyingMovement() && ally.getHealth()==ally.getMaxHealth()
                && (name.equals("dry") || front!=null ? partCount==0 : partCount==15) && switch (name) {
            case "aim" -> hits>0 && cuts==2;
            case "hover" -> cuts==2 && hits>0 && bird.getZ() < START.z && target.getZ()-start.z>1;
            case "needle_core" -> cuts==2 && shove>.45 && damage>0;
            case "needle_edge" -> cuts>0 && shove>.05 && shove<needlePush*.8 && damage>0 && damage<needlePower;
            case "needle_armour" -> hits>0 && shove>0 && shove<needlePush*.25;
            case "needle_out","storm_out" -> hits==0 && !controlled;
            case "storm_core" -> hits==1 && controlled && damage>0;
            case "storm_edge","tap_edge" -> hits==1 && !controlled && damage>0 && damage<stormPower;
            case "miss" -> closest < 1 && Math.abs(drift-3.5)<.5 && hits==0;
            case "wall" -> cuts==0 && hits==0;
            case "tap","delayed" -> delay==4 && peak>2 && hits==1;
            case "held" -> delay==8 && hits==0;
            case "long_run" -> length>27.9 && hits==1 && delay==8 && peak>=length && displacement<2.6;
            case "stream" -> length>11 && delay==8 && peak>=length && hits==1 && displacement>0.2 && displacement<=2.6;
            case "high" -> low>5 && hits==0 && delay==8;
            case "curve" -> sign<0 && delay==8 && length>5;
            case "two" -> concurrent && delay==8 && hits>=2 && cuts>=1;
            case "tail" -> hits==1 && !released;
            case "broken","dry" -> !released && hits==0;
            case "dive" -> bursts>0;
            case "left","right" -> Math.abs(bank)>9 && cuts>0 && lateral>.04;
            case "s_bend" -> maxX-minX>2 && delay==8 && length>8;
            case "upturn" -> maxY-minY>3 && delay==8;
            case "return" -> follow && hits>=2 && cuts>0 && !bird.skillUses().containsKey("wind_overlap");
            case "stack" -> hits>0 && delay==4 && cuts>0 && bird.skillUses().containsKey("wind_overlap");
            case "fade" -> hits==1 && cuts==1 && target.getMaxHealth()-target.getHealth()<13;
            case "loop","reverse" -> (name.equals("loop") ? lateral>0 : lateral<0) && hits==1 && controlled && lift>.12 && lift<.8 && displacement>.35 && displacement<2.6;
            case "chain" -> hits==2 && controlled && lift<.8 && displacement<2.6;
            case "resistance" -> hits==1 && displacement<.68;
            case "stone" -> hits==0 && displacement<.02;
            case "edge" -> hits==0 && target.getX()>start.x+1 && !controlled;
            case "crowd" -> hits==1 && extra.getHealth()<extra.getMaxHealth() && controlled;
            default -> false;
        };
        if (!pass) failures++;
        if (extra!=null) extra.discard();
        if (!pass || banked || front!=null) Constants.LOG.info("[wind-check] {} bank={} sideways={} lift={} height={} width={} controlled={}",
                name,bank,lateral,lift,maxY-minY,maxX-minX,controlled);
        Constants.LOG.info(String.format(Locale.ROOT,"[wind] %s %s parts=%d hits=%d cuts=%d bursts=%d cross=%.2f/%.2f " +
                "tip=%.2f path=%.2f warn=%d progress=%.2f push=%.2f end=%.2f,%.2f,%.2f",pass?"PASS":"FAIL",name,
                partCount,hits,cuts,bursts,closest,drift,low,length,delay,peak,displacement,bird.getX(),bird.getY(),bird.getZ()));
        leave(level);
        for (var entity : List.of(target,ally,bird)) entity.discard();
        if (++index < CASES.length) start(level);
        else {
            Constants.LOG.info("[scenario] {} wind_checks cases={} failures={}",failures==0 ? "PASS" : "FAIL",index,failures);
            finish(level);
        }
    }

    private static void leave(ServerLevel level) {
        if (rider != null) {
            rider.stopRiding();
            LocomotionScenario.leave(level, rider);
            rider = null;
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }

    private static void finish(ServerLevel level) {
        done = true;
        leave(level);
        level.getServer().halt(false);
    }
}
