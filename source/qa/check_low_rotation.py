"""Run after fresh_check.py recheck and verify-draw from the same build."""
import csv
import math
from pathlib import Path

root = Path(__file__).resolve().parent
for sample, folder in [('fresh', 'physics'), ('newdraw', 'new-physics')]:
    peak = {}
    draw = 'a' if sample == 'fresh' else 'b'
    with (root.parent.parent/'sample-data'/f'mujoco-{draw}-sensors.csv').open() as f:
        for row in csv.DictReader(f):
            key = row['vehicle_id']
            rate = math.hypot(*(float(row['gyro_'+axis]) for axis in 'xyz'))
            peak[key] = max(peak.get(key, 0), rate)
    with (root/'recheck'/folder/'scores.csv').open() as f:
        scores = list(csv.DictReader(f))
    contacts = [r for r in scores if r['group'] in ('center','edge') and peak[r['id']] < 12]
    controls = [r for r in scores if r['group'] not in ('center','edge')]
    times = [float(r['delay_s']) for r in contacts if r['delay_s'] and 0 <= float(r['delay_s']) <= 3]
    false = sum(r['result'] != 'quiet' for r in controls)
    print(sample, len(times), '/', len(contacts), 'within 3s, max on-time delay',
          max(times, default=None), 's, false alerts', false, '/', len(controls))
    assert len(contacts) == 35 and len(controls) == 480
    assert len(times) >= .95 * len(contacts) and false == 0
