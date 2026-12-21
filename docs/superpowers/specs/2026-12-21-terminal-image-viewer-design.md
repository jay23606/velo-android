# Terminal Image Selection and Viewer

Approved by the owner on 2026-12-21 by confirming the final design sheet (Telegram button `시안 확정`; sheet `velo-image-viewer-design-sheet.html`, sha256 `ac0190c1cbe85f048cfb2ab1ca5dd5998123a5c41a75502448d4a7bf45af1031`). Stage: planning approved — this change adds the design document only, no product code.

## Intent

Terminal programs that use the Kitty graphics protocol (omp, codex, claude, agy, opencode, timg, viu, …) draw images directly in the Velo terminal grid. Today an image is only pixels in the grid: a tap on it is either forwarded to the program as a mouse click or does nothing, and there is no way to inspect the image, pan across its details, or move through the images of a block.

This design adds a Velo-only image viewer that opens when a terminal image is tapped or clicked. It lives strictly inside Velo's native core and Compose layer: the Rex server API, block protocol and session wire stay untouched. The feature is a **viewer**: fit to screen, zoom to 1:1 source pixels, pan, filmstrip, swipe navigation. Saving and sharing are deferred.

## Goals

- Tap/click on any image rendered from the pane's Kitty graphics storage opens the viewer at that image, even in mouse-reporting programs.
- A long-press / secondary-click menu offers `View image` as its first item, alongside the existing text actions.
- The viewer shows the block's live image list as a filmstrip: top counter `k / N` and close, fitted image, prev/next arrow buttons, always-visible bottom filmstrip (50×50dp thumbs, current thumb highlighted).
- Viewer gestures: pinch zoom from fit to the 1:1 upper bound, double-tap toggle fit ↔ 1:1, one-finger drag pans while zoomed, horizontal swipe at fit moves prev/next, downward swipe at fit closes; back and X also close. Arrow keys, filmstrip taps and arrow buttons always move.
- Ordering and grouping: fixed placements sort by stable document row; placeholder placements (no location in the storage API) anchor at the document row where they were first seen, ties broken by first-seen time; placements sharing `(image id, generation)` collapse into one entry.
- Live storage only: no Velo-side copies while browsing. omp's default 8-image budget is the list length; images deleted by the program leave the list immediately.
- Non-invasive architecture: libghostty-vt 1.1.0 public C API only; no Rex server changes; no changes to how panes render.

## Non-goals

- Saving, sharing or exporting images (next stage).
- iTerm2 inline images (OSC 1337 `File=`), Sixel, or Kitty file / temp-file / shared-memory transmissions (Velo does not render them today; see Measured Grounding).
- Changing the Kitty graphics protocol or adding a setting that changes tap behavior.
- Captions or titles in the viewer (the Kitty protocol carries none).
- Thumbnail grid screen, rotation, metadata panel, image editing.

## Anti-goals

- Touching the Rex server API, the block wire, or any other Rex client.
- Copying every image Velo sees into an in-memory cache (rejected: Decision D2).
- Intercepting taps outside image rectangles, or changing link precedence.
- Forking or patching libghostty-vt.
- Blocking the render/UI thread with full-resolution pixel copies or downsampling.

## Measured Grounding

Host probe: one-off Zig test built against the exact pinned libghostty-vt 1.1.0 tarball/hash (`native/build.zig.zon:5–7`), linked like `native/build.zig`, built and run on the workstation on 2026-12-21. Terminals were 40×10 cells at 10×20px cells unless stated. This section is the source of all numbers below.

### libghostty-vt 1.1.0 host probe

