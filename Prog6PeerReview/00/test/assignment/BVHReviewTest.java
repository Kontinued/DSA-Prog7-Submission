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
 * Peer review tests for submission 00.
 *
 * Expected answers come from two places. The assignment prints the whole tree for
 * four triangles in Section 2.1, so that output is an oracle the staff wrote. Both
 * queries also have an obvious slow version, a loop over every triangle, which is
 * short enough to be plainly correct and can be checked against hundreds of random
 * inputs. A wrong bounding box shows up through the second one: too small a box
 * prunes a subtree, so a query misses a triangle and the two disagree.
 *
 * This submission makes size(), isBalanced() and hasValidBoundingBoxes() public, so
 * those are checked directly too. Random tests use fixed seeds and print the input
 * that failed.
 */
public class BVHReviewTest {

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

    // ---------- the assignment's own example ----------

    /**
     * Prints the Section 2.1 tree and checks its shape. The text is not compared
     * exactly because the assignment does not pin down whether coordinates print as
     * integers or decimals; the line counts and indentation are compared instead.
     */
    @Test
    void testSpecExampleHasFourLeavesAndThreeBoxes() {
        bvh.buildBVH(spec());
        String printed = bvh.toString();
        System.out.println("---- toString() for the Section 2.1 example ----");
        System.out.println(printed);

        int leaves = 0;
        int boxes = 0;
        for (String line : printed.split("\n")) {
            if (line.trim().isEmpty()) {
                continue;
            }
            if (line.contains("[")) {
                boxes++;
            } else {
                leaves++;
            }
        }
        assertEquals(4, leaves, "expected four leaf lines:\n" + printed);
        assertEquals(3, boxes, "expected three bounding box lines:\n" + printed);
        assertEquals(0, countTabs(printed.split("\n")[0]), "the root line should not be indented");
    }

    private static int countTabs(String line) {
        int tabs = 0;
        while (tabs < line.length() && line.charAt(tabs) == '\t') {
            tabs++;
        }
        return tabs;
    }

    /** Both split methods give the same split line on this example, so the trees must match. */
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

    /** The tree holds a set of triangles, so input order must not matter. */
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
    void testOneTriangleMakesASingleLeaf() {
        List<Shape> one = new ArrayList<>();
        one.add(A);
        bvh.buildBVH(one);

        assertEquals(1, bvh.size(), "size() wrong for one triangle");
        assertEquals(0, bvh.height(), "a tree holding one triangle should have height 0");
        assertTrue(bvh.hasValidBoundingBoxes(), "box invalid for a single leaf");
    }

    @Test
    void testEmptyAndNullBuildsAnswerQueriesSafely() {
        bvh.buildBVH(new ArrayList<Shape>());
        assertEquals(0, bvh.size(), "size() should be 0 after an empty build");
        assertEquals("", bvh.toString(), "toString() should be empty for an empty tree");
        assertTrue(bvh.findCollision(new Point2D.Double(1, 1)).isEmpty(),
                "an empty tree reported a collision");
        assertNull(bvh.intersectRay(new Point2D.Double(0, 0), new Vector2D(1, 0)),
                "an empty tree returned a shape for a ray");

        BoundedVolumeHierarchy fromNull = new BoundedVolumeHierarchy();
        fromNull.buildBVH(null);
        assertEquals(0, fromNull.size(), "size() should be 0 after buildBVH(null)");
    }

    // ---------- structure after building ----------

    @Test
    void testMedianBuildIsBalancedWithValidBoxes() {
        Random random = new Random(11);
        List<Shape> shapes = randomShapes(random, 64);
        bvh.setSplitMethod(BVH.SplitMethod.SPLIT_MEDIAN);
        bvh.buildBVH(shapes);

        assertEquals(shapes.size(), bvh.size(), "size() lost or duplicated triangles");
        assertTrue(bvh.isBalanced(), "a median split build came out unbalanced");
        assertTrue(bvh.hasValidBoundingBoxes(), "a box does not surround its children");
        assertTrue(bvh.height() <= 10,
                "height " + bvh.height() + " is far above log2(64) = 6");
    }

    @Test
    void testEveryTriangleIsFindableAtItsOwnCenter() {
        Random random = new Random(13);
        List<Shape> shapes = randomShapes(random, 30);
        bvh.buildBVH(shapes);

        for (Shape shape : shapes) {
            assertTrue(bvh.findCollision(shape.getCenter()).contains(shape),
                    "a triangle was not found at its own center: " + shape);
        }
    }

    // ---------- findCollision ----------

