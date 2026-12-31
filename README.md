# PeloDash

A dashboard for the original Peloton Bike (tablet PLTN-RB1VQ, Android 11). It is a sideloaded Android app that shows your live ride numbers, reads heart rate over Bluetooth, opens your media apps, and keeps your numbers on top of them.

It is a personal project and is not affiliated with Peloton.

## Features

- Live power, cadence, resistance and speed with averages and maximums, plus a five-minute power trace
- Distance, output (kJ), estimated calories and ride time
- Rides start when you pedal; pause, resume, and a summary when you end one
- Asks who's riding when it starts, and again after a period of inactivity that you set
- Workouts recorded with nobody chosen can be claimed later, and any workout can be moved to another rider
- Can be the tablet's home screen, with its own icon on the Home button
- Finds new versions by itself and installs them when you confirm
- A profile for each rider: seat height, seat depth and handlebar height shown before the ride, and their own heart-rate device
- Rides saved as they happen, and a house leaderboard with a chart: distance, output, calories, time, rides and best average power, by week, month, year or all time
- Heart rate from a Pixel Watch 3 or any Bluetooth heart-rate strap
- A row of pinned apps on the ride screen, and a list of everything installed
- An overlay with the numbers you choose, shown over other apps
- Miles or kilometres
- A simulated bike, for trying the app on another Android 11+ device

Not built yet, with proposals in this repository: [automatic resistance control](docs/esp32-resistance.md) and [sending workouts to Home Assistant](docs/home-assistant.md).

## Build

You need JDK 17 or newer and the Android SDK with platform 35. Set `ANDROID_HOME`, or put `sdk.dir=/path/to/sdk` in `local.properties`.

```sh
./gradlew :app:assembleRelease       # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest     # unit tests
```

Set `PELODASH_KEYSTORE` and `PELODASH_KEYSTORE_PASSWORD` to sign the release build with your own key (alias `pelodash`). Otherwise it uses this computer's Android debug key. Android refuses to install one over the other, and uninstalling to get round that deletes your riders and rides.

## Release

GitHub Actions tests and builds every push to `main` and every pull request. To publish a version:

1. Change `appVersion` in `app/build.gradle.kts` and push it.
2. Push a matching tag, for example `git tag v1.2.0 && git push origin v1.2.0`.

The workflow signs the APK and attaches it to a GitHub release. It needs two repository secrets: `PELODASH_KEYSTORE_BASE64` (the keystore file, base64-encoded) and `PELODASH_KEYSTORE_PASSWORD`. Keep a backup of the keystore: without it, installed copies can't be updated.

Installed copies check the repository's latest release twice a day. They read it without signing in, so the repository has to be public. A build made by a fork's workflow checks the fork.

## Install

Turn on ADB over the network on the bike, then:

```sh
adb connect <bike-ip>:5555
adb -s <bike-ip>:5555 install -r app/build/outputs/apk/release/app-release.apk
```

The first time you open it, tap **Allow overlay** and enable PeloDash in the list. You can also grant it from the computer:

```sh
adb -s <bike-ip>:5555 shell appops set dev.homelab.pelodash SYSTEM_ALERT_WINDOW allow
```

Media apps are sideloaded the same way. PeloDash lists them as soon as they are installed.

PeloDash keeps running behind other apps so that the ride and overlay continue. To end it, use **Stop PeloDash** in Settings or **Stop** in its notification.

## Home screen

In **Settings > Home screen**, tap **Choose home screen** and pick PeloDash. The Home button and a restart then open it. **Tablet settings**, the tablet's other home screens and **Change home screen** are in the same place, and every installed app is under **Apps**.

The logo on the Home button is part of Peloton's system software and can't be replaced. PeloDash can cover it with its own icon instead, which takes an accessibility service: turn on **PeloDash home icon** under **Accessibility settings**. The service only draws the icon. It asks for no access to the screen's contents, and taps go through to the real button.

## Who's riding

If nobody pedals or touches PeloDash for 10 minutes, it saves and ends the workout and asks who's riding again. Change the time, or turn this off, under **Settings > End after inactivity**.

A workout recorded with nobody chosen is saved as unclaimed. To claim it, open **Riders > Unclaimed** and tap **Claim**.

## Heart rate

Pixel Watch 3:

1. On the watch, open **Settings > Connectivity > Share Heart Rate**, or use the **Connected Fitness** quick-settings tile.
2. Tap **Connect** on the watch.
3. In PeloDash, open **Settings**, tap **Find heart-rate devices** and pick the watch.
4. If a code appears, confirm it on both screens.

For a strap, put it on and start at step 3. ANT+ only straps are not supported.

Android 11 returns Bluetooth scan results only to apps with the Location permission, and only while Location is on. PeloDash asks when you start a search and does not use your location. It reconnects to the last device by itself; **Forget** stops that.

## Limits

- Calories and speed are estimates calculated from power. They will not exactly match Peloton's or your watch's.
- Rides under a minute and simulated rides are not saved. Guest and unclaimed rides are saved but stay off the leaderboard until someone claims them.
- Riders and rides are stored only on the bike. Uninstalling PeloDash or resetting the tablet deletes them.
- Bike data comes from a private service in Peloton's own software. A firmware update may break it.
- Only the original Bike is supported, not the Bike+ or Tread.

## Credit

[Grupetto](https://github.com/selalipop/grupetto) documented how to read the bike's sensors. PeloDash uses those protocol facts with its own code.

## Licence

[MIT](LICENSE)
