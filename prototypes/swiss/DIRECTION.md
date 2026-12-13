# Swiss Information System

**Rationale.** Daybook treats a student's term as a timetable: fixed times, places and deadlines that you scan quickly. The International Typographic Style was built for that kind of information, in railway boards, airport signs and transit maps. Every screen answers "what's next, where, and how long until" with figures first and words second.

**Typography.** Archivo is the only family. ExtraBold figures carry the hierarchy: the date (184 px wide / 148 px compact), the course code (104 px), the week range "9–15" (52 px), the open-task count (68 px), the clock and durations (28–34 px). SemiBold is used for titles (22 px), times in tables (19 px) and row titles (14 px). Regular and Medium are used for body text (14 px) and captions (12 px), and 11 px Medium for column heads. Every number uses tabular figures (`tnum`). Large figures use a trimmed line box so they sit exactly on the rules.

**Colour.** Paper `#FFFFFF`, ink `#0B0B0B`, greys `#555555` (secondary text), `#999999` (past items), `#D4D4D4` (hairlines), `#EBEBEB` (class fields) and `#FAFAFA` (column guides). There is one accent, signal yellow `#FFD100`. It is only ever a background behind black type, never a line or text on white, and it marks only "now", "next" and "overdue". It also fills the current term-week cell and the current week in the study chart. Yellow was chosen over blue because it reads as a field rather than a link, it can't be mistaken for vermilion, and it keeps the black-and-white structure in charge. Courses get no colours. They are identified by code (HIST 140) and position (01–04), like line numbers on a transit network. In the Week view, the type of block tells you what an item is: a grey field with a top rule is a class, a dashed outline is planned study, a black field is an exam, a solid outline is office hours or an appointment, and a grey outline is personal.

**Grid and layout.** The grid has 12 columns with 32/16 px margins and gutters at wide size and 24/12 px at compact. Faint column guides are part of the page. Elements are placed by column index and span. Today uses columns 1–3 for the date, 4–9 for the board and 10–12 for what's due. The Week view is its own sub-grid: hours in column 1 and seven days across columns 2–12. Text is flush left and ragged right. Thick rules (3–4 px) open sections and hairlines separate rows. There are no boxes.

**Navigation.** A header band works as a numbered register (01 Today … 06 Settings), one column per section. The active section is a black field. The live clock "10:40" is the band's largest figure.

**Components and icons.** Segmented controls with inverted selection, black primary actions that turn yellow on hover, meters drawn as a hairline track with a black fill, priority shown as 1–3 rising bars, and subtasks shown as squares (counts only). Icons are drawn in Canvas: a filled square for a class, a dashed square for study, a triangle for a deadline, a circle for an appointment, plus arrows, a tick and a repeat mark.

**Interaction.** Hover is a light grey fill. Selection inverts the item. Register items, course tabs, task rows and week blocks all respond to clicks, and the register switches screens in the viewer.

**Empty state.** The board keeps its columns and the now-line. A large "0" and "No departures today." sit above three numbered steps with a Start action, then the rest of the day appears as empty hour slots.

**Strengths.** Very fast to scan. Countdowns and the yellow "next" field make the urgent item obvious. The style takes dense content without falling apart and holds up at compact size.

**Weaknesses.** Courses can't be told apart by colour at a glance, especially in the Week view. The 11 px text in week blocks is small. The style can feel stern for a personal tool. Some large areas stay empty, such as below the Course page's open tasks.
