package dev.minecraftharness.build;

/**
 * Inclusive build region used by {@code /mh buildat} (axis-aligned box) and
 * {@code /mh buildaround} (horizontal cylinder with a square bounding box).
 *
 * <p>The region starts at {@code (minX, minY, minZ)}. {@code sizeX/sizeY/sizeZ} describe the
 * bounding extents along +X/+Y/+Z, so the last writable block is {@code min + size - 1} on each
 * axis. A {@link Shape#CYLINDER} keeps the same bounding fields but additionally requires
 * {@code (x - centerX)^2 + (z - centerZ)^2 <= radius^2}. This class intentionally has no Bukkit
 * dependency so boundary logic stays unit-testable.</p>
 */
public record BuildRegion(Shape shape, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {

    public enum Shape { BOX, CYLINDER }

    public static final int MAX_SIDE = 256;
    public static final long MAX_VOLUME = 1_000_000L;
    public static final int MAX_RADIUS = 150;
    public static final int MAX_CIRCLE_HEIGHT = 128;
    public static final long MAX_CIRCLE_VOLUME = 6_000_000L;

    /** Existing box constructor, kept for callers and tests. */
    public BuildRegion(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        this(Shape.BOX, minX, minY, minZ, sizeX, sizeY, sizeZ);
    }

    public BuildRegion {
        if (shape == null) throw new IllegalArgumentException("shape is required");
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException("width/height/depth must be positive");
        }
        if ((long) minX + sizeX - 1 > Integer.MAX_VALUE
            || (long) minY + sizeY - 1 > Integer.MAX_VALUE
            || (long) minZ + sizeZ - 1 > Integer.MAX_VALUE
            || (long) minX + sizeX - 1 < Integer.MIN_VALUE
            || (long) minY + sizeY - 1 < Integer.MIN_VALUE
            || (long) minZ + sizeZ - 1 < Integer.MIN_VALUE) {
            throw new IllegalArgumentException("region extents overflow world coordinates");
        }
        if (shape == Shape.BOX) {
            if (sizeX > MAX_SIDE || sizeY > MAX_SIDE || sizeZ > MAX_SIDE) {
                throw new IllegalArgumentException("each side must be <= " + MAX_SIDE);
            }
            if ((long) sizeX * sizeY * sizeZ > MAX_VOLUME) {
                throw new IllegalArgumentException("volume must be <= " + MAX_VOLUME + " blocks");
            }
        } else {
            if (sizeX != sizeZ || (sizeX & 1) == 0) {
                throw new IllegalArgumentException("circular region needs a square odd bounding box");
            }
            int radius = (sizeX - 1) / 2;
            if (radius < 1 || radius > MAX_RADIUS) {
                throw new IllegalArgumentException("radius must be 1.." + MAX_RADIUS);
            }
            if (sizeY > MAX_CIRCLE_HEIGHT) {
                throw new IllegalArgumentException("height must be <= " + MAX_CIRCLE_HEIGHT);
            }
            if (circleArea(radius) * (long) sizeY > MAX_CIRCLE_VOLUME) {
                throw new IllegalArgumentException("circular volume must be <= " + MAX_CIRCLE_VOLUME
                    + " blocks (radius " + radius + " x height " + sizeY + ")");
            }
        }
    }

    /** Builds a cylinder with a square bounding box around {@code (centerX, centerZ)}. */
    public static BuildRegion cylinder(int centerX, int minY, int centerZ, int radius, int height) {
        if (radius < 1) throw new IllegalArgumentException("radius must be positive");
        if (radius > MAX_RADIUS) throw new IllegalArgumentException("radius must be <= " + MAX_RADIUS);
        if (height < 1) throw new IllegalArgumentException("height must be positive");
        if (height > MAX_CIRCLE_HEIGHT) throw new IllegalArgumentException("height must be <= " + MAX_CIRCLE_HEIGHT);
        int minX = centerX - radius;
        int minZ = centerZ - radius;
        int size = radius * 2 + 1;
        if ((long) centerX - radius < Integer.MIN_VALUE || (long) centerX + radius > Integer.MAX_VALUE
            || (long) centerZ - radius < Integer.MIN_VALUE || (long) centerZ + radius > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("region extents overflow world coordinates");
        }
        return new BuildRegion(Shape.CYLINDER, minX, minY, minZ, size, height, size);
    }

    public int maxX() {
        return minX + sizeX - 1;
    }

    public int maxY() {
        return minY + sizeY - 1;
    }

    public int maxZ() {
        return minZ + sizeZ - 1;
    }

    /** Horizontal center for a cylinder; bounding-box center for a box. */
    public int centerX() {
        return minX + (sizeX - 1) / 2;
    }

    public int centerZ() {
        return minZ + (sizeZ - 1) / 2;
    }

    public int radius() {
        return (sizeX - 1) / 2;
    }

    public boolean isCircular() {
        return shape == Shape.CYLINDER;
    }

    /** Anchor origin: the circle center, or the box minimum corner. */
    public int originX() {
        return isCircular() ? centerX() : minX;
    }

    public int originZ() {
        return isCircular() ? centerZ() : minZ;
    }

    public long volume() {
        if (shape == Shape.CYLINDER) {
            return circleArea(radius()) * (long) sizeY;
        }
        return (long) sizeX * sizeY * sizeZ;
    }

    public boolean contains(int x, int y, int z) {
        if (y < minY || y > maxY()) return false;
        if (shape == Shape.BOX) {
            return x >= minX && x <= maxX() && z >= minZ && z <= maxZ();
        }
        long dx = (long) x - centerX();
        long dz = (long) z - centerZ();
        long radius = radius();
        return dx * dx + dz * dz <= radius * radius;
    }

    public String describe() {
        if (shape == Shape.CYLINDER) {
            return "circle center=(" + centerX() + ", " + centerZ() + "), radius=" + radius()
                + ", y=" + minY + ".." + maxY() + " (height " + sizeY + "), bounding box x="
                + minX + ".." + maxX() + ", z=" + minZ + ".." + maxZ();
        }
        return "x=" + minX + ".." + maxX()
            + ", y=" + minY + ".." + maxY()
            + ", z=" + minZ + ".." + maxZ()
            + " (" + sizeX + "x" + sizeY + "x" + sizeZ + ")";
    }

    /** Exact number of integer (x,z) cells inside the circle, including the boundary. */
    public static long circleArea(int radius) {
        long area = 0;
        long rSq = (long) radius * radius;
        for (int x = -radius; x <= radius; x++) {
            int zMax = (int) Math.floor(Math.sqrt((double) (rSq - (long) x * x)));
            area += zMax * 2L + 1;
        }
        return area;
    }

    /** Parses six user supplied integers, applying all validation. */
    public static BuildRegion parse(String x, String y, String z, String w, String h, String d) {
        try {
            int px = Integer.parseInt(x);
            int py = Integer.parseInt(y);
            int pz = Integer.parseInt(z);
            int pw = Integer.parseInt(w);
            int ph = Integer.parseInt(h);
            int pd = Integer.parseInt(d);
            return new BuildRegion(px, py, pz, pw, ph, pd);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("coordinates and sizes must be integers");
        }
    }

    /** Parses {@code /mh buildaround <cx> <y> <cz> <radius> <height>}. */
    public static BuildRegion parseCircle(String cx, String y, String cz, String radius, String height) {
        try {
            return cylinder(
                Integer.parseInt(cx),
                Integer.parseInt(y),
                Integer.parseInt(cz),
                Integer.parseInt(radius),
                Integer.parseInt(height));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("center, radius and height must be integers");
        }
    }
}
