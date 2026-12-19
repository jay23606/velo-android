---
name: velo-campaign-parallel-review-precompute
description: "Retired historical note: the 2026-12-09 parallel review precompute experiment is superseded by the workpool review dispatch in reviews/REVIEW-WORKPOOL.md."
x-omp-provenance:
  generator: learn
  created: 2026-12-09T03:34:53.456Z
  updated: 2026-12-09T03:34:53.456Z
  sessions:
    - 01a2580d-31dc-70e0-afcb-d9de7c2cc7ba
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Retired: parallel review precompute (historical note)

This skill is retired. Current campaign review dispatch is owned by `/home/feel_so_good/yhzion/velo-campaign-629/reviews/REVIEW-WORKPOOL.md`, and the reviewer answer format is owned by `/home/feel_so_good/yhzion/velo-campaign-629/reviews/bin/rules.md`.

## Current procedure

- One review is one workpool item in the controller's omp session: dispatch with the prompt from `reviews/bin/mk-prompt.sh` using `agent(prompt, agent="bunker-fast-scout")` (or another pinned reviewer kind), and return the verdict in the item's result. The last line of the review is exactly `판정: 통과` or `판정: 수정 필요`.
- There is no queue file, no flock, no pgrep mutex, no 20 s polling, no `.precomputed-review-*` marker, and no `wf_review.py` precompute patch. Builders must not append to a review queue or run a review; see `/home/feel_so_good/yhzion/velo-campaign-629/open-issues/HANDBOOK.md`.
- Legacy runners and queue scripts (`run-review-opus.sh`, `run-review-bf.sh`, `review-queue.sh`, `queue.txt`, etc.) are preserved only under `reviews/bin/legacy-2026-12-13/` for rollback/reference. Do not use them as current tooling. The current `open-issues/rex-catchup/bin/wf_review.py` still points at the missing `reviews/bin/run-review-opus.sh`, so do not rely on it for new reviews.

## Historical record (HISTORICAL, 2026-12-09)

The precompute experiment ran 4 concurrent Opus reviews of leaves #797–#803 and finished in 26 minutes (12:06–12:32) instead of an estimated 90+ minutes serially. #799 passed with 7 P3 findings; the other 6 needed fixes; P0 count was 0 and the only P1 was in #800. Seven `wf_review.py` calls returned `minutes:0` with `precomputed review used`. Marker files dated 2026-12-09 under `reviews/797`–`reviews/803` are artifacts of that period, not a current mechanism.

For current reviewer and fix-round roles, see `velo-campaign-leaf-readonly-review` and `velo-campaign-review-fix-round`.
