"""Reproduce the held-out contact benchmark with Python 3 and Java only."""
import csv, hashlib, io, math, subprocess, sys
from collections import defaultdict
from datetime import datetime
from pathlib import Path

root = Path(__file__).resolve().parent
data = root / "sample-data"
for name, expected in [
    ("mujoco-holdout-labels.csv", "17125fd4cf59a70f616588a07d8d671e36db1c9628ee500d2f42a04df7c2a9e9"),
    ("mujoco-holdout-sensors.csv", "3b788d786fab4e52a666bbfad979aa2f75eef8029811e608b7c4ef21e9564975")]:
    if hashlib.sha256((data/name).read_bytes()).hexdigest() != expected:
        sys.exit("Input checksum mismatch " + name)

java = sys.argv[1] if len(sys.argv)>1 else "java"
jar = Path(sys.argv[2]) if len(sys.argv)>2 else root/"PRAAN-Mesh.jar"
out = subprocess.check_output([java, "-jar", str(jar),
                               "--replay-1hz", str(data/"mujoco-holdout-sensors.csv")], text=True)
alerts = defaultdict(list)
for r in csv.DictReader(io.StringIO(out)):
    alerts[r["vehicle_id"]].append(datetime.fromisoformat(r["timestamp"]))
start, peaks = {}, defaultdict(float)
with (data/"mujoco-holdout-sensors.csv").open() as f:
    for r in csv.DictReader(f):
        k = r["vehicle_id"]
        start.setdefault(k, datetime.fromisoformat(r["timestamp"]))
        peaks[k] = max(peaks[k], math.hypot(*(float(r["gyro_"+a]) for a in "xyz")))
contacts = hits = low = fast = controls = false = extra = 0
with (data/"mujoco-holdout-labels.csv").open() as f:
    for r in csv.DictReader(f):
        k = r["id"]
        times = alerts.pop(k, [])
        extra += max(0, len(times)-1)
        if not r["onset_s"]:
            controls += 1
            false += bool(times)
            continue
        contacts += 1
        delay = (times[0]-start[k]).total_seconds()-float(r["onset_s"]) if times else math.inf
        hits += 0 <= delay <= 3
        if peaks[k] < 12:
            low += 1
            fast += 0 <= delay <= 3
print(f"Within 3 seconds  {hits}/{contacts} contacts | {fast}/{low} very low rotation ({fast/low:.2%})")
print(f"False alerts  {false}/{controls} controls | extra alerts  {extra}")
if alerts or (hits, contacts, fast, low, false, controls, extra) != (2520,2560,309,320,0,3840,0):
    sys.exit("Results differ from the submitted build")
print("PASS - submitted results reproduced")
