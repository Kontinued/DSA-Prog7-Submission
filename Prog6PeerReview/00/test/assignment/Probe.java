package assignment;

import java.awt.Point;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Diagnostics for submission 00, not a test. Reports the things the assignment does
 * not specify, so the review can describe them rather than assert them: null
 * handling, the cost of each split method, speed at scale, and behavior at extreme
 * coordinates.
 */
public class Probe {

    private static Triangle tri(int ax, int ay, int bx, int by, int cx, int cy) {
        return new Triangle(new Point(ax, ay), new Point(bx, by), new Point(cx, cy));
    }

    private static List<Shape> listOf(Shape... shapes) {
        List<Shape> list = new ArrayList<>();
        for (Shape shape : shapes) {
            list.add(shape);
        }
        return list;
    }

    private static String describe(RuntimeException e) {
        return "threw " + e.getClass().getSimpleName()
                + (e.getMessage() == null ? ", no message" : ": " + e.getMessage());
    }

    public static void main(String[] args) {
        List<Shape> spec = listOf(
                tri(0, 0, 1, 0, 1, 2), tri(1, 5, 2, 3, 3, 5),
                tri(2, 2, 3, 1, 4, 2), tri(4, 5, 5, 4, 5, 5));

        System.out.println("=== null handling ===");
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.buildBVH(spec);
            b.insert(null);
            System.out.println("  insert(null)         -> accepted, size " + b.size());
        } catch (RuntimeException e) {
            System.out.println("  insert(null)         -> " + describe(e));
        }
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.buildBVH(spec);
            b.remove(null);
            System.out.println("  remove(null)         -> accepted, size " + b.size());
        } catch (RuntimeException e) {
            System.out.println("  remove(null)         -> " + describe(e));
        }
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.buildBVH(spec);
            System.out.println("  findCollision(null)  -> returned " + b.findCollision(null));
        } catch (RuntimeException e) {
            System.out.println("  findCollision(null)  -> " + describe(e));
        }
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.buildBVH(spec);
            System.out.println("  intersectRay(null)   -> returned "
                    + b.intersectRay(null, new Vector2D(1, 0)));
        } catch (RuntimeException e) {
            System.out.println("  intersectRay(null)   -> " + describe(e));
        }
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.buildBVH(listOf(tri(0, 0, 4, 0, 2, 4), null));
            System.out.println("  null inside the list -> accepted, size " + b.size());
        } catch (RuntimeException e) {
            System.out.println("  null inside the list -> " + describe(e));
        }
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.setSplitMethod(null);
            b.buildBVH(spec);
            System.out.println("  setSplitMethod(null) -> accepted, size " + b.size());
        } catch (RuntimeException e) {
            System.out.println("  setSplitMethod(null) -> " + describe(e));
        }
        try {
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.setSplitMethod(BVH.SplitMethod.SPLIT_SURFACE_AREA);
            b.buildBVH(spec);
            System.out.println("  SPLIT_SURFACE_AREA   -> accepted, size " + b.size()
                    + ", height " + b.height() + ", balanced " + b.isBalanced());
        } catch (RuntimeException e) {
            System.out.println("  SPLIT_SURFACE_AREA   -> " + describe(e));
        }

        System.out.println();
        System.out.println("=== median vs midrange on exponentially spaced centers (n=8) ===");
        List<Shape> clustered = new ArrayList<>();
        int x = 1;
        for (int i = 0; i < 8; i++) {
            clustered.add(tri(x, 0, x + 1, 0, x, 1));
            x *= 4;
        }
        BoundedVolumeHierarchy median = new BoundedVolumeHierarchy();
        median.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        median.buildBVH(clustered);
        BoundedVolumeHierarchy midrange = new BoundedVolumeHierarchy();
        midrange.setSplitMethod(BVH.SplitMethod.SPLIT_MIDRANGE);
        midrange.buildBVH(clustered);
        System.out.println("  median   height " + median.height());
        System.out.println("  midrange height " + midrange.height() + "  (n-1 = 7 is a chain)");

        System.out.println();
        System.out.println("=== scale ===");
        Random random = new Random(61);
        Set<Shape> unique = new HashSet<>();
        while (unique.size() < 20000) {
            int px = random.nextInt(4000) - 2000;
            int py = random.nextInt(4000) - 2000;
            unique.add(tri(px, py, px + 8, py + 1, px + 1, py + 8));
        }
        BoundedVolumeHierarchy big = new BoundedVolumeHierarchy();
        big.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        long start = System.currentTimeMillis();
        big.buildBVH(new ArrayList<>(unique));
        System.out.println("  built " + big.size() + " triangles in "
                + (System.currentTimeMillis() - start) + " ms, height " + big.height()
                + ", balanced " + big.isBalanced() + "  (log2(20000) is about 14.3)");

        System.out.println();
        System.out.println("=== extreme coordinates, against the staff Triangle ===");
        int[] magnitudes = { 1000, 10000000, 100000000, 1000000000, Integer.MAX_VALUE / 2 };
        for (int m : magnitudes) {
            Triangle low = tri(-m, -m, -m + 10, -m, -m, -m + 10);
            Triangle high = tri(m - 10, m - 10, m, m - 10, m - 10, m);
            BoundedVolumeHierarchy b = new BoundedVolumeHierarchy();
            b.buildBVH(listOf(low, high));
            boolean treeLow = b.findCollision(low.getCenter()).contains(low);
            boolean staffLow = low.containsPoint(low.getCenter());
            System.out.printf("  +/- %,14d  tree %-5s  Shape.containsPoint %-5s  %s%n",
                    m, treeLow, staffLow, treeLow == staffLow ? "agree" : "DISAGREE");
        }
    }
}
