#!/usr/bin/env python3
"""Builds the app's nutrition reference from the curated files in nutrition/.

  nutrition/foods.csv      which CoFID 2021 row each food is (code and official name), its state
  nutrition/names.csv      what a recipe calls them
  nutrition/portions.csv   which USDA FoodData Central portion says what one of a food, or a cup of it, weighs
  android/core/src/main/resources/nutrition/reference.tsv   the app's copy (generated)

  --workbook PATH --fdc-foundation ZIP --fdc-sr ZIP
                    read the figures from the CoFID 2021 workbook and the two FoodData Central downloads and
                    write reference.tsv. Each file must be the published one (SHA-256 pinned below). Every CoFID
                    code's food name, and every FDC id's description, must be the one the curated file says.
  --check           no source files needed: reference.tsv still says what the curated files say, and nobody
                    edited a figure by hand (verify.sh runs this).

No figure is typed in here or anywhere else: a figure in reference.tsv is the source's own cell, as text.
"Tr" (trace), "N" (not known) and an empty cell are kept as they are; none of them is a zero.
See nutrition/SOURCES.md, and tools/nutrition/verify_reference.py for the second, separate reading.
"""

from __future__ import annotations

import csv
import hashlib
import io
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
FOODS = ROOT / "nutrition/foods.csv"
NAMES = ROOT / "nutrition/names.csv"
PORTIONS = ROOT / "nutrition/portions.csv"
OUT = ROOT / "android/core/src/main/resources/nutrition/reference.tsv"

WORKBOOK_SHA256 = "436e9445ef2adb2a75f3d7edd51302de3adad25385f9795fc94ba58bd030e97d"
FDC = {
    # dataset: (the download's name, its SHA-256, the data_type of its own foods)
    "foundation": (
        "FoodData_Central_foundation_food_csv_2025-12-18.zip",
        "3850de85effd6d9aa471f48aab2a76c20f9bc5feb3f2f52c8ce693f9cf75d52b",
        "foundation_food",
    ),
    "sr_legacy": (
        "FoodData_Central_sr_legacy_food_csv_2018-04.zip",
        "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0",
        "sr_legacy_food",
    ),
}
EDITION = "CoFID 2021"
SOURCE = (
    "McCance and Widdowson's The Composition of Foods Integrated Dataset 2021, Public Health England; "
    "contains public sector information licensed under the Open Government Licence v3.0"
)
PORTION_SOURCE = (
    "U.S. Department of Agriculture, Agricultural Research Service. FoodData Central (Foundation Foods December 2025, "
    "SR Legacy April 2018). fdc.nal.usda.gov. Public domain, CC0 1.0"
)
STATES = {"raw", "cooked", "dried", "canned", "canned_drained", "plain", "with_waste"}
CLASSES = {"", "seasoning"}
MEASURES = {"each", "clove", "stalk", "cup", "tbsp", "tsp", "ml"}
SIZES = {"", "small", "medium", "large", "extra large"}
# Sheet, and the column codes of its second header row.
PROXIMATES = ("1.3 Proximates", ["KCALS", "PROT", "FAT", "CHO", "STAR", "TOTSUG", "AOACFIB", "ENGFIB"])
FACTORS = ("1.2 Factors", ["Edible proportion", "Specific gravity"])
FOOD_COLUMNS = ["id", "cofid_code", "cofid_name", "concept", "state", "default", "class"]
VALUE_COLUMNS = [
    "kcal", "protein_g", "fat_g", "carbohydrate_monosaccharide_g", "starch_monosaccharide_g", "total_sugars_monosaccharide_g",
    "fibre_aoac_g", "fibre_nsp_g", "edible_proportion", "specific_gravity",
]
PORTION_KEY = ["food_id", "measure", "size", "only"]
PORTION_COLUMNS = PORTION_KEY + ["fdc_amount", "grams", "fdc_id", "fdc_dataset", "fdc_portion_id", "fdc_description", "fdc_unit", "fdc_modifier"]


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


def curated():
    foods, names, portions = read_csv(FOODS), read_csv(NAMES), read_csv(PORTIONS)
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
    keys = set()
    for p in portions:
        key = tuple(p[c] for c in PORTION_KEY)
        if key in keys:
            problems.append(f"portions.csv: {key} twice")
        keys.add(key)
        if p["food_id"] not in ids:
            problems.append(f"portions.csv: unknown food {p['food_id']}")
        if p["measure"] not in MEASURES or p["size"] not in SIZES or p["only"] not in ("", "US"):
            problems.append(f"portions.csv: {key}: unknown measure, size or locale")
        if p["fdc_dataset"] not in FDC:
            problems.append(f"portions.csv: {key}: unknown dataset {p['fdc_dataset']}")
    if problems:
        sys.exit("\n".join(problems))
    return foods, names, portions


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


def read_fdc(dataset: str, path: Path):
    """A FoodData Central download: its own foods' descriptions, and their portions with the unit's name."""
    name, sha, data_type = FDC[dataset]
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != sha:
        sys.exit(f"{path}: not {name} as published (SHA-256 {digest})")
    z = zipfile.ZipFile(io.BytesIO(data))

    def table(file: str):
        member = next(n for n in z.namelist() if n.endswith("/" + file) or n == file)
        return csv.DictReader(io.TextIOWrapper(z.open(member), encoding="utf-8", newline=""))

    units = {r["id"]: r["name"] for r in table("measure_unit.csv")}
    foods = {r["fdc_id"]: r["description"] for r in table("food.csv") if r["data_type"] == data_type}
    portions: dict[str, list[dict[str, str]]] = {}
    for r in table("food_portion.csv"):
        if r["fdc_id"] in foods:
            portions.setdefault(r["fdc_id"], []).append(dict(r, unit=units[r["measure_unit_id"]]))
    return foods, portions


