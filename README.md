# AutoRescue

**Vehicle assistance and garage discovery platform.** AutoRescue helps vehicle owners in Sri Lanka find verified garages, mobile mechanics and roadside assistance providers that can actually help with **their vehicle** and **their problem**, near **where they are**.

> **Status:** **M0 ✅ complete** (2026-12-08). **M1 ✅ complete** (2026-12-09): design documentation signed off, see `docs/09-m1-signoff.md`. **M2 backend foundation 🔄 in progress**: M2-BE-01 (Spring Boot 4.2.0 skeleton in `backend/`), M2-BE-02 (architecture rules checked by ArchUnit), M2-BE-03 (one standard error format for the API) M2-DB-01 (database migrations with Flyway) and M2-DB-02 (all database rules tested automatically) and M2-BE-04 (API documentation with springdoc, checked against the approved `openapi.yaml`), M2-BE-05 (configuration profiles, local database connection and health check) and M2-BE-06 (transactional outbox and background dispatcher for future push and email: 222 tests green) done. Next: M2-OPS-01.
>
> **Running the backend tests** (`cd backend` then `.\mvnw.cmd verify`): start **Docker Desktop** first and wait for *Engine running*. The database tests create temporary PostGIS databases in Docker and delete them afterwards; they never touch your local `autorescue-db`. In IntelliJ IDEA the same build is the run configuration **Backend - mvnw verify** (shared in `.run/`, together with **Backend - All tests** and **Backend - Database tests**).
>
> **Running the backend on your PC** (profile `dev`): Docker Desktop running and `autorescue-db` healthy, then run **Backend - Run app (dev, local database)** in IntelliJ (same as `cd backend` then `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"`). The app reads the database settings from `infra/.env` (git-ignored) and Flyway brings the local database up to date at start-up. Check http://localhost:8080/actuator/health: `UP`, including `db`. Swagger UI: http://localhost:8080/swagger-ui.html. Without a profile the app does not start (no database settings); in production (`prod`) `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` must be environment variables.
> The Flutter/Android toolchain is set up at the start of M8 (decision D9 in the plan).
> Full plan, architecture, database design and API design: [`docs/00-project-plan.md`](docs/00-project-plan.md)

---

## Tech stack

| Part | Technology |
|---|---|
| Mobile app (Android first, iOS later) | Flutter + Dart |
| Backend API + admin dashboard | Java 21, Spring Boot, Maven, Spring Security, Thymeleaf (admin) |
| Database | PostgreSQL 17 + PostGIS 3.5, Flyway migrations |
| Maps | Google Maps SDK for Android |
| Push notifications | Firebase Cloud Messaging |
| Local infrastructure | Docker Compose |

## Repository layout

```
autorescue/
├── README.md               ← you are here
├── BACKLOG.md              ← ideas deliberately left out of the MVP
├── docs/                   ← plan, SRS, architecture, database, API, UI
├── infra/                  ← Docker Compose for local development
│   ├── docker-compose.dev.yml
│   ├── .env.example        ← copy to .env (never commit .env)
│   └── db/init/            ← one-time database init script
├── backend/                ← Spring Boot API (created in M2)
└── mobile/                 ← Flutter app (created in M8)
```

---

## M0: Local setup (Windows)

Follow the steps in order. Each step ends with a **check**. Don't continue until the check passes.

Use **PowerShell** (Start → type "PowerShell"). Commands are shown after `>`; don't type the `>`.

### Step 1 — Enable CPU virtualization

Docker Desktop and the Android emulator both need hardware virtualization.

1. Open **Task Manager → Performance → CPU**. Look at **Virtualization**.
2. If it says **Disabled**: restart the PC, enter BIOS/UEFI setup (usually `F2`, `F10`, `Del` or `Esc` during startup, depending on the manufacturer), enable **Intel Virtualization Technology (VT-x)** or **AMD SVM / AMD-V**, then save and restart.

✅ **Check:** Task Manager shows **Virtualization: Enabled**.

### Step 2 — Install the tools

Install each tool and accept the defaults unless noted.

