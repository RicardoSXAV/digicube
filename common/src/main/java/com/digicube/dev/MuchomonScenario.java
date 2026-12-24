package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.CompoundAttacks;
import com.digicube.digimon.CounterAttacks;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.ExposedMark;
import com.digicube.digimon.FlowerHabits;
import com.digicube.entity.DigimonEntity;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Muchomon on the real clock ({@code muchomon_checks}): each form of Tropical Beak lands its pecks on bodies of three sizes
 * from eight headings and fills, spends and loses the gauge as it should; Counter Slap turns away the close blows of the
 * other Rookies and of vanilla's monsters, throws them and leaves them Exposed, lets shots through, and trips when nobody
 * strikes; his own fighting mind never dances for a body that only shoots; and the flower habit takes a wild flower and
 * leaves every other alone.
 */
final class MuchomonScenario {
    private static final Vec3 ORIGIN = new Vec3(.5, CombatScenario.FLOOR_Y, .5);
    private static final AABB ARENA = new AABB(-24, 290, -24, 24, 316, 24);
    /** Far from the arena, out of every forced chunk: where a chunk is unloaded and read back. */

    /** One check: set up on its tick 0, asked every tick until it says how it went. */
    private interface Check { void start(ServerLevel level); Boolean tick(ServerLevel level, int tick); default String report() { return ""; } }
    private record Named(String name, Check check) {}

    private static final List<Named> CHECKS = new ArrayList<>();
    private static int index = -1, ticks, failed;
    /** Ticks of sprint each check is given: the longest, a hundred fights of two minutes, may take 240000. */
    private static final int SPRINT = 300000;
    private static boolean done;

    private MuchomonScenario() {}

