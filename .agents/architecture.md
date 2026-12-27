# Architecture & Subsystem Layout

Registry of active subsystems and controller bindings. Update this file when adding, removing,
or rebinding anything. Keep entries short; the code is the detail.

## Subsystems

| Subsystem | Folder | Hardware IO | Sim IO | Notes |
| :--- | :--- | :--- | :--- | :--- |
| Drive | `subsystems/drive/` | `ModuleIOTalonFX`, `GyroIOPigeon2` | none | CTRE swerve, Phoenix odometry thread |

## Controller Bindings

| Controller | Port | Input | Action |
| :--- | :--- | :--- | :--- |
| Driver (`drv`) | 0 | Left stick / right stick X | Field-relative drive |
| Driver (`drv`) | 0 | A (hold) | Drive with heading locked to 0° |
| Driver (`drv`) | 0 | X | Stop with modules in X pattern |
| Driver (`drv`) | 0 | Menu | Reset gyro to 0° |
| Operator (`op`) | 1 | — | Unbound |

## Test Hub support (`hub/`, `util/`)

Not a subsystem: logging and identity for the team's robot-test-hub. All of it only logs; none of it changes goals or outputs.

| Piece | Where | Notes |
| :--- | :--- | :--- |
| Build identity | `build.gradle`, `util/HubIdentity`, `util/HubConfiguration` | git/source/config hashes recorded as metadata |
| Status | `util/TestHubStatus` | `/Telemetry/TestHub/Status`, robot/boot/run identity |
| Rotating recording | `hub/RotatingLogReceiver` | Opt-in `-Dfrc.testHubRecordingDir=<abs path>`; otherwise REAL logs compressed `.wpilogxz` files to `/U/logs` |
| Note markers | `hub/TestHubMarkers` | Opt-in `-Dfrc.testHubMarkersEnabled=true` |
| Practice counters | `hub/PracticeEvents` | `PracticeEvents.record("Action")` logs `PracticeEvents/<Action>Count`; not called yet |
| Replay | `Constants.simMode`, `replayLog` task | `-Dfrc.replay=true`; `./gradlew replayLog -PreplayLog=<log>` (no GUI) |
