#!/usr/bin/env python3
"""Builds the app's nutrition reference from the curated files in nutrition/.

  nutrition/foods.csv      which CoFID 2021 row each food is (code and official name), its state
  nutrition/names.csv      what a recipe calls them
  nutrition/densities.csv  the few g/ml figures CoFID does not give
  android/core/src/main/resources/nutrition/reference.tsv   the app's copy (generated)

  --workbook PATH   read the values from the CoFID 2021 workbook and write reference.tsv.
                    The file must be the published one (its SHA-256 is pinned below), and every
                    code's food name must be the one foods.csv says: a row is known by both.
  --check           no workbook needed: reference.tsv still says what the curated files say, and
                    nobody edited a value by hand (verify.sh runs this).

No value is typed in here or anywhere else: a figure in reference.tsv is the workbook's cell, as text.
"Tr" (trace), "N" (not known) and an empty cell are kept as they are; none of them is a zero.
See nutrition/SOURCES.md, and tools/nutrition/verify_reference.py for the second, separate reading.
"""

from __future__ import annotations

import csv
import hashlib
import io
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
FOODS = ROOT / "nutrition/foods.csv"
NAMES = ROOT / "nutrition/names.csv"
DENSITIES = ROOT / "nutrition/densities.csv"
OUT = ROOT / "android/core/src/main/resources/nutrition/reference.tsv"

WORKBOOK_SHA256 = "436e9445ef2adb2a75f3d7edd51302de3adad25385f9795fc94ba58bd030e97d"
EDITION = "CoFID 2021"
SOURCE = (
    "McCance and Widdowson's The Composition of Foods Integrated Dataset 2021, Public Health England; "
    "contains public sector information licensed under the Open Government Licence v3.0"
)
STATES = {"raw", "cooked", "dried", "canned", "canned_drained", "plain", "with_waste"}
CLASSES = {"", "seasoning"}
# Sheet, and the column codes of its second header row.
PROXIMATES = ("1.3 Proximates", ["KCALS", "PROT", "FAT", "CHO", "AOACFIB", "ENGFIB"])
FACTORS = ("1.2 Factors", ["Edible proportion", "Specific gravity"])
FOOD_COLUMNS = ["id", "cofid_code", "cofid_name", "concept", "state", "default", "class"]
VALUE_COLUMNS = ["kcal", "protein_g", "fat_g", "carbohydrate_g", "fibre_aoac_g", "fibre_nsp_g", "edible_proportion", "specific_gravity"]


def cell_text(v) -> str:
    """A cell as text. The workbook holds most figures as text; a few are numbers, some with float noise."""
    if v is None:
        return ""
    if isinstance(v, (int, float)):
        s = f"{round(float(v), 4):.4f}".rstrip("0").rstrip(".")
        return s or "0"
    return str(v).strip()


