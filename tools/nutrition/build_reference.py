#!/usr/bin/env python3
"""Builds the app's nutrition reference from the curated files in nutrition/.

  nutrition/foods.csv        which CoFID 2021 row each food is (code and official name), its state
  nutrition/foods_fdc.csv    foods CoFID has no row or no figures for: which USDA FoodData Central food each is
  nutrition/names.csv        what a recipe calls them
  nutrition/portions.csv     which USDA FoodData Central portion says what one of a food, or a cup of it, weighs
  nutrition/weights_uk.csv   which line of a UK government sampling report says what one of a food weighs as bought
  android/core/src/main/resources/nutrition/reference.tsv   the app's copy (generated)

  --workbook PATH --fdc-foundation ZIP --fdc-sr ZIP --uk-fv2013 PDF --uk-fv2017 PDF --uk-eggs2012 PDF
                    read the figures from the CoFID 2021 workbook, the two FoodData Central downloads and the three
                    UK sampling reports and write reference.tsv. Each file must be the published one (SHA-256 pinned
                    below). Every CoFID code's food name, every FDC id's description, and every report line must be
                    the one the curated file says. The reports are read with poppler's `pdftotext -layout`.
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
import re
import subprocess
import sys
import unicodedata
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
FOODS = ROOT / "nutrition/foods.csv"
FDC_FOODS = ROOT / "nutrition/foods_fdc.csv"
NAMES = ROOT / "nutrition/names.csv"
PORTIONS = ROOT / "nutrition/portions.csv"
UK_WEIGHTS = ROOT / "nutrition/weights_uk.csv"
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
UK_REPORTS = {
    # key: (the file's name as published, its SHA-256, how the app cites it)
    "fv2013": (
        "Nutrient_analysis_of_fruit_and_vegetables_-_Sampling_Report.pdf",
        "4c5bc46ea7d05f58f767edf96c3857c4df47f6fb1842c5e760b77503fc73069e",
        "Department of Health, Nutrient analysis of fruit and vegetables: sampling report, 2013",
    ),
    "fv2017": (
        "fruit_and_vegetable_survey_2015_sampling_report.pdf",
        "8235bd7296178fe91737b9a15b390480f0dcce7226b461c3991b2c429f962a14",
        "Public Health England, Nutrient analysis survey of fresh and processed fruit and vegetables: sampling report, 2017",
    ),
    "eggs2012": (
        "Nutrient_analysis_of_eggs_Sampling_Report.pdf",
        "283be8a5724a05914b76205d0bb7928fcf085c948151c6ee87826456b78538b8",
        "Department of Health, Nutrient analysis of eggs: sampling report, 2012",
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
UK_SOURCE = (
    "Department of Health and Public Health England sampling reports (eggs 2012; fruit and vegetables 2013 and 2017); "
    "contains public sector information licensed under the Open Government Licence v3.0"
)
STATES = {"raw", "cooked", "dried", "canned", "canned_drained", "plain", "with_waste"}
CLASSES = {"", "seasoning"}
MEASURES = {"each", "clove", "stalk", "cup", "tbsp", "tsp", "ml"}
SIZES = {"", "small", "medium", "large", "extra large"}
# What a spoon's weight is of: nothing to tell apart, or the spice ground, whole, or a dried herb's leaves.
FORMS = {"", "ground", "whole", "leaves"}
# Sheet, and the column codes of its second header row.
PROXIMATES = ("1.3 Proximates", ["KCALS", "PROT", "FAT", "CHO", "STAR", "TOTSUG", "AOACFIB", "ENGFIB"])
FACTORS = ("1.2 Factors", ["Edible proportion", "Specific gravity"])
FOOD_COLUMNS = ["id", "cofid_code", "cofid_name", "concept", "state", "default", "class"]
VALUE_COLUMNS = [
    "kcal", "protein_g", "fat_g", "carbohydrate_monosaccharide_g", "starch_monosaccharide_g", "total_sugars_monosaccharide_g",
    "fibre_aoac_g", "fibre_nsp_g", "edible_proportion", "specific_gravity",
]
# A FoodData Central food's own figures. Carbohydrate is "by difference": it has the fibre in it, and is not CoFID's.
FDC_FOOD_COLUMNS = ["id", "fdc_id", "fdc_dataset", "fdc_description", "concept", "state", "default", "class"]
FDC_VALUE_COLUMNS = [
    "kcal", "kcal_nutrient", "protein_g", "fat_g", "carbohydrate_by_difference_g", "fibre_total_dietary_g", "fibre_nutrient",
]
# FoodData Central's nutrient ids (nutrient.csv). Energy: SR Legacy has one figure; Foundation Foods gives two, and the
# one by specific Atwater factors is the kind SR Legacy's is. Fibre: total dietary, by either AOAC method.
FDC_ENERGY = ["1008", "2048", "2047"]
FDC_FIBRE = ["1079", "2033"]
FDC_PROTEIN, FDC_FAT, FDC_CARBOHYDRATE = "1003", "1004", "1005"
FDC_NUTRIENT_NAMES = {
    "1008": ("Energy", "KCAL"),
    "2048": ("Energy (Atwater Specific Factors)", "KCAL"),
    "2047": ("Energy (Atwater General Factors)", "KCAL"),
    "1003": ("Protein", "G"),
    "1004": ("Total lipid (fat)", "G"),
    "1005": ("Carbohydrate, by difference", "G"),
    "1079": ("Fiber, total dietary", "G"),
    "2033": ("Total dietary fiber (AOAC 2011.25)", "G"),
}
PORTION_KEY = ["food_id", "measure", "size", "only", "form"]
PORTION_COLUMNS = PORTION_KEY + ["fdc_amount", "grams", "fdc_id", "fdc_dataset", "fdc_portion_id", "fdc_description", "fdc_unit", "fdc_modifier"]
UK_KEY = ["food_id", "measure", "size"]
UK_COLUMNS = UK_KEY + ["whole_grams", "edible_proportion", "report", "weight_line", "edible_line"]
# Every other CoFID row, to be found by its own name and chosen by hand: never what a recipe's words are read as.
EXTRA_COLUMNS = ["id", "cofid_code", "cofid_name", "state"]
# Alcoholic drinks are per 100 ml in CoFID, and what is left of them after cooking is unknown: none is in the table. They
# are its groups Q, and any other drink (groups P) with alcohol in it: an Irish coffee.
ALCOHOLIC_GROUPS, DRINK_GROUPS = ("Q",), ("P",)
NUMBER = re.compile(r"\d+(?:\.\d+)?")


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


def name_key(text: str) -> str:
    """As the app looks a name up (FoodNames.key): lower case, no accents, no punctuation, each word in the singular."""

    def singular(w: str) -> str:
        if len(w) <= 3:
            return w
        if w == "leaves":
            return "leaf"
        if w.endswith("ies"):
            return w[:-3] + "y"
        if w.endswith("oes"):
            return w[:-2]
        if w.endswith(("ss", "us", "is")):
            return w
        return w[:-1] if w.endswith("s") else w

    plain = "".join(c for c in unicodedata.normalize("NFD", text.lower()) if unicodedata.category(c) != "Mn")
    return " ".join(singular(w) for w in re.sub(r"[^a-z0-9%]+", " ", plain).split())


def extra_state(name: str) -> str:
    """The state a row's own name says, for a row nobody curated. A rule over the name, and nothing is matched by it."""
    n = name.lower()
    if "weighed with" in n or "weighed as" in n or "weighed whole" in n:
        return "with_waste"
    if "canned" in n and "drained" in n:
        return "canned_drained"
    if "canned" in n:
        return "canned"
    return "plain"


