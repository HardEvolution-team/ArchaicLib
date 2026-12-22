package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.pathfinding.NodeProcessor;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathFinder;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * A* with a real node budget. The vanilla 1.12 finder gives up after 200 nodes, which in a cave is about 15
 * blocks of corridor: the hunter got a stub of a path towards the nearest wall and ran into it.
 */
public class HunterPathFinder extends PathFinder {
    private static final class Node {
        final PathPoint p;
        final Node from;
        final float cost, walked, total;
        Node(PathPoint p, Node from, float cost, float walked, float total) { this.p = p; this.from = from; this.cost = cost; this.walked = walked; this.total = total; }
    }

    private final NodeProcessor nodes;
    private final int budget;
    private final PathPoint[] options = new PathPoint[32];

    public HunterPathFinder(NodeProcessor nodes, int budget) {
        super(nodes);
        this.nodes = nodes;
        this.budget = budget;
    }

    @Override
    public Path findPath(IBlockAccess w, EntityLiving e, Entity target, float range) {
        return search(w, e, target.posX, target.getEntityBoundingBox().minY, target.posZ, range);
    }

    @Override
    public Path findPath(IBlockAccess w, EntityLiving e, BlockPos pos, float range) {
        return search(w, e, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, range);
    }

    private Path search(IBlockAccess w, EntityLiving e, double x, double y, double z, float range) {
        nodes.init(w, e);
        try {
            PathPoint start = nodes.getStart(), end = nodes.getPathPointToCoords(x, y, z);
            return start == null || end == null ? null : run(start, end, range);
        } finally {
            nodes.postProcess();
        }
    }

    private Path run(PathPoint start, PathPoint end, float range) {
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Float.compare(a.total, b.total));
        Map<PathPoint, Float> best = new HashMap<>();
        Node first = new Node(start, null, 0, 0, start.distanceTo(end)), closest = first;
        float closestDist = start.distanceTo(end);
        open.add(first);
        best.put(start, 0f);
        for (int i = 0; i < budget && !open.isEmpty(); ) {
            Node n = open.poll();
            if (n.p.visited) continue;
            i++;
            if (n.p.equals(end)) { closest = n; break; }
            float d = n.p.distanceTo(end);
            if (d < closestDist) { closestDist = d; closest = n; }
            n.p.visited = true;
            int count = nodes.findPathOptions(options, n.p, end, range);
            for (int k = 0; k < count; k++) {
                PathPoint q = options[k];
                float step = n.p.distanceTo(q), walked = n.walked + step, cost = n.cost + step + q.costMalus;
                Float old = best.get(q);
                if (walked >= range * 1.5f || old != null && old <= cost) continue;
                best.put(q, cost);
                open.add(new Node(q, n, cost, walked, cost + q.distanceTo(end) * 1.15f));
            }
        }
        if (closest == first) return null;
        List<PathPoint> out = new ArrayList<>();
        for (Node n = closest; n != null; n = n.from) out.add(n.p);
        Collections.reverse(out);
        return new Path(out.toArray(new PathPoint[0]));
    }
}
