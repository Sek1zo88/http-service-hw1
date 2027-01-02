import os
import re
import sys
from pathlib import Path
from xml.etree import ElementTree


def cell(value):
    text = " ".join(value.split())[:300]
    return re.sub(r"[^\w .,:/-]", lambda m: f"&#{ord(m[0])};", text)


def summarize(directory):
    total = skipped = 0
    failures = []
    for report in sorted(Path(directory).glob("TEST-*.xml")):
        suite = ElementTree.parse(report).getroot()
        for case in suite.findall("testcase"):
            total += 1
            if case.find("skipped") is not None:
                skipped += 1
                continue
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            if problem is not None:
                test = f"{case.get('classname')}.{case.get('name')}"
                reason = problem.get("message") or problem.get("type") or problem.tag
                failures.append((test, reason))
    return total, skipped, failures


print("## Test results")
print("| Suite | Total | Passed | Failed | Skipped |")
print("| --- | ---: | ---: | ---: | ---: |")
failures = []
issues = []
for name, directory in (("Unit", "target/surefire-reports"), ("Integration", "target/failsafe-reports")):
    total, skipped, problems = summarize(directory)
    failed = len(problems)
    failures.extend(problems)
    if total:
        print(f"| {name} | {total} | {total - failed - skipped} | {failed} | {skipped} |")
    else:
        print(f"| {name} | No results | — | — | — |")
    if total == skipped:
        issues.append(f"{name}: no executed tests in {directory}/TEST-*.xml")

if failures:
    print("\n### Failed tests")
    print("| Test | Expected | Actual | Details |")
    print("| --- | --- | --- | --- |")
    for test, reason in failures:
        match = re.search(r"expected: <(.*?)> but was: <(.*?)>", reason)
        expected, actual = match.groups() if match else ("—", "—")
        details = reason[:match.start()].removesuffix(" ==> ") if match else reason
        print(f"| {cell(test)} | {cell(expected)} | {cell(actual)} | {cell(details)} |")
    issues.append(f"{len(failures)} failed tests")

if os.getenv("BUILD_OUTCOME", "success") == "success" and issues:
    for issue in issues:
        print(issue, file=sys.stderr)
    sys.exit(1)
