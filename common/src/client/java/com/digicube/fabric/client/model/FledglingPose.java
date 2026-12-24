package com.digicube.fabric.client.model;

import com.digicube.entity.FledglingFrame;

/** Blend continuing clocks, including the outgoing stroke's brake. Never seek a flight beat to tick zero. */
public final class FledglingPose {
    private FledglingPose() {}

    public record Layer(String name, float tick, float weight) {
        private static final Layer NONE = new Layer("",0,0);
    }

    private static float smooth(float t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    private static float easeOut(float t) {
        t=Math.clamp(t,0,1);
        return t*t*t*(10+t*(-15+6*t));
    }

    public static Layer layer(FledglingFrame frame, double clock, boolean flying) {
        if (frame==null) return Layer.NONE;
        float age=(float)(clock-frame.start());
        boolean fire=frame.clip().equals("spiral_twister");
        float length=fire ? 34 : 19;
        if (age<0 || age>=length && (frame.stop()<0 || age>=frame.stop()+4.6F)) return Layer.NONE;
        float entry=flying ? 4.1F : 2.8F+Math.min(.9F,frame.entrySpeed()*3);
        float weight=smooth(age/entry)*easeOut((length-age)/(fire ? 5.6F : 5.8F));
        // Preserve velocity on interruption, brake for three ticks and ease back into the live gait.
        float tick=age;
        if (frame.stop()>=0 && age>frame.stop()) {
            float elapsed=age-frame.stop();
            float x=Math.min(elapsed/3,1);
            tick=Math.min(length,frame.stop()+3*x*(1-x*x+.5F*x*x*x));
            weight=smooth(tick/entry)*easeOut((length-tick)/(fire ? 5.6F : 5.8F))*easeOut(1-elapsed/4.6F);
        }
        return new Layer(frame.clip(),tick,weight);
    }
}