def extra_id(code: str, taken: set[str]) -> str:
    base = "cofid_" + re.sub(r"[^0-9a-z]+", "_", code.lower())
    out, n = base, 1
    while out in taken:
        n += 1
        out = f"{base}_{n}"
    taken.add(out)
    return out


def curated():
    foods, fdc_foods, names = read_csv(FOODS), read_csv(FDC_FOODS), read_csv(NAMES)
    portions, uk = read_csv(PORTIONS), read_csv(UK_WEIGHTS)
    problems = []
    every = foods + fdc_foods
    ids = [f["id"] for f in every]
    if len(ids) != len(set(ids)):
        problems.append("foods: duplicate ids")
    if any(i.startswith("cofid_") for i in ids):
        problems.append("foods: ids starting cofid_ are for rows nobody curated")
    concepts = {f["concept"] for f in every}
    for f in every:
        if f["state"] not in STATES:
            problems.append(f"{f['id']}: unknown state {f['state']}")
        if f["class"] not in CLASSES:
            problems.append(f"{f['id']}: unknown class {f['class']}")
        if f["default"] not in ("", "yes"):
            problems.append(f"{f['id']}: default must be yes or empty")
    for f in foods:
        if bool(f["cofid_code"]) != bool(f["cofid_name"]):
            problems.append(f"{f['id']}: a code and its food name go together")
    for f in fdc_foods:
        if f["fdc_dataset"] not in FDC or not f["fdc_id"].isdigit() or not f["fdc_description"]:
            problems.append(f"{f['id']}: a FoodData Central food is a dataset, an id and its description")
    by_concept: dict[str, list[dict[str, str]]] = {}
    for f in every:
        by_concept.setdefault(f["concept"], []).append(f)
    for concept, rows in by_concept.items():
        if sum(r["default"] == "yes" for r in rows) > 1:
            problems.append(f"{concept}: more than one default")
        if len({r["state"] for r in rows}) != len(rows):
            problems.append(f"{concept}: two foods in one state")
        if len({r["class"] for r in rows}) != 1:
            problems.append(f"{concept}: its foods are in two classes")
    seen: dict[str, str] = {}
    for n in names:
        key = name_key(n["name"])
        if not key or key in seen:
            problems.append(f"names.csv: {n['name']} is {seen.get(key, 'nothing')} again")
        seen[key] = n["name"]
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
        if p["measure"] not in MEASURES or p["size"] not in SIZES or p["only"] not in ("", "US") or p["form"] not in FORMS:
            problems.append(f"portions.csv: {key}: unknown measure, size, locale or form")
        if p["fdc_dataset"] not in FDC:
            problems.append(f"portions.csv: {key}: unknown dataset {p['fdc_dataset']}")
    uk_keys = set()
    for w in uk:
        key = tuple(w[c] for c in UK_KEY)
        if key in uk_keys:
            problems.append(f"weights_uk.csv: {key} twice")
        uk_keys.add(key)
        if w["food_id"] not in ids or w["measure"] != "each" or w["size"] not in SIZES or w["report"] not in UK_REPORTS:
            problems.append(f"weights_uk.csv: {key}: unknown food, measure, size or report")
        for col in ("weight_at", "edible_at"):
            if not w[col].isdigit():
                problems.append(f"weights_uk.csv: {key}: {col} is which number of its line, counted from 1")
    if problems:
        sys.exit("\n".join(problems))
    return foods, fdc_foods, names, portions, uk


