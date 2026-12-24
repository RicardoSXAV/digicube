package com.digicube.mixin;

import com.digicube.Constants;
import com.digicube.client.ClientDumpScenario;
import com.digicube.client.ClientScenarioRun;
import com.digicube.client.scenes.CarnivalScenario;
import com.digicube.client.scenes.ClientScenes;
import com.digicube.client.scenes.FlightFilm;
import com.digicube.client.scenes.FlowerScenario;
import com.digicube.client.scenes.MarksScenario;
import com.digicube.fabric.client.render.BodyLights;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The client's own hooks that every loader shares: the line that proves the mixins apply, and the client scenarios
 * ({@link ClientDumpScenario}, {@link ClientScenes}, {@link MarksScenario}, {@link FlowerScenario}, {@link FlightFilm},
 * {@link CarnivalScenario}), run at the end of each client tick with no loader event, and the marks scenario's look at each frame before it is drawn. Scenes may also give input just before
 * vanilla ticks a screen. Shared client code reaches the dump in {@code common}'s main and the scenes runner beside it.
 *
 * <p>A mixin edits a vanilla class at load time. Reach for one only when there is
 * no event or API that does the job -- they break on every Minecraft update and
 * conflict with other mods.
 */
@Mixin(Minecraft.class)
public class MixinMinecraft implements BodyLights.Access {
    @Unique private final BodyLights digicube$lights = new BodyLights();

    @Override public BodyLights digicube$bodyLights() { return digicube$lights; }

    @Inject(at = @At("TAIL"), method = "<init>")
    private void digicube$onClientInit(CallbackInfo info) {
        Constants.LOG.info("DigiCube mixins are applying.");
    }

    /** This vanilla phase precedes a screen's first tick regardless of loader end-of-tick hook order. */
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;tick()V"))
    private void digicube$beforeScreenTick(CallbackInfo info) {
        ClientScenes.beforeScreenTick();
    }

    @Inject(at = @At("TAIL"), method = "tick")
    private void digicube$onClientTick(CallbackInfo info) {
        ClientDumpScenario.tick((Minecraft) (Object) this);
        ClientScenes.tick((Minecraft) (Object) this);
        MarksScenario.tick((Minecraft) (Object) this);
        FlowerScenario.tick((Minecraft) (Object) this);
        FlightFilm.tick((Minecraft) (Object) this);
        CarnivalScenario.tick((Minecraft) (Object) this);
    }

    @Inject(at = @At("HEAD"), method = "renderFrame")
    private void digicube$onFrame(boolean advanceGameTime, CallbackInfo info) {
        MarksScenario.frame((Minecraft) (Object) this);
    }

    /**
     * A client scenario's window is never shown: the game creates it hidden and shows it at the end of its
     * constructor, so skipping that call keeps an unattended run from taking the focus and the mouse while frames
     * still render off screen. Only an unattended scenario run ({@link ClientScenarioRun}) skips it.
     */
    @WrapWithCondition(method = "<init>",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwShowWindow(J)V"))
    private static boolean digicube$showWindow(long window) {
        return !ClientScenarioRun.active();
    }
}
