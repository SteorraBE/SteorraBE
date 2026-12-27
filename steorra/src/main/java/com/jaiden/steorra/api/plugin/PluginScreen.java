package com.jaiden.steorra.api.plugin;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.util.*;

public sealed interface PluginScreen {
    record Form(String title, String body, List<String> buttons) implements PluginScreen {
        public Form {
            buttons = List.copyOf(buttons);
            if (title.isBlank() || title.length() > 128 || body.length() > 4096 || buttons.isEmpty()
                    || buttons.size() > 64 || buttons.stream().anyMatch(s -> s.isBlank() || s.length() > 256))
                throw new IllegalArgumentException("Invalid form size or empty title/button");
        }
    }

    record Chest(BlockPosition anchor, CustomInventory inventory) implements PluginScreen {
        public Chest {
            Objects.requireNonNull(anchor);
            Objects.requireNonNull(inventory);
        }
    }
}
