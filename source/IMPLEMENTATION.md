# PRAAN Mesh desktop simulator

This standalone edition focuses on eleven automated vehicle-to-infrastructure drives. It does not import the previous browser lab or its 50-item manual fault register. It retains the H07 geometry, checkpoint context and the distinction between traffic uncertainty and incident evidence. Each drive starts fresh. All cases remain simulated.

## Implementation and extension order

1. In src/Engine.java, change the manoeuvre in Car.step. The simulation advances a piecewise linear speed and lateral offset every 20 ms and integrates speed along a 300 m road. Its two straight legs are joined by a 25 m radius semicircle. Position fixes update every 200 ms with a small synthetic error. Exit and entry counts are virtual observations. Case 03 withholds the second exit tag while keeping its radio identity.
2. Review the vehicle rules independently of the drive label. A longitudinal peak of at least 3.5 g with speed loss of at least 8 m/s across the 320 ms buffer latches a candidate for 3 s. It requires at least one second below 0.8 m/s. A second rule requires at least one second at 65 degrees of tilt or more and 700 ms of stillness. These constants are illustrative. There is no trained model or validated crash criterion. The two sensor readings at H07 are proxies derived from the same simulated impulse and distance. They supply context and are correlated with vehicle evidence. They are not independent field corroboration.
3. Inspect Frame, send, transit and attempt in src/Engine.java. Each logical node binds an ephemeral UDP port on IPv4 loopback. The simulator places serialized frames onto the local socket after a configured virtual delay. Radio losses occur before socket transmission. A corrupted packet is actually sent with modified payload bytes. Beacon loss is tolerated. Event and coverage messages require per-hop acknowledgements. Retries use the original event ID with increasing intervals of 0.8, 1.6 and then 2.4 seconds, capped at seven attempts per hop. The post and desk suppress duplicates. The clock uses simulated time. These delays do not measure the host network.
4. Inspect the desk and UI in src/Drive.java. A CRC-checked event arriving via H07 creates a case. An isolated gap in received vehicle heartbeats after 3.5 seconds while gate counts remain unmatched creates a coverage notice. The scene can show an off-road vehicle even while the desk lacks proof of an incident. A valid late message can clear the gap. In the two-car case the panel shows both event IDs in the log and the newest position on the desk. Positions are a last road reference in Z1, Z2 or Z3, never a casualty location.
5. Add an expected outcome to src/Verify.java for any new scenario. Rebuild and run the tests before the demo. For a future hardware pilot, replace the prescribed motion with synchronized recorded vehicle traces, collect independent roadside signals, then measure receipt loss, deduplication, missed incidents and false alarms on labelled runs. Keep real dispatch disconnected.

## Wire format

PM1|type|sender|destination|vehicle|sequence|time_ms|position_dm|speed_cm_s|peak_centi_g|roll_deg|speed_loss_cm_s|post_cue|CRC32

The ASCII CRC field represents the preceding bytes up to the final separator, excluding that separator. Node 0 is V17, 1 is V42, 2 is H07, 3 is the desk. The timestamp is the origin message creation time. Sequence values are unique per vehicle within a drive. The post correlates a simulated local pulse within two seconds with the message timestamp on arrival. In a long outage that cue may be unavailable. CRC checks for accidental corruption and supplies no sender authentication. This closed local demonstration has no remote device support, secure dispatch, or persistent outbox.

The model uses one beacon per second during ordinary travel. It stops beacons at exit or when the vehicle switches to a reliable incident message. Simulated vehicle-to-post latency is 200 or 220 ms, the post-to-desk leg is 240 ms and each receipt takes 140 ms. The illustrative received level uses distance, a sinusoidal fluctuation and scenario-specific attenuation. Below -102 dBm a simulated packet is lost. It is not a calibrated RF link budget, a radio protocol emulator or measured antenna performance. The map is schematic. The receiver label shifts for roll and silent departure so the vehicle remains visible.

## Build and checks

Use a JDK with the desktop and compiler modules, tested on OpenJDK 21. In this source folder run the following commands.

    java Build.java
    java -Djava.awt.headless=true -jar PRAAN-Mesh.jar --test
    java -jar PRAAN-Mesh.jar

Build.java targets Java 17 class files using the standard Java compiler API. All Java dependencies are standard library modules. The pre-rendered road art is embedded in assets/terrain.png. The optional qa/terrain.py art generator can be run from the parent of a folder named drive with the source tree in it and Python, NumPy, Pillow and SciPy installed. It is unnecessary for building the application. Font licences for DM Sans and DM Mono are included in assets.

For automated image checks run the following command after building.

    java -Djava.awt.headless=true -cp PRAAN-Mesh.jar Render

The renderer writes example frames to qa. The preview uses the same Java rendering routines as the desktop application. Running Render with space-separated zero-based scene indices emits 1440x900 BGR frames on stdout for encoding at 20 fps. This is a rendered preview, with no recorded operating-system window or sound.

The [shared regression report](qa/recheck/regression.txt) covers eleven scenarios, including deliberate misses, real loopback UDP transport, packet integrity, two-hop acknowledgement, UI handler actions, persistence of session traces and offscreen drawing. It does not test the Windows launcher, a live display, actual radio propagation or road safety effectiveness.
