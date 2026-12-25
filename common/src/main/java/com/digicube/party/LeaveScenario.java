package com.digicube.party;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digivice.DigiviceSavedData;
import com.digicube.digivice.Digivices;
import com.digicube.entity.DigimonEntity;
import com.digicube.registry.DCEntityTypes;
import com.digicube.starter.StarterSavedData;
import com.mojang.authlib.GameProfile;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.local.LocalAddress;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.Future;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Headless check of tamers leaving with partners out, each over a real in-memory connection whose far end reads
 * nothing: {@code DIGICUBE_SCENARIO=leave_checks}. The server takes a leaving tamer's partners in on its own thread,
 * between two ticks of theirs, before the player is saved: while the server thread is busy the network thread's news of
 * a lost line changes nothing (partners removed there broke the walk over the tracked entities, a crash). What is
 * stored is what stood in the world, the same party comes out for the same tamer, and a stopping server takes
 * everyone's partners in before it saves the worlds. A rider is saved off the mount, which is not there when the player
 * is back: on the ground below, or afloat. Then tamers join and leave at random moments of the tick;
 * {@code DIGICUBE_LEAVE_ROUNDS=<n>} skips what comes before them and runs them n times at full speed beside a crowd.
 * Last, the server really stops under a crowd of tamers, within a time limit, and the verdict line
 * {@code [scenario] PASS leave_checks cases=n} comes after that.
 */
public final class LeaveScenario {
    private static final int SOAK = Integer.parseInt(System.getenv().getOrDefault("DIGICUBE_LEAVE_ROUNDS", "0"));
    private static final int ROUNDS = SOAK > 0 ? SOAK : 5, CROWD = 400;
    /** Longest wait for the network thread, and for partners to come out or a tamer to be gone. */
    private static final int NETWORK_SECONDS = 5, ROUND_LIMIT_TICKS = SOAK > 0 ? 4000 : 200;
    private static final int ROUNDS_STEP = 15;
    /** A basin on the arena's floor: its middle and how deep the water is. */
    private static final int SEA_X = 11, SEA_DEPTH = 8;
    /** Lines lost one after the other in one tick, and how long the server's queue must be left alone before each. */
    private static final int LOST_LINES = 5, QUIET_MILLIS = 20;
    /** Tamers online when the server really stops, and the longest that may take. */
    private static final int STOP_TAMERS = 12, STOP_SECONDS = 30;
    private static boolean started, done, leaving;
    private static int step, waitUntil, cases, ride, round, roundSince;
    private static Tamer tamer;
    private static final List<Tamer> crowd = new ArrayList<>();

    private LeaveScenario() {}

    /** A tamer online: the player, the line it plays over and its partners with the bodies they had out. */
    private static final class Tamer {
        final GameProfile profile = new GameProfile(UUID.randomUUID(), "LeaveTest");
        final List<PartyMember> members = new ArrayList<>();
        final List<DigimonEntity> bodies = new ArrayList<>();
        ServerPlayer player;
        Line line;
    }

    /** One connection as the server sees it, over memory: its own end, its channel and the client's end. */
    private record Line(Connection connection, Channel server, Channel client) {
        static Line open() {
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            Channel[] end = new Channel[1];
            EventLoopGroupHolder memory = EventLoopGroupHolder.local();
            Channel door = new ServerBootstrap().group(memory.eventLoopGroup()).channel(memory.serverChannelCls())
                    .childHandler(new ChannelInitializer<>() {
                        @Override protected void initChannel(Channel channel) {
                            end[0] = channel;
                            channel.pipeline().addLast("packet_handler", connection);
                        }
                    }).localAddress(LocalAddress.ANY).bind().syncUninterruptibly().channel();
            Channel client = new Bootstrap().group(memory.eventLoopGroup()).channel(memory.channelCls())
                    .handler(new ChannelInboundHandlerAdapter() {
                        @Override public void channelRead(ChannelHandlerContext context, Object message) { ReferenceCountUtil.release(message); }
                    }).connect(door.localAddress()).syncUninterruptibly().channel();
            long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(NETWORK_SECONDS);
            while (!connection.isConnected()) {
                check(System.nanoTime() < limit, "the server's end of the line opens");
                Thread.onSpinWait();
            }
            door.close();
            return new Line(connection, end[0], client);
        }

