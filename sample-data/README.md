# PRAAN-Mesh sample data

All readings are synthetic. The 1 Hz replay uses timestamp, vehicle ID, speed (km/h), tilt (degrees) and three angular rates (degrees/s). Labels are for scoring only.

## Try two trips

From the repository root run `java -jar PRAAN-Mesh.jar --replay-1hz sample-data/example.csv` or select [example.csv](example.csv) under **Scenarios → Replay 1 Hz CSV**.

The 32 readings come from the held-out physics sample. T00000 contacts the barrier at 7.365 s and triggers a review at 9 s. T03840 brakes on uneven ground and should stay quiet. These two trips are already counted below.

## Complete datasets

| Source | Trips | Readings | Labels |
|---|---:|---:|---|
| [VehicleAccidentAI original](external.csv) | 2,640 | 222,002 | [Episode boundaries and labels](episodes.csv) |
| [VehicleAccidentAI generator A](vehicle-a-sensors.csv) | 2,800 | 264,441 | [Labels](vehicle-a-labels.csv) |
| [VehicleAccidentAI generator B](vehicle-b-sensors.csv) | 2,800 | 262,804 | [Labels](vehicle-b-labels.csv) |
| [MuJoCo A](mujoco-a-sensors.csv) | 800 | 12,800 | [Labels](mujoco-a-labels.csv) |
| [MuJoCo B](mujoco-b-sensors.csv) | 800 | 12,800 | [Labels](mujoco-b-labels.csv) |
| [MuJoCo held-out sample](mujoco-holdout-sensors.csv) | 6,400 | 102,400 | [Labels](mujoco-holdout-labels.csv) |

The six datasets contain 16,240 trips. Separately, the [121 scripted runs](../source/qa/holdout8/regression.txt) exercise the desktop simulator. Use the [benchmark verifier](../verify_replay.py) for the 6,400-trip replay. For large CSVs, download the repository or use GitHub's raw file view.

## Provenance

[VehicleAccidentAI by akhilesh618a](https://github.com/akhilesh618a/vehicleaccidentai/blob/9a7b0daa1a39d490b178e802872c250cfcbad4da/dataset/vehicle_sensor_dataset.csv) supplied the original CSV. The file is byte-identical and renamed external.csv. Its extra columns include event labels. The [historical scoring script](../source/qa/low_rate_check.py) strips those columns before inference. Run the historical scripts from source/qa.

SHA-256 `f24ef6af8827bdd0b503db9f0e362683b132d9fb0705d0152ddb90750b0bab61`

The [physics generator](../source/qa/physics_trips.py) labels contact from the simulation engine. See [evaluation notes](../FRESH-EVALUATION.md) for the earlier test sets.
