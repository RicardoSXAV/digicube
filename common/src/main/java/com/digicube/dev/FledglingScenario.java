package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.entity.CombatMarkState;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.FledglingFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.digicube.digimon.DigimonSpeciesBootstrap.PIYORIN_ATTACK;
import static com.digicube.digimon.DigimonSpeciesBootstrap.SPIRAL_TWISTER;

/** Exercise the real attack selector, orders, block clips and collisions in a flat test arena. */
final class FledglingScenario {
    private static final String[] CASES={"center","small","ally","wall","before","after","duck","pair",
            "delayed","miss","corner","ceiling","manual","auto","rise","interrupt","gap","flight","refill_cut"};
    private static final Vec3 HOME = new Vec3(.5,250,.5);
    private static int index,t,failures;
    private static DigimonEntity bird, target, ally;
    private static boolean done, burn, landed;
    private static double peak, push, far;
    private static Vec3 original;

    static void tick(ServerLevel level) {
        if (done) return;
        if (bird==null) {
            for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) level.setChunkForced(x,z,true);
            for (int x=-10;x<11;x++) for (int z=-10;z<14;z++)
                level.setBlock(new BlockPos(x,249,z),Blocks.STONE.defaultBlockState(),2);
            level.getServer().tickRateManager().requestGameToSprint(3000);
            level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                    new net.minecraft.world.phys.AABB(-12,245,-12,12,264,15)).forEach(net.minecraft.world.entity.Entity::discard);
            start(level);
        }
        try {
            test(level,CASES[index]);
        } catch (RuntimeException | AssertionError e) {
            Constants.LOG.error("[scenario] FAIL fledgling_checks {} t={} skills={}",CASES[index],t,bird.skillUses(),e);
            failures++;
            next(level);
        }
    }

    private static void wall(ServerLevel level, boolean solid) {
        for (int y=250;y<253;y++) for (int x=-1;x<=1;x++)
            level.setBlock(new BlockPos(x,y,1),(solid ? Blocks.STONE : Blocks.AIR).defaultBlockState(),2);
    }

    private static void start(ServerLevel level) {
        String test=CASES[index];
        t=-5;
        peak=push=far=0;
        landed=burn=false;
        bird=WindScenario.spawn(level,"piyomon",HOME,1);
        boolean close=index>=7 && !test.equals("rise") && !test.equals("flight");
        original=HOME.add(0,0,close ? 2.38 : 5.7);
        target=WindScenario.spawn(level,test.equals("small") ? "koromon" : "agumon",original,2);
        ally=WindScenario.spawn(level,"agumon",HOME.add(test.equals("ally") ? 0 : 4,0,test.equals("flight") ? -3 : 3),1);
        target.removeAllGoals(g->true);
        ally.removeAllGoals(g->true);
        if (!test.equals("auto") && !test.equals("manual") && !test.equals("flight")) bird.removeAllGoals(g->true);
        if (test.equals("ceiling")) for (int z=0;z<=3;z++) level.setBlock(new BlockPos(0,252,z),Blocks.STONE.defaultBlockState(),2);
        if (test.equals("rise")) {
            level.setBlock(BlockPos.containing(original),Blocks.STONE.defaultBlockState(),2);
            target.setPos(original.add(0,1,0));
        }
        if (test.equals("flight")) {
            for (int x=-7;x<=7;x++) for (int y=250;y<=251;y++)
                level.setBlock(new BlockPos(x,y,3),Blocks.STONE.defaultBlockState(),2);
        }
        bird.setManual(SPIRAL_TWISTER,test.equals("manual"));
        bird.setManual(PIYORIN_ATTACK,test.equals("manual"));
    }

    private static void check(boolean ok, String text) {
        if (!ok) throw new IllegalStateException(text);
    }

    private static void test(ServerLevel level,String test) {
        if (++t<0) return;
        if (t==0) {
            bird.setTarget(target);
            if (test.equals("manual")) check(bird.orderAttack(PIYORIN_ATTACK,target),"order rejected");
            else if (!test.equals("auto") && !test.equals("flight")) {
                bird.startAttack(index<7 || test.equals("rise") ? SPIRAL_TWISTER : PIYORIN_ATTACK,target);
                check(bird.isAttacking(),"cast rejected");
            }
        }
        if (t==2 && (test.equals("wall") || test.equals("corner"))) wall(level,true);
        if (t==3 && test.equals("miss") || t==10 && test.equals("duck")) target.setPos(original.add(3,0,0));
        if (t==4 && (test.equals("before") || test.equals("interrupt")) || t==12 && test.equals("after")) bird.interruptAttack();
        if (test.equals("interrupt") && t==6) {
            bird.startAttack(PIYORIN_ATTACK,target);
            check(!bird.isAttacking(),"cancel bypassed interval");
        }
        if (test.equals("refill_cut")) {
            if (t==57) {
                bird.startAttack(PIYORIN_ATTACK,target);
                check(bird.isAttacking() && bird.readyUses(PIYORIN_ATTACK)==0,"late use");
            }
            if (t==58) bird.interruptAttack();
            if (t==60) {
                check(bird.readyUses(PIYORIN_ATTACK)==1 && bird.readyIn(PIYORIN_ATTACK)==9,"refill while braking");
                bird.startAttack(PIYORIN_ATTACK,target);
                check(!bird.isAttacking(),"refill bypassed interval");
            }
            if (t==69) check(bird.isAttackReady(PIYORIN_ATTACK),"brake did not end");
        }
        if (t==1 && index<7) check(bird.readyIn(SPIRAL_TWISTER)==119,"fire cooldown");
        if (test.equals("pair") || test.equals("delayed") || test.equals("gap")) {
            int second=test.equals("pair") ? 12 : test.equals("gap") ? 15 : 26;
            if (t==1) check(bird.readyUses(PIYORIN_ATTACK)==1 && !bird.fledglingFrame().clip().endsWith("_mirrored"),"right first");
            if (t==second) {
                check(bird.isAttackReady(PIYORIN_ATTACK),"second blocked");
                bird.startAttack(PIYORIN_ATTACK,target);
                check(bird.readyUses(PIYORIN_ATTACK)==0,"second not spent");
            }
            if (t==second+1) check(bird.fledglingFrame().clip().endsWith("_mirrored"),"alternate");
            if (t==59 || t==60 || t==60+second) check(bird.readyUses(PIYORIN_ATTACK)==(t<60 ? 0 : t==60 ? 1 : 2),"refill");
        }
        if (t==12 && test.equals("manual")) check(bird.orderAttack(PIYORIN_ATTACK,target),"follow-up order");
        peak=Math.max(peak,bird.getY()-250);
        if (peak>.5 && bird.onGround() && bird.getY()<250.1) landed=true;
        far=Math.max(far,bird.getZ()-HOME.z);
        push=Math.max(push,target.position().subtract(original).horizontalDistance());
        burn |= CombatMarkState.burnRemaining(((CombatMarkState)target).digicube$marks2())>0;
        if (bird.fledglingFrame()!=null && t==9) check(FledglingFrame.decode(bird.fledglingFrame().encode()).equals(bird.fledglingFrame()),"frame round trip");
        if (t< (test.equals("flight") ? 135 : 92)) return;
        int hits=bird.skillUses().getOrDefault("spiral_hit",0), wings=bird.skillUses().getOrDefault("wing_hit",0);
        check(ally.getHealth()==ally.getMaxHealth(),"ally hurt");
        switch(test) {
            case "center","small","ally","after","rise" -> check(hits==1 && burn,"core/Burn");
            case "wall","before","duck","interrupt","corner" -> {
                check(hits+wings==0 && !burn && target.getHealth()==target.getMaxHealth(),"unexpected hit");
                if (test.equals("wall") || test.equals("corner"))
                    check(level.getBlockState(new BlockPos(0,250,1)).is(Blocks.STONE) && far<.5,"cover");
            }
            case "miss" -> check(wings==0 && far>1 && far<=2.1 && bird.onGround(),"whiff travel "+far);
            case "manual","delayed","pair","gap" -> check(wings==2 && !burn && push<1.1 && hits==0,"pair push "+push);
            case "refill_cut" -> check(wings==1 && !burn,"interrupted second use");
            case "ceiling" -> check(wings==1 && peak<.85,"low ceiling");
            case "auto" -> check(wings>0 && hits>0,"AUTO");
            case "flight" -> check(landed && hits+wings>0,"short obstacle flight "+peak+" far "+far+" phase "+bird.getFlightPhase());
        }
        Constants.LOG.info("[scenario] fledgling {} t={} marks={} skills={} peak={} push={}",test,t,burn,bird.skillUses(),peak,push);
        next(level);
    }

    private static void next(ServerLevel level) {
        bird.discard();
        target.discard();
        ally.discard();
        wall(level,false);
        if (CASES[index].equals("flight")) for (int x=-7;x<=7;x++) for (int y=250;y<=251;y++)
            level.setBlock(new BlockPos(x,y,3),Blocks.AIR.defaultBlockState(),2);
        for (int z=0;z<=3;z++) level.setBlock(new BlockPos(0,252,z),Blocks.AIR.defaultBlockState(),2);
        level.setBlock(BlockPos.containing(original),Blocks.AIR.defaultBlockState(),2);
        if (++index<CASES.length) start(level);
        else {
            done=true;
            Constants.LOG.info("[scenario] {} fledgling_checks cases={} failures={}",failures==0 ? "PASS" : "FAIL",index,failures);
            level.getServer().halt(false);
        }
    }
}
