package com.digicube.neoforge.client.bind;

import com.digicube.fabric.client.AerialMountClient;
import com.digicube.fabric.client.FlightFeel;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.digivice.DigitamaVisuals;
import com.digicube.fabric.client.digivice.DigiviceCursor;
import com.digicube.fabric.client.digivice.DigiviceLocator;
import com.digicube.fabric.client.evolution.EvolutionAudio;
import com.digicube.fabric.client.mode.ModeScreenShots;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.party.RiderControls;
import com.digicube.fabric.client.render.BodyLightTerrain;
import com.digicube.fabric.client.render.BodyLights;
import com.digicube.fabric.client.render.BreathAudio;
import com.digicube.fabric.client.render.BurnedVisuals;
import com.digicube.fabric.client.render.GlideVisuals;
import com.digicube.fabric.client.render.HoofBeats;
import com.digicube.fabric.client.render.InkedVisuals;
import com.digicube.fabric.client.render.PawFalls;
import com.digicube.fabric.client.render.ShockedBodies;
import com.digicube.fabric.client.render.ShotAudio;
import com.digicube.fabric.client.render.SpinAudio;
import com.digicube.fabric.client.render.Stomps;
import com.digicube.fabric.client.render.SwimWake;
import com.digicube.fabric.client.render.WetSurfaces;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.platform.Services;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.lifecycle.ClientStartedEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Fabric API {@code client.event.lifecycle.v1} on NeoForge: client ticks and the client starting.
 *
 * <p>Fabric starts and ends a client tick at the head and at the return of {@code Minecraft.tick}, from the first tick
 * on. NeoForge's {@code ClientTickEvent} differs in all three: it skips every tick until the game has finished
 * loading, its {@code Pre} comes after the tick counter moves, and its {@code Post} comes before the shared
 * end-of-tick hook ({@code com.digicube.mixin.MixinMinecraft}, the client scenarios), where Fabric's end comes after
 * it. So {@code com.digicube.neoforge.mixin.MixinMinecraftTicks} calls {@link #startClientTick} and
 * {@link #endClientTick} from Fabric's two points instead. The client starting is NeoForge's
 * {@link ClientStartedEvent}, posted where Fabric's is: in {@code Minecraft.run}, on the render thread, before the
 * first frame. The client stopping is its {@link ClientStoppingEvent}, in {@code Minecraft.exitWorldAndClose} right
 * before the "Stopping!" line that Fabric's follows.
 *
 * <p>The two lists are this client's tick listeners, the counterpart of Fabric's events: filled once, in the order the
 * Fabric client registers them, while the client entry runs, and read on every tick.
 */
public final class ClientEventLifecycleBinding {

    private static final List<Consumer<Minecraft>> START = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Minecraft>> END = new CopyOnWriteArrayList<>();

    private ClientEventLifecycleBinding() {}

    public static void init(IEventBus modBus, EvolutionAudio evolutionAudio, BreathAudio breathAudio, PartyClient party,
                            StarterClient starter, DigiviceLocator locator, DevClient dev, AerialMountClient aerialMount,
                            ShotAudio shotAudio) {
        END.add(evolutionAudio::tick);
        END.add(breathAudio::tick);
        END.add(RiderControls::tick);
        NeoForge.EVENT_BUS.addListener(ClientStartedEvent.class, event -> party.movePickBlock(event.getClient()));
        END.add(party::handleKeys);
        END.add(party::tick);
        END.add(starter::tick);
        // The screenshot clock only for an explicitly enabled development run.
        if ("1".equals(System.getenv("DIGICUBE_MODE_SHOTS")) && Services.PLATFORM.isDevelopmentEnvironment()) {
            ModeScreenShots shots = new ModeScreenShots();
            END.add(shots::tick);
        }
        END.add(client -> locator.tick());
        END.add(DigitamaVisuals::tick);
        END.add(DigiviceCursor::tick);
        if (Services.PLATFORM.isDevelopmentEnvironment()) END.add(client -> dev.tick());
        START.add(aerialMount::tick);
        START.add(GlideVisuals::tick);
        END.add(FlightFeel::tick);
        END.add(InkedVisuals::tick);
        END.add(BodyLights::tick);
        NeoForge.EVENT_BUS.addListener(ClientStoppingEvent.class, event -> {
            if (BodyLightTerrain.available()) BodyLights.get().close();
        });
        END.add(BurnedVisuals::tick);
        END.add(ShockedBodies::tick);
        END.add(shotAudio::tick);
        END.add(HoofBeats::tick);
        END.add(Stomps::tick);
        END.add(PawFalls::tick);
        END.add(SwimWake::tick);
        END.add(WetSurfaces::tick);
        END.add(SpinAudio::tick);
    }

    /** The start of a client tick, before anything of vanilla's: Fabric's {@code START_CLIENT_TICK}. */
    public static void startClientTick(Minecraft client) {
        for (Consumer<Minecraft> listener : START) listener.accept(client);
    }

    /** The end of a client tick, after the shared end-of-tick hook: Fabric's {@code END_CLIENT_TICK}. */
    public static void endClientTick(Minecraft client) {
        for (Consumer<Minecraft> listener : END) listener.accept(client);
    }
}
