package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Unpiloted flight with a live combat goal. Never call the wind brain or start an attack for it. */
final class WindAiScenario {
    private enum Course { GROUP, CAVE, CHASE, GROVE, STEPS, SHORE, CROSSING, AIR_DUEL, LAUNCHER, STREAM, RUSH, PARTNER }
    private static final Vec3 HOME = new Vec3(.5,250,.5);
    private static int index, age, failures, answers, attempts;
    private static boolean done, landed, premature, tookOrder, swept, clear, overhead;
    private static double min, max, startHealth;
    private static DigimonEntity body, enemy, friend, second;
    private static ServerPlayer tamer;

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (body==null) {
                for (int x=-1; x<=1; x++) for (int z=-1; z<=1; z++) level.setChunkForced(x,z,true);
                level.getServer().tickRateManager().requestGameToSprint(3500);
                start(level,Course.values()[index]);
            }
            watch(level,Course.values()[index]);
        } catch (RuntimeException | AssertionError e) {
            Constants.LOG.error("[scenario] FAIL wind_ai_checks case={} age={}",index,age,e);
            done = true;
            level.getServer().halt(false);
        }
    }

    private static void start(ServerLevel level, Course course) {
        age = 0;
        min = 99;
        max = 0;
        landed = premature = tookOrder = swept = overhead = false;
        clear = true;
        for (int x=-15; x<=15; x++) for (int z=-14; z<=24; z++) {
            level.setBlock(new BlockPos(x,248,z),Blocks.STONE.defaultBlockState(),2);
            boolean shore = course==Course.SHORE && z>1 && z<8;
            level.setBlock(new BlockPos(x,249,z),(shore ? Blocks.WATER : Blocks.STONE).defaultBlockState(),2);
            for (int y=0; y<8; y++) {
                var block = Blocks.AIR;
                if (course==Course.STEPS && y<Math.clamp(z/3,0,3)) block = Blocks.STONE;
                if (course==Course.CAVE && (y==4 || Math.abs(x)==2 || z==5)) block = Blocks.STONE;
                if (course==Course.GROVE && z==5) {
                    if (x==0 && y<=4) block = Blocks.OAK_LOG;
                    if (Math.abs(x)<3 && y>=4 && y<7) block = Blocks.OAK_LEAVES;
                }
                level.setBlock(new BlockPos(x,250+y,z),block.defaultBlockState(),2);
            }
        }
        Vec3 start = HOME.add(0,course==Course.CAVE ? 1.65 : course==Course.CHASE ? 2 : 3,0);
        if (course==Course.PARTNER) {
            tamer = LocomotionScenario.join(level,"WindTamer",HOME.add(3,0,2));
            tamer.setGameMode(GameType.CREATIVE);
            var partner = DCEntityTypes.DIGIMON.create(level,EntitySpawnReason.COMMAND);
            partner.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("airdramon")),20);
            body = PartyManager.live(PartySavedData.get(level.getServer()),PartyManager.give(tamer,partner));
            body.snapTo(start.x,start.y,start.z,0,0);
            for (var move : body.speciesAttacks()) body.setManual(move,true);
        } else body = WindScenario.spawn(level,"airdramon",start,1);
        body.setFlightPhase(FlightPhase.FLYING);
        body.setNoGravity(true);
        body.setDeltaMovement(Vec3.ZERO);
        var goal = HOME.add(0,course==Course.STEPS ? 3 : 0,switch (course) {
            case CAVE -> 3;
            case CHASE -> -5;
            case GROUP -> 8;
            default -> 10;
        });
        String opponent = switch (course) {
            case AIR_DUEL -> "birdramon";
            case LAUNCHER -> "greymon";
            case STREAM -> "garurumon";
            case RUSH -> "monochromon";
            default -> null;
        };
        if (opponent!=null) {
            enemy = WindScenario.spawn(level,opponent,goal,2);
            enemy.setTarget(body);
            answers = attempts = 0;
        } else enemy = still(level,goal,2);
        boolean duel = course==Course.LAUNCHER || course==Course.STREAM || course==Course.RUSH;
        friend = still(level,duel ? HOME.add(13,0,-10) : course==Course.CAVE ? HOME.add(1,0,2) : goal.add(2,0,-1),1);
        if (course==Course.GROUP) {
            second = still(level,goal.add(.45,0,2.2),2);
            second.setTarget(body);
        }
        startHealth = enemy.getHealth();
    }

    private static DigimonEntity still(ServerLevel level, Vec3 point, int side) {
        var mob = WindScenario.spawn(level,"agumon",point,side);
        mob.removeAllGoals(goal -> true);
        return mob;
    }

    private static void watch(ServerLevel level, Course course) {
        int t = ++age;
        if (t>=2) body.setTarget(enemy);
        if (course==Course.CROSSING && t<100) enemy.setDeltaMovement(t%40<20 ? .13 : -.13,0,0);
        if (course==Course.CHASE && t<18) enemy.setDeltaMovement(0,0,.12);
        if (course==Course.PARTNER) {
            if (t<55 && body.windFrame()!=null) premature = true;
            if (t==55) tookOrder = body.orderAttack(body.speciesAttacks().getFirst(),enemy);
        }
        double height = body.getY()-HOME.y;
        min = Math.min(min,height);
        max = Math.max(max,height);
        landed |= !body.isFlyingMovement() || body.onGround();
        clear &= level.noCollision(body,body.getBoundingBox().deflate(.02));
        if (body.windFrame()!=null && body.windFrame().distance()>=0) swept = true;
        if (course==Course.LAUNCHER || course==Course.STREAM || course==Course.RUSH) {
            double radius = body.position().subtract(enemy.position()).horizontalDistance();
            boolean jet = enemy.getActiveAttack()!=null && enemy.getActiveAttack().fuel()!=null;
            if (radius<4 && body.getY()>enemy.getBoundingBox().maxY && (course!=Course.STREAM || jet)) overhead = true;
        }
        if (course==Course.AIR_DUEL) {
            if (enemy.getActiveAttack()!=null && enemy.currentAttackTick()==5) answers++;
            if (enemy.getFlightPhase()==FlightPhase.APPROACH) attempts++;
            if (t==230) Constants.LOG.info("[wind-ai] opposing casts={} approach ticks={}",answers,attempts);
        }
        if (t<230) return;
        var skills = body.skillUses();
        double damage = startHealth-enemy.getHealth();
        boolean pass = clear && !landed && friend.getHealth()==friend.getMaxHealth() && !skills.isEmpty()
                && switch (course) {
                    case GROUP -> skills.containsKey("line_sweep") && swept && damage>0;
                    case CHASE -> skills.containsKey("tail_guard") && swept && damage>0;
                    case CAVE -> skills.containsKey("storm_tap") && max<4 && damage>0;
                    case STEPS -> max>3 && damage>0;
                    case AIR_DUEL -> damage>0 && answers>=2 && attempts<12 && max<17;
                    case LAUNCHER, STREAM, RUSH -> damage>0 && overhead && skills.containsKey("swoop") && max<17;
                    case PARTNER -> tookOrder && !premature && !body.hasStandingOrder()
                            && skills.getOrDefault("swoop",0)==1 && damage>0;
                    default -> damage>0;
                };
        if (!pass) failures++;
        Constants.LOG.info(String.format(Locale.ROOT,"[wind-ai] %s %s damage=%.1f second=%.1f friendly=%.1f flight=%.2f..%.2f " +
                        "landed=%b clear=%b ordered=%b swept=%b overhead=%b skills=%s",pass?"PASS":"FAIL",course,damage,
                second==null ? 0 : second.getMaxHealth()-second.getHealth(),friend.getMaxHealth()-friend.getHealth(),
                min,max,landed,clear,tookOrder,swept,overhead,skills));
        if (tamer!=null) {
            PartyManager.disconnect(tamer);
            LocomotionScenario.leave(level,tamer);
        }
        body.discard();
        enemy.discard();
        friend.discard();
        if (second!=null) second.discard();
        second = null;
        if (++index<Course.values().length) start(level,Course.values()[index]);
        else {
            done = true;
            Constants.LOG.info("[scenario] {} wind_ai_checks cases={} failures={}",failures==0?"PASS":"FAIL",index,failures);
            level.getServer().halt(false);
        }
    }
}
