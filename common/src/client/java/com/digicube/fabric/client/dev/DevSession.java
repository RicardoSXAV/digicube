package com.digicube.fabric.client.dev;

import com.digicube.dev.BattleRoster;
import com.digicube.dev.BattleTest;
import com.digicube.digimon.Progression;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the developer panel keeps between openings, alive only in a development environment: the declared tabs, which
 * tab and sections were open, the Battle Testing picks, and the fight readout the server sends. The panel and its
 * bodies read and change it; the loader's client declares it, feeds it the readout and sends the panel's actions.
 */
public abstract class DevSession {
    static DevSession instance;

    /** The panel's client, or null outside a development environment. */
    public static DevSession get() { return instance; }

    final DevTabs tabs = new DevTabs();
    List<DevSearch.Entry> index = List.of();

    // what the panel remembers between openings
    int tab, firstTab;
    final Map<DevTabs.Tab, Integer> scroll = new HashMap<>();
    final Set<DevTabs.Section> collapsed = new HashSet<>();

    // Battle Testing sides; the species list is static, so they survive worlds too
    final List<Fighter> sideA = new ArrayList<>(), sideB = new ArrayList<>();
    DevTabs.Section battleSection, analyzerSection;
    /** The section whose action is out with the server; its reply lands there. */
    DevTabs.Section asked;

    /** One kind on a Battle Testing side: how many of which Digimon at which level; no species yet while being picked. */
    static final class Fighter {
        Identifier species;
        int level = Progression.CHAMPION_LEVEL, count = 1;

        Fighter(Identifier species) { this.species = species; }

        BattleRoster.Entry entry() { return new BattleRoster.Entry(species.toString(), level, count); }
    }

    /** The running fight as {@link BattleTest} describes it, or null. */
    CompoundTag battle;
    int battleAge;

    boolean fighting() { return battle != null; }

    /** Both sides have a Digimon in every row. */
    boolean ready() {
        return !sideA.isEmpty() && !sideB.isEmpty() && sideA.stream().allMatch(f -> f.species != null) && sideB.stream().allMatch(f -> f.species != null);
    }

    static ListTag write(List<Fighter> side) {
        return BattleRoster.write(side.stream().map(Fighter::entry).toList());
    }

    /** Sends the panel's action {@code action} with {@code args} to the server, when it takes them. */
    abstract void send(String action, CompoundTag args);

    /** {@link #send}, with the reply shown on {@code from}. */
    void send(String action, CompoundTag args, DevTabs.Section from) {
        asked = from;
        send(action, args);
    }
}
