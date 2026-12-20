#!/usr/bin/env python3
"""sveltekit-releases.py <changelog.html> <out.json> [<previous.json> <out-new.md>]

Reads the release list of Rex's official changelog (https://www.superlogical.com/rex/changelog)
out of the SvelteKit data block and writes it as JSON:
  data:{releases:[{id,platform,version,build,date,html}]} — keys are unquoted, so a JSON parser
cannot read it. The literal is cut by balanced brackets (string escapes respected) and parsed.

With <previous.json> (the same script's output for an earlier download), <out-new.md> holds the
new window: every release whose id is missing from the previous file, newest first. Each release
gets N<n>, each of its items N<n>.<k>, so a finding can cite a line exactly. Release ids present
in both files but with another date, build or html are listed at the end. Text is the page's own;
markup is not interpreted or run.
"""
import json
import re
import sys
from html import unescape
from html.parser import HTMLParser

START = "data:{"
IDENT = re.compile(r"[A-Za-z_$][\w$]*")
LITERAL = re.compile(r"-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?|true|false|null")
BREAK = {"li", "p", "br", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "div", "tr"}
ESCAPES = {"n": "\n", "t": "\t", "r": "\r", "b": "\b", "f": "\f", "v": "\v", "0": "\0",
           "/": "/", '"': '"', "'": "'", "\\": "\\"}


class Literal:
    """A JavaScript object literal to Python values: objects, arrays, strings, numbers, keywords."""

    def __init__(self, text):
        self.t, self.i = text, 0

    def ws(self):
        while self.i < len(self.t) and self.t[self.i] in " \t\r\n":
            self.i += 1

    def value(self):
        self.ws()
        c = self.t[self.i]
        if c == "{":
            return self.object()
        if c == "[":
            return self.array()
        if c == '"':
            return self.string()
        m = LITERAL.match(self.t, self.i)
        if not m:
            raise ValueError(f"literal at {self.i}: {self.t[self.i:self.i + 40]!r}")
        self.i = m.end()
        v = m.group(0)
        if v == "true":
            return True
        if v == "false":
            return False
        if v == "null":
            return None
        return float(v) if any(ch in v for ch in ".eE") else int(v)

    def object(self):
        self.i += 1
        out = {}
        while True:
            self.ws()
            if self.t[self.i] == "}":
                self.i += 1
                return out
            if self.t[self.i] == '"':
                key = self.string()
            else:
                m = IDENT.match(self.t, self.i)
                if not m:
                    raise ValueError(f"key at {self.i}: {self.t[self.i:self.i + 40]!r}")
                key, self.i = m.group(0), m.end()
            self.ws()
            if self.t[self.i] != ":":
                raise ValueError(f"expected ':' at {self.i}")
            self.i += 1
            out[key] = self.value()
            self.ws()
            if self.t[self.i] == ",":
                self.i += 1

    def array(self):
        self.i += 1
        out = []
        while True:
            self.ws()
            if self.t[self.i] == "]":
                self.i += 1
                return out
            out.append(self.value())
            self.ws()
            if self.t[self.i] == ",":
                self.i += 1

    def string(self):
        self.i += 1
        buf = []
        while True:
            c = self.t[self.i]
            self.i += 1
            if c == '"':
                return "".join(buf)
            if c != "\\":
                buf.append(c)
                continue
            e = self.t[self.i]
            self.i += 1
            if e == "u":
                buf.append(chr(int(self.t[self.i:self.i + 4], 16)))
                self.i += 4
            elif e == "x":
                buf.append(chr(int(self.t[self.i:self.i + 2], 16)))
                self.i += 2
            elif e in ESCAPES:
                buf.append(ESCAPES[e])
            else:
                raise ValueError(f"string escape \\{e} at {self.i - 2}")


class Text(HTMLParser):
    """Release notes to lines: list items, paragraphs, headings, rows and line breaks end a line."""

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.lines, self.buf, self.depth = [], [], 0

    def flush(self):
        text = re.sub(r"\s+", " ", "".join(self.buf)).strip()
        if text:
            self.lines.append((self.depth, text))
        self.buf = []

    def handle_starttag(self, tag, attrs):
        if tag in BREAK:
            self.flush()
            if tag == "li":
                self.depth += 1
        elif tag == "code":
            self.buf.append("`")
        elif tag in ("strong", "b"):
            self.buf.append("**")

    def handle_endtag(self, tag):
        if tag in BREAK:
            self.flush()
            if tag == "li":
                self.depth = max(0, self.depth - 1)
        elif tag == "code":
            self.buf.append("`")
        elif tag in ("strong", "b"):
            self.buf.append("**")

    def handle_data(self, data):
        self.buf.append(data)


def load(path):
    html = open(path, encoding="utf-8").read()
    at = html.find(START)
    if at == -1:
        raise SystemExit(f"{path}: no {START!r} data block")
    return Literal(html[at + len("data:"):]).value()["releases"]


def main():
    src, out = sys.argv[1], sys.argv[2]
    releases = load(src)
    json.dump(releases, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(f"{len(releases)} releases -> {out}")
    if len(sys.argv) == 3:
        return
    prev_path, md_path = sys.argv[3], sys.argv[4]
    before = {r["id"]: r for r in json.load(open(prev_path, encoding="utf-8"))}
    new = [r for r in releases if r["id"] not in before]
    changed = [r for r in releases if r["id"] in before and any(
        r[k] != before[r["id"]][k] for k in ("date", "build", "html"))]
    with open(md_path, "w", encoding="utf-8") as f:
        f.write(f"# New window of the Rex changelog ({prev_path} -> {out})\n\n"
                "Newest first. `N<n>` numbers a release, `N<n>.<k>` one of its items; a deeper list "
                "under an item is indented. Text is the page's own; emphasis and code are marked "
                "with ** and `.\n")
        for n, r in enumerate(new, 1):
            p = Text()
            p.feed(r["html"])
            p.flush()
            f.write(f"\n## N{n} — {r['platform']} {r['version']} (build {r.get('build')}) — {r['date'][:10]} "
                    f"(id `{r['id']}`)\n\n")
            k = 0
            for depth, text in p.lines:
                if depth == 1:
                    k += 1
                    f.write(f"- N{n}.{k} {text}\n")
                elif depth == 0:
                    f.write(f"{text}\n")
                else:
                    f.write(f"{'  ' * (depth - 1)}- {text}\n")
            print(f"N{n:<3} {r['platform']:<8} {r['version']:<22} {r['date'][:10]} build {r.get('build')} items {k}")
        f.write("\n## Releases in both files whose date, build or notes differ\n\n")
        for r in changed:
            old = before[r["id"]]
            diff = ", ".join(k for k in ("date", "build", "html") if r[k] != old[k])
            f.write(f"- `{r['id']}`: {diff} changed ({old['date'][:10]} -> {r['date'][:10]})\n")
            print(f"changed {r['id']}: {diff}")
        if not changed:
            f.write("- none\n")
    items = 0
    print(f"new releases {len(new)}, changed {len(changed)}; md -> {md_path}")


if __name__ == "__main__":
    main()
