---
name: velo-android-deadcode-lane-census
description: "Use when auditing velo-android (or a similar Kotlin/Compose repo) for dead declarations: git-tracked token/reachability scans, member-usage checks, and the worktree/test-name/parser traps that produce false findings."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-13T03:26:47.907Z
  updated: 2026-12-13T03:26:47.907Z
  sessions:
    - c004762e-1f32-4174-9d2c-0c338cf55f68
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# velo-android dead-code lane census

Read-only symbol census for a bounded file set (a lane). Output: candidates with "definition exists, zero semantic references" plus the searches that prove it. This skill owns the Velo lane specifics. For the generic declaration/token/reachability method, see the global managed skills `kotlin-dead-code-census-token-index`, `kotlin-dead-declaration-census`, `zig-dead-code-census`, and `zig-deadcode-census-attribution`; for the cross-language exported-symbol boundary use `velo-android-jni-boundary-census`.

## Baseline first

1. Record `git rev-parse HEAD`. If HEAD moves mid-audit, check `git diff --name-only <brief-head>..HEAD -- <lane files>`; if empty, the lane verdict still holds.
2. Scope every search with `git ls-files` (or `git grep HEAD`). NEVER `rg` the working directory:
   - `~/yhzion/velo-wt/` (or any `velo-wt/` directory) holds other sessions' worktrees at detached HEADs and doubles counts.
   - untracked `reports/`, `research_notes/`, `dev/` pollute matches.
3. Stay read-only: write scans and reports under `/tmp/<audit>/`, never touch the repo.

## Pass 1 — declarations

- Top level: lines at column 0 matching `(mods) (fun|val|var|class|object|interface|typealias) Name`; extension form `fun Receiver.name`.
- Class members: recursively scan class/object/interface blocks; members at `class_indent + 4`. Include `companion object` members.
- Skip `override` for candidates, but still inspect interface declarations (an uncalled interface member is dead even with implementations).

## Pass 2 — references

- A token index per tracked `.kt` file (identifier regex) is enough for zero-reference checks and far faster than one `rg` per symbol.
- For reachability, partition each lane file by top-level declaration starts (range = declaration start to next declaration start). This avoids multi-line-signature truncation that a naive brace matcher causes.
- Roots: the symbol name appears in **code** of a non-lane production file. Strip comments and string literals, but keep `$name` and `${...}` template references; otherwise `"$Constant"` usages look dead.
- Edges: block tokens → any lane declaration with that name. BFS from roots. Unreachable blocks are dead chains.
- For members, require all three of: zero same-class-block uses, zero qualified `.name` uses, zero `::name` method references. `bare_other` > 0 is usually a same-named parameter or argument elsewhere; inspect it, do not auto-accept.

## Known traps (all measured)

- Worktrees: other worktrees under `~/yhzion/velo-wt/` (for example `research-main-*`) duplicate symbols; always exclude them by using `git ls-files` / `git grep HEAD`.
- Class body brace matching: a constructor default lambda `= { ... }` inside the parameter list looks like a body opener and truncates the class range. Count braces only at paren depth 0.
- String templates: `$name` inside a string is a real reference; `${expr}` too. Strip literal text but re-inject these before removing quotes.
- Test name collisions: tests often define a **local function with the same name** as a production member. Current example: `app/src/test/java/io/github/yhzion/velo/ui/OverviewGlobalGridTest.kt:181` defines `private fun headerTop(session: Int) = checkNotNull(gridHeaderTop(...))`. `rg` shows it, but it is not a reference to a production `HeaderTop`. State this explicitly in the report or the controller will reject a valid candidate.
- Enums with dynamic lookup (`ofCode`, `ofName`, `parse`, `ofSetting`, `value: String` fields, `entries` iteration) are alive even when entry names appear nowhere.
- Local-variable shadowing: a dead member whose name is reused as a local inside another method of the same class is missed by name-based `same` counting — note it as a limitation.
- `while (true)` is normal; only `if (true|false)` / `when (true|false)` are dead-branch signals.
- Check `minSdk` before calling `Build.VERSION.SDK_INT` gates dead. Here `minSdk = 30` (`app/build.gradle.kts`), so `>=31/33/34` and `<31` are all live.

## Per-candidate evidence (report column)

Run at least: (1) `git grep -n '\bName\b' HEAD`; (2) `git grep -nE '\.\s*Name|::\s*Name' HEAD`; (3) XML/JSON/MD grep; (4) `Class.forName|::class.members|declaredMember|kotlin.reflect`; (5) subclass/override check. Report exact hit counts and classify each hit (definition, unrelated same-named parameter, test-local namesake).

## HISTORICAL validated outcome (2026-12-13, lane-02)

On 2026-12-13 across 73 files / 1,267 top-level blocks / 1,639 members, `KeyBarCells.barSize` and `GridMeasures.headerTop` were the only dead members; `headerTop` was superseded by `gridHeaderTop` (at that time `OverviewMotion.kt:669`, now `OverviewMotion.kt:666`). Both dead members have since been removed from production code; the old anchors (then `KeyBar.kt:795`, `OverviewMotion.kt:528`) have drifted and must not be reused as current line locks. `GridMeasures` now starts at `OverviewMotion.kt:464`.
