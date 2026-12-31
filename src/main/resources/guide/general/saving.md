---
title: "Saving your plan"
order: 4
operations:
  - plans-list
  - plans-get
  - plans-put
  - plans-delete
---

::: page

The plan switcher in the header (showing the current plan's name) opens the plan menu. *Rename plan* changes the plan's
title so you can tell plans apart; the projection does not use it. Saved plans are stored as local JSON files through
the plans API (`plans/`):

- **Saved plans**: pick any saved plan file to open it, or click the delete icon beside a file to remove it.
- **Save plan**: writes the current plan back to its open file, or prompts for a `.json` filename when saving a new
  plan.
- **Open example plan**: loads the bundled example plan.
- **New blank plan**: starts an empty plan with today's start date.
- **Duplicate current plan**: creates an unsaved copy of the open plan.
- **Import JSON…** and **Export JSON**: load a local `.json` plan file from your computer in the browser, or download
  the open plan as a `.json` file.

When the app starts, it loads `local-plan.json` if present on the server, otherwise the bundled example plan.

:::
