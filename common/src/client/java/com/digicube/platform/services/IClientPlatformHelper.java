package com.digicube.platform.services;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * The client half of {@link IPlatformHelper}: things only a client does that every mod loader can do, but each does
 * differently.
 *
 * <p>Client code calls these through {@link com.digicube.platform.ClientServices#PLATFORM}; each loader module
 * ships its own implementation, declared in its {@code META-INF/services/} like the common one. Only a client ever
 * loads it.
 */
public interface IClientPlatformHelper {

    /** The key {@code mapping} is bound to now, as set in Controls; vanilla has no getter for it. */
    InputConstants.Key boundKey(KeyMapping mapping);

    /** Whether the server takes payloads of {@code type}: it registered their channel. */
    boolean canSendToServer(CustomPacketPayload.Type<?> type);

    /**
     * Sends {@code payload} to the server. Each loader owns the transport; the caller asks
     * {@link #canSendToServer} first wherever the server may not take it.
     */
    void sendToServer(CustomPacketPayload payload);

    /** A new key for per-frame data on render states ({@link RenderDataKey}); each call makes a slot of its own. */
    <T> RenderDataKey<T> renderDataKey();

    /** Whether {@code state} carries data under {@link RenderDataKey}s; every entity and level render state does. */
    boolean carriesRenderData(Object state);

    /** The widgets on {@code screen}, in the order it added them; vanilla keeps the list to itself. */
    List<AbstractWidget> widgets(Screen screen);

    /** The font {@code screen} draws its text with. */
    Font font(Screen screen);
}
