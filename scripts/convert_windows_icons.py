"""Convert the upstream QuietNext SVG icon sets to Android VectorDrawables."""
from __future__ import annotations

from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ASSETS = Path(r"C:\Users\96302\Documents\QuietNext-src\assets")
OUT = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "res" / "drawable"
EXCALIDRAW_NAMES = {
    "selection", "hand", "rectangle", "diamond", "ellipse", "arrow", "line",
    "freedraw", "text", "sticky-note", "frame", "image", "eraser", "zoom-in",
    "zoom-out", "trash", "undo", "redo", "duplicate", "locked", "search",
    "crop", "bring-to-front", "send-to-back",
}


def fmt_num(value: float) -> str:
    if abs(value - round(value)) < 1e-6:
        return str(int(round(value)))
    return ("%.4f" % value).rstrip("0").rstrip(".")


def clean_d(value: str) -> str:
    return " ".join(value.split()).replace('"', "&quot;").replace("&", "&amp;")


def rect_path(x: float, y: float, w: float, h: float, rx: float) -> str:
    r = min(rx, w / 2, h / 2)
    if r <= 0:
        return f"M{fmt_num(x)} {fmt_num(y)} H{fmt_num(x + w)} V{fmt_num(y + h)} H{fmt_num(x)} Z"
    return (
        f"M{fmt_num(x + r)} {fmt_num(y)} H{fmt_num(x + w - r)} "
        f"A{fmt_num(r)} {fmt_num(r)} 0 0 1 {fmt_num(x + w)} {fmt_num(y + r)} "
        f"V{fmt_num(y + h - r)} A{fmt_num(r)} {fmt_num(r)} 0 0 1 {fmt_num(x + w - r)} {fmt_num(y + h)} "
        f"H{fmt_num(x + r)} A{fmt_num(r)} {fmt_num(r)} 0 0 1 {fmt_num(x)} {fmt_num(y + h - r)} "
        f"V{fmt_num(y + r)} A{fmt_num(r)} {fmt_num(r)} 0 0 1 {fmt_num(x + r)} {fmt_num(y)} Z"
    )


def circle_path(cx: float, cy: float, rx: float, ry: float | None = None) -> str:
    ry = rx if ry is None else ry
    return (
        f"M{fmt_num(cx - rx)} {fmt_num(cy)} "
        f"A{fmt_num(rx)} {fmt_num(ry)} 0 1 0 {fmt_num(cx + rx)} {fmt_num(cy)} "
        f"A{fmt_num(rx)} {fmt_num(ry)} 0 1 0 {fmt_num(cx - rx)} {fmt_num(cy)} Z"
    )