def alcoholic_drink(group: str, alcohol: str) -> bool:
    """Alcohol that is not stated to be none counts as some: a drink with "N" for it is left out too."""
    return group.startswith(ALCOHOLIC_GROUPS) or (group.startswith(DRINK_GROUPS) and alcohol not in ("", "0", "0.0", "0.00"))


def read_workbook(path: Path):
    """Rows by code and food name together (the workbook gives one code, 13-669, to two foods), and those not drinks with
    alcohol in them, in its order."""
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != WORKBOOK_SHA256:
        sys.exit(f"{path}: not the published CoFID 2021 workbook (SHA-256 {digest})")
    import openpyxl  # only needed to regenerate

    wb = openpyxl.load_workbook(io.BytesIO(data), read_only=True, data_only=True)
    rows: dict[tuple[str, str], dict[str, str]] = {}
    order: list[tuple[str, str]] = []
    for (sheet, wanted), header_row in ((PROXIMATES, 1), (FACTORS, 0)):
        it = wb[sheet].iter_rows(values_only=True)
        head = [next(it), next(it), next(it)]
        col = {name: head[header_row].index(name) for name in wanted}
        group = head[0].index("Group")
        alcohol = head[header_row].index("ALCO") if sheet == PROXIMATES[0] else None
        for r in it:
            code = cell_text(r[0])
            if not code:
                continue
            key = (code, cell_text(r[1]))
            if alcohol is not None and not alcoholic_drink(cell_text(r[group]), cell_text(r[alcohol])):
                order.append(key)
            row = rows.setdefault(key, {})
            for name, i in col.items():
                if name in row:
                    sys.exit(f"{code} {cell_text(r[1])}: twice in {sheet}")
                row[name] = cell_text(r[i])
    return rows, order


