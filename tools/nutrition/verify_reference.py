#!/usr/bin/env python3
"""A second reading of the CoFID 2021 workbook, to compare with the app's nutrition reference.

  tools/nutrition/verify_reference.py --workbook PATH --fdc-foundation ZIP --fdc-sr ZIP --uk-fv2013 PDF --uk-fv2017 PDF
                                      --uk-eggs2012 PDF [--report PATH] [--search-report PATH]

build_reference.py reads the workbook with openpyxl. This reads the same file another way: the .xlsx is a
zip of XML, and the sheets and their shared strings are parsed here directly. Every food in reference.tsv
is then looked up by its code, and its name and each of its ten figures compared, cell for cell. Each portion
weight is looked up in its FoodData Central download by the portion's own id (the build finds it by what it
says), and its food, amount, unit, wording and grams compared. Each food taken from FoodData Central is looked up
there by its id, and its description and each figure compared with the download's own food_nutrient row, found by
the nutrient's name. Each UK weight is looked for in its sampling report read with pypdf (the build reads it with
pdftotext): the line it quotes, once, with the proportion eaten after it, and the two numbers in them. Nothing is
written to the reference; --report writes what was compared, as tables, for the record, and --search-report the
rows of CoFID nobody chose a name for, which are there to be searched.
"""

from __future__ import annotations

import hashlib
import re
import sys
import zipfile
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parent.parent.parent
REFERENCE = ROOT / "android/core/src/main/resources/nutrition/reference.tsv"
NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
REL = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"
PKG = "{http://schemas.openxmlformats.org/package/2006/relationships}Relationship"
# reference.tsv's value columns, and where each is in the workbook: sheet, header row (0-based), heading.
COLUMNS = [
    ("kcal", "1.3 Proximates", 1, "KCALS"),
    ("protein_g", "1.3 Proximates", 1, "PROT"),
    ("fat_g", "1.3 Proximates", 1, "FAT"),
    ("carbohydrate_monosaccharide_g", "1.3 Proximates", 1, "CHO"),
    ("starch_monosaccharide_g", "1.3 Proximates", 1, "STAR"),
    ("total_sugars_monosaccharide_g", "1.3 Proximates", 1, "TOTSUG"),
    ("fibre_aoac_g", "1.3 Proximates", 1, "AOACFIB"),
    ("fibre_nsp_g", "1.3 Proximates", 1, "ENGFIB"),
    ("edible_proportion", "1.2 Factors", 0, "Edible proportion"),
    ("specific_gravity", "1.2 Factors", 0, "Specific gravity"),
]


def column_index(ref: str) -> int:
    n = 0
    for ch in re.match(r"[A-Z]+", ref).group(0):
        n = n * 26 + ord(ch) - 64
    return n - 1


def number_text(s: str) -> str:
    out = f"{round(float(s), 4):.4f}".rstrip("0").rstrip(".")
    return out or "0"


def sheets(z: zipfile.ZipFile) -> dict[str, list[list[str]]]:
    strings = []
    for si in ElementTree.fromstring(z.read("xl/sharedStrings.xml")).findall("m:si", NS):
        strings.append("".join(t.text or "" for t in si.iter("{%s}t" % NS["m"])))
    rels = {r.get("Id"): r.get("Target") for r in ElementTree.fromstring(z.read("xl/_rels/workbook.xml.rels")).iter(PKG)}
    out = {}
    for sheet in ElementTree.fromstring(z.read("xl/workbook.xml")).find("m:sheets", NS):
        target = rels[sheet.get(REL)]
        path = target.lstrip("/") if target.startswith("/") else "xl/" + target
        rows = []
        for row in ElementTree.fromstring(z.read(path)).iter("{%s}row" % NS["m"]):
            cells: list[str] = []
            for c in row.findall("m:c", NS):
                i = column_index(c.get("r"))
                v = c.find("m:v", NS)
                kind = c.get("t")
                if kind == "s":
                    text = strings[int(v.text)].strip()
                elif kind == "inlineStr":
                    text = "".join(t.text or "" for t in c.iter("{%s}t" % NS["m"])).strip()
                elif v is None or v.text is None:
                    text = ""
                elif kind in (None, "n"):
                    text = number_text(v.text)
                else:
                    text = v.text.strip()
                while len(cells) <= i:
                    cells.append("")
                cells[i] = text
            # A row with nothing in it is not in the XML at all: each row goes where its own number says it is.
            while len(rows) < int(row.get("r")) - 1:
                rows.append([])
            rows.append(cells)
        out[sheet.get("name")] = rows
    return out


