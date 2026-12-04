# BuildPilot

BuildPilot is a Spring Boot API with a React/Vite frontend and PostgreSQL database. The repository includes a reproducible local stack and CI checks for both applications.

## Prerequisites

- Docker with Docker Compose (recommended), or
- Java 17+, Maven 3.9+ and Node.js 22+ for native development.

## Run the complete stack

```bash
cp .env.example .env
docker compose up --build
```

The frontend is available at <http://localhost:5173>, the API at <http://localhost:8080/api/v1>, and Swagger UI at <http://localhost:8080/swagger-ui.html>. PostgreSQL data is stored in the `postgres_data` volume. Stop the stack with `docker compose down`; add `--volumes` only when you intentionally want to delete local database data.

All values in `.env.example` are development defaults. Set a non-default `POSTGRES_PASSWORD` outside local development. The Compose frontend proxies `/api` to the backend, so no browser-visible backend URL is required.

## Native development

Start PostgreSQL first (the `db` Compose service can be used independently):

```bash
docker compose up -d db
```

Run the backend:

```bash
sh ./mvnw spring-boot:run
```

On Windows use `mvnw.cmd`. The application reads these environment variables, with local defaults shown:

| Variable | Default |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/buildpilot` |
| `DB_USERNAME` | `buildpilot` |
| `DB_PASSWORD` | `buildpilot` |
| `SERVER_PORT` | `8080` |
| `JPA_SHOW_SQL` | `false` |

Run the frontend in another terminal:

```bash
cd frontend
npm ci
npm run dev
```

Vite proxies `/api` to `VITE_DEV_BACKEND_URL` (default `http://localhost:8080`). `VITE_API_BASE_URL` can instead set a browser-visible API origin at build time.

## Validation

```bash
sh ./mvnw verify
cd frontend && npm ci && npm run build
docker compose config --quiet
docker compose build
```

GitHub Actions performs all four checks on pull requests.

## Database migrations

Flyway is the only schema authority; Hibernate schema generation is disabled. Migrations run automatically when the backend starts. Never edit a migration that has already been applied—add a new versioned migration instead.

## BP-002: rectangular room estimation

This section describes the preserved `LEGACY` estimator. New spaces use the BP-005 physical-wall model below.

1. Open a project's floor plan. Create/edit a room with explicit positive width, length and **height**, in metres (at most two decimal places). Existing rows are not backfilled with invented dimensions.
2. Select a `RECTANGLE` with exactly four walls. Add measured doors/windows, choosing the wall and entering width/height; save/generate. Wall 1/3 span the room width, wall 2/4 span its length. The result is four net wall surfaces plus floor and ceiling.
3. Assign catalog materials to each surface with **consumption in material units per m²** and waste %. This follows the existing `quantityPerUnit`/`performancePerM2` convention; it is not m² covered per material unit. Base quantity = net area × consumption; final quantity = base × (1 + waste/100); cost = final quantity × catalog unit price. Quantities round to four decimals and costs to two. Tiny rates that round quantities to zero are rejected. Use remove/add to change a consumption rate in the UI.
4. Existing active M2 templates containing configured materials can be applied using the existing template service. The starter template records currently have no material recipes; they are deliberately not filled with guessed consumption rates. Configure recipes through the existing template-material API or assign materials directly in the UI. Reapplying a template to a materialized surface retains the existing conflict protection.
5. Open the project's quotation from the estimation panel. Load/create, enter labor/indirect costs and profit %, save/recalculate and download the existing PDF. Quote reads by project and PDF downloads refresh totals from persisted material lines. After changing a catalog price, regenerate the affected room to reprice its material lines; this is an explicit re-estimation, not automatic catalog repricing.

`PUT /api/v1/rooms/{roomId}/estimation` accepts `{ "openings": [...] }`. Each opening has `type` (`DOOR`/`WINDOW`), `wallNumber` (1–4), `width` and `height`. An explicit empty array means no openings. Openings replace the previous measured list; they do not increment counts. Dimensions must fit the selected wall; combined opening widths must fit its span, and each wall must retain positive net area. Without opening positions, BP-002 conservatively accounts for openings side by side and does not model stacking/overlap.

