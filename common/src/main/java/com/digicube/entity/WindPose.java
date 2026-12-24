package com.digicube.entity;

/** Independent clocks allow a needle cast during the storm call. The wings give priority to the shot. */
public record WindPose(float needle, boolean low, float draw, float release, boolean quick, int turn,
                       int shotOut, int stormOut, float held) {
    public WindPose(float needle, boolean low, float draw, float release, boolean quick, int turn) {
        this(needle, low, draw, release, quick, turn, 0, 0, -1);
    }

    /** Local animation only. Let interrupted channels return independently over five ticks.
     * No simulation clock, wind trail, sound or hit is prolonged. */
    public WindPose following(WindPose prior) {
        boolean shot = needle < 0 && prior.needle >= 0 && prior.needle < 17 && prior.shotOut < 5;
        boolean call = draw < 0 && release < 0 && prior.spineWeight() > 0 && prior.stormOut < 5
                && (prior.draw >= 0 || prior.release >= 0 && prior.release < (prior.quick ? 15 : 19));
        // Preserve the last inhale as the new stroke comes in. At the tap/hold boundary
        // this may still be the apex of the raised wings, especially coming out of a dive.
        float inhale = release>=0 && release<4 ? (prior.draw>=0 ? prior.draw : prior.held)
                : call ? prior.held : -1;
        if (!shot && !call && inhale<0) return this;
        return new WindPose(shot ? prior.needle : needle, shot ? prior.low : low,
                call ? prior.draw : draw, call ? prior.release : release, call ? prior.quick : quick,
                call ? prior.turn : turn, shot ? prior.shotOut+1 : 0, call ? prior.stormOut+1 : 0, inhale);
    }
    public static final WindPose NONE = new WindPose(-1, false, -1, -1, false, 1);

    public String shot() { return low ? "spinning_needle_low" : "spinning_needle"; }
    public String storm() {
        if (release < 0) return "god_tornado";
        if (quick) return "god_tornado_tap";
        return turn > 0 ? "god_tornado_whip" : "god_tornado_reverse";
    }
    public float stormTick() { return release >= 0 ? release : draw; }
    public float shotWeight() { return ease(needle / 5) * ease((18 - needle) / 8) * ease(1-shotOut/5F); }
    private static float inhaleWeight(float t) {
        return ease(t/5) * (.26F + .74F*ease((13-t)/7));
    }
    private float crossfade() { return (1-ease((release+1)/5))*ease(1-stormOut/5F); }
    public float heldBody() { return held<0 ? 0 : inhaleWeight(held)*crossfade()*(1-shotBody()); }
    public float heldWings() { return heldBody()*ease((12-held)/6); }

    public float stormWeight() {
        float fade = ease(1-stormOut/5F);
        if (release < 0) return fade * inhaleWeight(draw);
        return fade * ease(((quick ? 16 : 20)-release)/8) * ease((release+1)/5);
    }
    public float callWings() {
        return stormWeight() * (1 - shotWeight()) * (release < 0 ? ease((12-draw)/6) : 1);
    }
    public float shotBody() { return shotWeight(); }
    public float callBody() { return stormWeight() * (1-shotBody()); }

    /** The spine tracks the true wake throughout the hold, even while the head goes back to cruising. */
    public float spineWeight() {
        float storm = release<0 ? ease(draw/6) : ease(((quick ? 16 : 20)-release)/9);
        if (quick && release>=0) storm *= ease((release+1)/5);
        float carried = quick && held>=0 ? ease(held/6)*crossfade() : 0;
        return Math.max(shotWeight(),storm*ease(1-stormOut/5F)+carried);
    }

    public WindPose at(float partial) {
        return new WindPose(shotOut>0 ? -1 : interpolate(needle, partial), low,
                stormOut>0 ? -1 : interpolate(draw, partial), stormOut>0 ? -1 : interpolate(release, partial), quick, turn);
    }

    private static float interpolate(float t, float partial) { return t < 0 ? t : Math.max(0, t - 1 + partial); }
    private static float ease(float v) { v = Math.clamp(v, 0, 1); return v * v * (3 - 2 * v); }
}
