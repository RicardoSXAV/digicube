package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digimon.*;
import com.digicube.entity.AttackStance;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ShellSpin;
import com.digicube.fabric.client.gui.DigimonPreview;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Every body's real gait channels and kit presentations, sampled through ordinary preview extraction at fixed clocks. */
final class SpeciesMotionScenes {
    private static final int WIDTH = 420, HEIGHT = 220, BACKDROP = 0xFF808080;
    private static final boolean COLLECT = "true".equals(System.getenv("DIGICUBE_SCENES_GC"));
    private static final int X = (SceneFrame.WIDTH / SceneFrame.GUI_SCALE - WIDTH) / 2;
    private static final int Y = (SceneFrame.HEIGHT / SceneFrame.GUI_SCALE - HEIGHT) / 2;
    private static final String[] GAITS = {"walk", "run", "walk_back", "strafe_left", "strafe_right", "pivot_left", "pivot_right",
            "skid", "jump", "roll", "swim_idle", "swim", "swim_dash", "swim_surface", "swim_surface_dash", "swim_leap",
            "takeoff", "fly_hover", "fly", "fly_dash", "fly_dive", "fly_brake", "fly_roll", "land"};

    private record Pose(DigimonSpecies species, String clip, int tick, Consumer<DigimonEntity> stage) {
        String name() { return species.name() + "_" + clip + "_" + tick; }
    }

    private SpeciesMotionScenes() {}

    static List<Scene> scenes() {
        List<Pose> poses = new ArrayList<>();
        for (var species : DigimonSpeciesRegistry.all().stream().sorted(Comparator.comparing(DigimonSpecies::id)).toList()) {
            var clips = new PoseClips(species.id());
            int before = poses.size();
            gaits(poses, species, clips);
            for (var attack : species.attacks()) kit(poses, species, clips, attack);
            Constants.LOG.info("[poses] {}: {} presentation samples", species.id(), poses.size() - before);
        }
        List<Scene> scenes = new ArrayList<>();
        Map<Integer, String> ids = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (var pose : poses) {
            String name = pose.name();
            int id = -(1 << 27) - Math.floorMod(name.hashCode(), 1 << 25);
            String other = ids.put(id, name);
            if (!names.add(name) || other != null) throw new IllegalStateException("duplicate pose identity " + name + " / " + other);
            boolean last = scenes.size() == poses.size() - 1;
            scenes.add(Scene.world("poses", name, 1, context -> {
                var minecraft = context.minecraft();
                var preview = DigimonPreview.create(minecraft, pose.species.id(), id);
                if (preview == null) throw new IllegalStateException("no pose preview " + name);
                preview.stage(pose.stage);
                var size = new FittedSize(.45F);
                minecraft.gui.setScreen(new PoseScreen(preview, size));
                if (COLLECT) System.gc();
                context.crop(X, Y, WIDTH, HEIGHT);
                size.fit(context, "poses/" + name, image -> border(image) != null);
                context.check(SpeciesMotionScenes::edge);
                if (last) context.afterCapture(() -> minecraft.gui.setScreen(null));
            }));
        }
        return scenes;
    }

    private static void gaits(List<Pose> poses, DigimonSpecies species, PoseClips clips) {
        if (clips.model != null && clips.model.has("gallop") && clips.model.get("gallop").getAsBoolean()) {
            for (int column = 0; column <= 8; column++) gait(poses, species, clips, "gait_" + column);
        } else {
            for (String gait : GAITS) if (clips.has(gait) && (!gait.equals("fly_roll")
                    || species.body().mount().map(m -> m.flight() != null && m.flight().agility() != null).orElse(false)))
                gait(poses, species, clips, gait);
        }
        // Crouch twins are chosen by the normal model's gait blending, never played as raw clips.
        if (species.body().crouch() != null) {
            gait(poses, species, clips, "idle_crouch");
            for (String gait : GAITS) if (clips.has(gait + "_crouch")) gait(poses, species, clips, gait + "_crouch");
        }
        // A galloper still has its body's leap, outside the stride lattice.
        if (clips.model != null && clips.model.has("gallop") && clips.has("jump")) gait(poses, species, clips, "jump");
        if (species.body().mount().map(m -> m.sea().roll() > 0).orElse(false)) {
            samples(0, DigimonEntity.ROLL_TICKS / 2, DigimonEntity.ROLL_TICKS - 1,
                    tick -> poses.add(new Pose(species, "swim_roll", tick, entity -> entity.previewGait("swim_roll", tick, 0))));
        }
        if (clips.has("land")) {
            int contact = clips.landingContact(species.id());
            samples(0, contact / 2, contact - 1, tick -> poses.add(new Pose(species, "land_approach", tick, entity -> {
                entity.previewGait("fly_hover", tick, 0);
                entity.previewApproach(tick / (float) contact);
            })));
        }
    }

