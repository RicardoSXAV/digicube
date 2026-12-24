package com.digicube.entity.ai;

import com.digicube.digimon.AuthoredAttacks;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.DigimonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;

/** Press an opening, take one short off-line step when threatened, then contest the ground again. */
final class FledglingBrain {
    private final DigimonEntity bird;
    private int stepUntil, nextStep, repath;
    private double side = 1;

    FledglingBrain(DigimonEntity bird) { this.bird=bird; }

    private boolean dodge(Vec3 hop,int now,int ticks) {
        nextStep=now+22;
        if (!bird.onGround() || bird.getRandom().nextFloat()>=.78F
                || !bird.level().noCollision(bird,bird.getBoundingBox().expandTowards(hop.scale(2)))
                || bird.level().noCollision(bird,bird.getBoundingBox().move(hop.x*5,-1.4,hop.z*5))) return false;
        bird.getNavigation().stop();
        bird.setDeltaMovement(hop);
        stepUntil=now+ticks;
        bird.countSkill("sidestep");
        return true;
    }

    void tick(LivingEntity foe, BooleanSupplier evade, int windUp) {
        if (bird.guidingGlide()) return;
        bird.getLookControl().setLookAt(foe,32,28);
        boolean order = bird.hasStandingOrder();
        int now = bird.tickCount;
        double distance = bird.distanceTo(foe);
        float turn = Mth.wrapDegrees(AttackGeometry.yaw(bird.position(),foe.position())-bird.yBodyRot);
        if (now<stepUntil && !order) return;
        // A discharge selects targets throughout its cone on release. Clear its far edge if
        // there is time and solid ground. From deep inside it, contest the opening instead.
        boolean locked=false;
        if (!order && foe instanceof DigimonEntity source && source.isAttacking()) {
            var incoming=AuthoredAttacks.get(source.getActiveAttack());
            if (incoming!=null && incoming.discharges() && source.attackLandsIn()>0) {
                locked=true;
                int lead=source.attackLandsIn();
                if (now>=nextStep && distance>=incoming.arc().reach()-.18*lead-1.15 && distance>3) {
                    Vec3 away=bird.position().subtract(foe.position()).multiply(1,0,1).normalize();
                    if (lead>6) {
                        Vec3 to=bird.position().add(away.scale(2.6));
                        if (bird.getNavigation().moveTo(to.x,to.y,to.z,1.32)) return;
                    } else if (lead>=3 && dodge(away.scale(.51).add(0,.205,0),now,8)) return;
                }
            }
        }
        if (!order && !locked && foe instanceof DigimonEntity caster && caster.isAttacking()
                && (caster.getActiveAttack().isRanged() || windUp>0 && distance>2.3) && distance<10) {
            int lead = caster.attackLandsIn();
            boolean shot=caster.getActiveAttack().isRanged();
            // Close obliquely during a long telegraph. Do not root the body in a breath just before release.
            if (shot && lead>2 && lead<=27 && now>=nextStep && distance>2.65) {
                if (now>=repath || bird.getNavigation().isDone()) {
                    Vec3 line=foe.position().subtract(bird.position()).multiply(1,0,1).normalize();
                    Vec3 to=bird.position().add(line.scale(distance>4.5 ? 1.75 : .12))
                            .add(line.z*side*2.1,0,-line.x*side*2.1);
                    bird.getNavigation().moveTo(to.x,to.y,to.z,1.24);
                    repath=now+5;
                }
                return;
            }
            if (now>=nextStep && lead>=0 && lead<=(shot ? 2 : 5)) {
                if (bird.onGround()) {
                    Vec3 line=foe.position().subtract(bird.position()).multiply(1,0,1).normalize();
                    side=-side;
                    double stride=shot ? 3.25 : 2.05;
                    Vec3 to=bird.position().add(-line.z*side*stride,0,line.x*side*stride).add(line.scale(shot ? 1.1 : 0));
                    Vec3 hop=to.subtract(bird.position()).normalize().scale(.56).add(0,.245,0);
                    if (dodge(hop,now,shot ? 9 : 6)) return;
                } else nextStep=now+22;
            }
        }
        if (!order && !locked && evade.getAsBoolean()) return;
        var move = bird.chooseAttack(foe);
        if (move != null && Math.abs(turn)<86 && (bird.onGround() || bird.fledglingFrame()!=null
                && bird.level().getGameTime()-bird.fledglingFrame().start()<=15)) {
            bird.startAttack(move,foe);
            if (bird.isAttacking()) {
                repath=stepUntil=0;
                return;
            }
        }
        if (move != null && Math.abs(turn)>=86) {
            bird.getNavigation().stop();
            bird.setYRot(Mth.approachDegrees(bird.getYRot(),bird.yBodyRot+turn,25));
            return;
        }
        if (distance<2.4 && !order && now>=nextStep && (windUp>0 || move==null && !bird.awaitingOrders())) {
            Vec3 away=bird.position().subtract(foe.position()).multiply(1,0,1).normalize();
            side=-side;
            Vec3 to=bird.position().add(away.scale(windUp>0 ? 1.7 : .72)).add(-away.z*side*1.6,0,away.x*side*1.6);
            nextStep=now+23;
            if (bird.getNavigation().moveTo(to.x,to.y,to.z,1.26)) {
                stepUntil=now+7;
                return;
            }
        }
        if (distance<1.4 && move==null) bird.getNavigation().stop();
        else if (now>=repath || bird.getNavigation().isDone()) {
            bird.getNavigation().moveTo(foe,bird.getLocomotion().runSpeed());
            repath=now+5;
        }
    }
}
