#!/usr/bin/env python3
"""A second reading of the CoFID 2021 workbook, to compare with the app's nutrition reference.

  tools/nutrition/verify_reference.py --workbook PATH [--report PATH]

build_reference.py reads the workbook with openpyxl. This reads the same file another way: the .xlsx is a
zip of XML, and the sheets and their shared strings are parsed here directly. Every food in reference.tsv
is then looked up by its code, and its name and each of its eight figures compared, cell for cell. Nothing
is written to the reference; --report writes what was compared, as a table, for the record.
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
    ("carbohydrate_g", "1.3 Proximates", 1, "CHO"),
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
            rows.append(cells)
        out[sheet.get("name")] = rows
    return out


def main() -> None:
    args = sys.argv[1:]
    if len(args) not in (2, 4) or args[0] != "--workbook" or (len(args) == 4 and args[2] != "--report"):
        sys.exit(__doc__)
    workbook = Path(args[1])
    report = Path(args[3]) if len(args) == 4 else None
    lines = REFERENCE.read_text(encoding="utf-8").splitlines()
    pinned = next(line.split("\t")[1] for line in lines if line.startswith("#workbook_sha256\t"))
    version = next(line.split("\t")[1] for line in lines if line.startswith("#version\t"))
    digest = hashlib.sha256(workbook.read_bytes()).hexdigest()
    if digest != pinned:
        sys.exit(f"{workbook}: SHA-256 {digest} is not the workbook the reference was made from ({pinned})")
    head = next(line for line in lines if line.startswith("#columns\t")).split("\t")[2:]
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
    for line in lines:
        f = line.split("\t")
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
    summary = f"{version}: {foods} foods, {compared} figures, each the same as its cell in the workbook; {without} names with no CoFID row and no figures"
    print(summary)
    if report:
        report.write_text(
            "# The nutrition reference against the CoFID 2021 workbook\n\n"
            f"Written by `tools/nutrition/verify_reference.py`. Workbook SHA-256 `{digest}`.\n\n{summary}.\n\n"
            "Figures are per 100 g of the edible part, as the workbook has them: `Tr` is a trace, `N` is present in an "
            "amount nobody measured, and (empty) is an empty cell. None is a zero.\n\n" + "\n".join(table) + "\n",
            encoding="utf-8",
        )


if __name__ == "__main__":
    main()