Stable generation slots and a unique `(room_id, generation_key)` constraint prevent duplicate surfaces. Room mutations/generation serialize on the room row. Repeating generation or editing room dimensions recomputes from gross dimensions and the stored openings, then updates material quantities using their saved rates. Failed changes roll back the geometry, openings and quantities together. Generated surfaces cannot be overwritten/deleted through manual element CRUD. Deleting their room removes them normally.

Migration V15 only adds estimator slot metadata and measured openings. V1–V14 are unchanged. Existing manual elements, materials, nullable room dimensions, legacy counts and shape/count combinations remain untouched. Automatic estimation refuses rooms containing manual construction elements instead of silently duplicating or deleting them. Legacy positive door/window counts without measurements must be measured before estimating; counts alone cannot determine a deduction. Once estimated, counts derive from the measured opening list.

### Historical BP-002 decision: shapes and wall counts

These were the compatibility rules before BP-005; they remain applicable to `LEGACY` rooms:

| Layer before BP-002 | RECTANGLE | OPEN_AREA | IRREGULAR |
| --- | --- | --- | --- |
| Previous frontend | 4 | 2–3 | >=5 |
| Existing backend / V8 | >=3 | >=2 | >=3 |

BP-002 does **not** choose a new business rule or tighten the database constraint against existing data. Frontend CRUD now accepts the existing backend ranges without clamping saved values; the estimator has a separate, explicit eligibility check: **RECTANGLE + 4 walls only**, matching its known geometry. Final shape/count validation across DTO/entity/mapping/database, and estimation of open/irregular shapes, remain blocked on the user's decision and explicit geometry inputs. Existing nonrectangular plan previews remain schematic and are not used as estimation geometry.

Shared-wall deduplication between different rooms, roof slopes, zero-area wall removal, opening positions, irregular/open geometry, AI, drag-and-drop and authentication are outside this implementation.

### Estimation validation

`sh ./mvnw verify` includes PostgreSQL integration tests for concurrent retries, stable surface IDs, dimension edits and material/quotation recalculation, invalid-opening rollback, removal of openings/materials, PDF generation and preservation of legacy/manual rooms. It requires the configured PostgreSQL database; CI starts an empty PostgreSQL service, applies every migration and runs these tests. See [BP-002 validation record](docs/BP-002.md) for the implementation's checks and limitations.

## BP-003: detailed quotations and PDF

The project dashboard links directly to its quotation. Quotation responses include `profitAmount` and a `rooms` breakdown of construction elements and persisted material quantities/costs, including empty rooms and unassigned surfaces. Room and element subtotals reconcile with the quotation's material cost. The backend fetches the breakdown with two collection queries and never infers historical unit prices from current catalog values.

Quotation reads by ID now refresh totals, matching reads by project. PDF generation itself obtains the recalculated quotation and exports its breakdown, quantities, waste, room/element subtotals, financial summary and notes. Unsaved edits in the UI must be saved before downloading; download errors remain visible on the page. Catalog changes still require explicit room re-estimation. Quotations remain live project views without historical versions or tax calculations.

See [functional review in Spanish](docs/ESTADO_FUNCIONAL.md) for the implemented flows, API-only operations, calculation example and business decisions, and [BP-003 validation](docs/BP-003.md) for evidence and limits.

## BP-004: project levels

New and existing projects have a reference ground level. Add an upper level in the floor plan, enter its elevation/height when known, and use **Planta activa** to switch rooms. **Mostrar la otra planta como referencia** adds an uneditable overlay in the same X/Y coordinates. A room can be reassigned using **Planta de la habitación**. Quotations and PDF identify each room's level.

Level dimensions are independent of room dimensions and remain nullable when unknown. The ground zero is explicitly a reference convention. The API supports at most two stable level slots per project and rejects cross-project room assignments. Deleting a populated level requires explicit confirmation; at least one level must remain. Legacy room requests without `levelId` remain compatible.

See [BP-004 API, migration, review steps and validation](docs/BP-004.md). Shared walls/slabs, geometric overlap validation and structural calculation belong to later requirements and are not implied by the level overlay.

## BP-005: physical walls, faces and positioned openings

New spaces have a rectangular contour and no implicit walls, floor or ceiling. Add measured wall segments independently on each side; the wall count derives from those segments. Each wall has a common body and two independent material faces, plus uniquely identified openings with horizontal/vertical positions. The plan distinguishes the reference contour from configured walls.

