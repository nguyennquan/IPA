#!/usr/bin/env python3
"""Tóm tắt kết quả build cho GitHub Actions.

  report.py errors [tệp log Gradle]   in lỗi thành annotation (::error), để đọc được mà không cần tải log
  report.py summary <properties APK>  ghi bảng kết quả vào Job Summary và một annotation tóm tắt

Chỉ đọc tệp có thật trong thư mục build; thiếu báo cáo nào thì ghi rõ là thiếu.
"""
import os
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
SUITES = {"test": "Unit test", "testDebugUnitTest": "Unit test", "integrationTest": "Integration test"}
MAX_PER_KIND = 8


def escape(text, prop=False):
    text = text.replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    return text.replace(":", "%3A").replace(",", "%2C") if prop else text


def annotate(level, title, message, file=None, line=None):
    where = ""
    if file:
        where = f"file={escape(str(file), True)},"
        if line:
            where += f"line={line},"
    print(f"::{level} {where}title={escape(title, True)}::{escape(message)}")


def relative(path):
    try:
        return pathlib.Path(path).resolve().relative_to(ROOT)
    except ValueError:
        return path


def compile_errors(log):
    pattern = re.compile(r"^e: (?:\[ksp\] )?(?:file://)?(/\S+?):(\d+)(?::\d+)?:? (.*)$")
    for line in log.splitlines():
        hit = pattern.match(line)
        if hit:
            yield relative(hit[1]), hit[2], hit[3]


def went_wrong(log):
    """Các khối "What went wrong" của Gradle, là chỗ nêu nguyên nhân thật."""
    for block in re.findall(r"\* What went wrong:\n(.*?)\n\* (?:Try|Exception is):", log, re.S):
        yield block.strip()[:3000]


def suites():
    """(module, loại, số test, lỗi, bỏ qua, danh sách lỗi) của mọi báo cáo JUnit trong thư mục build."""
    for folder in sorted(ROOT.glob("*/build/test-results/*")):
        if folder.name not in SUITES:
            continue
        total = failed = skipped = 0
        problems = []
        for path in folder.glob("*.xml"):
            suite = ET.parse(path).getroot()
            total += int(suite.get("tests"))
            failed += int(suite.get("failures")) + int(suite.get("errors"))
            skipped += int(suite.get("skipped"))
            for case in suite.iter("testcase"):
                for bad in case.findall("failure") + case.findall("error"):
                    problems.append((f'{case.get("classname").split(".")[-1]}: {case.get("name")}', (bad.text or "")[:900]))
        yield folder.parents[2].name, folder.name, total, failed, skipped, problems


def lint_issues():
    """Danh sách vấn đề lint, hoặc None khi chưa có báo cáo."""
    path = ROOT / "app/build/reports/lint-results-debug.xml"
    return list(ET.parse(path).getroot().iter("issue")) if path.exists() else None


def errors(log_path):
    log = pathlib.Path(log_path).read_text(errors="replace") if log_path else ""
    for file, line, message in list(compile_errors(log))[:MAX_PER_KIND]:
        annotate("error", "Lỗi biên dịch", message, file, line)
    for name, text in [p for s in suites() for p in s[5]][:MAX_PER_KIND]:
        annotate("error", f"Test hỏng {name}", text)
    for issue in [i for i in lint_issues() or [] if i.get("severity") in ("Error", "Fatal")][:MAX_PER_KIND]:
        place = issue.find("location")
        annotate("error", f'Lint {issue.get("id")}', issue.get("message"), relative(place.get("file")), place.get("line"))
    for block in list(went_wrong(log))[:3]:
        annotate("error", "Gradle dừng", block)


def summary(properties_path):
    apk = dict(line.split("=", 1) for line in pathlib.Path(properties_path).read_text().splitlines() if "=" in line)
    rows = ["## APK", "", "| Mục | Giá trị |", "|---|---|"] + [f"| {key} | `{value}` |" for key, value in apk.items()]
    rows += ["", "## Kiểm thử trên JVM", "", "| Module | Loại | Số test | Lỗi | Bỏ qua |", "|---|---|---|---|---|"]
    tests = list(suites())
    rows += [f"| {module} | {SUITES[kind]} | {total} | {failed} | {skipped} |" for module, kind, total, failed, skipped, _ in tests]
    if not tests:
        rows.append("| chưa có báo cáo | | | | |")
    issues = lint_issues()
    count = lambda *levels: sum(i.get("severity") in levels for i in issues or [])
    warnings = [f'{i.get("id")} ({relative(i.find("location").get("file"))}): {i.get("message")}' for i in issues or [] if i.get("severity") == "Warning"]
    rows += ["", "## Lint", "", "chưa có báo cáo" if issues is None else f'{count("Error", "Fatal")} lỗi, {count("Warning")} cảnh báo']
    rows += [""] + [f"- {warning}" for warning in warnings]
    rows += [
        "", "Các test trên chạy với game mô phỏng và ảnh do test tự vẽ. Chúng không chứng minh app chạy đúng với Royal Revolt 2 thật.",
        "Test cần asset gốc của game sẽ ở cột \"Bỏ qua\" vì game không được đưa lên repo.",
    ]
    target = os.environ.get("GITHUB_STEP_SUMMARY")
    text = "\n".join(rows) + "\n"
    if target:
        with open(target, "a", encoding="utf-8") as out:
            out.write(text)
    else:
        print(text)
    totals = f"{sum(t[2] for t in tests)} test, {sum(t[3] for t in tests)} lỗi, {sum(t[4] for t in tests)} bỏ qua"
    lint = "chưa có báo cáo lint" if issues is None else f'lint {count("Error", "Fatal")} lỗi, {count("Warning")} cảnh báo'
    annotate("notice", "Kết quả build", "\n".join([f"{k}: {v}" for k, v in apk.items()] + [totals, lint] + warnings))


if __name__ == "__main__":
    if len(sys.argv) >= 2 and sys.argv[1] == "errors":
        errors(sys.argv[2] if len(sys.argv) > 2 else None)
    elif len(sys.argv) == 3 and sys.argv[1] == "summary":
        summary(sys.argv[2])
    else:
        sys.exit(__doc__)
