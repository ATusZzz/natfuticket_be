"""Export whole-BE and core-module coverage without enforcing a percentage gate."""

import csv
import json
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[2]
LABELS = {
    "1_auth": "Authentication and authorization",
    "2_events": "Event management and publication",
    "3_discovery": "Event discovery",
    "4_booking": "Bookings and ticket inventory",
    "5_payments": "Payments and refunds",
    "6_tickets": "Ticket issuance and QR",
    "7_checkin": "Check-in",
    "8_cancellation": "Event cancellation",
}


def method_lines(class_name, tracked_methods):
    output = subprocess.check_output(
        ["javap", "-p", "-l", "-classpath", str(ROOT / "target/classes"), class_name],
        text=True,
    )
    current = None
    result = {}
    for line in output.splitlines():
        if line.startswith("  ") and not line.startswith("    ") and "(" in line and line.endswith(";"):
            current = re.findall(r"([\w$]+)\(", line)[-1]
        if line.strip() == "static {};":
            current = "<clinit>"
        match = re.match(r"\s+line (\d+):", line)
        if match and current in tracked_methods:
            result.setdefault(current, set()).add(int(match.group(1)))
    return result


def measure(lines, sources):
    covered = sum(sources[file][line] for file, line in lines)
    return {
        "covered": covered,
        "total": len(lines),
        "percent": round(100 * covered / len(lines), 2) if lines else None,
    }


def main():
    scope = json.loads((ROOT / ".github/coverage-scope.json").read_text(encoding="utf-8"))
    report = ET.parse(ROOT / "target/site/jacoco/jacoco.xml").getroot()
    sources, classes = {}, {}
    for package in report.findall("package"):
        for source in package.findall("sourcefile"):
            file = package.get("name") + "/" + source.get("name")
            sources[file] = {int(line.get("nr")): int(line.get("ci")) > 0 for line in source.findall("line")}
        for cls in package.findall("class"):
            name = cls.get("name").replace("/", ".")
            classes[name] = (cls, package.get("name") + "/" + cls.get("sourcefilename", ""))

    selected, details = {}, []
    for module, config in scope["modules"].items():
        lines = set()
        for class_name in config["classes"]:
            if class_name not in classes:
                raise ValueError(f"Coverage class missing from report: {class_name}")
            _, file = classes[class_name]
            lines.update((file, line) for line in sources[file])
            details.append({"module": module, "class": class_name, "methods": "all, including inner classes"})
        for class_name, names in config["methods"].items():
            cls, file = classes[class_name]
            methods = method_lines(class_name, {method.get("name") for method in cls.findall("method")})
            found = set()
            for method, numbers in methods.items():
                base = re.sub(r"^lambda\$(.*?)\$\d+$", r"\1", method)
                if base not in names:
                    continue
                found.add(base)
                lines.update((file, line) for line in numbers if line in sources[file])
                details.append({"module": module, "class": class_name, "method": method})
            if set(names) - found:
                raise ValueError(f"Coverage methods missing in {class_name}: {set(names) - found}")
        selected[module] = lines

    whole = next(counter for counter in report.findall("counter") if counter.get("type") == "LINE")
    covered, missed = int(whole.get("covered")), int(whole.get("missed"))
    results = {
        "coverage_policy": "Report only; no minimum percentage enforced",
        "commit": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
        "whole_be": {"covered": covered, "total": covered + missed, "percent": round(100 * covered / (covered + missed), 2)},
        "core_modules": {name: measure(lines, sources) for name, lines in selected.items()},
        "core_total": measure(set().union(*selected.values()), sources),
        "scope": details,
    }
    destination = ROOT / "target/ci-reports"
    destination.mkdir(parents=True, exist_ok=True)
    (destination / "coverage.json").write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
    rows = [f"| {LABELS[name]} | {data['covered']}/{data['total']} | {data['percent']}% |" for name, data in results["core_modules"].items()]
    for name, key in [("All core modules (unique lines)", "core_total"), ("Whole backend", "whole_be")]:
        data = results[key]
        rows.append(f"| {name} | {data['covered']}/{data['total']} | {data['percent']}% |")
    markdown = "## Line coverage (report only)\n\n| Scope | Covered/total | Coverage |\n|---|---:|---:|\n" + "\n".join(rows)
    markdown += "\n\nNo coverage percentage blocks CI. This measures executable Java lines, not FE or SQL coverage.\n"
    (destination / "coverage.md").write_text(markdown, encoding="utf-8")
    with (destination / "coverage.csv").open("w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle)
        writer.writerow(["module", "covered", "total", "percent"])
        for name, data in results["core_modules"].items():
            writer.writerow([name, data["covered"], data["total"], data["percent"]])
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as handle:
            handle.write(markdown)
    print(markdown)


if __name__ == "__main__":
    main()
