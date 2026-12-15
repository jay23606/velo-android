"""Reviewed treatment rules shared by import checks and the generated resource metadata."""

import json

from catalog import digest, need, roles

# These signatures bind custom placement rules to the product, licence, restrictions and each
# ordered (role, original SHA-256). A new file in the same role needs another placement review.
REVIEWED = {
    "bash": "b7925a855facf9330b4564a3124a526d00bab20c5f5957969717ef7519e016de",
    "coder": "1e44e34cdb390d3c42456aef189bdf4714706b6733ab616f72b1275a6e5028cf",
    "cua": "0af0acb464725efe7214eab2771c50f5c787844e5c485644bfa60700efc52c2b",
    "cursor": "9882434e9e5e63a3d67988c0fbff5b8ed94cabcc38ce901a89aa100185e12909",
    "depot": "45836d61aace4c6c17a5c0438ec3aa4d6b4ade5552a60aafcb1d3ed5d742904f",
    "dotnet": "d2bf2d1e3813319292e4ae4edb27d2dd51d8872869f7a37cd521f01053397054",
    "e2b": "62f0a9e610f4482d1fe358b11a39be38cfd16b3d28e286c72399f5da2c424712",
    "fish": "6f1a0d628b1d20f57a57ede2c2d912822d2bf2e5c039296843c8b8c04d7c57c4",
    "git": "7c05585a5cefc6df2bccec17c4db2c51ec6a234d9c15c029451f44f22edd4048",
    "gnu": "c9d8724c44476d44222443d81487aac3ba760f171c83a3695a76223ed96a03c7",
    "hunk": "76a42c700118bd4f01696a83102ae86660aa24ab2c3f061cd1fe6ff44bf1e6a0",
    "jupyter": "b4d82ca919e89745fda64d9612d48b6075bf792441edb30cc5dfc6af00770636",
    "kimi": "472de817e4a56c46d7f6d850c59e2ed628b61bfca8af0921eb1c47f95fbe0ff6",
    "mistral": "b62ce1e953ca1506a0a4858bd41afa2f06f8e6d7e1717d201db6d08dcac64ff5",
    "neovim": "841c6a1cd25f335bdfbff7e0c1cd3136eed6589acb448256c9b5cc2f2a5565d7",
    "netlify": "7d0b09e81a4ca7b07a6e32c0a855368f88c83d64f407ff872a9aaa9c4a84916e",
    "nextflow": "e410c57ea491986a125156c371b4aef71d513ffaa2cfc5b36e68c534c17e0146",
    "nix": "8bba9e83acb072833998f66df0874fef9939b780e4c5e79ba9fd4a9ccdc97496",
    "node": "0012a89a55a9f6fcc35c397158bc8eda7f92046c43331b543365f5b052b0ea0d",
    "ollama": "aa0d11fc35bac860fb4d8b879c141ad6b906a478690eb442ffa7c7a228b567ef",
    "opencode": "35807cd3d7f3a3fcd001dbdd6b88e6fcb50cd63c707b6fd0be788c008c0defd0",
    "php": "eed281b02ab07dbe531a655398a7998d189490ade7e6c63a26be645a1beebc46",
    "snowflake": "cd6c544b3dafdb61d3474e414a417ed54b843c55ae168884632df319d87e4d56",
    "tailscale": "7ed132723d9cd762a5fddef46995679d5cb135c57add32ef78cb36a32570ba45",
    "task": "5f05d444aa85224fede76d1630ec9b187b931845d81f93aa26e72106afdffbf7",
    "typst": "0b9e464aff13a024097e1e261b14f2af37c5c552a93cc5b3b7735020962370f5",
    "vite": "c133dc6b90fc4a43f104822362e83bee6e0d6e6f761277944906c4f02740c282",
    "vite-plus": "104544c8077064b915ac7f43b43db8ed91dfd398f97d532109c7f708aba8161b",
    "zig": "061b74891bbba7ecb5bbb0a5c6b86494fc906f7e3d108bf14882ed074ef69062",
}

# Ink dimensions per unit of the longer viewport edge. Full painted path extents at the reviewed
# digests, including transformed polygons and translucent pixels. See SOURCE_AUDIT.md.
BOUNDS = {
    "dotnet": (1.0, 1.0),
    "nix": (2304 / 3301.6612651596733, 1995.3225303193465 / 3301.6612651596733),
    "opencode": (0.8, 1.0),
    "snowflake": (0.9999740949835594, 0.9480083597980258),
    "tailscale": (144 / 169, 144 / 169),
}
LIMITS = ("minWidthDp", "minHeightDp", "minWidthPx", "minHeightPx")


def signature(row):
    data = [
        row["source"],
        row["treatment"],
        row.get("colorHex"),
        row["conditions"],
        row["license"],
        [[role, v["artworkSha256"]] for role, v in roles(row)],
        [row.get(k) for k in LIMITS],
    ]
    return digest(json.dumps(data, separators=(",", ":"), ensure_ascii=False).encode())


def reviewed(key, row):
    if key in REVIEWED:
        need(signature(row) == REVIEWED[key], f"recheck variant restrictions for {key}")
    if any(k in row for k in LIMITS):
        need(key in BOUNDS and key in REVIEWED, f"measure the painted bounds for {key}")


def visible(key, role):
    if key == "snowflake" and role == "onDark":
        return 1.0, 139.16 / 146.36
    return BOUNDS.get(key, (1.0, 1.0))


def fits(key, row, role, side, density):
    width, height = (v * side for v in visible(key, role))
    return all(
        actual >= row.get(limit, 0)
        for limit, actual in zip(LIMITS, (width, height, width * density, height * density))
    )


def candidates(key, row, *, mono, dark, chromatic):
    """Ordered candidates on this local surface. Re-run after changing the backing."""
    if key == "kimi":
        if mono:
            return []
        if chromatic and dark:
            return ["mono"]
    if row["treatment"] == "tintable" or key == "neovim" and mono:
        return ["primary"]
    if row["treatment"] == "monochrome":
        return [] if dark else ["primary"]
    out = [] if mono else ["onDark" if dark and "onDark" in row else "primary"]
    alternate = "monoOnDark" if dark else "monoOnLight"
    if alternate in row:
        out.append(alternate)
    if "mono" in row and key != "kimi":
        if {"bash": False, "node": True, "task": False}.get(key, dark) == dark:
            out.append("mono")
    return out


def choose(key, row, *, mono, dark, chromatic, side, density, passes):
    """A missing or failed candidate means a monogram. Never relax a measured minimum."""
    for role in candidates(key, row, mono=mono, dark=dark, chromatic=chromatic):
        if fits(key, row, role, side, density) and passes(role):
            return role
    return None
