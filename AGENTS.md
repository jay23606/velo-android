# velo-android agent guide

Rules for every agent session in this repository, whatever tool runs the agent.
They apply to replies, progress reports, review notes and task lists.

## Say it in plain words

- Do not shorten an explanation into a term, an abbreviation or a label. Write
  what happens, in words that make sense to a reader who does not know the term.
- When a term is needed, because it names a file, a symbol, a command or a word of
  a protocol, keep the term and say what it means where it appears.
- Say what was done, what was seen and what it means for the reader.

Not: "r13 lanes green; one survivor at `scope_tapped`."

Instead: "I ran the checks that break one line at a time (round 13). All passed
except one: the test named for the line in `RexBlocks.kt` that marks a page as
replaced when Start is tapped still passes with that line removed."

## Give each task its purpose

- Each task of a task list states the action and the purpose of that action:
  what it is for, or what goes wrong without it.
- Write a task as one short line, in English: the action first, then the
  purpose after "to" or "so". Leave out steps, numbers and history. They belong
  in the report of the work.
- A reader should not need the conversation to know why the task exists.
- A heading that groups tasks does not replace the purpose on each task.

Not: "Run the Zig test suite."

Not: "Run the whole Zig test suite on the final commit with no other build
running (see round 12), because the audio fix touched shared code and the
previous run failed under load."

Instead: "Run the whole Zig test suite on the final commit, to catch breakage
from the last fix."
