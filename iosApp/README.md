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
workspace:

- **Today** is a page for the day: the day as a heading, the greeting, a line to write a task
  on, the schedule in time order with the present marked, then what is due and the week
  ahead.
- **The bar** at the bottom holds Today, Tasks, Calendar, Courses and Plan. Settings opens from
  the journal's header.
- **Rows** are 44 points tall, and a long press opens the menus that a right-click opens on
  the desktop.
- **Tasks:** the tabs become a *View* menu above the list.
- **Courses:** the list and a course's page show one at a time.
- **Calendar:** opens on the day; swipe sideways for the next or previous day.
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
