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
}
