package com.digicube.entity.ai;

import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.RushAttacks;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.WindCombat;
import com.digicube.entity.WindPath;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Finite passes. Choose an exit before committing the wings and re-evaluate the actual plume as it comes around. */
final class WindBrain {
    private final DigimonEntity body;
    private final WindCombat wind;
    private final DigimonAttack shot, storm;
    private Vec3 run, exit;
    private LivingEntity quarry;
    private int until, routeAt, nextSearch, side, responded = -1000, avoidUntil, assess;
    private boolean sweep, leaps, rushes;
    private Vec3 slip;
    private boolean curling;
    private List<LivingEntity> neighbors = List.of();

    WindBrain(DigimonEntity body) {
        this.body = body;
        wind = body.windCombat();
        shot = move(DigimonAttack.Kind.WIND_NEEDLES);
        storm = move(DigimonAttack.Kind.WIND_TRAIL);
        side = body.getRandom().nextBoolean() ? 1 : -1;
    }

    private DigimonAttack move(DigimonAttack.Kind kind) {
        return body.speciesAttacks().stream().filter(m -> m.kind()==kind).findFirst().orElse(null);
    }

    private boolean ready(DigimonAttack move) {
        return body.aiMayUse(move) && body.isAttackReady(move) && body.flightReserve().charge() >= WindCombat.cost(body,move);
    }

    private static Vec3 flat(Vec3 v) { return new Vec3(v.x,0,v.z); }
    private Vec3 across(Vec3 line) { return new Vec3(-line.z*side,0,line.x*side); }

