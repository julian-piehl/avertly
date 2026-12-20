---
name: plan-feature
description: Designs a new Avertly feature before any code is written, as a design page in docs/technical/planning/features/ that the maintainer agrees to. Use only when the maintainer asks to plan, design or think through a feature.
---

# Plan a feature

The result is a design page the maintainer agreed to. Write no code and do not change the spec while planning.

1. **Restate the goal** in one sentence: what problem it solves and for whom. Ask if it is unclear.
2. **Read first:**
   - [principles.md](../../../docs/technical/principles.md) and [security.md](../../../docs/technical/security.md), both binding;
   - the pages [docs/technical/README.md](../../../docs/technical/README.md) lists for every part the feature touches;
   - the [roadmap](../../../docs/technical/planning/README.md) and [ideas](../../../docs/technical/planning/ideas.md), which may already note something about it;
   - the code the feature will change.
3. **Look things up** for every API or rule the design relies on: current Home Assistant developer docs, Android docs, library docs. Check how Home Assistant's own integrations and the Companion app solve similar problems; prefer the official way.
4. **Ask the open questions before writing the page:** everything that is a decision (behavior, defaults, scope, security trade-offs, UI). Give a recommendation for each. Do not decide them alone.
5. **Write `docs/technical/planning/features/<feature>.md`** (with images: `<feature>/README.md`, the images beside it; a page of collected ideas for it may already be there) from the template in [planning/README.md](../../../docs/technical/planning/README.md#planned-features), in the [technical docs' style](../../../docs/technical/development/documentation.md#technical-docs). The design covers:
   - what the user sees: app, Home Assistant, automations, with UI texts following [the conventions](../../../docs/technical/development/conventions.md#ui-texts);
   - each part it changes: integration, app, protocol;
   - compatibility: the protocol only grows ([releases](../../../docs/technical/development/releases.md#compatible-in-both-directions));
   - security: which rules of security.md apply, and any new threat;
   - tests ([principles](../../../docs/technical/principles.md#tests)) and the docs pages that will change;
   - steps, each verifiable and one commit or batch.
6. **Link the page** under "Planned features" in the roadmap, and remove the feature from "Later" or the ideas if it was listed there.
7. **Show the page to the maintainer** and revise it until they agree. Open questions stay on the page until answered.