def read_fdc(dataset: str, path: Path):
    """A FoodData Central download: its own foods' descriptions, their portions with the unit's name, and their figures."""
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
    nutrients = {r["id"]: (r["name"], r["unit_name"]) for r in table("nutrient.csv")}
    for nid, what in FDC_NUTRIENT_NAMES.items():
        if nutrients.get(nid) != what:
            sys.exit(f"{name}: nutrient {nid} is {nutrients.get(nid)}, not {what}")
    foods = {r["fdc_id"]: r["description"] for r in table("food.csv") if r["data_type"] == data_type}
    portions: dict[str, list[dict[str, str]]] = {}
    for r in table("food_portion.csv"):
        if r["fdc_id"] in foods:
            portions.setdefault(r["fdc_id"], []).append(dict(r, unit=units[r["measure_unit_id"]]))
    figures: dict[str, dict[str, str]] = {}
    for r in table("food_nutrient.csv"):
        if r["fdc_id"] in foods and r["nutrient_id"] in FDC_NUTRIENT_NAMES:
            of = figures.setdefault(r["fdc_id"], {})
            if r["nutrient_id"] in of:
                sys.exit(f"{name}: FDC {r['fdc_id']} has nutrient {r['nutrient_id']} twice")
            of[r["nutrient_id"]] = r["amount"].strip()
    return foods, portions, figures


def fdc_values(figures: dict[str, str]) -> list[str]:
    """One FoodData Central food's figures, each as the download has it; a figure it doesn't give is an empty cell."""
    energy = next((n for n in FDC_ENERGY if n in figures), "")
    fibre = next((n for n in FDC_FIBRE if n in figures), "")
    return [
        figures.get(energy, ""), energy, figures.get(FDC_PROTEIN, ""), figures.get(FDC_FAT, ""),
        figures.get(FDC_CARBOHYDRATE, ""), figures.get(fibre, ""), fibre,
    ]


def squeeze(line: str) -> str:
    return " ".join(line.split())


def read_report(key: str, path: Path) -> list[str]:
    """A sampling report's lines, as `pdftotext -layout` gives them, with runs of spaces made one."""
    name, sha, _ = UK_REPORTS[key]
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != sha:
        sys.exit(f"{path}: not {name} as published (SHA-256 {digest})")
    text = subprocess.run(["pdftotext", "-layout", str(path), "-"], check=True, capture_output=True).stdout.decode("utf-8")
    return [squeeze(line) for line in text.splitlines()]


def uk_weight(w: dict[str, str], lines: list[str]) -> tuple[str, str]:
    """The weight of one as bought and the proportion of it that is eaten, each the report's own number, from its own line."""
    key = tuple(w[c] for c in UK_KEY)
    at = [i for i, line in enumerate(lines) if line == w["weight_line"]]
    if len(at) != 1:
        sys.exit(f"weights_uk.csv {key}: {len(at)} lines of {w['report']} say '{w['weight_line']}'")
    # The proportion is of the same sample: the first such line at or after the weight's, before the next sample.
    after = next((i for i in range(at[0], min(at[0] + 12, len(lines))) if lines[i] == w["edible_line"]), None)
    if after is None:
        sys.exit(f"weights_uk.csv {key}: no line '{w['edible_line']}' follows the weight in {w['report']}")
    if any(lines[i].startswith("Sample ") for i in range(at[0] + 1, after)):
        sys.exit(f"weights_uk.csv {key}: the proportion is another sample's")

    def number(line: str, which: str) -> str:
        found = NUMBER.findall(line)
        if int(which) > len(found):
            sys.exit(f"weights_uk.csv {key}: '{line}' has no number {which}")
        return found[int(which) - 1]

    return number(w["weight_line"], w["weight_at"]), number(w["edible_line"], w["edible_at"])


def body(foods, fdc_foods, names, portions, uk, values, fdc_vals, grams, uk_vals, extras) -> str:
    out = io.StringIO()
    for f in foods:
        out.write("\t".join(["F"] + [f[c] for c in FOOD_COLUMNS] + values[f["id"]]) + "\n")
    for f in fdc_foods:
        out.write("\t".join(["U"] + [f[c] for c in FDC_FOOD_COLUMNS] + fdc_vals[f["id"]]) + "\n")
    for p in portions:
        g, portion_id = grams[tuple(p[c] for c in PORTION_KEY)]
        out.write("\t".join(
            ["P"] + [p[c] for c in PORTION_KEY] +
            [p["fdc_amount"], g, p["fdc_id"], p["fdc_dataset"], portion_id, p["fdc_description"], p["fdc_unit"], p["fdc_modifier"]]
        ) + "\n")
    for w in uk:
        whole, edible = uk_vals[tuple(w[c] for c in UK_KEY)]
        out.write("\t".join(["W"] + [w[c] for c in UK_KEY] + [whole, edible, w["report"], w["weight_line"], w["edible_line"]]) + "\n")
    for n in names:
        out.write(f"N\t{n['name']}\t{n['concepts']}\n")
    for x in extras:
        out.write("\t".join(["X"] + x) + "\n")
    return out.getvalue()


