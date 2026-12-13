# Modern Observatory

**Rationale.** The direction treats a student's term as an almanac: something you measure and plot, not a set of cards. Each screen is an instrument that reads one dimension of time. The day is a dial, the week is a coordinate chart, the term is a ruler, and study is a plotted series. Every mark is a real item from the data. Nothing is drawn only for atmosphere.

**Typography.** Jost (geometric sans) carries language. Light 34/27 is for dates and page titles, Regular 14 for item titles, and Light 14 for prose. IBM Plex Mono carries measurement: times, countdowns (`T–06:20`, `T–3d 13h`), ISO weeks and figures, at 9–12 sp. Small-caps legends are Plex Mono Medium 9.5 sp, tracked +1.3. The bundled subsets have no U+2212, so the countdown sign is an en dash.

**Palette.** Plate `#0E1627` (midnight navy), strip `#0A111F`, hover and selection `#142036`. Grid `#1B2740`, rules `#2B3A57` and `#41526F`. Silver inks: `#DDE4EE` primary, `#A7B3C6` secondary, `#7A89A2` annotation (about 4.8:1 on the plate), and `#52617B` for ticks only. The one signal is sodium amber `#E6A65D`. It marks now (the meridian), countdowns and overdue items only. Course inks are desaturated: cobalt `#86A9D0`, heliotrope `#B09CD6`, verdigris `#80B9A3` and madder `#CE939C`.

**Layout and navigation.** A bearing strip runs along the top. It holds the wordmark, the six destinations, the clock readout and a boxed "Prototype · sample data" tag. The active destination is bracketed, with a pointer resting on the term ruler below. The ruler is the whole 14-week term on one scale: day ticks, the elapsed portion in silver, an amber "now" tick, and every assignment plotted as a diamond (exams as triangles) in its course ink. Content sits under the strip in columns with hairline section rules. Columns narrow and rows ellipsise at 1180 px. Height-sensitive lists count how many rows fit and say what was left out ("+3 more on the chart above").

**Iconography.** Glyphs are drawn in Canvas, and each has one meaning: ● event or class, ○ study session, ▲ exam, ◆ deadline, □ task, ■ done, ⊕ now, an open arc for recurring. Priority is shown as one to three ticks.

**Components and interaction.** Everything is built from hairlines; there are no radii, fills only at low alpha, and no shadows. Selection is a corner-bracket reticle, which also bends around arcs on the dial. Hovering the dial or the ephemeris moves the dial's centre readout to that item. Week blocks show a leader-line callout, chart weeks get a reticle, and task checkboxes and filters work. The static renders show the next class (Today, Week) and "Outline essay argument" (Tasks) as selected.

**Empty state.** The instruments stay in place with nothing plotted: the bare dial with the meridian at 10:40 and "No observations recorded", the empty hour axis in the ephemeris, and four ordered actions (course, assignments, task, study limit).

**Strengths.** The day's shape can be read in a glance, and the time arithmetic is honest (countdowns, logged against estimate). The structure is dense but calm and holds up in daily use. The amber is rare, so it always means something.

**Weaknesses.** A 12-hour dial can't show anything before 08:00 or after 20:00, so late study would need a second ring. Mono annotations are small (9–10 sp), so the design depends on a good display. The technical voice may feel cold to some students. With dial, ephemeris and due list, Today repeats some items in two views.
