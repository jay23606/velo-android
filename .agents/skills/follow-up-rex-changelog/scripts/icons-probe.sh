#!/usr/bin/env bash
# icons-probe.sh: a compare-only run of Velo's Rex program-icon extractor.
#
# Answers "did Rex add program icons since the committed catalog?". W names a clean worktree of
# origin/main (W=~/yhzion/velo-wt/research-main-<date>). Nothing is written into it: every output
# goes to a private scratch directory, which the first line of the log names. For each target the
# extractor runs with --compare against tools/rex-icons/snapshot, the validated pair. An
# unchanged target writes no files.
#
# Needs CPython 3.12 through uv (the interpreter's own venv fails: it has no ensurepip),
# llvm-objdump-21 and MAC, the SSH alias of a Mac with Xcode command-line tools.
set -uo pipefail

W=${W:?set W to a clean worktree of origin/main}
MAC=${MAC:?set MAC to the SSH alias of the Mac}
scratch=$(mktemp -d /tmp/rex-icons-probe-XXXXXXXX)
echo "scratch=$scratch"
cd "$W" || exit 2
echo "worktree HEAD $(git rev-parse HEAD), changed files: $(git status --porcelain | wc -l)"
[ -z "$(git status --porcelain -- tools/rex-icons)" ] || { echo "tools/rex-icons has uncommitted changes" >&2; exit 2; }

uv venv --python 3.12 "$scratch/env" 2>&1 | tail -2
[ -x "$scratch/env/bin/python" ] || { echo "no interpreter in $scratch/env"; exit 3; }
python="$scratch/env/bin/python"
uv pip install --python "$python" --no-build -r tools/rex-icons/extract/requirements.txt 2>&1 | tail -3

for target in installed stable preview snapshot; do
  echo "=== target: $target ($(date -u +%H:%M:%SZ))"
  if [ "$target" = installed ]; then
    "$python" tools/rex-icons/extract/extract.py --host "$MAC" \
      --compare tools/rex-icons/snapshot --out "$scratch/installed"
  else
    "$python" tools/rex-icons/extract/extract.py --host "$MAC" --channel "$target" \
      --compare tools/rex-icons/snapshot --out "$scratch/$target"
  fi
  echo "exit=$?"
done

echo "--- scratch contents"
find "$scratch" -maxdepth 2 -not -path "*/env/*" -not -name env | sort | head -60
echo "worktree after: changed files: $(git status --porcelain | wc -l)"
echo "done $(date -u +%H:%M:%SZ)"
