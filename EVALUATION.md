# PRAAN Mesh simulation evaluation

These results apply to the built-in scripts only. The [separate external replay](EXTERNAL-EVALUATION.md) now includes a one-second CSV mode and the original resampling baseline. Do not pool those results with the built-in drives.

Run `Start-PRAAN.cmd --test` on Windows or `java -jar PRAAN-Mesh.jar --test` with a desktop JDK 17 or newer. The tests run without interactive input. The recorded output is in [shared regression report](source/qa/recheck/regression.txt).

## Scope

The 11 scripts each run at their defaults, at 50 km/h and with nine variations of target speeds and initial positions from seed 707. This yields 121 runs and 154 vehicle observations. Script labels and event onset times are specified separately from the decision logic in [Verify.java](source/src/Verify.java). The same scripts informed development, so these are regression tests. Variations do not constitute independent validation.

| Metric | Target | Scripted result |
|---|---:|---:|
| Overall detection including silent departures | ≥95% | 77/77 |
| False alerts on normal vehicles | ≤5% | 0/77 |
| Maximum onset to first alert | ≤3 s | 2.82 s |
| Normal packet delivery | ≥99% | 2,591/2,591 |
| Maximum normal alert to desk | ≤1 s | 0.46 s across 44 alerts |
| Duplicate prevention | 100% | 88/88 repeat challenges blocked |
| Automated execution | 100% | 121/121 |
| Internet dependency | None | Local UDP on 127.0.0.1 |

The prior radio-only baseline detected 66/77 incidents (85.7%) with departures counted. The revised simulation detects 66/66 impacts and rolls plus 11/11 departures. It adds a simulated roadside tracker, so this comparison changes sensing assumptions. The ordinary-vehicle denominator is unchanged at 77. Disabling the tracker reproduces the original missed departure. Five additional benign outage scenarios triggered coverage checks only.

## Roadside tracker assumptions

H07 observes the synthetic trajectory at 10 Hz between route metres 100 and 220. It quantizes longitudinal position, outward offset and speed to tenths and assumes correct association to the last vehicle beacon. It has no independent hardware input. After 1.5 seconds of silence following a moving beacon, four consecutive samples must show increasing outward offset at or beyond 12 m, falling speed and at least 1 m/s cumulative speed loss. This rule was developed on the scripts. The alert does not confirm a collision.

For drive 8 the onset is 9.0 s. Detection ends when H07 sends the first DEPART message. The report estimates the stopping point using constant deceleration over the observed interval with up to 10 m extrapolation. The same 2 m localization assertion applies. A later coverage notification is separate from the case. The existing vehicle, impact, rollover and radio-loss trajectories are unchanged.

Noisy or occluded tracks, misassociation, benign off-road turns, incomplete coverage and simultaneous sensor failures require independent evaluation. A real deployment would need additional roadside sensing. Radio silence alone still cannot identify a departure.

## How to interpret the results

- Simulated onset is 10.0 s for a guardrail strike, 11.5 s for the second vehicle's strike and 11.2 s for the start of the roll. The first vehicle alert ends detection timing. The desk opens a report on the first valid relay. Transmission timing includes retries. Times are simulation-clock readings, independent of playback speed.
- The simulated rollover rule now requires at least 1 s of sustained tilt and 0.7 s below 0.8 m/s. This change was tuned on the scripts. The collision rule still requires 1 s below 0.8 m/s after the shock and speed-loss criteria.
- The normal packet count matches sent frames to validated receptions, including beacons and acknowledgements. Drives 4, 8 and 9 have injected faults and are evaluated separately. The longest alert delays were 7.64 s in radio shadow and 1.24 s with corruption. Pending frames stay in memory for up to seven attempts per hop within a run. Recovery after a longer outage or process restart is untested.
- Duplicate challenges consist of 11 repeated vehicle alerts following lost acknowledgements and 77 additional event deliveries to the desk. Each original event must still have exactly one report. Repeat challenges are outside the normal delivery count.
- H07 is the only simulated bend. The test compares the zone and reported distance against the stopped vehicle's simulated route position within 2 m. It does not test selection among multiple bends or real GPS accuracy.
- The planned viewpoint stop represents a photoshoot. The script set also covers hard braking, normal travel, multiple vehicles, overtaking and a coverage gap. The simulation does not contact emergency services.

## Independent validation still needed

Freeze the detector before collecting a separate, independently labelled set of sensor traces. Define which departures qualify as accidents before scoring. Include non-impact departures, low-speed rolls, near misses, benign stops, imperfect location fixes and prolonged outages. Keep traces from the same trip together. Report confusion counts, uncertainty, missed events and separate network timings. Field impact and rescue times are outside this simulation.