def fdc_tables(path: Path, pinned: str):
    """A FoodData Central download's foods, portions by their own id, and unit names."""
    import csv
    import io

    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != pinned:
        sys.exit(f"{path}: SHA-256 {digest} is not the download the reference was made from ({pinned})")
    z = zipfile.ZipFile(io.BytesIO(data))

    def table(file: str):
        member = next(n for n in z.namelist() if n.endswith("/" + file) or n == file)
        return csv.DictReader(io.TextIOWrapper(z.open(member), encoding="utf-8", newline=""))

    foods = {r["fdc_id"]: r for r in table("food.csv")}
    names = {r["id"]: (r["name"], r["unit_name"]) for r in table("nutrient.csv")}
    # A food's figures by the nutrient's own name and unit, not by the id the build went by.
    figures: dict[str, dict[tuple[str, str], list[str]]] = {}
    wanted = {name for name, _ in FDC_FIGURES.values()} | set(FDC_ENERGY) | set(FDC_FIBRE)
    for r in table("food_nutrient.csv"):
        # Foundation Foods has a few figures for nutrients its own nutrient.csv does not list: none is one of these.
        name = names.get(r["nutrient_id"])
        if name is not None and name[0] in wanted:
            figures.setdefault(r["fdc_id"], {}).setdefault(name, []).append(r["amount"].strip())
    return (
        foods,
        {r["id"]: r for r in table("food_portion.csv")},
        {r["id"]: r["name"] for r in table("measure_unit.csv")},
        figures,
    )


# reference.tsv's columns for a FoodData Central food, and the nutrient each is, by its name and unit there.
FDC_FIGURES = {
    "protein_g": ("Protein", "G"),
    "fat_g": ("Total lipid (fat)", "G"),
    "carbohydrate_by_difference_g": ("Carbohydrate, by difference", "G"),
}
# Energy and fibre, in the order they are looked for: the first the food has is the one taken.
FDC_ENERGY = ["Energy", "Energy (Atwater Specific Factors)", "Energy (Atwater General Factors)"]
FDC_FIBRE = ["Fiber, total dietary", "Total dietary fiber (AOAC 2011.25)"]


def report_text(path: Path, pinned: str) -> str:
    """A sampling report's text with every space taken out, read with pypdf."""
    import io

    from pypdf import PdfReader  # only needed to verify

    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != pinned:
        sys.exit(f"{path}: SHA-256 {digest} is not the report the reference was made from ({pinned})")
    return "".join("".join((page.extract_text() or "").split()) for page in PdfReader(io.BytesIO(data)).pages)


