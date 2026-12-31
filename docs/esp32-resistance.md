# Automatic resistance: design proposal

Status: proposal, nothing built. **[A]** marks an assumption to verify on the bike before relying on it.

## Goal

The app sets a resistance target and a motor turns the knob to it. The rider can always override by hand, and pressing the knob down must still brake the flywheel.

## Hardware

- ESP32 dev board, TMC2209 driver in UART mode (current limit, StallGuard), and a 12 V supply of about 2 A **[A]** with a buck converter for the ESP32.
- NEMA 17 stepper of about 0.4 N·m **[A]**, driving a pulley on the knob by belt at about 3:1 **[A]**. Measure knob torque across its range first, then size the motor for twice the peak.
- The belt and pulley must let the knob **slide down freely** for the brake. A splined or keyed pulley held by a fixed bracket does this; a coupling clamped to the end of the knob does not.
- No worm or high-ratio gearbox. With the driver off, the rider must be able to turn the knob easily.
- Home switch near minimum resistance. A second switch at the high end is optional.

## Control

The app already reads resistance in percent, so it closes the outer loop; the ESP32 owns motion and safety.

1. The app sends a target and the latest reading, with its age, about 5 times a second **[A]**.
2. The ESP32 moves by `(target - reading) x steps per percent`, at limited speed and acceleration, and stops within ±1% **[A]**.
3. Steps per percent comes from a slow calibration sweep. The knob is probably not linear **[A]**, so store a small table.
4. If the motor moves by the equivalent of 5% **[A]** and the reading does not follow, stop and report a fault: the belt slipped or the readings are wrong.

A reading older than 1 s **[A]** stops motion. In the app this is a `ResistanceController`: `setTarget`, `stopMotion`, `state`, `targetPct`.

## Transport: use BLE GATT

| | BLE GATT | Wi-Fi (WebSocket) |
|---|---|---|
| Setup | Pair once, no credentials | Needs network details and discovery |
| Depends on | The two devices only | Router and home network |
| Link loss | Reported by the stack | Needs its own heartbeat |
| Main risk | Shares the tablet's radio with heart rate **[A]** | Outages and latency spikes |

BLE is recommended because a router problem should not affect a moving motor. Test it with heart rate connected at the same time. Require bonding, so a neighbour cannot turn the knob. Wi-Fi can still be used for firmware updates while parked.

One service, little-endian, two characteristics:

- **Command** (write with response): `u8 version, u8 op, u16 seq, u8 targetPct, u8 readingPct, u16 readingAgeMs`. `op`: 0 stop, 1 hold target, 2 home, 3 clear fault.
- **Status** (notify, on change and once a second): `u8 version, u8 state, u16 lastSeq, i32 positionSteps, u8 fault`. `state`: unhomed, homing, idle, moving, manual, fault.

## Safety

These rules live in the firmware and hold whatever the app does.

- **Physical e-stop** within reach, cutting motor power directly rather than through software.
- **Watchdog:** no valid command for 1 s **[A]**, or a disconnect, stops motion and releases the motor. An ESP32 hardware watchdog covers a firmware hang. The driver's enable line is pulled to off, so a reset also releases it.
- **Homing:** no target is accepted until homed. Home slowly, toward lower resistance, only on the rider's request, and again after every power loss.
- **Travel limits:** soft limits inside the calibrated range, plus the home switch. Cap the top at 70% **[A]** at first.
- **Torque limit:** set the driver current to the least that turns the knob reliably. StallGuard is a second check, not the only one, since it is unreliable at low speed.
- **Rate limit:** at most 5% per second **[A]** upward, so the pedals never lock up suddenly. Downward may be faster.
- **Manual override:** if the reading changes without a commanded move, release the motor and enter `manual` until the rider sets a new target.
- **Brake:** check the full press-down travel with the motor off, holding and moving. If the mount hinders it at all, do not ride with it.
- **Guarding:** cover the belt and pulleys, and keep cables clear of the flywheel and cranks.

## Order of work

1. Measure knob torque, turns across the range, and brake travel. Replace the **[A]** values.
2. Bench-test motor, driver, e-stop and watchdog, off the bike.
3. Mount it and check the brake and manual turning with the power off.
4. Calibrate, then test the loop with nobody riding, then ride with a low cap.
5. Add the app's BLE controller and a target control on the ride screen.
