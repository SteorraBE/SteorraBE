package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.PriorityQueue;

final class MobNavigation {
    private static final int SEARCH_LIMIT = 64;
    private static final int SEARCH_RADIUS = 8;
    private static final int[][] DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final float[] HEIGHT_CHANGES = {0, 0.5F, 1, -0.5F, -1};

    private MobNavigation() {}

    static boolean canStand(World world, Point point, float width, float height) {
        return loaded(world, point, width, height)
                && PlayerCollision.canStand(world, point.x(), point.y(), point.z(), width, height);
    }

    static Point step(World world, Point from, Point goal, float speed, float width, float height) {
        double dx = goal.x() - from.x();
        double dz = goal.z() - from.z();
        double distance = Math.hypot(dx, dz);
        if (distance < 0.01) return null;
        double ratio = Math.min(1, speed / distance);
        Point next = landing(world, from, (float) (from.x() + dx * ratio),
                (float) (from.z() + dz * ratio), width, height);
        if (next != null) return next;

        ratio = Math.min(1, (speed + width / 2) / distance);
        var ledge = landing(world, from, (float) (from.x() + dx * ratio),
                (float) (from.z() + dz * ratio), width, height);
        return ledge != null && ledge.y() > from.y() ? ledge : null;
    }

    static ArrayDeque<Point> findRoute(World world, Point from, Point goal, float width, float height) {
        var route = new ArrayDeque<Point>();
        var origin = landing(world, from, (float) Math.floor(from.x()) + 0.5F,
                (float) Math.floor(from.z()) + 0.5F, width, height);
        if (origin == null) return route;

        var open = new PriorityQueue<>(Comparator.comparingDouble(Node::score));
        var visited = new HashSet<Point>();
        var start = new Node(origin, null, 0, distance(origin, goal));
        open.add(start);
        visited.add(origin);
        Node best = start;
        for (int explored = 0; explored < SEARCH_LIMIT && !open.isEmpty(); explored++) {
            Node node = open.remove();
            if (node.distance() < best.distance()) best = node;
            if (node.distance() <= 0.75) break;
            for (int[] direction : DIRECTIONS) {
                float x = node.point().x() + direction[0];
                float z = node.point().z() + direction[1];
                if (Math.abs(x - origin.x()) > SEARCH_RADIUS || Math.abs(z - origin.z()) > SEARCH_RADIUS) continue;
                Point next = landing(world, node.point(), x, z, width, height);
                if (next != null && visited.add(next)) {
                    open.add(new Node(next, node, node.steps() + 1, distance(next, goal)));
                }
            }
        }
        if (best == start) return route;
        for (Node node = best; node != null; node = node.previous()) route.addFirst(node.point());
        return route;
    }

    private static Point landing(World world, Point from, float x, float z, float width, float height) {
        for (float rise : HEIGHT_CHANGES) {
            var to = new Point(x, from.y() + rise, z);
            if (canStand(world, to, width, height) && clearPath(world, from, to, width, height)) return to;
        }
        return null;
    }

    static boolean clearPath(World world, Point from, Point to, float width, float height) {
        int samples = Math.max(1, (int) Math.ceil(Math.hypot(to.x() - from.x(), to.z() - from.z()) / 0.2));
        float top = Math.max(from.y(), to.y());
        for (int step = 0; step <= samples; step++) {
            float t = (float) step / samples;
            var point = new Point(from.x() + (to.x() - from.x()) * t, top, from.z() + (to.z() - from.z()) * t);
            if (!loaded(world, point, width, height)
                    || !PlayerCollision.bodyClear(world, point.x(), point.y(), point.z(), width, height)) return false;
        }
        return true;
    }

    private static boolean loaded(World world, Point point, float width, float height) {
        if (!PlayerCollision.insideHorizontalBounds(point.x(), point.z()) || !Float.isFinite(point.y())
                || point.y() <= world.settings().minY() || point.y() + height > world.settings().maxY() + 1) return false;
        double radius = width / 2.0;
        for (int x = chunkAt(point.x() - radius); x <= chunkAt(point.x() + radius); x++) {
            for (int z = chunkAt(point.z() - radius); z <= chunkAt(point.z() + radius); z++) {
                if (world.loadedChunk(x, z).isEmpty()) return false;
            }
        }
        return true;
    }

    private static int chunkAt(double coordinate) {
        return Math.floorDiv((int) Math.floor(coordinate), 16);
    }

    private static double distance(Point a, Point b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z()) + Math.abs(a.y() - b.y());
    }

    record Point(float x, float y, float z) {}
    private record Node(Point point, Node previous, int steps, double distance) {
        double score() { return steps + distance; }
    }
}