def render(text: str) -> str:
    version = "cofid2021-" + hashlib.sha256(text.encode("utf-8")).hexdigest()[:12]
    head = [
        "# Generated by tools/nutrition/build_reference.py from nutrition/*.csv, the CoFID 2021 workbook, FoodData Central "
        "and three UK sampling reports. Do not edit.",
        f"#version\t{version}",
        f"#edition\t{EDITION}",
        f"#source\t{SOURCE}",
        f"#portion_source\t{PORTION_SOURCE}",
        f"#uk_source\t{UK_SOURCE}",
        f"#workbook_sha256\t{WORKBOOK_SHA256}",
    ] + [f"#fdc_{k}_sha256\t{v[1]}" for k, v in FDC.items()] + [f"#uk_{k}_sha256\t{v[1]}" for k, v in UK_REPORTS.items()] + [
        f"#uk_{k}\t{v[2]}" for k, v in UK_REPORTS.items()
    ] + [
        "#columns\tF\t" + "\t".join(FOOD_COLUMNS + VALUE_COLUMNS),
        "#columns\tU\t" + "\t".join(FDC_FOOD_COLUMNS + FDC_VALUE_COLUMNS),
        "#columns\tP\t" + "\t".join(PORTION_COLUMNS),
        "#columns\tW\t" + "\t".join(UK_COLUMNS),
        "#columns\tX\t" + "\t".join(EXTRA_COLUMNS + VALUE_COLUMNS),
    ]
    return "\n".join(head) + "\n" + text


def generate(workbook: Path, fdc_paths: dict[str, Path], uk_paths: dict[str, Path]) -> None:
    foods, fdc_foods, names, portions, uk = curated()
    wb, order = read_workbook(workbook)
    columns = PROXIMATES[1] + FACTORS[1]
    values = {}
    for f in foods:
        if not f["cofid_code"]:
            values[f["id"]] = [""] * len(VALUE_COLUMNS)
            continue
        row = wb.get((f["cofid_code"], f["cofid_name"]))
        if row is None:
            there = [name for code, name in wb if code == f["cofid_code"]]
            sys.exit(f"{f['id']}: no row {f['cofid_code']} '{f['cofid_name']}' in the workbook (that code is {there})")
        if len(row) != len(columns):
            sys.exit(f"{f['id']}: {f['cofid_code']} is not in both sheets")
        values[f["id"]] = [row[c] for c in columns]
    fdc = {k: read_fdc(k, p) for k, p in fdc_paths.items()}
    fdc_vals = {}
    for f in fdc_foods:
        fdc_names, _, figures = fdc[f["fdc_dataset"]]
        if fdc_names.get(f["fdc_id"]) != f["fdc_description"]:
            sys.exit(f"foods_fdc.csv {f['id']}: FDC {f['fdc_id']} is '{fdc_names.get(f['fdc_id'])}', not '{f['fdc_description']}'")
        fdc_vals[f["id"]] = fdc_values(figures.get(f["fdc_id"], {}))
        if not fdc_vals[f["id"]][0]:
            sys.exit(f"foods_fdc.csv {f['id']}: FDC {f['fdc_id']} has no energy figure")
    grams = {}
    for p in portions:
        key = tuple(p[c] for c in PORTION_KEY)
        fdc_names, fdc_portions, _ = fdc[p["fdc_dataset"]]
        if fdc_names.get(p["fdc_id"]) != p["fdc_description"]:
            sys.exit(f"portions.csv {key}: FDC {p['fdc_id']} is '{fdc_names.get(p['fdc_id'])}', not '{p['fdc_description']}'")
        rows = [
            r for r in fdc_portions.get(p["fdc_id"], [])
            if r["amount"] == p["fdc_amount"] and r["unit"] == p["fdc_unit"] and r["modifier"] == p["fdc_modifier"]
        ]
        if len(rows) != 1:
            sys.exit(f"portions.csv {key}: {len(rows)} portions of FDC {p['fdc_id']} are '{p['fdc_amount']} {p['fdc_unit']} {p['fdc_modifier']}'")
        grams[key] = (rows[0]["gram_weight"].strip(), rows[0]["id"])
    reports = {k: read_report(k, p) for k, p in uk_paths.items()}
    uk_vals = {tuple(w[c] for c in UK_KEY): uk_weight(w, reports[w["report"]]) for w in uk}
    curated_rows = {(f["cofid_code"], f["cofid_name"]) for f in foods if f["cofid_code"]}
    taken: set[str] = set()
    extras = []
    for code, name in order:
        if (code, name) in curated_rows:
            continue
        row = wb[(code, name)]
        if len(row) != len(columns):
            sys.exit(f"{code} {name}: not in both sheets")
        extras.append([extra_id(code, taken), code, name, extra_state(name)] + [row[c] for c in columns])
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(render(body(foods, fdc_foods, names, portions, uk, values, fdc_vals, grams, uk_vals, extras)), encoding="utf-8")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(foods)} CoFID foods, {len(fdc_foods)} FoodData Central foods, "
        f"{len(extras)} more CoFID rows to search, {len(portions)} portions, {len(uk)} UK weights, {len(names)} names"
    )


