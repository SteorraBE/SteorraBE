package com.example;

import com.jaiden.steorra.extension.Contributions;
import com.jaiden.steorra.extension.Extension;
import com.jaiden.steorra.extension.Messages;
import com.jaiden.steorra.extension.Storage;

public final class Welcome implements Extension {
    private Messages messages;

    @Override
    public Activation define(Contributions plan) {
        plan.permission("welcome.greet", true);
        plan.command("greet", "Print a greeting", "welcome.greet",
                call -> call.reply().accept("Hello from Steorra 2"));
        plan.joined(player -> messages.send(player.id(), "Welcome, " + player.name()));
        return services -> {
            messages = services.use(Messages.class);
            Storage storage = services.use(Storage.class);
            storage.put("last-start", java.time.Instant.now().toString());
        };
    }
}
