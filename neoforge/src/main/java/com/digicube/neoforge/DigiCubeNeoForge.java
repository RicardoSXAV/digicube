package com.digicube.neoforge;

import com.digicube.Constants;
import com.digicube.neoforge.bind.CommandBinding;
import com.digicube.neoforge.bind.CreativeTabBinding;
import com.digicube.neoforge.bind.EntityBinding;
import com.digicube.neoforge.bind.EventLifecycleBinding;
import com.digicube.neoforge.bind.EventPlayerBinding;
import com.digicube.neoforge.bind.GameRuleBinding;
import com.digicube.neoforge.bind.LoaderBinding;
import com.digicube.neoforge.bind.NetworkingBinding;
import com.digicube.neoforge.bind.ObjectBuilderBinding;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge entry point (both client and dedicated server), the counterpart of the Fabric
 * module's {@code DigiCubeFabric}.
 *
 * <p>Keep this thin. Its job is to hand control to the shared initialisers and to subscribe
 * the handful of things that only exist on NeoForge.
 */
@Mod(Constants.MOD_ID)
public final class DigiCubeNeoForge {

    public DigiCubeNeoForge(IEventBus modBus) {
        // One binding per Fabric API family, in the order DigiCubeFabric first uses each.
        LoaderBinding.init(modBus);
        ObjectBuilderBinding.init(modBus);
        NetworkingBinding.init(modBus);
        GameRuleBinding.init(modBus);
        EventLifecycleBinding.init(modBus);
        CreativeTabBinding.init(modBus);
        EventPlayerBinding.init(modBus);
        CommandBinding.init(modBus);
        EntityBinding.init(modBus);
    }
}
