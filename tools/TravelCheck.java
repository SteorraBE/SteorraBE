package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.PlayerWorldChangeEvent;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.player.*;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class TravelCheck extends WorldBaseline {
    private static final BlockPosition CHEST = new BlockPosition(3, 67, 4);
    private static final Path ID = Path.of("expected.txt");

    public static void main(String[] args) throws Exception {
        if (!Files.exists(Path.of(".isolated-benchmark"))) throw new IllegalStateException("Use check-travel.py");
        new TravelCheck().runCheck(args[0]);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private void join() throws Exception {
        session = new BedrockSession(this);
        tick(() -> {
            connect();
            session.chunks.chunkPreparation = server.getChunkPreparation();
            session.survival.restoreEffects();
        });
    }

    private void waitFor(java.util.function.BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(17);
        while (!ready.getAsBoolean()) {
            check(System.nanoTime() < deadline, "Timed out waiting for server");
            tick(() -> {});
        }
    }

    private CompletableFuture<Boolean> start(World world) {
        return server.getBedrockPlayers().transferPlayer(session.player, world);
    }

    private void move(World world, boolean success) throws Exception {
        var old = session.currentWorld;
        var result = start(world);
        waitFor(() -> result.isDone() || session.pendingWorldChange != null);
        if (session.pendingWorldChange != null) {
            check(session.player.world() == old && !result.isDone(), "Premature dimension change");
            tick(session::finishWorldChange);
        }
        check(result.get(2,TimeUnit.SECONDS) == success, "Unexpected transfer result for " + world.name());
        check(session.currentWorld == (success ? world : old) && session.player.world() == session.currentWorld, "Wrong world");
        verifyPlayer();
    }

    private void verifyPlayer() {
        var player = session.player;
        check(player.health() == 15, "Health " + player.health());
        check(player.activeInventory().slots().stream().mapToInt(Stack::count).sum() == 17, "Item count");
        check(player.survivalSlots().armor().getFirst().materialIndex() == ItemRegistry.materialIndex("minecraft:iron_helmet"), "Helmet");
        check(session.survival.effectLevel(SplashPotion.STRENGTH) == 2 && player.timedEffects().size() == 2, "Timed effects");
    }

    private void chest(World world, int count, boolean write) {
        var storage = server.getBuildingStorage(world);
        if (write) {
            world.setBlockState(3,67,4,world.blockStates().type("minecraft:chest").defaultState());
            var contents = new ArrayList<>(storage.contents(CHEST));
            contents.set(0, new Stack(0,count));
            storage.setContents(CHEST, contents);
        }
        check(world.blockState(3,67,4).identifier().equals("minecraft:chest"), "Chest block");
        check(storage.contents(CHEST).getFirst().count() == count, "Chest items");
    }

    private void runCheck(String mode) throws Exception {
        server.start(new String[0]);
        try {
            join();
            var api = server.getPluginManager().find("MultiWorld").orElseThrow().getContext().worlds();
            var pluginData = server.getPluginManager().find("MultiWorld").orElseThrow().getContext().data();
            var home = server.getDefaultWorld();
            if (mode.equals("write")) {
                var other = api.create("Visit", 524L, WorldService.Preset.FLAT).get(8,TimeUnit.SECONDS);
                var unsafe = api.createCustom("Empty", 8L, "check:air", new BlockPosition(0,65,0), (context, chunk) -> {}).get(8,TimeUnit.SECONDS);
                var nether = api.loaded().stream().filter(w -> w.settings().dimensionId() == 1).findFirst().orElseThrow();
                tick(() -> {
                    var player = session.player;
                    player.setGameMode(0);
                    player.damage(5);
                    player.setActiveInventory(BuildingInventory.empty().withSlot(0,new Stack(0,17)));
                    var armor = new ArrayList<>(SurvivalSlots.EMPTY.armor());
                    armor.set(0,new Stack(ItemRegistry.materialIndex("minecraft:iron_helmet"),1));
                    player.setSurvivalSlots(new SurvivalSlots(armor, SurvivalSlots.EMPTY.handGrid(), SurvivalSlots.EMPTY.tableGrid()));
                    session.survival.extendEffect(SplashPotion.STRENGTH, 6000);
                    session.survival.extendEffect(SplashPotion.STRENGTH_II, 3000);
                    pluginData.put("check_world",other.id().toString());
                    chest(home, 11, true);
                    chest(other, 19, true);
                });
                var cancel = new java.util.concurrent.atomic.AtomicBoolean(true);
                server.getEventBus().register(PlayerWorldChangeEvent.class, event -> event.setCancelled(cancel.getAndSet(false)));
                move(other,false);
                move(unsafe,false);
                var broken = api.createCustom("Broken", 9L, "check:broken", new BlockPosition(0,65,0),
                        (context, chunk) -> { if (chunk.x() == 1) throw new IllegalStateException("Simulated terrain failure"); })
                        .get(8,TimeUnit.SECONDS);
                move(broken,false);
                check(!broken.hasChunkUsers() && !unsafe.hasChunkUsers(), "Failed transfer leaked a chunk");
                move(other,true);
                move(home,true);
                var portal = new CompletableFuture<Boolean>();
                tick(() -> {
                    int y = Math.round(session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET);
                    var origin = new BlockPosition((int)Math.floor(session.player.x()), y, (int)Math.floor(session.player.z()));
                    home.setBlockState(origin.x(), y, origin.z(), home.blockStates().type("minecraft:portal").defaultState());
                    session.travel.request(session.player,nether,origin,null,portal::complete);
                });
                waitFor(() -> session.pendingWorldChange != null || portal.isDone());
                tick(session::finishWorldChange);
                check(portal.get() && session.currentWorld == nether, "Portal transfer");
                verifyPlayer();
                move(other,true);
                var timeout = start(nether);
                waitFor(() -> session.pendingWorldChange != null || timeout.isDone());
                check(!timeout.isDone(), "Expected dimension handshake");
                waitFor(timeout::isDone);
                check(!timeout.get() && session.player.world() == other && !nether.hasChunkUsers(), "Timeout rollback");
                tick(session::finishWorldChange);
                verifyPlayer();
                var pending = start(nether);
                waitFor(() -> session.pendingWorldChange != null || pending.isDone());
                tick(session::close);
                check(!pending.get() && !nether.hasChunkUsers(), "Disconnect leaked a transfer");
                join();
                check(session.currentWorld == other, "Disconnect saved wrong world");
                verifyPlayer();
                api.save(other).get(8,TimeUnit.SECONDS);
                Files.writeString(ID,other.id()+" "+session.player.x()+" "+session.player.y()+" "+session.player.z());
                tick(() -> session.player.setActiveInventory(session.player.activeInventory().withSlot(0,new Stack(0,16))));
                Thread.sleep(11000);
                tick(() -> {});
                server.getPlayerManager().flush();
                try (var store = new PlayerDataStore(Path.of("playerdata"))) {
                    var auto = store.load(id).orElseThrow();
                    check(auto.worldId().equals(other.id()) && auto.inventory().contents().slots().getFirst().count() == 16, "Autosave");
                }
                tick(() -> session.player.setActiveInventory(session.player.activeInventory().withSlot(0,new Stack(0,17))));
                server.requestBackup();
                waitFor(() -> server.backupStatus().startsWith("Backup saved"));
            } else {
                var other = server.getWorldManager().world("Visit");
                check(session.currentWorld == other, "Restored world");
                check(Files.readString(ID).equals(other.id()+" "+session.player.x()+" "+session.player.y()+" "+session.player.z()), "Position or world ID");
                verifyPlayer();
                check(pluginData.get("check_world").orElseThrow().equals(other.id().toString()), "Plugin metadata");
                chest(home,11,false);
                chest(other,19,false);
                move(home,true);
                move(other,true);
                var nether = api.loaded().stream().filter(w -> w.settings().dimensionId() == 1).findFirst().orElseThrow();
                var dying = start(nether);
                waitFor(() -> session.pendingWorldChange != null || dying.isDone());
                tick(() -> {
                    check(session.combat.damagePlayer(100, " died.", session.player.inputTick()), "Lethal damage");
                    session.travel.tick();
                    session.finishWorldChange();
                    session.moveToWorldSpawn(session.player.inputTick(), true);
                });
                check(!dying.get() && session.player.world() == other && session.player.health() == SteorraPlayer.MAX_HEALTH, "Respawn");
                check(session.player.timedEffects().isEmpty() && session.player.activeInventory().slots().getFirst().count()==17, "Death state");
            }
            System.out.println("PASSED " + mode);
        } finally {
            try { if (session != null && session.player != null) tick(session::close); }
            finally { server.stop(); }
        }
    }
}