def check() -> None:
    foods, fdc_foods, names, portions, uk = curated()
    if not OUT.exists():
        sys.exit(f"{OUT.relative_to(ROOT)} is missing: run with the source files")
    lines = OUT.read_text(encoding="utf-8").split("\n")
    version = next(line.split("\t")[1] for line in lines if line.startswith("#version\t"))
    text = "".join(line + "\n" for line in lines if line and not line.startswith("#"))
    if version != "cofid2021-" + hashlib.sha256(text.encode("utf-8")).hexdigest()[:12]:
        sys.exit("reference.tsv was edited by hand: its version is not its content's")
    values, fdc_vals, grams, uk_vals, extras = {}, {}, {}, {}, []
    for line in text.splitlines():
        f = line.split("\t")
        if f[0] == "F":
            values[f[1]] = f[1 + len(FOOD_COLUMNS):1 + len(FOOD_COLUMNS) + len(VALUE_COLUMNS)]
        elif f[0] == "U":
            fdc_vals[f[1]] = f[1 + len(FDC_FOOD_COLUMNS):1 + len(FDC_FOOD_COLUMNS) + len(FDC_VALUE_COLUMNS)]
        elif f[0] == "P":
            row = dict(zip(PORTION_COLUMNS, f[1:]))
            grams[tuple(row[c] for c in PORTION_KEY)] = (row["grams"], row["fdc_portion_id"])
        elif f[0] == "W":
            row = dict(zip(UK_COLUMNS, f[1:]))
            uk_vals[tuple(row[c] for c in UK_KEY)] = (row["whole_grams"], row["edible_proportion"])
        elif f[0] == "X":
            extras.append(f[1:])
    missing = (
        [f["id"] for f in foods if f["id"] not in values] + [f["id"] for f in fdc_foods if f["id"] not in fdc_vals] +
        [p["food_id"] for p in portions if tuple(p[c] for c in PORTION_KEY) not in grams] +
        [w["food_id"] for w in uk if tuple(w[c] for c in UK_KEY) not in uk_vals]
    )
    if missing:
        sys.exit(f"reference.tsv is stale: no {missing[:5]}")
    if body(foods, fdc_foods, names, portions, uk, values, fdc_vals, grams, uk_vals, extras) != text:
        sys.exit("reference.tsv is stale: run tools/nutrition/build_reference.py with the source files")
    # A row nobody curated is known by its code, is in no curated file, and says its own state.
    curated_rows = {(f["cofid_code"], f["cofid_name"]) for f in foods if f["cofid_code"]}
    taken: set[str] = set()
    for x in extras:
        if len(x) != len(EXTRA_COLUMNS) + len(VALUE_COLUMNS) or (x[1], x[2]) in curated_rows:
            sys.exit(f"reference.tsv: {x[:3]} is not a row to search")
        if x[0] != extra_id(x[1], taken) or x[3] != extra_state(x[2]):
            sys.exit(f"reference.tsv: {x[:4]} is not what its code and name make it")
    print(
        f"nutrition reference {version}: {len(foods)} CoFID foods, {len(fdc_foods)} FoodData Central foods, "
        f"{len(extras)} more CoFID rows to search, {len(portions)} portions, {len(uk)} UK weights, {len(names)} names, fresh"
    )


def main() -> None:
    args = sys.argv[1:]
    flags = ["--workbook", "--fdc-foundation", "--fdc-sr", "--uk-fv2013", "--uk-fv2017", "--uk-eggs2012"]
    if args == ["--check"]:
        check()
    elif len(args) == 12 and args[0::2] == flags:
        generate(
            Path(args[1]),
            {"foundation": Path(args[3]), "sr_legacy": Path(args[5])},
            {"fv2013": Path(args[7]), "fv2017": Path(args[9]), "eggs2012": Path(args[11])},
        )
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
