package com.digicube.fabric.client.digivice;

import com.digicube.digivice.DigiviceCursorPayload;
import com.digicube.digivice.DigiviceRecallPayload;
import com.digicube.digivice.Digivices;
import com.digicube.platform.ClientServices;
import com.digicube.registry.DCItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import java.util.Objects;
import java.util.UUID;

/**
 * Tells the server when the creative inventory's cursor, which only the client knows, carries the player's Digivice,
 * so dragging it between slots does not send the partners to the Digispace.
 */
public final class DigiviceCursor {
    private static UUID reported;
    private DigiviceCursor() {}

    /** Starts the connection with no reported creative cursor. */
    public static void joined() {
        reported = null;
    }

    /** Reports creative cursor changes after the client tick. */
    public static void tick(Minecraft client) {
        UUID token = null;
        if (client.player != null && client.player.isCreative() && client.gui.screen() instanceof CreativeModeInventoryScreen screen) {
            var carried = screen.getMenu().getCarried();
            if (carried.is(DCItems.DIGIVICE)) token = Digivices.token(carried);
        }
        if (Objects.equals(token, reported) || client.player == null || !ClientServices.PLATFORM.canSendToServer(DigiviceCursorPayload.TYPE)) return;
        reported = token;
        ClientServices.PLATFORM.sendToServer(new DigiviceCursorPayload(token == null ? DigiviceRecallPayload.NO_TOKEN : token));
    }

}
