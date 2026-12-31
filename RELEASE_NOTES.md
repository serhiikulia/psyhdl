# PsyHDL 1.1.0-rc.3

RC3 introduces seeded social networks and long-term simulations. It includes the RC2 examples and adds seven social scenarios, a network demo and two civilian wartime scenarios.

- Define up to 256 agents with `population` and `network`. Follow their values in the time-linked Studio and HTML network view.
- Set a positive influence period with `spread offered -> support per 1week;`. Omitting the period keeps the original per-second rate.
- Use min, h, day, week and year alongside s and ms. Years are fixed at 365 days. CSV times remain in seconds.
- VS Code extension 1.1.0 highlights the new syntax.

Extract the ZIP or TAR and use JDK 25. Run `bin/psyhdl view examples/war_recovery.psy` or `bin/psyhdl studio examples/war.psy`. On Windows use `bin/psyhdl.bat`.

The two-year scenario explores habituation, cumulative burden, exhaustion, bereavement, displacement, mutual support and recovery. Its timeline and coefficients are illustrative. They do not predict a specific conflict or clinical outcome.

[Ukrainian guide](https://github.com/serhiikulia/psyhdl/blob/v1.1.0-rc.3/docs/uk/social.md) · [Changes since RC2](https://github.com/serhiikulia/psyhdl/compare/v1.1.0-rc.2...v1.1.0-rc.3)
