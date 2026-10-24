package com.digicube.fabric.client;

import com.digicube.platform.services.IClientPlatformHelper;
import com.digicube.platform.services.RenderDataKey;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** Fabric's client-only services, listed in {@code META-INF/services/}; only the client loads them. */
public final class FabricClientPlatformHelper implements IClientPlatformHelper {

    @Override
    public InputConstants.Key boundKey(KeyMapping mapping) {
        return KeyMappingHelper.getBoundKeyOf(mapping);
    }

    @Override
    public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
        return ClientPlayNetworking.canSend(type);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public <T> RenderDataKey<T> renderDataKey() {
        return new DataKey<>(RenderStateDataKey.create());
    }

    @Override
    public boolean carriesRenderData(Object state) {
        return state instanceof FabricRenderState;
    }

    @Override
    public List<AbstractWidget> widgets(Screen screen) {
        return Screens.getWidgets(screen);
    }

    @Override
    public Font font(Screen screen) {
        return Screens.getFont(screen);
    }

    /** A neutral key over Fabric's own, on the states Fabric makes {@link FabricRenderState}s. */
    private record DataKey<T>(RenderStateDataKey<T> key) implements RenderDataKey<T> {

        @Override
        public T get(Object state) {
            return ((FabricRenderState) state).getData(key);
        }

        @Override
        public void set(Object state, T value) {
            ((FabricRenderState) state).setData(key, value);
        }
    }
}