def body(foods, names, portions, values: dict[str, list[str]], grams: dict[tuple, tuple[str, str]]) -> str:
    out = io.StringIO()
    for f in foods:
        out.write("\t".join(["F"] + [f[c] for c in FOOD_COLUMNS] + values[f["id"]]) + "\n")
    for p in portions:
        g, portion_id = grams[tuple(p[c] for c in PORTION_KEY)]
        out.write("\t".join(
            ["P"] + [p[c] for c in PORTION_KEY] +
            [p["fdc_amount"], g, p["fdc_id"], p["fdc_dataset"], portion_id, p["fdc_description"], p["fdc_unit"], p["fdc_modifier"]]
        ) + "\n")
    for n in names:
        out.write(f"N\t{n['name']}\t{n['concepts']}\n")
    return out.getvalue()


def render(text: str) -> str:
    version = "cofid2021-" + hashlib.sha256(text.encode("utf-8")).hexdigest()[:12]
    head = [
        "# Generated by tools/nutrition/build_reference.py from nutrition/*.csv, the CoFID 2021 workbook and FoodData Central. Do not edit.",
        f"#version\t{version}",
        f"#edition\t{EDITION}",
        f"#source\t{SOURCE}",
        f"#portion_source\t{PORTION_SOURCE}",
        f"#workbook_sha256\t{WORKBOOK_SHA256}",
    ] + [f"#fdc_{k}_sha256\t{v[1]}" for k, v in FDC.items()] + [
        "#columns\tF\t" + "\t".join(FOOD_COLUMNS + VALUE_COLUMNS),
        "#columns\tP\t" + "\t".join(PORTION_COLUMNS),
    ]
    return "\n".join(head) + "\n" + text


def generate(workbook: Path, fdc_paths: dict[str, Path]) -> None:
    foods, names, portions = curated()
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
    fdc = {k: read_fdc(k, p) for k, p in fdc_paths.items()}
    grams = {}
    for p in portions:
        key = tuple(p[c] for c in PORTION_KEY)
        fdc_foods, fdc_portions = fdc[p["fdc_dataset"]]
        if fdc_foods.get(p["fdc_id"]) != p["fdc_description"]:
            sys.exit(f"portions.csv {key}: FDC {p['fdc_id']} is '{fdc_foods.get(p['fdc_id'])}', not '{p['fdc_description']}'")
        rows = [
            r for r in fdc_portions.get(p["fdc_id"], [])
            if r["amount"] == p["fdc_amount"] and r["unit"] == p["fdc_unit"] and r["modifier"] == p["fdc_modifier"]
        ]
        if len(rows) != 1:
            sys.exit(f"portions.csv {key}: {len(rows)} portions of FDC {p['fdc_id']} are '{p['fdc_amount']} {p['fdc_unit']} {p['fdc_modifier']}'")
        grams[key] = (rows[0]["gram_weight"].strip(), rows[0]["id"])
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(render(body(foods, names, portions, values, grams)), encoding="utf-8")
    print(f"wrote {OUT.relative_to(ROOT)}: {len(foods)} foods, {len(portions)} portions, {len(names)} names")


def check() -> None:
    foods, names, portions = curated()
    if not OUT.exists():
        sys.exit(f"{OUT.relative_to(ROOT)} is missing: run with the source files")
    lines = OUT.read_text(encoding="utf-8").split("\n")
    version = next(line.split("\t")[1] for line in lines if line.startswith("#version\t"))
    text = "".join(line + "\n" for line in lines if line and not line.startswith("#"))
    if version != "cofid2021-" + hashlib.sha256(text.encode("utf-8")).hexdigest()[:12]:
        sys.exit("reference.tsv was edited by hand: its version is not its content's")
    values, grams = {}, {}
    for line in text.splitlines():
        f = line.split("\t")
        if f[0] == "F":
            values[f[1]] = f[1 + len(FOOD_COLUMNS):1 + len(FOOD_COLUMNS) + len(VALUE_COLUMNS)]
        elif f[0] == "P":
            row = dict(zip(PORTION_COLUMNS, f[1:]))
            grams[tuple(row[c] for c in PORTION_KEY)] = (row["grams"], row["fdc_portion_id"])
    missing = [f["id"] for f in foods if f["id"] not in values] + [p["food_id"] for p in portions if tuple(p[c] for c in PORTION_KEY) not in grams]
    if missing:
        sys.exit(f"reference.tsv is stale: no {missing[:5]}")
    if body(foods, names, portions, values, grams) != text:
        sys.exit("reference.tsv is stale: run tools/nutrition/build_reference.py with the source files")
    print(f"nutrition reference {version}: {len(foods)} foods, {len(portions)} portions, {len(names)} names, fresh")


def main() -> None:
    args = sys.argv[1:]
    if args == ["--check"]:
        check()
    elif len(args) == 6 and args[0::2] == ["--workbook", "--fdc-foundation", "--fdc-sr"]:
        generate(Path(args[1]), {"foundation": Path(args[3]), "sr_legacy": Path(args[5])})
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
