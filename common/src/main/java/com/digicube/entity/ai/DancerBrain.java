package com.digicube.entity.ai;

import com.digicube.digimon.CompoundAttacks;
import com.digicube.digimon.CounterAttacks;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.DigimonTactics;
import com.digicube.digimon.ExposedMark;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.DigimonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * The fighting mind of a body with a counter ({@link CounterAttacks}) and a move on an open gauge (Muchomon: Counter Slap
 * and Tropical Beak): when to take the stance, which form to strike with, and where its feet go meanwhile.
 *
 * <p><b>The stance.</b> It is only taken for a blow that is really coming. A Digimon's wind-up is read once it has shown
 * for the species' reaction time, and only when it is a blow a counter answers, reaches, and lands while the window is
 * open; a brawler pressed against this body with such a blow about to come off cooldown counts for less, and for less
 * still when it also has something no stance answers. Nobody reads a player or a monster of the game's own: their beat is
 * learnt by watching, from the swings they make close by, and a foe that keeps no beat is never danced for. What all of
 * them together promise is weighed, and even then the stance is taken only at the species' {@code counter_chance}. A foe
 * that only shoots is never danced for.
 *
 * <p><b>The strikes.</b> The form that spends the gauge is kept for when it will land: on a foe that is Exposed, impaired,
 * tripping or deep in a move of its own, to finish one, or before the gauge runs out or has been held for long; the forms
 * below keep it alive until then. With a blow about to land only the quick form is started. A foe in a stance of its own is
 * left alone until it trips.
 *
 * <p><b>The feet.</b> Between strikes it circles its foe face to face in the band of its tactics, on the side that keeps the
 * other foes behind the one it fights and away from drops and water, and goes in from the flank; a foe that has just missed
 * is gone in on at once. A shooter gets no band: it is closed in on from side to side, and stayed on. A flyer is waited for
 * at a distance instead of chased from below. A foe thrown off a ledge, into water or out of reach is not run after.
 */
public final class DancerBrain {
    /** Ticks between two looks at who is fighting this body, and how far it looks. */
    private static final int LOOK_EVERY = 5;
    private static final double LOOK = 9;
    /** What the promised blows must add up to for the stance, and ticks before the dice are rolled again after a no. */
    private static final double SURE = .6;
    private static final int THINK_AGAIN = 24;
    /** A looming blow must be this close to coming off cooldown, and the foe this near beyond the counter's reach. */
    private static final int LOOMING = 16;
    private static final double LOOMING_GAP = .8;
    /** Ticks the full gauge is kept for an opening before it is spent on whoever stands there. */
    private static final int KEEP = 70;
    /** A gauge with fewer ticks left than this is spent rather than lost. */
    private static final int LAPSING = 34;
    /** A blow due within this many ticks leaves time for the quick form only. */
    private static final int HURRY = 14;
    /** Ticks of a foe's move still to run for it to count as deep in it. */
    private static final int COMMITTED = 16;
    /** Ticks of a foe's recovery left that are worth a strike of its own. */
    private static final int RECOVERING = 7;
    /** A strike ready within this many ticks sends it in. */
    private static final int GO_IN = 5;
    /** The band kept from a foe in the air, and how long it is waited for and then gone after. */
    private static final double WAIT_MIN = 3.5, WAIT_MAX = 5.5;
    private static final int WAIT_TICKS = 240, TRY_TICKS = 80;
    private static final double CIRCLE_PACE = .85, BACK_PACE = 1.05;

    /** Development: what it does every few ticks ({@code DIGICUBE_COMBAT_TRACE}). */
    private static final boolean TRACE = Boolean.parseBoolean(System.getenv("DIGICUBE_COMBAT_TRACE"));
    private final DigimonEntity mob;
    private final FacingWalk walk;
    private final Map<UUID, Beat> beats = new HashMap<>();
    private List<LivingEntity> foes = List.of();
    private int lookAt, thinkAt, side = 1, sideUntil, fullSince = -1, pathAt, lostUntil;
    private int aloftSince = -1, aloftAt;
    private Vec3 circleGoal;
    private int circleAt;
    /** The height it last stood (or swam) at: in a jump, the floor it left. */
    private double stoodAt;
    private String doing = "";

