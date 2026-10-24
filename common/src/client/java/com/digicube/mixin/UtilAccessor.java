package com.digicube.mixin;

import net.minecraft.util.TimeSource;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The game's own clock, so a scene capture that holds the clock ({@link com.digicube.client.scenes.SceneFrame}) can
 * give it back: vanilla's getter answers through the field, and the client sets it from the window's timer at start.
 */
@Mixin(Util.class)
public interface UtilAccessor {

    @Accessor("timeSource")
    static TimeSource.NanoTimeSource digicube$timeSource() {
        throw new AssertionError();
    }
}
