---
name: rex-static-go-artifact-audit
description: Read Rex Server API revision history and client action JSON fields from a checksum-verified stripped Linux Go ELF without starting Rex. Use when the Rex audit is static-only or the full disassembler import stalls.
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-16T05:40:03.163Z
  updated: 2026-12-16T05:40:03.163Z
  sessions:
    - 01a27d4c-1199-7128-bbc5-59d3748d9400
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Static Rex Server artifact audit

This is the no-execution supplement to `follow-up-rex-changelog`, not a replacement for an isolated server test. It establishes compiled revision history and request field names, not which fields a negotiated connection receives or what a real client accepts.

## Locate Go functions

- Verify the Linux release tarball against the official channel manifest's SHA-256. Extract the `rex` member to private scratch without running it. Record version, manifest commit and digest.
- Prefer the eval `dsm` namespace for disassembly when ready. For stripped Go 1.27 x86-64, resolve symbols from Go's ELF metadata in eval rather than waiting for full Ghidra auto-analysis. On Rex `.3175` and `.3317`, `.gopclntab` starts `f1 ff ff ff 00 00 01 08`. Decode eight little-endian u64s at offset 8: function count, file count, text-start field, function-name offset, CU offset, file table offset, PC table offset, and function table offset. Function-table entries are `(entryOff u32, funcOff u32)` with the next `entryOff` ending the range. The `_func` record at `functionTableOff + funcOff` repeats `entryOff` at +0 and holds `nameOff` at +4, relative to the function-name table.
- The header's text-start field is **zero** in both builds. The actual Go text base is the u64 at `.go.module + 0xa0` on this layout (validate that `.go.module` points to the expected `.gopclntab` and the resulting addresses are in `.text`). It is `.text` VMA **plus 0x40**, not `.text` VMA. Validate with real function starts and named call targets. Map RIP-relative addresses as `pc + instruction size + displacement`; read through ELF `PT_LOAD` virtual addresses and distinguish file-backed bytes from BSS. Treat offsets as build-layout observations, not promises about future Go versions.

## API revision and history

1. In `internal/cli.renderVersion`, find the `api: revision %d (supports %d to %d)` formatting call and trace its first integer argument. On the tested builds it loads a global filled at initialization; reading the BSS address off disk yields no value.
2. Follow the writer in `sdk/apihistory.init`. The global takes the revision from the last slice entry. In these builds the initializer copies 136-byte records from file-backed static literals into a BSS array; follow each copy's **source**, not its destination. The record's first u32 is its revision. Its text is stored as Go `(pointer, length)` string headers. Use the recorded revision field rather than equating it with a table index.
3. Baseline check: `1.0.2-snapshot.3175` yields 41. The same path in `.3317` yields 47, with descriptions for all six intervening revisions. Compare new entries with fields the consumer actually uses before proposing a higher hello revision.

## Action JSON fields

Trace the CLI command into the actual `client.perform` call, not a similarly named desktop/browser helper. For `rex open`, `internal/cli.(*App).open` calls `chooseOpenForward`, assigns the result to the request struct alongside the URL, marshals it, then performs `client.url.open`. In these builds Go `abi.StructType` has its `(pointer,length,capacity)` fields slice at +56, 24-byte field records, and name/type pointers in the first two words. The ABI name record starts with flags, then a base-128 length and name; flag 0x02 adds another length-prefixed string for the struct tag. For a pointer field, its element type is the pointer at +48. Verify the struct kind (`type[23] & 31 == 25`) and bounds before decoding.

Known validation fixture: both `.3175` and `.3317` marshal `url` and optional `forward` with `port`, `host`, `address`, `pid`. This is a separate hint on a public login URL, not the same path as opening a URL that is itself localhost. On a later audit, recheck the shipped client declaration and receiver before deciding coverage; label the evidence static unless a real exchange was observed.
