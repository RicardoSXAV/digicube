package com.digicube.party;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.Progression;
import com.digicube.digimon.EvolutionRules;
import com.digicube.entity.EvolutionController;
import com.digicube.entity.DigimonEntity;
import com.digicube.digivice.Digivices;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Server-authoritative storage, migration and deployment. Loader events only delegate here. */
public final class PartyManager {
    private PartyManager() {}

    /**
     * Test play: in creative a Champion given directly (no Rookie it came from) is deployed, selected and loaded like
     * any partner, and an evolved partner keeps its DigiSoul full (EvolutionController). Survival keeps every rule.
     */
    public static boolean creative(PartySavedData data, UUID owner) { return data.session(owner).creative; }

    /** A Champion with no Rookie return form is kept in the Digivice, except in creative. */
    public static boolean needsOrigin(PartySavedData data, PartyMember member) {
        return member.originRequired() && !creative(data, member.owner());
    }

    public static PartyMember give(ServerPlayer player, DigimonEntity digimon) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        data.session(player.getUUID()).creative = player.isCreative();
        digimon.setOwner(player);
        PartyMember member = remember(data, digimon);
        // Partners come out of the Digivice: without it they wait in the Digispace.
        if(needsOrigin(data,member)||away(player)){member.setSlot(-1);data.setDirty();return member;}
        // A cramped room must not force a large partner inside a wall. It stays selected
        // and waits for space, while subsequent gifts still respect the three-slot cap.
        if (member.active()) deploy(data, member, player);
        return member;
    }

    /**
     * A Digitama of {@code family} for {@code player}, from the scan: a level-1 individual of the family's first form
     * that waits {@link Progression#DIGITAMA_HATCH_TICKS} of its tamer's time online in the Digivice before it hatches,
     * and never takes a party slot until then.
     * @return the new member, or null when the species is missing
     */
    public static PartyMember giveDigitama(ServerPlayer player, net.minecraft.resources.Identifier family) {
        return giveDigitama(player, family, null);
    }

    /** {@link #giveDigitama(ServerPlayer, net.minecraft.resources.Identifier)} as the individual {@code id}; null makes a new one. */
    public static PartyMember giveDigitama(ServerPlayer player, net.minecraft.resources.Identifier family, UUID id) {
        var species = DigimonSpeciesRegistry.get(family).orElse(null);
        DigimonEntity entity = species == null ? null : DCEntityTypes.DIGIMON.create(player.level(), EntitySpawnReason.COMMAND);
        if (entity == null) return null;
        if (id != null) entity.setUUID(id);
        entity.initializeAs(species, Progression.MIN_LEVEL);
        entity.setOwner(player);
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = new PartyMember(entity.getUUID(), player.getUUID(), species.id(), "", entity.getHealth(), entity.getMaxHealth(),
                entity.getLevel(), 0, -1, entity.getPartyGeneration(), save(entity), 0, false, Progression.DIGITAMA_HATCH_TICKS);
        data.roster().add(member);
        data.session(player.getUUID()).sync.invalidate();
        data.setDirty();
        return member;
    }

    /**
     * {@code ticks} of incubation for every Digitama of {@code owner}, run while the tamer is online; a Digitama whose
     * time is up hatches into its first form and the tamer hears of it.
     * @return how many hatched
     */
    public static int incubate(PartySavedData data, ServerPlayer owner, int ticks) {
        int hatched = 0;
        boolean changed = false;
        for (PartyMember member : data.roster().owned(owner.getUUID())) {
            if (!member.egg()) continue;
            changed = true;
            if (!member.incubate(ticks)) continue;
            hatched++;
            com.digicube.scan.Scan.hatched(owner, member.species());
        }
        if (changed) {
            data.session(owner.getUUID()).sync.invalidate();
            data.setDirty();
        }
        return hatched;
    }

    private static CompoundTag save(DigimonEntity digimon) {
        try (var problems = new ProblemReporter.ScopedCollector(Constants.LOG)) {
            TagValueOutput output = TagValueOutput.createWithContext(problems, digimon.registryAccess());
            digimon.saveWithoutId(output);
            CompoundTag tag = output.buildResult();
            // Riding another entity / carrying a player is not part of a stored partner.
            tag.remove("Passengers");
            return tag;
        }
    }

    private static String nickname(DigimonEntity entity) {
        return entity.getCustomName() == null ? "" : entity.getCustomName().getString();
    }

    private static PartyMember remember(PartySavedData data, DigimonEntity entity) {
        PartyMember existing = data.roster().get(entity.getUUID());
        if (existing != null) return existing;
        PartyMember member = new PartyMember(entity.getUUID(), entity.getOwnerReference().getUUID(),
                entity.getSpeciesId(), nickname(entity), entity.getHealth(), entity.getMaxHealth(),
                entity.getLevel(), entity.getXp(), -1, entity.getPartyGeneration(), save(entity));
        data.roster().add(member);
        data.session(member.owner()).sync.invalidate();
        data.setDirty();
        return member;
    }

    static void capture(PartySavedData data, PartyMember member, DigimonEntity entity) {
        member.capture(entity.getSpeciesId(), nickname(entity), entity.getHealth(), entity.getMaxHealth(),
                entity.getLevel(), entity.getXp(), save(entity));
        data.setDirty();
    }

    /**
     * Restores every Digimon a player owns to full health: deployed ones on the entity,
     * reserve ones in their saved data. A defeated partner comes back to life this way, skips
     * its rest and goes back to the party slot it fell from ({@link #regroup}).
     * @return how many partners were healed
     */
    public static int healAll(ServerPlayer owner) {
        PartySavedData data = PartySavedData.get(owner.level().getServer());
        return healAll(data, owner.getUUID());
    }

    /** The roster-level part of {@link #healAll(ServerPlayer)}, testable without a server. */
    static int healAll(PartySavedData data, UUID owner) {
        List<PartyMember> owned = data.roster().owned(owner);
        for (PartyMember member : owned) {
            DigimonEntity live = data.live.get(member.id());
            if (live != null) {
                live.setHealth(live.getMaxHealth());
                capture(data, member, live);
                continue;
            }
            member.setHealth(member.maxHealth());
        }
        if (!owned.isEmpty()) {
            data.session(owner).sync.invalidate();
            data.setDirty();
        }
        return owned.size();
    }

    /**
     * One regeneration pulse for every partner of {@code owner} resting in the Digivice:
     * stored and below full health. A defeated partner first spends its rest
     * ({@link Progression#DEFEAT_REST_TICKS}), is then back on its feet at
     * {@link Progression#REVIVE_HEALTH} (and on its way back to its slot, {@link #regroup}) and
     * heals on like any other; {@link #healAll} skips the rest. Deployed partners mend on their own
     * out of a fight at the same pace ({@link DigimonEntity#mend}) and eat. The pulse runs while the tamer is online, every
     * {@link Progression#RESERVE_REGEN_INTERVAL_TICKS} ticks, and rest is spent at the same cadence.
     * @return how many partners regained health; resting ones are not counted
     */
    static int regenerateReserve(PartySavedData data, UUID owner) {
        int healed = 0;
        boolean changed = false;
        for (PartyMember member : data.roster().owned(owner)) {
            if (data.live.containsKey(member.id())) continue;
            if (member.resting()) {
                member.rest(Progression.RESERVE_REGEN_INTERVAL_TICKS);
                if (!member.resting()) member.setHealth(Progression.REVIVE_HEALTH);
                // The Digivice shows the countdown, and a rest that just ended reads as a fresh snapshot.
                data.session(owner).sync.invalidate();
                changed = true;
                continue;
            }
            float next = Progression.reserveHealth(member.health(), member.maxHealth());
            if (next == member.health()) continue;
            member.setHealth(next);
            data.session(owner).sync.recordHealth(member.id(), next, member.maxHealth());
            healed++;
            changed = true;
        }
        if (changed) data.setDirty();
        return healed;
    }

    /** A partner gained XP or a level: its owner's HUD and Digivice need a fresh snapshot. */
    public static void progressChanged(DigimonEntity entity) {
        if (!entity.isOwned() || !(entity.level() instanceof ServerLevel level)) return;
        PartySavedData.get(level.getServer()).session(entity.getOwnerReference().getUUID()).sync.invalidate();
    }

    /** Runs before chunk entities enter the world, so legacy excess partners never tick. */
    public static boolean allowLoad(Entity entity, ServerLevel level) {
        if (!(entity instanceof DigimonEntity digimon) || !digimon.isOwned()) return true;
        PartySavedData data = PartySavedData.get(level.getServer());
        PartyMember member = remember(data, digimon);
        if(!data.roster().accepts(member.id(),digimon.getOwnerReference().getUUID(),digimon.getPartyGeneration())||data.live.containsKey(member.id()))return false;
        if(needsOrigin(data,member)){member.setSlot(-1);capture(data,member,digimon);data.setDirty();return false;}
        return data.roster().accepts(member.id(), digimon.getOwnerReference().getUUID(), digimon.getPartyGeneration())
                && !data.live.containsKey(member.id());
    }

    public static void loaded(Entity entity, ServerLevel level) {
        if (entity instanceof DigimonEntity digimon && digimon.isOwned()) {
            PartySavedData data = PartySavedData.get(level.getServer());
            if (data.roster().accepts(digimon.getUUID(), digimon.getOwnerReference().getUUID(), digimon.getPartyGeneration())) {
                if (data.live.putIfAbsent(digimon.getUUID(), digimon) == null) {
                    data.session(digimon.getOwnerReference().getUUID()).sync.invalidate();
                }
            }
        }
    }

    /** Unloading becomes a recall. Generation checks reject the old chunk copy later. */
    public static void unloaded(Entity entity, ServerLevel level) {
        if (!(entity instanceof DigimonEntity digimon)) return;
        // Fabric's event is also a tracking-range event. Keep the reference while the
        // entity still exists in the level; otherwise a replacement would duplicate its UUID.
        if (digimon.getRemovalReason() == null) return;
        PartySavedData data = PartySavedData.get(level.getServer());
        if (!data.live.remove(entity.getUUID(), digimon)) return;
        PartyMember member = data.roster().get(entity.getUUID());
        if (member == null || member.generation() != digimon.getPartyGeneration()) return;
        EvolutionController.normalize(digimon);
        capture(data, member, digimon);
        member.nextGeneration();
        if (digimon.getHealth() <= 0) defeated(member, digimon);
        data.session(member.owner()).sync.invalidate();
        data.setDirty();
    }

    /** Also catches ownership assigned to an entity after its spawn (future taming). */
    public static boolean beforeEntityTick(DigimonEntity entity, ServerLevel level) {
        if (!entity.isOwned()) return true;
        PartySavedData data = PartySavedData.get(level.getServer());
        PartyMember member = remember(data, entity);
        if (!data.roster().accepts(member.id(), entity.getOwnerReference().getUUID(), entity.getPartyGeneration())
                || data.live.containsKey(member.id()) && data.live.get(member.id()) != entity) {
            entity.discard();
            return false;
        }
        boolean creative=creative(data,entity.getOwnerReference().getUUID());
        if(entity.evolution().needsOrigin(entity.getSpeciesId())&&!creative){storeForEvolution(entity);return false;}
        if(EvolutionRules.champion(entity.getSpeciesId())&&entity.evolution().phase==com.digicube.digimon.EvolutionState.Phase.RESTING) {
            // In creative, and in TAMER where there is no DigiSoul, it reads full.
            if(creative||!com.digicube.mode.DigiCubeModes.of(level.getServer()).digisoul()){entity.evolution().charge=Progression.DIGISOUL_CAPACITY;entity.evolution().initialized=true;}
            if(entity.getLevel()<Progression.CHAMPION_LEVEL||entity.evolution().charge<=0){storeForEvolution(entity);return false;}
            entity.evolution().phase=com.digicube.digimon.EvolutionState.Phase.EVOLVED;
        }
        if (data.live.put(member.id(), entity) == null) data.session(member.owner()).sync.invalidate();
        return true;
    }

    public static void tick(MinecraftServer server) {
        PartySavedData data = PartySavedData.get(server);
        PartyEvolution.tick(server,data);
        for (DigimonEntity entity : List.copyOf(data.live.values())) {
            PartyMember member = data.roster().get(entity.getUUID());
            if (member == null) continue;
            if (entity.getHealth() <= 0) {
                EvolutionController.normalize(entity);
                capture(data, member, entity);
                defeated(member, entity);
                member.nextGeneration();
                data.live.remove(member.id());
                data.session(member.owner()).sync.invalidate();
                continue;
            }
            if (entity.isRemoved()) {
                unloaded(entity, (ServerLevel) entity.level());
                continue;
            }
            // Out of a fight a partner mends on its own, at the Digivice's pace.
            if (server.getTickCount() % Progression.FIELD_REGEN_INTERVAL_TICKS == 0) entity.mend();
            data.session(member.owner()).sync.recordHealth(member.id(), entity.getHealth(), entity.getMaxHealth());
            if (entity.targetStateChanged()) data.session(member.owner()).sync.invalidate();
            ServerPlayer owner = server.getPlayerList().getPlayer(member.owner());
            if (!entity.isOwnedBy(owner) || owner == null || !owner.isAlive() || owner.isSpectator()
                    || entity.level() != owner.level() || entity.distanceToSqr(owner) > 4096 || !member.active()) {
                if (!entity.isVehicle()) recall(data, member);
            } else if (server.getTickCount() % 20 == 0) {
                capture(data, member, entity);
            }
        }
        int now = server.getTickCount();
        // Every tick: a Digivice put down takes its partners with it at once.
        var away = new java.util.HashSet<UUID>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean missing = player.isAlive() && !player.isSpectator() && checkDevice(player, now);
            if (missing) away.add(player.getUUID());
            PartyGlide.tick(data, player, missing);
        }
        boolean regenerate = now % Progression.RESERVE_REGEN_INTERVAL_TICKS == 0;
        if (now % 20 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (regenerate) incubate(data, player, Progression.RESERVE_REGEN_INTERVAL_TICKS);
            if (!player.isAlive() || player.isSpectator()) continue;
            if (regenerate) regenerateReserve(data, player.getUUID());
            if (away.contains(player.getUUID())) continue;
            regroup(data, player.getUUID());
            for (PartyMember member : data.roster().party(player.getUUID())) {
                if (!data.live.containsKey(member.id()))
                    deploy(data, member, player);
            }
        }
    }

    /**
     * A partner fell: it goes into the Digivice to rest {@link Progression#DEFEAT_REST_TICKS}, remembering the slot it
     * stood in, and what it did to wild Digimon before falling no longer earns it anything.
     */
    private static void defeated(PartyMember member, DigimonEntity entity) {
        member.stow();
        member.defeat(Progression.DEFEAT_REST_TICKS);
        entity.forfeitShares();
    }

    /**
     * Partners sent into the Digivice by a defeat or by the Digivice leaving their tamer go back to the slot they stood
     * in as soon as they can: rested, and with the Digivice back with the tamer (the caller's part). A slot the tamer
     * filled meanwhile keeps its new partner, and the old one stays in the Digivice.
     * @return how many went back
     */
    static int regroup(PartySavedData data, UUID owner) {
        int back = 0;
        for (PartyMember member : data.roster().owned(owner)) {
            int slot = member.returnSlot();
            if (slot < 0 || member.active() || member.defeated() || member.egg()) continue;
            data.setDirty();
            if (needsOrigin(data, member) || data.roster().inSlot(owner, slot) != null) member.forgetReturn();
            else if (data.roster().select(owner, member.id(), slot)) back++;
        }
        if (back > 0) data.session(owner).sync.invalidate();
        return back;
    }

    /**
     * In creative only: how long the Digivice may be missing before the party goes in, time for the client's report of
     * it on the creative cursor ({@link com.digicube.digivice.DigiviceCursorPayload}) to arrive. Survival is instant.
     */
    public static final int CREATIVE_GRACE_TICKS = 3;

    /** A tamer who was handed a Digivice and has not got it with them now. */
    private static boolean away(ServerPlayer player) {
        return Digivices.tracked(player) && !Digivices.hasDevice(player);
    }

    /**
     * Partners live in the Digivice: the moment it leaves its tamer (dropped, put in a chest, lost, left on the ground by
     * a death), every partner out in the world goes back to the Digispace ({@link #CREATIVE_GRACE_TICKS} later in
     * creative), each remembering its slot: with the Digivice back, the same party comes out again ({@link #regroup}).
     * One in the middle of carrying a rider goes once the rider is down.
     * @return whether the device is away, so nobody is deployed (a respawn without it sends no partner out)
     */
    public static boolean checkDevice(ServerPlayer player, int now) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartySavedData.Session session = data.session(player.getUUID());
        if (!away(player)) { session.deviceAwaySince = -1; return false; }
        if (session.deviceAwaySince < 0) session.deviceAwaySince = now;
        if (player.isCreative() && now - session.deviceAwaySince < CREATIVE_GRACE_TICKS) return true;
        int stowed = 0;
        for (PartyMember member : data.roster().party(player.getUUID())) {
            if (busy(data, member)) continue;
            member.stow();
            recall(data, member);
            stowed++;
        }
        if (stowed > 0) {
            session.sync.invalidate();
            data.setDirty();
            player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("gui.digicube.party.stowed"));
        }
        return true;
    }

    /** Takes a leaving player's party in. A partner that fails is reported and left where it stands. */
    public static void disconnect(ServerPlayer player) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        boolean riding = player.isPassenger();
        for (PartyMember member : data.roster().party(player.getUUID())) {
            try {
                recall(data, member);
            } catch (RuntimeException error) {
                // The other partners, the player and, on a stopping server, the worlds are still to be saved.
                Constants.LOG.error("{} could not be taken in as {} left", member.species(), player.getGameProfile().name(), error);
            }
        }
        if (riding && !player.isPassenger()) surface(player);
        data.forgetSession(player.getUUID());
    }

    /**
     * A recall sets a rider down on the ground below, at sea the sea bed: back in the world there, a player would have to
     * swim for air at once. One who leaves is saved at the surface straight above instead, where that is open.
     */
    private static void surface(ServerPlayer player) {
        ServerLevel level = player.level();
        BlockPos water = player.blockPosition();
        if (!level.getFluidState(water).is(FluidTags.WATER)) return;
        while (level.getFluidState(water.above()).is(FluidTags.WATER)) water = water.above();
        Vec3 afloat = new Vec3(player.getX(), water.getY(), player.getZ());
        if (afloat.y > player.getY() && level.noCollision(player, player.getDimensions(Pose.STANDING).makeBoundingBox(afloat)))
            player.teleportTo(afloat.x, afloat.y, afloat.z);
    }

    static void recall(PartySavedData data, PartyMember member) {
        DigimonEntity live = data.live.remove(member.id());
        if (live != null) {
            PartyEvolution.safePassengers(data,live);
            live.ejectPassengers();
            live.stopRiding();
            EvolutionController.normalize(live);
            capture(data, member, live);
            member.nextGeneration();
            live.discard();
            data.session(member.owner()).sync.invalidate();
            data.setDirty();
        }
    }

    /** Returns a translation key on failure, or the empty string on success. */
    public static String select(ServerPlayer player, UUID memberId, int slot) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = data.roster().get(memberId);
        if (member == null || !member.owner().equals(player.getUUID()) || slot < -1 || slot >= PartyRoster.PARTY_SIZE) {
            return "gui.digicube.party.invalid";
        }
        if (!player.isAlive() || player.isSpectator()) return "gui.digicube.party.unavailable";
        if (member.egg()) return slot < 0 ? "" : "gui.digicube.scan.egg_party";
        if (member.defeated()) return "gui.digicube.party.defeated";
        data.session(player.getUUID()).creative = player.isCreative();
        if(slot>=0&&needsOrigin(data,member))return "gui.digicube.evolution.origin";
        PartyMember previous = slot < 0 ? null : data.roster().inSlot(player.getUUID(), slot);
        if (busy(data, member) || previous != null && busy(data, previous)) return "gui.digicube.party.riding";
        if (slot == member.slot()) return "";
        // Validate space before recalling the outgoing partner. A failed swap is a no-op.
        DigimonEntity prepared = null;
        if (slot >= 0 && !data.live.containsKey(member.id())) {
            prepared = restore(member, player);
            if (prepared == null) return "gui.digicube.party.species_missing";
            if (!positionNear(prepared, player)) return "gui.digicube.party.no_space";
        }
        int oldSlot = member.slot();
        if (!data.roster().select(player.getUUID(), member.id(), slot)) return "gui.digicube.party.invalid";
        if (previous != null && previous != member && !previous.active()) recall(data, previous);
        if (slot < 0) recall(data, member);
        else if (prepared != null && !spawn(data, member, prepared, player.level())) {
            data.roster().select(player.getUUID(), member.id(), oldSlot);
            if (previous != null) data.roster().select(player.getUUID(), previous.id(), slot);
            data.setDirty();
            return "gui.digicube.party.spawn_failed";
        }
        data.session(member.owner()).sync.invalidate();
        data.setDirty();
        return "";
    }

    /**
     * The species the Analyzer may describe for {@code owner}: every form its Digimon have now, came from or have reached.
     * Derived from the roster, so nothing new is stored.
     */
    public static List<net.minecraft.resources.Identifier> knownSpecies(PartySavedData data, UUID owner) {
        java.util.Set<net.minecraft.resources.Identifier> known = new java.util.TreeSet<>();
        for (PartyMember member : data.roster().owned(owner)) {
            // A Digitama is no Digimon to describe yet.
            if (member.egg()) continue;
            DigimonEntity live = data.live.get(member.id());
            var state = live == null ? member.evolution() : live.evolution();
            known.add(live == null ? member.species() : live.getSpeciesId());
            known.add(member.species());
            if (state.origin != null) known.add(state.origin);
            known.addAll(state.completed);
        }
        return List.copyOf(known);
    }

    /** Command wheel orders. Each returns a translation key on failure, or the empty string on success. */
    public static String recall(ServerPlayer player, UUID memberId) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = commanded(data, player, memberId);
        if (member == null) return "gui.digicube.party.invalid";
        DigimonEntity live = data.live.get(member.id());
        if (live == null) return "gui.digicube.party.unavailable";
        if (busy(data, member)) return "gui.digicube.party.riding";
        var phase = live.evolution().phase;
        if (phase != com.digicube.digimon.EvolutionState.Phase.RESTING && phase != com.digicube.digimon.EvolutionState.Phase.EVOLVED) return "gui.digicube.party.unavailable";
        // A Digimon is out in the world or inside the Digivice: recalling it gives up its party slot.
        return select(player, memberId, -1);
    }

    public static String hold(ServerPlayer player, UUID memberId, boolean holding) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = commanded(data, player, memberId);
        DigimonEntity live = member == null ? null : data.live.get(member.id());
        if (live == null) return "gui.digicube.party.unavailable";
        live.setHolding(holding);
        data.session(member.owner()).sync.invalidate();
        return "";
    }

    public static String ride(ServerPlayer player, UUID memberId) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = commanded(data, player, memberId);
        DigimonEntity live = member == null ? null : data.live.get(member.id());
        if (live == null || !live.giveRide(player)) return "gui.digicube.party.unavailable";
        data.session(member.owner()).sync.invalidate();
        return "";
    }

    public static String cancelTarget(ServerPlayer player, UUID memberId) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = commanded(data, player, memberId);
        DigimonEntity live = member == null ? null : data.live.get(member.id());
        if (live == null) return "gui.digicube.party.unavailable";
        live.cancelTarget();
        data.session(member.owner()).sync.invalidate();
        return "";
    }

    /**
     * Universal control: {@code memberId} casts the attack in its sheet slot {@code slot}. It goes at the partner's own
     * target, or without one at the enemy on the owner's crosshair ({@link AttackOrders#sighted}); with neither the order is refused,
     * and so is one on a move further than {@link DigimonEntity#ORDER_GRACE_TICKS} from ready. Nothing is spent on a refusal.
     */
    public static String attack(ServerPlayer player, UUID memberId, int slot) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = commanded(data, player, memberId);
        DigimonEntity live = member == null ? null : data.live.get(member.id());
        if (live == null) return "gui.digicube.party.unavailable";
        if (busy(data, member)) return "gui.digicube.party.riding";
        List<com.digicube.digimon.DigimonAttack> attacks = live.speciesAttacks();
        if (slot < 0 || slot >= attacks.size()) return "gui.digicube.party.invalid";
        net.minecraft.world.entity.LivingEntity target = live.hasLiveTarget() ? live.getTarget() : AttackOrders.sighted(player, live);
        if (target == null) return "gui.digicube.wheel.refused.no_target";
        // a move behind a gauge waits for it to fill (no cooldown to wait out)
        if (!live.gaugeAllows(attacks.get(slot))) return "gui.digicube.wheel.refused.charging";
        if (live.readyIn(attacks.get(slot)) > DigimonEntity.ORDER_GRACE_TICKS) return "gui.digicube.wheel.refused.cooling";
        if (!live.orderAttack(attacks.get(slot), target)) return "gui.digicube.wheel.refused.unable";
        data.session(member.owner()).sync.invalidate();
        return "";
    }

    /**
     * Universal control: the attack in sheet slot {@code slot} goes on AUTO, or on manual, for {@code memberId}. Saved with
     * the Digimon, out in the world or not.
     */
    public static String auto(ServerPlayer player, UUID memberId, int slot, boolean auto) {
        PartySavedData data = PartySavedData.get(player.level().getServer());
        PartyMember member = commanded(data, player, memberId);
        if (member == null) return "gui.digicube.party.invalid";
        DigimonEntity live = data.live.get(member.id());
        var attacks = live != null ? live.speciesAttacks()
                : DigimonSpeciesRegistry.get(member.species()).map(com.digicube.digimon.DigimonSpecies::attacks).orElse(List.of());
        if (slot < 0 || slot >= attacks.size()) return "gui.digicube.party.invalid";
        if (live != null) live.setManual(attacks.get(slot), !auto);
        else member.setManual(attacks.get(slot).id(), !auto);
        data.session(member.owner()).sync.invalidate();
        data.setDirty();
        return "";
    }

    /** The sender's own party member, or null: orders never reach the collection or another player's roster. */
    private static PartyMember commanded(PartySavedData data, ServerPlayer player, UUID memberId) {
        PartyMember member = data.roster().get(memberId);
        return member != null && member.owner().equals(player.getUUID()) && member.active() ? member : null;
    }

    private static boolean busy(PartySavedData data, PartyMember member) {
        DigimonEntity entity = data.live.get(member.id());
        return entity != null && (entity.isVehicle() || entity.isPassenger());
    }

    public static boolean deployed(PartySavedData data, PartyMember member) {
        return data.live.containsKey(member.id());
    }

    /** The member's incarnation out in the world, or null while it is in the Digivice. */
    public static DigimonEntity live(PartySavedData data, PartyMember member) {
        return data.live.get(member.id());
    }

    private static DigimonEntity restore(PartyMember member, ServerPlayer player) {
        if(member.originRequired()&&!player.isCreative())return null;
        if (member.defeated() || DigimonSpeciesRegistry.get(member.species()).isEmpty()) return null;
        DigimonEntity entity = DCEntityTypes.DIGIMON.create(player.level(), EntitySpawnReason.LOAD);
        if (entity == null) return null;
        try (var problems = new ProblemReporter.ScopedCollector(Constants.LOG)) {
            entity.load(TagValueInput.create(problems, player.registryAccess(), member.entityData()));
        }
        entity.setUUID(member.id());
        entity.setOwner(player);
        entity.setDeltaMovement(Vec3.ZERO);
        return entity;
    }

    /** A recalled helper leaves the device beside the tamer and must fly the remaining distance. */
    static DigimonEntity launchHelper(PartySavedData data, PartyMember member, ServerPlayer player) {
        DigimonEntity entity = restore(member, player);
        if (entity == null) return null;
        var level = player.level();
        for (int side : new int[]{1, -1}) {
            var point = player.position().add(new Vec3(side * 1.35, .75, .45)
                    .yRot((float) Math.toRadians(-player.yBodyRot)));
            entity.setPos(point);
            if (!level.noCollision(entity) || level.containsAnyLiquid(entity.getBoundingBox())
                    || !level.getWorldBorder().isWithinBounds(entity.getBoundingBox())) continue;
            entity.setYRot(player.yBodyRot);
            entity.yBodyRot = player.yBodyRot;
            return spawn(data, member, entity, level) ? entity : null;
        }
        return null;
    }

    private static boolean deploy(PartySavedData data, PartyMember member, ServerPlayer player) {
        DigimonEntity entity = restore(member, player);
        return entity != null && positionNear(entity, player) && spawn(data, member, entity, player.level());
    }

    private static boolean spawn(PartySavedData data, PartyMember member, DigimonEntity entity, ServerLevel level) {
        entity.setPartyGeneration(member.nextGeneration());
        data.setDirty();
        return level.addFreshEntity(entity);
    }

    private static boolean positionNear(DigimonEntity entity, ServerPlayer player) {
        ServerLevel level = player.level();
        int start = Math.max(2, (int) Math.ceil(entity.getBbWidth()));
        for (int radius = start; radius <= start + 4; radius += 2) {
            for (int angle = 0; angle < 360; angle += 45) {
                double radians = Math.toRadians(angle - player.getYRot());
                for (int dy : new int[]{0, 1, -1, 2, -2}) {
                    BlockPos block = BlockPos.containing(player.getX() + Math.sin(radians) * radius,
                            player.getY() + dy, player.getZ() + Math.cos(radians) * radius);
                    if (!level.hasChunk(block.getX() >> 4, block.getZ() >> 4)) continue;
                    Vec3 safe = DismountHelper.findSafeDismountLocation(entity.getType(), level, block, true);
                    if (safe == null) continue;
                    entity.setPos(safe);
                    if (level.noCollision(entity) && level.getWorldBorder().isWithinBounds(entity.getBoundingBox())) {
                        entity.setYRot(player.getYRot());
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static void markEvolutionCombat(DigimonEntity entity) {
        if(entity.isOwned()&&entity.level() instanceof ServerLevel level)
            PartySavedData.get(level.getServer()).session(entity.getOwnerReference().getUUID()).lastCombatTick=level.getGameTime();
    }
    public static boolean canRecoverDigiSoul(DigimonEntity entity) {
        if(!(entity.level() instanceof ServerLevel level)||!entity.isOwned()||!entity.isAlive())return false;
        var owner=level.getServer().getPlayerList().getPlayer(entity.getOwnerReference().getUUID());
        return owner!=null&&owner.isAlive()&&!owner.isSpectator()&&level.getGameTime()-PartySavedData.get(level.getServer()).session(owner.getUUID()).lastCombatTick>=Progression.DIGISOUL_COMBAT_DELAY;
    }
    public static void storeForEvolution(DigimonEntity entity) {
        if(!(entity.level() instanceof ServerLevel level)||!entity.isOwned())return;
        var data=PartySavedData.get(level.getServer());var member=remember(data,entity);
        data.live.put(member.id(),entity);member.setSlot(-1);recall(data,member);data.setDirty();
    }
}
