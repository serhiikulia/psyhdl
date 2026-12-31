# PsyHDL 1.1.0-rc.3

**PsyHDL** — предметно-орієнтована мова для створення й симуляції моделей психічних процесів.

- [English documentation](docs/en/specification.md)
- [Українська специфікація](docs/uk/specification.md)
- [Quick reference](docs/en/reference.md) · [Короткий довідник](docs/uk/reference.md)
- [English tutorial](docs/en/tutorial.md) · [Перший експеримент](docs/uk/tutorial.md)
- [Формальна граматика EBNF](docs/PsyHDL.ebnf)
- [Releases and downloads](https://github.com/serhiikulia/psyhdl/releases)

## Цільова аудиторія · Who is PsyHDL for?

| Кому стане в пригоді · Audience | З чого почати · Starting point |
|---|---|
| Дослідникам психології та когнітивних наук · Psychology and cognitive science researchers | [Зміна переконань](examples/beliefs.psy) · Explore how feedback changes expectations. |
| Студентам і викладачам · Students and educators | [Перший експеримент](docs/uk/tutorial.md) · Change one parameter and compare the resulting curves. |
| Дослідникам соціальних систем · Computational social scientists | [Соціальні мережі](examples/social/network.psy) · Explore how a signal spreads between agents. |
| Розробникам мов і симуляторів · Language and simulation developers | [Граматика ANTLR](src/main/antlr/Psy.g4) · Trace how a model becomes [standalone C23](src/main/java/psy/CGenerator.java). |

Приклади ілюструють гіпотези й не призначені для психологічної діагностики. The examples illustrate modeling hypotheses and are not validated for clinical assessment.

## Continue development

[Перенесення на інший ПК та контекст розробки](docs/HANDOFF.md) · [Codex instructions](AGENTS.md)

## Requirements

User distribution requires JDK 25. Source builds use the checked Gradle Wrapper. Native C23 tests also need a C23 compiler such as GCC or Clang.

## Get started from source

```sh
./psy --version
./psy check examples/fear.psy
./psy run examples/fear.psy > fear.csv
./psy test examples/hypotheses.psy
./psy view examples/conditioning.psy
./psy studio examples/relationship.psy
```

On Windows, use `gradlew.bat installDist` and `build/install/psyhdl/bin/psyhdl.bat`. Release archives include runnable scripts, the PsyHDL jar and ANTLR runtime. Extract an archive and run `bin/psyhdl --version`. Source distribution also includes examples, documentation and standard-library sources.

Generate standalone C23:

```sh
./psy compile examples/emotional_state.psy --target c
gcc -std=c23 -O2 -ffp-contract=off build/c/emotional_state.c -lm -o build/c/emotional_state
./build/c/emotional_state
```

## Long-term recovery

Run `./psy view examples/war_recovery.psy` for a two-year civilian recovery scenario. Use `min`, `h`, `day`, `week` and `year` in durations. One year is 365 days. CSV timestamps and rates remain in seconds and per second respectively.

## Population networks

Run `./psy studio examples/war.psy` for a civilian community during wartime or `./psy view examples/social/network.psy` for a minimal example. In the simulation results, select a signal and press Play to follow its values across the network. [Мережі й цивільна взаємодопомога](docs/uk/social.md#мережі).

## Social simulation

[Сім соціальних сценаріїв](docs/uk/social.md) in `examples/social/` cover family feedback, emotional contagion, conflicting information, reputation, informal leadership, group formation and isolation. Run `./psy view examples/social/family.psy` from source.

## PsyHDL Scenarios

[Український путівник для 10 сценаріїв](docs/uk/scenarios.md) · [Personality and relationships](docs/uk/personality.md)

Run `./psy view examples/jealousy.psy` from source. Compare the same timeline under two parameter settings.

| Topic | Files in examples/ |
|---|---|
| Relationships | jealousy.psy, idealization.psy, dependency.psy, breakup.psy, trust_repair.psy |
| Motivation and workload | burnout.psy, procrastination.psy, helplessness.psy |
| Beliefs and social pressure | dissonance.psy, conformity.psy |

## Explore the language

| Example | Demonstrates |
|---|---|
| [`examples/conflict.psy`](examples/conflict.psy) | Reciprocal criticism with and without a break |
| [`examples/affect.psy`](examples/affect.psy) | Arousal, regulation and recovery under different loads |
| [`examples/friendzone.psy`](examples/friendzone.psy) | Unrequited interest and timing of clarification |
| [`examples/attachment.psy`](examples/attachment.psy) | Attachment and reciprocal feedback · [Прив’язаність](docs/uk/personality.md#привязаність) |
| [`examples/defenses.psy`](examples/defenses.psy) | Five hypothetical defenses, tension and trust · [Захисні механізми](docs/uk/personality.md#захисні-механізми) |
| [`examples/beliefs.psy`](examples/beliefs.psy) | Interpretation, evidence and emotional learning · [Переконання](docs/uk/personality.md#переконання) |
| [`examples/motivation.psy`](examples/motivation.psy) | Five competing needs and autonomous decisions · [Мотивація](docs/uk/personality.md#мотивація) |
| [`examples/motivated_dialogue.psy`](examples/motivated_dialogue.psy) | Stress, voluntary contact and trust between agents |
| [`examples/personality_conflict.psy`](examples/personality_conflict.psy) | Repeated conflict, memory, trust and reciprocal decisions |
| [`examples/personality.psy`](examples/personality.psy) | MBTI and DISC response hypotheses · [Налаштування профілів](docs/uk/personality.md) |
| `examples/fear.psy` | Continuous state, input changes and Euler integration |
| `examples/conditioning.psy` | Memory, learning and decay |
| `examples/relationship.psy` | Agents, event pulses and delayed interaction |
| `examples/emotional_state.psy` | Finite state machines, temporal assertions |
| `examples/hypotheses.psy` | Monte Carlo runs and probability assertion |
| `examples/project/main.psy` | Local multi-file imports and parameter overrides |

All coefficient values in bundled psychological examples are illustrative and unvalidated. A passing assertion describes the simulated trace under its equations, input and time step.

## Development

Run the full suite with `CC=gcc ./gradlew clean test` or `CC=clang ./gradlew clean test`. Native parity tests compile selected examples, then compare its Java and C traces. GitHub Actions runs both GCC 14 and Clang 18 on Linux.

The extension in `editors/vscode` provides .psy syntax highlighting, bracket pairing and snippets. Install the packaged VSIX from the release or run `code --install-extension psyhdl-1.1.0.vsix`. It does not run models.

## Release packaging

After any clean build, run `npx @vscode/vsce package --out ../../build/psyhdl-1.1.0.vsix` from `editors/vscode` with the root build directory present. Run `./gradlew stageRelease` from the repository root with JDK 25. The archives, independently versioned extension and SHA256SUMS appear in `build/release`.

## License

PsyHDL code and documentation are licensed under [Apache-2.0](LICENSE). ANTLR is distributed under its own license, included at [docs/ANTLR-LICENSE.txt](docs/ANTLR-LICENSE.txt). The ANTLR license is separate from the PsyHDL license.
