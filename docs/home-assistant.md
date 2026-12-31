# Home Assistant: design proposal

Status: proposal, nothing built. **[A]** marks an assumption to test before relying on it.

## Goal

Finished workouts, and a few live numbers, appear in Home Assistant so that it can chart them and run automations: fan on when a ride starts, lights back up when it ends.

## Options

| | Companion-app API | MQTT discovery | Webhook trigger |
|---|---|---|---|
| Needs in Home Assistant | Nothing extra (`mobile_app` is in `default_config`) | A broker and the MQTT integration | An automation and template sensors, written by hand |
| Needs in PeloDash | HTTP only | An MQTT client | HTTP only |
| Creates its own device and sensors | Yes | Yes | No |
| Credential kept on the bike | A webhook ID that reaches only this device's webhook | Broker login | A webhook ID |
| Notices when the bike goes offline | No | Yes, with a last-will message | No |

**Recommended: the companion-app API.** It gives a proper device with sensors and needs no new library. MQTT is the better choice if live numbers during the ride turn out to matter most.

## How it would work

1. In Settings, enter the Home Assistant address and a long-lived access token once.
2. PeloDash registers with `POST /api/mobile_app/registrations` and stores the webhook ID it gets back. The token is then discarded.
3. It registers its sensors with `register_sensor` messages to `/api/webhook/<id>`, and updates them with `update_sensor_states`. These calls need no token, so the webhook ID has to be kept like a password.

Per rider: total distance, output, ride time and number of workouts, as ever-growing totals (`total_increasing` **[A]**), so Home Assistant can work out daily, weekly and monthly figures.

For the bike: whether someone is riding, who, and power, cadence and heart rate, sent every 10 seconds while riding **[A]**.

When a workout ends: a `pelodash_workout` event (`fire_event`) with the rider and every total, for automations.

## Details that matter

- **Send later:** keep a "sent" mark on each ride and retry, so nothing is lost while Home Assistant is down. Totals come from the bike's own database, so a late update is still right.
- **Claimed workouts:** claiming or moving one changes two riders' totals. A total that goes down looks like a meter reset to `total_increasing`. Use `total` instead if that spoils the statistics **[A]**.
- **History:** Home Assistant stamps updates with the time they arrive and keeps 10 days of detail by default. The bike stays the record of past workouts. Workouts from before the link would appear only in the totals.
- **Privacy:** heart rate is health data. Make it a separate switch, off by default, and send guest workouts without a name.
- **Local address:** Android blocks plain `http://` unless the app allows it. Allow it for this feature only, and never send the token to an address the rider did not type.

## Order of work

1. Register, per-rider totals and the workout event. This is the useful part.
2. Riding state and live numbers.
3. An example dashboard and a "ride started" automation in this folder.

Sources: [setup](https://contributors.home-assistant.io/companion/mobile-app-api/setup/), [sensors](https://contributors.home-assistant.io/companion/mobile-app-api/sensors/), [sending data](https://contributors.home-assistant.io/companion/mobile-app-api/sending-data/), [MQTT](https://www.home-assistant.io/integrations/mqtt/), [recorder](https://www.home-assistant.io/integrations/recorder/).
