# Your first experiment

[Українська](../uk/tutorial.md) · [Reference](reference.md) · [Specification](specification.md)

## Install

Extract PsyHDL 1.0 and install JDK 25. From the project directory run:

```sh
./bin/psyhdl --version
```

On Windows use `bin/psyhdl.bat`. The archive includes the CLI, ANTLR runtime, examples, documentation and standard library sources. Building from source requires JDK 25, the Gradle Wrapper, and a C23 compiler to run the full native backend tests.

## Run a model

```sh
./bin/psyhdl check examples/fear.psy
./bin/psyhdl run examples/fear.psy > fear.csv
./bin/psyhdl view examples/fear.psy
```

The model defines a threat input, fear state, sensitivity and decay. The input is zero until 1 s, one until 5 s, then returns to zero.

```psy
module Fear {
    input signal threat;
    state fear = 0;
    parameter sensitivity = 0.8;
    parameter decay = 0.4;

    continuous {
        d(fear)/dt =
            sensitivity * threat * (1 - fear)
            - decay * fear;
    }
}

experiment Pulse {
    at 1s threat = 1;
    at 5s threat = 0;
    run 15s step 100ms;
}
```

Inspect the CSV rows at 5 and 15 seconds. Halve decay, rerun and compare recovery. Reduce the step to 50 ms and inspect the numerical approximation.

## Add a hypothesis

Open the model in Studio:

```sh
./bin/psyhdl studio examples/fear.psy
```

Add a threshold and assertion:

```psy
when fear crosses above 0.7 {
    emit alarm;
}

experiment Pulse {
    at 1s threat = 1;
    at 5s threat = 0;
    assert always { fear >= 0 && fear <= 1; }
    assert eventually within 3s { fired(alarm); }
    run 15s step 100ms;
}
```

Click “Перевірки” in Studio or run the CLI `test` command. If a larger step moves the threshold crossing past the deadline, the assertion fails.

## Explore examples

- `examples/conditioning.psy` demonstrates memory and learning.
- `examples/relationship.psy` models interacting agents.
- `examples/emotional_state.psy` combines continuous values with a finite state machine.
- `examples/hypotheses.psy` runs 1000 repeats and checks an empirical fraction.
- `examples/project/main.psy` uses a local multi-file library.

All example coefficients are hypothetical. Assertions establish properties of a simulation under its equations and inputs. Claims about people require observations and independent evaluation.