        /** The client is gone, and the network thread has told the server's end of it when this returns. */
        void lose() {
            client.close();
            heard(server.closeFuture());
            // The channel reports itself inactive in a task queued by the one that closed it.
            for (int task = 0; task < 2; task++) heard(server.eventLoop().submit(() -> {}));
        }

        /** The network thread does nothing for this line until the release. */
        void hold(CountDownLatch release) {
            server.eventLoop().execute(() -> {
                try { release.await(NETWORK_SECONDS, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            });
        }

        private static void heard(Future<?> future) {
            check(future.awaitUninterruptibly(NETWORK_SECONDS, TimeUnit.SECONDS), "the network thread never waits for the server thread");
        }
    }

    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label + " step=" + step); }
    private static void pass(String name, String detail) { cases++; Constants.LOG.info("[scenario] PASS {} {}", name, detail); }

    public static void tick(ServerLevel level) {
        if (done) return;
        try {
            if (!started) { setup(level); return; }
            int now = level.getServer().getTickCount();
            if (now < waitUntil) return;
            int wait = switch (step) {
                case 0 -> lost(level);
                case 1 -> lostWentIn(level);
                case 2 -> { join(level, tamer, GameType.SURVIVAL); yield 25; }
                case 3 -> kicked(level);
                case 4 -> wentIn(level, "leave_kicked", "kicked, both partners go in, stored as they stood");
                case 5 -> mount(level, Ride.values()[ride]);
                case 6 -> riderLost(level);
                case 7 -> riderSaved(level, Ride.values()[ride]);
                case 8 -> stopping(level);
                case 9 -> wentIn(level, "leave_server_stop", "a stopping server takes both partners in before it saves the worlds, the lines still open");
                case 10 -> mount(level, Ride.IN_THE_AIR);
                case 11 -> riderStopped(level, Ride.IN_THE_AIR);
                case 12 -> { twoOut(level); yield 5; }
                case 13 -> failing(level);
                case 14 -> failed(level);
                case ROUNDS_STEP -> rounds(level, now);
                default -> stop(level);
            };
            if (step < ROUNDS_STEP) step++;
            waitUntil = now + wait;
        } catch (RuntimeException | AssertionError error) {
            Constants.LOG.error("[scenario] FAIL leave_checks", error);
            done = true;
            level.getServer().halt(false);
        }
    }

