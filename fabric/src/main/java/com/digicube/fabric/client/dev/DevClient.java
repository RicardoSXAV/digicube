package com.digicube.fabric.client.dev;

import com.digicube.Constants;
import com.digicube.dev.BattleTest;
import com.digicube.dev.DevActionPayload;
import com.digicube.dev.DevStatePayload;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.platform.ClientServices;
import com.digicube.platform.Services;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;

/**
 * Client side of the developer panel, alive only in a development environment. The panel has
 * no key: it opens from the gear on the command wheel ({@link DevGear}) and closes with Esc.
 * This object is what survives between openings ({@link DevSession}): it declares the tabs,
 * receives the fight readout the server sends and draws it, and sends the panel's actions.
 */
public final class DevClient extends DevSession {
    /** A fight readout older than this was abandoned by the server (it syncs every few ticks). */
    private static final int STALE_TICKS = 60;

    public void init() {
        if (!Services.PLATFORM.isDevelopmentEnvironment()) return;
        instance = this;
        DevCatalog.declare(this);
        index = DevSearch.index(tabs);
        List<DigimonSpecies> fighters = DigimonSpeciesRegistry.all().stream().filter(DigimonSpecies::canFight).toList();
        sideA.add(new Fighter(pick(fighters, "agumon", 0)));
        sideB.add(new Fighter(pick(fighters, "gabumon", 1)));

        ClientPlayNetworking.registerGlobalReceiver(DevStatePayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    battle = payload.state().getCompound(BattleTest.BATTLE).orElse(null);
                    battleAge = 0;
                    if (!payload.reply().isEmpty()) {
                        DevTabs.Section to = asked != null ? asked : battleSection;
                        asked = null;
                        if (to != null) to.status(payload.reply().toUpperCase(Locale.ROOT));
                    }
                }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> battle = null);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (battle != null && ++battleAge > STALE_TICKS) battle = null;
        });
        com.digicube.fabric.client.FabricHud.after(com.digicube.client.HudPlacements.Anchor.HOTBAR, Constants.id("dev_battle"), (graphics, delta) -> {
            Minecraft client = Minecraft.getInstance();
            if (battle == null || client.player == null || client.gui.hud.isHidden() || client.gui.screen() instanceof DevPanelScreen) return;
            BattleReadout.draw(graphics, client.font, client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScale(), battle, battleAge);
        });
    }

    private static Identifier pick(List<DigimonSpecies> fighters, String preferred, int fallback) {
        return DigimonSpeciesRegistry.get(Constants.id(preferred)).filter(DigimonSpecies::canFight).map(DigimonSpecies::id)
                .orElse(fighters.size() > fallback ? fighters.get(fallback).id() : null);
    }

    @Override
    void send(String action, CompoundTag args) {
        if (ClientServices.PLATFORM.canSendToServer(DevActionPayload.TYPE)) ClientServices.PLATFORM.sendToServer(new DevActionPayload(action, args));
    }
}
