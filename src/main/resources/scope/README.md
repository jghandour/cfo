# Structured Scope (`src/main/resources/scope/`)

Machine-assertable Scope exclusions, one JSON file per calculator primary operation slug (matching
`GuideSection.operations`) plus `planning.json` (docs/testing.md, Structural rules).

`ScopeRulesTest` validates every file in this directory, `CalculatorWiringRulesTest` and Reverse `CitationsTest` read
exclusions directly from it, and `app.guide` renders non-empty files as a `## Scope` section in Markdown (MCP and CLI)
and as a collapsible "What's not covered" block in HTML (web help page).

## Schema

```json
{
  "slug": "estate-probate",
  "entries": [
    {
      "id": "probate-encumbrance-other-than-mortgage",
      "status": "OUT_OF_SCOPE",
      "provisions": [{ "act": "ESTATE_ADMINISTRATION_TAX_ACT", "section": "1(1)" }],
      "formLines": [{ "form": "ON_EIR", "line": "Part B" }],
      "unwiredFields": [],
      "enforcement": "NO_FIELD",
      "validator": null,
      "roadmap": null,
      "behavior": "Only real-property encumbrances are deducted; chattel liens have no input field.",
      "reason": "Not encountered in Canadian household estate plans."
    }
  ]
}
```

- `slug`: matches the filename (`<slug>.json`) and a `GuideSection.operations` primary operationId (or `"planning"`).
- `entries`: list of structured exclusions.
  - `id`: stable kebab-case identifier, unique within the file.
  - `status`: `"OUT_OF_SCOPE"` or `"DEFERRED"`.
  - `provisions`: array of `{ "act": "<Act enum name>", "section": "<section>" }`.
  - `formLines`: array of `{ "form": "<Form enum name>", "line": "<line>" }`.
  - `unwiredFields`: array of `"<FullyQualifiedOrSimpleClassName>.<fieldName>"` for request DTO fields intentionally
    left unwired by callers.
  - `enforcement`: `"NO_FIELD"` or `"REFUSED_BY_VALIDATION"`.
  - `validator`: required when `enforcement` is `"REFUSED_BY_VALIDATION"` — fully qualified class name of the
    `ConstraintValidator` or calculator class enforcing the refusal.
  - `roadmap`: required when `status` is `"DEFERRED"` — heading or section name in `docs/roadmap.md`.
  - `behavior`: what the engine does when a request reaches or omits this rule.
  - `reason`: why it is out of scope or deferred.