def convert_one(source: Path, out_file: Path, prefix: str) -> tuple[bool, str]:
    try:
        root = ET.parse(source).getroot()
    except Exception as exc:
        return False, f"parse: {exc}"
    viewbox = root.attrib.get("viewBox", "0 0 1024 1024").replace(",", " ").split()
    if len(viewbox) != 4:
        return False, "bad viewBox"
    _, _, vw, vh = (float(v) for v in viewbox)
    paths: list[str] = []
    skipped_groups: list[str] = []

    def inherit(parent: dict, node: ET.Element) -> dict:
        merged = dict(parent)
        for key in ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "fill-rule", "opacity"):
            value = node.attrib.get(key)
            if value is not None:
                merged[key] = value
        if "style" in node.attrib:
            for decl in node.attrib["style"].split(";"):
                if ":" in decl:
                    k, v = decl.split(":", 1)
                    if k.strip() in merged:
                        merged[k.strip()] = v.strip()
        return merged

    def append_shape(d: str, attrs: dict, extra_fill_type: bool = False) -> None:
        fill = attrs.get("fill", "currentColor")
        stroke = attrs.get("stroke", "none")
        fill_none = fill == "none"
        stroke_none = stroke in (None, "none")
        if fill_none and stroke_none:
            return
        parts = []
        if fill_none:
            parts.append('android:fillColor="#00000000"')
        elif extra_fill_type and attrs.get("fill-rule") == "evenodd":
            parts.append('android:fillColor="#FFFFFFFF"')
            parts.append('android:fillType="evenOdd"')
        else:
            parts.append('android:fillColor="#FFFFFFFF"')
        if not stroke_none:
            sw = attrs.get("stroke-width", "1")
            cap = attrs.get("stroke-linecap", "butt")
            join = attrs.get("stroke-linejoin", "miter")
            parts.append('android:strokeColor="#FFFFFFFF"')
            parts.append(f'android:strokeWidth="{sw}"')
            if cap in ("round", "square", "butt"):
                parts.append(f'android:strokeLineCap="{cap}"')
            if join in ("round", "bevel", "miter"):
                parts.append(f'android:strokeLineJoin="{join}"')
        parts.append(f'android:pathData="{clean_d(d)}"')
        paths.append("    <path\n        " + "\n        ".join(parts) + " />")

    def walk(node: ET.Element, inherited: dict) -> None:
        tag = node.tag.split("}")[-1]
        attrs = inherit(inherited, node)
        if "transform" in node.attrib:
            skipped_groups.append("transform")
        if tag in ("svg", "g"):
            for child in node:
                walk(child, attrs)
            return
        if tag in ("defs", "clipPath", "mask", "title", "metadata", "style"):
            return
        if tag == "path":
            d = node.attrib.get("d", "")
            if d:
                append_shape(d, attrs, extra_fill_type=True)
        elif tag == "rect":
            x = float(node.attrib.get("x", 0)); y = float(node.attrib.get("y", 0))
            w = float(node.attrib.get("width", 0)); h = float(node.attrib.get("height", 0))
            rx = float(node.attrib.get("rx", 0))
            if w > 0 and h > 0:
                append_shape(rect_path(x, y, w, h, rx), attrs)
        elif tag == "circle":
            cx = float(node.attrib.get("cx", 0)); cy = float(node.attrib.get("cy", 0)); r = float(node.attrib.get("r", 0))
            if r > 0:
                append_shape(circle_path(cx, cy, r), attrs)
        elif tag == "ellipse":
            cx = float(node.attrib.get("cx", 0)); cy = float(node.attrib.get("cy", 0))
            rx = float(node.attrib.get("rx", 0)); ry = float(node.attrib.get("ry", 0))
            if rx > 0 and ry > 0:
                append_shape(circle_path(cx, cy, rx, ry), attrs)
        elif tag == "line":
            x1 = float(node.attrib.get("x1", 0)); y1 = float(node.attrib.get("y1", 0))
            x2 = float(node.attrib.get("x2", 0)); y2 = float(node.attrib.get("y2", 0))
            append_shape(f"M{fmt_num(x1)} {fmt_num(y1)} L{fmt_num(x2)} {fmt_num(y2)}", attrs)
        elif tag in ("polyline", "polygon"):
            raw = re.findall(r"-?\d+(?:\.\d+)?", node.attrib.get("points", ""))
            pts = [float(v) for v in raw]
            if len(pts) >= 4:
                d = "M" + " L".join(f"{fmt_num(pts[i])} {fmt_num(pts[i + 1])}" for i in range(0, len(pts) - 1, 2))
                if tag == "polygon":
                    d += " Z"
                append_shape(d, attrs)

    root_attrs = {k: root.attrib[k] for k in ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "fill-rule") if k in root.attrib}
    walk(root, root_attrs)
    if not paths:
        return False, "no drawable paths" + (" (" + ",".join(set(skipped_groups)) + ")" if skipped_groups else "")
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp"\n    android:height="24dp"\n'
        f'    android:viewportWidth="{fmt_num(vw)}"\n'
        f'    android:viewportHeight="{fmt_num(vh)}">\n'
        + "\n".join(paths) + "\n</vector>\n"
    )
    out_file.write_text(xml, encoding="utf-8")
    note = " skipped:" + ",".join(set(skipped_groups)) if skipped_groups else ""
    return True, f"{len(paths)} paths{note}"


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("ic_qn*.xml"):
        old.unlink()
    jobs: list[tuple[str, Path, Path]] = []
    for f in sorted((ASSETS / "icons").glob("*.svg")):
        jobs.append(("ic_qn_" + f.stem.replace("-", "_"), f, f.with_suffix("")))
    for f in sorted((ASSETS / "editor-icons").glob("*.svg")):
        jobs.append(("ic_qne_" + f.stem.replace("-", "_"), f, f.with_suffix("")))
    for f in sorted((ASSETS / "icons" / "excalidraw").glob("*.svg")):
        if f.stem in EXCALIDRAW_NAMES:
            jobs.append(("ic_qnx_" + f.stem.replace("-", "_"), f, f.with_suffix("")))
    ok = 0
    failed: list[str] = []
    for name, src, _ in jobs:
        success, detail = convert_one(src, OUT / f"{name}.xml", name)
        if success:
            ok += 1
            if detail.startswith("0") or "skipped" in detail:
                print(f"{name}: {detail}")
        else:
            failed.append(f"{name} ({src.parent.name}/{src.name}): {detail}")
    print(f"converted {ok}/{len(jobs)} icons into {OUT}")
    for row in failed:
        print("FAILED", row)
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
