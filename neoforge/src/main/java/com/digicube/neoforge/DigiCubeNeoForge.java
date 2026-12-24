package com.digicube.neoforge;

import com.digicube.Constants;
import com.digicube.DigiCube;
import com.digicube.neoforge.bind.AttachmentBinding;
import com.digicube.neoforge.bind.ClientModCheck;
import com.digicube.neoforge.bind.CommandBinding;
import com.digicube.neoforge.bind.CreativeTabBinding;
import com.digicube.neoforge.bind.DeathDropBinding;
import com.digicube.neoforge.bind.EntityBinding;
import com.digicube.neoforge.bind.EntityEventBinding;
import com.digicube.neoforge.bind.EventLifecycleBinding;
import com.digicube.neoforge.bind.EventPlayerBinding;
import com.digicube.neoforge.bind.GameRuleBinding;
import com.digicube.neoforge.bind.LoaderBinding;
import com.digicube.neoforge.bind.NetworkingBinding;
import com.digicube.neoforge.bind.ObjectBuilderBinding;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.RegisterEvent;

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
        // The DC* registries register in their static initialisers, and NeoForge takes entries only while its register
        // events fire (attributes first): the shared init runs in that first one, once.
        modBus.addListener(RegisterEvent.class, event -> {
            if (event.getRegistryKey().equals(Registries.ATTRIBUTE)) DigiCube.init();
        });
        // One binding per Fabric API family, in the order DigiCubeFabric first uses each.
        LoaderBinding.init(modBus);
        ObjectBuilderBinding.init(modBus);
        NetworkingBinding.init(modBus);
        AttachmentBinding.init(modBus);
        GameRuleBinding.init(modBus);
        EventLifecycleBinding.init(modBus);
        EntityEventBinding.init(modBus);
        CreativeTabBinding.init(modBus);
        EventPlayerBinding.init(modBus);
        CommandBinding.init(modBus);
        EntityBinding.init(modBus);
        // Not a Fabric API family: where NeoForge's patched vanilla drops a dead player's items differently.
        DeathDropBinding.init(modBus);
        // Fabric API's registry sync refuses a client without DigiCube; NeoForge leaves that to the mod.
        ClientModCheck.init(modBus);
    }
}
