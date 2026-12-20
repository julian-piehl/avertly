---
name: build-feature
description: Builds an Avertly feature step by step from its agreed design page in docs/technical/planning/features/, then moves the design into the docs and deletes the page. Use only when the maintainer asks to build or implement a planned feature.
---

# Build a planned feature

1. **Read the feature page** and the pages it links, plus [principles.md](../../../docs/technical/principles.md) and [security.md](../../../docs/technical/security.md). If the page still has open questions, or the code has changed in a way the design did not expect, ask before starting.
2. **Build the steps in order.** For each step:
   1. **Spec first** if the API or a push message changes: `spec/openapi.yaml`, with an example in `spec/fixtures/examples.json`.
   2. **Code** on both sides as the step says; dev-only code goes in `android/app/src/dev`.
   3. **Tests** as [principles.md](../../../docs/technical/principles.md#tests) asks, through the public interface.
   4. **Docs in the same commit:** run the `docs-check` skill.
   5. **Checks:** the tests of the parts changed, then `pre-commit run --all-files` (after `git add -N .`).
   6. **Tick the step** on the feature page and commit it ([commits](../../../docs/technical/development/conventions.md#commits)).
3. **When the design turns out wrong** while building, stop and discuss it with the maintainer, then update the page before going on.
4. **On a device,** use the emulator (`-d emulator`); ask the maintainer to test on a real device.
5. **Finish:**
   1. Move what is still true from the feature page into the pages that describe Avertly: behavior and decisions with their "Why" into the technical pages, rejected options only where they explain a decision.
   2. Delete the feature page and its link in the [roadmap](../../../docs/technical/planning/README.md#planned-features).
   3. Run `dev/dev.py check`.
   4. Report what was built, what the maintainer should test on a real device, and the docs updated.
