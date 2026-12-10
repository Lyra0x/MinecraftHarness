package dev.minecraftharness.build;

/**
 * Inclusive axis-aligned build region used by {@code /mh buildat}.
 *
 * <p>The region starts at {@code (minX, minY, minZ)}. {@code sizeX/sizeY/sizeZ} are positive
 * extents along +X/+Y/+Z, so the last writable block is {@code min + size - 1} on each axis.
 * This class intentionally has no Bukkit dependency so boundary logic stays unit-testable.</p>
 */
public record BuildRegion(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {

    public static final int MAX_SIDE = 256;
    public static final long MAX_VOLUME = 1_000_000L;

    public BuildRegion {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException("width/height/depth must be positive");
        }
        if (sizeX > MAX_SIDE || sizeY > MAX_SIDE || sizeZ > MAX_SIDE) {
            throw new IllegalArgumentException("each side must be <= " + MAX_SIDE);
        }
        if ((long) sizeX * sizeY * sizeZ > MAX_VOLUME) {
            throw new IllegalArgumentException("volume must be <= " + MAX_VOLUME + " blocks");
        }
        if ((long) minX + sizeX - 1 > Integer.MAX_VALUE
            || (long) minY + sizeY - 1 > Integer.MAX_VALUE
            || (long) minZ + sizeZ - 1 > Integer.MAX_VALUE
            || (long) minX + sizeX - 1 < Integer.MIN_VALUE
            || (long) minY + sizeY - 1 < Integer.MIN_VALUE
            || (long) minZ + sizeZ - 1 < Integer.MIN_VALUE) {
            throw new IllegalArgumentException("region extents overflow world coordinates");
        }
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

    public long volume() {
        return (long) sizeX * sizeY * sizeZ;
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX()
            && y >= minY && y <= maxY()
            && z >= minZ && z <= maxZ();
    }

    public String describe() {
        return "x=" + minX + ".." + maxX()
            + ", y=" + minY + ".." + maxY()
            + ", z=" + minZ + ".." + maxZ()
            + " (" + sizeX + "x" + sizeY + "x" + sizeZ + ")";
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
}
