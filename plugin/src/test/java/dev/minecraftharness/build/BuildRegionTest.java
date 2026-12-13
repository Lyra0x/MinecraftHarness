package dev.minecraftharness.build;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildRegionTest {

    @Test
    void regionIsInclusiveOnBothCorners() {
        BuildRegion r = new BuildRegion(10, 64, -5, 3, 4, 2);
        assertEquals(12, r.maxX());
        assertEquals(67, r.maxY());
        assertEquals(-4, r.maxZ());
        assertEquals(24, r.volume());

        assertTrue(r.contains(10, 64, -5));
        assertTrue(r.contains(12, 67, -4));
        assertTrue(r.contains(11, 65, -5));
        assertFalse(r.contains(9, 64, -5));
        assertFalse(r.contains(10, 63, -5));
        assertFalse(r.contains(10, 64, -6));
        assertFalse(r.contains(13, 64, -5));
        assertFalse(r.contains(10, 68, -5));
        assertFalse(r.contains(10, 64, -3));
    }

    @Test
    void singleBlockRegionOnlyContainsItsCorner() {
        BuildRegion r = new BuildRegion(0, 0, 0, 1, 1, 1);
        assertTrue(r.contains(0, 0, 0));
        assertFalse(r.contains(1, 0, 0));
        assertEquals(0, r.maxX());
    }

    @Test
    void negativeCoordinatesWork() {
        BuildRegion r = new BuildRegion(-20, -64, -20, 5, 5, 5);
        assertTrue(r.contains(-20, -64, -20));
        assertTrue(r.contains(-16, -60, -16));
        assertFalse(r.contains(-15, -60, -16));
    }

    @Test
    void rejectsNonPositiveSizes() {
        assertThrows(IllegalArgumentException.class, () -> new BuildRegion(0, 0, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new BuildRegion(0, 0, 0, 1, -1, 1));
    }

    @Test
    void rejectsSidesAndVolumesOverCap() {
        assertThrows(IllegalArgumentException.class,
            () -> new BuildRegion(0, 0, 0, BuildRegion.MAX_SIDE + 1, 1, 1));
        assertThrows(IllegalArgumentException.class,
            () -> new BuildRegion(0, 0, 0, 200, 200, 200));
    }

    @Test
    void rejectsOverflowingMaxCorner() {
        assertThrows(IllegalArgumentException.class,
            () -> new BuildRegion(Integer.MAX_VALUE, 0, 0, 2, 1, 1));
    }

    @Test
    void parseReportsBadIntegers() {
        assertThrows(IllegalArgumentException.class,
            () -> BuildRegion.parse("1", "2", "3", "x", "1", "1"));
        BuildRegion r = BuildRegion.parse("-1", "2", "3", "4", "5", "6");
        assertEquals(-1, r.minX());
        assertEquals(4, r.sizeX());
    }

    @Test
    void circleContainsCenterBoundaryAndHeight() {
        BuildRegion r = BuildRegion.cylinder(0, 64, 0, 5, 10);
        assertTrue(r.isCircular());
        assertEquals(0, r.centerX());
        assertEquals(0, r.centerZ());
        assertEquals(5, r.radius());
        assertEquals(-5, r.minX());
        assertEquals(5, r.maxX());
        assertEquals(64, r.minY());
        assertEquals(73, r.maxY());

        assertTrue(r.contains(0, 64, 0));
        assertTrue(r.contains(5, 64, 0));   // exactly radius
        assertTrue(r.contains(-5, 69, 0));
        assertTrue(r.contains(0, 69, 5));
        assertTrue(r.contains(3, 64, 4));   // 3^2 + 4^2 == 25
        assertFalse(r.contains(4, 64, 4));  // 32 > 25 (diagonal)
        assertFalse(r.contains(6, 64, 0));  // radius + 1
        assertFalse(r.contains(0, 63, 0));  // below ground
        assertFalse(r.contains(0, 74, 0));  // above height
        assertFalse(r.contains(5, 64, 5));  // bounding-box corner
        assertEquals(BuildRegion.circleArea(5) * 10, r.volume());
        assertTrue(r.describe().contains("radius=5"));
    }

    @Test
    void circleAllowsRadius150Height80() {
        BuildRegion r = BuildRegion.cylinder(-500, -60, -500, 150, 80);
        assertEquals(-500, r.centerX());
        assertEquals(-500, r.centerZ());
        assertEquals(-650, r.minX());
        assertEquals(-350, r.maxX());
        assertEquals(-60, r.minY());
        assertEquals(19, r.maxY());
        assertEquals(-500, r.originX());
        assertEquals(-500, r.originZ());

        assertTrue(r.contains(-500, -60, -500));
        assertTrue(r.contains(-350, 19, -500)); // exactly 150 east, top layer
        assertFalse(r.contains(-349, 19, -500)); // 151 east
        assertFalse(r.contains(-500, 20, -500)); // one above
        assertTrue(r.contains(-500 + 106, -60, -500 + 106)); // 106^2 * 2 = 22472 <= 22500
        assertFalse(r.contains(-500 + 107, -60, -500 + 107)); // 107^2 * 2 = 22898 > 22500
    }

    @Test
    void rejectsInvalidCircleParameters() {
        assertThrows(IllegalArgumentException.class, () -> BuildRegion.cylinder(0, 0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class,
            () -> BuildRegion.cylinder(0, 0, 0, BuildRegion.MAX_RADIUS + 1, 1));
        assertThrows(IllegalArgumentException.class, () -> BuildRegion.cylinder(0, 0, 0, 5, 0));
        assertThrows(IllegalArgumentException.class,
            () -> BuildRegion.cylinder(0, 0, 0, 5, BuildRegion.MAX_CIRCLE_HEIGHT + 1));
        assertThrows(IllegalArgumentException.class,
            () -> BuildRegion.cylinder(0, 0, 0, BuildRegion.MAX_RADIUS, BuildRegion.MAX_CIRCLE_HEIGHT));
        assertThrows(IllegalArgumentException.class,
            () -> BuildRegion.cylinder(Integer.MAX_VALUE, 0, 0, 1, 1));
    }

    @Test
    void parseCircleReportsBadIntegers() {
        assertThrows(IllegalArgumentException.class,
            () -> BuildRegion.parseCircle("1", "2", "3", "x", "5"));
        BuildRegion r = BuildRegion.parseCircle("-500", "-60", "-500", "150", "80");
        assertTrue(r.isCircular());
        assertEquals(150, r.radius());
    }
}