| Check | Observed |
|---|---|
| codex-style fixed placement (`a=T,t=d,f=32,c=7,r=2`, no id) | Auto id `2147483647`, gen 1. Render list: kind 2, col 0 row 0, 7×2 cells, 70×40px, source 64×32. Storage `placement_render_info`: visible, 7×2 cells. `placement_rect` + `point_from_grid_ref(SCREEN)` → doc row 2 col 0 (stable across scrolling). Pixels: 64×32 RGBA, 8192 bytes, channel difference 0 vs source. |
| omp Unicode placeholders (`a=t`, then `a=p,U=1,i=9,p=1,c=10,r=2`, two cursor rows of U+10EEEE placeholders) | Render list reports two virtual runs (kind 0): col 0 row 3 and row 4, 10×1 cells, source y 0 and 20. Tap inside either run hits image 9; col 10 misses. Storage placement is virtual: `viewport_visible=false`, col 0 row 0, no `placement_rect`. Pixels 100×40, 16000 bytes, diff 0. |
| omp per-row placements (`a=p,C=1,x/y/w/h` × 2, same id 11) | Render list: two kind-2 placements (rows 5 and 6), both id 11 → one image. Storage has two placements; `placement_rect` doc rows 7 and 8. Pixels 64×40, diff 0. |
| History scroll (11 more lines; scrollbar total 23 offset 13 len 10) | Render list has 0 images. Storage still has 4 placements (fixed placements at viewport row −11/−6/−5; `placement_rect` stays doc rows 2, 7, 8). Pixels still available. |
| Partial scroll (scrollbar offset 3) | Fixed image reports row −1 (partly visible); taps on its visible row hit, row below misses. |
| `a=d,d=I,i=<id>` (omp eviction) | Placement and image gone from storage; `image_get` finds nothing. |
| `a=T,t=f,f=100;<path>` (file transmission; claude/opencode mode) | Ignored: render list and storage unchanged (Velo's pane sets no file medium). |
| `ESC[3J` (erase scrollback) | Fixed placements removed from storage (4 → 1 placement). The virtual placement stays in storage but has no cells: render list 0, storage reports 1 virtual placement, `viewport_visible=false`, no `placement_rect`; pixels remain. |
| `ESC c` (full reset) | Storage generation 0, 0 placements, pixels gone. |
| Oversize placements (15 rows on a 10-row screen from row 0; 50 cells wide on a 40-cell screen) | Render list gives 7×15 cells at row 0 and 50×1 cells at row 1; pixels complete (64×300 = 76,800 bytes; 500×20 = 40,000 bytes; diff 0). Clipping is the renderer's job. |

### Program behaviour (installed binaries, 2026-12-21)

- **omp**: keeps the newest 8 images by default; evicts oldest with `a=d,d=I,i=<id>`; sends `a=d,d=A` on clear. `TERM_PROGRAM` profile chooses the strategy: for `omp`/`rex` it shows via `a=p,U=1` placeholders (falling back to `C=1` per-row placements above 297 placeholder cells), transmits `a=t,f=100,q=2,i=,m=` chunks, and uses `a=T,t=f` only when terminal query probing succeeds. This session's environment has `TERM_PROGRAM=rex`.
- **codex 0.179.0**: `a=T,t=d,f=32/24/100` one-shot placements with auto id, `a=p,i=,c=,r=,C=1`, `a=d,d=I,i=`.
- **claude 2.1.353**: `a=T,t=d,f=100`, `a=T,t=f`, `a=p,U=1`, `a=d,d=I,i=`.
- **agy**: `a=t,f=100,i=,m=` + `a=p,U=1`.
- **opencode (OpenTUI)**: `a=t,f=100/32/24`, `a=T,t=d,f=100`, `a=p,i=,c=,r=,x=,y=,w=,h=,C=1`.
- **timg**, **viu**: Kitty output.

### Velo today (code facts)

- Panes write terminal bytes straight into libghostty-vt (`native/src/term/Pane.zig:1002–1007`); the terminal is created with no IO callbacks (`native/src/term/Pane.zig:887–891`), so Kitty query responses never reach programs (file, temp-file and shared-memory media stay disabled).
- The render loop already consumes the render-state image list every frame: `placeImages` (`native/src/term/Renderer.zig:1871–1881`) reads `IMAGE_ID`, `GENERATION`, `LAYER`, `VIEWPORT_COL/ROW`, `GRID_COLS/ROWS`, `CELL_OFFSET_X/Y`, `SOURCE_X/Y/W/H` (`native/src/term/Renderer.zig:1822–1834`). `cut()` (`native/src/term/Renderer.zig:1203`) clips image quads like any quad.
- Tap and link routing: `pressLink` (`app/src/main/java/io/github/yhzion/velo/ui/TerminalViews.kt:473–479`) caches the link at the press point; `tapped` (`TerminalViews.kt:506–536`) cancels the tap sequence and opens the link, in mouse-reporting programs too (comment at `TerminalViews.kt:516–518`). Pointer press routes to link or selection at `TerminalViews.kt:636–652`; the secondary button opens the text menu at the pointer via `pointerMenu` (`TerminalViews.kt:624–634`); long press starts word selection (`TerminalViews.kt:594`).
- Context menu items and labels live in `app/src/main/java/io/github/yhzion/velo/ui/PaneSelection.kt:137` (`menu`) and `PaneSelection.kt:265–277` (items such as `Open link`, `Copy`, `Paste`, `Copy link`, `Select all`).
- Cell hit conversion uses the origin and cell metrics of `Pane.mouseCell` (`native/src/term/Pane.zig:3062`); links use `Pane.linkAt` (`native/src/term/Pane.zig:2888`); selection bounds use `selectionBounds` (`native/src/term/Pane.zig:2363`).
- PNG decode limits already exist in the native core: axis ≤ 10,000 and RGBA ≤ 64 MiB (`native/src/sys/png.zig:43–47`).

## Approved Decisions

| ID | Topic | Decision (owner-approved, 2026-12-21) |
|---|---|---|
| **D1** | Entry gesture | Tap and left click on an image open the viewer; links win when both overlap; mouse-reporting programs do not receive the click; long-press and secondary-click menus carry `View image` as their first item. |
| **D2** | List retention | Live Kitty storage of the block only. No Velo-side pixel cache; omp's default 8 images define the typical list. Program deletions remove entries immediately. |
| **D3** | Ordering and grouping | Fixed placements sort by document row (including scrollback); placeholder placements anchor at their first-seen document row, tie-break first-seen order; placements sharing `(image id, generation)` are one image. |
| **D4** | Viewer layout | Top: `k / N` and close X (zoom chip while zoomed). Center: fitted image with prev/next arrow buttons. Bottom: filmstrip always visible, current thumbnail highlighted. |
| **D5** | Gestures | At fit: horizontal swipe ≥ 48dp (horizontal dominant) = prev/next; downward swipe ≥ 60dp (vertical dominant) = close. Zoomed: one-finger drag pans. Navigation also via filmstrip, arrow buttons and keyboard ←/→. Close via back, X, downward swipe. Moving resets zoom to fit. |
| **D6** | Zoom and large images | Start at fit; zoom up to the 1:1 source-pixel upper bound (1 source pixel = 1 physical screen pixel; 0.381 dp/px at 420 dpi). If fit is already larger than 1:1, the zoom cap equals fit. Images over 4096px on either axis or ~32 MiB RGBA are downsampled for display. Pixel copy and downsampling happen off the UI/render thread. |
| **D7** | Scope | Viewing only (zoom, pan, navigation, filmstrip). Save and share are explicitly deferred. |

### Follow-up decisions (2026-12-22: picture storage and screen size)

| Topic | Decision | Why |
|---|---|---|
| Picture storage limit | 64 MiB per pane, set when the terminal is created and on snapshot restores (`Pane.image_storage_limit`; `GHOSTTY_TERMINAL_OPT_KITTY_IMAGE_STORAGE_LIMIT`, `GHOSTTY_SNAPSHOT_DECODER_OPT_KITTY_IMAGE_STORAGE_LIMIT`). | The library default is 10 MB (10,000,000 bytes). omp sends pictures up to 1568 px on a side (6.6 MB decoded at 3:2) and keeps eight live (`tui.maxInlineImages`), so each new picture evicted earlier ones. 64 MiB holds all eight (52 MB at most, square), and bigger pictures from other programs (up to 64 MiB RGBA) now show at all. |
| Screen thumbnail (shrink in memory) | Rejected. The terminal stores the pixels as sent; the viewer shows them, downsampled only to the D6 display caps. | Placements name their source rect in the sent picture's pixels: omp draws a picture as one-row strips (`x`, `y`, `w`, `h` of the sent PNG, `c=cols`, `r=1`) and the library clips the rect to the stored image's size (`zig-pkg/ghostty-*/src/terminal/kitty/graphics_storage.zig:2054-2064`); a 1568 px picture stored at 1280 px would show the wrong rows and lose the bottom. A placement without `c`/`r` would shrink too (`graphics_unicode.zig:288-291`). |
| Original on disk | Not built. With the pixels stored as sent, the storage already holds the original for the viewer. | Follows from the rejected shrink. |
| Width on screen | The cell block is the program's: omp reserves `min(terminal columns, tui.maxInlineImageColumns = 100)` columns and `min(tui.maxInlineImageRows = 20, 60% of terminal rows)` rows, at natural size when that fits. Velo draws only inside the block; wider would cover the rows below. | A tall pane reaches full width with omp's `tui.maxInlineImageRows: 0` (60% of the pane height). A short wide pane has too few rows for the picture's aspect ratio. No Velo-side change. |

## Design

### 1. Image model and list (native)

Per pane, the native core exposes an ordered **image list** and per-image metadata derived from the live Kitty storage through the public C API:

- Storage handle: `ghostty_terminal_get(terminal, GHOSTTY_TERMINAL_DATA_KITTY_GRAPHICS, &kg)`.
- Iterate placements: `ghostty_kitty_graphics_placement_iterator_new` + `ghostty_kitty_graphics_get(kg, GHOSTTY_KITTY_GRAPHICS_DATA_PLACEMENT_ITERATOR, &iter)` + `ghostty_kitty_graphics_placement_next`.
- Per placement: `placement_get(IMAGE_ID, PLACEMENT_ID, IS_VIRTUAL)`; `ghostty_kitty_graphics_placement_render_info(iter, image, terminal, &info)` for grid size, source rect and viewport visibility; `ghostty_kitty_graphics_placement_rect(iter, image, terminal, &selection)` plus `ghostty_terminal_point_from_grid_ref(terminal, &selection.start, GHOSTTY_POINT_TAG_SCREEN, &point)` for the stable document position of fixed placements (probe: doc rows 2, 7, 8 unchanged across scroll).
- Pixels: `ghostty_kitty_graphics_image(kg, id)` and `ghostty_kitty_graphics_image_get(image, PIXELS | WIDTH | HEIGHT | FORMAT | GENERATION, &out)`. Pixels are returned as the storage holds them (format 1 = RGBA in the probe). The viewer copies them before returning from the call, because the storage can prune on the next write.

List construction (per block):

1. **Entry key:** `(image id, generation)`.
2. **Fixed placements (non-virtual):** include while the storage holds them and `placement_rect` yields a valid document position. Sort key = document row ascending, then column. Partially scrolled placements keep their document row.
3. **Virtual placements (Unicode placeholders):** the storage gives no position (`viewport_visible=false`, no `placement_rect`). While the render-state image list reports at least one virtual run for the placement, record the **first-seen document row** = current scrollback offset + viewport row of the run, plus a first-seen sequence. Include only while at least one virtual run is reported. This excludes the invisible ghost left in storage after `ESC[3J]` (probe: 1 virtual placement, 0 runs).
4. Merge placements by entry key. The merged entry uses its earliest (document row, first-seen sequence) sort key, so one image sits at its earliest position. `generation` keeps a deleted-and-reused id a new entry.
5. The list mutates as storage mutates: deletion removes an entry; a new placement reuses a key only when the generation matches. Expose a generation counter so the app can cheaply notice unchanged lists.

Alternate screen: Kitty storage belongs to each screen. While the alternate screen is active, the list is that screen's storage (like the renderer); on leaving it, the main screen's storage list returns.

### 2. Hit testing

- Hit testing uses the **same frame snapshot the renderer drew**, not a fresh query: while `placeImages` iterates the render-state image list, the native core records per-pane visible image rectangles in cell space: the cell rect `(col, row, grid cols, grid rows)` of each render-state entry for that frame, including negative `row` for partially visible fixed placements. Virtual placeholder runs report the same fields per row (probe: rows 3 and 4 for a two-row placeholder).
- A tap maps device coordinates to a cell with the origin and cell metrics of `Pane.mouseCell` (`native/src/term/Pane.zig:3062`), clipped to the screen grid (row, col ≥ 0 and inside cols/rows; row −1 is not tappable, row 0 of a 2-row image is).
- Overlapping placements: the placement drawn later in the render-state iteration wins; the above-text layer beats below-text. This matches what the user sees.
- On hit, the cell maps to the frame record's entry key `(image id, generation)`.
- If the pane has no frame record yet (hidden pane), treat as a miss.

### 3. Input, links, mouse reporting, menus (app)

Extend the existing terminal input path instead of adding a new gesture detector:

- On press (`TerminalViews.kt:473` `pressLink` and `TerminalViews.kt:636` `pointerPress`, touch and pointer): check the link first (`Pane.linkAt`), then the image hit. Store the pressed image entry (key, screen rect) beside `pressedLink`. When the finger moves past the existing tap slop (`offTap` / `movedOff`, `TerminalViews.kt:495–515`), drop the pressed image so scrolling and dragging behave as today.
- On tap (`TerminalViews.kt:506–536` `tapped`): the link check stays first; if there is no link and a pressed image exists, cancel the tap sequence (`taps?.cancel()`), do not focus the pane or raise the keyboard (same as links), and request the viewer for the entry key. The program does not receive the click, matching the existing link rule (`TerminalViews.kt:516–518`).
- Taps outside any image stay exactly as today (program click in mouse mode, focus/keyboard otherwise).
- Long press (`TerminalViews.kt:594` `onLongPress`): before starting word selection, check the frame hit at the press point. If it is an image and no selection is active: haptic feedback, then open the text tools menu at the pointer (reusing `PaneSelection.menu`, `PaneSelection.kt:137`) without starting a word selection. The menu gains one item, **`View image`**, added first with `SHOW_AS_ACTION_ALWAYS` (`R.id.view_terminal_image`). Selecting it requests the viewer for the pressed image and closes the tools. Existing items and visibility rules are unchanged.
- Secondary click (`TerminalViews.kt:624` `pointerMenu`): same as long press — the menu opens at the pointer and starts with `View image` when an image was hit; otherwise it is today's menu.
- Double/triple tap counting: a tap consumed by an image cancels `taps` like a link tap; the next tap starts a fresh count.
- A viewer request for an entry that is no longer in the list (the program deleted it between frame and tap) is ignored: no viewer, no crash; the tap behaves like a non-image tap.

### 4. Viewer UI (Compose overlay above the terminal pane)

Opened as a full-screen Compose layer over the workspace (above the pane; does not change the pane's terminal state, cursor, scroll position or IME). Layout constants in dp:

| Element | Spec |
|---|---|
| Top bar | Counter `k / N` at start inset 22, baseline 41 (16sp, weight 600). While zoomed, a glass chip follows the counter: `1:1 · 2.3×` at max zoom, else `2.3×` (12sp, height 26, radius 13, `glass` fill, `glassEdge` stroke). Close X: 40dp glass circle, start 34dp from the end, touch target 48×48dp. |
| Image viewport | Between the top bar (66dp) and filmstrip zone (104dp). Fit scale = min((width − 28)/srcW, (viewportH − 28)/srcH), centered, 10dp rounded corners. Zoomed: clipped to the viewport rect. |
| Arrow buttons | 40dp glass circles (48dp touch targets) at viewport vertical center, 28dp from each edge; chevrons are 2.2dp strokes. Disabled at the first/last entry at 32% opacity. |
| Filmstrip | Always visible, 104dp zone with a bottom fade gradient. Thumbs 50×50dp, 7dp gaps, centered row; the current thumb has a 2.6dp `accent` border (radius 11) at 100% opacity, others 50%. Visible count = floor((width − 24 + 7) / 57), capped at N (412dp → 6, 555dp → 8, 1088dp → 8 for an 8-image list); the window keeps the current thumb centered. Tap selects that entry. |
| Loading | While pixels are being copied or downsampled, show the fit-area placeholder with a progress indicator; controls remain responsive. |
| Failure | If the entry vanished before its pixels were copied, close the viewer back to the terminal (no error dialog). |

Viewer state:

- `entries: List<EntryKey>`, `currentIndex`, `zoom` (fit = 1.0, max = 1:1 bound), `pan` (dp), `bitmap` (current image after copy/downsample).
- Opening copies the displayed image's pixels into an immutable bitmap (downsampled per D6) and holds it. Navigating resets zoom to fit and pan to 0, then loads the target entry.
- If the program deletes entries while the viewer is open: the key snapshot stays; navigating to a missing key drops it from the snapshot and moves to the nearest surviving neighbor; if the current image's key disappears, its bitmap stays until the user leaves it. When the snapshot becomes empty, close the viewer.
- Zoom upper bound per entry: `maxScale = max(fitScale, 1 / density)` in dp per source pixel (density 2.625 at 420 dpi → 0.381 dp/px); `maxZoomFactor = maxScale / fitScale`. Double-tap toggles fit ↔ `maxZoomFactor`, keeping the tapped point fixed when possible (`pan = −(tap − center) × (factor − 1)`, clamped). If `maxZoomFactor ≤ 1.03`, double-tap does nothing (the image already shows at or above 1:1).
- Pan clamp: `|pan.x| ≤ max(0, (scaledWidth − viewportWidth)/2)`, same for y. No over-scroll.
- Gestures: at fit, a horizontal drag ≥ 48dp with |dx| > 1.4|dy| moves −1/+1 for left/right swipe; a downward drag ≥ 60dp with dy > 1.4|dx| closes; anything else returns to rest. While zoomed, one-finger drags pan (no page swipe). Pinch zooms within [1, maxZoomFactor] around the pinch centroid; release clamps to the limits. Back and X close. Keyboard ←/→ move, `+`/`-` zoom, Esc closes (hardware keyboard).
- Accessibility: close, previous, next, filmstrip thumbnails and the image position ("이미지 3 / 8" per app language) are exposed as accessible labels; focus order top bar → arrows → filmstrip. No alt text is possible from the protocol.

### 5. Large images and memory

- Copying and downsampling run on a background dispatcher; the viewer shows its loading state until the bitmap is ready.
- Display caps: longest axis ≤ 4096px and RGBA bytes ≤ 32 MiB (`width × height × 4`), preserving aspect ratio; downscale to the largest size that satisfies both. Both are below the existing PNG decoder limits (10,000px axis, 64 MiB, `native/src/sys/png.zig:43–47`).
- Only the currently displayed image's display bitmap is retained by the viewer (≤ 32 MiB); it is released when replaced or when the viewer closes. The native pixel copy buffer is transient per load.
- Filmstrip thumbnails use a small bounded thumbnail cache per entry key (e.g. ≤ 256px longest axis), evicted with the entry; never full-size bitmaps.
- Storage: 64 MiB of decoded pictures per pane (see Follow-up decisions); pixels are stored as sent, never shrunk at decode.

### 6. Non-invasive architecture

| Layer | Change |
|---|---|
| Rex server / protocol | None. Images already arrive in the terminal byte stream. No new block type, no API, no wire change. |
| libghostty-vt | None. Uses the pinned 1.1.0 public C API (`native/build.zig.zon:5–7`). |
| Native core (Zig) | New read-only queries on the `Pane` / `VeloCore` JNI surface: (1) image list snapshot (entry key, generation, source dimensions, sort key, first-seen row); (2) frame hit records (image cell rects captured in `placeImages`, `native/src/term/Renderer.zig:1871`); (3) copy pixels for an entry key into an app buffer with size and format; (4) list generation counter for cheap invalidation. No renderer behavior changes. |
| Android app (Kotlin/Compose) | Input hooks in `TerminalViews.kt` (`:473`, `:506`, `:594`, `:624`, `:636`); the menu item in `PaneSelection.kt:137` and `:265–277` plus `ids.xml`; a new viewer overlay composable with its state holder; pixel copy on a background dispatcher; bitmap wrapper. |
| Other programs | Every Kitty graphics emitter in Velo's renderer shares the same path; no program-specific code. |

Out of scope today and unchanged: iTerm2 inline images, Sixel, Kitty `t=f`/`t=t`/`t=s` media (no IO callbacks on the terminal, `native/src/term/Pane.zig:891`).

### 7. Constants (dp unless noted)

- Top bar height 66; filmstrip zone 104; thumb 50×50, gap 7, corner radius 9, current ring 2.6 (radius 11); close and arrow glass circles 40dp visual (48dp touch).
- Fit padding 14; fit corner radius 10; zoom chip height 26, radius 13.
- Swipe thresholds: horizontal 48 with ratio > 1.4; downward close 60 with ratio > 1.4.
- 1:1 upper bound: `1 / density` dp per source pixel (0.381 at 420 dpi); double-tap no-zoom threshold `maxZoomFactor ≤ 1.03`.
- Display caps: 4096px longest axis, 32 MiB RGBA.

## Constraints

- Work inside the existing input pipeline: no second gesture detector duplicating touch slop, double-tap and drag handling (`TerminalViews.kt` finger/taps state).
- Opening or closing the viewer must not mutate terminal view state (scroll position, cursor, IME, focus stay as they were).
- Native list queries are computed lazily on request and cached by list generation, not per frame; the renderer's frame path stays allocation-free.
- Pixel copies never run on the render thread.
- No new permissions, no storage writes, no network.
- Wording: existing custom menu labels are English (`Open link`, `Copy path`); the new item is `View image`.

## Delivery

Suggested slices (each carries its own verification; no code in this change):

1. **Native image queries + list model** — list snapshot, document-row ordering, first-seen anchor for virtual placements, generation counter; tests against the pinned libghostty-vt on the host (the probe harness from this design can be adapted).
2. **Frame hit records + hit API** — capture image rects during `placeImages`, expose cell hit lookup; tests for fixed, placeholder, partially visible and overlapping placements.
3. **Input + menu** — press/tap image routing after links, menu `View image`, secondary click; Robolectric/Compose gesture tests plus existing link and mouse-mode regression tests.
4. **Viewer overlay** — state machine, layout, fit/zoom/pan math, filmstrip, gestures, accessibility labels; Compose tests and render captures at 412/555/1088dp.
5. **Pixel copy and downsampling** — JNI copy/downsample, 4096px / 32 MiB caps, deletion-during-view; unit tests and a device check.

## Testing

- **Native unit / host probe** (slices 1–2): construct terminals with the probe's byte sequences (codex-style fixed, omp placeholders two rows, per-row `C=1`, history scroll, partial scroll, delete, `ESC[3J]`, `ESC c`, oversized placements) and assert list ordering, grouping, hit results and pixel bytes.
- **Non-vacuity checks** for list rules: removing the first-seen anchor or grouping must fail a test (rows shift, duplicates appear).
- **Input tests** (slice 3): tap on image opens viewer and sends no mouse report; link over image opens link; tap outside image unchanged; long-press on image starts no selection and shows `View image`; drag past slop does not open.
- **Viewer tests** (slice 4): fit/zoom upper bound math across widths 412/555/1088 and image shapes (landscape, portrait, square, oversized); swipe thresholds and dominant-axis rules; zoomed drag pans only; navigation resets zoom; deletion during view; missing entry closes.
- **Device checks** (open): omp on a real device takes the placeholder path and its images hit/open; frame timing while copying 32 MiB images; TalkBack traversal.

## Left to the builder / open verification

- Confirm on a real Velo device that omp renders via Unicode placeholders (this session's env has `TERM_PROGRAM=rex`; module code suggests placeholders; device not yet checked).
- Confirm the semantics of `ghostty_terminal_point_from_grid_ref(..., GHOSTTY_POINT_TAG_SCREEN)` yield the absolute document row across page growth and scrollback eviction (the probe observed stable rows across scroll; eviction was not probed). If not, derive the document row from the scrollbar offset + `placement_render_info.viewport_row`.
- Measure real-device pixel copy and downsampling cost for 32 MiB images and pick threading/caching thresholds accordingly.
- Decide whether filmstrip thumbnails use on-demand native copies or a bounded app-side cache (keep one convention).
- Hidden panes have no frame hit record; decide between a fresh render-state update and treating them as misses.
