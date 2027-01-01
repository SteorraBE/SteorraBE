package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.extension.Sidebar;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockScoreboard.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

final class BedrockSidebar {
    private Sidebar current;
    private long nextId = 1;
    private final long[] ids = new long[15];

    void update(Sidebar next, Consumer<BedrockPacket> send) {
        if (Objects.equals(current, next)) return;
        if (current != null && (next == null || !current.title().equals(next.title()))) {
            send.accept(new Remove());
            current = null;
        }
        if (next == null) return;
        if (current == null) send.accept(new Display(next.title()));
        List<String> before = current == null ? List.of() : current.lines();
        var changes = new ArrayList<Entry>();
        for (int i = 0; i < Math.max(before.size(), next.lines().size()); i++) {
            String old = i < before.size() ? before.get(i) : null;
            String text = i < next.lines().size() ? next.lines().get(i) : null;
            if (Objects.equals(old, text)) continue;
            if (old != null) changes.add(Entry.remove(ids[i]));
            if (text != null) changes.add(new Entry(ids[i] = nextId++, i + 1, text));
        }
        if (!changes.isEmpty()) send.accept(new Scores(changes));
        current = next;
    }
}
