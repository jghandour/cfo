# SpannerCG (local Spanner Omni)

Optional local setup for [SpannerCG](https://github.com/cloudspannerecosystem/spannercg) (Spanner Code Graph), an MCP
server that indexes the repository into a code graph so AI coding agents can query symbols, calls, and references
instead of repeatedly grepping files. The CFO application itself is stateless and does not use Spanner.

## Prerequisites

- Docker Desktop (on macOS/Windows v4.34+, enable **Settings → Resources → Network → Enable host networking**, because
  Spanner Omni binds `127.0.0.1:15000–15025` and console `15026`).
- Enough RAM for both Docker and Maven tests: Spanner Omni recommends ~4 GB RAM per vCPU (16 GB at `cpus: "4"`, or lower
  `cpus` to `"2"` on tighter machines). `./mvnw test` forks 3 JVMs with `-Xmx3g` each.
- Node.js 22.16+ for the SpannerCG CLI.

## Start the container

```sh
docker compose -f tools/spannercg/docker-compose.yml up -d
```

To stop without deleting the indexed graph:

```sh
docker compose -f tools/spannercg/docker-compose.yml down
```

To stop and remove the stored graph volume as well:

```sh
docker compose -f tools/spannercg/docker-compose.yml down -v
```

## Install and configure SpannerCG

```sh
npm install -g @google-cloud/spannercg
spannercg setup --backend omni
```

This connects SpannerCG to the local Spanner Omni instance on `localhost:15000` with no Google Cloud project or billing
required.

## Notes for this repo

- **Worktrees:** One local graph tracks whichever checkout/branch you indexed. Re-index when switching branches or
  working from a divergent `.worktrees/<name>` checkout so symbol locations stay current.
- **Scope:** Code-graph queries help with Java and frontend navigation; they do not replace reading `docs/model/`,
  scenario JSON, or `src/test/resources/law/`.
