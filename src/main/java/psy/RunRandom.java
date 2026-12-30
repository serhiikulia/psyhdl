package psy;

// SplitMix64 and Marsaglia polar sampling. Keep in sync with random.c.
final class RunRandom {
    private long state;

    RunRandom(long seed) { state = seed; }

    long nextLong() {
        long z = (state += 0x9e3779b97f4a7c15L);
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    double unit() { return (nextLong() >>> 11) * 0x1.0p-53; }

    double nextGaussian() {
        while (true) {
            double x = 2 * unit() - 1;
            double y = 2 * unit() - 1;
            double r = x*x + y*y;
            if (r > 0 && r < 1) return x * Math.sqrt(-2 * Math.log(r) / r);
        }
    }
}