    private static void gait(List<Pose> poses, DigimonSpecies species, PoseClips clips, String clip) {
        var clock = clips.clock(clip);
        int start = clip.equals("land") ? clips.landingContact(species.id()) : 0;
        int length = clip.equals("fly_roll") ? species.body().mount().orElseThrow().flight().agility().rollTicks() : clock.length();
        boolean loop = clock.loop() && !clip.equals("fly_roll");
        int end = length - 1;
        int middle = loop ? length / 4 : (start + end) / 2;
        samples(start, middle, loop ? length / 2 : end, tick -> {
            float phase = legacyPhase(species.name(), clip, tick);
            poses.add(new Pose(species, clip, tick, entity -> entity.previewGait(clip, tick - start, phase)));
        });
    }

    /** The four legacy renderers' vanilla walk clocks; native catalog bodies use their own ground phase directly. */
    private static float legacyPhase(String species, String clip, int tick) {
        return switch (species) {
            case "gabumon" -> tick / (clip.equals("run") ? 1.25F : 2.5F);
            case "koromon", "tsunomon" -> tick / 1.4F;
            default -> tick;
        };
    }

    private static void kit(List<Pose> poses, DigimonSpecies species, PoseClips clips, DigimonAttack move) {
        var compound = CompoundAttacks.get(move);
        if (compound != null) {
            if (compound.stance() != null) {
                var stance = compound.stance();
                int slot = species.attacks().indexOf(move);
                for (var phase : AttackStance.Phase.values()) {
                    int length = switch (phase) { case DRAW -> stance.draw(); case HOLD -> stance.hold(); case SHEATHE -> stance.sheathe(); };
                    int contact = switch (phase) { case DRAW -> stance.drawSwap(); case HOLD -> length / 2; case SHEATHE -> stance.sheatheSwap(); };
                    String name = move.id().getPath() + "_" + phase.name().toLowerCase(Locale.ROOT);
                    samples(0, contact, length - 1, tick -> poses.add(new Pose(species, name, tick, entity -> {
                        entity.previewGait("idle", tick, 0);
                        entity.previewStance(slot, phase, tick);
                    })));
                }
                String running = move.id().getPath() + "_hold_run";
                if (clips.has(running)) {
                    int length = clips.clock(running).length();
                    samples(0, length / 2, length - 1, tick -> poses.add(new Pose(species, running, tick, entity -> {
                        entity.previewGait("run", tick, tick);
                        entity.previewStance(slot, AttackStance.Phase.HOLD, tick);
                    })));
                }
            }
            for (var form : compound.forms()) attacks(poses, species, clips, form.attack(), move, form.air());
            return;
        }
        var returning = ThrownAttacks.returning(move);
        if (returning != null) {
            thrown(poses, species, returning.throwClip(), -1, false);
            thrown(poses, species, returning.catchClip(), -1, true);
            thrown(poses, species, returning.pickupClip(), -1, true);
            for (float charge : new float[]{0, 1}) {
                int length = clips.clock(returning.holdClip()).length();
                thrown(poses, species, new ThrownAttacks.Clip(returning.holdClip(), length, length / 2), charge, false);
                thrown(poses, species, returning.releaseClip(), charge, false);
            }
            return;
        }
        var charged = ThrownAttacks.charged(move);
        if (charged != null) {
            thrown(poses, species, charged.form(), 0, false);
            for (float charge : new float[]{0, 1}) {
                int length = clips.clock(charged.hold()).length();
                thrown(poses, species, new ThrownAttacks.Clip(charged.hold(), length, length / 2), charge, false);
                thrown(poses, species, charged.release(), charge, false);
            }
            return;
        }
        var spin = SpinAttacks.get(move);
        if (spin != null) {
            int stop = 0;
            float speed = spin.launch(1);
            while (stop < spin.maxTicks() && speed >= spin.stopBelow()) { speed *= spin.friction(); stop++; }
            final int spinTicks = stop;
            for (var phase : ShellSpin.Phase.values()) {
                if (phase == ShellSpin.Phase.NONE) continue;
                int length = switch (phase) {
                    case WITHDRAW -> spin.withdraw(); case CHARGE -> spin.charge(); case SPIN -> spinTicks;
                    case WIND_DOWN -> spin.windDown(); case EMERGE -> spin.emerge(); default -> throw new IllegalStateException();
                };
                samples(0, length / 2, length - 1, tick -> poses.add(new Pose(species, move.id().getPath() + "_" + phase.name().toLowerCase(Locale.ROOT), tick, entity -> {
                    entity.previewGait("idle", tick, 0);
                    entity.previewSpin(phase, tick, spinTicks);
                })));
            }
            return;
        }
        if (move.kind() == DigimonAttack.Kind.CONSTRICTION) {
            int bite = (int) ConstrictionCoil.BITE;
            for (int tick : new int[]{0, bite, bite + ConstrictionCoil.FIRST_SQUEEZE, clips.clock(move.id().getPath()).length() - 1})
                poses.add(new Pose(species, move.id().getPath(), tick, entity -> {
                    entity.previewGait("idle", tick, 0);
                    entity.previewWrap(tick);
                }));
            return;
        }
        var whip = WhipAttacks.get(move);
        if (whip != null) {
            for (int side : new int[]{-1, 1}) {
                String name = move.id().getPath() + (side > 0 ? "_left" : "_right");
                // The arm has no authored clip: wind-up, full charge, lash mid-sweep, and recovery's final tick.
                for (int tick : new int[]{0, whip.chargeTicks(), whip.chargeTicks() + whip.lashTicks() / 2,
                        whip.chargeTicks() + whip.lashTicks() + whip.recoverTicks()}) {
                    poses.add(new Pose(species, name, tick, entity -> {
                        entity.previewGait("idle", tick, 0);
                        entity.previewWhip(side, tick);
                    }));
                }
            }
            return;
        }
        attacks(poses, species, clips, move, null, null);
        var kinetic = KineticAttacks.get(move);
        if (kinetic != null && kinetic.kickAnimation() != null) {
            sustained(poses, species, kinetic.kickAnimation(), kinetic.duration(true), move.hitTick());
            if (kinetic.riderKick() != null) {
                var buck = kinetic.riderKick();
                int contact = 0;
                while (contact < buck.length() && buck.kickTime(contact) < move.motion().activeFrom()) contact++;
                sustained(poses, species, buck.animation(), Math.round(buck.length()), contact);
            }
        }
        var rush = RushAttacks.get(move);
        if (rush != null) {
            for (boolean standing : new boolean[]{true, false}) {
                samples(0, rush.aiBuild(), rush.aiBuild() + rush.ramp(), tick -> poses.add(new Pose(species,
                        move.id().getPath() + (standing ? "_brace" : "_charge"), tick, entity -> {
                    entity.previewGait(standing && tick < rush.aiBuild() ? "idle" : "run", tick, tick);
                    entity.previewRush(tick, standing, false);
                })));
            }
        }
    }

