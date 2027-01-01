# Information density and redundancy

> Page-level rules that complement the blocks in [patterns.md](./patterns.md) and the anti-patterns
> in [visual.md §6](./visual.md#6-anti-patterns). Run this checklist after writing a screen; it
> coexists with the copy rules in [feedback.md §6](./feedback.md#6-copy-rules).

## 1. The test

A screen answers one question. Before writing it, state in one sentence who opens it, what they
want to know, and what they do next. Data that does not serve that sentence stays on a secondary
page, in the details sheet, or in the service layer.

Three checkable constraints:

1. **One fact appears once.** The same number, name or state is not repeated in a title, a body line
   and a pill.
2. **One block, one focus.** One main value or headline per block, at most one action.
3. **No definitions on screen.** Definitions belong to docs or the protocol notes; the UI shows the
   result.

Data can be dense; explanations must be few.

## 2. Four redundancy signals

| Signal | Looks like | Fix |
| --- | --- | --- |
| Same fact said twice | Serial in the hero and again in a tile; status word in the pill and again in the detail line | Keep the highest level, delete the rest |
| Definitions / footnotes | A subtitle that explains what a toggle does; a line explaining units or cadence | The title should say it; otherwise put it in docs, or one body line only when the title cannot say it |
| Self-evident entry points | "View details →", "Manage in Settings →" where the button text already names the action | One action per block, verb-led text |
| A block that exists because a field exists | A tile per field of the data model | Ask what the block answers; merge or delete |

A quick rule: **a number that needs a footnote to be understood is removed from this screen first.**

## 3. Delete list after generation

AI-generated screens tend to put every field on screen, add a line of explanation to each, and
finish with a few entry points. Each component looks reasonable; together the page has no focus. Go
through this list before delivering:

- [ ] Every number appears once.
- [ ] Every name appears once; a badge already carrying identity is not repeated as a pill.
- [ ] No definition subtitle under a row whose title is already clear.
- [ ] No "details →" or "open X →" entry points that repeat an existing action.
- [ ] No new block answering the same question as an existing one.
- [ ] After removing every subtitle, the screen still answers its question.
- [ ] Block weights differ: there is one primary visual (hero on Home, cameras card on Settings).
- [ ] Each new block can name what it replaces, not only what it adds.

## 4. Acceptance pass

- **Three-second test**: can you say what this screen is for within three seconds?
- **Squint test**: blur the screenshot 5–10 px; is there one dominant block?
- **Delete test**: remove subtitles one by one; does the screen still answer its question?
- **Net line count**: a change that only adds needs a reason why all of it must be present at once.

The first two run during the same walk as the screenshot review in [research.md §5](./research.md#5-review-method).

## 5. When density is right

Density is right when **values** are dense and **explanations** are sparse.

| Good density | Bad density |
| --- | --- |
| Home info tiles: four values in two rows | Four tiles plus a caption under each |
| Camera details: 10 `DetailRow`s in three groups | The same rows on Home under a "Details" header |
| Settings: one switch per line, no subtitle | Each switch with a two-line explanation |
| Activity list: one line of text + time | A section subtitle explaining what activity is |

When the data really is a reference table (Camera details), go dense: 44dp rows, monospace for
identifiers, compact labels. When the screen is a decision (Home, Pair), stay sparse and give the
decision one hero.

## 6. Engineering views

Values that are only meaningful during development (controller ID, event log, fixed device ID) go
into the Settings → Advanced subpage (with the event log collapsed until opened), never on Home or
in Camera details' main groups.
Pairing identifiers (controller ID, Bluetooth address) appear only in Camera details.

## 7. Relation to other docs

- Writing rules for UI copy: [feedback.md §6](./feedback.md#6-copy-rules).
- Where blocks belong on each screen: [patterns.md](./patterns.md).
- The reasoning behind the rules: [research.md §3.5](./research.md#35-information-density).
