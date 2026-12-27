package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.TimingsProfiler;
import com.jaiden.steorra.core.network.bedrock.packet.RequestChunkRadiusPacket;
import com.jaiden.steorra.core.player.BuildingInventory;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class WorldLoad extends WorldBaseline {
    private static final int COUNT = 100;
    private static final List<WorldLoad> bots = new ArrayList<>();
    private static final List<Long> durations = new ArrayList<>();
    private static final Map<String,Integer> spawnTickets=new HashMap<>();
    private static Map<String,Integer> tickets(Server server) throws Exception {
        Map<String,Integer> result=new HashMap<>();
        for(var w:server.getWorldManager().worlds())
            ((Map<?,?>)field(w,"chunkTickets")).forEach((pos,count) ->
                    result.put(w.name()+"/"+pos,((Number)count).intValue()));
        return result;
    }
    private static long lastTick, firstTick, bytes, moves;
    private final int index;
    private CompletableFuture<Boolean> transfer;

    WorldLoad(Server instance, int index) {
        super(instance, new UUID(42,index+1), "Load"+index);
        this.index = index;
    }

    @Override public boolean canSendChunks() { return true; }
    @Override public void sendBatch(byte[] batch) { bytes += batch.length; }

    private void join(boolean first) {
        session = new BedrockSession(this);
        connect();
        session.chunks.chunkPreparation = server.getChunkPreparation();
        if (first) session.player.setActiveInventory(BuildingInventory.empty().withSlot(0,new BuildingInventory.Stack(0,17)));
        verify();
        session.chunks.applyChunkRadius(new RequestChunkRadiusPacket(2,2),session.currentWorld,2,false);
    }

    private void verify() {
        var slots = session.player.activeInventory().slots();
        if (slots.getFirst().materialIndex()!=0 || slots.getFirst().count()!=17 ||
                slots.stream().mapToInt(BuildingInventory.Stack::count).sum()!=17)
            throw new AssertionError("Inventory mismatch "+index);
        if (isClosed()) throw new AssertionError("Disconnected "+index);
    }

    private void route(int step) {
        var player = session.player;
        int x = 32 + (index%10)*16 + step*32;
        int z = 32 + (index/10)*16;
        player.updateInput(x+.5f,65.62f,z+.5f,0,0,0,true,player.inputTick()+1);
        session.chunks.updateChunkView(0);
    }

    private static Object field(Object object,String name) throws Exception {
        var f=object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }

    private static void sample(Server server) throws Exception {
        synchronized(field(server,"tickMetricsLock")) {
            long[] starts=(long[])field(server,"recentTickStartsNs");
            long[] times=(long[])field(server,"recentTickDurationsNs");
            int next=(int)field(server,"recentTickIndex");
            for (int i=0;i<starts.length;i++) {
                int pos=(next+i)%starts.length;
                if (starts[pos]<=lastTick) continue;
                lastTick=starts[pos];
                if (firstTick==0) firstTick=lastTick;
                durations.add(times[pos]);
            }
        }
    }

    private static void pump(Server server,long until) throws Exception {
        do {
            for (var bot:bots) {
                bot.drain();
                if (bot.transfer!=null && bot.transfer.isDone()) {
                    if (!bot.transfer.join()) throw new AssertionError("Travel refused "+bot.index);
                    bot.transfer=null;
                    bot.verify();
                    moves++;
                }
            }
            sample(server);
            Thread.sleep(15);
        } while (System.nanoTime()<until);
    }

    private static void report(Server server,int cycle,String phase) throws Exception {
        sample(server);
        var sorted=new ArrayList<>(durations);
        Collections.sort(sorted);
        int n=sorted.size(), loaded=0, writes=0,held=0;
        for (var w:server.getWorldManager().worlds()) {
            loaded+=w.loadedChunkCount();
            writes+=((Map<?,?>)field(w.provider(),"pendingWrites")).size();
            held+=((Map<?,?>)field(w,"chunkTickets")).size();
        }
        var pool=(ThreadPoolExecutor)field(server.getChunkPreparation(),"workers");
        int pending=pool.getActiveCount()+pool.getQueue().size();
        if (phase.equals("drain")) System.gc();
        var rt=Runtime.getRuntime();
        System.out.printf(Locale.ROOT,"LOAD cycle=%d phase=%s ticks=%d tps=%.3f p99=%.3f worst=%.3f chunks=%d held=%d writes=%d work=%d heapMiB=%d moves=%d bytes=%d%n",
                cycle,phase,n,Math.min(20,(n-1)*1e9/(lastTick-firstTick)),sorted.get((int)Math.ceil(.99*n)-1)/1e6,
                sorted.getLast()/1e6,loaded,held,writes,pending,(rt.totalMemory()-rt.freeMemory())>>20,moves,bytes);
        if (phase.equals("drain") && (!tickets(server).equals(spawnTickets) || pending!=0 || writes!=0)) throw new AssertionError("Backlog after drain");
    }

    private static void run(Server server,int cycles,int seconds) throws Exception {
        var home=server.getDefaultWorld();
        var other=server.getWorldManager().world("arena");
        spawnTickets.putAll(tickets(server));
        System.out.println("SPAWN "+spawnTickets.size());
        TimingsProfiler.startSampling();
        long start=System.nanoTime();
        for (int cycle=0;cycle<cycles;cycle++) {
            long base=start+cycle*seconds*1_000_000_000L;
            for (int i=0;i<COUNT;i++) {
                var bot=new WorldLoad(server,i);
                bots.add(bot);
                bot.join(cycle==0);
            }
            int bursts=(seconds-10)/10;
            for (int b=0;b<bursts;b++) {
                long at=base+b*10_000_000_000L;
                for (int step=0;step<4;step++) {
                    for (var bot:bots) bot.route(step==3 ? 0 : step);
                    pump(server,at+(step+1)*1_500_000_000L);
                }
                for (var bot:bots) {
                    if (bot.transfer!=null) throw new AssertionError("Unfinished transfer");
                    bot.transfer=server.getBedrockPlayers().transferPlayer(bot.session.player, b%2==0 ? other : home);
                }
                pump(server,at+10_000_000_000L);
                report(server,cycle,"active");
            }
            for (var bot:bots) {
                if (bot.transfer!=null) throw new AssertionError("Transfer did not drain");
                bot.verify();
                bot.session.close();
            }
            bots.clear();
            pump(server,base+seconds*1_000_000_000L);
            report(server,cycle,"drain");
            if (cycles > 1) {
                String queues = (String)server.getClass().getMethod("worldQueueStatus").invoke(server);
                System.out.println("RECOVERY " + queues);
                if (queues.matches(".*=[1-9].*")) throw new AssertionError("World operations did not drain");
            }
            Files.writeString(Path.of("timings.txt"),TimingsProfiler.buildPlainReport());
        }
    }

    public static void main(String[] args) throws Exception {
        if (!Files.exists(Path.of(".isolated-benchmark")) || Files.exists(Path.of("worlds")))
            throw new IllegalStateException("Use load-worlds.py");
        var server=new Server();
        server.start(new String[0]);
        try { run(server,Integer.parseInt(args[0]),Integer.parseInt(args[1])); }
        finally { server.stop(); }
    }
}
