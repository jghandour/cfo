# Reverse Citations Manifests

Structured manifests for outside-in form-line coverage (`forms/<form>.json`) and statute-subsection coverage
(`statutes/<act-slug>.json`), enforced by `CitationsTest` (`docs/testing.md`, Structural rules).

Every entry listed in a manifest must be accounted for in one of two places (the `pending` array must stay empty;
`CitationsTest` fails on any non-empty `pending` entry):

1. Annotated in main code (`@FormLine` or `@Statute`, already verified against `citations.json` and the stored source
   text), or
2. Listed in `src/main/resources/scope/<area>.json` (`formLines` or `provisions`).

## Form-line manifest (`forms/<form>.json`)

```json
{
  "form": "RC243",
  "area": "tfsa",
  "lines": [
    "Line 1",
    "Line 2"
  ],
  "pending": []
}
```

## Statute-subsection manifest (`statutes/<act-slug>.json`)

```json
{
  "act": "INCOME_TAX_ACT",
  "area": "tfsa",
  "provisions": [
    "146.2(1)",
    "207.02"
  ],
  "pending": []
}
```
