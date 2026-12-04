"""Run fixed research models in isolated processes; every error fails the study."""
import argparse
import hashlib
import json
import math
import os
import platform
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from importlib import metadata
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def compare(case, observation, relative, absolute):
    if case.get("expected_failure"):
        code = observation.get("analysis_code")
        recorded = (isinstance(code, int) and not isinstance(code, bool) and code != 0) or (
            isinstance(observation.get("exception"), str) and any(word in observation.get("message", "").lower() for word in ("unstable", "singular", "instability")))
        return {"failure_detected": observation.get("failure_detected") is True and recorded}
    return {name: isinstance(observation.get(name), (int, float)) and not isinstance(observation.get(name), bool)
            and math.isfinite(observation[name]) and math.isclose(observation[name], expected, rel_tol=relative, abs_tol=absolute)
            for name, expected in case["expected"].items()}


def license_inventory():
    result = []
    for name in [line.split("==")[0] for line in (ROOT / "requirements.lock").read_text().splitlines() if "==" in line]:
        dist = metadata.distribution(name)
        files = [f for f in dist.files if "dist-info/licenses/" in str(f) or Path(str(f)).name.lower() in ("license", "license.md", "copying")]
        result.append({"package": name, "version": dist.version, "license_metadata": (dist.metadata.get("License-Expression") or dist.metadata.get("License") or "NOT_DECLARED").splitlines()[0][:100],
            "license_files": [{"path_in_distribution": str(f), "sha256": hashlib.sha256(dist.locate_file(f).read_bytes()).hexdigest()} for f in files]})
    return result


def run(output):
    specification = json.loads((ROOT / "cases.json").read_text())
    records = []
    env = dict(os.environ, MPIR_CVAR_CH3_INTERFACE_HOSTNAME="127.0.0.1", HWLOC_COMPONENTS="-linux", OPENBLAS_NUM_THREADS="1", OMP_NUM_THREADS="1")
    with tempfile.TemporaryDirectory(prefix="bp010-") as work:
        for case in specification["cases"]:
            for solver in case["solvers"]:
                record = {"case": case["id"], "solver": solver, "reference": case["reference"]}
                result_path = Path(work) / f'{case["id"]}-{solver}.json'
                try:
                    process = subprocess.run([sys.executable, str(ROOT / "worker.py"), solver, case["id"], str(result_path)], capture_output=True, text=True, timeout=30, env=env)
                    record.update(returncode=process.returncode, stdout=process.stdout[-4000:], stderr=process.stderr[-4000:])
                    if process.returncode != 0:
                        raise RuntimeError(f"Worker exited {process.returncode}")
                    payload = json.loads(result_path.read_text())
                    if payload["solver"] != solver or payload["case"] != case["id"]:
                        raise RuntimeError("Worker returned the wrong case/solver")
                    checks = compare(case, payload["result"], specification["relative_tolerance"], specification["absolute_tolerance"])
                    record.update(observation=payload, checks=checks, passed=bool(checks) and all(checks.values()))
                except (OSError, ValueError, KeyError, TypeError, RuntimeError, subprocess.TimeoutExpired) as exc:
                    record.update(passed=False, error=f"{type(exc).__name__}: {exc}")
                records.append(record)
    report = {"generated_at": datetime.now(timezone.utc).isoformat(), "python": platform.python_version(), "platform": platform.platform(),
        "scope": specification["scope"], "professionally_reviewed": False, "production_capabilities_enabled": [],
        "source_sha256": {f: hashlib.sha256((ROOT/f).read_bytes()).hexdigest() for f in ("cases.json", "worker.py", "run_study.py", "test_study.py", "requirements.lock", "spatial_worker.py", "spatial_reference.py", "test_spatial.py", "SPATIAL_REFERENCE.md")},
        "dependencies": license_inventory(), "relative_tolerance": specification["relative_tolerance"], "absolute_tolerance": specification["absolute_tolerance"],
        "runs": records, "passed": bool(records) and all(r["passed"] for r in records)}
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2, allow_nan=False)+"\n")
    print(json.dumps({"passed": report["passed"], "runs": len(records), "checks": sum(len(r.get("checks", {})) for r in records), "output": str(output)}))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=Path("/tmp/bp010-study.json"))
    sys.exit(run(parser.parse_args().output))
