"""Aggregate opt-in synthetic runs. Never read environment files or send model requests.

First run BuilderFirstReadingTest with -Dbuilder.evaluation set to each builder-live folder.
Pass the folders here in chronological order. Only the first exposure can be blind.
This report has no raw prompts, responses, originals, contact information or model keys.
"""

import argparse
import json
import math
import statistics
from collections import Counter
from pathlib import Path


SETS = {
    "original": [f"{i:02d}" for i in range(1, 11)],
    "contrast": list("ABCDEFGHI"),
    "previously_unseen": list("JKLMNO"),
    "prospective": list("PQRSTUVW"),
    "tables": ["pages", "long", "annex"],
}
# CNY per million tokens for kimi-k2.6. Confirm the rate for the run before reusing.
# https://platform.moonshot.cn/docs/pricing/chat
RATES = {"input": 6.5, "cached": 1.1, "output": 27}


def load(file):
    return json.loads(file.read_text(encoding="utf-8"))


def timings(values):
    ordered = sorted(values)
    if not ordered:
        return {"n": 0}
    return {"n": len(ordered), "medianMs": statistics.median(ordered),
            "p95Ms": ordered[math.ceil(0.95 * len(ordered)) - 1], "maxMs": ordered[-1]}


def usage(calls):
    totals = {key: sum(c["usage"][key] for c in calls) for key in RATES}
    return {"calls": len(calls), "reports": sum(c["usage"]["reports"] for c in calls),
            "status": dict(Counter(c["status"] for c in calls)), "tokens": totals,
            "estimatedCny": round(sum(totals[k] * rate for k, rate in RATES.items()) / 1e6, 6),
            "turn": timings(c["ms"] for c in calls if c["operation"] == "turn"),
            "extractionCall": timings(c["ms"] for c in calls if c["operation"] == "extract")}


def snapshot(row):
    """Ignore free names of mutual exclusion sets. Keep membership, all dates, limits and items."""
    plan = row["plan"]
    groups = {}
    for project in plan["projects"]:
        if project.get("exclusiveGroup"):
            groups.setdefault(project["exclusiveGroup"], []).append(project["code"])
    projects = [dict(project, exclusiveGroup=sorted(groups.get(project.get("exclusiveGroup"), [])))
                for project in plan["projects"]]
    projected = dict(plan, projects=sorted(projects, key=lambda p: p["code"]))
    questions = sorted((q["id"], sorted(c["key"] for c in q["choices"])) for q in row["check"]["pending"])
    return projected, questions, sorted(row["check"]["errors"])


def pipeline(root, key):
    marker = root / "pipeline" / (key + ".json")
    if marker.is_file():
        return load(marker)["passed"]
    return None


def verified_attempts(root, key, passed):
    # No credit for cases that never reached the signup assertions. A successful block is not a signup.
    if not passed:
        return 0
    artifact = root / (key + "-verified.json")
    if artifact.is_file():
        return len(load(artifact).get("attempts", []))
    if key in list("ABCDEF"):
        return 5
    if key in list("JKLNO"):
        return 6
    if key in {"long", "annex"}:
        return 2
    return 0


def summarize(root):
    grades = load(root / "first-grades.json")
    calls = [load(f) for f in sorted((root / "calls").glob("*.json"))]
    report = {"model": "kimi-k2.6", "usage": usage(calls), "sets": {}}
    signatures = {}
    for name, keys in SETS.items():
        details = {}
        for key in keys:
            if key not in grades:
                continue
            initial = load(root / (key + "-initial.json"))
            passed = pipeline(root, key)
            grade = grades[key]
            details[key] = dict(grade, firstMs=sum(initial.get("modelMs", [])), pipeline=passed,
                                verifiedSignups=verified_attempts(root, key, passed))
            if grade["generated"]:
                signatures[key] = snapshot(initial)
        rules = [v for r in details.values() for v in r["rules"].values()]
        report["sets"][name] = {
            "expected": len(keys), "archived": len(details),
            "missingArchives": [k for k in keys if k not in details],
            "generated": sum(r["generated"] for r in details.values()),
            "exact": sum(r["exact"] for r in details.values()),
            "critical": sum(r["critical"] for r in details.values()),
            "ruleHits": sum(rules), "ruleCount": len(rules),
            "extraQuestions": sum(len(r["extra"]) for r in details.values()),
            "missedQuestions": sum(len(r["missing"]) for r in details.values()),
            "missingNotes": sum(len(r["missingNotes"]) for r in details.values()),
            "pipelinePasses": sum(r["pipeline"] is True for r in details.values()),
            "pipelineRecords": sum(r["pipeline"] is not None for r in details.values()),
            "verifiedSignups": sum(r["verifiedSignups"] for r in details.values()),
            "firstGeneration": timings(r["firstMs"] for r in details.values()),
            "usage": usage([c for c in calls if c["sample"] in keys]),
            "cases": details,
        }
    report["otherTests"] = {}
    for key in ("X", "chat", "dialogue", "recheck"):
        passed = pipeline(root, key)
        report["otherTests"][key] = dict(pipeline=passed, verifiedSignups=verified_attempts(root, key, passed),
                                        usage=usage([c for c in calls if c["sample"] == key]))
    return report, signatures


def compare(all_signatures):
    summary = {}
    for name, keys in SETS.items():
        common = [k for k in keys if all(k in run for run in all_signatures)]
        first = all_signatures[0]
        plans = [k for k in common if all(first[k][0] == run[k][0] for run in all_signatures)]
        checks = [k for k in plans if all(first[k] == run[k] for run in all_signatures)]
        summary[name] = {"expected": len(keys), "allGenerated": len(common),
                         "samePlan": plans, "samePlanAndChecks": checks,
                         "notComparable": [k for k in keys if k not in common]}
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folders", type=Path, nargs="+")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if len({folder.resolve() for folder in args.folders}) != len(args.folders):
        parser.error("不能将同一次运行重复计入稳定性")
    runs, signatures = zip(*(summarize(folder) for folder in args.folders))
    data = {"cnyPerMillion": RATES, "runs": runs}
    if len(runs) > 1:
        data["consistency"] = compare(signatures)
    args.out.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for index, run in enumerate(runs, 1):
        print("run", index, "calls", run["usage"]["calls"], "CNY",run["usage"]["estimatedCny"])
        for name, summary in run["sets"].items():
            print(name, "exact",summary["exact"],"archived",summary["archived"],
                  "expected",summary["expected"],"verifiedSignups",summary["verifiedSignups"])


if __name__ == "__main__":
    main()
