---
name: release-notes
description: Rewrites the changelog section that dev/release.py generated into Avertly's release notes, in the maintainer's own informal, direct voice, on the release branch. Use only when the maintainer asks for release notes or to reword a version's changelog section in a release pull request.
---

# Write the release notes

The release page shows the version's section of `CHANGELOG.md` as it is when the release pull request is merged ([releases](../../../docs/technical/development/releases.md#releases)), so the notes are written there, on the release branch, in a normal commit. Users read them to decide whether to update and to see what's new, and they should like the person who wrote them.

## Voice

The maintainer writes, in the first person, to the people using Avertly: informal, direct and warm, the way you'd tell a friend what you built this week.

- **A person, not a product:** "I", "you", contractions. Say why something was built when there is a reason ("I kept missing the water alarm in the basement, so…").
- **Honest about mistakes:** a fix for something that annoyed people says so plainly and may apologize or joke about it ("Sorry about that one").
- **Thanks by name:** whoever reported a bug or contributed gets thanked in the entry, with their GitHub handle and the issue or pull request.
- **What users notice:** describe what they see, hear or can now do, never class names, commits or internals.

Not AI-sounding, since that loses the person behind it (Wikipedia's "Signs of AI writing" lists these):

- No em or en dashes, no semicolons, straight quotes only.
- No words like "seamless", "crucial", "delve", "leverage", "enhance", "robust", "showcase", "streamline", "elevate".
- No "not just X, but Y", no "it's not X, it's Y", no groups of three for rhythm, no closing summary or "Let me know if…" offers.
- Sentences of different lengths; some short, some long.
- Emoji only where the changelog format puts them: the area and type headings and ✨ on Highlights; none in the text.

## Steps

1. **Read:**
   - the generated section at the top of `CHANGELOG.md`;
   - the commits since the last final version (`git log v<last>..HEAD`), for what each entry really changed and who reported it (linked issues);
   - the earlier sections, 1.0.0 among them, for the style.
2. **Keep the format** from [Changelog](../../../docs/technical/development/releases.md#changelog): breaking changes first in the warning box, then per area (📱 App, 🏠 Integration, 🔌 Protocol, 📦 Other) the types (✨ New, 🔧 Changed, ⏳ Deprecated, 🗑️ Removed, 🐛 Fixed, 🔒 Security), empty headings left out.
3. **Add on top for a release with something new to tell** (a minor or major version, not a patch):
   - a short personal intro, two to four sentences: what this release is about and why;
   - `### ✨ Highlights` with the two to five changes people will care about most, each a bold name and one or two sentences;
   - screenshots from `docs/user/screenshots/` where a change is visible, as absolute links to the version's tag (`https://raw.githubusercontent.com/julian-piehl/avertly/v<version>/docs/user/screenshots/…`), since release pages don't resolve repository paths.
4. **Rewrite the entries** for users: one line each, what changed for them. Merge entries about the same thing, drop what users never notice. Check every UI name against the app's `strings.xml` and the integration's translations.
5. **A patch release** stays a plain list without intro or highlights, but in the same voice.
6. **Show the result to the maintainer** and revise until they agree. Then commit on the release branch (`docs: release notes for <version>`) and push; a commit with nothing else is enough.