    public DancerBrain(DigimonEntity mob) { this.mob = mob; this.walk = new FacingWalk(mob); this.stoodAt = mob.getY(); }

    public static boolean handles(DigimonEntity mob) { return CounterAttacks.of(mob.speciesAttacks()) != null; }
    public String doing() { return doing; }

    /** The rhythm of a foe whose moves cannot be read, from the swings seen: when the last came, how far apart, how evenly. */
    private static final class Beat {
        int last = Integer.MIN_VALUE / 2, seen;
        double every, spread;
        boolean swinging;
        int swing;

        void struck(int tick) {
            int since = tick - last;
            if (since < 4) return;
            last = tick;
            // a pause starts the count again: what it did before says nothing about now
            if (since > 60) { seen = 0; every = spread = 0; return; }
            if (seen++ == 0) { every = since; spread = 6; return; }
            spread = Mth.lerp(.4, spread, Math.abs(since - every));
            every = Mth.lerp(.4, every, since);
        }
    }

    /** Every tick of a fight, striking or not: who swings, and when. */
    public void watch(LivingEntity target) {
        if (mob.onGround() || mob.isInWater()) stoodAt = mob.getY();
        if (mob.tickCount >= lookAt) {
            lookAt = mob.tickCount + LOOK_EVERY;
            foes = new ArrayList<>();
            for (LivingEntity other : mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(LOOK), other -> other != mob && other.isAlive()))
                if (other == target || hostile(other)) foes.add(other);
            beats.keySet().removeIf(id -> foes.stream().noneMatch(foe -> foe.getUUID().equals(id)));
        }
        for (LivingEntity foe : foes) {
            if (foe instanceof DigimonEntity) continue;
            Beat beat = beats.computeIfAbsent(foe.getUUID(), id -> new Beat());
            boolean starts = foe.swinging && (!beat.swinging || foe.swingTime < beat.swing);
            beat.swinging = foe.swinging;
            beat.swing = foe.swingTime;
            if (starts && mob.gapTo(foe) < 4 && facing(foe)) beat.struck(mob.tickCount);
        }
    }

    private boolean hostile(LivingEntity other) {
        if (mob.isAllyOf(other) || !mob.canAttack(other)) return false;
        if (other instanceof Mob hunter) return hunter.getTarget() == mob;
        return other == mob.getLastHurtByMob() && mob.tickCount - mob.getLastHurtByMobTimestamp() < 100;
    }

    /** Whether {@code foe} looks this body's way. */
    private boolean facing(LivingEntity foe) {
        return Math.abs(Mth.wrapDegrees(AttackGeometry.yaw(foe.position(), mob.position()) - foe.getYHeadRot())) < 60;
    }

    /**
     * One tick between strikes against {@code target}; {@code dodge} runs the goal's ordinary sidestep.
     * @return whether it took the tick; false leaves it to the goal (an order, deep water, a foe it cannot get to)
     */
    public boolean tick(LivingEntity target, DigimonTactics tactics, BooleanSupplier dodge) {
        boolean took = think(target, tactics, dodge);
        if (TRACE && mob.tickCount % 5 == 0) {
            Beat beat = beats.get(target.getUUID());
            var counter = CounterAttacks.of(mob.speciesAttacks());
            com.digicube.Constants.LOG.info("[dancer-trace] {} {} {} gap={} gauge={} ready={} slap={} beat={} at={} foe={}", mob.tickCount, took ? doing : "left",
                    target.getName().getString(), String.format("%.2f", mob.gapTo(target)), mob.shownGauge(), strikeMove() == null ? "-" : mob.readyIn(strikeMove()),
                    counter == null ? "-" : mob.readyIn(counter.attack()), beat == null ? "-" : beat.seen + "/" + Math.round(beat.every) + "/" + Math.round(beat.spread) + "/" + (mob.tickCount - beat.last),
                    mob.position(), target.position());
        }
        return took;
    }

    private boolean think(LivingEntity target, DigimonTactics tactics, BooleanSupplier dodge) {
        doing = "";
        if (mob.hasStandingOrder() || mob.awaitingOrders()) return false;
        mob.getLookControl().setLookAt(target, 30, 30);
        DigimonAttack strike = strikeMove();
        if (strike == null || !mob.gaugeFull(strike)) fullSince = -1;
        else if (fullSince < 0) fullSince = mob.tickCount;
        if (mob.onGround() && !mob.isInWater() && dance(target, tactics)) { walk.clear(); doing = "dance"; return true; }
        if (dodge.getAsBoolean()) { walk.clear(); doing = "sidestep"; return true; }
        // a body that cannot swim fights on dry land: out of the water first
        if (mob.isInWater() && !mob.canSwim()) return ashore(target);
        if (mob.isInWater() || strike == null) return false;
        LivingEntity near = inTheWay(target);
        if (strikes(strike, near)) { walk.clear(); return true; }
        return step(strike, target, tactics);
    }

    private DigimonAttack strikeMove() {
        for (DigimonAttack move : mob.speciesAttacks()) {
            var compound = CompoundAttacks.get(move);
            if (compound != null && compound.gauge() != null && compound.gauge().open() && mob.aiMayUse(move)) return move;
        }
        return null;
    }

    /** The foe to strike: the target, or one that stands against this body while the target is out of its reach. */
    private LivingEntity inTheWay(LivingEntity target) {
        if (mob.gapTo(target) < 1.2) return target;
        LivingEntity best = target;
        double gap = .8;
        for (LivingEntity foe : foes) if (foe != target && foe.isAlive() && mob.canAttack(foe) && mob.gapTo(foe) < gap) { gap = mob.gapTo(foe); best = foe; }
        return best;
    }

    // --- the stance ---------------------------------------------------------------------------------------------------

    private boolean dance(LivingEntity target, DigimonTactics tactics) {
        var counter = CounterAttacks.of(mob.speciesAttacks());
        if (counter == null || !mob.aiMayUse(counter.attack()) || !mob.isAttackReady(counter.attack()) || mob.tickCount < thinkAt) return false;
        // an opening is for striking, not for waiting
        if (open(target) && mob.gapTo(target) < 3) return false;
        double miss = 1;
        LivingEntity at = null;
        double best = 0;
        for (LivingEntity foe : foes) {
            if (!foe.isAlive() || mob.gapTo(foe) > counter.attack().range() && !mob.comesAtMe(foe)) continue;
            double promise = promise(foe, counter, tactics);
            miss *= 1 - promise;
            if (promise > best) { best = promise; at = foe; }
        }
        if (1 - miss < SURE || at == null) return false;
        thinkAt = mob.tickCount + THINK_AGAIN;
        if (mob.getRandom().nextFloat() >= tactics.counterChance()) return false;
        mob.getNavigation().stop();
        mob.startAttack(counter.attack(), at);
        if (!mob.isAttacking()) return false;
        mob.countSkill("dance");
        return true;
    }

    /** How surely {@code foe} lands a blow the stance answers while its window is open, 0 to 1. */
    private double promise(LivingEntity foe, CounterAttacks.Definition counter, DigimonTactics tactics) {
        double gap = mob.gapTo(foe);
        if (ExposedMark.exposed(foe) || DigimonEntity.impaired(foe)) return 0;
        int from = counter.from() + 1, until = counter.until() - 2;
        if (!(foe instanceof DigimonEntity other)) {
            Beat beat = beats.get(foe.getUUID());
            if (beat == null || beat.seen < 2 || gap > counter.reach() || beat.spread > 9) return 0;
            double next = beat.last + beat.every - mob.tickCount;
            // overdue: it waits, or it has stopped
            if (next < -beat.every * .5) return 0;
            while (next < from) next += beat.every;
            return next <= until ? .9 - .04 * beat.spread : 0;
        }
        if (other.countering() || other.stumbling()) return 0;
        int busy = 0;
        if (other.isAttacking()) {
            DigimonAttack blow = other.getActiveAttack();
            int lands = other.attackLandsIn();
            if (lands > 0) {
                if (!CounterAttacks.answers(blow) || other.currentAttackTick() < tactics.reactionTicks()) return 0;
                double reach = blow.range() + (mob.getBbWidth() + other.getBbWidth()) * .5;
                return lands >= from && lands <= until && mob.distanceToSqr(other) <= reach * reach && facing(other) ? .95 : 0;
            }
            busy = blow == null ? 0 : Math.max(0, blow.durationTicks() - other.currentAttackTick());
            // still getting over what it threw: time to strike, not to wait
            if (busy > RECOVERING) return 0;
        }
        // Nothing thrown yet: a brawler against this body, its blow nearly back.
        if (other.getTarget() != mob || !facing(other)) return 0;
        int blow = Integer.MAX_VALUE, else_ = Integer.MAX_VALUE;
        for (DigimonAttack move : other.speciesAttacks()) {
            int ready = Math.max(busy, other.readyIn(move));
            DigimonAttack answered = answerable(move);
            // one that dashes comes from as far as it reaches; the others from beside this body
            if (answered != null && gap <= Math.max(.5, answered.range()) && gap <= (dashes(answered) ? counter.attack().range() : counter.reach() + LOOMING_GAP)) blow = Math.min(blow, ready + answered.hitTick());
            else if (answered == null && move.kind() != DigimonAttack.Kind.COUNTER) else_ = Math.min(else_, ready);
        }
        if (blow > LOOMING + from || blow < from) {
            // ready this moment: it comes within its own few ticks, and the window takes as long to open
            if (blow == Integer.MAX_VALUE || blow > until - 8) return 0;
        }
        return else_ <= blow ? .4 : .72;
    }

    /** Whether {@code blow} carries its body in with it. */
    private static boolean dashes(DigimonAttack blow) {
        return com.digicube.entity.AttackTravelSync.drivesRoot(blow) || com.digicube.digimon.PounceAttacks.handles(blow);
    }

    /** The blow of {@code move} a counter answers (a compound's, any of its forms), or null. */
    private static DigimonAttack answerable(DigimonAttack move) {
        if (CounterAttacks.answers(move)) return move;
        var compound = CompoundAttacks.get(move);
        if (compound != null) for (var form : compound.forms()) if (CounterAttacks.answers(form.attack())) return form.attack();
        return null;
    }

    /** Whether {@code foe} has any blow a counter answers: one that has none only shoots. */
    private static boolean brawls(LivingEntity foe) {
        return !(foe instanceof DigimonEntity other) || other.speciesAttacks().stream().anyMatch(move -> answerable(move) != null);
    }

    // --- the strikes --------------------------------------------------------------------------------------------------

    private boolean strikes(DigimonAttack move, LivingEntity foe) {
        if (!mob.isAttackReady(move) || foe instanceof DigimonEntity other && other.countering()) return false;
        // a body still flying from the slap is not there when the beak comes down
        if (!foe.onGround() && !foe.isInWater() && Mth.square(foe.getX() - foe.xo) + Mth.square(foe.getZ() - foe.zo) > .02) return false;
        boolean full = mob.gaugeFull(move);
        int due = blowDueIn(foe);
        boolean hurry = due <= HURRY;
        boolean cast;
        if (full && spend(move, foe, due)) {
            cast = mob.castCompound(move, foe, form -> form.spend() && lands(form, foe));
            if (cast) { mob.countSkill(ExposedMark.exposed(foe) ? "drop_exposed" : "drop"); doing = "drop"; return true; }
        }
        cast = mob.castCompound(move, foe, form -> !form.spend() && (!hurry || form.minGauge() <= 0) && lands(form, foe))
                || hurry && mob.castCompound(move, foe, form -> !form.spend() && lands(form, foe));
        if (cast) doing = "peck";
        return cast;
    }

    /** Whether the form's first peck reaches {@code foe} from here, not only a later one of it, the way it is backing off counted. */
    private boolean lands(CompoundAttacks.Form form, LivingEntity foe) {
        double drift = Math.max(0, fleeing(foe)) * form.attack().hitTick();
        return mob.gapTo(foe) + drift <= com.digicube.entity.AuthoredVolumeAttack.firstReach(mob, form.attack()) - .05;
    }

    /** Blocks {@code foe} moved away from this body over the last tick; negative when it came nearer. */
    private double fleeing(LivingEntity foe) {
        Vec3 away = foe.position().subtract(mob.position()).multiply(1, 0, 1);
        return away.lengthSqr() < 1.0E-6 ? 0 : moved(foe).dot(away.normalize());
    }

    /** Where {@code foe} went over the last tick, on the level. */
    private static Vec3 moved(LivingEntity foe) { return new Vec3(foe.getX() - foe.xo, 0, foe.getZ() - foe.zo); }

    /** Whether the full gauge is spent on {@code foe} now, whose own blow is {@code due}. */
    private boolean spend(DigimonAttack move, LivingEntity foe, int due) {
        var form = CompoundAttacks.get(move).forms().stream().filter(CompoundAttacks.Form::spend).findFirst().orElse(null);
        if (form == null) return false;
        // the long form is not started under somebody else's blow
        for (LivingEntity other : foes) if (other != foe && mob.gapTo(other) < 2.5 && blowDueIn(other) <= form.attack().hitTick() + 8) return mob.gaugeLapsesIn(move) < LAPSING;
        if (foe.getHealth() <= mob.expectedDamage(form.attack(), foe)) return true;
        // a blow coming would knock it out of the long strike
        if (due <= form.attack().hitTick() + 24) return mob.gaugeLapsesIn(move) < LAPSING;
        return open(foe) || mob.gaugeLapsesIn(move) < LAPSING
                || fullSince >= 0 && mob.tickCount - fullSince > KEEP;
    }

    /** A foe that cannot get away from a long strike: Exposed, impaired, tripping, or with a while of its own move to run. */
    private boolean open(LivingEntity foe) {
        if (ExposedMark.exposed(foe) || DigimonEntity.impaired(foe)) return true;
        if (!(foe instanceof DigimonEntity other)) return false;
        if (other.stumbling()) return true;
        DigimonAttack move = other.getActiveAttack();
        return move != null && other.isAttacking() && other.attackLandsIn() <= 0 && !other.countering()
                && move.durationTicks() - other.currentAttackTick() >= COMMITTED;
    }

    /** Ticks until a blow of {@code foe}'s under way lands on this body, or is due by the beat it keeps; MAX_VALUE for none in sight. */
    private int blowDueIn(LivingEntity foe) {
        if (foe instanceof DigimonEntity other) {
            if (!other.isAttacking() || other.getTarget() != mob) return Integer.MAX_VALUE;
            int lands = other.attackLandsIn();
            return lands > 0 ? lands : Integer.MAX_VALUE;
        }
        Beat beat = beats.get(foe.getUUID());
        if (beat == null || beat.seen < 2) return Integer.MAX_VALUE;
        int next = (int) (beat.last + beat.every - mob.tickCount);
        return next >= 0 ? next : Integer.MAX_VALUE;
    }

    // --- the feet -----------------------------------------------------------------------------------------------------

    private boolean step(DigimonAttack strike, LivingEntity target, DigimonTactics tactics) {
        // from the floor, not the height of a jump: else this and the goal change places in mid-air, and one stops the jump the other began
        double rise = Math.abs(target.getY() - stoodAt);
        double distance = mob.position().subtract(target.position()).horizontalDistance();
        double speed = tactics.fightSpeed() > 0 ? tactics.fightSpeed() : mob.getLocomotion().runSpeed();
        float yaw = AttackGeometry.yaw(mob.position(), target.position());
        double reach = (mob.getBbWidth() + target.getBbWidth()) * .5;
        if (aloft(target)) {
            circle(target, distance, WAIT_MIN + reach, WAIT_MAX + reach, yaw);
            doing = "wait for it";
            return true;
        }
        // a foe in water this body cannot swim in is waited for on the bank, never followed in
        if (!mob.canSwim() && target.isInWater() && !safe(target.position())) return bank(target, yaw);
        // up or down a step and beyond, the goal's own stances know the way
        if (rise > .6) return false;
        boolean waits = target instanceof DigimonEntity other && other.countering();
        boolean goIn = !waits && (mob.readyIn(strike) <= GO_IN || open(target));
        boolean brawler = brawls(target);
        if (distance > Math.max(tactics.holdMax(), 1) + reach + 1.5) return approach(target, distance, speed, brawler);
        if (goIn) {
            // From the flank, where it looks our way: round it as far as the walk in allows.
            Vec3 from = mob.position().subtract(target.position()).multiply(1, 0, 1);
            if (from.lengthSqr() < 1.0E-4) from = Vec3.directionFromRotation(0, mob.getYRot() + 180);
            float off = Mth.wrapDegrees(AttackGeometry.yaw(target.position(), mob.position()) - target.getYRot());
            double round = open(target) || Math.abs(off) > 100 ? 0 : 38 * (Math.abs(off) < 8 ? side : Math.signum(off));
            // after one that backs off, where it will be by the time this body gets there
            Vec3 lead = fleeing(target) > .02 ? moved(target).scale(Math.min(10, distance / Math.max(.1, speed * .2))) : Vec3.ZERO;
            Vec3 spot = target.position().add(lead).add(from.normalize().yRot((float) Math.toRadians(-round)).scale(reach + .25));
            doing = "go in";
            if (!safe(spot)) spot = target.position().add(from.normalize().scale(reach + .25));
            // the straight way in may lead a block down, or the body would stand still before a dip; a flank or a circle is not worth the climb back
            if (!safe(spot, true)) { walk.halt(yaw); return true; }
            if (!walk.to(spot, speed, yaw)) walk.halt(yaw);
            return true;
        }
        double min = brawler || waits ? tactics.holdMin() + reach : reach + .2, max = brawler || waits ? tactics.holdMax() + reach : reach + 1;
        circle(target, distance, min, max, yaw);
        return true;
    }

    /**
     * Whether {@code foe} stays in the air over this body's reach. One that flies is not run after from below, which only
     * drives it on: this body keeps its distance, slips its shots and lets it come down; for a while, then it tries its way.
     */
    private boolean aloft(LivingEntity foe) {
        boolean up = foe.getY() - mob.getY() > .6 && !foe.onGround() && !foe.isInWater() && !foe.onClimbable();
        if (!up) { if (mob.tickCount - aloftAt > 20) aloftSince = -1; return false; }
        aloftAt = mob.tickCount;
        if (aloftSince < 0) aloftSince = mob.tickCount;
        int since = mob.tickCount - aloftSince;
        return since > 10 && since % (WAIT_TICKS + TRY_TICKS) < WAIT_TICKS;
    }

    /** Closes in from afar; on a shooter from side to side, so a straight shot needs a lead. */
    private boolean approach(LivingEntity target, double distance, double speed, boolean brawler) {
        doing = "approach";
        walk.clear();
        if (mob.tickCount < lostUntil) return false;
        if (mob.tickCount < pathAt && !mob.getNavigation().isDone()) return true;
        pathAt = mob.tickCount + (brawler ? 8 : 12);
        Vec3 to = target.position();
        if (!brawler && distance > 4) {
            side = -side;
            Vec3 line = to.subtract(mob.position()).multiply(1, 0, 1).normalize();
            Vec3 aside = mob.position().add(line.scale(Math.min(4, distance - 2))).add(new Vec3(-line.z, 0, line.x).scale(side * 1.8));
            var path = safe(aside) ? mob.getNavigation().createPath(aside.x, aside.y, aside.z, 0) : null;
            if (path != null && path.canReach() && mob.getNavigation().moveTo(path, speed)) return true;
        }
        var path = mob.getNavigation().createPath(target, 0);
        if (path != null && path.canReach() && mob.getNavigation().moveTo(path, speed)) return true;
        // No way there (thrown over a ledge, across water): the goal's own stances, or none; it looks again in a while.
        lostUntil = mob.tickCount + 20;
        return false;
    }

    private void circle(LivingEntity target, double distance, double min, double max, float yaw) {
        doing = "circle";
        Vec3 away = mob.position().subtract(target.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1.0E-4) away = Vec3.directionFromRotation(0, mob.getYRot() + 180);
        away = away.normalize();
        if (mob.tickCount >= sideUntil) {
            sideUntil = mob.tickCount + 30 + mob.getRandom().nextInt(30);
            side = others(target, away);
            circleGoal = null;
        }
        if (circleGoal == null || mob.tickCount >= circleAt) {
            circleAt = mob.tickCount + 7;
            double drift = distance < min ? min - distance + .6 : distance > max ? max - distance - .3 : ((min + max) * .5 - distance) * .4;
            for (int attempt = 0; attempt < 3; attempt++) {
                double aside = attempt == 2 ? 0 : 2;
                circleGoal = mob.position().add(new Vec3(-away.z, 0, away.x).scale(side * aside)).add(away.scale(drift));
                if (safe(circleGoal)) break;
                side = -side;
                circleGoal = null;
            }
        }
        if (circleGoal == null || !walk.to(circleGoal, distance < min ? BACK_PACE : CIRCLE_PACE, yaw)) {
            if (circleGoal != null) side = -side;
            circleGoal = null;
            walk.halt(yaw);
        }
    }

    /** The way round that leaves the other foes behind the target: either, when there are none. */
    private int others(LivingEntity target, Vec3 away) {
        Vec3 left = mob.position().add(new Vec3(-away.z, 0, away.x).scale(2)), right = mob.position().add(new Vec3(away.z, 0, -away.x).scale(2));
        double toLeft = Double.MAX_VALUE, toRight = Double.MAX_VALUE;
        for (LivingEntity foe : foes) if (foe != target) {
            toLeft = Math.min(toLeft, foe.position().distanceToSqr(left));
            toRight = Math.min(toRight, foe.position().distanceToSqr(right));
        }
        return toLeft == toRight ? mob.getRandom().nextBoolean() ? 1 : -1 : toLeft > toRight ? 1 : -1;
    }

    /** On the bank nearest {@code target} in the water: the last dry spot on the way to it, faced to it. */
    private boolean bank(LivingEntity target, float yaw) {
        doing = "bank";
        Vec3 line = target.position().subtract(mob.position()).multiply(1, 0, 1);
        double length = line.length();
        Vec3 dry = mob.position();
        for (double d = .5; d < length; d += .5) {
            Vec3 at = mob.position().add(line.scale(d / length));
            if (!safe(at)) break;
            dry = at;
        }
        // short of the edge by half a body, so a step aside does not go over it
        Vec3 spot = dry.subtract(line.scale(Math.min(dry.distanceTo(mob.position()), mob.getBbWidth() * .5) / Math.max(1.0E-4, length)));
        if (spot.distanceToSqr(mob.position()) < .09 || !walk.to(spot, CIRCLE_PACE, yaw)) walk.halt(yaw);
        return true;
    }

    /** In water it cannot swim in: to the nearest dry floor within reach, else left to the goal. */
    private boolean ashore(LivingEntity target) {
        doing = "ashore";
        Vec3 best = null;
        for (int r = 1; r <= 8 && best == null; r++)
            for (int a = 0; a < 16; a++) {
                Vec3 at = mob.position().add(Vec3.directionFromRotation(0, a * 22.5F).scale(r));
                if (safe(at) && (best == null || at.distanceToSqr(target.position()) < best.distanceToSqr(target.position()))) best = at;
            }
        if (best == null) return false;
        if (!walk.to(best, mob.getLocomotion().runSpeed(), AttackGeometry.yaw(mob.position(), best))) return false;
        return true;
    }

    /** Dry floor under {@code spot}, level with this body's own or a block above it. */
    private boolean safe(Vec3 spot) { return safe(spot, false); }

    /** As {@link #safe(Vec3)}, or, with {@code dip}, a block below. */
    private boolean safe(Vec3 spot, boolean dip) {
        var level = mob.level();
        for (double y = mob.getY() + .6; y > mob.getY() - (dip ? 1.5 : 1); y -= .5) {
            var at = net.minecraft.core.BlockPos.containing(spot.x, y, spot.z);
            var state = level.getBlockState(at);
            if (!state.getFluidState().isEmpty()) return false;
            if (!state.getCollisionShape(level, at).isEmpty()) return true;
        }
        return false;
    }
}
