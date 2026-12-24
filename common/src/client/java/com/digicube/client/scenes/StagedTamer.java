package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerRecord;
import com.digicube.analyzer.AnalyzerSavedData;
import com.digicube.digimon.CombatMark;
import com.digicube.digimon.DigimonFamilies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digivice.Digivices;
import com.digicube.entity.DigimonEntity;
import com.digicube.party.PartyManager;
import com.digicube.party.PartyMember;
import com.digicube.party.PartySavedData;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.digicube.scan.Scan;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The tamer of the scenes world, staged on the integrated server by the {@code tamer} group ({@link TamerScenes}) through
 * the game's own code, and found as it left it by every group after that one: the Digivice in the first hotbar slot
 * (given as {@code /give} gives one), a party of three out in front of the camera, a reserve of three and a Digitama in
 * the Digivice, an Analyzer record with marks, and data in every family's scan bar. Every Digimon has a fixed UUID,
 * species, level and name, so what is seeded from them (the Digispace island's herd) is the same on every run. The
 * level stays frozen: stepping it lets the party move.
 */
public final class StagedTamer {

    /**
     * One staged Digimon.
     *
     * @param mark where a party member stands, facing the camera; null for one in the Digivice
     */
    public record Member(UUID id, Identifier species, int level, String name, Vec3 mark) {}

    /** Slots 0 to 2. Ember stands under the crosshair; Volt is old enough to digivolve. */
    public static final List<Member> PARTY = List.of(
            member("agumon", 14, "Ember", 0.5, 4.5),
            member("gabumon", 9, "Frost", -2.5, 6.5),
            member("tentomon", 20, "Volt", 3.5, 6.5));
    /** In the Digivice, in this order. */
    public static final List<Member> RESERVE = List.of(
            member("koromon", 4, "Pip"),
            member("elecmon", 11, "Static"),
            member("betamon", 7, "Ripple"));
    /** The Digitama waiting in the Digivice: Bukamon's family. */
    public static final UUID DIGITAMA = id("digitama");
    public static final Identifier DIGITAMA_FAMILY = Constants.id("pukamon");
    /** On the Analyzer's record besides the tamer's own Digimon: species seen in the wild, and marks. */
    public static final List<Identifier> SEEN = List.of(Constants.id("greymon"), Constants.id("gotsumon"), Constants.id("gomamon"));
    public static final List<CombatMark> MARKS = List.of(CombatMark.COLD, CombatMark.CRACK, CombatMark.BURN);
    /** Data in each family's scan bar: Koromon's holds a Digitama's worth (CONVERT is open), the others part of one. */
    public static final Map<Identifier, Integer> SCAN = scan();

    private StagedTamer() {}

    private static Member member(String species, int level, String name, double x, double z) {
        return new Member(id(name), Constants.id(species), level, name, new Vec3(x, SceneWorld.Y, z));
    }

    private static Member member(String species, int level, String name) {
        return new Member(id(name), Constants.id(species), level, name, null);
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("digicube scenes tamer " + name).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<Identifier, Integer> scan() {
        Map<Identifier, Integer> scan = new LinkedHashMap<>();
        scan.put(Constants.id("koromon"), 100);
        scan.put(Constants.id("tsunomon"), 64);
        scan.put(Constants.id("mochimon"), 30);
        scan.put(Constants.id("pukamon"), 45);
        scan.put(Constants.id("pyocomon"), 80);
        return scan;
    }

    /** The one player of the scenes world. */
    static ServerPlayer tamer(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.size() != 1) throw new IllegalStateException("the scenes world has " + players.size() + " players, not one");
        return players.getFirst();
    }

    /**
     * Server thread, once: stages the tamer, who must have no Digimon yet and stand on the camera's spot, and leaves them
     * there. Nothing it records is announced, so no toast comes of it.
     */
    static void stage(MinecraftServer server) {
        ServerPlayer tamer = tamer(server);
        ServerLevel level = tamer.level();
        PartySavedData parties = PartySavedData.get(server);
        UUID owner = tamer.getUUID();
        if (!parties.roster().owned(owner).isEmpty()) throw new IllegalStateException("the tamer already has Digimon");
        // The party comes out of the Digivice, so it goes into the hand first.
        Digivices.replace(tamer, new ItemStack(DCItems.DIGIVICE));
        for (int slot = 0; slot < PARTY.size(); slot++) deploy(tamer, parties, PARTY.get(slot), slot);
        for (Member member : RESERVE) {
            PartyMember stored = PartyManager.give(tamer, digimon(level, member, 0.0F));
            if (stored.active()) throw new IllegalStateException(member.name() + " left the Digivice");
        }
        PartyMember egg = PartyManager.giveDigitama(tamer, DIGITAMA_FAMILY, DIGITAMA);
        if (egg == null || !egg.egg()) throw new IllegalStateException("no Digitama of " + DIGITAMA_FAMILY);
        record(server, tamer, parties);
        tamer.teleportTo(level, SceneWorld.X, SceneWorld.Y, SceneWorld.Z, Set.of(), SceneWorld.YAW, SceneWorld.PITCH, true);
    }

    /**
     * Brings {@code member} out of the Digivice into {@code slot} on its mark, as the game brings a partner out: in front
     * of its tamer, facing the way the tamer faces. The tamer stands behind the mark facing the camera for it.
     */
    private static void deploy(ServerPlayer tamer, PartySavedData parties, Member member, int slot) {
        float facing = 180.0F;
        DigimonEntity digimon = digimon(tamer.level(), member, facing);
        // PartyManager places a partner this far ahead of its tamer when the spot is free.
        int ahead = Math.max(2, (int) Math.ceil(digimon.getBbWidth()));
        tamer.teleportTo(tamer.level(), member.mark().x, member.mark().y, member.mark().z + ahead, Set.of(), facing, 0.0F, true);
        PartyMember partner = PartyManager.give(tamer, digimon);
        DigimonEntity out = PartyManager.live(parties, partner);
        if (partner.slot() != slot || out == null || out.position().distanceToSqr(member.mark()) > 1.0E-6) {
            throw new IllegalStateException(member.name() + " came out in slot " + partner.slot() + " at "
                    + (out == null ? "none" : out.position()) + ", not slot " + slot + " at " + member.mark());
        }
    }

    /** The individual {@code member} as the game makes one: its species and level, named, turned to {@code yaw}. */
    private static DigimonEntity digimon(ServerLevel level, Member member, float yaw) {
        DigimonEntity digimon = DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
        if (digimon == null) throw new IllegalStateException("no Digimon entity for " + member.name());
        digimon.setUUID(member.id());
        digimon.initializeAs(DigimonSpeciesRegistry.getOrThrow(member.species()), member.level());
        digimon.setCustomName(Component.literal(member.name()));
        Vec3 at = member.mark() == null ? Vec3.ZERO : member.mark();
        digimon.snapTo(at.x, at.y, at.z, yaw, 0.0F);
        return digimon;
    }

    /**
     * The Analyzer's record (the tamer's own Digimon, {@link #SEEN} and {@link #MARKS}) and the scan bars, set without an
     * announcement. Every family on the record has its bar staged, so the Analyzer's next look sights none anew.
     */
    private static void record(MinecraftServer server, ServerPlayer tamer, PartySavedData parties) {
        UUID owner = tamer.getUUID();
        Set<Identifier> species = new TreeSet<>(PartyManager.knownSpecies(parties, owner));
        species.addAll(SEEN);
        AnalyzerSavedData analyzer = AnalyzerSavedData.get(server);
        AnalyzerRecord record = analyzer.open(owner, species);
        MARKS.forEach(record::add);
        analyzer.setDirty();
        for (Identifier id : species) {
            Identifier family = DigimonFamilies.of(id);
            if (family != null && !SCAN.containsKey(family)) throw new IllegalStateException("no scan bar staged for " + family);
        }
        SCAN.forEach((family, data) -> Scan.set(tamer, family, data));
        parties.session(owner).sync.invalidate();
    }
}
