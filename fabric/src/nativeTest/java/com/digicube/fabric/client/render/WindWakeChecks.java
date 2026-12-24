package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.fabric.client.model.NativeGroundModel;
import net.minecraft.world.phys.Vec3;

/** Follow two full strokes through the wing reference frames, including a second view of an earlier partial tick. */
public final class WindWakeChecks {
    private WindWakeChecks() {}

    public static void verify(NativeGroundModel model, float scale) {
        var s = new DigimonRenderState();
        s.species = Constants.id("airdramon");
        s.flightPhase = FlightPhase.FLYING;
        s.modelScale = scale;
        s.flightDash = s.flightCruise = s.flightGlide = 1;
        var history = new WindCurrent.History();
        var tips = new Vec3[2];
        for (int i=0; i<=14; i++) sample(model,history,s,tips,i);
        var released = sample(model,history,s,tips,15).samples()[0];
        if (released.left().distanceTo(released.right())<4)
            throw new AssertionError("the two speed lines must be separated");
        Vec3 left = tips[0], right = tips[1];

        s.flightGlide = 0;
        s.flightPower = 1;
        for (int i=1; i<=32; i++) {
            var beat = sample(model,history,s,tips,15+i);
            if (i<=WindCurrent.WAKE_TICKS && !released.equals(beat.samples()[i]))
                throw new AssertionError("the next wingbeat dragged an earlier sample");
            if (i>WindCurrent.WAKE_TICKS && java.util.Arrays.asList(beat.samples()).contains(released))
                throw new AssertionError("stale wake past the fade");
            if (tips[0].distanceTo(left)>1e-5 || tips[1].distanceTo(right)>1e-5)
                throw new AssertionError("a level wake followed the upstroke");
            var core = beat.samples()[3];
            if (core.opacity(3)<.45 || core.position(0,3).distanceTo(core.position(1,3))<4)
                throw new AssertionError("missing wake during powered flight");
            var sub = sample(model,history,s,tips,15+i-.375F);
            if (i<=WindCurrent.WAKE_TICKS && !released.equals(sub.samples()[i]))
                throw new AssertionError("a second camera changed the earlier wake");
        }
        s.flightBank = 32;
        var turn = sample(model,history,s,tips,48).samples()[0];
        if (Math.abs(turn.left().y-turn.right().y)<2 || turn.opacity(WindCurrent.WAKE_TICKS)!=0)
            throw new AssertionError("the wake must bank and fade out");
        s.x += 40;
        if (sample(model,history,s,tips,49)!=null) throw new AssertionError("wake drawn across a teleport");
        Constants.LOG.info("[wind] PASS continuous speed lines over two beats, banking, second view, expiry and teleport");
    }

    private static WindCurrent.Wake sample(NativeGroundModel model, WindCurrent.History history,
                                            DigimonRenderState s, Vec3[] tips, float tick) {
        s.ageInTicks = 200+tick;
        s.wingClock = tick;
        s.z = 100+.85*tick;
        model.windPorts(s,tips);
        return history.sample(s,tips,1);
    }
}
