# DevOps Study Planner — Android (connected to the API)

Kotlin + Jetpack Compose + Material 3 client for the Study Planner backend (FastAPI + PostgreSQL in Docker).
Team boards, members, statistics and a command cheatsheet; the study timer and the **offline study plan** work without a server.

## Features
- **Register / log in** against the backend (JWT stored in SharedPreferences, automatic return to the login screen when the token expires). The server address can be changed on the login screen.
- **Teams**: list, create; owner renames, invites by e-mail, removes members, deletes the team; members can leave.
- **Board**: tasks of a team with search, filters by stage and topic (applied by the API); tap the status pill to move a task *Backlog → In progress → Done* (optimistic update with rollback on error); create / edit / delete tasks with topic, priority, stage, due date and assignee.
- **Stats**: overall progress, pipeline counters, certification goals (AWS SAA, CKA, Terraform Associate), progress by member and topic.
- **Cheats**: searchable DevOps commands with one-tap copy (offline).
- **Focus**: Pomodoro timer for a chosen topic; the countdown is a coroutine in a ViewModel and survives rotation (offline).

## Study plan (offline, Room) — additional feature
A personal learning path that is stored on the phone in a Room database (`plan.db`) and survives restarts.

- **Prerequisites:** a task can depend on other tasks. A task cannot be started or completed while its prerequisites are not done; the card shows *Blocked by: …* or *Ready to start*. Dependency loops are rejected when saving.
- **Multi-step workflow:** Backlog → In progress → Done, and back (*Back to backlog*, *Reopen*). Each move is checked by the business rules (`Workflow`) and explained when rejected.
- **Full CRUD:** create and edit forms with validation (title 3–60 characters, notes up to 300, estimate 5–600 minutes, prerequisites picker that hides tasks which would create a loop); delete with a confirmation dialog.
- **Activity history with undo:** every create, edit, status change and delete is logged. A status change offers *Undo* in the Snackbar and in the History screen. History can be cleared (with confirmation).
- **Lists and details:** `LazyColumn` with stable keys (`key = task.id`), a detail screen with prerequisites and *Unlocks* lists, search and filters.
- **Empty states and feedback:** empty list, no search results, missing task, and a Snackbar message for every action.
- **Live updates:** all screens observe Room `Flow`s, so a change on one screen is shown on the others without a refresh.

### Data layer
| Table | Content | Relationship |
|---|---|---|
| `plan_tasks` | title, notes, topic, priority, stage, estimate | — |
| `plan_prerequisites` | (taskId, prerequisiteId) | many-to-many between tasks, cascade delete |
| `plan_activity` | history entries, previous stage for undo | — |

`PlanTaskDao` / `ActivityDao` → `PlanRepository` (transactions with `withTransaction`) → `ViewModel`s with `StateFlow` → screens with `collectAsStateWithLifecycle()`.
The first launch fills the plan with a small sample path (once, tracked by the database contents).

## Architecture
```
UI (Compose, stateless screens)  ui/*.kt
   ▲ state / events
ViewModels (StateFlow)           vm/AuthViewModel, TeamsViewModel, TeamViewModel, TaskEditViewModel, FocusViewModel
   ▲
Repository                       data/Repository.kt  (AppResult, error parsing)
   ▲
Retrofit + OkHttp + Gson         data/ApiService.kt, ApiClient.kt (Bearer interceptor, 401 handling)
   ▲
SessionStore (token, server URL) data/SessionStore.kt
```
Navigation Compose: `auth`, `teams`, `team/{teamId}`, `task/{teamId}/{taskId}`, `cheats`, `focus`, `account`.

## Run
1. Start the backend (see the backend README): `docker compose up --build`, check http://localhost:8000/health.
2. Android Studio → Run on an emulator (API 26+). Default server address: `http://10.0.2.2:8000` (the PC as seen from the emulator).
3. Register an account and create a team.

Real phone: same Wi-Fi as the PC, enter `http://<PC IP>:8000` under *Server settings* on the login screen (allow port 8000 in Windows Firewall).

## Tests
`./gradlew test` — enum/API mapping, error parsing, overdue logic, URL normalisation, focus timer state, and the study-plan workflow rules (transitions, blocking, loops) and form validation.

## Screenshots

### Study plan (additional feature)
Add these three screenshots to `screenshots/` (taken on the emulator): `plan_list.png`, `plan_detail.png`, `plan_history.png`.

| Plan list | Task detail | History with undo |
|---|---|---|
| ![plan](screenshots/plan_list.png) | ![detail](screenshots/plan_detail.png) | ![history](screenshots/plan_history.png) |

### Connected screens (previous homework)
| Login | Teams | Board | Task | Stats | Focus |
|---|---|---|---|---|---|
| ![login](screenshots/login.png) | ![teams](screenshots/teams.png) | ![board](screenshots/board.png) | ![task](screenshots/task.png) | ![stats](screenshots/stats.png) | ![focus](screenshots/focus.png) |
