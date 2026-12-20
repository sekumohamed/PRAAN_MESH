# PRAAN-Mesh | Hairpin incident reporting
**Software proof of concept · Card 02 · Offline desktop simulation**

Choose **Code → Download ZIP** on GitHub and extract the archive, or clone the repository. With desktop Java 17+ installed, open **Start-PRAAN.cmd** on Windows or run `java -jar PRAAN-Mesh.jar` on macOS or Linux. Choose **Scenarios → Start 5-drive demo** to follow an incident from the vehicle through roadside post H07 to the control room.

![Guardrail scenario rendered by the desktop simulator](source/qa/incident-preview.png)

## 1. Theme and problem
**Official theme** ______________________________

**Road safety focus — post-crash response on mountain roads.** A vehicle can leave a blind hairpin out of sight of passing drivers. If occupants cannot call for help, a control room needs a way to identify a likely incident and narrow the search without treating every photo stop or lost signal as a crash.

## 2. Solution overview
PRAAN-Mesh lets reviewers play the roles of a vehicle operator and a control-room operator. Simulated vehicles report suspected impacts and rollovers to a roadside receiver. The desk shows an incident ID, the bend, a probable search zone and supporting evidence. No emergency service is contacted.

Try these comparisons with automatic progression switched off.

| Drive | What to observe |
|---|---|
| 1 Guardrail impact vs 2 Viewpoint stop | Watch the impact produce a case while the ordinary stop stays quiet. |
| 4 Radio shadow | Follow retries in the packet log and compare detection time with desk receipt. |
| 8 Silent departure | Inspect what the roadside tracker contributes when the vehicle cannot report. |
| 11 Same-lane overtake | Change one car's live speed. Follow both IDs to the exit and check for two exits. |

## 3. How it works
1. **Vehicle.** The 50 Hz engine combines simulated shock, speed loss, tilt and stillness. Each car has its own state. Drive setup changes starting positions and speeds. Live speed changes preserve the ongoing run.
2. **Roadside post.** H07 receives packets over local UDP, validates checksums, acknowledges delivery and forwards events. Retries are bounded and held in memory. A simulated roadside track can also supply departure evidence.
3. **Desk.** Duplicate IDs are suppressed. A missing heartbeat alone prompts a coverage check. Zones Z1–Z3 indicate the last road reference, not a precise casualty location.
4. **Separate replay test.** A 1 Hz CSV detector uses changes in speed and rotation plus subsequent samples to flag records for review. It does not send desk alerts. Its scores measure sensor review separately from the interactive simulation.

See [engine and protocol notes](source/IMPLEMENTATION.md) and [Java source](source/src). Scenario settings and thresholds are in the source. No trained model, account, API key, hardware or internet connection is needed to run the app.

## 4. Setup and run
Use a desktop JDK 17 or newer with Java on PATH. Extract all files before launching. Allow local loopback UDP. From the extracted project directory run one command at a time.

~~~text
java -jar PRAAN-Mesh.jar
java -jar PRAAN-Mesh.jar --test
python verify_replay.py
~~~

Close the window before continuing in the same terminal. The second command runs the built-in suite and should end in PASS. The third uses Python 3.10+ with only its standard library. It verifies the input hashes, runs the shipped JAR on sensor data alone and scores its output against the separate labels. If needed, pass the full Java executable path in quotes after the script name.

**Build from source** with a JDK, starting at the project root.

~~~text
cd source
java Build.java
java -jar PRAAN-Mesh.jar --test
~~~

The build creates a second JAR in source. The launcher uses the root copy. See [controls and troubleshooting](START-HERE.txt).

The [GitHub Actions workflow](.github/workflows/verify.yml) checks both JARs on pushes and pull requests. From the root, use `python verify_replay.py java source/PRAAN-Mesh.jar` to test a fresh build against the same benchmark.

## 5. Data and components
The desktop demo and 6,400-trip replay include all required data. For optional historical comparisons, obtain the original files from [VehicleAccidentAI at the recorded revision](https://github.com/akhilesh618a/vehicleaccidentai/tree/9a7b0daa1a39d490b178e802872c250cfcbad4da). Save `dataset/vehicle_sensor_dataset.csv` as `source/qa/external.csv` and `simulation/accident_scenarios.py` as `source/qa/external-generator.txt`. Preserve original line endings for checksum verification.

- The app generates 11 scripted drives locally. It includes the terrain, fonts and font licences in [assets](source/assets).
- The [held-out benchmark](source/qa/holdout8/physics) contains 6,400 trips of 16 samples each. The [MuJoCo generator](source/qa/physics_trips.py) records the first chassis-to-wall contact at a 5 ms simulation step, separately from noisy 1 Hz telemetry. Controls cover coasting, braking and braking on uneven ground. Eight new seeds, 83715921–83715928, were used after freezing the detector.
- [Earlier evaluations](FRESH-EVALUATION.md) cover development samples and [VehicleAccidentAI](EXTERNAL-EVALUATION.md). Some older reports describe earlier builds. Use the results below for this submission.
- Optional regeneration in a disposable copy uses Python 3.13, NumPy 2.3.5 and MuJoCo 3.3.7. From source/qa run **python holdout8.py java** with the original root JAR. It overwrites the benchmark CSVs. Platform differences may affect physics generation. The supplied CSVs are sufficient for exact replay.

## 6. Results and limitations

| Test | Observed result |
|---|---|
| [Interactive engine suite](source/qa/holdout8/regression.txt) | 121/121 runs completed. 77/77 scripted incidents detected, 0/77 false alerts. Worst detection time 2.82 s. |
| Normal simulated communication | 2,591/2,591 packets delivered. Maximum alert-to-desk delay 460 ms. 88/88 duplicate challenges blocked. |
| [Held-out 1 Hz replay](source/qa/holdout8.txt) | 2,520/2,560 contacts flagged within 3 s (98.44%). No false alerts in 3,840 controls. |
| Very low rotation, peak gyro magnitude below 12°/s | 309/320 flagged within 3 s (96.56%). Eleven missed. Maximum delay among detections 2.00 s. |

Only a first alert from contact through three seconds counts. The low-rotation subset exceeded the 95% target on this sample. Its approximate 95% Wilson interval is 93.95%–98.07%. These are simulated contacts from the same generator family used in development. They do not establish field accuracy or injury reduction.

Radio shadow increased maximum desk delay to 7.64 s. A silent vehicle without sufficient roadside evidence can remain unconfirmed. The simulation has no physical radio, durable queue or authenticated emergency dispatch. A pilot would need independent vehicle and roadside recordings, human review of event labels and measured communications coverage.

## 7. Demo and pitch links
The interactive demo is built into the [application](PRAAN-Mesh.jar). Use the walkthrough in section 2. 

**Demo video** ______________________________

**Pitch deck** ______________________________

