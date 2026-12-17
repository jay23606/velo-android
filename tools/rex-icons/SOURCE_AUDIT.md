# Program icon source review

Reviewed 2026-12-15 for [#1028](https://github.com/yhzion/velo-android/issues/1028).
[shapes.json](shapes.json) records the source decision for each glyph in builds 2412 and 2417.
The 172 definitions agree on their IDs. The remaining ID, `placeholder`, has only an asset name.
No Rex artwork is used. This review covers sources and permissions. It grants no drawing approvals.

| Source | IDs | Result |
| --- | ---: | --- |
| First-party SVG | 83 | Pinned to the publisher's original bytes, including exact members of publisher ZIPs |
| First-party PNG | 4 | `clang`, `k9s`, `nushell`, `yazi`. Each entry explains the SVG limitation. |
| Program with an independent drawing | 71 | Decisions below |
| Generic or asset-only kind | 15 | `aside`, `browser`, `caffeinate`, `gitchanges`, `inspector`, `log`, `minimal`, `pack`, `placeholder`, `shell-container`, `shell-curl`, `shell-manual`, `sleep`, `terminal`, `top` |
| Total | 173 | 87 publisher marks and 86 Velo drawings. |

The map gives the work title, author, program page, file and license links, required notices,
changes, display limits and available variants for every selected mark. The 165 source references
resolve to 140 different file digests. A single file can define several appearances.
All 131 distinct artwork URLs matched their pinned SHA-256 digests. One host verified
130 downloads. After a timeout, a second host retrieved the [GNU SVG](https://www.gnu.org/graphics/heckert_gnu.svg)
from the same URL and matched `7c299c0c4ca04f9a53e62bee5e6a0dce3dba89ef44de605bf4e954d34de5ca10`.
Check the original file hash before conversion and the archive hash before reading any member.

[Velo is noncommercial](../../README.md#acknowledgements). Artwork retains its own terms independently
of Velo's MIT license. Recheck the grants before commercial use, particularly for Julia, Typst,
Vercel, Turborepo, Vite and Vite+. Where needed, replace the mark or obtain permission.
Ship the recorded credits and applicable license texts with the assets through `NOTICE` and
Settings > General > About > Open source licenses. An attribution cannot replace an additional required grant.

## Approved presentation

The owner [approved sheet 03](https://github.com/yhzion/velo-android/issues/1028#issuecomment-7747915417).
The first two sheets confer no approval. The six controls retain the same original sources.
A dark Jupyter card uses the publisher's orange mark with white dots. Cua uses its white
mark on teal. Git uses white on red and Zig uses gold on charcoal. Keep the original blue
and green Neovim paths on a dark card. In monochrome use the same three paths with
neutral fills. The PHP treatment displays the three letter paths alone, with a single fill.
Include the changes in the offline credits. Retain the original masters and the terms on
the PHP adaptation. No letter outline, bitmap or new logo was traced.

At Medium, fit the complete SVG viewports to these widths, in dp. Centre the visible marks.
PHP is wide and the height follows its original aspect ratio. Base card measurements in
[EXTRACTION.md](EXTRACTION.md) are independent of these optical adjustments.

| ID | Caption | Sidebar | ID | Caption | Sidebar |
| --- | ---: | ---: | --- | ---: | ---: |
| `cua` | 13.85 | 22.65 | `jupyter` | 12.25 | 20.2 |
| `neovim` | 10.35 | 16.85 | `git` | 10.1 | 16.8 |
| `zig` | 10.7 | 17.1 | `php` | 16.7 | 27.6 |
| `terminal` | 9.6 | 16.3 | `log` | 9.4 | 15.9 |
| `shell-container` | 9.15 | 15.6 | `browser` | 9.75 | 15.9 |
| `rex` | 9.35 | 15.65 | `nano` | 9.3 | 15.7 |
| `dbcli` | 9.45 | 15.65 | `opscope` | 10.7 | 17.3 |

The final [batch B sheet](https://github.com/yhzion/velo-android/issues/1031#issuecomment-7748834608)
refines the original table. Use a 10.3 dp caption for `opscope` and centre the `rex` and `nano`
marks 0.2 dp lower. The sheet paths remain unchanged.

The [sheet receipt and measurements](https://github.com/yhzion/velo-android/issues/1028#issuecomment-7747885212)
cover 14 IDs. All 448 monochrome browser tiles were neutral. Check Android output
separately, including alignment and visible detail. In colour mode adjust the supporting
surface to avoid dark figures on saturated cards. Never change a restricted mark to make it fit.

## Drawing batches

The three batches below now have recorded decisions. The generator verifies the hash of each
drawing and the complete set of decision records for its batch. Use a monogram for any future
planned drawing until it passes the same checks.

- #1029 covers the 15 generic and asset-only IDs in the table above.
- Of the other 71 IDs in ASCII order, #1030 covers the first 36, `amp` through
  `maki`. #1031 covers the remaining 35, `meta` through `zed-delta`.

Recheck each batch against the map before drawing. Skip any ID that has gained an eligible
publisher mark and record the reason. Review each original alongside the fixed controls
and check for confusion across the full set. Use the #1016 drawing and consistency rules.
The owner [delegated the remaining decisions](https://github.com/yhzion/velo-android/issues/1011#issuecomment-7747935733).
Each batch records a controller decision, a checked Telegram HTML sheet and its digest,
including the unchanged samples from #1028. Keep the sheet outside version control.
No further owner response is required.

## Identity and source checks

The [Simple Icons 16.38.1 metadata](https://github.com/simple-icons/simple-icons/blob/16.38.1/data/simple-icons.json)
supplied candidate names. After removing the five namesakes and the Zed editor, and matching
`postgres` to `postgresql`, 89 candidate files matched the pinned package byte for byte.
Of these, 75 have no per-icon override, one lists CC0, and 13 list another license.
The [package disclaimer](https://github.com/simple-icons/simple-icons/blob/16.38.1/DISCLAIMER.md)
still applies. No package artwork was selected.

| ID | Evidence from the program |
| --- | --- |
| `coder` | [Coder CLI](https://coder.com/docs/reference/cli) manages Coder deployments and workspaces. |
| `meta` | [Muse Code](https://dev.meta.ai/docs/muse-code) is Meta's terminal agent. The catalog command is `muse`. |
| `modal` | [Modal CLI](https://modal.com/docs/cli/latest) runs and deploys Modal applications. |
| `proton-drive` | [Proton Drive CLI](https://developer.proton.me/drive-cli) matches `./proton-drive`. The `pass-cli` command belongs to Proton Pass. |
| `railway` | [Railway CLI](https://docs.railway.com/cli) manages deployments. |
| `render` | [Render CLI](https://render.com/docs/cli) manages Render services. |
| `task` | [Task's installation guide](https://taskfile.dev/docs/installation) names the `task` executable for the Go task runner. |
| `uv` | [Astral's tools guide](https://docs.astral.sh/uv/guides/tools/) confirms both `uv` and `uvx`. |

Five namesakes were excluded. [Amp](https://ampcode.com/) is the coding agent, [bat](https://github.com/sharkdp/bat)
the file viewer, [Hermes Agent](https://hermesagent.com/docs/reference/cli-commands) the agent,
[GNU nano](https://www.nano-editor.org/) the editor and [Terraform](https://developer.hashicorp.com/terraform/cli)
the HashiCorp tool. Reject AMP web components, Basic Attention Token, the parcel carrier Hermes,
the Nano currency and OpenTofu respectively.

The four `zed-delta` launch paths refer to [Delta](https://delta.dev/docs/installation).
The Zed editor mark cannot identify a separate product. In contrast,
[Clang's documentation](https://clang.llvm.org/docs/) uses the exact
[LLVM Wyvern](https://llvm.org/Logo.html) file selected for `clang`, `clang++`, `clang-cpp` and `clang-cl`.

The nine prior [Velo drawings](../../NOTICE) were checked individually.
`bash`, `codex`, `fish`, `omp`, `pi` switch to publisher masters.
`amp`, `antigravity`, `copilot`, `kiro` need independent replacements. No current drawable was retired in this review.

The thirteen originally flagged non-CC0 entries were checked against their own sources.
Git and Neovim both credit Jason Long under CC BY 3.0 for the official files selected here.
The [Bash artwork](https://github.com/odb/official-bash-logo/blob/e44dab9f89aadd410ff04825b2692eab16711211/assets/LICENSE) carries the Free Art License,
the Emacs SVG specifies GPL 3 or later and Rust offers CC BY 4.0.
Android, GNU, Nix, PHP, Ruby, Sanity and Zig use the licenses on their selected publisher files.
The Copilot name match does not establish permission to distribute the mark.

Two further distinctions matter. [Go](https://go.dev/brand) licenses the Gopher under CC BY 4.0
separately from the wordmark. [Helix](https://github.com/helix-editor/helix/discussions/10958)
confirmed that MPL 2.0 covers the logo itself. Use only the official assets in the map.

[Jupyter’s public policy](https://jupyter.org/governance/trademarks/#uses-that-never-require-approval)
and the [Python Software Foundation’s policy](https://www.python.org/psf/trademarks/#uses-that-never-require-approval)
allow minimal identification with unaltered marks without individual approval. Their nominative-use
clauses take precedence over the general rules. Keep each supplied attribution together with its
explanation of that public permission. Velo claims no individual approval or endorsement.

Follow [Jupyter’s labelling guidance](https://jupyter.org/governance/trademarks/#how-to-use-the-trademarks)
and the [PSF’s labelling guidance](https://www.python.org/psf/trademarks/#how-to-use-the-trademarks)
in the credits and accompanying labels. Use Jupyter® for its registered mark, Python® for the
registered name and ™ for the Python logo. Keep these symbols in text, outside the original SVGs.
A bare program tile is a minimal nominative reference. Do not add symbols to its artwork.

The [GNU artwork page](https://www.gnu.org/graphics/heckert_gnu.html) credits the Free Software
Foundation for copyright and calls the head a “trademark for the GNU Project”. The notice retains
that distinction without inferring a legal owner from the copyright line.

The [llama.cpp grant](https://github.com/ggml-org/llama-brand/blob/b2f89a9a4b3ff4c05a82365627c97af62d69a75b/BRAND-USAGE.md)
covers software distribution, format conversion, scaling and single-colour rendering. Use the
[two official inks](https://github.com/ggml-org/llama-brand/blob/b2f89a9a4b3ff4c05a82365627c97af62d69a75b/BRAND.md#L40-L49)
for the icon alone. The 12 px minimum concerns the combined icon and name. Include `changes` in
the credits for these conversions, for the moon and proto tints and for any other modifications.

The [fish publisher](https://github.com/fish-shell/fish-site/tree/d4839d9edf055c4fcedcaf46b0a88b84e0da83d2/site/assets/img)
offers the LCD logo as PNG and the CRT logo as SVG. Adopt the complete 47-path CRT SVG.
Only the exact file pinned in the map can use the two embedded static PNGs specified in #1016.
Both affect the rendering. Check their individual digests and preserve the filters and masks.

All 52 monochrome alternate slots and the GNU single-ink primary were checked for visible
fills and strokes and rendered in offline Chromium at 512 px. Each uses one ink. Vite and
Vite+ use masks and filters that produce varied shades of that ink.

In both modes choose the ink against the local surface behind the mark, including any
gradient, shading or backing. The app theme alone cannot select a variant. In monochrome
mode require a neutral result. Use the publisher's neutral version, a permitted and recorded
single-ink treatment or a neutral monogram. Never use a coloured fallback in monochrome.
In colour mode use a permitted single-ink substitute if contrast fails.
Recheck contrast after adding a permitted backing. Use the monogram if no treatment works.
Preserve the original geometry and respect all ink restrictions. Bind each restriction to the reviewed variant and digest.

| Mark | Permitted placement in Velo |
| --- | --- |
| GNU | Use the black head on a light surface. On dark use a light backing or the monogram. |
| [Bash](https://github.com/odb/official-bash-logo/blob/e44dab9f89aadd410ff04825b2692eab16711211/assets/Logos/Icons/SVG/BASH_logo-transparent-bg-bw-02.svg) | The `#1B1B1F` alternate needs a light surface. The older `128x128_white.svg` paints white and slate. |
| [Node.js](https://github.com/nodejs/nodejs.org/blob/e00da3d8ece58e1681dba6e0ddb69ce466cf0f2e/apps/site/pages/en/about/branding.mdx#L103-L129) | The white JS icon needs a dark surface. Use green only in colour mode. Otherwise try a dark backing for white. The publisher lists only green and white JS icons. |
| [Task](https://github.com/go-task/task/tree/84fa80987d1aaf9a3f60d0f628ac954c92fcd1d4/website/src/public/img) | The unstyled `logo_mono.svg` path defaults to black. Use it on light. On dark try a light backing for black. Use the colour logo only in colour mode. |
| [Kimi](https://github.com/MoonshotAI/Branding-Guide/blob/67b20b1315f96d05f3192b24050635745abd3d90/index.html#L543-L588) | Both paths in `k-only-color.svg` paint white. Reserve it for a contrasting coloured surface. On neutral surfaces keep the original `#1783FF` accent in colour mode. In monochrome use the monogram. |

For [Ollama](https://github.com/ollama/ollama/tree/d39d880cf1b3223993fb83033cff4f31885e9bb9/docs)
use black `ollama-logo.svg` on light and white `favicon.svg` on dark in both modes.
Centre the complete 17 × 25 and 10 × 12 viewports respectively and fit uniformly without
cropping. In the same 35 and 60 px slots at 4×, half-alpha bounds span 23 × 35 and 40 × 60 px
for black, 25 × 31 and 42 × 56 px for white. Their horizontal centroids lie within 0.06%
of centre. Vertical centroids sit 7.10–7.80% above centre and exceed the 6% review threshold.
The other black files, `logo.svg` and `favicon-dark.svg`, also miss a centroid threshold.
At 9 and 15 px neither selected file has a pixel with alpha at least 250 of 255. Flag these
sizes for visibility review and use the monogram where the strokes cannot be preserved.

The compact [Nextflow icon](https://github.com/nextflow-io/trademark/tree/d23659daca6162680544f84d20d56b708ead047a)
and [Julia dots](https://github.com/JuliaLang/julia-logo-graphics/blob/13d22895e5cc62d12750760f853efa5f29e33baa/images/julia-dots.svg)
are publisher originals. The [htop site](https://htop.dev/images/htop-logo.png) uses the same
wide PNG as its README. Use the [scalable application icon](https://github.com/htop-dev/htop/blob/4cc5576f0b1942e2fbded60901457f45242a4b32/Makefile.am#L24-L25)
[contributed by Daniel Lange](https://github.com/htop-dev/htop/commit/8029e9af04e6cd812383c392b791e6c4fd50b26d).

The [Netlify CLI icon](https://github.com/netlify/cli/blob/02cecf0c58ed0866db15af89d5b28902afedec7b/site/public/favicon.svg)
supplies two colour schemes in a single file. The primary and `onDark` hashes intentionally
match. Resolve `prefers-color-scheme` for the effective background before conversion and key the
outputs by both digest and scheme. The centre is `#014847` on light and `#FFFFFF` on dark.
The six surrounding paths inherit `#05BDBA` in both. Check all seven paths in each variant.

[OpenCode](https://opencode.ai/brand) specifies a 4:5 grid, two strokes of clear space per
side and no words beside the logo. The text gives the [minimum as 16 × 20 px](https://github.com/anomalyco/opencode/blob/e2d0f93a181a2bb066779611000860821a4f0d1d/services/site/src/lib/brand-content.ts#L268-L276).
The [actual-size example](https://github.com/anomalyco/opencode/blob/e2d0f93a181a2bb066779611000860821a4f0d1d/services/site/src/routes/brand/index.css#L707-L723)
[sets the width and height in CSS pixels](https://github.com/anomalyco/opencode/blob/e2d0f93a181a2bb066779611000860821a4f0d1d/services/site/src/routes/brand/index.tsx#L1064-L1076).
Velo conservatively applies a 16 × 20 dp minimum. The 18 and 30 dp tiles fit only 7 × 8.75
and 12 × 15 dp respectively, so both use the monogram at every density.

For size checks, measure the painted paths after transforms and clipping, including intentional
translucency. A half-alpha mask for visual weight can miss parts of a mark. Rotating a bounding
rectangle can overstate its size. A host check against 2048 px renders used a 15 dp square
inside a 30 dp tile and found the following results.

- The [Tailscale toolkit](https://tailscale.com/press) (page 4) gives a general 48 × 48 pixel
  recommendation. Velo adopts it as a device-pixel minimum. Including the five dots at 40%
  opacity, the nine dots span 144 × 144 within a 169 × 169 viewport. At 4× density the icon
  spans 51.12 px per side and clears this size check.
- The [NixOS guide](https://brand.nixos.org/documents/nixos-branding-guide.pdf#page=19)
  calls for 24 px of visible height. Measuring the six polygons after rotation gives 23.80 px
  at 2.625× density in all three variants. Use the monogram below 24 px without rounding up.

A 128 px host-side check compared each publisher SVG with the SDK converter’s `VdPreview`
output. With alpha at least 128 of 255, mask intersection over union was 0.131 for Netlify,
0.132 for bat, 0.890 for Podman and 0.927 for GNU. The converter kept only Netlify’s centre
and reported unsupported markers and approximate stroke scaling for Podman. Check bat’s
gradients, Podman’s geometry and GNU’s inferred viewport against the original. These preview
differences flag conversions for further checks. Verify the final resources on Android and use
a faithful permitted rendering or the monogram if fidelity cannot be maintained.

K9s publishes a wide ASCII wordmark. Check its thin lines at the actual tile size and fall back
to the monogram when they disappear. The separate dog illustration incorporates Kubernetes
logos and would require a separate review.

Both builds cover the 46 existing tile aliases, including the 24 agent aliases, with 11 additional
exact matches in `extraCommands`. The bare `pi-coding-agent` alias is distinct from the two paths
in the catalog. `agent` remains a Cursor icon alias only. The one collision is `tart`, a glyph ID
and a `shell-container` command. The command resolves to `shell-container` in source order. A direct glyph lookup returns `tart`.

## Program marks left unassigned

These decisions apply to Velo's use at this review. Absence of a verified source or grant is
a reason to defer the mark. Revisit the linked evidence when new permission or artwork appears.

| Glyph ID | Decision | Evidence |
| --- | --- | --- |
| `amp` | The coding agent’s press kit supplies artwork. No permission for terminal app distribution was established. | [Source](https://ampcode.com/press-kit) |
| `antigravity`, `gemini` | Google directs third parties to request permission for product icons. No applicable permission was found for this CLI indicator. | [Source](https://partnermarketinghub.withgoogle.com/brands/google/branding-guidelines/how-to-show-googles-brand/) |
| `apple-container`, `fm`, `xcode` | The Apple graphical marks and icons require a license. No grant for a terminal indicator was found. | [Source](https://www.apple.com/legal/intellectual-property/guidelinesfor3rdparties.html) |
| `azure` | The architecture-icon grant covers diagrams, training and documentation. This use is an app control. | [Source](https://learn.microsoft.com/en-us/azure/architecture/icons/) |
| `bazel` | Bazel explicitly requires advance written permission to put its logo in product UI. | [Source](https://bazel.build/brand) |
| `boundary`, `consul`, `nomad`, `packer`, `terraform`, `vagrant`, `vault`, `waypoint` | HashiCorp limits unapproved graphic marks to links on a website. Other logo uses require written permission. | [Source](https://www.hashicorp.com/en/trademark-policy) · [German edition](https://www.hashicorp.com/de/trademark-policy) |
| `butler` | The GitButler license restricts trademark use to license details and origin statements. No separate app-logo grant was found. | [Source](https://github.com/gitbutlerapp/gitbutler/blob/eb9b247f6e9bc889d5bf7943b1dfd4b0e8ec68d7/LICENSE.md) |
| `caddy` | The Caddy website supplies its brand artwork separately from the server code. No license covering the website logo was found. | [Source](https://github.com/caddyserver/website/blob/fef9d0c271efaaac54f69be5e75a360701150ac0/README.md) |
| `charm` | The umbrella entry includes several Charm tools. The project does not supply a common mark licensed for this use. | [Source](https://github.com/charmbracelet/charm) |
| `claude` | Anthropic limits use to specifically permitted, preapproved materials. | [Source](https://www.anthropic.com/legal/trademark-guidelines) |
| `cloudflare` | Reference use is limited to text. The web-badge exception does not cover a program tile. | [Source](https://www.cloudflare.com/trademark/) |
| `copilot`, `github` | A local process label falls outside the stated linking and integration uses of the GitHub marks. | [Source](https://brand.github.com/foundations/logo) |
| `crush` | The Crush license reserves trademarks except for license details and origin statements. No separate Crush icon grant was found. | [Source](https://github.com/charmbracelet/crush/blob/fb9d643e312959a79a75d3bb8b3717ea520436a1/LICENSE.md) |
| `crystal` | The listed educational, editorial, merchandise and built-with-Crystal uses do not establish permission for a terminal indicator. | [Source](https://crystal-lang.org/media/) |
| `dart` | The listed SDK, teaching, event and community uses do not cover this terminal UI. Other uses need written permission. | [Source](https://dart.dev/brand) |
| `datadog` | The website terms require prior written consent for the marks. The press archive supplies files without a software grant. | [Source](https://www.datadoghq.com/legal/terms/) |
| `dbcli` | The umbrella project covers several independent database clients. No reusable project-wide logo was found. | [Source](https://www.dbcli.com/) |
| `devin` | No permission for software distribution of the Devin mark was found. The developer-site favicon alone is insufficient. | [Source](https://cognition.ai/terms-of-service) |
| `docker` | Use of the Moby Dock whale requires advance authorization. The software name can still identify a running docker process. | [Source](https://www.docker.com/legal/trademark-guidelines/) |
| `droid` | Factory’s terms reserve the logo. No separate permission was found for the Droid CLI mark. | [Source](https://factory.ai/legal/terms) |
| `duckdb` | DuckDB expressly requires written approval for use in developer consoles and menus. | [Source](https://duckdb.org/trademark_guidelines.html) |
| `expo` | The listed links, integrations and editorial uses do not cover an Expo CLI process label. Other logo uses require written permission. | [Source](https://expo.dev/brand/) |
| `flutter` | The listed SDK, teaching, event and community uses do not cover this terminal UI. Other uses need written permission. | [Source](https://docs.flutter.dev/brand) |
| `fx` | The fx website logo is separate from the terminal JSON viewer’s licensed source. No grant for that artwork was found. | [Source](https://fx.wtf/img/logo.svg) |
| `gitlab` | GitLab restricts product UI use and generally declines requests for that placement. | [Source](https://handbook.gitlab.com/handbook/marketing/brand-experience/trademark-guidelines/) |
| `grok` | The CLI is Grok Build. The xAI brand page names the parent company and does not establish permission to distribute a Grok Build program mark. | [Source](https://x.ai/brand) |
| `heroku` | Heroku requires contacting its brand team before using the logo in a product. | [Source](https://devcenter.heroku.com/articles/heroku-brand-guidelines) |
| `homey` | The Homey SDK includes example app icons. The Homey App Store guidance does not grant permission to redistribute a Homey product mark in Velo. | [Source](https://apps.developer.homey.app/app-store/guidelines) |
| `hugging-face` | The hosting terms require express written permission to reproduce the logo. The official brand dataset does not declare a separate license. | [Source](https://huggingface.co/terms-of-service) |
| `ibm-bob` | The IBM graphical mark rules require approval. No separate permission for the Bob product mark was found. | [Source](https://www.ibm.com/legal/copyright-trademark) |
| `kiro` | The Kiro site links to AWS legal terms. The AWS mark grants address specific programs and uses. No permission for the Kiro tile was found. | [Source](https://aws.amazon.com/trademark-guidelines/) |
| `maki` | The Maki terminal agent is distinct from the map icon library and other Maki projects. No licensed agent artwork was found. | [Source](https://maki.sh/docs/) |
| `meta` | The muse command is Meta’s code agent. Meta’s approval process and listed media uses do not cover this CLI tile. | [Source](https://www.meta.com/brand/resources/meta/company-brand/) |
| `modal` | The Modal kit addresses partners and press. No permission to distribute the mark in an unrelated terminal app was found. | [Source](https://modal.com/brand) |
| `mole` | The project reserves brand rights separately from the software license and directs users to the owner. | [Source](https://github.com/tw93/Mole/blob/b7915545d49091d424185b1ba671aecbe6d856c2/TRADEMARK.md) |
| `nano` | The editor’s ASCII masthead has no verified standalone icon license. | [Source](https://www.nano-editor.org/) |
| `nanoc` | The website limits reuse of the design and licenses its lib directory separately. The code repository does not contain the logo. | [Source](https://github.com/nanoc/nanoc-web/blob/8fc6646e2787b7907bbb33335df70ba05881f358/README.md) |
| `notion` | The Notion CLI page identifies the program. No distribution grant was established for the website’s block logo. | [Source](https://www.notion.com/help/use-notion-from-your-terminal-with-notion-cli) |
| `opscope` | The website favicon has no established grant. The separate terminal widget license does not cover that repository. | [Source](https://github.com/stealth-factory/opscope-www/blob/db13b8a7730d25ea3b60f3112337962888ac3f39/public/favicon.svg) |
| `orbstack` | The publisher reserves brand rights. No separate distribution grant was found for the Android client. | [Source](https://docs.orbstack.dev/legal/terms) |
| `poolside-icon` | The pool CLI is Poolside’s coding agent. Its repository reserves all rights and lacks a licensed product mark. | [Source](https://github.com/poolsideai/pool/blob/fcabc59ff67810ecec5429ec9d45fa1dda6c1136/LICENSE.md) |
| `porter` | Both the CNCF bundle tool and hosting client use this name. The single command cannot distinguish them. | [Source](https://porter.sh/cli/porter/) · [Hosting CLI](https://docs.porter.run/cli/basic-usage) |
| `postgres` | The PostgreSQL policy covers specified uses and asks that Slonik not be presented with other logos. No approval for this multi-program display was found. | [Source](https://www.postgresql.org/about/policies/trademarks/) |
| `prime-agent` | The repository references company wordmarks. No licensed Prime Agent symbol was found. | [Source](https://github.com/primeintellect-ai/prime-agent) |
| `pulumi` | The listed uses of the Pulumi logo do not include this terminal indicator. Additional uses require permission. | [Source](https://www.pulumi.com/trademark/) |
| `railway` | The Railway CLI identifies the deployment platform. Its website terms restrict republishing content and no separate mark grant was found. | [Source](https://railway.com/legal/terms) |
| `redis` | Redis permits identification. Its policy requests a trademark credit on each page showing the mark. The app’s separate credits screen cannot supply a footer on each terminal view. | [Source](https://redis.io/legal/trademark-policy/) |
| `render` | The press kit supplies the logo but no exception to the site’s distribution restrictions was established for terminal UI. | [Source](https://render.com/terms) |
| `rex` | The project excludes all Rex artwork. The replacement must be independent and approved. | [Scope](https://github.com/yhzion/velo-android/issues/1028) |
| `sail` | The bare command does not uniquely identify Laravel Sail. Laravel also limits use in other software. | [Source](https://laravel.com/legal/trademark) |
| `shopify` | Shopify requires written authorization to use its brand assets. | [Source](https://www.shopify.com/brand-assets) |
| `sofka` | The Kubernetes TUI supplies a cat photograph and a demo. No standalone mark was found. The consultancy is unrelated. | [Source](https://github.com/nklmilojevic/sofka) |
| `sqlite` | The public domain dedication covers SQLite software and documentation. Richard Hipp says use of the registered logo depends on the context. No artwork grant for this placement was verified. | [Source](https://www.sqlite.org/copyright.html) · [Richard Hipp’s reply](https://sqlite.org/forum/forumpost/dbf226f5c9) |
| `sublime` | The subl command identifies Sublime Text. Its license does not establish permission to distribute a separate product icon. | [Source](https://www.sublimetext.com/eula) |
| `swift` | Apple limits the Swift mark to specific listed uses. A generic terminal indicator is outside the documented examples. | [Source](https://developer.apple.com/swift/resources/) |
| `tart` | The VM tool’s FSL excludes mark rights outside limited statements of origin. No separate permission was found. | [Source](https://github.com/openai/tart/blob/8d593cdecdc9c3c77b3183acd072ff4caee45b4d/LICENSE) |
| `tessl` | The service terms restrict logo use. No separate permission for this CLI tile was found. | [Source](https://tessl.io/policies/terms) |
| `unreal-engine` | Epic provides a trademark license agreement. No permission covering this Unreal Engine program indicator was found. | [Source](https://cdn2.unrealengine.com/ue-trademark-license-4-26-2021-d9cf9a036bd8.pdf) |
| `vakna` | The title has no command alias. The publisher of a corresponding CLI could not be verified. | [Scope](https://github.com/yhzion/velo-android/issues/1028) |
| `zed-delta` | The Delta launch paths do not identify the Zed editor. No separate permission for the Delta mark was found. | [Source](https://delta.dev/docs/installation) |
