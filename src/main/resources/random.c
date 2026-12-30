static uint64_t next_word(uint64_t *state) {
    uint64_t z = (*state += UINT64_C(0x9e3779b97f4a7c15));
    z = (z ^ (z >> 30)) * UINT64_C(0xbf58476d1ce4e5b9);
    z = (z ^ (z >> 27)) * UINT64_C(0x94d049bb133111eb);
    return z ^ (z >> 31);
}

static double unit(uint64_t *state) {
    return (next_word(state) >> 11) * 0x1.0p-53;
}

[[maybe_unused]] static double gaussian(uint64_t *state) {
    for (;;) {
        double x = 2 * unit(state) - 1;
        double y = 2 * unit(state) - 1;
        double r = x*x + y*y;
        if (r > 0 && r < 1) return x * sqrt(-2 * log(r) / r);
    }
}
