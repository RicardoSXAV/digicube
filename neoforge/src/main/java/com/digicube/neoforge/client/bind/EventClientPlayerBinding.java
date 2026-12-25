package com.digicube.neoforge.client.bind;

import com.digicube.fabric.client.party.RiderControls;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.bus.api.IEventBus;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fabric API {@code event.client.player} on NeoForge: the attack key, before vanilla handles it.
 *
 * <p>Fabric's {@code ClientPreAttackCallback} runs in {@code Minecraft.handleKeybinds}, before the first
 * {@code isUsingItem} check, on every tick the attack key is held or has presses waiting; a listener answering true
 * makes {@code startAttack} return false at its head (no swing, no attack, no block hit) and {@code continueAttack}
 * stop breaking the block and return at its head, until the next round. NeoForge's
 * {@code InputEvent.InteractionKeyMappingTriggered} comes later, inside both methods and past their early returns, and
 * cancelling it neither stops a block already being broken nor keeps {@code continueAttack} from resetting the miss
 * time. So {@code com.digicube.neoforge.mixin.client.MixinMinecraftPreAttack} asks {@link #preAttack} at Fabric's
 * point and cancels Fabric's two heads itself.
 *
 * <p>The list is this client's pre-attack listeners, the counterpart of Fabric's event: filled once, in the order the
 * Fabric client registers them, while the client entry runs.
 */
public final class EventClientPlayerBinding {

    /** One listener of the attack key: true takes the attack away from vanilla this round. */
    @FunctionalInterface
    public interface PreAttack {
        boolean onPreAttack(Minecraft minecraft, LocalPlayer player, int clicks);
    }

    private static final List<PreAttack> PRE_ATTACK = new CopyOnWriteArrayList<>();

    private EventClientPlayerBinding() {}

    public static void init(IEventBus modBus) {
        // The attack button belongs to the mount while the rider's hand is free; use belongs to MixinMinecraft.
        PRE_ATTACK.add((minecraft, player, clicks) -> RiderControls.takesMouse());
    }

    /** Whether a listener takes the attack: the first one that does ends the round, as Fabric's invoker does. */
    public static boolean preAttack(Minecraft minecraft, LocalPlayer player, int clicks) {
        for (PreAttack listener : PRE_ATTACK) {
            if (listener.onPreAttack(minecraft, player, clicks)) return true;
        }
        return false;
    }
}
