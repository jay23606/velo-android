"""Generate the app's typed Kotlin tokens with Python 3.11+ (standard library only)."""
from pathlib import Path
import re
import sys

try:
    import tomllib
except ModuleNotFoundError:
    sys.exit("Generating Velo theme tokens requires Python 3.11 or later (tomllib).")


# Match the SurfaceColors constructor. Leave omitted optional arguments out so
# Kotlin resolves e.g. fieldFocus from the final focus, not an earlier layer.
REQUIRED = (
    "surface", "text", "secondary", "disabled", "glass", "glassEdge", "onGlass",
    "glassSelected", "selected", "divider", "accent", "onAccent", "ok", "warning",
    "danger", "dangerText", "onDanger",
)
OPTIONAL = (
    "selectedEdge", "raised", "textOnRaised", "actionText", "placeholder",
    "focus", "fieldFocus", "sliderKnob", "sliderKnobEdge",
)
SURFACES = ("chrome", "overlay", "sheet", "settingsNav")
# Self-contained in each mode file: every required role named, nothing taken from any defaults.
WORKSPACE = ("backdrop", "sidebar")
MATERIAL = ("overlayLight", "overlayTint")
SPACE = ("groupStart", "groupEnd", "captionGap", "labelControlGap", "navigationInset", "detailInset")
SIZES = ("focusRing", "segmentHeight", "searchFieldHeight")
TYPE = ("groupHeading", "selectedNavigation", "segmentLabel")


def table(path, values, required, optional=()):
    if not isinstance(values, dict):
        raise ValueError(f"{path}: expected a table")
    for key in required:
        if key not in values:
            raise ValueError(f"{path}.{key}: missing")
    for key in values:
        if key not in required and key not in optional:
            raise ValueError(f"{path}.{key}: unknown role")


def header(name, config, required, optional=()):
    table(name, config, ("version", "defaults") + required, optional)
    if type(config["version"]) is not int or config["version"] != 1:
        raise ValueError(f"{name}.version: expected integer 1")
    for key in MATERIAL:
        if key in config:
            value = config[key]
            if type(value) is not float or not 0 <= value <= 1:
                raise ValueError(f"{name}.{key}: expected a float from 0.0 to 1.0")
    defaults = config["defaults"]
    table(f"{name}.defaults", defaults, (), REQUIRED[1:] + OPTIONAL)
    # Validate even overridden values. No raw config text becomes a Kotlin expression.
    for role, value in defaults.items():
        color(f"{name}.defaults.{role}", value)


def color(path, value, alpha=False):
    pattern = r"#[0-9a-fA-F]{8}" if alpha else r"#[0-9a-fA-F]{6}"
    if not isinstance(value, str) or not re.fullmatch(pattern, value):
        raise ValueError(f"{path}: expected " + ("#AARRGGBB" if alpha else "#RRGGBB"))
    argb = ("" if alpha else "FF") + value[1:].upper()
    return f"Color(0x{argb})"


def surface(path, values, defaults, indent):
    table(path, values, ("surface",), REQUIRED[1:] + OPTIONAL)
    merged = defaults | values
    table(path, merged, REQUIRED, OPTIONAL)
    args = [
        f"{indent}    {key} = {color(f'{path}.{key}', merged[key])},"
        for key in REQUIRED + OPTIONAL if key in merged
    ]
    return "\n".join(["SurfaceColors(", *args, indent + ")"])


def palette(name, config, common):
    header(name, config, ("overlayAnchor", "scrim") + WORKSPACE + SURFACES, MATERIAL)
    workspace = [
        f"private val {name}{key.title()} = " + surface(f"{name}.{key}", config[key], {}, "")
        for key in WORKSPACE
    ]
    defaults = common["defaults"] | config["defaults"]
    lines = [
        f"internal fun bundled{name.title()}(paneFocus: Color, search: SearchColors) = VeloColors(",
        f"    dark = {str(name == 'dark').lower()},",
        *(f"    {key} = {name}{key.title()}," for key in WORKSPACE),
    ]
    for key in SURFACES:
        values = config[key]
        if key == "settingsNav" and name == "dark":
            if values != "sidebar":
                raise ValueError('dark.settingsNav: expected the shared "sidebar"')
            value = "darkSidebar"
        else:
            value = surface(f"{name}.{key}", values, defaults, "    ")
        lines.append(f"    {key} = {value},")
    lines.append(f"    overlayAnchor = {color(name + '.overlayAnchor', config['overlayAnchor'])},")
    for key in MATERIAL:
        lines.append(f"    {key} = {config.get(key, common[key])}f,")
    lines.append(f"    scrim = {color(name + '.scrim', config['scrim'], alpha=True)},")
    lines = [*lines, "    paneFocus = paneFocus,", "    search = search,", ")"]
    return "\n\n".join([*workspace, "\n".join(lines)])


def metrics(common):
    lines = []
    for group, roles in (("space", SPACE), ("sizes", SIZES), ("type", TYPE)):
        table(f"common.{group}", common[group], roles)
        for role in roles:
            value = common[group][role]
            path = f"common.{group}.{role}"
            if group == "space":
                if value not in ("s2", "s4", "s6", "s8", "s10", "s12", "s14", "s16", "s18", "s20", "s24"):
                    raise ValueError(f"{path}: expected a VeloSpace step")
                lines.append(f"internal val VeloSpace.{role}Step: Dp get() = {value}")
            elif group == "sizes":
                if type(value) is not int or not 1 <= value <= 1000:
                    raise ValueError(f"{path}: expected an integer in 1..1000")
                lines.append(f"internal const val {role}Units = {value}")
            else:
                if type(value) is not int or not 1 <= value <= 1000:
                    raise ValueError(f"{path}: expected a font weight in 1..1000")
                lines.append(f"internal val {role}Weight = FontWeight({value})")
    return "\n".join(lines)


def render(common, dark, light):
    header("common", common, ("space", "sizes", "type") + MATERIAL)
    return "\n\n".join([
        """// Generated from app/theme/*.toml. Edit the configuration, not this file.
package io.github.yhzion.velo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp""",
        metrics(common),
        palette("dark", dark, common),
        palette("light", light, common),
    ]) + "\n"


def generate(folder, output):
    files = {}
    for name in ("common", "dark", "light"):
        path = folder / f"{name}.toml"
        with path.open("rb") as source:
            try:
                files[name] = tomllib.load(source)
            except tomllib.TOMLDecodeError as error:
                raise ValueError(f"{path}: {error}") from error
    source = render(**files)
    output.mkdir(parents=True, exist_ok=True)
    (output / "ThemeTokens.kt").write_bytes(source.encode("utf-8"))


if __name__ == "__main__":
    try:
        generate(Path(__file__).resolve().parent, Path(sys.argv[1]))
    except (ValueError, OSError) as error:
        sys.exit(str(error))
