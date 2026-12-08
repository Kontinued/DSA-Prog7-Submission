package assignment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Peer review tests for submission 01.
 *
 * Expected answers come from two places. The assignment prints the whole tree for
 * four triangles in Section 2.1, so that string is an oracle the staff wrote, and
 * this submission matches it exactly. Both queries also have an obvious slow
 * version, a loop over every triangle, which is short enough to be plainly correct
 * and can be checked against hundreds of random inputs.
 *
 * This submission exposes only the interface, with no size, height or bounding box
 * accessor, so the tree is counted from its printed output and a wrong bounding box
 * is caught indirectly: a box that is too small prunes a subtree, so a query misses
 * a triangle and disagrees with brute force. Null behavior is reported by
 * FormatProbe rather than asserted here, since the assignment does not specify it.
 *
 * Random tests use fixed seeds and print the input that failed.
 */
public class BVHReviewTest {

    /** The frame is 400x400. This submission does not expose the constant. */
    private static final int FRAME_SIZE = 400;

    private static final Triangle A = new Triangle(new Point(0, 0), new Point(1, 0), new Point(1, 2));
    private static final Triangle B = new Triangle(new Point(1, 5), new Point(2, 3), new Point(3, 5));
    private static final Triangle C = new Triangle(new Point(2, 2), new Point(3, 1), new Point(4, 2));
    private static final Triangle D = new Triangle(new Point(4, 5), new Point(5, 4), new Point(5, 5));

    private BoundedVolumeHierarchy bvh;

    @BeforeEach
    void setup() {
        bvh = new BoundedVolumeHierarchy();
    }

    private static List<Shape> spec() {
        List<Shape> shapes = new ArrayList<>();
        shapes.add(A);
        shapes.add(B);
        shapes.add(C);
        shapes.add(D);
        return shapes;
    }

