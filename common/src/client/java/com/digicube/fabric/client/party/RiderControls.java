package com.digicube.fabric.client.party;

import com.digicube.Constants;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.RiderAttack;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.TectonicWave;
import com.digicube.fabric.client.gui.DigiTheme;
import com.digicube.party.PartyActionPayload;
import com.digicube.platform.ClientServices;
import com.digicube.platform.Services;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * Mounted combat's direct controls. The hands rule: with an empty main hand (or the Digivice in it) the
 * attack button casts the mount's quick attack and the use button its special; with anything else in hand
 * the mouse is the rider's own, as on a horse. Two rebindable keys cast whatever is held. An attack that is
 * aimed along the ground is held to show where it will run and cast on release; a tap casts at once. Also
 * here: the soft target a swing would turn to (outlined by {@code MixinMinecraft}), the vanilla crosshair kept
 * in third person, the mounted camera (third person by default, remembered) and the camera's kick on impacts.
 */
public final class RiderControls {
    private RiderControls() {}

    /** Held this long, an aimed attack shows its ground telegraph. */
    private static final int AIM_HOLD_TICKS = 4;
    private static final Path SETTINGS = Services.PLATFORM.configDirectory().resolve("digicube-client.properties");

    private static final net.minecraft.resources.Identifier CROSSHAIR = net.minecraft.resources.Identifier.withDefaultNamespace("hud/crosshair");
    private static KeyMapping quickKey, specialKey, diveKey;

    private static LivingEntity softTarget;
    private static final int SLOTS = 2;
    private static final boolean[] wasDown = new boolean[SLOTS], stale = new boolean[SLOTS];
    private static final int[] held = new int[SLOTS], lastSend = new int[SLOTS];
    private static DigimonEntity lastMount;
    private static CameraType cameraBefore;
    private static boolean thirdPerson = true;
    /** Field-of-view widening that follows the mount's speed over the ground, eased so the view never pumps. */
    private static float speedFov;

    /** Development scenarios only: holds the dive key down or lets it go, as a rider's finger would. */
    public static void scenarioDive(boolean down) { if (diveKey != null) diveKey.setDown(down); }

    /** Drive both physical key states through the normal packet path in development films. */
    public static void scenarioAttacks(boolean quick,boolean special) {
        if (quickKey!=null) quickKey.setDown(quick);
        if (specialKey!=null) specialKey.setDown(special);
    }

    /** Create and register the rider keys, then load the mounted camera preference. */
    public static void initKeys(KeyMapping.Category category, java.util.function.UnaryOperator<KeyMapping> register) {
        quickKey = register.apply(new KeyMapping("key.digicube.rider_quick", InputConstants.KEY_R, category));
        specialKey = register.apply(new KeyMapping("key.digicube.rider_special", InputConstants.KEY_G, category));
        // Rise is the jump key; vanilla's sneak leaves the saddle, so sinking gets a key of its own.
        diveKey = register.apply(new KeyMapping("key.digicube.rider_dive", InputConstants.KEY_C, category));
        thirdPerson = load();
    }