    private static void setup(ServerLevel level) {
        started = true;
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) for (int y = 300; y < 312; y++)
            level.setBlock(new BlockPos(x, y, z), (y == 300 ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 3);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 301; y < 301 + SEA_DEPTH; y++)
            level.setBlock(new BlockPos(SEA_X + x, y, z), (Math.max(Math.abs(x), Math.abs(z)) == 3 ? Blocks.STONE : Blocks.WATER).defaultBlockState(), 3);
        clear(level);
        if (SOAK == 0) {
            gather(level, LOST_LINES);
        } else {
            twoOut(level);
            step = ROUNDS_STEP;
            for (int body = 0; body < CROWD; body++) {
                ArmorStand stand = new ArmorStand(level, -14 + body % 20 * 1.4, 301 + body / 200 * 3, -14 + body / 20 % 10 * 1.2);
                stand.setNoGravity(true);
                level.addFreshEntity(stand);
            }
            level.getServer().tickRateManager().requestGameToSprint(SOAK * ROUND_LIMIT_TICKS);
        }
        waitUntil = level.getServer().getTickCount() + 5;
    }

    private static void clear(ServerLevel level) {
        level.getEntitiesOfClass(Entity.class, new AABB(-18, 298, -18, 18, 315, 18), entity -> entity instanceof Mob || entity instanceof ArmorStand)
                .forEach(Entity::discard);
    }

    /** The crowd is {@code tamers} new ones from now on, each online with two partners out; the last one is the tamer. */
    private static void gather(ServerLevel level, int tamers) {
        crowd.clear();
        for (int i = 0; i < tamers; i++) {
            twoOut(level);
            crowd.add(tamer);
        }
    }

    /** A new tamer online with an Agumon and a Gabumon out. */
    private static void twoOut(ServerLevel level) {
        tamer = new Tamer();
        join(level, tamer, GameType.SURVIVAL);
        give(level, "agumon", 12, -2);
        give(level, "gabumon", 9, 2);
    }

    /** Joins as a client does once its login is over, from the saved player where there is one. */
    private static void join(ServerLevel level, Tamer who, GameType mode) {
        MinecraftServer server = level.getServer();
        ServerPlayer player = new ServerPlayer(server, level, who.profile, ClientInformation.createDefault());
        player.setPos(0, 301, -4);
        server.getPlayerList().loadPlayerData(new NameAndId(who.profile)).ifPresent(saved -> {
            try (var problems = new ProblemReporter.ScopedCollector(Constants.LOG)) {
                player.load(TagValueInput.create(problems, server.registryAccess(), saved));
            }
        });
        who.player = player;
        who.line = Line.open();
        server.getConnection().getConnections().add(who.line.connection());
        server.getPlayerList().placeNewPlayer(who.line.connection(), player, CommonListenerCookie.createInitial(who.profile, false));
        player.setGameMode(mode);
        if (!Digivices.tracked(player)) player.getInventory().setItem(0, Digivices.issue(server, player.getUUID()));
        check(Digivices.hasDevice(player), "the tamer has the Digivice");
    }

    private static void give(ServerLevel level, String species, int digimonLevel, double x) {
        DigimonEntity digimon = DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
        digimon.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id(species)), digimonLevel);
        PartyMember member = PartyManager.give(tamer.player, digimon);
        DigimonEntity live = PartyManager.live(parties(level), member);
        check(live != null && member.slot() == tamer.members.size(), species + " out in slot " + tamer.members.size());
        live.setNoAi(true);
        live.setPos(x, 301, 0);
        live.setHealth(live.getMaxHealth() * .6F);
        tamer.members.add(member);
        tamer.bodies.add(live);
    }

    private static PartySavedData parties(ServerLevel level) { return PartySavedData.get(level.getServer()); }

    /** Every partner still stands in the world, untouched. */
    private static void out(ServerLevel level, String when) {
        for (int i = 0; i < tamer.members.size(); i++) {
            DigimonEntity body = tamer.bodies.get(i);
            check(!body.isRemoved() && PartyManager.live(parties(level), tamer.members.get(i)) == body,
                    body.getSpeciesId().getPath() + " still out " + when);
        }
    }

    /** Every partner is in the Digivice, in its slot, stored as its body stood. */
    private static void in(ServerLevel level, String when) {
        for (int i = 0; i < tamer.members.size(); i++) {
            PartyMember member = tamer.members.get(i);
            DigimonEntity body = tamer.bodies.get(i);
            String name = member.species().getPath();
            check(PartyManager.live(parties(level), member) == null && body.isRemoved() && level.getEntity(member.id()) == null, name + " in " + when);
            CompoundTag stored = member.entityData();
            check(member.slot() == i && member.health() == body.getHealth() && member.level() == body.getLevel() && member.xp() == body.getXp()
                    && member.evolution().charge == body.evolution().charge
                    && stored.read("Pos", Vec3.CODEC).orElse(Vec3.ZERO).equals(body.position()) && !stored.contains("Passengers"),
                    name + " stored as it stood " + when + ": slot " + member.slot() + ", health " + member.health() + " of " + body.getHealth());
        }
    }

    private static boolean online(ServerLevel level) { return level.getServer().getPlayerList().getPlayer(tamer.profile.id()) != null; }

    /**
     * Lines are lost while the server thread is in the middle of its tick, here: nothing may change under it, and
     * nothing leaves its queue. Other threads of the game add to the queue too, reading or making chunks, but only now
     * and then; what a lost line hands over comes with every line. One loss that adds nothing therefore proves that
     * lines hand over nothing.
     */
    private static int lost(ServerLevel level) {
        MinecraftServer server = level.getServer();
        List<Integer> added = new ArrayList<>();
        for (Tamer who : crowd) {
            tamer = who;
            StarterSavedData.get(server).markOffered(tamer.profile.id());
            DigiviceSavedData.get(server).creativeCursor(tamer.profile.id(), UUID.randomUUID());
            out(level, "before the line is lost");
            int waiting = quiet(server);
            tamer.line.lose();
            added.add(server.getPendingTasksCount() - waiting);
            out(level, "while the server thread is in its tick");
            check(StarterSavedData.get(server).isOffered(tamer.profile.id()), "the starter offer still open while the server thread is in its tick");
            check(DigiviceSavedData.get(server).creativeCursor(tamer.profile.id()) != null, "the reported cursor kept while the server thread is in its tick");
        }
        // A stopped server would run such a task on the network thread itself.
        check(added.contains(0), "the network thread hands the server no task for a lost line, tasks added with each " + added);
        return 3;
    }

    /** The length of the server's queue, once nobody has added to it for a moment. */
    private static int quiet(MinecraftServer server) {
        int waiting = server.getPendingTasksCount();
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(NETWORK_SECONDS), since = System.nanoTime();
        while (System.nanoTime() - since < TimeUnit.MILLISECONDS.toNanos(QUIET_MILLIS) && System.nanoTime() < limit) {
            int now = server.getPendingTasksCount();
            if (now != waiting) {
                waiting = now;
                since = System.nanoTime();
            }
            Thread.onSpinWait();
        }
        return waiting;
    }

    private static int lostWentIn(ServerLevel level) {
        for (Tamer who : crowd) {
            tamer = who;
            wentIn(level);
        }
        pass("leave_lost_line", "lines lost in the middle of a tick hand the server no task, both partners go in at the player's removal, stored as they stood");
        return 1;
    }

    private static int wentIn(ServerLevel level, String name, String detail) {
        wentIn(level);
        pass(name, detail);
        return 1;
    }

    private static void wentIn(ServerLevel level) {
        check(!online(level), "the tamer left the player list");
        in(level, "once the tamer left");
        forgotten(level);
        saved(level);
    }

    /** Nothing kept only while a player is online is left of the tamer. */
    private static void forgotten(ServerLevel level) {
        check(!StarterSavedData.get(level.getServer()).isOffered(tamer.profile.id()), "the starter offer closed with the tamer gone");
        check(DigiviceSavedData.get(level.getServer()).creativeCursor(tamer.profile.id()) == null, "the reported cursor forgotten with the tamer gone");
    }

    /** What the server wrote of the player who left: on its own feet, riding nothing. */
    private static CompoundTag saved(ServerLevel level) {
        CompoundTag file = level.getServer().getPlayerList().loadPlayerData(new NameAndId(tamer.profile)).orElse(null);
        check(file != null && !file.contains("RootVehicle"), "the player saved, riding nothing");
        return file;
    }

    /** Whether the tamer's whole party is out, its bodies noted. */
    private static boolean cameOut(ServerLevel level) {
        for (PartyMember member : tamer.members) if (PartyManager.live(parties(level), member) == null) return false;
        for (int i = 0; i < tamer.members.size(); i++) tamer.bodies.set(i, PartyManager.live(parties(level), tamer.members.get(i)));
        return true;
    }

    /** The same tamer is back over a new line with the same party, and then thrown out. */
    private static int kicked(ServerLevel level) {
        List<Float> left = tamer.bodies.stream().map(DigimonEntity::getHealth).toList();
        check(cameOut(level), "both partners out again a second after the tamer is back");
        for (int i = 0; i < left.size(); i++) {
            DigimonEntity body = tamer.bodies.get(i);
            check(tamer.members.get(i).slot() == i && body.getHealth() >= left.get(i) && body.getHealth() < body.getMaxHealth(),
                    body.getSpeciesId().getPath() + " back in slot " + i + " with the health it left with");
        }
        pass("leave_back_again", "the same tamer back, the same party is out in the same slots with the health it left with");
        tamer.player.connection.disconnect(Component.literal("leave_checks"));
        return 3;
    }

    /** Where a rider is as it leaves, and the height it is saved at. */
    private enum Ride {
        ON_THE_GROUND("leave_riding", 0, 301, 301), IN_THE_AIR("leave_flying", 0, 341, 301), AT_SEA("leave_at_sea", SEA_X, 301 + SEA_DEPTH - 1, 301 + SEA_DEPTH - 1);
        final String name;
        final int x, y, savedY;
        Ride(String name, int x, int y, int savedY) { this.name = name; this.x = x; this.y = y; this.savedY = savedY; }
    }

    private static int mount(ServerLevel level, Ride at) {
        tamer = new Tamer();
        // In creative a Champion given directly comes out.
        join(level, tamer, GameType.CREATIVE);
        give(level, "greymon", 20, 0);
        DigimonEntity mount = tamer.bodies.getFirst();
        mount.setNoGravity(true);
        mount.setPos(at.x + .5, at.y, .5);
        tamer.player.setPos(mount.position());
        check(mount.giveRide(tamer.player) && tamer.player.getVehicle() == mount, "the tamer rides the Greymon");
        return 5;
    }

    private static int riderLost(ServerLevel level) {
        tamer.line.lose();
        out(level, "under its rider while the server thread is in its tick");
        check(tamer.player.getVehicle() == tamer.bodies.getFirst(), "the tamer still rides while the server thread is in its tick");
        return 3;
    }

    /** The partner goes in, and sets its rider down, before the player is saved. */
    private static int riderSaved(ServerLevel level, Ride from) {
        check(!online(level), "the rider left the player list");
        in(level, "once its rider left");
        pass(from.name, "a rider's line lost at y " + from.y + ", the player is saved at y " + setDown(level, from) + " and off the mount");
        if (++ride < Ride.values().length) step = 4;
        else twoOut(level);
        return 5;
    }

    /** The height the player who left is saved at: on the floor or the water below, never where a mount held it up. */
    private static double setDown(ServerLevel level, Ride from) {
        Vec3 at = saved(level).read("Pos", Vec3.CODEC).orElse(Vec3.ZERO);
        check(Math.abs(at.y - from.savedY) < .01 && at.horizontalDistance() < 16, "the rider is saved at y " + from.savedY + ", got " + at);
        return at.y;
    }

    /** The player's file was written in the saddle before the goodbye, which takes the mount away. */
    private static int riderStopped(ServerLevel level, Ride from) {
        level.getServer().getPlayerList().saveAll();
        goodbye(level);
        in(level, "as soon as the server says goodbye to its rider");
        pass("leave_stop_flying", "a server stopping under a rider at y " + from.y + ", the player is saved at y " + setDown(level, from) + " and off the mount");
        return 3;
    }

    /**
     * What a stopping server does with its players. The network is held meanwhile, as when it has not sent the goodbye
     * yet: vanilla then removes nobody, so whatever happens here is the server thread's own doing.
     */
    private static void goodbye(ServerLevel level) {
        var release = new CountDownLatch(1);
        tamer.line.hold(release);
        try {
            level.getServer().getPlayerList().removeAll();
            check(online(level) && tamer.line.connection().isConnected(), "the held line is still open");
        } finally { release.countDown(); }
    }

    private static int stopping(ServerLevel level) {
        StarterSavedData.get(level.getServer()).markOffered(tamer.profile.id());
        goodbye(level);
        in(level, "as soon as the server says goodbye");
        check(!StarterSavedData.get(level.getServer()).isOffered(tamer.profile.id()), "the starter offer closed as the server says goodbye");
        return 3;
    }

    /** The first partner cannot go in. Thrown out of the goodbye, that would leave the worlds unsaved. */
    private static int failing(ServerLevel level) {
        parties(level).live.put(tamer.members.getFirst().id(), new DigimonEntity(DCEntityTypes.DIGIMON, level) {
            @Override public void ejectPassengers() { throw new IllegalStateException("leave_checks: expected, a partner that cannot go in"); }
        });
        goodbye(level);
        check(PartyManager.live(parties(level), tamer.members.get(1)) == null && tamer.bodies.get(1).isRemoved(), "the second partner in, the first one failing");
        return 3;
    }

    private static int failed(ServerLevel level) {
        check(!online(level), "the tamer of a failing partner left the player list");
        saved(level);
        tamer.bodies.getFirst().discard();
        pass("leave_failing", "a partner that cannot go in is reported, the other one goes in and the server goes on to save");
        return 1;
    }

    /** Tamers join with two partners out and are gone again at a random moment of the server's tick. */
    private static int rounds(ServerLevel level, int now) {
        if (roundSince == 0) {
            roundSince = now;
            if (SOAK == 0) { join(level, tamer, GameType.SURVIVAL); return 1; }
        }
        check(now - roundSince < ROUND_LIMIT_TICKS, "round " + round + (leaving ? ": the tamer is gone" : ": both partners come out"));
        if (!leaving) {
            if (!cameOut(level)) return 1;
            leaving = true;
            roundSince = now;
            Channel client = tamer.line.client();
            client.eventLoop().schedule(() -> client.close(), ThreadLocalRandom.current().nextLong(50_000), TimeUnit.MICROSECONDS);
            return 1;
        }
        if (online(level)) return 1;
        in(level, "after round " + round);
        leaving = false;
        roundSince = now;
        if (++round < ROUNDS) { join(level, tamer, GameType.SURVIVAL); return 1; }
        pass("leave_rounds", ROUNDS + " times in and out at a random moment of the tick, two partners out each time");
        clear(level);
        gather(level, STOP_TAMERS);
        step++;
        return 5;
    }

    /**
     * The server really stops, every line closing at the same moment. A task that a network thread runs on a stopped
     * server breaks the count of running tasks, and the last save then waits forever; nothing else would end that, so
     * another thread waits for the server's own and gives the verdict.
     */
    private static int stop(ServerLevel level) {
        done = true;
        Thread server = level.getServer().getRunningThread();
        PartySavedData parties = parties(level);
        var release = new CountDownLatch(1);
        for (Tamer who : crowd) who.line.hold(release);
        new Thread(() -> {
            try {
                long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(NETWORK_SECONDS);
                // A line reads no more once the server has said goodbye to it.
                while (crowd.stream().anyMatch(who -> who.line.server().config().isAutoRead()) && System.nanoTime() < limit) Thread.sleep(1);
                release.countDown();
                server.join(TimeUnit.SECONDS.toMillis(STOP_SECONDS));
                if (server.isAlive()) {
                    var hung = new AssertionError("the server still stopping after " + STOP_SECONDS + " s, its thread at");
                    hung.setStackTrace(server.getStackTrace());
                    throw hung;
                }
                check(crowd.stream().flatMap(who -> who.members.stream()).allMatch(member -> PartyManager.live(parties, member) == null) && !parties.isDirty(),
                        "every partner in and the parties written by the time the server has stopped");
                pass("leave_stop", "the server stops under " + STOP_TAMERS + " tamers whose lines all close at once, every party written");
                Constants.LOG.info("[scenario] PASS leave_checks cases={}", cases);
            } catch (InterruptedException | RuntimeException | AssertionError error) {
                Constants.LOG.error("[scenario] FAIL leave_checks", error);
                Runtime.getRuntime().halt(1);
            }
        }, "leave_checks stop").start();
        level.getServer().halt(false);
        return 0;
    }
}
