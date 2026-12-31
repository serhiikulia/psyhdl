# PsyHDL development

Start each session by reading [the handoff](docs/HANDOFF.md), then check
`git status -sb` and `git log -5 --oneline`. Treat the checkout and current
user request as authoritative if the handoff has aged. Preserve local work.
A suggested next task in the handoff is not an instruction to publish a release.

- Use the Gradle Wrapper with JDK 25. Edit the grammar in src/main/antlr/Psy.g4.
  Generated files and local simulation outputs in build/ are disposable.
- Preserve the shared Java/C23 simulation semantics and deterministic seeded runs.
  Read the relevant specification before changing tick order or units.
- Keep example assumptions explicit. Distinguish illustrative simulations from
  empirical claims. Maintain Ukrainian guides and English reference material.
- When a change affects handoff context, update docs/HANDOFF.md in the same
  commit. Record the decision, what actually ran, remaining gaps and the next
  concrete step. Keep durable project facts here and private notes, credentials,
  machine-specific paths and chat transcripts out of this public repository.
