package com.digicube.fabric.client.party;

import com.digicube.fabric.client.digivice.AnalyzerNews;
import com.digicube.mode.DigiCubeMode;
import com.digicube.mode.DigiCubeModePayload;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.digivice.DigiviceScreen;
import com.digicube.party.PartyActionPayload;
import com.digicube.party.PartyMemberView;
import com.digicube.party.PartyRoster;
import com.digicube.party.PartySnapshotPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.List;

/**
 * The party as this client knows it, which the party screens (the Digivice, the command wheel) read and ask through:
 * the last snapshot and the world's mode, the selected slot, the partner aimed at, the Analyzer's and the SCAN page's
 * news, and the asks still out with the server. State is connection-scoped: the loader's client feeds it from the
 * server's payloads and the party keys, resets it on disconnect, and sends what it asks.
 */
public abstract class PartySession {
    PartySnapshotPayload snapshot = empty();
    /** The world's DigiCube Mode ({@link DigiCubeModePayload}); UNSET until the server has sent it. */
    DigiCubeMode mode = DigiCubeMode.UNSET;
    /** Client ticks since {@link #snapshot} arrived, so a countdown can continue between server updates. */
    int snapshotAge;
    /** The party slot the arrow keys have selected; always a filled slot while the party is not empty. */
    int selected;
    final PartyHud hud = new PartyHud();
    /** What the Analyzer recorded since connecting and the tamer has not opened yet. */
    final AnalyzerNews news = new AnalyzerNews();
    /** The Digitama ready to convert that the tamer has not looked at on the SCAN page yet. */
    final com.digicube.fabric.client.digivice.ScanNews scanNews = new com.digicube.fabric.client.digivice.ScanNews();
    /** The own deployed partner under the crosshair, or null. Static for the render mixins, like the rider's soft target. */
    static DigimonEntity aimed;
    KeyMapping wheelKey;
    /** The enemy on the crosshair when the wheel opened, that the selected partner would fight; what an order goes at without a target. */
    net.minecraft.world.entity.LivingEntity sighted;
    /** The partner the last attack order went to, so a refusal the server answers with is shown on its card. */
    java.util.UUID ordered;
    /** How long a refused order's reason stays on its partner's card, in ticks. */
    static final int NOTICE_TICKS = 40;
    /** The partner whose tree the Digivice should open on, once the server opens it: DIGIVOLVE before the choice. */
    java.util.UUID pendingTree;
    /** The Digitama the Digivice should open on, once the server opens it: one just taken in from the hand. */
    java.util.UUID pendingEgg;
    /** Client ticks since {@link #pendingTree} or {@link #pendingEgg} was asked for. */
    int pendingAge;

    static PartySnapshotPayload empty() {
        return new PartySnapshotPayload(false, 0, 0, List.of(), List.of(), "");
    }

    /** Whether the tamer picks {@code m}'s form in its tree before it digivolves: not bound yet, and not CLASSIC, where the raising picks. */
    public boolean picksForm(PartyMemberView m) {
        return m.lineId() == null && !mode.raises();
    }

    /** Opens the Digivice on {@code member}'s tree, where the tamer picks the form it digivolves into. */
    void openTree(PartyMemberView member) {
        pendingTree = member.id();
        pendingAge = 0;
        send(new PartyActionPayload(PartyActionPayload.OPEN, PartyActionPayload.NO_MEMBER, 0));
    }

    /** The tree the Digivice was asked to open on, once; null when it was opened any other way, or the ask is stale. */
    public java.util.UUID takePendingTree() {
        java.util.UUID tree = pendingAge <= PENDING_TICKS ? pendingTree : null;
        pendingTree = null;
        return tree;
    }

