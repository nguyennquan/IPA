#!/usr/bin/env python3
"""Đọc kết quả thô của `am instrument -r` và logcat trong một thư mục, ghi junit.xml, summary.md và annotation của GitHub.

Dùng: device_report.py <thư mục kết quả> <tên lần chạy>
Mã thoát 1 khi có test hỏng, có lớp test không chạy hết, hoặc app bị crash hay ANR.
"""
import os
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

sys.path.append(str(pathlib.Path(__file__).resolve().parents[1] / "ci"))
from report import annotate  # noqa: E402

APP = "com.nguyennquan.rr2autofarmer"
STARTED, PASSED, FAILED = 1, 0, "failed"
NOTICES = 10
RESULTS = {0: PASSED, -1: FAILED, -2: FAILED, -3: "skipped", -4: "skipped"}


def parse(text):
    """([(lớp, test, kết quả, chi tiết)], lý do nếu lần chạy không kết thúc bình thường)."""
    tests, status, key, running, trouble, others = [], {}, None, None, None, []
    for line in text.splitlines():
        pair = re.match(r"INSTRUMENTATION_(?:STATUS|RESULT): (\w+)=(.*)", line)
        code = re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
        if pair:
            key = pair[1]
            status[key] = pair[2]
        elif code:
            name = (status.get("class", "?").split(".")[-1], status.get("test", "?"))
            if int(code[1]) == STARTED:
                running = name
            else:
                tests.append((*name, RESULTS.get(int(code[1]), FAILED), status.get("stack", "")))
                running = None
            status, key = {}, None
        elif line.startswith("INSTRUMENTATION_CODE:"):
            key = None
            if line.split(":")[1].strip() != "-1" or "shortMsg" in status:
                trouble = " ".join(status.get(k, "") for k in ("shortMsg", "longMsg")).strip() or status.get("stream", "").strip() or "mã kết thúc lạ"
            break
        elif key:
            status[key] += "\n" + line
        elif line.strip():
            others.append(line)  # thường là lời của driver đồ họa; chỉ đáng quan tâm khi lần chạy không kết thúc
    else:
        trouble = "\n".join(others) or "lần chạy bị ngắt giữa chừng"
    if running:
        tests.append((*running, FAILED, f"Test không kết thúc. {trouble or ''}"))
    return tests, trouble


def app_failures(logcat):
    """Các crash và ANR của app trong logcat."""
    lines = logcat.splitlines()
    for i, line in enumerate(lines):
        if "FATAL EXCEPTION" in line and any(f"Process: {APP}," in later for later in lines[i + 1:i + 3]):
            yield "Crash", "\n".join(part.split(": ", 1)[-1] for part in lines[i:i + 12])
        elif re.search(rf"ANR in {re.escape(APP)}\b(?!\.)", line):
            yield "ANR", "\n".join(part.split(": ", 1)[-1] for part in lines[i:i + 6])


def essence(detail):
    """Lời báo lỗi cùng dòng test gây ra nó, bỏ phần còn lại của stack trace."""
    lines = detail.splitlines()
    own = [line.strip() for line in lines if line.startswith("\tat ") and f"{APP}." in line and ".testing." not in line]
    said = [line for line in lines if not line.startswith("\tat ") and not line.startswith("\t... ")]
    return "\n".join(said)[:2500] + "".join(f"\n  {line}" for line in own[:3])


def pieces(text, limit):
    """Cắt [text] thành các đoạn không quá [limit] byte, chỉ cắt giữa dòng khi chính dòng đó đã quá dài."""
    piece = b""
    for line in text.encode().splitlines(keepends=True):
        if piece and len(piece) + len(line) > limit:
            yield piece.decode(errors="ignore")
            piece = b""
        while len(line) > limit:
            yield line[:limit].decode(errors="ignore")
            line = line[limit:]
        piece += line
    if piece:
        yield piece.decode(errors="ignore")


