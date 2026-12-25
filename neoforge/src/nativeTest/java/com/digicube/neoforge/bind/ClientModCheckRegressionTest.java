package com.digicube.neoforge.bind;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** Which clients a NeoForge server with DigiCube refuses, and the message a client without any translation shows. */
public final class ClientModCheckRegressionTest {

    public static void main(String[] args) {
        // Another process: only a NeoForge client with DigiCube's channels enters.
        refuses("vanilla", true, false, ConnectionType.OTHER, false);
        refuses("Fabric naming DigiCube's channels, registries never synchronised", true, false, ConnectionType.OTHER, true);
        refuses("NeoForge without DigiCube", true, false, ConnectionType.NEOFORGE, false);
        refuses("NeoForge with DigiCube", false, false, ConnectionType.NEOFORGE, true);
        // The game's own client, in singleplayer or hosting a LAN world.
        for (ConnectionType type : ConnectionType.values()) {
            refuses("own client", false, true, type, true);
            refuses("own client", false, true, type, false);
        }
        reads(ConnectionType.OTHER, "This server requires NeoForge 26.2.0.1 and DigiCube 1.2.3 installed on your client!");
        reads(ConnectionType.NEOFORGE, "This server requires DigiCube 1.2.3 installed on your client!");
        System.out.println("[client-mod-check] PASS who is refused and what they read");
    }

    private static void refuses(String who, boolean expected, boolean memory, ConnectionType type, boolean channel) {
        if (ClientModCheck.refuses(memory, type, channel) != expected)
            throw new AssertionError(who + " should " + (expected ? "be refused" : "enter"));
    }

    /** The key is unknown here, as on the refused client, so what is read is the fallback that travels with it. */
    private static void reads(ConnectionType type, String expected) {
        Component message = ClientModCheck.message(type, "26.2.0.1", "1.2.3");
        if (!(message.getContents() instanceof TranslatableContents contents) || contents.getFallback() == null)
            throw new AssertionError("not a translation with a fallback: " + message);
        if (Language.getInstance().has(contents.getKey())) throw new AssertionError("translated: " + contents.getKey());
        if (!message.getString().equals(expected)) throw new AssertionError("reads: " + message.getString());
    }
}
