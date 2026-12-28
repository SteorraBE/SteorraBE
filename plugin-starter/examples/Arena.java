import com.jaiden.steorra.api.event.WorldLifecycleEvent;
import com.jaiden.steorra.api.plugin.Plugin;
import com.jaiden.steorra.api.world.WorldService;

public final class Arena extends Plugin {
    public Arena() { super("Arena"); }

    @Override public void onEnable() {
        var api = getContext();
        var worlds = api.worlds();
        api.listen(WorldLifecycleEvent.class, event ->
                System.out.println(event.action() + " " + event.world().name()));
        var exists = worlds.stored().stream().anyMatch(d -> d.name().equalsIgnoreCase("arena"));
        var load = exists ? worlds.open("arena")
                : worlds.create("arena", 42L, WorldService.Preset.FLAT);
        load.whenComplete((world, error) -> {
            if (!api.isOpen()) return;
            if (error != null) System.err.println("Arena unavailable " + error);
            else System.out.println("Arena ready " + world.id());
        });
    }
}
