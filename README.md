# MIZAN · ميزان

*Mīzān: balance, measure.*

A personal system for keeping a term, and the rest of life, in balance: courses and grades,
tasks and deadlines, classes and the hours set aside to study. It runs on the desktop and on
iPhone, keeps everything on the device, and can sync to a server you run.

## What it does

- **Today:** the day in time order. What is overdue, the schedule, what is due, and the week
  ahead, with a greeting and a line saying what is left.
- **Tasks:** quick entry in plain words (`Essay draft #hist fri 17:00 !!`), and views by day,
  priority, course and #tag.
- **Calendar:** day, week and month views of classes, exams, appointments, assignments and
  tasks. Recurring events and preparation time are supported.
- **Plan:** a study plan that fits the work you have estimated into your free hours, ahead
  of each deadline.
- **Study timer:** focus and break stretches, started from a planned session or on their own.
  Time from a session is logged against its work. The iPhone sends a notification when a
  stretch ends.
- **Courses:** a course's schedule, upcoming work, grades and the study you've logged. The
  grades part charts you against the class and works out the score you need on the rest.
- **Import:** a class schedule read from a screenshot or PDF, on the iPhone itself (Apple's
  text recognition; nothing leaves the device), then checked before it's saved. A school
  calendar comes from an `.ics` file or link, on the iPhone or desktop. Its days without
  classes clear the classes on them, and its first and last days set the term.
- **Insights** (Settings): study hours per week and per course, consistency and streaks.
- **Sync:** offline first. See [docs/sync.md](docs/sync.md).

## Design

- **Two compositions, one identity.**
  - The desktop is a workspace balanced on a central axis: navigation on the desk at the
    left, the page in the middle, and what supports it (a timeline, details, a plan) in the
    margin to the right.
  - A phone is a journal: one vertical page for the day, with the destinations in a quiet bar
    below.
- **The mark** is the Arabic letter Meem (م), the first letter of ميزان, in ivory on dark
  sage. It is drawn from the Amiri typeface's outline.
- **Colour:** paper and ink, with one sage accent for what is active (the open section, the
  selection, progress, the present time). Surfaces come in four levels; in the dark theme
  the canvas is a deep sage-black and each level above it is a visible step lighter.
- **Type:** each family has one job, and every style is a named role (title, heading,
  greeting, entry, body, control, caption, numeric…):
  - Cormorant Garamond for personality: titles, headings, the greeting. Always upright.
  - IBM Plex Sans for everything you read in a list, type or press.
  - IBM Plex Mono for times and figures.
  - Amiri for Arabic.
- **Tokens:** every visual decision is a token in `core/designsystem` (`Tokens.kt`).

## Building

- **Stack:** Kotlin Multiplatform with Compose Multiplatform, SQLDelight and Koin, on JDK 25.
- **Run the desktop app:** `./gradlew :desktopApp:run`
- **Run the tests:** `./gradlew jvmTest verifySqlDelightMigration :server:test` (the server
  tests start PostgreSQL in Docker).
- **iPhone:** built with xtool from Linux or macOS. See [iosApp/README.md](iosApp/README.md).

## Modules

| Module | What it holds |
|---|---|
| `core/domain` | Models and rules: dates, recurrence, planning, grades, insights. No UI. |
| `core/data` | SQLite through SQLDelight, repositories, and the sync client. |
| `core/sync` | The sync protocol, shared by the app and the server. |
| `core/designsystem` | Tokens, the type system, the mark and the components. |
| `shared` | Screens, view models and navigation, for desktop and iPhone. |
| `desktopApp`, `iosApp` | The two app shells. |
| `server` | The optional sync server (Ktor and PostgreSQL). |
| `prototypes` | Earlier art-direction studies, kept for reference. |

The code still uses the project's former name, Daybook, in package names (`app.daybook`) and
in storage paths, the database file and the server's `DAYBOOK_*` settings. Keeping them means
data and server setups from before the rename keep working.

## Licences

The fonts are under the SIL Open Font License; see [licenses/](licenses). The IBM Plex
subsets are renamed Mizan Sans and Mizan Mono, as Plex's reserved font name requires.
