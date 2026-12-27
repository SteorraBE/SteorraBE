package com.example.myplugin;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.plugin.Plugin;
import com.jaiden.steorra.api.plugin.PluginScreen;
import java.util.List;

public final class MyPlugin extends Plugin {
    public MyPlugin() {
        super("MyPlugin");
    }

    @Override
    public void onEnable() {
        var api = getContext();
        api.permission("myplugin.hello", true);
        api.command(new CommandNode("hello", "Open the welcome menu", "myplugin.hello") {
            @Override
            public void execute(CommandContext context) {
                var sender = context.getSender();
                if (sender.playerId() == null) {
                    sender.sendMessage("MyPlugin is running on Steorra API " + api.apiVersion());
                    return;
                }
                api.server().player(sender.playerId()).ifPresent(player -> {
                    var menu = new PluginScreen.Form("Welcome", "Choose a greeting", List.of("Hello", "Welcome back"));
                    api.show(player, menu).thenAccept(choice -> choice.ifPresent(index -> {
                        api.data().put("greeting." + player.uniqueId(), Integer.toString(index));
                        sender.sendMessage(menu.buttons().get(index) + ", " + player.username() + "!");
                    }));
                });
            }
        });
    }
}