    @Test
    void testFindCollisionOnKnownPoints() {
        bvh.buildBVH(spec());
        assertTrue(bvh.findCollision(new Point2D.Double(0.9, 0.5)).contains(A),
                "(0.9, 0.5) lies in the first triangle but was not reported");
        assertTrue(bvh.findCollision(new Point2D.Double(-50, -50)).isEmpty(),
                "a point far outside every triangle reported a hit");
        assertTrue(bvh.findCollision(null).isEmpty(), "findCollision(null) reported hits");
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

    /** Containment cannot depend on tree shape, so the two builds must agree. */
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
        assertNull(bvh.intersectRay(null, new Vector2D(1, 0)),
                "intersectRay with a null origin returned a shape");
    }

    /**
     * The main correctness test for intersectRay. Compared by distance, not identity,
     * because when two triangles are equally far the interface allows either answer.
     */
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

        assertEquals(5, bvh.size(), "size() wrong after insert");
        assertTrue(bvh.findCollision(extra.getCenter()).contains(extra),
                "an inserted triangle cannot be found at its own center");
        assertTrue(bvh.hasValidBoundingBoxes(), "boxes were not updated up the tree after insert");
    }

    @Test
    void testRemovedTriangleCannotBeFound() {
        bvh.buildBVH(spec());
        bvh.remove(A);

        assertEquals(3, bvh.size(), "size() wrong after remove");
        assertFalse(bvh.findCollision(A.getCenter()).contains(A),
                "a removed triangle is still reported");
        assertTrue(bvh.hasValidBoundingBoxes(), "boxes were not recomputed after remove");

        for (Shape shape : spec()) {
            bvh.remove(shape);
        }
        assertEquals(0, bvh.size(), "size() should be 0 after removing everything");
        assertEquals("", bvh.toString(), "toString() should be empty after removing everything");
    }

    @Test
    void testRemovingSomethingNotPresentChangesNothing() {
        bvh.buildBVH(spec());
        String before = bvh.toString();
        bvh.remove(new Triangle(new Point(900, 900), new Point(910, 900), new Point(905, 910)));

        assertEquals(4, bvh.size(), "size() changed after removing a triangle that is not there");
        assertEquals(before, bvh.toString(), "the tree changed after a no-op remove");
    }

    /**
     * The test most likely to catch a rebalancing bug, since each insert or remove can
     * rotate a subtree the other just touched. Invariants are checked after every step,
     * then the whole tree is compared against brute force, which is what would reveal a
     * bounding box left stale by a rotation.
     */
    @Test
    void testManyUpdatesKeepInvariantsAndStillAgreeWithBruteForce() {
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
            assertEquals(live.size(), bvh.size(), "size() wrong at step " + step);
            assertTrue(bvh.isBalanced(), "tree unbalanced at step " + step);
            assertTrue(bvh.hasValidBoundingBoxes(), "a box is wrong at step " + step);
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

    @Test
    void testMovementKeysMoveTheSquareAndOtherKeysDoNot() {
        Visualization view = new Visualization();
        view.setBoundingVolumeHierarchy(emptyTree());
        int step = Visualization.STEP;

        assertTrue(view.moveSquare('d'), "moving right into empty space was refused");
        assertEquals(step, view.getSquareX(), "'d' should increase x by one step");
        assertTrue(view.moveSquare('a'), "moving left into empty space was refused");
        assertEquals(0, view.getSquareX(), "'a' should decrease x by one step");
        assertTrue(view.moveSquare('s'), "moving down into empty space was refused");
        assertEquals(step, view.getSquareY(), "'s' should increase y by one step");
        assertTrue(view.moveSquare('w'), "moving up into empty space was refused");
        assertEquals(0, view.getSquareY(), "'w' should decrease y by one step");

        assertFalse(view.moveSquare('q'), "an unrelated key asked for a redraw");
        assertEquals(0, view.getSquareX(), "an unrelated key moved the square");
    }

    @Test
    void testSquareCannotWalkIntoATriangle() {
        List<Shape> wall = new ArrayList<>();
        wall.add(new Triangle(new Point(15, -40), new Point(15, 40), new Point(60, 0)));
        BoundedVolumeHierarchy tree = new BoundedVolumeHierarchy();
        tree.buildBVH(wall);

        Visualization view = new Visualization();
        view.setBoundingVolumeHierarchy(tree);
        for (int i = 0; i < 20; i++) {
            view.moveSquare('d');
        }

        Point2D.Double where = new Point2D.Double(view.getSquareX(), view.getSquareY());
        assertTrue(tree.findCollision(where).isEmpty(),
                "the square's center ended up inside a triangle at " + where);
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
            assertTrue(pixel.x >= 0 && pixel.x < Visualization.FRAME_SIZE
                            && pixel.y >= 0 && pixel.y < Visualization.FRAME_SIZE,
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
