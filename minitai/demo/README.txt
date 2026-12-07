Built-in SAMPLE workspace for "Login as guest".
The Java backend loads these files read-only (FileManager("demo", true)),
so guests can browse example meetings and tasks without changing real data.
Same formats as the main .txt files (see the project README).
Dates are shifted in memory when loaded so the newest sample meeting is always
3 days before today (the board stays realistic: a few overdue, some due soon).
messages.txt holds a sample team channel and task comments, so guests can see
how managers and members talk inside a team (read-only).
tasks.txt column 12 is the task owner (username); T-12 and T-16 are left unassigned on purpose.
task_history.txt holds a sample change history (who created, assigned and finished tasks).
sample_transcript.txt is the example loaded by the capture screen through the Java API.