    /**
     * A Digitama was taken into the Digivice from the hand: the Digivice opens on the Digispace, where it comes together.
     * An open Digivice turns to it; any other screen is left alone.
     */
    public void openEgg(java.util.UUID id) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof DigiviceScreen screen) { screen.arrive(id); return; }
        if (client.player == null || client.gui.screen() != null) return;
        pendingEgg = id;
        pendingAge = 0;
        send(new PartyActionPayload(PartyActionPayload.OPEN, PartyActionPayload.NO_MEMBER, 0));
    }

    /** The Digitama the Digivice was asked to open on, once; null when it was opened any other way, or the ask is stale. */
    public java.util.UUID takePendingEgg() {
        java.util.UUID egg = pendingAge <= PENDING_TICKS ? pendingEgg : null;
        pendingEgg = null;
        return egg;
    }

    /** An open request the server turned down is forgotten: the next snapshot comes well within this. */
    private static final int PENDING_TICKS = 40;

    public AnalyzerNews news() { return news; }
    public com.digicube.fabric.client.digivice.ScanNews scanNews() { return scanNews; }

    /** The enemy an attack order goes at when the partner has no target of its own, or null. */
    net.minecraft.world.entity.LivingEntity sighted() {
        return sighted != null && sighted.isAlive() && !sighted.isRemoved() ? sighted : null;
    }

    /** The partner {@code id} as this client sees it, or null while it is out of sight: its tiles' clocks come from the attacks it was seen to start. */
    DigimonEntity partner(java.util.UUID id) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return null;
        for (var entity : client.level.entitiesForRendering()) if (entity instanceof DigimonEntity digimon && digimon.getUUID().equals(id)) return digimon;
        return null;
    }

    /** Orders {@code member} to cast the attack in its sheet slot {@code slot}; a refusal the server answers with lands on its card. */
    void orderAttack(PartyMemberView member, int slot) {
        ordered = member.id();
        send(new PartyActionPayload(PartyActionPayload.ATTACK, member.id(), slot));
    }

    /** Puts {@code member}'s attack in {@code slot} on AUTO or on manual. The wheel shows the flip at once; the next snapshot confirms it. */
    void setAuto(PartyMemberView member, int slot, boolean auto) {
        send(new PartyActionPayload(PartyActionPayload.AUTO_ATTACK, member.id(), PartyActionPayload.autoValue(slot, auto)));
        PartyMemberView flipped = member.withManual(slot, !auto);
        snapshot = new PartySnapshotPayload(false, snapshot.page(), snapshot.total(),
                snapshot.party().stream().map(m -> m.id().equals(member.id()) ? flipped : m).toList(), snapshot.collection(), "", snapshot.known(), snapshot.marks());
    }

    /** Shows why an order was not given on {@code member}'s card for a moment; the wheel's caption shows it while the wheel is open. */
    void notice(java.util.UUID member, String text) { hud.notice(member, text, NOTICE_TICKS); }

    /** The reason still shown for {@code member}, or null. */
    String notice(java.util.UUID member) { return hud.notice(member); }

    /** Whether the wheel, open on {@code member}, may offer Ride: it is the partner aimed at, and it would take its owner now. */
    boolean rideable(PartyMemberView member) {
        Minecraft client = Minecraft.getInstance();
        return aimed != null && client.player != null && member.id().equals(aimed.getUUID()) && aimed.canGiveRide(client.player);
    }

    boolean[] filled() {
        boolean[] filled = new boolean[PartyRoster.PARTY_SIZE];
        for (PartyMemberView member : snapshot.party()) {
            if (member.slot() >= 0 && member.slot() < filled.length) filled[member.slot()] = true;
        }
        return filled;
    }

    /** The party member in {@code slot}, or null for an empty slot. */
    PartyMemberView member(int slot) {
        for (PartyMemberView member : snapshot.party()) if (member.slot() == slot) return member;
        return null;
    }

    /** The filled slot {@code step} places from the selection, wrapping; the selection itself when it is the only one. */
    int neighbour(int step) { return PartyHudReadout.nextSelection(filled(), selected, step); }
    void selectNext() { selected = neighbour(1); }
    int selected() { return selected; }
    KeyMapping wheelKey() { return wheelKey; }

    public PartySnapshotPayload snapshot() { return snapshot; }

    /** The world's DigiCube Mode, as the server sent it on joining; UNSET until then. */
    public DigiCubeMode mode() { return mode; }
    public int snapshotAge() { return snapshotAge; }

    /** Sends {@code payload} to the server, when it takes party actions. */
    public abstract void send(PartyActionPayload payload);
}