    /** Counts leaf lines in the printed tree: every line that is not a bounding box. */
    private static int leafCount(String printed) {
        int leaves = 0;
        for (String line : printed.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("[")) {
                leaves++;
            }
        }
        return leaves;
    }

    /** Depth of the printed tree: the most leading tabs on any line. */
    private static int printedDepth(String printed) {
        int deepest = 0;
        for (String line : printed.split("\n")) {
            int tabs = 0;
            while (tabs < line.length() && line.charAt(tabs) == '\t') {
                tabs++;
            }
            deepest = Math.max(deepest, tabs);
        }
        return deepest;
    }

    // ---------- the assignment's own example ----------

    /** The strongest test available: the assignment prints this exact tree. */
    @Test
    void testSpecExampleMatchesFigureTwoExactly() {
        bvh.buildBVH(spec());

        String expected =
                  "[(0, 0), (5, 5)]\n"
                + "\t[(0, 0), (3, 5)]\n"
                + "\t\t(0, 0) (1, 0) (1, 2)\n"
                + "\t\t(1, 5) (2, 3) (3, 5)\n"
                + "\t[(2, 1), (5, 5)]\n"
                + "\t\t(2, 2) (3, 1) (4, 2)\n"
                + "\t\t(4, 5) (5, 4) (5, 5)\n";

        assertEquals(expected, bvh.toString(),
                "the printed tree does not match Figure 2 of the assignment");
    }

    @Test
    void testBothSplitMethodsMatchOnTheSpecExample() {
        bvh.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        bvh.buildBVH(spec());

        BoundedVolumeHierarchy other = new BoundedVolumeHierarchy();
        other.setSplitMethod(BVH.SplitMethod.SPLIT_MIDRANGE);
        other.buildBVH(spec());

        assertEquals(bvh.toString(), other.toString(),
                "the two split methods disagree on the assignment's own example");
    }

    @Test
    void testInputOrderDoesNotChangeTheTree() {
        bvh.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        bvh.buildBVH(spec());
        String first = bvh.toString();

        List<Shape> reversed = spec();
        Collections.reverse(reversed);
        BoundedVolumeHierarchy other = new BoundedVolumeHierarchy();
        other.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        other.buildBVH(reversed);

        assertEquals(first, other.toString(), "reversing the input list changed the tree");
    }

    // ---------- small and empty inputs ----------

    @Test
    void testOneTrianglePrintsJustTheLeaf() {
        List<Shape> one = new ArrayList<>();
        one.add(A);
        bvh.buildBVH(one);

        assertEquals("(0, 0) (1, 0) (1, 2)\n", bvh.toString(),
                "a one triangle tree should print just the leaf, with no box");
    }

    @Test
    void testEmptyAndNullBuildsAnswerQueriesSafely() {
        bvh.buildBVH(new ArrayList<Shape>());
        assertEquals("", bvh.toString(), "an empty tree should print nothing");
        assertTrue(bvh.findCollision(new Point2D.Double(1, 1)).isEmpty(),
                "an empty tree reported a collision");
        assertNull(bvh.intersectRay(new Point2D.Double(0, 0), new Vector2D(1, 0)),
                "an empty tree returned a shape for a ray");

        BoundedVolumeHierarchy fromNull = new BoundedVolumeHierarchy();
        fromNull.buildBVH(null);
        assertEquals("", fromNull.toString(), "buildBVH(null) should leave the tree empty");
    }

    // ---------- structure after building ----------

    @Test
    void testEveryTriangleIsKeptAndFindableAtItsOwnCenter() {
        Random random = new Random(13);
        List<Shape> shapes = randomShapes(random, 40);
        bvh.buildBVH(shapes);

        assertEquals(shapes.size(), leafCount(bvh.toString()),
                "the printed tree does not hold one leaf per triangle");
        for (Shape shape : shapes) {
            assertTrue(bvh.findCollision(shape.getCenter()).contains(shape),
                    "a triangle was not found at its own center: " + shape);
        }
    }

    /** A median split halves the count each level, so the depth should be near log2(n). */
    @Test
    void testMedianBuildDepthIsLogarithmic() {
        Random random = new Random(11);
        List<Shape> shapes = randomShapes(random, 64);
        bvh.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        bvh.buildBVH(shapes);

        int depth = printedDepth(bvh.toString());
        assertTrue(depth <= 10, "depth " + depth + " is far above log2(64) = 6");
        assertEquals(64, leafCount(bvh.toString()), "triangles were lost during a median build");
    }

    @Test
    void testRebuildReplacesThePreviousTree() {
        Triangle old = new Triangle(new Point(0, 0), new Point(4, 0), new Point(2, 4));
        List<Shape> first = new ArrayList<>();
        first.add(old);
        bvh.buildBVH(first);

        Triangle fresh = new Triangle(new Point(100, 100), new Point(104, 100), new Point(102, 104));
        List<Shape> second = new ArrayList<>();
        second.add(fresh);
        bvh.buildBVH(second);

        assertEquals(1, leafCount(bvh.toString()), "a second build did not replace the first tree");
        assertTrue(bvh.findCollision(old.getCenter()).isEmpty(),
                "a triangle from the previous scene is still reported after a rebuild");
    }

    // ---------- findCollision ----------

    @Test
    void testFindCollisionOnKnownPoints() {
        bvh.buildBVH(spec());
        assertTrue(bvh.findCollision(new Point2D.Double(0.9, 0.5)).contains(A),
                "(0.9, 0.5) lies in the first triangle but was not reported");
        assertTrue(bvh.findCollision(new Point2D.Double(-50, -50)).isEmpty(),
                "a point far outside every triangle reported a hit");
    }

    /** The main correctness test for findCollision. */
    @Test
    void testFindCollisionAgreesWithBruteForce() {
        long seed = 2026;
        Random random = new Random(seed);
        List<Shape> shapes = randomShapes(random, 40);
        bvh.buildBVH(shapes);

        int hits = 0;
        for (int i = 0; i < 400; i++) {
            Point2D.Double point = queryPoint(random, shapes);
            Set<Shape> expected = bruteForceCollision(shapes, point);
            if (!expected.isEmpty()) {
                hits++;
            }
            assertEquals(expected, bvh.findCollision(point), "seed " + seed + ", point " + point);
        }
        assertTrue(hits > 20, "only " + hits + " of 400 points were inside anything; test was weak");
    }

    @Test
    void testBothSplitMethodsAgreeOnCollisions() {
        Random random = new Random(4242);
        List<Shape> shapes = randomShapes(random, 25);

        BoundedVolumeHierarchy median = new BoundedVolumeHierarchy();
        median.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        median.buildBVH(shapes);

        BoundedVolumeHierarchy midrange = new BoundedVolumeHierarchy();
        midrange.setSplitMethod(BVH.SplitMethod.SPLIT_MIDRANGE);
        midrange.buildBVH(shapes);

        for (int i = 0; i < 200; i++) {
            Point2D.Double point = queryPoint(random, shapes);
            assertEquals(median.findCollision(point), midrange.findCollision(point),
                    "the two split methods disagree at " + point);
        }
    }

    // ---------- intersectRay ----------

    @Test
    void testIntersectRayReturnsTheNearerTriangle() {
        Triangle near = new Triangle(new Point(10, -5), new Point(10, 5), new Point(20, 0));
        Triangle far = new Triangle(new Point(60, -5), new Point(60, 5), new Point(70, 0));
        List<Shape> two = new ArrayList<>();
        two.add(far);
        two.add(near);
        bvh.buildBVH(two);

        Shape hit = bvh.intersectRay(new Point2D.Double(0, 0), new Vector2D(1, 0));
        assertNotNull(hit, "a ray aimed at two triangles returned null");
        assertEquals(near, hit, "the ray returned the farther triangle");
        assertNull(bvh.intersectRay(new Point2D.Double(0, 0), new Vector2D(-1, 0)),
                "a ray pointed away from both triangles reported a hit");
    }

    /** Compared by distance, not identity, since equally far triangles allow either answer. */
    @Test
    void testIntersectRayAgreesWithBruteForce() {
        long seed = 777;
        Random random = new Random(seed);
        List<Shape> shapes = randomShapes(random, 30);
        bvh.buildBVH(shapes);

        int hits = 0;
        for (int i = 0; i < 300; i++) {
            Point origin = new Point(random.nextInt(120) - 60, random.nextInt(120) - 60);
            Vector2D direction = randomDirection(random);
            double expected = bruteForceNearestDistance(shapes, origin, direction);
            Shape actual = bvh.intersectRay(new Point2D.Double(origin.x, origin.y), direction);

            if (expected == Double.MAX_VALUE) {
                assertNull(actual, "seed " + seed + ": expected a miss from " + origin);
            } else {
                hits++;
                assertNotNull(actual, "seed " + seed + ": expected a hit from " + origin);
                Point2D.Double where = actual.findIntersection(origin, direction);
                assertNotNull(where, "the returned shape does not meet the ray: " + actual);
                double got = BVH.distanceBetweenPoints(
                        new Point2D.Double(origin.x, origin.y), where);
                assertTrue(Math.abs(got - expected) < 1e-6,
                        "seed " + seed + ": nearest hit should be " + expected + " but was " + got);
            }
        }
        assertTrue(hits > 20, "only " + hits + " of 300 rays hit anything; test was weak");
    }

    // ---------- insert and remove ----------

    @Test
    void testInsertedTriangleCanBeFound() {
        bvh.buildBVH(spec());
        Triangle extra = new Triangle(new Point(20, 20), new Point(24, 20), new Point(22, 24));
        bvh.insert(extra);

        assertEquals(5, leafCount(bvh.toString()), "the tree should hold five leaves after insert");
        assertTrue(bvh.findCollision(extra.getCenter()).contains(extra),
                "an inserted triangle cannot be found at its own center");
    }

    @Test
    void testRemovedTriangleCannotBeFound() {
        bvh.buildBVH(spec());
        bvh.remove(A);

        assertEquals(3, leafCount(bvh.toString()), "the tree should hold three leaves after remove");
        assertFalse(bvh.findCollision(A.getCenter()).contains(A),
                "a removed triangle is still reported");

        for (Shape shape : spec()) {
            bvh.remove(shape);
        }
        assertEquals("", bvh.toString(), "the tree should print nothing after removing everything");
    }

    @Test
    void testRemovingSomethingNotPresentChangesNothing() {
        bvh.buildBVH(spec());
        String before = bvh.toString();
        bvh.remove(new Triangle(new Point(900, 900), new Point(910, 900), new Point(905, 910)));
        assertEquals(before, bvh.toString(), "the tree changed after a no-op remove");
    }

    /**
     * The test most likely to catch a rebalancing bug, since each insert or remove can
     * rotate a subtree the other just touched. The brute force sweep afterwards is what
     * would reveal a bounding box left stale by a rotation, because too small a box
     * prunes a subtree and a triangle quietly goes missing.
     */
    @Test
    void testManyUpdatesStillAgreeWithBruteForce() {
        long seed = 8080;
        Random random = new Random(seed);
        List<Shape> live = new ArrayList<>(randomShapes(random, 24));
        bvh.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        bvh.buildBVH(live);

        for (int step = 0; step < 50; step++) {
            if (random.nextBoolean()) {
                Triangle next = randomTriangle(random);
                if (live.contains(next)) {
                    continue;
                }
                bvh.insert(next);
                live.add(next);
            } else if (live.size() > 2) {
                Shape victim = live.remove(random.nextInt(live.size()));
                bvh.remove(victim);
            }
            assertEquals(live.size(), leafCount(bvh.toString()),
                    "leaf count wrong at step " + step);
        }

        int hits = 0;
        for (int i = 0; i < 300; i++) {
            Point2D.Double point = queryPoint(random, live);
            Set<Shape> expected = bruteForceCollision(live, point);
            if (!expected.isEmpty()) {
                hits++;
            }
            assertEquals(expected, bvh.findCollision(point),
                    "seed " + seed + ": disagreement with brute force at " + point
                            + " after many updates");
        }
        assertTrue(hits > 15, "only " + hits + " of 300 points were inside anything; test was weak");
    }

    // ---------- Visualization ----------

    /** With no position getter, movement is observed through the pixels drawGUI returns. */
    @Test
    void testMovementKeysAreAcceptedAndOtherKeysAreNot() {
        Visualization view = new Visualization();
        view.setBoundingVolumeHierarchy(emptyTree());

        assertTrue(view.moveSquare('w'), "'w' was refused in an empty world");
        assertTrue(view.moveSquare('a'), "'a' was refused in an empty world");
        assertTrue(view.moveSquare('s'), "'s' was refused in an empty world");
        assertTrue(view.moveSquare('d'), "'d' was refused in an empty world");
        assertFalse(view.moveSquare('q'), "an unrelated key asked for a redraw");
    }

    @Test
    void testMovingChangesWhatIsVisible() {
        List<Shape> scene = new ArrayList<>();
        scene.add(new Triangle(new Point(40, -30), new Point(40, 30), new Point(90, 0)));
        BoundedVolumeHierarchy tree = new BoundedVolumeHierarchy();
        tree.buildBVH(scene);

        Visualization view = new Visualization();
        view.setBoundingVolumeHierarchy(tree);
        Set<Point> before = new HashSet<>(view.drawGUI());
        assertFalse(before.isEmpty(), "nothing was visible with a triangle straight ahead");

        for (int i = 0; i < 4; i++) {
            view.moveSquare('d');
        }
        assertFalse(before.equals(new HashSet<>(view.drawGUI())),
                "moving four steps did not change the rendered pixels");
    }

    @Test
    void testSquareCannotWalkThroughAWall() {
        List<Shape> wall = new ArrayList<>();
        wall.add(new Triangle(new Point(15, -40), new Point(15, 40), new Point(60, 0)));
        BoundedVolumeHierarchy tree = new BoundedVolumeHierarchy();
        tree.buildBVH(wall);

        Visualization view = new Visualization();
        view.setBoundingVolumeHierarchy(tree);

        boolean blocked = false;
        for (int i = 0; i < 20; i++) {
            if (!view.moveSquare('d')) {
                blocked = true;
                break;
            }
        }
        assertTrue(blocked, "the square walked twenty steps straight through a wall");
    }

    @Test
    void testDrawGUIStaysInsideTheFrameAndIsEmptyWithNoScene() {
        List<Shape> scene = new ArrayList<>();
        scene.add(new Triangle(new Point(40, -30), new Point(40, 30), new Point(90, 0)));
        scene.add(new Triangle(new Point(-90, -30), new Point(-40, -30), new Point(-65, 20)));
        BoundedVolumeHierarchy tree = new BoundedVolumeHierarchy();
        tree.buildBVH(scene);

        Visualization view = new Visualization();
        view.setBoundingVolumeHierarchy(tree);
        LinkedList<Point> pixels = view.drawGUI();
        assertFalse(pixels.isEmpty(), "drawGUI found nothing in a scene with two triangles");
        for (Point pixel : pixels) {
            assertTrue(pixel.x >= 0 && pixel.x < FRAME_SIZE
                            && pixel.y >= 0 && pixel.y < FRAME_SIZE,
                    "pixel " + pixel + " is outside the frame");
        }

        Visualization blank = new Visualization();
        blank.setBoundingVolumeHierarchy(emptyTree());
        assertTrue(blank.drawGUI().isEmpty(), "drawGUI reported pixels in an empty world");
    }

    // ---------- helpers ----------

    private static BoundedVolumeHierarchy emptyTree() {
        BoundedVolumeHierarchy empty = new BoundedVolumeHierarchy();
        empty.buildBVH(new ArrayList<Shape>());
        return empty;
    }

    /** The obvious slow version of findCollision: ask every triangle. */
    private static Set<Shape> bruteForceCollision(List<Shape> shapes, Point2D.Double point) {
        Set<Shape> found = new HashSet<>();
        for (Shape shape : shapes) {
            if (shape.containsPoint(point)) {
                found.add(shape);
            }
        }
        return found;
    }

    /** Distance to the nearest triangle a ray meets, or Double.MAX_VALUE for a miss. */
    private static double bruteForceNearestDistance(List<Shape> shapes, Point origin,
                                                    Vector2D direction) {
        double best = Double.MAX_VALUE;
        Point2D.Double from = new Point2D.Double(origin.x, origin.y);
        for (Shape shape : shapes) {
            Point2D.Double where = shape.findIntersection(origin, direction);
            if (where != null) {
                best = Math.min(best, BVH.distanceBetweenPoints(from, where));
            }
        }
        return best;
    }

    /** Half the points are spread over the area, half near a triangle, so hits are common. */
    private static Point2D.Double queryPoint(Random random, List<Shape> shapes) {
        if (shapes.isEmpty() || random.nextBoolean()) {
            return new Point2D.Double(random.nextInt(140) - 70, random.nextInt(140) - 70);
        }
        Point2D.Double center = shapes.get(random.nextInt(shapes.size())).getCenter();
        return new Point2D.Double(center.getX() + random.nextInt(7) - 3,
                                  center.getY() + random.nextInt(7) - 3);
    }

    private static Triangle randomTriangle(Random random) {
        int x = random.nextInt(120) - 60;
        int y = random.nextInt(120) - 60;
        return new Triangle(
                new Point(x, y),
                new Point(x + 1 + random.nextInt(12), y + random.nextInt(7) - 3),
                new Point(x + random.nextInt(7) - 3, y + 1 + random.nextInt(12)));
    }

    private static List<Shape> randomShapes(Random random, int count) {
        Set<Shape> unique = new HashSet<>();
        while (unique.size() < count) {
            unique.add(randomTriangle(random));
        }
        return new ArrayList<>(unique);
    }

    private static Vector2D randomDirection(Random random) {
        double angle = random.nextDouble() * 2 * Math.PI;
        return new Vector2D(Math.cos(angle), Math.sin(angle));
    }
}
