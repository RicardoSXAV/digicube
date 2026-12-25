package com.digicube.neoforge.bind;

import com.digicube.command.DigiCubeCommands;
import com.digicube.dev.ClipViewer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Fabric API {@code command.v2} on NeoForge: the {@code /digicube} commands and, in development, the clip viewer's.
 * {@link RegisterCommandsEvent} is posted on the game bus where Fabric fires {@code CommandRegistrationCallback}: once
 * per {@code Commands} construction, on the logical server, after every vanilla command and before the dispatcher's
 * result consumer is set.
 */
public final class CommandBinding {

    private CommandBinding() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> {
            DigiCubeCommands.register(event.getDispatcher());
            ClipViewer.register(event.getDispatcher());
        });
    }
}