def read_csv(path: Path) -> list[dict[str, str]]:
    with path.open(newline="", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def curated() -> tuple[list[dict[str, str]], list[dict[str, str]], dict[str, dict[str, str]]]:
    foods, names, dens = read_csv(FOODS), read_csv(NAMES), read_csv(DENSITIES)
    problems = []
    ids = [f["id"] for f in foods]
    if len(ids) != len(set(ids)):
        problems.append("foods.csv: duplicate ids")
    concepts = {f["concept"] for f in foods}
    for f in foods:
        if f["state"] not in STATES:
            problems.append(f"{f['id']}: unknown state {f['state']}")
        if f["class"] not in CLASSES:
            problems.append(f"{f['id']}: unknown class {f['class']}")
        if f["default"] not in ("", "yes"):
            problems.append(f"{f['id']}: default must be yes or empty")
        if bool(f["cofid_code"]) != bool(f["cofid_name"]):
            problems.append(f"{f['id']}: a code and its food name go together")
    by_concept: dict[str, list[dict[str, str]]] = {}
    for f in foods:
        by_concept.setdefault(f["concept"], []).append(f)
    for concept, rows in by_concept.items():
        if sum(r["default"] == "yes" for r in rows) > 1:
            problems.append(f"{concept}: more than one default")
        if len({r["state"] for r in rows}) != len(rows):
            problems.append(f"{concept}: two foods in one state")
        if len({r["class"] for r in rows}) != 1:
            problems.append(f"{concept}: its foods are in two classes")
    seen = set()
    for n in names:
        if n["name"] in seen:
            problems.append(f"names.csv: {n['name']} twice")
        seen.add(n["name"])
        for c in n["concepts"].split("|"):
            if c not in concepts:
                problems.append(f"names.csv: {n['name']} names an unknown food {c}")
    for d in dens:
        if d["food_id"] not in ids:
            problems.append(f"densities.csv: unknown food {d['food_id']}")
        if not 0.2 <= float(d["g_per_ml"]) <= 2.0:
            problems.append(f"densities.csv: {d['food_id']} is not a density")
    if problems:
        sys.exit("\n".join(problems))
    return foods, names, {d["food_id"]: d for d in dens}


def read_workbook(path: Path) -> dict[tuple[str, str], dict[str, str]]:
    """Rows by code and food name together: the workbook gives one code (13-669) to two foods."""
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != WORKBOOK_SHA256:
        sys.exit(f"{path}: not the published CoFID 2021 workbook (SHA-256 {digest})")
    import openpyxl  # only needed to regenerate

    wb = openpyxl.load_workbook(io.BytesIO(data), read_only=True, data_only=True)
    rows: dict[tuple[str, str], dict[str, str]] = {}
    for (sheet, wanted), header_row in ((PROXIMATES, 1), (FACTORS, 0)):
        it = wb[sheet].iter_rows(values_only=True)
        head = [next(it), next(it), next(it)]
        col = {name: head[header_row].index(name) for name in wanted}
        for r in it:
            code = cell_text(r[0])
            if not code:
                continue
            row = rows.setdefault((code, cell_text(r[1])), {})
            for name, i in col.items():
                if name in row:
                    sys.exit(f"{code} {cell_text(r[1])}: twice in {sheet}")
                row[name] = cell_text(r[i])
    return rows


def body(foods, names, dens, values: dict[str, list[str]]) -> str:
    out = io.StringIO()
    for f in foods:
        d = dens.get(f["id"])
        out.write("\t".join(
            ["F"] + [f[c] for c in FOOD_COLUMNS] + values[f["id"]] + [d["g_per_ml"] if d else "", d["source_ref"] if d else ""]
        ) + "\n")
    for n in names:
        out.write(f"N\t{n['name']}\t{n['concepts']}\n")
    return out.getvalue()


def render(text: str) -> str:
    version = "cofid2021-" + hashlib.sha256(text.encode("utf-8")).hexdigest()[:12]
    head = [
        "# Generated by tools/nutrition/build_reference.py from nutrition/*.csv and the CoFID 2021 workbook. Do not edit.",
        f"#version\t{version}",
        f"#edition\t{EDITION}",
        f"#source\t{SOURCE}",
        f"#workbook_sha256\t{WORKBOOK_SHA256}",
        "#columns\tF\t" + "\t".join(FOOD_COLUMNS + VALUE_COLUMNS + ["density_g_per_ml", "density_source"]),
    ]
    return "\n".join(head) + "\n" + text


def generate(workbook: Path) -> None:
    foods, names, dens = curated()
    wb = read_workbook(workbook)
    values = {}
    for f in foods:
        if not f["cofid_code"]:
            values[f["id"]] = [""] * len(VALUE_COLUMNS)
            continue
        row = wb.get((f["cofid_code"], f["cofid_name"]))
        if row is None:
            there = [name for code, name in wb if code == f["cofid_code"]]
            sys.exit(f"{f['id']}: no row {f['cofid_code']} '{f['cofid_name']}' in the workbook (that code is {there})")
        if len(row) != len(PROXIMATES[1]) + len(FACTORS[1]):
            sys.exit(f"{f['id']}: {f['cofid_code']} is not in both sheets")
        values[f["id"]] = [row[c] for c in PROXIMATES[1] + FACTORS[1]]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(render(body(foods, names, dens, values)), encoding="utf-8")
    print(f"wrote {OUT.relative_to(ROOT)}: {len(foods)} foods, {len(names)} names")


def check() -> None:
    foods, names, dens = curated()
    if not OUT.exists():
        sys.exit(f"{OUT.relative_to(ROOT)} is missing: run with --workbook")
    lines = OUT.read_text(encoding="utf-8").split("\n")
    version = next(line.split("\t")[1] for line in lines if line.startswith("#version\t"))
    text = "".join(line + "\n" for line in lines if line and not line.startswith("#"))
    if version != "cofid2021-" + hashlib.sha256(text.encode("utf-8")).hexdigest()[:12]:
        sys.exit("reference.tsv was edited by hand: its version is not its content's")
    values = {}
    for line in text.splitlines():
        f = line.split("\t")
        if f[0] == "F":
            values[f[1]] = f[1 + len(FOOD_COLUMNS):1 + len(FOOD_COLUMNS) + len(VALUE_COLUMNS)]
    missing = [f["id"] for f in foods if f["id"] not in values]
    if missing:
        sys.exit(f"reference.tsv is stale: no {missing[:5]}")
    if body(foods, names, dens, values) != text:
        sys.exit("reference.tsv is stale: run tools/nutrition/build_reference.py --workbook <CoFID 2021 .xlsx>")
    print(f"nutrition reference {version}: {len(foods)} foods, {len(names)} names, fresh")


def main() -> None:
    args = sys.argv[1:]
    if args == ["--check"]:
        check()
    elif len(args) == 2 and args[0] == "--workbook":
        generate(Path(args[1]))
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