| Tool | Notes |
|---|---|
| [Git for Windows](https://git-scm.com/download/win) | Default options are fine |
| [JDK 21 — Eclipse Temurin](https://adoptium.net/) | Choose **21 (LTS)**, Windows x64 `.msi`. Enable **"Set JAVA_HOME variable"** and **"Add to PATH"** |
| [Docker Desktop](https://www.docker.com/products/docker-desktop/) | Choose the **WSL 2** backend when asked. Restart if prompted. Start Docker Desktop and wait until it says *Engine running* |
| [IntelliJ IDEA](https://www.jetbrains.com/idea/download/) | Community Edition is enough |
| [Android Studio](https://developer.android.com/studio) | *Needed from M8.* Then open **Settings → Languages & Frameworks → Android SDK → SDK Tools** and tick **Android SDK Command-line Tools** |
| [Flutter SDK](https://docs.flutter.dev/get-started/install/windows/mobile) | *Needed from M8.* Extract to **`D:\dev\flutter`** (no spaces in the path). Add `D:\dev\flutter\bin` to your user **PATH** |
| pgAdmin 4 or DBeaver *(optional)* | A database GUI. Alternatively use the pgAdmin container (Step 7) |

Close and reopen PowerShell after installing, so PATH changes take effect.

✅ **Check:** each command prints a version, and the Docker test prints *Hello from Docker!*

```powershell
> git --version
> java -version          # must show version "21..."
> docker --version
> docker compose version
> docker run --rm hello-world
> flutter --version
```

Then set up Flutter for Android:

```powershell
> flutter doctor --android-licenses     # type y to accept each licence
> flutter doctor
```

✅ **Check (from M8):** `flutter doctor` shows ✓ for **Flutter** and **Android toolchain**. Warnings about Visual Studio, Chrome or Xcode can be ignored, because we are building for Android only.

### Step 3 — Put the repository in place

Keep the project in a path **without spaces**; this avoids occasional problems with Android and native build tools.

1. Create the folder `D:\dev` if it doesn't exist.
2. Move this `autorescue` folder to **`D:\dev\autorescue`**.

Configure Git once (use your real name and the email of your GitHub account):

```powershell
> git config --global user.name  "Your Name"
> git config --global user.email "you@example.com"
> git config --global init.defaultBranch main
```

Initialise the repository:

```powershell
> cd D:\dev\autorescue
> git init
```

### Step 4 — Create your local environment file

```powershell
> cd D:\dev\autorescue\infra
> Copy-Item .env.example .env
> notepad .env
```

In Notepad, replace both `change-me-…` passwords with your own local passwords, then save.

✅ **Check:** Git ignores the file. This command must print a line mentioning `.gitignore`:

```powershell
> cd D:\dev\autorescue
> git check-ignore -v infra/.env
```

If it prints nothing, **stop**: the file would be committed. Make sure `.gitignore` is in the repository root.

### Step 5 — Start PostgreSQL + PostGIS

```powershell
> cd D:\dev\autorescue\infra
> docker compose -f docker-compose.dev.yml up -d
```

The first run downloads the image (a few hundred MB), so it can take a few minutes.

```powershell
> docker compose -f docker-compose.dev.yml ps
```

✅ **Check:** the `autorescue-db` service shows **`Up … (healthy)`**. If it says `(health: starting)`, wait 20 seconds and run the command again.

### Step 6 — Verify the database

The commands below assume `POSTGRES_USER=autorescue` and `POSTGRES_DB=autorescue` (the defaults in `.env.example`). If you changed them, change `-U` and `-d` to match.

**6a. PostGIS version**

```powershell
> docker compose -f docker-compose.dev.yml exec db psql -U autorescue -d autorescue -c "SELECT postgis_full_version();"
```

✅ Expected: one row beginning with `POSTGIS="3.5.…"`, followed by details about GEOS, PROJ and so on.

**6b. Installed extensions**

```powershell
> docker compose -f docker-compose.dev.yml exec db psql -U autorescue -d autorescue -c "\dx"
```

✅ Expected: the list includes at least **`citext`**, **`plpgsql`** and **`postgis`**. The image may also add `postgis_topology`, `fuzzystrmatch` and `postgis_tiger_geocoder`; that's fine.

**6c. Real geographic calculation: Colombo Fort to Kandy (straight line)**

```powershell
> docker compose -f docker-compose.dev.yml exec db psql -U autorescue -d autorescue -c "SELECT round((ST_Distance(ST_MakePoint(79.8500, 6.9344)::geography, ST_MakePoint(80.6350, 7.2906)::geography) / 1000)::numeric, 1) AS colombo_to_kandy_km;"
```

✅ Expected: **`95.2`** (kilometres). This proves PostGIS calculates real distances on the Earth's surface. Note that `ST_MakePoint` takes **longitude first, then latitude**.

**6d. Data survives a restart**

```powershell
> docker compose -f docker-compose.dev.yml restart db
> docker compose -f docker-compose.dev.yml ps
```

✅ Expected: back to `(healthy)` within about 30 seconds.

### Step 7 — (Optional) Connect a database GUI

**Option A — pgAdmin or DBeaver installed on Windows.** Create a new connection:

| Field | Value |
|---|---|
| Host | `localhost` |
| Port | `5432` (or your `POSTGRES_PORT`) |
| Database | `autorescue` |
| Username / Password | the values from `infra/.env` |

**Option B — pgAdmin in Docker:**

```powershell
> docker compose -f docker-compose.dev.yml --profile tools up -d
```

Open <http://localhost:5050>. Add a server with **Host = `db`** (the service name inside Docker, *not* `localhost`), port `5432`, and the credentials from `.env`.

### Step 8 — First commit and push to GitHub

```powershell
> cd D:\dev\autorescue
> git add .
> git status
```

✅ **Check before committing:** `git status` must **not** list `infra/.env`. It should list `.gitignore`, `.gitattributes`, `.editorconfig`, `README.md`, `BACKLOG.md`, `docs/…` and `infra/…`, including `infra/.env.example`.

```powershell
> git commit -m "chore: M0 project skeleton and local PostGIS setup"
```

On GitHub, create a **new private repository** named `autorescue`. **Don't** add a README, .gitignore or licence there; the repository must start empty. Then:

```powershell
> git remote add origin https://github.com/<your-username>/autorescue.git
> git push -u origin main
```

✅ **Check:** the files appear on GitHub, and the Mermaid diagrams in `docs/00-project-plan.md` display as pictures.

### 🎉 M0 done when

- [x] Task Manager shows virtualization enabled
- [x] `java -version` shows 21
- [x] Docker Desktop engine running (`docker version` shows Client and Server)
- [x] `autorescue-db` is `(healthy)`
- [x] PostGIS version query works, and the Colombo→Kandy check shows 95.2
- [x] Data survives `docker compose down` + `up -d`
- [x] First commit created locally, with **no `.env` file in it**
- [ ] First commit pushed to a private GitHub repo
- [ ] *(Moved to the start of M8)* `flutter doctor` has ✓ for Flutter and Android toolchain

---

## Everyday database commands

Run these from `D:\dev\autorescue\infra`.

| Task | Command |
|---|---|
| Start | `docker compose -f docker-compose.dev.yml up -d` |
| Stop (keeps data) | `docker compose -f docker-compose.dev.yml stop` |
| Status | `docker compose -f docker-compose.dev.yml ps` |
| Logs | `docker compose -f docker-compose.dev.yml logs -f db` (Ctrl+C to exit) |
| SQL shell | `docker compose -f docker-compose.dev.yml exec db psql -U autorescue -d autorescue` (type `\q` to quit) |
| Remove containers (keeps data) | `docker compose -f docker-compose.dev.yml down` |
| ⚠️ **Delete ALL local data** and start fresh | `docker compose -f docker-compose.dev.yml down -v` |

`down -v` deletes the data volume. Use it only when you deliberately want an empty database, for example after changing the password in `.env` (see Troubleshooting).

---

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Docker Desktop: *"Virtualization support not detected"* or WSL errors | Virtualization is off (Step 1), or WSL needs updating: run `wsl --update` in an **Administrator** PowerShell, then restart |
| `error during connect` / *"The system cannot find the file specified"* | Docker Desktop isn't running. Start it and wait for *Engine running* |
| `required variable POSTGRES_PASSWORD is missing a value` | `infra/.env` is missing or you ran the command from the wrong folder. `cd` to `infra` and repeat Step 4 |
| `Bind for 127.0.0.1:5432 failed: port is already allocated` | Something else uses port 5432 (often a native PostgreSQL install). Set `POSTGRES_PORT=5433` in `.env` and use 5433 in GUI connections |
| `password authentication failed` after editing `.env` | The password is set **only when the volume is first created**. Either put the old password back, or reset with `down -v` (this deletes local data) and `up -d` again |
| `\dx` doesn't list `citext` | The volume existed before the init script was added. Run `CREATE EXTENSION IF NOT EXISTS citext;` in the SQL shell, or reset with `down -v` |
| `flutter` is not recognised | `D:\dev\flutter\bin` isn't on PATH, or PowerShell wasn't reopened |
| `no matching manifest for windows/arm64` when pulling the image | The `postgis/postgis` images are built for x64 (Intel/AMD) PCs only. Tell me if your laptop has an ARM (Snapdragon) processor and we'll switch images |
| `java -version` shows an older version | Another JDK is first on PATH. Fix `JAVA_HOME` and PATH under *System Properties → Environment Variables* |

---

## Security rules for this repository

- **Never commit secrets.** Real values live in `.env` files (git-ignored), environment variables, or the production server's secret store. Only `*.example` templates are committed.
- The local database listens on `127.0.0.1` only, so it isn't reachable from other devices on your network.
- Production credentials, HTTPS, backups and signing keys are handled in milestone **M11**.

---

## Roadmap

| Milestone | Status |
|---|---|
| M0 Environment & repository | ✅ Done 2026-12-08 (GitHub push pending) |
| M1 Design docs (SRS, architecture, database, OpenAPI, state machines, UI + design system + mockups, backlog) | ✅ Completed 2026-12-09 (`docs/09-m1-signoff.md`) |
| M2 Backend foundation (Spring Boot, Flyway, CI) | 🔄 In progress: M2-BE-01 ✅, M2-BE-02 ✅, M2-BE-03 ✅, M2-DB-01 ✅, M2-DB-02 ✅, M2-BE-04 ✅, M2-BE-05 ✅, M2-BE-06 ✅ |
| M3 Auth & users | ⏳ |
| M4 Catalog & vehicles | ⏳ |
| M5 Providers | ⏳ |
| M6 Discovery API (PostGIS) | ⏳ |
| M7 Admin web | ⏳ |
| M8 Flutter app — **MVP-A (Discovery)** | ⏳ |
| M9 Assistance requests & provider attempts | ⏳ |
| M10 Notifications & reviews — **MVP-B** | ⏳ |
| M11 Hardening & deployment | ⏳ |
| M12 Testing & Google Play release | ⏳ |

Details: [`docs/00-project-plan.md`](docs/00-project-plan.md)
