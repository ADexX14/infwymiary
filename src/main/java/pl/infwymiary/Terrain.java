package pl.infwymiary;

/** Czysta matematyka terenu (bez klas Minecrafta). Ten sam seed daje zawsze ten sam świat. */
public final class Terrain {
    public static final int AIR = 0, MAIN = 1, TOP = 2, ACCENT = 3, FLUID = 4;
    public static final int HILLS = 0, ISLANDS = 1, CAVES = 2, SHAPES = 3, CHECKER = 4, PILLARS = 5, LAYERS = 6,
            LIBRARY = 7, ISOLATION = 8, FLAT = 9;
    public static final int RANDOM_MODES = 7;
    public static final int MAX_Y = 200;

    private final long seed;
    private final int mode, base, amp, sea;
    private final double scale;

    public Terrain(long seed, int forcedMode) {
        this.seed = seed;
        this.mode = forcedMode >= 0 ? forcedMode : (int) Math.floorMod(mix(seed), (long) RANDOM_MODES);
        this.base = 48 + (int) (rand(1, 0, 0) * 48);
        this.amp = 8 + (int) (rand(2, 0, 0) * 56);
        this.scale = 24 + rand(3, 0, 0) * 120;
        this.sea = rand(4, 0, 0) < 0.45 ? base - 6 : 0;
    }

    public int seaLevel() { return sea; }

    public int material(int x, int y, int z) {
        if (y < 1 || y > MAX_Y) return AIR;
        switch (mode) {
            case HILLS: {
                int h = surface(x, z);
                if (y > h) return y <= sea ? FLUID : AIR;
                if (y == h) return TOP;
                return noise(x / 12.0, y / 12.0, z / 12.0) > 0.72 ? ACCENT : MAIN;
            }
            case ISLANDS: {
                if (!island(x, y, z)) return AIR;
                return island(x, y + 1, z) ? MAIN : TOP;
            }
            case CAVES: {
                if (y > base + 64) return AIR;
                if (noise(x / 24.0, y / 16.0, z / 24.0) > 0.58) return y < 12 ? FLUID : AIR;
                return noise(x / 9.0, y / 9.0, z / 9.0) > 0.75 ? ACCENT : MAIN;
            }
            case SHAPES: {
                if (y <= 4) return MAIN;
                int size = 24;
                int cx = Math.floorDiv(x, size), cy = Math.floorDiv(y, size), cz = Math.floorDiv(z, size);
                if (cy > 5 || rand(cx, cy, cz) > 0.3) return AIR;
                int dx = Math.floorMod(x, size) - 12, dy = Math.floorMod(y, size) - 12, dz = Math.floorMod(z, size) - 12;
                int r = 4 + (int) (rand(cx + 7, cy, cz) * 7);
                double kind = rand(cx, cy + 9, cz);
                boolean in = kind < 0.4 ? dx * dx + dy * dy + dz * dz <= r * r
                        : kind < 0.7 ? Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) <= r - 1
                        : Math.abs(dx) + Math.abs(dy) + Math.abs(dz) <= r + 2;
                if (!in) return AIR;
                return rand(cx, cy, cz + 5) < 0.5 ? TOP : ACCENT;
            }
            case CHECKER: {
                int size = 4 + (int) (Math.floorMod(seed, 13L));
                boolean odd = ((Math.floorDiv(x, size) + Math.floorDiv(z, size)) & 1) == 0;
                if (y > base) return AIR;
                return odd ? TOP : ACCENT;
            }
            case PILLARS: {
                if (y <= 8) return TOP;
                int size = 10;
                int cx = Math.floorDiv(x, size), cz = Math.floorDiv(z, size);
                int dx = Math.floorMod(x, size) - 5, dz = Math.floorMod(z, size) - 5;
                int h = 20 + (int) (rand(cx, 0, cz) * 110);
                if (dx * dx + dz * dz > 8 || y > h) return AIR;
                return y == h ? ACCENT : MAIN;
            }
            case LAYERS: {
                int gap = 16 + (int) Math.floorMod(seed, 17L);
                if (y > 160 || y % gap > 2) return AIR;
                if (noise(x / 20.0, y, z / 20.0) > 0.62) return AIR;
                return y % gap == 2 ? TOP : MAIN;
            }
            case LIBRARY: {
                if (y > 96) return AIR;
                if (y % 6 == 0) return TOP;
                boolean wall = Math.floorMod(x, 8) == 0 || Math.floorMod(z, 8) == 0;
                boolean door = Math.floorMod(x, 8) == 4 || Math.floorMod(z, 8) == 4;
                return wall && !(door && y % 6 <= 3) ? MAIN : AIR;
            }
            case ISOLATION: {
                if (y < 60 || y > 64 || x * x + z * z > 100) return AIR;
                return y == 64 ? TOP : MAIN;
            }
            default:
                return y > 4 ? AIR : y == 4 ? TOP : MAIN;
        }
    }

    private int surface(int x, int z) {
        double n = noise(x / scale, 0, z / scale) * 0.75 + noise(x / (scale / 4), 5, z / (scale / 4)) * 0.25;
        return Math.max(1, base + (int) ((n - 0.5) * 2 * amp));
    }

    private boolean island(int x, int y, int z) {
        double fade = 1.0 - Math.abs(y - 96) / 56.0;
        return fade > 0 && noise(x / 36.0, y / 20.0, z / 36.0) * fade > 0.52;
    }

    private static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return v ^ (v >>> 31);
    }

    public double rand(int x, int y, int z) {
        long h = mix(seed + x * 341873128712L);
        h = mix(h + y * 132897987541L);
        h = mix(h + z * 42317861L);
        return (h >>> 11) * 0x1.0p-53;
    }

    private double noise(double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = smooth(x - ix), fy = smooth(y - iy), fz = smooth(z - iz);
        double a = lerp(fx, rand(ix, iy, iz), rand(ix + 1, iy, iz));
        double b = lerp(fx, rand(ix, iy + 1, iz), rand(ix + 1, iy + 1, iz));
        double c = lerp(fx, rand(ix, iy, iz + 1), rand(ix + 1, iy, iz + 1));
        double d = lerp(fx, rand(ix, iy + 1, iz + 1), rand(ix + 1, iy + 1, iz + 1));
        return lerp(fz, lerp(fy, a, b), lerp(fy, c, d));
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    private static double lerp(double t, double a, double b) { return a + t * (b - a); }
}
