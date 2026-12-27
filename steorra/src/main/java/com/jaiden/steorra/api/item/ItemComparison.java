package com.jaiden.steorra.api.item;

import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.util.Objects;

public final class ItemComparison {
    private ItemComparison() {}
    public static boolean sameItem(Stack left, Stack right) {
        return Objects.requireNonNull(left, "left").sameKind(Objects.requireNonNull(right, "right"));
    }
    public static boolean exactlyEqual(Stack left, Stack right) {
        return Objects.requireNonNull(left, "left").equals(Objects.requireNonNull(right, "right"));
    }
}
