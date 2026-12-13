# MIZAN for iPhone

The iPhone app is the shared Compose UI (`:shared`) in a small SwiftUI shell, built and
installed with [xtool](https://github.com/xtool-org/xtool). xtool works on Linux, so no Mac
is needed: the one step that needs macOS, linking the Kotlin framework, runs on GitHub's Mac
runners.

```
Kotlin (shared, core/*) ──CI, macOS──▶ Shared.xcframework + compose-resources
                                              │  scripts/fetch-framework.sh
                                              ▼
iosApp/ (Swift package) ──xtool, Linux or macOS──▶ Mizan.app ──▶ your iPhone
```

## What CI does

`.github/workflows/ci.yml`, on every push to `main`:

- **checks** (Ubuntu): the JVM tests, the database migrations, the server tests, and an
  iOS compile of the shared code.
- **ios-framework** (macOS): links `Shared.xcframework` (release, `arm64` iPhone) and
  gathers the Compose resources (the Garamond, Plex and Amiri fonts). It publishes both as
  `mizan-ios.zip` on the rolling `ios-latest` release. Pull requests get the zip as a
  workflow artifact instead.

## Build and install

You need, once:
- xtool, set up with `xtool setup`: it installs the iOS SDK and signs you in with your
  Apple ID. A free account works.
- The GitHub CLI, signed in with `gh auth login`.
- The iPhone in Developer Mode (Settings › Privacy & Security), connected by USB.

Then, from `iosApp/`:

```sh
scripts/fetch-framework.sh   # Shared.xcframework and the fonts from the last CI build of main
xtool dev                    # build, sign, install and launch on the connected iPhone
```

- `xtool dev build --ipa` builds `xtool/Mizan.ipa` without installing it.
- To use the build of one CI run (for example a pull request), pass its id:
  `scripts/fetch-framework.sh <run-id>`.

Kotlin changes reach the app once CI has built them: push, wait for **ios-framework**, then
fetch again. Swift-only changes (this folder) need only `xtool dev`.

With a free Apple account, an installed app stops opening after 7 days. Run `xtool dev`
again to renew it.

## The layout on a phone

Below 600 points of width (any iPhone held upright), MIZAN is a journal rather than a
workspace. It has its own touch language: larger type, rounded wells and cards for groups
of rows, pill buttons, 44-point targets and haptics. The desktop keeps its own.

- **Today** is a page for the day: the weekday as a heading, the date and greeting, how much
  is done, the week as a strip of days (tap one to open it on the Calendar), a line to write
  a task on, the schedule as a timeline with the present marked, what is due in cards, and a
  note for the day. The note is kept on the device, not synced.
- **The dock** floats above the home indicator: Today, Tasks, Calendar, Courses and Plan, with
  the open one named in a sage capsule, and a sage + beside it for a new task. It moves out
  of the way while the keyboard is up, and every page ends with room to scroll clear of it.
  Settings opens from the journal's header.
- **Sheets, not dialogs:** a task, an event, a grade, a new course or a new calendar item
  opens in a sheet from the bottom. Drag it down, tap outside it, or press ✕ to close it.
- **Menus** are action sheets, from a long press or a "…" button. There are no keyboard
  shortcut hints.
- **Tasks:** swipe a task to the right to complete it (the circle does the same); tap it for
  its details. View and grouping are chips above the list.
- **Calendar:** like the iPhone's own. **Day** opens on today, with its week as a strip;
  swipe sideways to turn the page. **Days** puts three days side by side and scrolls
  sideways through them a day at a time, the hours scrolling together. **List** is every
  day with something on it, one after another, its date pinned while you scroll. **Month**
  is a grid of days with dots and the chosen day's agenda under it. Hold an empty hour to
  add something there. (A desktop keeps its seven-day week.)
- **Keyboard:** tap outside a field or pull the page down to put it away; Done always closes
  it; changing tabs or closing a sheet never leaves it open. The app moves fields above the
  keyboard itself (`OnFocusBehavior.DoNothing`), so the view is never shifted twice.
- **At launch** the mark shows on sage for a moment.

Turned sideways, or on an iPad, the app takes the desktop layout.

## Files

- `Package.swift`: the app target, plus `Shared` as a binary target.
- `xtool.yml`: the bundle id, the icon, the `Info.plist` keys, and the resources that go at
  the root of the app.
- `Resources/Info.plist`: the display name, orientations, 120 Hz, and sync over the local
  network.
- `Sources/Mizan/MizanApp.swift`: starts Koin and shows the Compose UI.
- `Frameworks/` and `Resources/compose-resources/`: fetched from CI; not in git.

The database is `daybook.db` in the app's own container (the file keeps the app's former
name, so nothing is lost across the rename). Deleting the app deletes it. The bundle id is
unchanged for the same reason.