    void tick(LivingEntity target) {
        if (!body.isFlyingMovement()) return;
        int now = body.tickCount;
        if (target!=quarry || now >= nextSearch) {
            neighbors = body.level().getEntitiesOfClass(LivingEntity.class,body.getBoundingBox().inflate(13,6,13),
                    e -> e!=body && e!=target && e.isAlive() && (body.isAllyOf(e) || body.fightsWith(e)));
            nextSearch = now+7;
        }
        if (target!=quarry) {
            quarry = target;
            leaps = target instanceof DigimonEntity foe && foe.speciesAttacks().stream().anyMatch(m -> m.kind()==DigimonAttack.Kind.POUNCE);
            rushes = target instanceof DigimonEntity foe && foe.speciesAttacks().stream().anyMatch(RushAttacks::handles);
            responded = -1000;
            avoidUntil = 0;
            assess = now+body.tactics().reactionTicks();
            sweep = body.getRandom().nextBoolean();
            run = null;
            until = 0;
        }
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 at = body.position();
        Vec3 ahead = Vec3.directionFromRotation(0,body.getYRot());
        Vec3 lead = wind.predict(target,Math.clamp(body.tactics().leadTicks()+3,5,12));
        // Do not aim the whole pass behind us when a closing enemy's forecast crosses the saddle.
        Vec3 direct = flat(center.subtract(at));
        if (direct.dot(flat(lead.subtract(at)))<=0) lead = center;
        Vec3 line = flat(lead.subtract(at));
        double d = line.length();
        line = d < .1 ? ahead : line.normalize();
        double alignment = ahead.dot(line);
        double height = Math.max(target.getY()+Math.min(2.25,target.getBbHeight()*.37+.78),center.y-.15);
        if (target instanceof DigimonEntity other && other.isFlyingMovement()) height = center.y-.6;
        var opponent = target instanceof DigimonEntity foe ? foe : null;
        boolean high = (leaps || rushes) && opponent!=null && !opponent.isFlyingMovement();
        var incoming = opponent==null ? null : opponent.getActiveAttack();
        boolean jet = incoming!=null && incoming.fuel()!=null;
        if (high || jet) {
            // Approach a ground interceptor from above its shoulders, unless the ceiling forbids it.
            double above = target.getY()+Math.clamp(target.getBbHeight()+(leaps ? 2.35 : .85),jet ? 3.6 : 2.65,5);
            if (room(new Vec3(lead.x,above,lead.z))) height = above;
            else high = false;
        }
        boolean intercept = high || jet;
        Vec3 approach = new Vec3(lead.x,height,lead.z);
        boolean clear = open(at.add(0,.8,0),center);
        Vec3 forecast = wind.predictedExit(target);
        Vec3 firedFrom = at.add(body.getDeltaMovement().scale(6)).add(0,.8,0);
        double reach = firedFrom.distanceTo(lead);
        boolean close = at.add(0,.8,0).distanceTo(center) < (intercept ? 5.05 : 4.4);
        boolean closing = target.getDeltaMovement().dot(line)<-.13 || d<4 && target instanceof DigimonEntity e && e.isAttacking();
        boolean pressured = close && (body.hurtTime > 0 || target instanceof DigimonEntity e && e.isAttacking());
        boolean behind = ahead.dot(direct.normalize()) < -.45 && direct.length()>2.5 && direct.length()<8
                && target.getDeltaMovement().dot(ahead) > .04;
        boolean locked = wind.recovery()>0;
        boolean brace = false;
        if (incoming!=null && !wind.active() && !body.hasStandingOrder()) {
            int elapsed = opponent.currentAttackTick();
            int starts = now-elapsed;
            int remaining = incoming.hitTick()-elapsed;
            // A launcher can still traverse before release. Cross its fixed line as the shot leaves.
            boolean ranged = incoming.isRanged() && clear && direct.length()<incoming.range()+2;
            // An area strike needs time to leave the footprint. A lateral roll is less reliable there.
            boolean lineShot = ranged && incoming.kind()!=DigimonAttack.Kind.BOX_BURST;
            // A flyer can follow the climb and redirect a pounce. Save the roll until it closes.
            boolean leap = high && !opponent.canFly() && incoming.kind()==DigimonAttack.Kind.POUNCE && direct.length()<6;
            boolean imminent = remaining>=-1 && remaining<=(lineShot && !jet ? 0 : 3);
            // A ground burst commits to a spot. Keep crossing it instead of waiting on its line.
            brace = !jet && lineShot && starts>responded+2 && remaining>=-1;
            if (starts>responded+2 && elapsed>=body.tactics().reactionTicks() && imminent
                    && (!jet || direct.length()<6) && (ranged || leap || d<3.6 && reach<3.6)) {
                responded = starts;
                if (body.getRandom().nextFloat()<body.tactics().dodgeChance()*(lineShot || leap ? 1.7 : .75)
                        && (body.evadeOnWing(side) || body.evadeOnWing(-side))) {
                    Vec3 sideways = new Vec3(line.z,0,-line.x).scale(body.lastRollSide());
                    slip = at.add(sideways.scale(5)).add(line.scale(jet ? 3 : .35)).add(0,Math.max(0,height-at.y),0);
                    avoidUntil = now + (jet ? 5 : 7);
                }
            }
        }
        if (now<avoidUntil && slip!=null) {
            steer(slip,.57,center);
            return;
        }
        if ((brace || now<assess) && !body.hasStandingOrder() && !locked) {
            if (behind && ready(storm)) steer(at.add(ahead.scale(3)),.19,at.add(ahead.scale(4)));
            else if (jet) steer(approach,.6,center);
            else if (brace && high && leaps) steer(at.add(0,1.35,0),.22,center);
            else if (brace && high) steer(at.add(across(line).scale(5)).add(0,.5,0),.42,center);
            else steer(approach.add(across(line).scale(4.4)),.47,center);
            return;
        }
        if (wind.drawing()<0 && !locked && clear && ready(storm) && d < 9.5 && Math.abs(height-at.y)<2.7) {
            // A trunk or canopy between the tail and the approach would cut the line as soon as the
            // shoulders turn. Finish passing the obstruction and use the short frontal form there.
            Vec3 shoulder = at.add(0,.75,0);
            Vec3 wake = shoulder.subtract(ahead.scale(7));
            boolean narrow = !open(shoulder,wake) || !open(shoulder,wake.add(across(line).scale(2.5)))
                    || !open(shoulder,wake.subtract(across(line).scale(2.5)));
            boolean confined = narrow || !room(approach.add(line.scale(3))) || !room(approach.add(across(line).scale(2.6)))
                    && !room(approach.subtract(across(line).scale(2.6)));
            if (close && !behind && alignment>-.15 && (intercept || pressured || confined || closing || d < 2.25)) {
                if (wind.begin(storm,target)) {
                    body.countSkill("storm_tap");
                    wind.release();
                    until = now;
                }
            } else if ((alignment > .42 || behind) && !confined && (d>3.2 || behind)
                    && (behind || !neighbors.isEmpty() || !intercept && !closing
                        && (sweep && !pressured || !ready(shot) && d>5))) {
                if (wind.begin(storm,target)) plan(approach,behind ? direct.normalize().scale(-1) : line,behind);
            }
        }
        boolean drawing = wind.drawing() >= 0;
        if (drawing && wind.drawing()==1) sweep = !sweep;
        if (drawing && run!=null && wind.drawing()>=WindCombat.STREAM) {
            int score = score(wind.path(),target);
            boolean lineUp = score>1 || neighbors.isEmpty() || wind.path().length()>12 || wind.drawing()>30;
            if (score > 0 && (wind.drawing()>=14 || pressured) && (lineUp || pressured)) {
                wind.release();
                body.countSkill("storm_intercept");
            } else if (wind.drawing()>32 && (wind.path().length()<2.5 || !clear || wind.drawing()>46)) {
                // A missed pass gets one alignment correction, then reset instead of circling in a blind spot.
                wind.release();
                body.countSkill("storm_reset");
            }
        }
        boolean holdingShot = body.windFrame()!=null && body.windFrame().pose().needle()>=0
                && body.windFrame().pose().needle()<shot.hitTick();
        if (clear && ready(shot) && (alignment>.2 || d<2.5 || forecast!=null) && reach<(intercept ? 5.3 : 4.85)
                && (reach>1.7 || close) && Math.abs(at.y-height)<2.5) {
            boolean herd = drawing && (curling || score(wind.path(),target)==0);
            if ((forecast!=null || herd || !drawing || pressured || d<4.5)
                    && (wind.drawing()!=0 || pressured) && wind.begin(shot,target)) {
                holdingShot = true;
                body.countSkill(forecast!=null ? "exit_shot" : drawing ? "crosswind" : "swoop");
            }
        }
        Vec3 to;
        double pace;
        if (locked || forecast!=null || holdingShot && !drawing) {
            if (intercept) {
                // A short pass over the near shoulder keeps the wings clear of a charge or tracking jet.
                to = approach.subtract(line.scale(jet ? .35 : 1.4)).add(across(line).scale(jet ? .9 : 1.1));
                pace = .28;
            } else {
                boolean back = holdingShot && closing;
                to = approach.subtract(line.scale(back ? 3.9 : 2.55)).add(across(line).scale(pressured ? 1.2 : .3));
                pace = back ? .39 : .16;
            }
            until = now;
        } else if (drawing && run!=null && now < until) {
            double flown = flat(at.subtract(approach)).dot(run);
            // Round the far shoulder after crossing. The tail cuts the corner several ticks later.
            if (wind.drawing()>=30 && score(wind.path(),target)==0) {
                to = approach.add(line.scale(4));
                pace = .46;
            } else if (curling && flown > .4) {
                Vec3 radial = flat(at.subtract(approach)).normalize();
                to = approach.add(radial.scale(2.45)).add(across(radial).scale(3.3));
                pace = .35;
            } else {
                to = flown < -1 ? approach.add(run.scale(4)) : exit;
                pace = flown > 4 ? .28 : .49;
            }
        } else if (intercept && clear && (ready(shot) || ready(storm) || jet)) {
            // Turn around the source while it can track us. Widen the arc after the counter.
            boolean turn = jet && direct.length()<3;
            to = turn ? approach.add(across(line).scale(ready(shot) ? .8 : 1.7)) : approach;
            pace = turn ? .27 : jet ? .62 : .49;
        } else if (high && leaps && clear && !body.awaitingOrders()) {
            // Leave a leaper's approach between attacks. Keep the target in sight for the next wind-up.
            to = approach.subtract(line.scale(4)).add(across(line).scale(4)).add(0,1.25,0);
            pace = .44;
        } else if (!clear || d>5.6 || Math.abs(height-at.y)>2.5) {
            to = approach;
            pace = d>8 ? .54 : .37;
        } else if (ready(shot) || ready(storm) || body.awaitingOrders()) {
            to = approach.subtract(line.scale(3.15));
            pace = closing ? .42 : .28;
        } else {
            // A short, straight reset, then turn to line up a fresh pass.
            if (now>=until || exit==null) {
                side = -side;
                exit = approach.subtract(line.scale(3.75)).add(across(line).scale(4.4));
                until = now+26;
            }
            to = exit;
            pace = .31;
        }
        steer(to,pace,center);
    }

