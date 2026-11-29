"""Summarize JaCoCo line coverage of handwritten Android logic after the Gradle report."""
from pathlib import Path
import xml.etree.ElementTree as ET

project = Path(__file__).resolve().parents[1]
report = project / "app/build/reports/coverage/test/debug/report.xml"
sources = project / "app/src/main/java"
covered = total = 0
for package in ET.parse(report).findall("package"):
    name = package.attrib["name"]
    if not name.startswith(tuple("com/example/evaluacion1/" + p for p in ("model", "viewmodel", "repository"))):
        continue
    for source in package.findall("sourcefile"):
        if not (sources / name / source.attrib["name"]).is_file():
            continue
        counter = source.find("counter[@type='LINE']")
        if counter is None:
            continue
        hits = int(counter.attrib["covered"])
        lines = hits + int(counter.attrib["missed"])
        print(f"{source.attrib['name']:32} {hits:4}/{lines}")
        covered += hits
        total += lines
if not total:
    raise SystemExit("No se encontraron líneas evaluables en el informe.")
print(f"Lógica móvil: {covered}/{total} líneas ({100 * covered / total:.1f}%)")
