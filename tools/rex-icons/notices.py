"""Index the offline license texts and corresponding source for the reviewed logo editions."""

from catalog import digest, need

# SHA-256 of the distributed UTF-8 texts (a single terminating newline). Where the publisher
# supplies only HTML for CC BY-SA 2.0 and 2.5, preserve its legal code and list numbering.
# Source SVGs are the exact original byte streams, independently pinned in shapes.json.
PINS = {
    "sources/README.txt": "b8e86f6c3e1dd90edf7f72ea352172f1ee59967b0dbb8f1572f2acbdc23201dd",
    "sources/emacs.svg.txt": "25bc89b4b42b04a7ed92c1f100fa7d6b3f4d8839a92127b7a43a8d3f8cb767d3",
    "sources/htop.svg.txt": "91bd25b2d2717993f6989e49bbedcadd0c9583f9b5b58a28f6d2d5e5c5e28703",
    "sources/hx.svg.txt": "88e1cc4119b9fff7cb4b5d7e926a72360731eab365c8d4e2b5e1efd74966f0dd",
    "sources/php.svg.txt": "2132ce6951ad588f001d6e17d7b8d6389de2f64d659c5eeb2615551ade79a9aa",
    "sources/render.py.txt": "1725b117feacb45123f245a592cf5d4c2f97aef634c47261e71a214ac49fd8ea",
    "sources/vim.svg.txt": "6ee3cf4c85acb467efbeda032dd8f2166af4d762d3efd6c3caee53059c121702",
    "texts/Apache-2.0-LLVM-Exception.txt": "3340babe8ac7bc6ae294d93aa01c310a250d43d5b760e5c12954882d4e5c83c7",
    "texts/Apache-2.0.txt": "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30",
    "texts/CC-BY-3.0.txt": "e6bc9e9c474700b708f568bac9e5a8a9bcb2b1dad53442f5ba449fcb848b8e76",
    "texts/CC-BY-4.0.txt": "9e5f1b3c610b9c2da5c313bf81d577a7d1acec686bdb0384edefa6df0f90cd94",
    "texts/CC-BY-NC-4.0.txt": "3711f963c05d0be80d53e5923308a6dee31b203da23435c9cfb7c7b6e4dd5e19",
    "texts/CC-BY-NC-SA-4.0.txt": "1349a4b6148492b44f629e64eed676612e234fe9a839e4f3b277c1482c8849f1",
    "texts/CC-BY-SA-2.0.txt": "78481f5922a3cc300acb23057407fc8c07926e013d96dca61226907aeb5059c9",
    "texts/CC-BY-SA-2.5.txt": "5b930f1f6c666c32e1ceaf34b7142285afd140480c3ecbefe005797fb991d311",
    "texts/CC-BY-SA-4.0.txt": "23ee78c8bae49cf08ea2f0c84945c66b987ebe4520881fb51b3dad4fb43d07c2",
    "texts/Free-Art-1.3.txt": "e8eac46d8574e21c39bde14eecff03d6ffc6b6e35ca82b5e80a4a6e12ca62a31",
    "texts/GPL-2.0-or-later.txt": "8177f97513213526df2cf6184d8ff986c675afb514d4e68a404010521b880643",
    "texts/GPL-3.0-or-later.txt": "3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986",
    "texts/MPL-2.0.txt": "1f256ecad192880510e84ad60474eab7589218784b9a50bc7ceee34c2b91f1d5",
    "texts/Unlicense.txt": "b5065838cbac452dfc855ba6e6e031481ad2c68406f70d21ead9321374653e6c",
    "texts/Vim.txt": "0b3f1f330cb1b179bb17c7c687d4cec601e0aa3462bc7f890ad4c3888d37d720",
    "texts/bat-MIT.txt": "dccda9eb9533f5c65624a1106536c6cfde46008d58e60b3faf154e8b9fd5b46e",
    "texts/brew-BSD-2-Clause.txt": "f80329e58613ad669c0e73cb132d8060b9b2c55e339c73848068e4d1567f4627",
    "texts/buck-MIT.txt": "da6d3703ed11cbe42bd212c725957c98da23cbff1998c05fa4b3d976d1a58e93",
    "texts/cua-MIT.txt": "c0779290c1d4783169aa3dbfb55feb505e563ef8a004bbf55298ceffcfbda8d9",
    "texts/d2-BSD-3-Clause.txt": "cfa65f1e9cc7e5c9d3481df774b073608c0742c0aa3d64fa64e8e920d862bd60",
    "texts/goose-notice.txt": "44459b86c2e96fdbfd8a6b5c33d30d4b04b5293fcb2ec96fe4dcc4e0f90b8962",
    "texts/hermes-MIT.txt": "821556e6336796450ab852d375117b48a4887e71d255794fd6318d99982a5ab6",
    "texts/hunk-MIT.txt": "83fee01b5d874e1a0f57be868acdb90167b15963cebc2c9b9b75a27af063f3e6",
    "texts/jupyter-BSD-3-Clause.txt": "5ce321d0b7a9ba831a167640ec881664d0c94b81866a4536c30dc849f651abbd",
    "texts/ladybird-BSD-2-Clause.txt": "275f18944ac7ba41acabbb468387c1c9e8e2f81f7d49e6442dafe37c25ffeea7",
    "texts/mastra-notice.txt": "f0351b469d1548e547882f01d2486a90f6bd0ff3c89defec841bbf5641265776",
    "texts/micro-MIT.txt": "f3824f778a8667ea76c699e11777ef07e8215bbf8c7d5a2d6745878430264797",
    "texts/mise-MIT.txt": "a46653856631644f9a64147d82d3e4770f51d5a91ec08178974c74afa0523c59",
    "texts/moon-MIT.txt": "d2ac84cff76ea43a70d2be1ba690fc03d51a9be8e8fc18281a229ddc5845e4a5",
    "texts/netlify-MIT.txt": "d190e9873a92b75cf07effb1d0c2b531c0ae5a10a25aef4b639a3273bbdce9b0",
    "texts/node-MIT.txt": "521edd5b3dddc33947eb8c5e988eeca99c986ea0f70cd6817ab8e553895feaf3",
    "texts/nushell-MIT.txt": "ff5dcaaba6140ec57cafdd4f707cd0d329e727477cf7d5b9ba7a244ec2678b79",
    "texts/ollama-MIT.txt": "5934ed2ce0d15154bcdb9c85203210abac0da4314af34081e36df4599f90b226",
    "texts/omp-MIT.txt": "16c45f9d667442781f03fa198914cc39abcaa48ec5ed8f644643e554ca2fbf63",
    "texts/openclaw-MIT.txt": "6ae2daf92d73e912aef033d56ce374df997ae0ad1d88ca9ef76f0c11123aae27",
    "texts/pi-MIT.txt": "0567286d50b2c4b4afae9b98caa0824e38e68ea3bb9382782232e0af372cd1ef",
    "texts/pixi-BSD-3-Clause.txt": "679d42a76b82a6dc20ffd9048ab45fb2e5557a526113aaedc7419e12f3cfab38",
    "texts/pnpm-MIT.txt": "079f959308fbf90a7c8f82df8b3f9c52475c62e36738609222e1365df211a489",
    "texts/rclone-MIT.txt": "9266eae9c6a441de0f6847f19ac8f09b280d55612b079eca03b3d49b822c1a71",
    "texts/sanity-MIT.txt": "c0cad7a1c2335ac8e52d745170dcf1905d49a3a43c13bf66f1401837f9200f87",
    "texts/task-MIT.txt": "ae22882adc54d4c2cec2bb1ce5e0b252c7f3344efd55c72144738e8fcc89509b",
    "texts/uv-MIT.txt": "1cc45f0d9906624c92d834f7890c75f1f6fc6e5216743a8a26cb089dd0ca72b3",
    "texts/yazi-MIT.txt": "e66519d3d006dc76760d00d40361d24d2b97ba80ab93438885e78bc5a70bdd9c",
}
SOURCE = {"emacs", "htop", "hx", "php", "vim"}


