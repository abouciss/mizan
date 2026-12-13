# Quiet Academic

**Rationale.** Daybook is laid out like a book from a good university press. Each screen is a page. It has a running head (term, week, chapter title, date), a text block, and a margin column that holds annotations. The structure comes from scholarly conventions, not app chrome: numbered sections (§), daggers for deadlines, pilcrows for notes, footnote numerals, and a figure with a caption. There's no ornament.

**Typography.** EB Garamond is the only family. Display Regular is 46/38 sp (wide/compact). Ledes are italic at 19/17 and section titles italic at 21/19. Body text is 17/16 sp, a size larger than usual because Garamond runs small. Meta text is italic at 15/14 and small figures 14/13.5. Every figure uses `tnum`, so times and durations line up in columns. The subset has no `onum` or `smcp`, so figures are lining and the few labels that need caps are set as tracked capitals at 11–12 sp (Medium weight). Italic marks study sessions, metadata and hover states.

**Colour.**
- Paper `#F4F2EA`: a cool ivory ground. `#ECE8DC` for weekend columns and the selected row.
- Ink `#1F211C`, with `#55584F` and `#8B8B7F` for secondary and past text. Rules are `#D5D1C3` (hairline) and `#ADA894` (section).
- Library green `#1E3B2F`: the spine, plus `#2D5443` for § marks, daggers and ticks.
- Burgundy `#7B2230`, the only accent. It marks the current time, overdue items, today's date, exams and the selection ribbon.
- Course colours are muted bookcloth tones: navy `#44597A`, ochre `#9B7438`, slate teal `#4F7470` and heather `#7A5C7E`.

**Layout.** Pages are left-aligned with a time or date column in the margin. Today and Course use two columns of about 56/44. The Week grid fills the page and gets a margin of notes at the wide size. Row heights adapt to the window, and compact drops secondary columns rather than clipping.

**Navigation.** A narrow green cloth spine holds a numbered table of contents (i–vi). Courses appear as sub-entries with cloth swatches. A burgundy ribbon crosses the spine's edge onto the page beside the active entry. The open-task count appears like a page number. The prototype/sample-data label sits at the foot of the spine.

**Components.** Hairline-ruled ledger rows and drawn tick boxes. Progress is a measure: a hairline with quarter ticks and an ink bar for time logged against the estimate. Text actions are underlined with a rule, and the active one gets a heavier ink rule. The study record is a captioned "Figure 1" with a dashed mean line. Classes have a solid course-colour rule and planned study a broken one.

**Interaction.** On hover, text turns italic and rules darken. The selected task gets a burgundy marginal ribbon and a deeper ground, and its detail appears as an annotation in the margin (¶ note, subtask boxes, the next course deadline). Filters, sorting, tick boxes and spine navigation all work in the viewer.

**Empty state.** The empty state is the ruled, hour-numbered page of a new ledger. It shows the 10:40 line and one italic sentence of guidance, followed by *Add a course*, *Add a task* and *Set the term dates*.

**Strengths.** It's calm and highly legible, and its hierarchy comes from type rather than boxes. The typographic marks carry real meaning. It reads as a single coherent object.

**Weaknesses.** Garamond is less efficient for dense data than a grotesk. Narrow overlapping week events shrink to course codes. Figures are lining, not old-style. The quiet palette makes urgency depend on a single colour. Prose-like metadata ("2 of 3 subtasks, about 1 h") is slower to scan than icons.