    private void plan(Vec3 aim, Vec3 direction, boolean chased) {
        int group = 0;
        Vec3 mean = Vec3.ZERO;
        for (var e : neighbors) if (!body.isAllyOf(e) && e.position().distanceToSqr(aim)<36) {
            mean = mean.add(flat(e.position().subtract(aim)));
            group++;
        }
        if (group>0 && mean.lengthSqr()>.1 && !chased) direction = direction.lerp(mean.normalize(),.3).normalize();
        run = direction;
        if (across(run).dot(quarry.getDeltaMovement()) < 0) side = -side;
        if (!safeExit(aim.add(across(run).scale(3.2)))) side = -side;
        curling = !chased && group==0 && safeExit(aim.add(across(run).scale(3.2)))
                && (quarry.getDeltaMovement().horizontalDistance()>.12 || body.getRandom().nextFloat()<.57F);
        exit = aim.add(run.scale(chased ? 11 : 7.5));
        if (!safeExit(exit)) exit = aim.add(run.scale(3)).add(across(run).scale(2));
        until = body.tickCount+WindCombat.DRAW;
        body.countSkill(chased ? "tail_guard" : group>0 ? "line_sweep" : curling ? "crescent" : "flyby");
    }

    private int score(WindPath path, LivingEntity target) {
        if (path.empty()) return 0;
        int total = near(path,target) ? 1 : 0;
        for (var other : neighbors) if (!body.isAllyOf(other) && near(path,other)) total++;
        return total;
    }

