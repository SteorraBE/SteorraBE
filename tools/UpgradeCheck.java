import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Invoked in a separate JVM for each boot by check-upgrade.py. */
public final class UpgradeCheck {
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    public static void main(String[] args) throws Exception {
        check(Files.exists(Path.of(".isolated-upgrade")), "Use check-upgrade.py on a backup");
        boolean write = args[0].equals("write");
        var server = new Server();
        server.start(new String[0]);
        try {
            server.getScheduler().submitSyncTask(() -> {
                var world = server.getDefaultWorld();
                var identity = new BedrockIdentity("UpgradeTester", new UUID(100, 200), "987650001", "", null, Map.of(), true);
                var manager = server.getPlayerManager();
                var player = manager.register(identity, new InetSocketAddress("127.0.0.1", 31000), world);
                var chest = new BlockPosition(-8, 202, 8);
                var storage = server.getBuildingStorage(world);
                if (write) {
                    server.getOperatorStore().grant(identity);
                    player.setActiveInventory(BuildingInventory.empty().withSlot(0, new Stack(0, 13)));
                    var ender = new ArrayList<>(player.enderChest());
                    ender.set(2, new Stack(0, 17));
                    check(player.commitEnderChest(player.inventory(), player.gameMode(), player.activeInventory(),
                            player.survivalSlots(), player.enderChest(), ender), "Ender chest setup");
                    var blocks = world.blockStates();
                    world.setBlockState(-8, 202, 8, blocks.type("minecraft:chest").defaultState());
                    var items = new ArrayList<>(storage.contents(chest));
                    items.set(3, new Stack(0, 19));
                    storage.setContents(chest, items);
                    world.setBlockState(-6, 200, 8, blocks.type("minecraft:gold_block").defaultState());
                    for (int y = 201; y <= 203; y++)
                        world.setBlockState(-6, y, 8, blocks.type("minecraft:air").defaultState());
                    check(player.tryMoveToWorld(world, new BlockPosition(-6, 201, 8), 1), "Position setup");
                }
                player.prepareJoinPosition();
                check(server.getOperatorStore().isOperator(identity), "Operator lost");
                check(player.activeInventory().slots().getFirst().equals(new Stack(0, 13)), "Inventory");
                check(player.enderChest().get(2).equals(new Stack(0, 17)), "Ender chest");
                check(world.blockState(-6, 200, 8).identifier().equals("minecraft:gold_block"), "Build");
                check(world.blockState(-8, 202, 8).identifier().equals("minecraft:chest"), "Chest");
                check(storage.contents(chest).get(3).equals(new Stack(0, 19)), "Container contents");
                check(player.world() == world && player.x() == -5.5f && player.z() == 8.5f, "Position");
                System.out.println("Verified upgrade " + world.id() + " " + player.x() + " " + player.y() + " " + player.z());
                check(manager.unregister(player), "Logout");
            }).get(20, TimeUnit.SECONDS);
        } finally {
            server.stop();
        }
    }
}
