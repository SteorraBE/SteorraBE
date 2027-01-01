package com.jaiden.steorra.core.extension;

import java.util.List;

public record Sidebar(String title, List<String> lines) {
    public Sidebar {
        if (title == null || title.isBlank()) throw new IllegalArgumentException("A sidebar needs a title");
        lines = List.copyOf(lines);
        if (lines.size() > 15) throw new IllegalArgumentException("A sidebar supports up to 15 lines");
    }
}
