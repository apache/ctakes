# Assertion attribute conventions — pilot batch 01

This document defines the decision rules behind
`assertion-attributes-gold-pilot.json` (24 synthetic samples, two boundary
families only). It is a pilot: it does **not** redefine the attribute
model, and it does not change any annotator. Values below are the
`CONST` constants from
`ctakes-type-system/src/main/java/org/apache/ctakes/typesystem/type/constants/CONST.java`
on `main` (7.0.0-SNAPSHOT). This pilot is additive test data and a
conventions document; no production code, descriptor, or metric value
changes, so existing behaviour is preserved by construction.

## Attribute value domains

| Attribute | Domain (CONST) | Encoding in the gold set |
|---|---|---|
| negated | `NE_POLARITY_NEGATION_ABSENT = 1` / `NE_POLARITY_NEGATION_PRESENT = -1` | integer `1` / `-1` |
| uncertain | `NE_UNCERTAINTY_PRESENT = 1` / `NE_UNCERTAINTY_ABSENT = 0` | integer `1` / `0` |
| history | `NE_HISTORY_OF_PRESENT = 1` / `NE_HISTORY_OF_ABSENT = 0` (string forms `historyOf_present` / `historyOf_absent`) | integer `1` / `0` |
| generic | `NE_GENERIC_TRUE = true` / `NE_GENERIC_FALSE = false` | JSON boolean |
| subject | `patient`, `family_member`, `donor_family_member`, `donor_other`, `other` | string |

## Boundary A — negation / uncertainty priority

The two attributes are recorded independently, but the pilot fixes one
precedence so that a hedged mention is never scored as a plain negation:

- **A1 — Explicit negation wins.** A denial, "no", "denies", "ruled out",
  "free of", "without" applied to the entity sets `negated = -1` and
  `uncertain = 0`, even if the sentence also mentions history
  (e.g. "denies any history of diabetes" → `negated=-1, uncertain=0`).
  History is recorded separately by rule B5-style history cues.
- **A2 — Hedging is uncertainty, not negation.** "cannot rule out",
  "possible", "may have", "suspected", "to be investigated",
  "pending confirmation" set `uncertain = 1` and `negated = 1`
  (negation absent). A hedged mention is still an asserted finding
  candidate — the system is unsure, not denying. This is the rule that
  "cannot rule out pneumonia" tests: `negated=1, uncertain=1`.
- **A3 — Plain assertion.** A direct statement with no negation or
  hedging cue sets `negated = 1, uncertain = 0`.

## Boundary B — subject displacement (family history)

Subject is decided by who the predicate is about, never by whether the
sentence is in a "family history" section:

- **B1 — Explicit family member.** father / mother / brother / sister /
  grandmother / grandfather / "the patient's <relative>" as the subject
  of the predicate → `subject = family_member`. "Mother has
  hypertension." and "The patient's father has a history of diabetes."
  both land here.
- **B2 — Family member + polarity.** Negation and uncertainty still
  apply to the family member's mention: "Father denies diabetes." →
  `negated=-1, subject=family_member`. Polarity never moves the subject
  back to the patient.
- **B3 — Patient default.** No family cue and the predicate is about the
  patient (or the patient is the grammatical subject) → `subject =
  patient`. This is a default, not an inference from section headers.
- **B4 — Generic family phrasing.** "Diabetes runs in the family." /
  "family history includes colon cancer" → `subject = family_member`
  (the family as a group, not the patient).
- **B5 — History is independent of subject.** A past-tense diagnosis
  ("diagnosed with diabetes in 2019", "had a myocardial infarction at
  age 55") sets `history = 1` for whoever the subject is. History and
  subject are orthogonal; a patient with old history is still
  `subject = patient`.

## What this pilot deliberately does not decide

- **Generic statements** ("diabetic patients often develop
  nephropathy") — the `generic` field is set to `false` throughout this
  pilot because no sample is a generic statement; the generic boundary
  needs its own batch.
- **History-vs-current splitting** for the patient ("diagnosed 3 years
  ago, currently controlled") — B5 only fixes `history=1` for past
  diagnoses; the current-status split is deferred.
- **Donor subjects** (`donor_family_member`, `donor_other`) — no sample
  covers transplantation contexts.
- **Mixed-context sentences** with several entities — deferred.

## Annotation workflow for this batch

1. Samples were authored as synthetic sentences, not transcribed from
   real notes. No PHI, no real patient text.
2. Each sample's five gold values were derived from the rules above,
   and every sample cites the rule it exercises via `rule_ref`.
3. The companion JUnit test
   (`AssertionAttributesGoldSetTest`) checks that spans match the
   text, values stay in the `CONST` domains, and each rule's invariants
   hold (A2 samples are never negated, B1/B2/B4 samples are never
   `patient`, …). Run it with:

   ```sh
   mvn -pl ctakes-regression-test -am test \
       -Dtest=AssertionAttributesGoldSetTest
   ```

   No UMLS credentials, models, or dictionaries are needed — the test
   reads only the JSON fixture.

## Follow-up (not in this PR)

- Batch 02: generic-statement and history-vs-current boundaries.
- A scorer that runs an assertion pipeline over the gold set and
  reports per-attribute precision/recall/F1 plus per-boundary
  breakdowns, wired into the existing `ctakes-regression-test` flow.
  That wiring needs a maintainer who owns the assertion pipeline;
  this PR stops at the gold set, the conventions, and the fixture
  validation test.
