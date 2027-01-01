package com.example;

import com.jaiden.steorra.extension.Contributions;
import com.jaiden.steorra.extension.Extension;
import com.jaiden.steorra.extension.Worlds;

public final class Arena implements Extension {
    public Activation define(Contributions plan) {
        plan.signals().worldLifecycle(change -> System.out.println(change.action() + " " + change.world()));
        return services -> {
            var worlds = services.use(Worlds.class);
            boolean exists = worlds.stored().stream().anyMatch(d -> d.name().equalsIgnoreCase("arena"));
            var load = exists ? worlds.open("arena", null) : worlds.create("arena", 42L, Worlds.Preset.FLAT);
            load.whenComplete((name, error) -> {
                if (error == null) System.out.println("Ready " + name);
                else System.err.println("Arena unavailable " + error);
            });
        };
    }
}