Existing rooms remain `LEGACY`, with their estimates intact. Adopting physical walls is explicit and only available for empty rooms with known rectangular dimensions. Shared walls and cost allocation between rooms follow in BP-006. Structural roles are descriptive/proposed; they do not certify engineering review.

See [BP-005 behavior, API, migration and validation](docs/BP-005.md).

## Automated frontend and end-to-end tests

`cd frontend && npm ci && npm run test:typecheck && npm test` runs the permanent frontend suite. Playwright covers critical flows against a real API and a dedicated PostgreSQL test database. GitHub Actions runs backend, component and browser tests on PRs and main, with failure reports and traces. See [commands, isolation, coverage and validation limits](docs/AUTOMATED_TESTS.md).

## BP-006: shared walls and per-room costs

Select a source physical wall and explicitly link all or part of it to a coincident opposite side of another room on the same level. One physical body belongs to the source room, face A to the source and face B to the linked room. Existing destination recipes/openings must be reconciled before merging conflicting definitions. Editing either representation updates the same wall; deleting the source room transfers the surviving wall and common costs.

See [BP-006 behavior, API, migration and validation](docs/BP-006.md).

## BP-007: floors, roofs and unique interfloor slabs

Define a horizontal physical body once and link bounded TOP/BOTTOM finish patches to rooms, including different partitions on either level. Explicit rectangular holes deduct only their intersection with each patch. Body costs have one stable owner; removing a room/link preserves the slab while others still use it and reassigns common costs when needed. The floor plan shows bodies and holes by related level.

See [BP-007 behavior, elevation convention, API, migration and validation](docs/BP-007.md).

## BP-008: polygon contours and independent open spaces

Physical spaces can use an explicit simple polygon with numeric vertex capture and preview. Real area, perimeter, side lengths, diagonal/shared walls and polygon floors/finishes use the saved contour. Open/closed is declared independently and generates no implicit walls or slabs. Existing geometry and material identities must remain valid when editing; incompatible edits are rejected without deleting them.

See [BP-008 behavior, coordinate conventions, API and migration](docs/BP-008.md) and [automated tests](docs/AUTOMATED_TESTS.md). This implements geometry and budgeting; integral layout checks remain BP-009 and structural calculations remain later requirements.

## BP-009: plan geometry validation

Room writes reject same-level interior overlaps and contours outside known land or an explicit buildable boundary. Touching borders and identical coordinates on different levels are allowed. Read-only diagnostics identify affected rooms, walls and surfaces, distinguish disconnected-space warnings from missing data, and reuse wall/opening/surface rules. Invalid edits roll back without changing geometry, materials or costs. Existing data is reported without automatic repairs.

The floor plan shows diagnostics, links to affected rooms and a numeric editor for an optional buildable polygon. It displays the measured land separately from the drawing viewport. No legal setbacks or structural certification are inferred. See [BP-009 API, precision, compatibility and tests](docs/BP-009.md).

## BP-010: structural engine research, with release gates open

The research compares OpenSeesPy, PyNite and Code_Aster, proposes a conditional engine route, specifies inputs/execution/reference cases for BP-011 onward, and includes a reproducible academic solver experiment with pinned wheel hashes. No production structural calculation is enabled. Jurisdiction/code adoption and specialist validation remain explicit blockers. The initial internal-use route follows the published permission; commercial redistribution or a paid service requires separate license clearance.

See [BP-010 decision and blockers](docs/BP-010.md), [data contract](docs/structural/DATA_AND_EXECUTION.md), [validation plan](docs/structural/VALIDATION_PLAN.md), [primary sources](docs/structural/SOURCES.md), and [research reproduction](research/structural-engine-study/README.md).

## Ubicación y normativa (BP-028)

En **Estructura** se configura la ubicación y versión de perfil de cada proyecto. **Normativa** administra documentos, archivos y borradores versionados. Sombrerete es una sugerencia inicial explícita, no una reasignación de proyectos existentes.

Para gestionar el catálogo en uso local, configura `BP_NORMATIVE_ADMIN_ID` y un `BP_NORMATIVE_ADMIN_TOKEN` propio de al menos 24 caracteres en el backend/Compose; la pantalla permite introducirlo sin persistirlo en el navegador. Sin configuración, la administración queda deshabilitada y la consulta permanece disponible. La clave no concede revisión profesional. Política de hosts, formatos, rutas y límites en [BP-028](docs/BP-028.md). Descargar normas o registrar perfiles no habilita cálculo estructural.