    private boolean near(WindPath path, LivingEntity target) {
        Vec3 expected = target.getBoundingBox().getCenter().add(target.getDeltaMovement().scale(5));
        for (double s=path.length(); s>=0; s-=.55) {
            Vec3 p = path.at(s);
            Vec3 diff = p.subtract(expected);
            if (Math.abs(diff.y)<1.4+target.getBbHeight()*.5 && diff.horizontalDistance()<1.65+target.getBbWidth()*.5
                    && open(p,expected)) return true;
        }
        return false;
    }

    private boolean safeExit(Vec3 to) {
        for (var e : neighbors) if (body.isAllyOf(e) && to.distanceToSqr(e.position())<5) return false;
        return room(to);
    }

    private boolean open(Vec3 from, Vec3 to) {
        return body.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,body))
                .getType()==HitResult.Type.MISS;
    }

    private boolean room(Vec3 to) {
        return body.level().noCollision(body,body.getBoundingBox().move(to.subtract(body.position())));
    }

    private void steer(Vec3 to, double pace, Vec3 face) {
        var nav = body.getNavigation();
        var control = body.getMoveControl();
        var at = body.position();
        double over = AloftNavigation.heightOver(body,to);
        to = to.add(0,Math.max(0,(body.windFrame()!=null ? 1.37 : 1.88)-over),0);
        double speed = body.modifierForPace(pace);
        Vec3 delta = to.subtract(at);
        if (!room(to) || !open(at.add(0,.8,0),to.add(0,.8,0))
                || !body.level().noCollision(body,body.getBoundingBox().expandTowards(delta.normalize().scale(Math.min(1.2,delta.length()))))) {
            if (body.tickCount >= routeAt) {
                routeAt = body.tickCount+9;
                if (!nav.moveTo(to.x,to.y,to.z,speed)) {
                    Vec3 bypass = at.add(across(flat(delta).normalize()).scale(2.2)).add(0,1,0);
                    if (room(bypass)) control.setWantedPosition(bypass.x,bypass.y,bypass.z,speed);
                    else side = -side;
                }
            }
        } else {
            nav.stop();
            control.setWantedPosition(to.x,to.y,to.z,speed);
        }
        if (control instanceof AloftMoveControl aloft) aloft.face(face);
        body.getLookControl().setLookAt(quarry,30,30);
    }
}