    private static void attacks(List<Pose> poses, DigimonSpecies species, PoseClips clips, DigimonAttack move,
                                DigimonAttack stance, Boolean airOnly) {
        var pounce = PounceAttacks.get(move);
        var forms = AuthoredAttacks.forms(move);
        int formCount = forms == null ? 1 : forms.all().size();
        if (pounce != null) formCount = pounce.runStart() > 0 ? 3 : 2;
        for (int form = 0; form < formCount; form++) {
            var attack = forms == null ? move : forms.all().get(form);
            var leap = pounce == null ? null : pounce.forAir(form == 1);
            if (leap != null) attack = leap.attack();
            if (pounce != null) {
                boolean air = form == 1;
                if (airOnly == null || airOnly == air) attack(poses, species, clips, move, attack, stance, form, air, false);
            } else {
                if (!Boolean.TRUE.equals(airOnly) && !WingCasts.only(move)) {
                    attack(poses, species, clips, move, attack, stance, form, false, false);
                    if (clips.has(attack.id().getPath() + "_water")) attack(poses, species, clips, move, attack, stance, form, false, true);
                }
                boolean riderShot = move.kind() == DigimonAttack.Kind.KINETIC_SHOT
                        && species.body().mount().map(m -> m.flight() != null && m.flight().agility() != null).orElse(false);
                if (Boolean.TRUE.equals(airOnly) || airOnly == null && (WingCasts.allowed(move) || riderShot))
                    attack(poses, species, clips, move, attack, stance, form, true, false);
            }
        }
    }

