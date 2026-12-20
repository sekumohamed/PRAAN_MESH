# PRAAN-Mesh | Hairpin incident reporting

Choose **Code → Download ZIP** on GitHub and extract the archive, or clone the repository. With desktop Java 17+ installed, open **Start-PRAAN.cmd** on Windows or run `java -jar PRAAN-Mesh.jar` on macOS or Linux. Choose **Scenarios → Start 5-drive demo** to follow an incident from the vehicle through roadside post H07 to the control room.

[Explore the proposed hardware prototype](#proposed-hardware-prototype) · [Run the software](#4-setup-and-run)

![Guardrail scenario rendered by the desktop simulator](source/qa/incident-preview.png)

## 1. Theme and problem
**Official theme** — Emergency Care that Saves Crash Victims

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

### Proposed hardware prototype

**Design stage · USB-powered bench test.** The first experiment asks whether a real sensor event can travel from a vehicle node to a roadside receiver and create exactly one review case, even if the first acknowledgement is lost. The current JAR simulates the nodes over loopback. Firmware, a USB bridge and physical measurements remain future work.

#### Architecture

```mermaid
flowchart LR
  subgraph Vehicle["Vehicle V17"]
    IMU["LSM6DSOX motion sensor"] -->|I2C| V["Pico W · event detection"]
    Dial["Speed dial"] -->|ADC0| V
  end
  subgraph Post["Roadside H07"]
    H["Pico W · validate and queue"] --> LED["Receipt LED"]
  end
  V -->|Event over local Wi-Fi| H
  H -->|Receipt ACK| V
  H -->|USB serial| B["Proposed laptop bridge"]
  B -->|Case record| D["Test desk · H07 and evidence"]
  D -->|Case saved| B
  B -->|Delivery ACK| H
```

Use an isolated 2.4 GHz Wi-Fi access point with local client communication enabled. The laptop powers H07 through a USB data cable. V17 has its own USB supply. To test two vehicles, duplicate V17 with a distinct ID such as V42. This first link tests short-range delivery without internet. Mountain coverage and multi-hop routing require separate trials.

#### Parts and wiring

For one vehicle and one post, use two Raspberry Pi Pico W boards with headers, one Adafruit LSM6DSOX breakout, one 10 kΩ linear potentiometer, one red LED, one 1 kΩ resistor, breadboards, jumpers and two micro-USB cables. Use a laptop and a local access point.

![Vehicle IMU and speed dial circuit, plus the H07 acknowledgement LED circuit](docs/bench-wiring.svg)

Read the **physical header pins** with the board component side up and USB at the top. Disconnect USB before wiring. Use the specified breakout and 3.3 V logic. Keep the demonstrator isolated from vehicle power, vehicle wiring and live emergency systems.

| Node | Pico W physical pin | Connect to |
|---|---|---|
| V17 | 36 · 3V3 OUT | IMU VIN and one outer terminal of the dial |
| V17 | 3 · GND | IMU GND |
| V17 | 6 · GP4 and 7 · GP5 | IMU SDA and SCL respectively, using I2C0 |
| V17 | 31 · GP26 / ADC0 | Dial centre wiper |
| V17 | 33 · AGND | Other outer terminal of the dial |
| H07 | 21 · GP16 | 1 kΩ resistor in series with LED anode |
| H07 | 23 · GND | LED cathode, usually the shorter lead |

Check the [Pico W pinout](https://datasheets.raspberrypi.com/picow/PicoW-A4-Pinout.pdf), [board datasheet](https://datasheets.raspberrypi.com/picow/pico-w-datasheet.pdf) and [Adafruit breakout pinout](https://learn.adafruit.com/lsm6dsox-and-ism330dhc-6-dof-imu/pinouts) before assembly. Leave the breakout address jumper unchanged and look for `0x6A` on the I²C bus. The dial supplies a **synthetic speed input**. A real vehicle would need an independently validated speed source.

#### Event workflow

```mermaid
flowchart TD
  A[Calibrate stationary IMU and read dial] --> B[Sample motion and speed]
  B --> C{Impact or sustained tilt with supporting evidence?}
  C -->|No| B
  C -->|Yes| E[Save event with stable ID]
  E --> F[Send to H07]
  F --> G{Receipt ACK?}
  G -->|Timeout| R[Back off and retry same ID]
  R --> F
  G -->|Yes| B
  F --> H{Valid packet at H07?}
  H -->|No| X[Log and discard]
  H -->|Yes| I[Queue once and ACK every valid copy]
  I --> J[Forward pending records over USB]
  J --> K{Desk confirms save?}
  K -->|No| L[Retain until link returns]
  L --> J
  K -->|Yes| M[Mark delivered and retain duplicate history]
```

- **Detection.** Log raw acceleration, rotation, dial speed and timestamps. Compare motion and stillness with the simulator's 20 ms processing cycle. Recalibrate thresholds from labelled bench traces before using them on sensor data.
- **Delivery.** Reuse the [PM1 field definitions](source/IMPLEMENTATION.md#wire-format) where possible. Add a boot session ID to the vehicle ID and sequence number for deduplication across resets. H07 should flash the LED once per new accepted event. A receipt confirms storage at H07 only. The desk must acknowledge its own save. Bound retries and expose any undelivered records for review.
- **Location and silence.** H07 identifies the receiving bend. Show the search zone as unknown unless a measured position or independent checkpoint supports it. A missing beacon alone should produce a coverage warning. Testing silent departures requires another sensor, such as a separately validated roadside tracker.

#### First bench tests

| Test | Expected observation |
|---|---|
| Power up and rotate the sensor slowly | I²C responds, orientation changes and the dial spans its calibrated range. |
| Turn the dial to zero with the board stationary | A normal stop produces no case. |
| Inject a labelled impact trace in test firmware | One H07 receipt and one desk case share the event ID. Record onset, receipt and case times separately. |
| Drop the first receipt ACK | V17 retries the same event. H07 acknowledges again and the desk shows one case. |
| Pause the laptop bridge while keeping H07 powered | H07 retains the event and delivers it when the bridge resumes. |
| Run V17 and V42 together | Each vehicle retains its own event sequence and case history. |

These are proposed acceptance checks. Section 6 reports software results only. Before any field trial, validate sensor mounting, power protection, authenticated communication, outage recovery and location accuracy in a controlled environment.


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
Browse the [sample data and labels](sample-data/README.md) or try the [two-trip replay](sample-data/example.csv). The desktop demo and 6,400-trip replay include all required data.

All six datasets and their labels are in `sample-data/`. To regenerate the additional VehicleAccidentAI samples, save [the original generator](https://github.com/akhilesh618a/vehicleaccidentai/blob/9a7b0daa1a39d490b178e802872c250cfcbad4da/simulation/accident_scenarios.py) as `source/qa/external-generator.txt`. Preserve original line endings for checksum verification.

- The app generates 11 scripted drives locally. It includes the terrain, fonts and font licences in [assets](source/assets).
- The [held-out benchmark](sample-data/mujoco-holdout-sensors.csv) contains 6,400 trips of 16 samples each. The [MuJoCo generator](source/qa/physics_trips.py) records the first chassis-to-wall contact at a 5 ms simulation step, separately from noisy 1 Hz telemetry. Controls cover coasting, braking and braking on uneven ground. Eight new seeds, 83715921–83715928, were used after freezing the detector.
- [Earlier evaluations](FRESH-EVALUATION.md) cover development samples and [VehicleAccidentAI](EXTERNAL-EVALUATION.md). Some older reports describe earlier builds. Use the results below for this submission.
- Optional regeneration in a disposable copy uses Python 3.13, NumPy 2.3.5 and MuJoCo 3.3.7. From source/qa run **python holdout8.py java** with the original root JAR. It overwrites the benchmark CSVs. Platform differences may affect physics generation. The supplied CSVs are sufficient for exact replay.

## 6. Results and limitations

| Test | Observed result |
|---|---|
| [Interactive engine suite](source/qa/recheck/regression.txt) | 121/121 runs completed. 77/77 scripted incidents detected, 0/77 false alerts. Worst detection time 2.82 s. |
| Normal simulated communication | 2,591/2,591 packets delivered. Maximum alert-to-desk delay 460 ms. 88/88 duplicate challenges blocked. |
| [Held-out 1 Hz replay](source/qa/holdout8.txt) | 2,520/2,560 contacts flagged within 3 s (98.44%). No false alerts in 3,840 controls. |
| Very low rotation, peak gyro magnitude below 12°/s | 309/320 flagged within 3 s (96.56%). Eleven missed. Maximum delay among detections 2.00 s. |

Only a first alert from contact through three seconds counts. The low-rotation subset exceeded the 95% target on this sample. Its approximate 95% Wilson interval is 93.95%–98.07%. These are simulated contacts from the same generator family used in development. They do not establish field accuracy or injury reduction.

Radio shadow increased maximum desk delay to 7.64 s. A silent vehicle without sufficient roadside evidence can remain unconfirmed. The simulation has no physical radio, durable queue or authenticated emergency dispatch. A pilot would need independent vehicle and roadside recordings, human review of event labels and measured communications coverage.

## 7. Demo and pitch links
The interactive demo is built into the [application](PRAAN-Mesh.jar). Use the walkthrough in section 2. 

- [Watch the demo video](https://drive.google.com/file/d/1g7mVmABDkSroR2H-K3uAl5TVeBcFq570/view?usp=sharing)
- [View the pitch deck](https://drive.google.com/file/d/1EjSaCGwMiztG6NJAzMkyAmGtnguYxBbt/view?usp=sharing)

## 8. Team members

- Jonathan Christopher R
- Pradyun K M
- Philip Godfrey R J
- Seku mohamed hanifa A
