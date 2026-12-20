# Three-second sensitivity on fresh simulation trips

## Updated 1 Hz detector

The revised JAR (SHA-256 161D122251C7CDC1472CF529F05B56303147C83D9235232C9AAB194EE3826BE5) uses the same first-alert scoring and sensor-only input. Both original files and their labels were checked against their prior hashes. Late and missed alerts count against sensitivity.

| Replay | On time | Late | Missed | Within 3 seconds | False alerts |
|---|---:|---:|---:|---:|---:|
| VehicleAccidentAI original draw | 1,199 | 1 | 0 | 99.92% | 0/1,600 |
| MuJoCo original draw | 316 | 0 | 4 | 98.75% | 0/480 |
| VehicleAccidentAI seed 19463285 | 1,199 | 1 | 0 | 99.92% | 0/1,600 |
| MuJoCo seed 720491 | 319 | 0 | 1 | 99.69% | 0/480 |

All 160 original center strikes and 156 of 160 edge strikes triggered within two seconds. For the exploratory low-rotation subgroup (maximum sampled three-axis gyro magnitude below 12 degrees/s), on-time detection reached 35/35 on each sample. Maximum delays were 1.980 and 1.995 seconds. The second sample improved from 33/35. Both samples informed tuning. These small groups cannot establish field sensitivity. Run `python check_low_rotation.py` after both replays to reproduce the [subgroup scores](source/qa/recheck/low-rotation.txt).

The new rule confirms at least 80% of a one-second speed loss persists at the next sample. After a steady approach, a drop of 9 m/s can qualify without any rotation. A drop of 6 m/s can qualify with sustained low residual movement and a level subsequent speed. For a fading slide, an 8 m/s loss can qualify when speed falls from at least 1.8 km/h after impact to at least 0.9 km/h at confirmation, with a yaw change of at least 3 degrees/s after a stable approach. A separate branch accepts a 4 m/s drop with a sharp yaw change. The existing rapid braking rule now requires additional tilt or pitch evidence to reject oscillating roll during braking. The longer fallback remains active. These are simulation heuristics. Exceptional braking, sensor faults lasting multiple seconds or contact with little speed loss can still confound them.

The first two datasets informed development. Additional draws use different seeds from the same generators. They were also run with an intermediate build. No claim of independent field validation is supported. This update only changes 1 Hz CSV review. It does not alter the built-in 50 Hz engine or trigger dispatch.

From source/qa run `python fresh_check.py java recheck` and `python fresh_check.py java verify-draw` with Java on PATH. These reuse saved inputs. See [original draw results](source/qa/recheck/benchmarks.txt), [additional draws](source/qa/recheck/final-newdraw.txt), [prior 2,640 trips](source/qa/recheck/original.txt), [app regressions](source/qa/recheck/regression.txt), [exit counters](source/qa/recheck/ExitCheck.txt) and [controls](source/qa/recheck/PositionCheck.txt).

## Previous build

The previous 1 Hz detector passed fresh draws from the familiar generator and failed a separate rigid-body contact stress test. Neither dataset is independently collected field evidence.

| Test | On time | Late | Missed | Timed sensitivity | False alerts |
|---|---:|---:|---:|---:|---:|
| VehicleAccidentAI, fresh seed | 1,199 | 1 | 0 | 99.92% | 0/1,600 |
| MuJoCo barrier contacts | 0 | 0 | 320 | 0% | 3/480 (0.625%) |

## Protocol

The packaged JAR SHA-256 before and after testing was C415A33C1BBC61CD3BA222EF33050888BCE6F764B22A79686EF4811112160055. No tuning occurred. Each trip has a unique ID. Sensor and label files are written separately before inference. Only the sensor CSV goes to the packaged app via --replay-1hz. The first alert must fall within [0, 3] seconds of onset. Late, early and absent alerts fail the timed metric. A negative trip with any alert is a false positive. There were no early or repeated alerts.

## Familiar generator

Seed 81374621 produced 264,441 samples across 2,800 new trips using the [third-party simulator](https://github.com/akhilesh618a/vehicleaccidentai/blob/9a7b0daa1a39d490b178e802872c250cfcbad4da/simulation/accident_scenarios.py). Its event flag sets the label and its impact phase starts at floor(0.4 × trip length). Each of seven classes has 400 trips. One minor accident, T01741, triggered after five seconds. All major crashes and rollovers were on time. The generator was previously inspected during development.

## Different simulator

Seed 284375 produced 800 fresh trips with 16 samples each. The evaluation harness defines the scenes. MuJoCo 3.3.7 supplies shell-to-wall contact and first contact time independently of the detector at 5 ms steps. Controls are coasting, braking and braking with oscillating roll torque. The simplified sliding rigid box lacks tires, suspension, deformation and calibrated sensor mounting. Contact includes glancing strikes. These results cannot estimate real fleet sensitivity.

Of 320 contact trips, 317 had a speed range of at least 6 m/s. None had two sampled X/Y gyro magnitudes at or above 12, and maximum absolute sampled tilt was 0.73 degrees. Both the early rotation rule and longer tilt rule missed them. All three false positives were in the 160 oscillating-brake controls (T00705, T00783 and T00787). The negative populations differ, so observed rates cannot establish a change in underlying risk. These tests do not cover roadside sensing.

## Evidence

- [Familiar-generator scores](source/qa/recheck/sibling/scores.csv) and [MuJoCo scores](source/qa/fresh/physics/scores.csv)
- [Scoring harness](source/qa/fresh_check.py) and [physics model](source/qa/physics_trips.py)
- [App regressions](source/qa/recheck/regression.txt), [exit counters](source/qa/recheck/ExitCheck.txt) and [position controls](source/qa/recheck/PositionCheck.txt)

The sibling and physics generation commands require the old JAR to protect original evidence. Use the recheck commands above with the current build.

