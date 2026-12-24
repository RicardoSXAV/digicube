package com.digicube.party;

import com.digicube.Constants;
import com.digicube.digivice.DigiviceSavedData;
import com.digicube.digivice.Digivices;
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
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Headless check of tamers leaving, each over a real in-memory connection whose far end reads nothing:
 * {@code DIGICUBE_SCENARIO=leave_checks}. A line lost while the server thread is busy hands the server no task, and
 * what was kept only while the tamer was online is forgotten as they leave. Last, the server really stops under a crowd
 * of tamers, within a time limit, and the verdict line {@code [scenario] PASS leave_checks cases=n} comes after that.
 */
public final class LeaveScenario {
    /** Lines lost one after the other in one tick, and how long the server's queue must be left alone before each. */
    private static final int LOST_LINES = 5, QUIET_MILLIS = 20;
    /** Tamers online when the server really stops, and the longest that may take. */
    private static final int STOP_TAMERS = 12, STOP_SECONDS = 30;
    /** Longest wait for the network thread. */
    private static final int NETWORK_SECONDS = 5;
    private static boolean started, done;
    private static int step, waitUntil, cases;
    private static final List<Tamer> crowd = new ArrayList<>();

    private LeaveScenario() {}

    /** A tamer online: the player and the line it plays over. */
    private static final class Tamer {
        final GameProfile profile = new GameProfile(UUID.randomUUID(), "LeaveTest");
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
                case 1 -> left(level);
                default -> stop(level);
            };
            step++;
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
        gather(level, LOST_LINES);
        waitUntil = level.getServer().getTickCount() + 5;
    }

    /** The crowd is {@code tamers} new ones from now on, all online. */
    private static void gather(ServerLevel level, int tamers) {
        crowd.clear();
        for (int i = 0; i < tamers; i++) {
            Tamer who = new Tamer();
            join(level, who);
            crowd.add(who);
        }
    }

    /** Joins as a client does once its login is over. */
    private static void join(ServerLevel level, Tamer who) {
        MinecraftServer server = level.getServer();
        ServerPlayer player = new ServerPlayer(server, level, who.profile, ClientInformation.createDefault());
        player.setPos(0, 301, -4);
        who.player = player;
        who.line = Line.open();
        server.getConnection().getConnections().add(who.line.connection());
        server.getPlayerList().placeNewPlayer(who.line.connection(), player, CommonListenerCookie.createInitial(who.profile, false));
        player.setGameMode(GameType.SURVIVAL);
        if (!Digivices.tracked(player)) player.getInventory().setItem(0, Digivices.issue(server, player.getUUID()));
        check(Digivices.hasDevice(player), "the tamer has the Digivice");
    }

    private static UUID cursor(ServerLevel level, Tamer who) { return DigiviceSavedData.get(level.getServer()).creativeCursor(who.profile.id()); }

    /**
     * Lines are lost while the server thread is in the middle of its tick, here, so nothing leaves its queue. Other
     * threads of the game add to it too, reading or making chunks, but only now and then; what a lost line hands over
     * comes with every line. One loss that adds nothing therefore proves that lines hand over nothing.
     */
    private static int lost(ServerLevel level) {
        MinecraftServer server = level.getServer();
        List<Integer> added = new ArrayList<>();
        for (Tamer who : crowd) {
            DigiviceSavedData.get(server).creativeCursor(who.profile.id(), UUID.randomUUID());
            int waiting = quiet(server);
            who.line.lose();
            added.add(server.getPendingTasksCount() - waiting);
            check(cursor(level, who) != null, "the reported cursor kept while the server thread is in its tick");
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

    private static int left(ServerLevel level) {
        for (Tamer who : crowd) {
            check(level.getServer().getPlayerList().getPlayer(who.profile.id()) == null, "the tamer left the player list");
            check(cursor(level, who) == null, "the reported cursor forgotten with the tamer gone");
        }
        pass("leave_lost_line", "a line lost in the middle of a tick hands the server no task, the reported cursor goes with the tamer");
        gather(level, STOP_TAMERS);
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
        DigiviceSavedData devices = DigiviceSavedData.get(level.getServer());
        devices.setDirty();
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
                check(!devices.isDirty(), "the Digivices written by the time the server has stopped");
                pass("leave_stop", "the server stops under " + STOP_TAMERS + " tamers whose lines all close at once, its data written");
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