def main() -> None:
    args = sys.argv[1:]
    named = dict(zip(args[0::2], args[1::2]))
    needed = {"--workbook", "--fdc-foundation", "--fdc-sr", "--uk-fv2013", "--uk-fv2017", "--uk-eggs2012"}
    if len(args) % 2 or not needed <= set(named) or set(named) - needed - {"--report", "--search-report"}:
        sys.exit(__doc__)
    workbook = Path(named["--workbook"])
    report = Path(named["--report"]) if "--report" in named else None
    lines = REFERENCE.read_text(encoding="utf-8").splitlines()

    def said(key: str) -> str:
        return next(line.split("\t")[1] for line in lines if line.startswith(f"#{key}\t"))

    pinned = said("workbook_sha256")
    version = said("version")
    digest = hashlib.sha256(workbook.read_bytes()).hexdigest()
    if digest != pinned:
        sys.exit(f"{workbook}: SHA-256 {digest} is not the workbook the reference was made from ({pinned})")
    heads = {line.split("\t")[1]: line.split("\t")[2:] for line in lines if line.startswith("#columns\t")}
    head = heads["F"]
    with zipfile.ZipFile(workbook) as z:
        book = sheets(z)
    # By code and name together: the workbook gives one code (13-669) to two foods.
    by_code: dict[tuple[str, str], dict[str, list[str]]] = {}
    col = {}
    for name, sheet, header_row, heading in COLUMNS:
        rows = book[sheet]
        col[name] = rows[header_row].index(heading)
        for r in rows[3:]:
            if r and r[0]:
                if sheet in by_code.setdefault((r[0], r[1]), {}) and by_code[(r[0], r[1])][sheet] != r:
                    sys.exit(f"{r[0]} {r[1]}: two different rows in {sheet}")
                by_code[(r[0], r[1])][sheet] = r
    problems, compared, foods, without = [], 0, 0, 0
    table = ["| id | CoFID code | CoFID food name | " + " | ".join(c[0] for c in COLUMNS) + " |", "|" + "---|" * (3 + len(COLUMNS))]
    fdc = {
        "foundation": fdc_tables(Path(named["--fdc-foundation"]), said("fdc_foundation_sha256")),
        "sr_legacy": fdc_tables(Path(named["--fdc-sr"]), said("fdc_sr_legacy_sha256")),
    }
    portions = 0
    ptable = [
        "| food | measure | size | only | form | FDC id | FDC food | portion | grams |", "|---|---|---|---|---|---|---|---|---|",
    ]
    uk_text = {
        "fv2013": report_text(Path(named["--uk-fv2013"]), said("uk_fv2013_sha256")),
        "fv2017": report_text(Path(named["--uk-fv2017"]), said("uk_fv2017_sha256")),
        "eggs2012": report_text(Path(named["--uk-eggs2012"]), said("uk_eggs2012_sha256")),
    }
    utable = [
        "| id | FDC id | dataset | FDC food | kcal | energy is | protein_g | fat_g | carbohydrate_by_difference_g | fibre_total_dietary_g | fibre is |",
        "|" + "---|" * 11,
    ]
    wtable = ["| food | size | whole, g | proportion eaten | report | its line | and the line after |", "|" + "---|" * 7]
    xtable = ["| id | CoFID code | CoFID food name | state | " + " | ".join(c[0] for c in COLUMNS) + " |", "|" + "---|" * (4 + len(COLUMNS))]
    fdc_foods_n, fdc_figures_n, uk_n, extra_n, extra_figures = 0, 0, 0, 0, 0
    for line in lines:
        f = line.split("\t")
        if f[0] == "U":
            row = dict(zip(heads["U"], f[1:]))
            fdc_foods, _, _, figures = fdc[row["fdc_dataset"]]
            fdc_foods_n += 1
            there = fdc_foods.get(row["fdc_id"])
            if there is None or there["description"] != row["fdc_description"]:
                problems.append(f"{row['id']}: FDC {row['fdc_id']} is not '{row['fdc_description']}' in {row['fdc_dataset']}")
                continue
            if there["data_type"] != {"foundation": "foundation_food", "sr_legacy": "sr_legacy_food"}[row["fdc_dataset"]]:
                problems.append(f"{row['id']}: FDC {row['fdc_id']} is a {there['data_type']}, not one of {row['fdc_dataset']}'s own foods")
            of = figures.get(row["fdc_id"], {})

            def one(name: str, unit: str) -> str:
                got = of.get((name, unit), [])
                if len(got) > 1:
                    problems.append(f"{row['id']}: {name} {len(got)} times for FDC {row['fdc_id']}")
                return got[0] if got else ""

            energy = next((n for n in FDC_ENERGY if (n, "KCAL") in of), "")
            fibre = next((n for n in FDC_FIBRE if (n, "G") in of), "")
            checks = [(row["kcal"], one(energy, "KCAL") if energy else "", "kcal"), (row["fibre_total_dietary_g"], one(fibre, "G") if fibre else "", "fibre")]
            checks += [(row[c], one(*what), c) for c, what in FDC_FIGURES.items()]
            for mine, theirs, what in checks:
                fdc_figures_n += 1
                if mine != theirs:
                    problems.append(f"{row['id']} {what}: reference '{mine}', FoodData Central '{theirs}'")
            utable.append(
                f"| {row['id']} | {row['fdc_id']} | {row['fdc_dataset']} | {row['fdc_description']} | {row['kcal']} | {energy} | "
                f"{row['protein_g'] or '(none)'} | {row['fat_g'] or '(none)'} | {row['carbohydrate_by_difference_g'] or '(none)'} | "
                f"{row['fibre_total_dietary_g'] or '(none)'} | {fibre or '(none)'} |"
            )
            continue
        if f[0] == "W":
            row = dict(zip(heads["W"], f[1:]))
            uk_n += 1
            text = uk_text[row["report"]]
            weight, edible = "".join(row["weight_line"].split()), "".join(row["edible_line"].split())
            at = [m.start() for m in re.finditer(re.escape(weight), text)]
            if len(at) != 1:
                problems.append(f"{row['food_id']}: '{row['weight_line']}' is in {row['report']} {len(at)} times")
                continue
            if edible not in text[at[0]:at[0] + 400]:
                problems.append(f"{row['food_id']}: '{row['edible_line']}' does not follow its weight in {row['report']}")
            if row["whole_grams"] not in re.findall(r"\d+(?:\.\d+)?", row["weight_line"]) or row["edible_proportion"] not in re.findall(r"\d+(?:\.\d+)?", row["edible_line"]):
                problems.append(f"{row['food_id']}: {row['whole_grams']} or {row['edible_proportion']} is not a number of its line")
            # One line gives medium eggs and large ones: each weight is inside the band its own size is headed by there.
            if row["size"]:
                low, high = {"medium": ("MediumEggs(53", "62.9g)"), "large": ("LargeEggs(63", "73g)")}[row["size"]]
                heading = text[:at[0]].rfind(low)
                if heading < 0 or high not in text[heading:heading + len(low) + 8]:
                    problems.append(f"{row['food_id']}: no heading for {row['size']} over its line in {row['report']}")
                elif not float(low.split("(")[1]) <= float(row["whole_grams"]) <= float(high[:-2]):
                    problems.append(f"{row['food_id']}: {row['whole_grams']} g is not a {row['size']} one by {row['report']}")
            wtable.append(
                f"| {row['food_id']} | {row['size']} | {row['whole_grams']} | {row['edible_proportion']} | {row['report']} | {row['weight_line']} | {row['edible_line']} |"
            )
            continue
        if f[0] == "X":
            row = dict(zip(heads["X"], f[1:]))
            extra_n += 1
            there = by_code.get((row["cofid_code"], row["cofid_name"]))
            if there is None or len(there) != 2:
                problems.append(f"{row['id']}: no row {row['cofid_code']} '{row['cofid_name']}' in both sheets of the workbook")
                continue
            for name, sheet, _, _ in COLUMNS:
                r = there[sheet]
                cell = r[col[name]] if col[name] < len(r) else ""
                extra_figures += 1
                if cell != row[name]:
                    problems.append(f"{row['id']} {name}: reference '{row[name]}', workbook '{cell}'")
            xtable.append(
                f"| {row['id']} | {row['cofid_code']} | {row['cofid_name']} | {row['state']} | " + " | ".join(row[c[0]] or "(empty)" for c in COLUMNS) + " |"
            )
            continue
        if f[0] == "P":
            row = dict(zip(heads["P"], f[1:]))
            fdc_foods, fdc_portions, units, _ = fdc[row["fdc_dataset"]]
            there = fdc_portions.get(row["fdc_portion_id"])
            what = f"{row['food_id']} {row['measure']} {row['size']}".strip()
            portions += 1
            if there is None:
                problems.append(f"{what}: no portion {row['fdc_portion_id']} in {row['fdc_dataset']}")
                continue
            for mine, theirs in (
                (row["fdc_id"], there["fdc_id"]),
                (row["fdc_amount"], there["amount"]),
                (row["fdc_unit"], units[there["measure_unit_id"]]),
                (row["fdc_modifier"], there["modifier"]),
                (row["grams"], there["gram_weight"].strip()),
                (row["fdc_description"], fdc_foods[there["fdc_id"]]["description"]),
            ):
                if mine != theirs:
                    problems.append(f"{what}: reference '{mine}', FoodData Central '{theirs}'")
            said_as = " ".join(x for x in (row["fdc_amount"], row["fdc_unit"] if row["fdc_unit"] != "undetermined" else "", row["fdc_modifier"]) if x)
            ptable.append(
                f"| {row['food_id']} | {row['measure']} | {row['size']} | {row['only']} | {row['form']} | {row['fdc_id']} | {row['fdc_description']} | {said_as} | {row['grams']} |"
            )
            continue
        if f[0] != "F":
            continue
        row = dict(zip(head, f[1:]))
        if not row["cofid_code"]:
            without += 1
            if any(row[c[0]] for c in COLUMNS):
                problems.append(f"{row['id']}: figures without a CoFID row")
            continue
        foods += 1
        there = by_code.get((row["cofid_code"], row["cofid_name"]))
        if there is None or len(there) != 2:
            problems.append(f"{row['id']}: no row {row['cofid_code']} '{row['cofid_name']}' in both sheets of the workbook")
            continue
        for name, sheet, _, _ in COLUMNS:
            r = there[sheet]
            if r[1] != row["cofid_name"]:
                problems.append(f"{row['id']}: {row['cofid_code']} is '{r[1]}' in {sheet}, not '{row['cofid_name']}'")
            cell = r[col[name]] if col[name] < len(r) else ""
            compared += 1
            if cell != row[name]:
                problems.append(f"{row['id']} {name}: reference '{row[name]}', workbook '{cell}'")
        table.append(f"| {row['id']} | {row['cofid_code']} | {row['cofid_name']} | " + " | ".join(row[c[0]] or "(empty)" for c in COLUMNS) + " |")
    if problems:
        sys.exit("\n".join(problems))
    summary = (
        f"{version}: {foods} CoFID foods, {compared} figures, each the same as its cell in the workbook; {without} names with no "
        f"row and no figures; {fdc_foods_n} FoodData Central foods, {fdc_figures_n} figures, each the same as its row there; "
        f"{portions} portion weights, each the same as its row in FoodData Central; {uk_n} UK weights, each line found once in "
        f"its report; and {extra_n} more CoFID rows to search, {extra_figures} figures, each the same as its cell in the workbook"
    )
    print(summary)
    if "--search-report" in named:
        Path(named["--search-report"]).write_text(
            "# The rest of CoFID 2021, to be searched\n\n"
            f"Written by `tools/nutrition/verify_reference.py`; reference `{version}`, workbook SHA-256 `{digest}`.\n\n"
            f"{extra_n} rows of CoFID 2021 that nobody chose a name for. No recipe line is ever read as one of these: each is "
            "found by its own name on a line's page and chosen by hand. Alcoholic drinks (per 100 ml in CoFID) are not among "
            "them. `state` is what the row's own name says (weighed with its waste, canned, canned and drained), by a rule "
            "over the name. Each figure below is the workbook's own cell, compared cell for cell.\n\n"
            + "\n".join(xtable) + "\n",
            encoding="utf-8",
        )
    if report:
        report.write_text(
            "# The nutrition reference against its sources\n\n"
            f"Written by `tools/nutrition/verify_reference.py`. CoFID 2021 workbook SHA-256 `{digest}`; FoodData Central downloads "
            f"`{said('fdc_foundation_sha256')}` (Foundation Foods) and `{said('fdc_sr_legacy_sha256')}` (SR Legacy).\n\n{summary}.\n\n"
            "## CoFID 2021\n\n"
            "Figures are per 100 g of the edible part, as the workbook has them: `Tr` is a trace, `N` is present in an "
            "amount nobody measured, and (empty) is an empty cell. None is a zero. Carbohydrate, starch and sugars are as "
            "monosaccharide equivalents, as CoFID gives them; the app turns them into weights (nutrition/SOURCES.md).\n\n"
            + "\n".join(table)
            + "\n\n## FoodData Central foods\n\nFoods CoFID has no row or no figures for. Per 100 g, as the download has them; "
            "(none) is a figure the download does not give, which is not a zero. Energy is the download's own: SR Legacy's, or "
            "Foundation Foods' by specific Atwater factors. Carbohydrate is by difference (the fibre is in it); the app takes the "
            "fibre out and applies no CoFID factor (nutrition/SOURCES.md).\n\n"
            + "\n".join(utable)
            + "\n\n## FoodData Central portions\n\nGrams of the edible part. `only` US: a US egg grade or an American bird's cut, "
            "used for recipes read as American. `form`: what a spoon of a spice was a spoon of.\n\n"
            + "\n".join(ptable)
            + "\n\n## UK measured weights\n\nOne as bought, whole, and the proportion of it eaten: each number from the quoted line "
            f"of its report. SHA-256 `{said('uk_fv2013_sha256')}` (fv2013: {said('uk_fv2013')}) and `{said('uk_fv2017_sha256')}` "
            f"(fv2017: {said('uk_fv2017')}), `{said('uk_eggs2012_sha256')}` (eggs2012: {said('uk_eggs2012')}).\n\n"
            + "\n".join(wtable) + "\n",
            encoding="utf-8",
        )


if __name__ == "__main__":
    main()