def bundled(key, row):
    license_id = row["license"]
    if license_id in ("MIT", "BSD-2-Clause", "BSD-3-Clause"):
        slug = "moon" if key == "proto" else key
        yield f"texts/{slug}-{license_id}.txt"
    elif not license_id.startswith("LicenseRef-") or key in ("clang", "bash"):
        yield "texts/" + license_id.removeprefix("LicenseRef-") + ".txt"
    if key in ("goose", "mastra"):
        yield f"texts/{key}-notice.txt"
    if key in SOURCE:
        yield "sources/README.txt"
        yield f"sources/{key}.svg.txt"
    if key in ("emacs", "htop"):
        yield "sources/render.py.txt"


def verify_notices(project, shapes, art):
    root = project / "licenses/artwork"
    expected = {file for k in art for file in bundled(k, shapes[k])}
    files = set()
    for p in root.rglob("*"):
        need(not p.is_symlink(), "unexpected symlink in artwork credits")
        if p.is_file():
            name = p.relative_to(root).as_posix()
            need(digest(p.read_bytes()) == PINS.get(name), f"check the bundled text for {name}")
            files.add(name)
    need(
        files == expected == PINS.keys(),
        f"check the offline artwork inventory: {sorted((files ^ expected) | (files ^ PINS.keys()))}",
    )
    for k in SOURCE.intersection(art):
        need(
            PINS[f"sources/{k}.svg.txt"] == shapes[k]["artworkSha256"], f"incorrect source for {k}"
        )
