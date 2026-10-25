package com.digicube.neoforge.client;

import com.digicube.Constants;
import com.digicube.platform.services.IClientPlatformHelper;
import com.digicube.platform.services.RenderDataKey;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.extensions.IRenderStateExtension;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.List;

/** NeoForge's client-only services, listed in {@code META-INF/services/}; only the client loads them. */
public final class NeoForgeClientPlatformHelper implements IClientPlatformHelper {

    @Override
    public InputConstants.Key boundKey(KeyMapping mapping) {
        // NeoForge patches KeyMapping with IKeyMappingExtension, whose getKey() is the key bound now.
        return mapping.getKey();
    }

    @Override
    public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(type);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public <T> RenderDataKey<T> renderDataKey() {
        // Render-state keys use object identity; each call creates a separate slot with the same diagnostic name.
        return new DataKey<>(new ContextKey<>(Constants.id("render_data")));
    }

    @Override
    public boolean carriesRenderData(Object state) {
        return state instanceof IRenderStateExtension;
    }

    @Override
    public List<AbstractWidget> widgets(Screen screen) {
        // Fabric's widget list iterates renderables, which can differ from the screen's input children.
        return screen.renderables.stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).toList();
    }

    @Override
    public Font font(Screen screen) {
        return screen.getFont();
    }

    /** A neutral key over NeoForge's identity-keyed data on entity and level render states. */
    private record DataKey<T>(ContextKey<T> key) implements RenderDataKey<T> {

        @Override
        public T get(Object state) {
            return ((IRenderStateExtension) state).getRenderData(key);
        }

        @Override
        public void set(Object state, T value) {
            ((IRenderStateExtension) state).setRenderData(key, value);
        }
    }
}
