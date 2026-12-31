# PsyHDL 1.1 language specification

[Українська](../uk/specification.md) · [EBNF](../PsyHDL.ebnf) · [Reference](reference.md) · [Tutorial](tutorial.md)

## Source and scope

A UTF-8 entry file contains imports, type definitions, one or more components and exactly one experiment, in that order. A library contains imports, types and a single component. Use the [EBNF](../PsyHDL.ebnf) for productions and precedence. Tokens are case-sensitive. Line comments start with `//`. Decimal literals have no exponent. Spaces can separate tokens but cannot split an identifier or a number.

The root is the component named by `experiment E for Root`, defaulting to the last local component. Imports are explicit and file-scoped. The prefix `psy.` selects the bundled library. Other qualified names resolve from the entry file’s parent directory. Replace dots by directory separators and append .psy. The final segment must match the component name. Reject import cycles, recursive instantiation, conflicting type imports and files outside the project. Imported files may import their own dependencies. Aliases created by `type` are local to their file.

Elaboration expands reachable instances depth first in declaration order. Each instance owns its variables, machines and events. Dot paths descend from the current instance. Experiment paths start at the root. Local names must be unique within their namespace. Reserve `event` for the event column prefix, `time_s` for time and `run_id` for repeated runs. Parameters may be overridden once per instance, by name. No implicit conversion is performed between a time initializer and a scalar initializer.

## Values and time

All numeric storage uses binary64. A real range [a..b] is inclusive, with a ≤ b. The default policy for a range is strict. Reject out-of-range values in strict mode and saturate them in clamp mode. Non-finite stored values are errors. A time parameter uses a nonnegative duration in ms, s, min, h, day, week or year. A week is 7 days and a year is fixed at 365 days. Arithmetic uses seconds and has no dimensional inference. Inputs initially hold zero unless driven. Parameters stay constant in a run. Each state needs one derivative equation or at least one incoming numeric link. At most one equation is allowed. Memory changes through handlers and optional exponential decay.

Time is a grid k·h, k = 0 through T/h inclusive. The step h is positive. T, input changes, timers, deadlines, link delays and pulse widths must be exact multiples of h, representable as nonnegative signed 32-bit tick counts. Schedule at most one change per undriven input per tick. Half-lives are positive and need not be grid-aligned.

## Tick semantics

Each repeat starts with fresh initial values, independent machine clocks, empty queues and zero signal history. The following order is observable.

1. Apply scheduled inputs, read delayed samples and deliver event pulses. Propagate direct child input bindings in dependency order, applying bounds at each input. A zero-delay binding cycle is invalid.
2. Each machine selects the first enabled outgoing transition in source order from the shared snapshot, including at tick zero. Commit all decisions together and propagate bindings again. A self-transition resets its entry time. At most one transition per machine occurs per tick.
3. Deliver due events and evaluate triggers. Above means previous ≤ threshold and current > threshold. Below reverses the inequalities. The previous value is the preceding post-handler sample, or initialized storage on tick zero. A timer fires once. Select one choice branch when its trigger fires. Merge simultaneous occurrences of the same qualified event.
4. Schedule outgoing pulses and deferred events. Evaluate every enabled handler’s increments against a shared pre-handler snapshot. Add them to their destinations and apply bounds after summation. Reject negative dynamic weights. Propagate bindings again. Do not reevaluate transitions or triggers in this tick.
5. Observe the post-handler sample for CSV and assertions. End after observing tick T/h. Otherwise retain the sample for delayed links.
6. Compute all derivatives from that same snapshot. The derivative of state i is its explicit formula (zero if omitted) plus Σ sign·weight(k)·source(k−lag) for incoming links. The signs of -> and -| are +1 and −1. Advance by explicit Euler, x(k+1) = x(k) + h·dx/dt. Multiply decaying memory by 2^(−h/half_life). Enforce bounds and swap buffers.

A signal delay uses the source’s post-handler value, zero before time zero. The weight is read on arrival. A child input accepts either one numeric driver or event pulses. Event pulses are 1 on [arrival, arrival+width) and 0 otherwise. Overlapping pulses combine by logical OR. Default delay and width for event links are one tick each and must be positive. Explicit pulse selects an event if the source name is also numeric. Events scheduled beyond the final tick are discarded.

## Observation and reproducibility

The default seed is 0 and the default repeat count is 1. The simulator uses SplitMix64 to seed each run and Marsaglia polar sampling for normal parameters, once per instance per run. Choice percentages must sum to exactly 100 in decimal. For reproducibility record the implementation, model files, seed, step and compiler flags. Java and C may round differently near thresholds.

CSV begins with run_id for multiple repeats, then time_s, numeric slots, machine flags and event columns. Run IDs start at 1. Assertions sample the same rows, including both ends of temporal windows. See [the reference](reference.md) for verdicts. A successful test establishes a property of the simulated trace under its chosen inputs and resolution. It does not validate a psychological theory.