def packed(parts, limit=4_000):
    """Dồn nhiều đoạn vào ít annotation nhất: GitHub chỉ giữ 10 annotation mỗi loại cho một step và cắt mỗi cái ở 4.096 byte."""
    groups = [""]
    for piece in (piece for part in parts for piece in pieces(part, limit)):
        joined = f"{groups[-1]}\n\n{piece}" if groups[-1] else piece
        if len(joined.encode()) <= limit:
            groups[-1] = joined
        else:
            groups.append(piece)
    return [group for group in groups if group]


def junit(path, name, tests):
    suite = ET.Element("testsuite", name=name, tests=str(len(tests)), failures=str(sum(t[2] == FAILED for t in tests)), skipped=str(sum(t[2] == "skipped" for t in tests)))
    for cls, test, result, detail in tests:
        case = ET.SubElement(suite, "testcase", classname=cls, name=test)
        if result == FAILED:
            ET.SubElement(case, "failure").text = detail
        elif result == "skipped":
            ET.SubElement(case, "skipped")
    ET.ElementTree(suite).write(path, encoding="utf-8", xml_declaration=True)


def main(folder, name):
    out = pathlib.Path(folder)
    tests, unfinished = [], []
    for raw in sorted((out / "raw").glob("*.txt")):
        found, trouble = parse(raw.read_text(errors="replace"))
        tests += found
        if trouble or not found:
            unfinished.append((raw.stem, trouble or "không có test nào chạy"))
    broken = list(app_failures((out / "logcat.txt").read_text(errors="replace")))
    junit(out / "junit.xml", name, tests)

    count = {kind: sum(t[2] == kind for t in tests) for kind in (PASSED, FAILED, "skipped")}
    totals = f"{len(tests)} test: {count[PASSED]} đạt, {count[FAILED]} hỏng, {count['skipped']} bỏ qua; {len(broken)} crash hoặc ANR của app"
    device = (out / "device.txt").read_text()
    marks = {PASSED: "PASS", FAILED: "FAILED", "skipped": "bỏ qua"}
    rows = [f"## {name}", "", totals, "", "```", device.strip(), "```", "", "| Lớp | Test | Kết quả |", "|---|---|---|"]
    rows += [f"| {cls} | {test} | {marks[result]} |" for cls, test, result, _ in tests] + [f"| {run} | | KHÔNG CHẠY HẾT |" for run, _ in unfinished]
    rows += ["", "Các test này chạy với trình mô phỏng game của dự án, không phải Royal Revolt 2 thật."]
    # Kết luận trước, nguyên văn OCR sau cùng, vì annotation có thể không đủ chỗ cho tất cả.
    figures = sorted((out / "test-evidence").glob("*.txt"), key=lambda f: (f.name.startswith("chu-"), f.name))
    for figure in figures:
        rows += ["", f"### {figure.stem}", "", "```", figure.read_text().strip(), "```"]
    text = "\n".join(rows) + "\n"
    (out / "summary.md").write_text(text)
    if target := os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(target, "a", encoding="utf-8") as summary:
            summary.write(text)

    failures = [f"{cls}.{test}\n{essence(detail)}" for cls, test, result, detail in tests if result == FAILED]
    for number, text in enumerate(packed(failures)[:6], 1):
        annotate("error", f"{name}: test hỏng {number}", text)
    for run, trouble in unfinished[:2]:
        annotate("error", f"{name}: {run} không chạy hết", trouble[:1500])
    for kind, detail in broken[:2]:
        annotate("error", f"{name}: {kind} của app", detail[:3000])
    results = [f"{marks[r]} {c}.{t}" for c, t, r, _ in tests] + [f"KHÔNG CHẠY HẾT {run}" for run, _ in unfinished]
    reports = packed([totals + "\n" + device + "\n".join(results)]) + packed([f"[{f.stem}]\n{f.read_text().strip()}" for f in figures])
    for number, text in enumerate(reports[:NOTICES], 1):
        annotate("notice", f"{name}: {number}/{len(reports)}", text)
    return 1 if count[FAILED] or unfinished or broken else 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]) if len(sys.argv) == 3 else __doc__)
