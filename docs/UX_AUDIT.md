# MinitAI — Papercut / QoL Usability Audit

**Date:** 2026-12-04 · **Build:** branch `teams` (tenth round) · **Method:** heuristic evaluation
against Nielsen's 10 usability heuristics, walked through the daily flows of real users. The
focus is the data model and state: where data ends up, what survives a reload, and what
happens to records when people or permissions change.

Severity follows Nielsen's 0–4 scale: 0 not a problem · 1 cosmetic · 2 minor · 3 major ·
4 catastrophe (must fix before release).

## Heuristics

| Id | Heuristic |
|----|-----------|
| H1 | Visibility of system status |
| H2 | Match between system and the real world |
| H3 | User control and freedom |
| H4 | Consistency and standards |
| H5 | Error prevention |
| H6 | Recognition rather than recall |
| H7 | Flexibility and efficiency of use |
| H8 | Aesthetic and minimalist design |
| H9 | Help users recognise, diagnose and recover from errors |
| H10 | Help and documentation |

## Flows walked through

1. **Manager records a meeting**: New meeting → transcribe → review → assign owners → save → share the follow-up.
2. **Manager switches workspace mid-meeting**: starts in a team, checks Personal in another tab, returns to the review.
3. **Member's day**: sign in → "Mine" → tick a task done → comment → read the channel.
4. **New staff member**: registers → lands in Personal → needs to find the team.
5. **Someone leaves the team** while they own open tasks.
6. **Manager corrects a task** after the meeting (wrong due date, typo).
7. **Full department**: a meeting adds a sixth open task to Finance.
8. **Weekly review**: Insights, export the summary, share a department's status on WhatsApp.

## Findings

| # | Finding | Flow | Heuristic | Sev | Status |
|---|---------|------|-----------|-----|--------|
| 1 | The pending meeting was not tied to a workspace. If the manager switched workspace between New meeting and Approve, the meeting and its tasks were silently saved into the *other* workspace (for example team minutes ending up in Personal). | 2 | H1, H5 | 4 | **Fixed.** The pending transcript stores its workspace; the review screen switches back to it, says why ("This meeting was started in Ops Squad…"), and the sticky bar shows "Saving to Ops Squad." |
| 2 | A member who left (or was removed) kept owning open tasks. Their tasks showed an owner nobody could reach, and nobody else could take them because members may only take *free* tasks. | 5 | H1, data integrity | 3 | **Fixed.** `WorkspaceService.releaseTasksOf` unassigns their open tasks, records it in the task history, and the channel note says "N open task(s) now need a new owner." |
| 3 | A saved task could not be corrected. A wrong due date or a typo meant deleting the task (losing its comments and history) and re-running a meeting. | 6 | H3 | 3 | **Fixed.** Managers get **Edit** in the task panel (title, due date, notes); Java validates the input and writes an `EDITED` event. Console option 19 does the same. |
| 4 | Reloading the review screen (or the browser restoring the tab) called ILMU AI again and threw away every edit: owners, titles, departments, minutes. | 1 | H3, H5 | 3 | **Fixed.** The review is kept as a draft keyed to the meeting; a reload restores it without an AI call and offers "Analyze again". Only a finished analysis is saved, and the draft is cleared after a successful save. |
| 5 | A duplicate meeting title was only reported at the very end, as a failed save. | 1 | H5 | 2 | **Fixed.** `GET /api/meetings/exists` is checked while typing; a warning under the title says to add a date or a number. |
| 6 | A team member could open New meeting, record and analyse a whole meeting, and only learn at Approve that members cannot save meetings. | 3 | H5, H9 | 3 | **Fixed.** Members and guests see a notice on New meeting and Review naming the workspace and what to do instead; Analyze and Approve are disabled. Managers see where the meeting will be saved. |
| 7 | The tour and the empty Personal workspace did not mention teams or Insights, so new staff had no path to join their team. | 4 | H10, H6 | 2 | **Fixed.** The tour adds Team, Insights and the workspace switcher; an empty Personal dashboard links to "Join it with an invite code". |
| 8 | Task history showed usernames (`siti`) while the rest of the app shows full names. | 3, 6 | H2, H4 | 1 | **Fixed.** History details use display names. |
| 9 | Insights showed "0%" for a department with no tasks, which reads as "nothing done". | 8 | H2 | 2 | **Fixed.** Shows "No tasks yet". |
| 10 | AI capacity advice disappeared whenever the review re-rendered (any edit). | 7 | H1, H6 | 2 | **Fixed.** Advice is kept until the projected load of that department changes. |
| 11 | "Mark done" on an older task from the capacity panel could not be undone. | 7 | H3 | 2 | **Fixed.** Undo in the toast. |
| 12 | Usernames and team names were inserted into HTML without escaping in a few toasts, notices and the error dialog; a username such as `<img onerror=…>` could run script for other team members. | 3, 4 | H5 (security) | 4 | **Fixed.** Escaped everywhere they are shown; registration only accepts `[A-Za-z0-9._-]{3,30}` usernames and full names without `|`, `<`, `>`. |
| 13 | On the review screen the task rows were too narrow at 1280 px once the Owner field was added (four fields squeezed into one line). | 1 | H8 | 1 | **Fixed.** Two columns up to 1500 px. |
| 14 | Saved meetings cannot be edited or deleted (only their tasks). A wrong participant list or minutes paragraph stays forever. | 1 | H3 | 2 | **Deferred.** Needs an edit flow for minutes plus a rule for what happens to the meeting's tasks; out of scope before the deadline. Workaround: export the report and correct it there. |
| 15 | A comment @mention is cleared only when the channel is read, not when the task's comments are opened. | 3 | H1 | 1 | **Deferred.** Needs a per-thread read marker in `team_members.txt`. |
| 16 | The Chrome side-panel extension does not know about workspaces, owners or Insights yet. | 1 | H4 | 2 | **Deferred.** It still saves to the user's default workspace. |
| 17 | The channel and badges poll (every 4 s on the Team page, on focus elsewhere) instead of being pushed. | 3 | H1 | 1 | **Deferred.** Acceptable for a local single-machine deployment. |
| 18 | Error toasts show the Java exception name (e.g. `DepartmentCapacityExceededException`) next to the plain message. | all | H2, H9 | 1 | **Kept on purpose.** The assignment rubric asks that custom exceptions be visible; the plain-language message comes first. |
| 19 | On a phone, the Insights page is wider than the screen (the top bar and the tables push it out), so fixed panels such as Lambtae's chat get wider than the screen there. Found while testing Lambtae on 2026-12-04. | 8 | H8 | 2 | **Fixed.** A screen-reader-only label in the tables escaped their scroll box; the box now contains it (`position: relative`). The phone top bar also overflowed on every page: the AI status shows as a dot there (the words stay in its tooltip and for screen readers). All pages fit at 375 px. |

## Verification

- API: bad username refused; a leaver's open tasks become unassigned with a history entry and
  channel note; task edit (manager allowed, member refused, invalid date refused, history
  written); `meetings/exists` true / false.
- Browser (1280 × 800): review opened from another workspace switches back with the notice and
  "Saving to Ops Squad."; duplicate-title warning; Owner pickers; a reload restores the draft
  with "Your review is back" and no AI call; task panel Edit saves, updates the title and adds
  an Activity entry.
- Console: options 16–19, option 14 shows history.
