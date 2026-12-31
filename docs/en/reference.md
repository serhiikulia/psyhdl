# PsyHDL 1.1 quick reference

[Specification](specification.md) · [Tutorial](tutorial.md) · [Ukrainian](../uk/reference.md)

## File forms

```psy
import psy.emotions.Fear;
type Activation = real [0..1];

agent Person {
    input signal stimulus: Activation clamp;
    parameter sensitivity = 0.8;
    state fear: Activation clamp = 0;
    memory association: real [0..1] clamp = 0.1;
    continuous { d(fear)/dt = sensitivity * stimulus - fear; }
    stimulus -> fear weight sensitivity delay 100ms;
    when fear crosses above 0.7 { emit alarm after 200ms; }
    on alarm { association += 0.1; }
    decay association half_life 30s;
}

experiment Study for Person {
    seed 42;
    repeat 100;
    at 1s stimulus = 1;
    at 3s stimulus = 0;
    assert always { fear >= 0 && fear <= 1; }
    assert on alarm { eventually within 5s { fear < 0.2; } }
    assert probability { fear < 0.1; } >= 0.9;
    run 10s step 100ms;
}
```

## Declarations

| Form | Meaning |
|---|---|
| `input signal x;` | External signal, initialized to zero |
| `state x = 0;` | Dynamical state, requires one derivative or incoming link |
| `parameter x = 1;` | Constant for one run, optionally sampled with `normal(mean, sigma)` |
| `memory x = 0;` | Mutable stored value |
| `state x: real [0..1] clamp = 0;` | Inclusive bounds, clamp or default strict |
| `parameter tau: time = 500ms;` | Duration stored in seconds |
| `Child instance { p = 1; }` | Child instance with named parameter overrides |
| `machine mood { ... }` | Discrete state machine |

## Dynamics and events

`d(x)/dt = expression;` uses seconds. Expressions include numbers, paths, durations, unary minus, parentheses and `+ - * /`. Precedence is unary, multiplication, then addition.

`a -> b` adds a positive term and `a -| b` adds a negative term to state b’s derivative. Add `weight valueOrParameter` and `delay interval`. For event-to-input connections, use `event -> child.input [delay interval] [pulse interval];`. Event pulses default to one tick.

`when path crosses above value` and `below` detect strict crossings between adjacent samples. `after interval` is a one-shot timer from run start. Triggers emit immediately by default. `emit event after interval;` queues a later event. `choose { 40%: emit a; 60%: emit b; }` chooses once per firing.

Handlers use a shared pre-handler snapshot. State and memory increments are summed before range checks. Machine transitions select the first enabled edge in source order and commit together.

## Types, imports and experiments

`type Name = real [min..max];` declares a file-local alias. Use `clamp` to saturate or `strict` to fail. `time` values use ms, s, min, h, day, week or year. A week is 7 days and a year is fixed at 365 days. There is no full dimensional analysis.

Imports use `import package.Type;`. The `psy.` namespace is bundled. Local paths are relative to the entry file’s parent. Libraries contain imports, type aliases and one component.

An experiment has one optional `seed`, one optional positive `repeat`, input changes `at time path = value;`, assertions, then exactly one `run duration step duration;`. A final assertion block may follow run. Grid times must be exact multiples of the step.

## Assertions and tools

| Assertion | Meaning |
|---|---|
| `assert always { condition; }` | Check every sample |
| `assert eventually within 5s { condition; }` | Require a true sample within the inclusive window |
| `assert on event { eventually within 5s { condition; } }` | Open a window for every event firing |
| `assert probability { condition; } >= 0.95;` | Compare the final-sample fraction over repeats |

Conditions support comparisons, `&&`, `||`, `!`, parentheses and `fired(event)`. Exit codes for `test` are 0 pass, 1 fail, 2 input or runtime error, 3 inconclusive.

```sh
./psy --version
./psy check model.psy
./psy run model.psy > results.csv
./psy test model.psy
./psy view model.psy
./psy studio model.psy
./psy compile model.psy --target c
```

## Network rates

`spread offered -> support per 1week;` adds the weighted neighbor mean divided by 604800 to the derivative of support. The default period is one second. The period must be positive. See [the community examples](../uk/social.md).