    /** Whether the mouse buttons cast the mount's attacks right now instead of doing what vanilla would. */
    public static boolean takesMouse() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.gui.screen() == null && RiderAttacks.mount(minecraft) != null && RiderAim.handsFree(minecraft.player);
    }

    /** What the quick attack would turn to, or null; outlined while the rider can cast. */
    public static LivingEntity softTarget() { return softTarget; }

    /** The prey the mount's hold would take on a press, or null; outlined in the hold's own colour. */
    public static LivingEntity grabPrey() { return grabPrey; }
    public static final int GRAB_OUTLINE = 0xFFE67AD6;
    private static LivingEntity grabPrey;

    /** Poll mounted controls at the end of a client tick. */
    public static void tick(Minecraft minecraft) {
        DigimonEntity mount = RiderAttacks.mount(minecraft);
        // The view, the dive key and what the body reports are the saddle's, whether or not the mount fights under its rider.
        DigimonEntity ridden = minecraft.player != null && minecraft.player.getVehicle() instanceof DigimonEntity digimon
                && digimon.rider() == minecraft.player ? digimon : null;
        camera(minecraft, ridden);
        RiderAim.aimMount = null;
        RiderAim.aimHeights = null;
        grabPrey = mount == null || minecraft.gui.screen() != null ? null : mount.grabPrey();
        DigimonEntity.localRiderDives = ridden != null && minecraft.gui.screen() == null && diveKey.isDown();
        DigimonEntity.localRiderDraws = false;
        speed(ridden);
        seaSight(minecraft, ridden);
        // A jet swimmer's pulses run on this client, which moves the mount: the server passes each on to the others.
        int pulse = ridden == null ? -1 : ridden.takeJetReport();
        if (pulse >= 0 && ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE))
            ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.JET_PULSE, PartyActionPayload.NO_MEMBER, pulse));
        // So do a sea mount's barrel rolls.
        int roll = ridden == null ? -1 : ridden.takeRollReport();
        if (roll >= 0 && ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE))
            ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.SWIM_ROLL, PartyActionPayload.NO_MEMBER, roll));
        if (mount == null || minecraft.gui.screen() != null) {
            softTarget = null;
            java.util.Arrays.fill(wasDown, false);
            java.util.Arrays.fill(held, 0);
            // A button that is already down when the rider takes the reins (or closes a screen) belongs to what came before.
            java.util.Arrays.fill(stale, true);
            return;
        }
        LocalPlayer player = minecraft.player;
        catchRing(mount);
        turnMark(mount, player);
        List<DigimonAttack> attacks = mount.riderAttacks();
        boolean free = RiderAim.handsFree(player);
        softTarget = null;
        // The attack under way outlines what it goes for; a bone that is away has nothing to aim.
        DigimonAttack busy = mount.getAnimatingAttack();
        if (busy != null && attacks.contains(busy) && aims(mount, busy)) softTarget = mount.softTarget(player, busy);
        for (DigimonAttack attack : attacks) if (softTarget == null && aims(mount, attack)) softTarget = mount.softTarget(player, attack);

        // Slot 0 is the quick button, slot 1 the special one; what a button does comes from the attack's rider data.
        for (int slot = 0; slot < Math.min(attacks.size(), SLOTS); slot++) {
            DigimonAttack attack = attacks.get(slot);
            RiderAttack spec = mount.riderSpec(attack);
            boolean down = (slot == 0 ? quickKey : specialKey).isDown()
                    || free && (slot == 0 ? minecraft.options.keyAttack : minecraft.options.keyUse).isDown();
            if (stale[slot]) {
                stale[slot] = down;
                down = false;
            }
            if (spec == null) {
                wasDown[slot] = down;
                continue;
            }
            if (attack.kind() == DigimonAttack.Kind.WIND_TRAIL) {
                if (down && !wasDown[slot]) cast(mount, slot);
                if (!down && wasDown[slot] && ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE)) {
                    int action = held[slot]<com.digicube.entity.WindCombat.STREAM
                            ? PartyActionPayload.RIDER_TAP : PartyActionPayload.RIDER_RELEASE;
                    ClientServices.PLATFORM.sendToServer(new PartyActionPayload(action, PartyActionPayload.NO_MEMBER, slot));
                }
                held[slot] = down ? held[slot]+1 : 0;
                wasDown[slot] = down;
                continue;
            }
            boolean hold = spec.input() == RiderAttack.Input.HOLD;
            if (spec.aim() == RiderAttack.Aim.WHIP) {
                // Held, the arm swings back and gathers momentum; let go, it lashes at the crosshair and follows the mouse.
                // It starts here at once (the server starts its own on the press): a button held through the cooldown
                // winds up the moment the whip is ready.
                boolean canSend = ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE);
                if (down && canSend && mount.predictWhip(player))
                    ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.RIDER_ATTACK, PartyActionPayload.NO_MEMBER, slot));
                if (!down && wasDown[slot] && canSend) {
                    mount.predictWhipRelease();
                    ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.RIDER_RELEASE, PartyActionPayload.NO_MEMBER, slot));
                }
                wasDown[slot] = down;
                continue;
            }
            if (spec.aim() == RiderAttack.Aim.POUNCE) {
                // A pounce is flown here from the press (the ridden body is this client's to move); the server bites along
                // the path it takes. A held button pounces again as soon as a use is back.
                boolean canSend = ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE);
                if (down && canSend && (!wasDown[slot] || mount.tickCount - lastSend[slot] > POUNCE_REPEAT_TICKS) && mount.predictRiderPounce(player, attack)) {
                    ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.RIDER_ATTACK, PartyActionPayload.NO_MEMBER, slot));
                    lastSend[slot] = mount.tickCount;
                }
                wasDown[slot] = down;
                continue;
            }
            if (spec.aim() == RiderAttack.Aim.RUSH || spec.aim() == RiderAttack.Aim.SPIN) {
                // Held, the mount braces and then rushes (the server moves it); let go, it strikes. A spin the same way:
                // held, it withdraws and spins up; let go, it spins off. Only a fresh press starts one: a button still
                // held after it waits for the next press, but one pressed a moment before the mount is ready is tried
                // again for a few ticks.
                boolean canSend = ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE);
                if (down && !wasDown[slot]) pressed[slot] = mount.tickCount;
                if (down && canSend && mount.rushCode() == 0 && mount.spinCode() == 0 && mount.getAnimatingAttack() == null
                        && mount.tickCount - pressed[slot] <= RUSH_PRESS_TICKS && mount.tickCount != lastSend[slot] && cast(mount, slot)) {
                    lastSend[slot] = mount.tickCount;
                    pressed[slot] = Integer.MIN_VALUE / 2;
                }
                if (!down && wasDown[slot] && canSend)
                    ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.RIDER_RELEASE, PartyActionPayload.NO_MEMBER, slot));
                wasDown[slot] = down;
                continue;
            }
            if (hold && spec.aim() == RiderAttack.Aim.SHOT && down) DigimonEntity.localRiderDraws = true;
            if (hold && (spec.aim() == RiderAttack.Aim.STREAM || spec.aim() == RiderAttack.Aim.SHOT)) {
                // Breathes (or holds a drawn shot raised) for as long as the button is held; a press while it recovers is tried again.
                if (down && mount.getAnimatingAttack() == null && (!wasDown[slot] || mount.tickCount - lastSend[slot] > 10) && cast(mount, slot)) lastSend[slot] = mount.tickCount;
                if (!down && wasDown[slot] && ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE))
                    ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.RIDER_RELEASE, PartyActionPayload.NO_MEMBER, slot));
            } else if (hold) {
                // Held, it shows where it will go; released, it goes.
                if (down) {
                    boolean shown = ++held[slot] >= AIM_HOLD_TICKS && mount.seenCooldown(attack) <= DigimonEntity.RIDER_BUFFER_TICKS;
                    if (shown && attack.kind() == DigimonAttack.Kind.GROUND_WAVE) telegraph(mount, player, held[slot]);
                } else {
                    if (wasDown[slot]) cast(mount, slot);
                    held[slot] = 0;
                }
            } else if (down && (!wasDown[slot] || mount.tickCount - lastSend[slot] > DigimonEntity.RIDER_BUFFER_TICKS) && cast(mount, slot)) {
                // A held button keeps striking: the press is repeated as each cooldown runs out.
                lastSend[slot] = mount.tickCount;
            }
            wasDown[slot] = down;
        }
    }

    /** Ticks between the pounces of a held button: one has to finish its burst before the next leaves. */
    private static final int POUNCE_REPEAT_TICKS = 12;
    /** Ticks after a press in which a rush that the mount was not yet ready for is tried again. */
    private static final int RUSH_PRESS_TICKS = 8;
    private static final int[] pressed = new int[SLOTS];

    /** The attack has something to aim right now: anything but a returning weapon that is away from its thrower. */
    private static boolean aims(DigimonEntity mount, DigimonAttack attack) {
        return com.digicube.digimon.ThrownAttacks.returning(attack) == null || mount.boneCarried();
    }

    /** Asks the server for rider slot {@code slot} when it is ready or close enough for the server to buffer. */
    private static boolean cast(DigimonEntity mount, int slot) {
        if (mount.seenCooldown(mount.riderAttacks().get(slot)) > DigimonEntity.RIDER_BUFFER_TICKS || !ClientServices.PLATFORM.canSendToServer(PartyActionPayload.TYPE)) return false;
        ClientServices.PLATFORM.sendToServer(new PartyActionPayload(PartyActionPayload.RIDER_ATTACK, PartyActionPayload.NO_MEMBER, slot));
        return true;
    }

    /**
     * Where the spike wave would run if released now, from the same terrain walk the server does. The spikes that
     * would rise are drawn as a phantom of the real model by the mount's renderer; one that is blocked leaves a red
     * footprint on the ground instead.
     */
    private static void telegraph(DigimonEntity mount, LocalPlayer player, int heldTicks) {
        Vec3 feet = mount.position();
        float yaw = RiderAim.aimYaw = mount.riderCastYaw(player, mount.riderAttacks().stream().filter(x -> x.kind() == DigimonAttack.Kind.GROUND_WAVE).findFirst().orElseThrow());
        float[] heights = TectonicWave.ground(mount.level(), mount, feet, yaw);
        RiderAim.aimMount = mount;
        RiderAim.aimHeights = heights;
        float last = 0;
        for (int spike = 0; spike < TectonicWave.COUNT; spike++) {
            if (heights[spike] != TectonicWave.INVALID) { last = heights[spike]; continue; }
            if (heldTicks % 2 != 0) continue;
            AABB box = TectonicWave.local(spike, 48);
            DustParticleOptions dust = new DustParticleOptions(0xE03030, .55F);
            double[][] outline = {{box.minX, box.minZ}, {box.maxX, box.minZ}, {box.maxX, box.maxZ}, {box.minX, box.maxZ}};
            for (int corner = 0; corner < 4; corner++) {
                double[] a = outline[corner], b = outline[(corner + 1) % 4];
                for (int step = 0; step < 3; step++) {
                    Vec3 at = AttackGeometry.world(feet, new Vec3(Mth.lerp(step / 3.0, a[0], b[0]), last + .12, Mth.lerp(step / 3.0, a[1], b[1])), yaw);
                    mount.level().addAlwaysVisibleParticle(dust, at.x, at.y, at.z, 0, 0, 0);
                }
            }
        }
    }

    /** Blocks from the bone's home within which the body stands for its fist to take the bone out of the air. */
    private static final double CATCH_RING = .7;
    private static final int RING_ICE = 0x9FDCFF, RING_SET = 0xFFFFFF;

    /**
     * A thrower's bone comes home to a fixed spot beside where it left the fist, and it is caught only if the body is
     * there. While it flies, the rider sees that spot: a ring of frost on the ground, turning white once the body stands
     * in it. Only the rider sees it (these are the local client's particles).
     */
    private static void catchRing(DigimonEntity mount) {
        var bone = mount.seenBone();
        if (bone == null || bone.phase() != com.digicube.entity.BoomerangEntity.Phase.FLYING || bone.path() == null || mount.tickCount % 2 != 0) return;
        Vec3 home = bone.path().catchPoint();
        var floor = mount.level().clip(new net.minecraft.world.level.ClipContext(home.add(0, 1, 0), home.add(0, -4, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, mount));
        double y = (floor.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? home.y - 1.2 : floor.getLocation().y) + .08;
        boolean set = mount.position().subtract(home).horizontalDistance() <= CATCH_RING;
        DustParticleOptions dust = new DustParticleOptions(set ? RING_SET : RING_ICE, set ? 1F : .8F);
        int points = 16;
        double turn = mount.tickCount * .04;
        for (int i = 0; i < points; i++) {
            double a = turn + i * Math.PI * 2 / points;
            mount.level().addAlwaysVisibleParticle(dust, home.x + Math.cos(a) * CATCH_RING, y, home.z + Math.sin(a) * CATCH_RING, 0, 0, 0);
        }
    }

    private static final int MARK_NEAR = 0xFFE7A8, MARK_FULL = 0xFFFFFF, MARK_SHORT = 0xB0B8C8;

    /**
     * While the bone's wind-up is held, where it will turn: a ring on the ground along the crosshair, at the aim if the
     * charge reaches it, else as far as it does, sliding out as the charge grows (white at a full charge, grey and
     * smaller while the aim is still out of reach). The reach is the server's: the charge, a leap and the pace along
     * the throw ({@link com.digicube.digimon.ThrownAttacks#impulse}), read off the rider's own mount.
     */
    private static void turnMark(DigimonEntity mount, LocalPlayer player) {
        if (mount.tickCount % 2 != 0 || !mount.windingUpThrow()) return;
        var spec = com.digicube.digimon.ThrownAttacks.returning(mount.getAnimatingAttack());
        if (spec == null) return;
        float charge = mount.throwCharge();
        Vec3 look = player.getLookAngle();
        float impulse = com.digicube.digimon.ThrownAttacks.impulse(!mount.onGround() && !mount.isInWater(), mount.getDeltaMovement(), look,
                spec.speed()[0] * spec.mix(spec.chargeSpeed(), charge), spec.airBoost());
        double reach = spec.reach(charge) * impulse;
        Vec3 eye = player.getEyePosition(), aim;
        if (softTarget != null) aim = softTarget.position();
        else {
            var hit = mount.level().clip(new net.minecraft.world.level.ClipContext(eye, eye.add(look.scale(reach + 12)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mount));
            aim = hit.getLocation();
        }
        Vec3 flat = aim.subtract(mount.position()).multiply(1, 0, 1);
        if (flat.lengthSqr() < 1.0E-4) return;
        boolean short_ = flat.length() > reach;
        Vec3 at = mount.position().add(flat.normalize().scale(Math.min(flat.length(), reach)));
        var floor = mount.level().clip(new net.minecraft.world.level.ClipContext(at.add(0, 3, 0), at.add(0, -6, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, mount));
        double y = (floor.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? mount.getY() : floor.getLocation().y) + .08;
        double radius = short_ ? .45 : .6 + .15 * Math.sin(mount.tickCount * .5) * charge;
        DustParticleOptions dust = new DustParticleOptions(short_ ? MARK_SHORT : charge >= 1 ? MARK_FULL : MARK_NEAR, short_ ? .7F : 1F);
        int points = 12;
        for (int i = 0; i < points; i++) {
            double a = -mount.tickCount * .06 + i * Math.PI * 2 / points;
            mount.level().addAlwaysVisibleParticle(dust, at.x + Math.cos(a) * radius, y, at.z + Math.sin(a) * radius, 0, 0, 0);
        }
    }

    /** Third person by default from a fighting mount's saddle; the rider's own choice is kept, and put back on the ground. */
    private static void camera(Minecraft minecraft, DigimonEntity mount) {
        if (com.digicube.client.ClientScenarioRun.active()
                && "flight_film".equals(System.getenv("DIGICUBE_CLIENT_SCENARIO"))) return;
        if (mount != lastMount) {
            if (mount != null && lastMount == null) {
                cameraBefore = minecraft.options.getCameraType();
                if (thirdPerson && cameraBefore.isFirstPerson()) minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            } else if (mount == null && cameraBefore != null) {
                minecraft.options.setCameraType(cameraBefore);
                cameraBefore = null;
            }
            lastMount = mount;
        } else if (mount != null && minecraft.options.getCameraType().isFirstPerson() == thirdPerson) {
            thirdPerson = !thirdPerson;
            save();
        }
    }

    /**
     * The rider's aim is the ordinary crosshair, untouched. Vanilla hides it in third person, which is where a
     * rider fights from, so there the same sprite is drawn in the same place. The soft target is told by its
     * outline alone.
     */
    public static void reticle(GuiGraphicsExtractor g) {
        Minecraft minecraft = Minecraft.getInstance();
        if (RiderAttacks.mount(minecraft) == null || minecraft.gui.hud.isHidden() || minecraft.options.getCameraType().isFirstPerson()) return;
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.CROSSHAIR, CROSSHAIR, (g.guiWidth() - 15) / 2, (g.guiHeight() - 15) / 2, 15, 15);
    }

    /**
     * The camera's answer to the mount's impacts, in degrees of yaw and pitch and as a field-of-view factor: a
     * short shudder when a swing connects, a heavier one with a brief widening when the ground slam lands, and a
     * recoil when a shot leaves: the view kicks up and snaps back, the field of view punching out for a moment.
     */
    public static float[] cameraKick(float partialTick) {
        DigimonEntity mount = RiderAttacks.mount(Minecraft.getInstance());
        if (mount == null) return null;
        float slam = mount.ticksSinceSlam() + partialTick, impact = mount.ticksSinceImpact() + partialTick;
        float shake = 0, time = 0, fov = 1 + speedFov;
        if (slam >= 0 && slam < 10) { shake = 1.5F * Mth.square(1 - slam / 10); time = slam; fov += .07F * Mth.square(1 - slam / 10); }
        if (impact >= 0 && impact < 5 && .6F * (1 - impact / 5) > shake) { shake = .6F * (1 - impact / 5); time = impact; }
        // A leap's landing nods the view down with the forehand taking the weight, harder the further it fell.
        float landing = mount.ticksSinceLeapLanding() + partialTick, nod = 0;
        if (landing >= 0 && landing < 7) nod = 2.2F * mount.leapImpact() * Mth.sin(Mth.PI * landing / 7) * (1 - landing / 7);
        // A heavy walker's stomps dip the view a little on every footfall, more at a run.
        nod += com.digicube.fabric.client.render.Stomps.nod(mount, partialTick);
        // A rush rumbles under the saddle: a fine shudder while it braces, a heavy one and a wider view as it charges.
        float rush = mount.rushBuild(partialTick);
        if (rush >= 0) {
            float t = mount.tickCount + partialTick, rumble = rush < 1 ? .12F * rush : .45F;
            if (rumble > shake) { shake = rumble; time = t * 3.3F; }
            if (rush >= 1) fov += .05F;
        }
        float shot = mount.ticksSinceShot() + partialTick;
        if (shot >= 0 && shot < 6) { nod -= 1.8F * Mth.square(1 - shot / 6); fov += .025F * Mth.square(1 - shot / 6); }
        // Falling back into the water off a leap dips the view and punches it out, harder the faster it came down.
        float[] splash = com.digicube.fabric.client.render.SwimWake.splashKick(mount, partialTick);
        if (splash != null) { nod += splash[0]; fov += splash[1]; }
        // A jet swimmer's pulse surges the view out and back as the body shoots forward, and noses it down a touch.
        float jet = mount.ticksSinceJetThrust() + partialTick;
        if (mount.isInWater() && jet >= 0 && jet < 9) {
            float push = Mth.sin(Mth.PI * jet / 9) * (1 - jet / 12);
            fov += .03F * push;
            nod += .5F * push;
        }
        return shake == 0 && fov == 1 && nod == 0 ? null : new float[] {shake * Mth.sin(time * 2.9F), shake * Mth.cos(time * 3.7F) + nod, fov};
    }

    /**
     * A swimmer shares its sight as it shares its breath: under water its rider's eyes adjust as fast as a spectator's
     * (vanilla's ten ticks a tick, full in 3 s instead of 30), so the fog opens out as soon as the mount dives.
     */
    private static void seaSight(Minecraft minecraft, DigimonEntity mount) {
        if (mount == null || !mount.canSwim() || !(minecraft.player instanceof com.digicube.mixin.LocalPlayerAccessor eyes)
                || !minecraft.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) return;
        eyes.digicube$setWaterVisionTime(Math.min(SEA_SIGHT_FULL, eyes.digicube$waterVisionTime() + SEA_SIGHT_RATE));
    }
    /** Vanilla's full adjustment, and what the saddle adds on top of vanilla's own tick a tick. */
    private static final int SEA_SIGHT_FULL = 600, SEA_SIGHT_RATE = 9;

    /**
     * The view widens a little as the mount picks up speed (a few degrees at a gallop, most at the peak of a jet
     * charge) and narrows back as it slows: speed is sold by the camera, and the aim stays where it was.
     */
    private static void speed(DigimonEntity mount) {
        // Over the ground on land; in the water every way the body goes (a diving jet swimmer's pulses go down).
        double pace = mount == null ? 0 : Math.sqrt(Mth.square(mount.getX() - mount.xo) + Mth.square(mount.getZ() - mount.zo)
                + (mount.isInWater() ? Mth.square(mount.getY() - mount.yo) : 0));
        // These flyers already interpolate their own lens, including the transition out of a hover.
        boolean flightLens = mount != null && mount.aerialMount() != null
                && (mount.aerialMount().feathered() || mount.windCaster());
        float wanted = flightLens ? 0 : (float) Mth.clamp((pace - .2) * .31, 0, .13);
        speedFov = Mth.lerp(wanted > speedFov ? .3F : .15F, speedFov, wanted);
        if (speedFov < 1.0E-4F) speedFov = 0;
    }

    private static boolean load() {
        Properties properties = new Properties();
        try (var in = Files.newInputStream(SETTINGS)) {
            properties.load(in);
        } catch (java.io.IOException ignored) {
            return true;
        }
        return !"false".equals(properties.getProperty("mounted_third_person"));
    }

    private static void save() {
        Properties properties = new Properties();
        properties.setProperty("mounted_third_person", Boolean.toString(thirdPerson));
        try (var out = Files.newOutputStream(SETTINGS)) {
            properties.store(out, "DigiCube client settings");
        } catch (java.io.IOException e) {
            Constants.LOG.warn("Could not save {}", SETTINGS, e);
        }
    }
}
