---
title: "Command line"
order: 8
---

::: api

`cfo` calls the app from a shell: every endpoint is a command, named by its operationId (as the MCP server's tools are),
so a request can be scripted, its answer piped through `jq` or two runs compared with `diff`, and an assistant that
works through a shell can use it without MCP. It needs `sh` and `curl`, and Java 25 for the app it starts.

### Where it is {#cfo-install}

In the project, `src/main/dist/bin/cfo`. Built, `./mvnw package` makes `target/cfo-<version>-cfo.tar.gz`: unpack it
anywhere and put its `bin/` on your path.

### Commands {#cfo-commands}

- `cfo --list`: every command, its method, path and what it does.
- `cfo <command> -f <file>`: a request from a file (`-f -` reads it from the input), e.g.
  `cfo personal-tax -f request.json`.
- `cfo <command> --<name> <value>`: a query parameter, e.g. `cfo personal-tax-marginal-rates --year 2026 --age 67`.
- `cfo <command> <value>`: a path's part, in its order, e.g. `cfo plans-put alex.json -f plan.json`.
- `--pretty` indents the answer (through `jq` or Python, where one is installed).
- `cfo help`: this guide's sections; `cfo help <command>` the section on a command, `cfo help <area>/<section>` one by
  name, and `--year <yyyy>` its figures that year's.
- `cfo serve` runs the app in the foreground; `cfo stop` stops the one `cfo` started.

### What it answers {#cfo-answers}

The answer goes to the output as the app wrote it. A request with errors exits 1, its errors (each a field's path and
what's wrong with it) to the error output; anything else wrong (no app, a command that doesn't exist, an answer the app
couldn't give) exits 2 and says why.

### The app it calls {#cfo-app}

With `CFO_URL` set, `cfo` calls that app (`CFO_URL=http://localhost:8080` for the one already running). Without it, it
uses its own on `CFO_PORT` (8765 unless set), started in the background by the first command that finds none, from the
folder its `bin/` is in, whose `plans/` it reads; the first command waits a moment for it, and the ones after don't. It
stops itself after `CFO_IDLE` without a request (30 minutes unless set, as an ISO duration: `PT1H`), or with `cfo stop`.
Its log is in `~/.cache/cfo/`.

:::
