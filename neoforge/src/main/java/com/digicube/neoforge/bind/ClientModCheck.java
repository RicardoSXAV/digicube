package com.digicube.neoforge.bind;

import com.digicube.Constants;
import com.digicube.registry.DCPayloads;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * The server's refusal of a client without DigiCube, which Fabric API's registry sync makes on Fabric: DigiCube's
 * items and entities travel by registry id, and a client without them fails to read the first one it is sent.
 *
 * <p>NeoForge synchronises registries only with a NeoForge client, and its channel negotiation passes every client,
 * since DigiCube's channels are optional ({@link NetworkingBinding}: required ones would also keep a client with
 * DigiCube out of servers without it). So the server looks, during configuration and before the player is placed in
 * the world, for what only a NeoForge client with DigiCube has: a negotiated DigiCube channel.
 */
public final class ClientModCheck {

    private ClientModCheck() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterConfigurationTasksEvent.class, ClientModCheck::check);
    }

    /** The event comes after the negotiation and before any configuration task starts, so nothing is sent first. */
    private static void check(RegisterConfigurationTasksEvent event) {
        ServerConfigurationPacketListener listener = event.getListener();
        Connection connection = listener.getConnection();
        ConnectionType type = listener.getConnectionType();
        if (refuses(connection.isMemoryConnection(), type, hasDigiCube(connection))) {
            listener.disconnect(message(type, version("neoforge"), version(Constants.MOD_ID)));
        }
    }

    /**
     * Whether a client is turned away. The game's own client, in singleplayer or hosting a LAN world, shares this
     * process and its registries. A client that is not NeoForge's never synchronised its registries, so it is refused
     * even when it names DigiCube's channels, as a Fabric client may.
     */
    static boolean refuses(boolean memoryConnection, ConnectionType type, boolean digiCubeChannel) {
        return !memoryConnection && !(type.isNeoForge() && digiCubeChannel);
    }

    /**
     * What the refused client reads, naming what it lacks. A client without DigiCube has no translation of its own,
     * so the text travels as the fallback and the keys have no line in the lang file, which it could never read.
     */
    static Component message(ConnectionType type, String neoForge, String digiCube) {
        return type.isNeoForge()
                ? Component.translatableWithFallback("multiplayer.digicube.mod_required",
                        "This server requires DigiCube %s installed on your client!", digiCube)
                : Component.translatableWithFallback("multiplayer.digicube.loader_and_mod_required",
                        "This server requires NeoForge %s and DigiCube %s installed on your client!", neoForge, digiCube);
    }

    /** Any channel answers: a client with another set of them still has the mod, and every send checks its own. */
    private static boolean hasDigiCube(Connection connection) {
        return DCPayloads.CLIENTBOUND.stream()
                .anyMatch(entry -> NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY, entry.type().id()));
    }

    private static String version(String modId) {
        return ModList.get().getModContainerById(modId).orElseThrow().getModInfo().getVersion().toString();
    }
}