    private static void attack(List<Pose> poses, DigimonSpecies species, PoseClips clips, DigimonAttack move, DigimonAttack attack,
                               DigimonAttack stance, int form, boolean air, boolean water) {
        var pounce = PounceAttacks.get(move);
        if (pounce != null) pounce = pounce.forAir(form == 1);
        int start = pounce == null ? 0 : pounce.startTick(form);
        var authored = AuthoredAttacks.get(attack);
        int contact = authored != null && authored.hasImpact() ? (int) Math.ceil(authored.impactTick()) : pounce != null ? pounce.snap() : attack.hitTick();
        int slot = CompoundAttacks.castables(species.attacks()).indexOf(move);
        int stanceSlot = stance == null || CompoundAttacks.get(stance).stance() == null ? -1 : species.attacks().indexOf(stance);
        for (boolean mirrored : attack.alternateSides() && form == 0 ? new boolean[]{false, true} : new boolean[]{false}) {
            String clip = attack.animationName(mirrored);
            String name = clip;
            if (form == PounceAttacks.Spec.RUNNING && pounce != null) name += "_run";
            if (air) name += "_air";
            if (water) name += "_water";
            final String label = name;
            samples(start, Math.max(start, contact), attack.durationTicks() - 1, tick -> poses.add(new Pose(species, label, tick, entity -> {
                entity.previewGait(air ? species.locomotion().canFly() ? "fly_hover" : "jump" : water ? "swim_idle" : "idle", tick, 0);
                if (stanceSlot >= 0) entity.previewStance(stanceSlot, AttackStance.Phase.HOLD, 0);
                entity.previewAttack(slot, form, mirrored, tick, contact);
            })));
        }
    }

    private static void thrown(List<Pose> poses, DigimonSpecies species, ThrownAttacks.Clip clip, float charge, boolean acquiring) {
        String name = clip.name() + (charge < 0 ? "" : charge == 0 ? "_light" : "_heavy");
        samples(0, clip.event(), clip.length() - 1, tick -> poses.add(new Pose(species, name, tick, entity -> {
            entity.previewGait("idle", tick, 0);
            boolean returning = ThrownAttacks.returning(ThrownAttacks.owner(clip.name())) != null;
            boolean carried = !returning || (acquiring ? tick >= clip.event() : tick < clip.event() || ThrownAttacks.goesOn(clip.name()));
            entity.previewSustained(clip.name(), tick, Math.max(0, charge), carried);
        })));
    }

    private static void sustained(List<Pose> poses, DigimonSpecies species, String clip, int length, int contact) {
        samples(0, contact, length - 1, tick -> poses.add(new Pose(species, clip, tick, entity -> {
            entity.previewGait("idle", tick, 0);
            entity.previewSustained(clip, tick, 0, false);
        })));
    }

    private static void samples(int start, int contact, int end, IntConsumer work) {
        if (start < 0 || contact < start || end < contact) throw new IllegalStateException("invalid pose sample clock " + start + "/" + contact + "/" + end);
        java.util.stream.IntStream.of(start, contact, end).distinct().forEach(work);
    }

    /** Where the pose reaches the image's edge, or null when the edge is all backdrop. */
    private static String border(NativeImage image) {
        for (int x = 0; x < image.getWidth(); x++) {
            if (image.getPixel(x, 0) != BACKDROP || image.getPixel(x, image.getHeight() - 1) != BACKDROP)
                return "pose reaches a horizontal viewport edge at " + x;
        }
        for (int y = 0; y < image.getHeight(); y++) {
            if (image.getPixel(0, y) != BACKDROP || image.getPixel(image.getWidth() - 1, y) != BACKDROP)
                return "pose reaches a vertical viewport edge at " + y;
        }
        return null;
    }

    private static String edge(NativeImage image) {
        String border = border(image);
        if (border != null) return border;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
            if (image.getPixel(x, y) != BACKDROP) return null;
        return "pose has no visible foreground";
    }

    private static final class PoseScreen extends Screen {
        private final DigimonPreview preview;
        private final FittedSize size;
        PoseScreen(DigimonPreview preview, FittedSize size) { super(Component.empty()); this.preview = preview; this.size = size; }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, height, BACKDROP);
        }
        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            preview.draw(graphics, X, Y, X + WIDTH, Y + HEIGHT, Y + Math.round(HEIGHT * .6F), 45, 0, 0, 0, size.get());
        }
    }
}