    static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (index < 0) {
                for (int x = -2; x <= 1; x++) for (int z = -2; z <= 1; z++) level.setChunkForced(x, z, true);
                CombatScenario.build(level, "flat");
                level.getServer().tickRateManager().requestGameToSprint(SPRINT);
                list();
                // DIGICUBE_MUCHOMON_ONLY=<words, comma between>: only the checks whose names hold one of them
                String only = System.getenv("DIGICUBE_MUCHOMON_ONLY");
                if (only != null && !only.isBlank()) CHECKS.removeIf(c -> java.util.Arrays.stream(only.split(",")).noneMatch(w -> c.name.contains(w.trim())));
                index = 0;
                ticks = -40;
                return;
            }
            // the arena's chunks first come to tick their entities
            if (ticks < 0) { if (++ticks == 0) { index = -1; next(level); } return; }
            var named = CHECKS.get(index);
            // Without its sprint the run would go on at twenty ticks a second, and stand still once the empty server pauses.
            if (!level.getServer().tickRateManager().isSprinting()) {
                Constants.LOG.error("[muchomon] FAIL {}: it outlived its {} ticks of sprint, and nothing after it was run", named.name, SPRINT);
                failed += CHECKS.size() - index;
                finish(level);
                return;
            }
            Boolean verdict = named.check.tick(level, ++ticks);
            if (verdict == null) return;
            if (!verdict) failed++;
            Constants.LOG.info("[muchomon] {} {}{}", verdict ? "PASS" : "FAIL", named.name, named.check.report().isEmpty() ? "" : ": " + named.check.report());
            next(level);
        } catch (RuntimeException | AssertionError e) {
            failed++;
            Constants.LOG.error("[muchomon] aborted at {}", index < 0 ? "start" : CHECKS.get(index).name, e);
            next(level);
        }
    }

    private static void next(ServerLevel level) {
        level.getEntities((Entity) null, ARENA).forEach(Entity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(-16, CombatScenario.FLOOR_Y, -16, 15, CombatScenario.FLOOR_Y, 15))
            if (level.getBlockState(pos).is(net.minecraft.tags.BlockTags.SMALL_FLOWERS) || level.getBlockState(pos).is(Blocks.GLASS)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        ticks = 0;
        if (++index == CHECKS.size()) { finish(level); return; }
        level.getServer().tickRateManager().requestGameToSprint(SPRINT);
        CHECKS.get(index).check.start(level);
    }

    private static void finish(ServerLevel level) {
        done = true;
        Constants.LOG.info("[scenario] {} muchomon_checks passed={} failed={} total={}", failed == 0 ? "PASS" : "FAIL", CHECKS.size() - failed, failed, CHECKS.size());
        level.getServer().halt(false);
    }

    // --- bodies -------------------------------------------------------------------------------------------------------

    private static DigimonEntity body(ServerLevel level, String species, Vec3 at, float yaw, boolean still) {
        var body = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id(species)), 20, at);
        sturdy(body);
        body.setNoAi(still);
        body.setYRot(yaw);
        body.yBodyRot = body.yHeadRot = yaw;
        return body;
    }

    private static void sturdy(LivingEntity body) {
        body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        body.setHealth(body.getMaxHealth());
    }

    private static DigimonAttack move(DigimonEntity body, String name) {
        return CompoundAttacks.castables(body.speciesAttacks()).stream().filter(a -> a.id().getPath().equals(name)).findFirst().orElseThrow();
    }

    private static Vec3 ahead(float yaw, double distance) { return ORIGIN.add(Vec3.directionFromRotation(0, yaw).scale(distance)); }

    // --- the list -----------------------------------------------------------------------------------------------------

    private static void list() {
        for (String form : new String[]{"tropical_beak_jab", "tropical_beak_samba", "tropical_beak_drop"})
            for (String target : new String[]{"koromon", "agumon", "golemon"}) for (int yaw = 0; yaw < 360; yaw += 45) CHECKS.add(new Named(form + " at " + target + " yaw " + yaw, new Pecks(form, target, yaw)));
        CHECKS.add(new Named("the gauge runs out and quickens the step", new Lapse()));
        for (String[] blow : new String[][]{{"agumon", "claw"}, {"gabumon", "horn_attack"}, {"betamon", "headbutt"}, {"elecmon", "nine_tails"}, {"ganimon", "scissors_execution"},
                {"gotsumon", "hardest_punch"}, {"tentomon", "twice_arm"}, {"gomamon", "claw_attack"}, {"golemon", "rock_punch"}, {"garurumon", "freeze_fang"}})
            CHECKS.add(new Named("turns away " + blow[0] + "'s " + blow[1], new Turned(blow[0], blow[1], true)));
        for (String[] shot : new String[][]{{"agumon", "pepper_breath"}, {"ganimon", "water_shot"}})
            CHECKS.add(new Named("takes " + shot[0] + "'s " + shot[1], new Turned(shot[0], shot[1], false)));
        CHECKS.add(new Named("turns away a zombie", new Vanilla(net.minecraft.world.entity.EntityTypes.ZOMBIE)));
        // once in some eight hundred a spider only leaps about him until the window has closed
        CHECKS.add(new Named("turns away a spider", new Rounds(20, 18, () -> new Vanilla(net.minecraft.world.entity.EntityTypes.SPIDER))));
        CHECKS.add(new Named("trips when nobody strikes", new Trips()));
        CHECKS.add(new Named("never dances for a body that cannot strike", new Idle()));
        CHECKS.add(new Named("learns a zombie's beat", new Beat()));
        CHECKS.add(new Named("stays off a ledge", new Ledge()));
        var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE;
        // He wins nine such fights in ten; without his Counter Slap, or four levels lower, seven.
        CHECKS.add(new Named("beats three zombies at once", new Rounds(100, 80, () -> new Fight(false, 2400, f -> f.down() && f.alive() && f.dances <= f.paid * 2, zombie, zombie, zombie))));
        CHECKS.add(new Named("runs a skeleton down and never dances for it", new Fight(false, 2400, f -> f.down() && f.alive() && f.dances == 0, net.minecraft.world.entity.EntityTypes.SKELETON)));
        // One such fight in two hundred goes wrong by luck, and one in thirty against Gomamon, whose waves reach him from the pool.
        CHECKS.add(new Named("fights two Agumon", new Rounds(40, 36, () -> new Fight(true, 1200, f -> f.dances >= 4 && f.paid * 2 >= f.dances && f.dealt() > 200, "agumon", "agumon"))));
        CHECKS.add(new Named("fights a Golemon", new Rounds(40, 36, () -> new Fight(true, 1200, f -> f.dances >= 3 && f.paid * 2 >= f.dances && f.dealt() > 100, "golemon"))));
        CHECKS.add(new Named("fights a Gomamon from the bank of its pool", new Rounds(100, 85, () -> new Fight(true, 1200, f -> f.wading < 40 && f.dealt() > f.taken() * .5, "gomamon").wet())));
        CHECKS.add(new Named("learns a player's beat and is not fooled when they stop", new Duel()));
        // His beak finds a beast of the game's own: a cow struck dies at once, a sturdy one runs and is pecked again and again.
        var cow = net.minecraft.world.entity.EntityTypes.COW;
        CHECKS.add(new Named("pecks a chicken against a wall", new ClosePeck()));
        CHECKS.add(new Named("brings a cow down", new Prey(cow, false, 1200, p -> p.downAt >= 0 && p.downAt <= 100)));
        CHECKS.add(new Named("pecks a running cow", new Prey(cow, true, 1200, p -> p.casts >= 15 && p.missShare() <= .1 && p.idle <= 100)));
        CHECKS.add(new Named("pecks a running chicken", new Prey(net.minecraft.world.entity.EntityTypes.CHICKEN, true, 1200, p -> p.casts >= 10 && p.missShare() <= .15 && p.idle <= 300)));
        CHECKS.add(new Named("pecks a running cow on his tamer's orders", new Prey(cow, true, 3600, p -> p.casts >= 40 && p.missShare() <= .12).ordered()));
        CHECKS.add(new Named("pecks a cow a step up", new Prey(cow, true, 600, p -> p.casts >= 5 && p.missShare() <= .2 && p.idle <= 60).up()));
        CHECKS.add(new Named("pecks a cow a step up on his tamer's orders", new Prey(cow, true, 600, p -> p.casts >= 5 && p.missShare() <= .2 && p.idle <= 60).up().ordered()));
        CHECKS.add(new Named("pecks a running cow over rough ground", new Prey(cow, true, 2400, p -> p.casts >= 15 && p.missShare() <= .2).on("bumps")));
        CHECKS.add(new Named("pecks a running cow over rough ground on his tamer's orders", new Prey(cow, true, 2400, p -> p.casts >= 20 && p.missShare() <= .2).on("bumps").ordered()));
        CHECKS.add(new Named("brings a cow down on his tamer's orders", new Prey(cow, false, 1200, p -> p.downAt >= 0 && p.downAt <= 100).ordered()));

        CHECKS.add(new Named("borrows a poppy and plants it back", new Flower("plain", Blocks.POPPY)));
        CHECKS.add(new Named("borrows a lone dandelion and plants it back", new Flower("one", Blocks.DANDELION)));
        CHECKS.add(new Named("borrows a poppy with its tamer five blocks off", new Flower("afar", Blocks.POPPY)));
        CHECKS.add(new Named("never borrows a wither rose", new Flower("wither", Blocks.WITHER_ROSE)));
        CHECKS.add(new Named("leaves flowers while its wait runs", new Flower("waiting", Blocks.POPPY)));
        CHECKS.add(new Named("leaves flowers when told to stand still", new Flower("holding", Blocks.POPPY)));
        CHECKS.add(new Named("a wild Muchomon leaves flowers", new Flower("ownerless", Blocks.POPPY)));
        for (String cut : new String[]{"struck", "ordered", "recalled", "died", "unloaded", "left"})
            CHECKS.add(new Named("the flower is seen back in the ground when " + cut, new Flower(cut, Blocks.POPPY)));
        CHECKS.add(new Named("a flower broken in his hand is not planted", new Flower("broken", Blocks.POPPY)));
        CHECKS.add(new Named("a spot built on in his hand is left as built", new Flower("built", Blocks.POPPY)));
        CHECKS.add(new Named("a player who arrives halfway sees the spot empty, then the flower back", new Flower("late", Blocks.POPPY)));
        CHECKS.add(new Named("two of them never share one flower", new Shared()));
        CHECKS.add(new Named("its wait is saved with it", new Saved()));
    }

    /** A form cast once at a still body in front: each peck lands once, and the gauge follows. */
    private static final class Pecks implements Check {
        final String form, target; final int yaw;
        DigimonEntity caster, prey; DigimonAttack beak; float health; int hits; double went; String note = "";
        Pecks(String form, String target, int yaw) { this.form = form; this.target = target; this.yaw = yaw; }
        @Override public void start(ServerLevel level) {
            caster = body(level, "muchomon", ORIGIN, yaw, false);
            prey = body(level, target, ORIGIN, yaw + 180, true);
            for (double far = .4; far < 4; far += .02) { prey.setPos(ahead(yaw, far)); if (caster.gapTo(prey) >= .35) break; }
            prey.setNoGravity(true);
            beak = caster.speciesAttacks().getFirst();
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            if (tick < 5) { caster.setTarget(null); return null; }
            if (tick == 5) {
                caster.setGauge(beak, form.endsWith("drop") ? 3 : form.endsWith("samba") ? 1 : 0);
                health = prey.getHealth();
                if (!caster.castCompound(beak, prey, f -> f.attack().id().getPath().equals(form))) { note = "refused"; return false; }
            }
            caster.setTarget(null);
            if (prey.getHealth() < health - .01) { hits++; health = prey.getHealth(); }
            went = Math.max(went, caster.position().subtract(ORIGIN).horizontalDistance());
            if (tick == 5 || caster.isAttacking()) return null;
            int wanted = form.endsWith("drop") ? 3 : form.endsWith("samba") ? 2 : 1;
            float gauge = caster.gauge(beak), left = form.endsWith("drop") ? 0 : form.endsWith("samba") ? 3 : 1;
            note = String.format(Locale.ROOT, "%d hits, gauge %.0f, went %.2f", hits, gauge, went);
            return hits == wanted && gauge == left;
        }
        @Override public String report() { return note; }
    }

    private static final class Lapse implements Check {
        DigimonEntity caster, prey; DigimonAttack beak; double quick, plain; String note = "";
        @Override public void start(ServerLevel level) {
            caster = body(level, "muchomon", ORIGIN, 0, false);
            prey = body(level, "koromon", ORIGIN.add(0, 0, 1), 180, true);
            beak = caster.speciesAttacks().getFirst();
            plain = caster.getAttributeValue(Attributes.MOVEMENT_SPEED);
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            caster.setTarget(null);
            if (tick == 3) { caster.castCompound(beak, prey, f -> f.minGauge() <= 0); caster.setGauge(beak, 2); }
            if (tick == 20) quick = caster.getAttributeValue(Attributes.MOVEMENT_SPEED);
            if (tick > 20 && caster.gauge(beak) <= 0) {
                int lapse = CompoundAttacks.get(beak).gauge().lapse();
                note = "gauge gone at " + tick + ", pace " + quick / plain;
                return tick >= lapse && tick <= lapse + 15 && quick > plain * 1.1 && caster.getAttributeValue(Attributes.MOVEMENT_SPEED) < plain * 1.01;
            }
            return tick > 200 ? Boolean.FALSE : null;
        }
        @Override public String report() { return note; }
    }

    /** The stance is open as a foe's blow lands: close blows are turned away and answered, shots are not. */
    private static final class Turned implements Check {
        final String species, blow; final boolean answered;
        DigimonEntity dancer, foe; DigimonAttack attack; float mine, theirs; String note = ""; Vec3 stood; int cast = -1, strikeAt = -1, exposed; double thrown; float gauge; boolean hurt, settled;
        Turned(String species, String blow, boolean answered) { this.species = species; this.blow = blow; this.answered = answered; }
        @Override public void start(ServerLevel level) {
            dancer = body(level, "muchomon", ORIGIN, 0, false);
            foe = body(level, species, ORIGIN, 180, false);
            attack = move(foe, blow);
            foe.setPos(ORIGIN.add(0, 0, 2.5));
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            dancer.setTarget(null);
            foe.setTarget(null);
            // left to itself it may stroll out of its own blow's reach before that is cast
            if (strikeAt < 0 || tick < strikeAt) foe.getNavigation().stop();
            if (tick < 5) return null;
            if (tick == 5) {
                // as near as the move is cast from, a little room between the bodies
                boolean pounces = attack.kind() == DigimonAttack.Kind.POUNCE;
                for (double far = (dancer.getBbWidth() + foe.getBbWidth()) * .5 + (pounces ? 3 : answered ? .4 : 1.5); far < 7; far += .05) {
                    foe.setPos(ORIGIN.add(0, 0, far));
                    if (foe.canAttackFrom(attack, dancer, foe.position())) break;
                }
                mine = dancer.getHealth(); theirs = foe.getHealth(); stood = foe.position();
                var counter = CounterAttacks.of(dancer.speciesAttacks());
                // a blow quicker than the window opens (Freeze Fang) is only met by a stance already taken
                if (attack.hitTick() <= counter.from() + 1) { dancer.startAttack(counter.attack(), foe); cast = tick; strikeAt = tick + counter.from(); }
                else strikeAt = tick;
            }
            if (tick == strikeAt) {
                foe.startAttack(attack, dancer);
                if (!foe.isAttacking()) { note = "the foe refused"; return false; }
            }
            var counter = CounterAttacks.of(dancer.speciesAttacks());
            int lands = foe.attackLandsIn();
            if (cast < 0 && (lands >= 0 && lands <= counter.from() + 6 || tick > 60)) { dancer.startAttack(counter.attack(), foe); cast = tick; }
            // only the blow that was cast counts: the fight that follows is their own
            if (!settled) { hurt |= dancer.getHealth() < mine - .01; settled = foe.getHealth() < theirs - .01 || !answered && hurt; if (settled && !answered) theirs = foe.getHealth(); }
            if (!settled) stood = foe.position();
            if (ExposedMark.exposed(foe)) exposed++;
            gauge = Math.max(gauge, dancer.gauge(dancer.speciesAttacks().getFirst()));
            thrown = Math.max(thrown, foe.position().subtract(stood).horizontalDistance());
            if (cast < 0 || tick < cast + 90) return null;
            boolean hit = foe.getHealth() < theirs - .01;
            note = String.format(Locale.ROOT, "hurt %s, struck back %s, thrown %.2f, Exposed %d ticks, gauge %.0f", hurt, hit, thrown, exposed, gauge);
            // Golemon is too heavy to throw far
            return answered ? !hurt && hit && exposed > 40 && gauge == 3 && (thrown > .6 || species.equals("golemon")) : hurt && exposed == 0;
        }
        @Override public String report() { return note; }
    }

    /**
     * A monster's blow turned away. Nothing tells when its first one falls (the window opens five ticks into the stance), or
     * whether a spider leaps about him first, so the stance is taken as he takes it: on the beat, right after a blow, for the next.
     */
    private static final class Vanilla implements Check {
        final EntityType<? extends Mob> type; DigimonEntity dancer; Mob foe; float mine, theirs; int cast = -1; double thrown; String note = "";
        Vanilla(EntityType<? extends Mob> type) { this.type = type; }
        @Override public void start(ServerLevel level) {
            dancer = body(level, "muchomon", ORIGIN, 0, false);
            foe = type.create(level, EntitySpawnReason.COMMAND);
            foe.setPos(ORIGIN.add(0, 0, 2.2));
            level.addFreshEntity(foe);
            sturdy(foe);
            foe.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
            mine = dancer.getHealth(); theirs = foe.getHealth();
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            foe.setTarget(dancer);
            dancer.setTarget(null);
            if (cast < 0 && dancer.getHealth() < mine) { dancer.startAttack(CounterAttacks.of(dancer.speciesAttacks()).attack(), foe); cast = tick; mine = dancer.getHealth(); }
            if (cast >= 0) thrown = Math.max(thrown, dancer.gapTo(foe));
            if (cast < 0 && tick < 200 || cast >= 0 && tick < cast + 34 && foe.getHealth() >= theirs) return null;
            note = String.format(Locale.ROOT, "cast at %d, hurt %.1f, struck back %.1f", cast, mine - dancer.getHealth(), theirs - foe.getHealth());
            return cast >= 0 && dancer.getHealth() >= mine && foe.getHealth() < theirs;
        }
        @Override public String report() { return note; }
    }

    private static final class Trips implements Check {
        DigimonEntity dancer, foe; int stumbled, exposed, until; String note = "";
        @Override public void start(ServerLevel level) { dancer = body(level, "muchomon", ORIGIN, 0, false); foe = body(level, "agumon", ORIGIN.add(0, 0, 2), 180, true); }
        @Override public Boolean tick(ServerLevel level, int tick) {
            dancer.setTarget(null);
            if (tick == 5) dancer.startAttack(CounterAttacks.of(dancer.speciesAttacks()).attack(), foe);
            if (dancer.stumbling()) stumbled++;
            if (ExposedMark.exposed(dancer)) exposed++;
            if (tick < 110) return null;
            var counter = CounterAttacks.of(dancer.speciesAttacks());
            note = stumbled + " ticks tripping, " + exposed + " Exposed";
            return Math.abs(stumbled - counter.stumble().durationTicks()) <= 1 && Math.abs(exposed - counter.exposed()) <= 2 && !dancer.isAttacking() && foe.getHealth() == foe.getMaxHealth();
        }
        @Override public String report() { return note; }
    }

    /** Let alone against a body that never strikes: he pecks it, and never takes the stance. */
    private static final class Idle implements Check {
        DigimonEntity dancer, foe; int danced; String note = "";
        @Override public void start(ServerLevel level) { dancer = body(level, "muchomon", ORIGIN, 0, false); foe = body(level, "golemon", ORIGIN.add(0, 0, 4), 180, true); }
        @Override public Boolean tick(ServerLevel level, int tick) {
            dancer.setTarget(foe);
            if (dancer.countering()) danced++;
            if (tick < 600) return null;
            note = String.format(Locale.ROOT, "danced %d ticks, dealt %.1f", danced, foe.getMaxHealth() - foe.getHealth());
            return danced == 0 && foe.getHealth() < foe.getMaxHealth() - 10;
        }
        @Override public String report() { return note; }
    }

    /** Left to his own mind with a zombie on him: after its first blows he dances for the next, and most dances pay. */
    private static final class Beat implements Check {
        DigimonEntity dancer; Mob foe; int dances, paid; boolean was; float gone; String note = "";
        @Override public void start(ServerLevel level) {
            dancer = body(level, "muchomon", ORIGIN, 0, false);
            foe = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
            foe.setPos(ORIGIN.add(0, 0, 3));
            level.addFreshEntity(foe);
            sturdy(foe);
            foe.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            dancer.setTarget(foe);
            foe.setTarget(dancer);
            boolean now = dancer.countering();
            if (now && !was) dances++;
            if (was && !now && !dancer.stumbling()) paid++;
            was = now;
            if (tick < 2400) return null;
            note = String.format(Locale.ROOT, "%d dances, %d paid, dealt %.0f, took %.0f", dances, paid, foe.getMaxHealth() - foe.getHealth(), dancer.getMaxHealth() - dancer.getHealth());
            return dances >= 3 && paid * 2 >= dances;
        }
        @Override public String report() { return note; }
    }

    /** Left to his own mind against everyone named at once, sturdy on both sides or with the health they have. */
    private static final class Fight implements Check {
        final Object[] who; final boolean sturdy; final int limit; final java.util.function.Predicate<Fight> wanted;
        final List<LivingEntity> foes = new ArrayList<>();
        DigimonEntity dancer; boolean was, wet; int dances, paid; String note = "";
        Fight(boolean sturdy, int limit, java.util.function.Predicate<Fight> wanted, Object... who) { this.sturdy = sturdy; this.limit = limit; this.wanted = wanted; this.who = who; }
        Fight wet() { wet = true; return this; }
        boolean down() { return foes.stream().noneMatch(LivingEntity::isAlive); }
        boolean alive() { return dancer.isAlive(); }
        double dealt() { return foes.stream().mapToDouble(foe -> foe.getMaxHealth() - foe.getHealth()).sum(); }
        double taken() { return dancer.getMaxHealth() - dancer.getHealth(); }
        int wading;
        @Override public void start(ServerLevel level) {
            // the far half a pool three blocks deep in solid stone, its bank a straight line between the two
            if (wet) {
                int h = CombatScenario.HALF, y = CombatScenario.FLOOR_Y;
                for (BlockPos pos : BlockPos.betweenClosed(-h, y - 4, -h, h, y - 2, h)) level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
                for (BlockPos pos : BlockPos.betweenClosed(-h + 1, y - 3, 3, h - 1, y - 1, h - 1)) level.setBlock(pos, Blocks.WATER.defaultBlockState(), 3);
            }
            dancer = body(level, "muchomon", ORIGIN, 0, false);
            if (!sturdy) { dancer.resetToLevel(20); dancer.setHealth(dancer.getMaxHealth()); }
            for (int i = 0; i < who.length; i++) {
                Vec3 at = ORIGIN.add((i - (who.length - 1) * .5) * 3, 0, 6);
                if (who[i] instanceof String species) { foes.add(body(level, species, at, 180, false)); continue; }
                Mob mob = (Mob) ((EntityType<?>) who[i]).create(level, EntitySpawnReason.COMMAND);
                mob.setPos(at);
                mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
                if (mob.is(net.minecraft.world.entity.EntityTypes.SKELETON)) mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
                level.addFreshEntity(mob);
                if (sturdy) sturdy(mob);
                foes.add(mob);
            }
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            for (LivingEntity foe : foes) if (foe instanceof Mob mob && mob.isAlive()) mob.setTarget(dancer);
            if (dancer.getTarget() == null || !dancer.getTarget().isAlive()) foes.stream().filter(LivingEntity::isAlive).min(java.util.Comparator.comparingDouble(dancer::distanceToSqr)).ifPresent(dancer::setTarget);
            boolean now = dancer.countering();
            if (now && !was) dances++;
            if (was && !now && !dancer.stumbling()) paid++;
            was = now;
            if (dancer.isInWater()) wading++;
            if (tick < limit && !down() && alive()) return null;
            note = String.format(Locale.ROOT, "over at %d, %d dances, %d paid, dealt %.0f, took %.0f of %.0f, %d ticks in water", tick, dances, paid, dealt(), taken(), dancer.getMaxHealth(), wading);
            if (wet) CombatScenario.build(level, "flat");
            return wanted.test(this);
        }
        @Override public String report() { return note; }
    }

    /** The same check {@code rounds} times, each on bodies of its own: chance decides one of them, not whether {@code needed} are won. */
    private static final class Rounds implements Check {
        final int rounds, needed; final java.util.function.Supplier<Check> fight;
        final List<String> lost = new ArrayList<>();
        Check now; int fought, since;
        Rounds(int rounds, int needed, java.util.function.Supplier<Check> fight) { this.rounds = rounds; this.needed = needed; this.fight = fight; }
        @Override public void start(ServerLevel level) {
            now = fight.get();
            now.start(level);
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            Boolean won = now.tick(level, tick - since);
            if (won == null) return null;
            if (!won) lost.add(now.report());
            if (++fought == rounds) return rounds - lost.size() >= needed;
            level.getEntities((Entity) null, ARENA).forEach(Entity::discard);
            since = tick;
            start(level);
            return null;
        }
        @Override public String report() { return "won " + (fought - lost.size()) + " of " + fought + " (needs " + needed + ")" + (lost.isEmpty() ? "" : ", lost: " + String.join("; ", lost)); }
    }

    /** The early part of the thrust has to fit between the bird and the wall behind a small target. */
    private static final class ClosePeck implements Check {
        private final BlockPos wall = new BlockPos(0, CombatScenario.FLOOR_Y, 2);
        private DigimonEntity bird;
        private LivingEntity chicken;
        private DigimonAttack beak;
        private float health;

        @Override public void start(ServerLevel level) {
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 3);
            var prey = net.minecraft.world.entity.EntityTypes.CHICKEN.create(level, EntitySpawnReason.COMMAND);
            prey.setPos(.5, wall.getY(), wall.getZ() - prey.getBbWidth() / 2 - .01);
            prey.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            // nor does it hop at the wall, over the peck
            prey.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(0);
            sturdy(prey);
            level.addFreshEntity(prey);
            chicken = prey;
            bird = body(level, "muchomon", new Vec3(.5, wall.getY(), wall.getZ() - .88), 0, false);
            beak = bird.speciesAttacks().getFirst();
        }

        @Override public Boolean tick(ServerLevel level, int tick) {
            bird.setTarget(null);
            if (tick < 5) return null;
            if (tick == 5) {
                health = chicken.getHealth();
                if (bird.castCompound(beak, chicken)) return null;
            } else if (bird.isAttacking()) return null;
            level.setBlock(wall, Blocks.AIR.defaultBlockState(), 3);
            return chicken.getHealth() < health && bird.gauge(beak) == 1;
        }
    }

    /** A beast of the game's own that never strikes back and runs once struck: how many of his pecks land, and how soon it is down. */
    private static final class Prey implements Check {
        final EntityType<?> type; final boolean sturdy; final int limit; final java.util.function.Predicate<Prey> wanted;
        final java.util.Map<String, Integer> forms = new java.util.TreeMap<>(), misses = new java.util.TreeMap<>();
        String form = ""; double startGap, startPace, minGap; int startTick; Vec3 startAt = Vec3.ZERO, startPrey = Vec3.ZERO;
        DigimonEntity hunter; LivingEntity prey; boolean was, orders; int casts, landed, missed, castHits, downAt = -1, chasing, given, idle, below; float health; String note = "";
        /** The tamer orders the beak again as soon as no order stands, as a player pressing it would. */
        Prey ordered() { orders = true; return this; }
        String terrain = "flat"; boolean up;
        /** The prey stands still on a two-by-two block a step above the floor, at the arena's middle. */
        Prey up() { up = true; return this; }
        /** The hunt on {@code terrain} ({@link CombatScenario#build}) instead of the flat floor. */
        Prey on(String terrain) { this.terrain = terrain; return this; }
        Prey(EntityType<?> type, boolean sturdy, int limit, java.util.function.Predicate<Prey> wanted) { this.type = type; this.sturdy = sturdy; this.limit = limit; this.wanted = wanted; }
        @Override public void start(ServerLevel level) {
            if (!terrain.equals("flat")) CombatScenario.build(level, terrain);
            hunter = body(level, "muchomon", ORIGIN, 0, false);
            hunter.resetToLevel(20);
            hunter.setHealth(hunter.getMaxHealth());
            Mob mob = (Mob) type.create(level, EntitySpawnReason.COMMAND);
            mob.setPos(ORIGIN.add(0, 0, 4));
            if (up) {
                for (BlockPos pos : BlockPos.betweenClosed(-1, CombatScenario.FLOOR_Y, 3, 0, CombatScenario.FLOOR_Y, 4)) level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
                mob.setPos(new Vec3(0, CombatScenario.FLOOR_Y + 1, 4));
                // its legs still (a body without its AI is never on the ground), so it only turns about where it stands
                mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            }
            level.addFreshEntity(mob);
            if (sturdy) sturdy(mob);
            prey = mob;
            health = prey.getHealth();
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            if (prey.isAlive()) hunter.setTarget(prey);
            if (orders && prey.isAlive() && !hunter.hasStandingOrder() && !hunter.isAttacking() && hunter.orderAttack(hunter.speciesAttacks().getFirst(), prey)) given++;
            var move = hunter.getActiveAttack();
            boolean now = hunter.isAttacking() && move != null && move.id().getPath().startsWith("tropical_beak");
            if (now && !was) { casts++; castHits = 0; form = move.id().getPath().substring("tropical_beak_".length()); forms.merge(form, 1, Integer::sum);
                startGap = minGap = hunter.gapTo(prey); startPace = Math.sqrt(Mth.square(prey.getX() - prey.xo) + Mth.square(prey.getZ() - prey.zo)); startTick = tick; startAt = hunter.position(); startPrey = prey.position(); }
            if (now) minGap = Math.min(minGap, hunter.gapTo(prey));
            if (prey.getHealth() < health - .01) { landed++; castHits++; }
            if (was && !now && castHits == 0) { missed++; misses.merge(form, 1, Integer::sum);
                // why a peck went wide: how far and how fast the prey was, how close he came, what height either stood at
                Constants.LOG.info(String.format(Locale.ROOT, "[muchomon] missed %s at %d: gap %.2f, prey pace %.3f, closest %.2f, moved %.2f, him %.1f -> %.1f high, prey %.1f -> %.1f high",
                        form, startTick, startGap, startPace, minGap, hunter.position().distanceTo(startAt), startAt.y, hunter.getY(), startPrey.y, prey.getY())); }
            was = now;
            health = prey.getHealth();
            if (!now && prey.isAlive() && hunter.gapTo(prey) > 1.5) chasing++;
            // beside it, the beak ready, and not striking
            if (!now && prey.isAlive() && hunter.gapTo(prey) <= 1.5 && hunter.readyIn(hunter.speciesAttacks().getFirst()) == 0) { idle++; if (prey.getY() - hunter.getY() > .5) below++; }
            if (!prey.isAlive() && downAt < 0) downAt = tick;
            if (tick < limit && prey.isAlive()) return null;
            if (!terrain.equals("flat") || up) CombatScenario.build(level, "flat");
            note = String.format(Locale.ROOT, (orders ? given + " orders, " : "") + "%d casts %s, %d blows landed, %d casts missed %s (%.0f %%), %d ticks chasing, %d idle beside it (%d of them a step below it), down at %d", casts, forms, landed, missed, misses,
                    100.0 * missed / Math.max(1, casts), chasing, idle, below, downAt);
            return wanted.test(this);
        }
        double missShare() { return missed / (double) Math.max(1, casts); }
        @Override public String report() { return note; }
    }

    /** A player beside him who strikes on the beat of a sword, and then only stands there. */
    private static final class Duel implements Check {
        DigimonEntity dancer; ServerPlayer player; boolean was; int dances, paid, late, landed; float health; String note = "";
        @Override public void start(ServerLevel level) {
            dancer = body(level, "muchomon", ORIGIN, 0, false);
            player = ScenarioPlayer.join(level, "Duellist", ORIGIN.add(0, 0, 2));
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            sturdy(player);
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            // A player in the dark arena draws monsters into it, and he rightly dances for one that comes at him.
            for (Mob other : level.getEntitiesOfClass(Mob.class, ARENA, other -> other != dancer)) other.discard();
            dancer.setTarget(player);
            player.setHealth(player.getMaxHealth());
            // a stand-in player is never ticked by a connection: its effects wear off here, as a real one's would
            for (var effect : List.copyOf(player.getActiveEffects()))
                if (tick >= wears.computeIfAbsent(effect.getEffect(), e -> tick + effect.getDuration())) { player.removeEffect(effect.getEffect()); wears.remove(effect.getEffect()); }
            player.setYRot(com.digicube.entity.AttackGeometry.yaw(player.position(), dancer.position()));
            player.setYHeadRot(player.getYRot());
            // kept within a sword's reach of him and no nearer, as somebody who means to fight
            Vec3 to = dancer.position().subtract(player.position()).multiply(1, 0, 1);
            if (dancer.gapTo(player) > 1.6) player.setPos(player.position().add(to.normalize().scale(.2)));
            else if (dancer.gapTo(player) < .8) player.setPos(player.position().add(to.normalize().scale(-.2)));
            boolean now = dancer.countering();
            if (now && !was) { dances++; if (tick > 1500) late++; }
            if (was && !now && !dancer.stumbling()) paid++;
            was = now;
            if (tick <= 1400 && tick % 26 == 0 && dancer.gapTo(player) < 2) {
                health = dancer.getHealth();
                player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
                player.attack(dancer);
                if (dancer.getHealth() < health - .01) landed++;
            }
            if (player.swinging && ++swing >= 6) { player.swinging = false; swing = 0; }
            player.swingTime = swing;
            if (tick < 2400) return null;
            ScenarioPlayer.leave(level, player);
            note = String.format(Locale.ROOT, "%d dances, %d paid, %d of the player's blows landed, %d dances after they stopped", dances, paid, landed, late);
            return dances >= 3 && paid * 2 >= dances && landed > paid && late == 0;
        }
        int swing;
        final Map<net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>, Integer> wears = new HashMap<>();
        @Override public String report() { return note; }
    }

    /** A foe across a drop he cannot cross: he never goes over the edge, strikes and all. */
    private static final class Ledge implements Check {
        DigimonEntity dancer, foe; double low = 1000; String note = "";
        @Override public void start(ServerLevel level) {
            for (BlockPos pos : BlockPos.betweenClosed(-14, CombatScenario.FLOOR_Y - 1, 3, 14, CombatScenario.FLOOR_Y - 1, 14)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            for (BlockPos pos : BlockPos.betweenClosed(-1, CombatScenario.FLOOR_Y - 1, 7, 1, CombatScenario.FLOOR_Y - 1, 9)) level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
            dancer = body(level, "muchomon", ORIGIN, 0, false);
            foe = body(level, "agumon", ORIGIN.add(0, 0, 7.5), 180, true);
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            dancer.setTarget(foe);
            low = Math.min(low, dancer.getY());
            if (tick < 400) return null;
            CombatScenario.build(level, "flat");
            note = String.format(Locale.ROOT, "lowest %.2f", low);
            return low > CombatScenario.FLOOR_Y - .6;
        }
        @Override public String report() { return note; }
    }

    // --- flowers ------------------------------------------------------------------------------------------------------

    private static final List<BlockPos> PATCH = List.of(new BlockPos(3, CombatScenario.FLOOR_Y, 2), new BlockPos(4, CombatScenario.FLOOR_Y, 3), new BlockPos(2, CombatScenario.FLOOR_Y, 4), new BlockPos(4, CombatScenario.FLOOR_Y, 0));

    private static void plant(ServerLevel level, List<BlockPos> at, Block flower) {
        for (BlockPos pos : at) {
            level.setBlock(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            level.setBlock(pos, flower.defaultBlockState(), 3);
        }
    }

    /**
     * A stand-in player who sees the flowers' spots as a client would: the chunk as it reaches them, then every block update
     * the server sends them. Their chunks are sent and acknowledged as a client's would be, a batch a tick.
     */
    private static final class Watcher {
        final ServerLevel level; final String name; final ServerPlayer player;
        final java.util.Map<BlockPos, BlockState> seen = new java.util.HashMap<>();
        final List<String> story = new ArrayList<>();
        int tick;
        Watcher(ServerLevel level, String name, Vec3 at) { this.level = level; this.name = name; player = ScenarioPlayer.join(level, name, at, this::got); }
        void got(net.minecraft.network.protocol.Packet<?> packet) {
            if (packet instanceof net.minecraft.network.protocol.BundlePacket<?> bundle) { bundle.subPackets().forEach(this::got); return; }
            if (packet instanceof net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket update) see(update.getPos(), update.getBlockState());
            else if (packet instanceof net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket section) section.runUpdates(this::see);
            else if (packet instanceof net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket chunk)
                for (BlockPos pos : PATCH) if (pos.getX() >> 4 == chunk.getX() && pos.getZ() >> 4 == chunk.getZ()) see(pos, level.getBlockState(pos));
        }
        void see(BlockPos pos, BlockState state) {
            if (!PATCH.contains(pos) || state.equals(seen.get(pos))) return;
            seen.put(pos.immutable(), state);
            story.add(name(state) + " at " + tick + " (" + pos.getX() + " " + pos.getZ() + ")");
        }
        BlockState at(BlockPos pos) { return seen.get(pos); }
        void tick(int now) {
            tick = now;
            // a client tells the server where it stands at least once a second; standing still, so does this one
            if (now % 20 == 0) level.getChunkSource().move(player);
            player.connection.chunkSender.sendNextChunks(player);
            player.connection.chunkSender.onChunkBatchReceivedByClient(64);
        }
        void leave() { ScenarioPlayer.leave(level, player); }
        String told(BlockPos pos) { return name + " saw " + String.join(", ", story.stream().filter(s -> s.endsWith("(" + pos.getX() + " " + pos.getZ() + ")")).map(s -> s.substring(0, s.lastIndexOf(" ("))).toList()); }
    }

    private static String name(BlockState state) { return state.getBlock().builtInRegistryHolder().key().identifier().getPath(); }

    /**
     * A partner Muchomon near a small patch, wanting a flower now: what the server's blocks do, what his tamer is shown, and
     * how it ends when something cuts the borrowing short ({@code way}).
     */
    private static final class Flower implements Check {
        static final int CUT = 60;
        final String way; final Block kind;
        DigimonEntity him; Watcher tamer, late; com.digicube.party.PartyMember member;
        BlockPos spot; BlockState real; int began = -1, ended = -1, changed, held, gaveUp; double off; String note = "";
        Flower(String way, Block kind) { this.way = way; this.kind = kind; }
        @Override public void start(ServerLevel level) {
            plant(level, way.equals("one") ? PATCH.subList(0, 1) : PATCH, kind);
            tamer = new Watcher(level, "FlowerTamer", ORIGIN.add(.5, 0, way.equals("afar") ? -5 : -1.5));
            him = com.digicube.registry.DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
            him.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon")), 20);
            him.setPos(ORIGIN);
            if (way.equals("ownerless")) level.addFreshEntity(him);
            else { member = PartyManager.give(tamer.player, him); him = PartyManager.live(PartySavedData.get(level.getServer()), member); }
            him.setPos(ORIGIN);
            if (way.equals("holding")) him.setHolding(true);
            him.setFlowerWait(way.equals("waiting") ? 100000 : 0);
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            tamer.tick(tick);
            if (late != null) late.tick(tick);
            // the chance is the habit's own; only the wait between two askings is cut short
            if (!way.equals("waiting") && began < 0 && !him.isRemoved() && him.flowerWait() > 40) him.setFlowerWait(0);
            // He may stop a step short of a flower and give it up. Out in the world he asks again a minute later, from elsewhere;
            // asked again at once he would stand there and give up again, so he starts over, for this flower or another.
            if (spot != null && began < 0 && !him.isRemoved() && him.flowerAt() == null) { spot = null; gaveUp++; him.setPos(ORIGIN); }
            if (spot == null && !him.isRemoved() && him.flowerAt() != null) { spot = him.flowerAt(); real = level.getBlockState(spot); }
            int t = him.isRemoved() ? -1 : him.flowerTick();
            if (t >= 0 && began < 0) { began = tick - t; off = bedOff(level); }
            if (spot != null && ended < 0 && !level.getBlockState(spot).equals(real)) changed++;
            if (!him.isRemoved() && him.heldFlower().isPresent()) held++;
            if (t == CUT) cut(level);
            if (began >= 0 && t < 0 && ended < 0) ended = tick;
            boolean borrows = !List.of("wither", "waiting", "holding", "ownerless").contains(way);
            boolean over = borrows ? ended > 0 && tick > ended + 6 : tick > 900;
            if (!over && tick <= 4000) return null;
            var habit = FlowerHabits.get(Constants.id("muchomon"));
            PartyManager.disconnect(tamer.player);
            tamer.leave();
            if (late != null) late.leave();
            if (!over) { note = "never over: began " + began + ", gave up " + gaveUp; return false; }
            if (!borrows) {
                note = String.format(Locale.ROOT, "began %d, %s untouched", began, name(kind.defaultBlockState()));
                return began < 0 && PATCH.stream().allMatch(pos -> level.getBlockState(pos).is(kind));
            }
            BlockState now = level.getBlockState(spot);
            int lasted = ended - began;
            note = String.format(Locale.ROOT, "%s; the server's block %s from start to end (%d ticks it differed), clip %d ticks from %d (gave up %d before), %.3f from its place, next in %d; %s%s",
                    name(real), now.equals(real) ? "stayed " + name(real) : "is now " + name(now), changed, lasted, began, gaveUp, off, him.flowerWait(), tamer.told(spot), late == null ? "" : "; " + late.told(spot));
            boolean shown = now.equals(tamer.at(spot));
            boolean hid = tamer.story.stream().anyMatch(s -> s.startsWith("air at "));
            return switch (way) {
                case "plain", "one", "afar" -> changed == 0 && shown && hid && Math.abs(lasted - habit.length()) <= 2 && off < .05 && him.flowerWait() > habit.waits()[0] - 400 && him.heldFlower().isEmpty()
                        && tamer.story.stream().filter(s -> s.endsWith("(" + spot.getX() + " " + spot.getZ() + ")")).count() == 3 && Math.abs(atTick(tamer, "air") - (began + habit.pick())) <= 2 && Math.abs(lastTick(tamer, name(real)) - (began + habit.plant())) <= 2;
                case "late" -> changed == 0 && shown && hid && late.at(spot).equals(real) && late.story.stream().anyMatch(s -> s.startsWith("air at ")) && Math.abs(lasted - habit.length()) <= 2;
                case "broken", "built" -> shown && !now.equals(real) && Math.abs(lasted - habit.lower()) <= 2 && tamer.story.stream().noneMatch(s -> s.startsWith(name(real) + " at ") && tick(s) > began + CUT);
                // cut short in the hand: the flower is shown in the ground again within a few ticks
                default -> changed == 0 && shown && hid && lasted < habit.plant() && lastTick(tamer, name(real)) - (began + CUT) <= 4;
            };
        }
        private void cut(ServerLevel level) {
            switch (way) {
                case "struck" -> him.hurtServer(level, level.damageSources().generic(), 1);
                case "ordered" -> him.setHolding(true);
                case "recalled" -> { String refused = PartyManager.recall(tamer.player, member.id()); if (!refused.isEmpty()) note = "recall refused: " + refused; }
                case "died" -> him.kill(level);
                case "unloaded" -> him.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                case "left" -> { tamer.player.setPos(ORIGIN.add(0, 0, -14)); level.getChunkSource().move(tamer.player); }
                case "broken" -> level.setBlock(spot, Blocks.AIR.defaultBlockState(), 3);
                // glass: a block one cannot breathe in hurts him where it takes in his head, and a blow ends the habit at once
                case "built" -> level.setBlock(spot, Blocks.GLASS.defaultBlockState(), 3);
                case "late" -> late = new Watcher(level, "Latecomer", ORIGIN.add(-2, 0, -2));
                default -> {}
            }
        }
        private static int tick(String line) { return Integer.parseInt(line.substring(line.indexOf(" at ") + 4, line.lastIndexOf(" ("))); }
        private int atTick(Watcher w, String block) { return w.story.stream().filter(s -> s.startsWith(block + " at ") && s.endsWith("(" + spot.getX() + " " + spot.getZ() + ")")).mapToInt(Flower::tick).findFirst().orElse(-999); }
        private int lastTick(Watcher w, String block) { return w.story.stream().filter(s -> s.startsWith(block + " at ") && s.endsWith("(" + spot.getX() + " " + spot.getZ() + ")")).mapToInt(Flower::tick).max().orElse(-999); }
        /** Blocks between the flower and where the clip has it. */
        private double bedOff(ServerLevel level) {
            var bed = FlowerHabits.get(him.getSpeciesId()).bed();
            double r = Math.toRadians(him.getYRot());
            Vec3 at = him.position().add(bed.x * Math.cos(r) - bed.z * Math.sin(r), 0, bed.x * Math.sin(r) + bed.z * Math.cos(r));
            return Vec3.atBottomCenterOf(spot).add(level.getBlockState(spot).getOffset(spot).multiply(1, 0, 1)).distanceTo(at);
        }
        @Override public String report() { return note; }
    }

    /** Two partners and one flower: never both on it at once. */
    private static final class Shared implements Check {
        DigimonEntity a, b; ServerPlayer tamer; int both, borrowed; boolean was; String note = "";
        @Override public void start(ServerLevel level) {
            plant(level, PATCH.subList(0, 1), Blocks.POPPY);
            tamer = ScenarioPlayer.join(level, "FlowerTamer", ORIGIN.add(.5, 0, -1.5));
            var data = PartySavedData.get(level.getServer());
            a = partner(level, data, ORIGIN);
            b = partner(level, data, ORIGIN.add(-1.5, 0, 1));
        }
        private DigimonEntity partner(ServerLevel level, PartySavedData data, Vec3 at) {
            var body = com.digicube.registry.DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
            body.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon")), 20);
            body.setPos(at);
            body = PartyManager.live(data, PartyManager.give(tamer, body));
            body.setPos(at);
            body.wantFlower();
            return body;
        }
        @Override public Boolean tick(ServerLevel level, int tick) {
            if (a.flowerAt() != null && a.flowerAt().equals(b.flowerAt())) both++;
            boolean now = a.flowerTick() >= 0 || b.flowerTick() >= 0;
            if (now && !was) borrowed++;
            was = now;
            for (DigimonEntity body : List.of(a, b)) if (borrowed == 0 && !body.isRemoved() && body.flowerWait() > 40) body.wantFlower();
            if (tick < 600) return null;
            PartyManager.disconnect(tamer);
            ScenarioPlayer.leave(level, tamer);
            note = String.format(Locale.ROOT, "%d borrowings, %d ticks both on the one flower, waits %d and %d", borrowed, both, a.flowerWait(), b.flowerWait());
            return borrowed >= 1 && both == 0 && level.getBlockState(PATCH.getFirst()).is(Blocks.POPPY);
        }
        @Override public String report() { return note; }
    }

    private static final class Saved implements Check {
        String note = "";
        @Override public void start(ServerLevel level) {}
        @Override public Boolean tick(ServerLevel level, int tick) {
            var him = body(level, "muchomon", ORIGIN, 0, true);
            him.setFlowerWait(7777);
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
            him.saveWithoutId(out);
            var again = body(level, "muchomon", ORIGIN, 0, true);
            again.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), out.buildResult()));
            note = "wait " + again.flowerWait();
            return again.flowerWait() == 7777;
        }
        @Override public String report() { return note; }
    }
}
