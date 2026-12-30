# Q Dawn — Alarm Clock for Android

**English** · [繁體中文](README.zh-TW.md) · Android 13+ · 3.12 MB APK · [MIT](LICENSE)

**Keep your headphones connected. Wake up to your phone.**

Q Dawn (Q晨響) gives the phone speaker priority for alarms, even with Bluetooth headphones connected. Set a few backup alarms for a hard morning. When you dismiss the first one, Q Dawn can skip the backups and still remind you to leave.

[**Download v1.6.0 APK**](https://github.com/qbiexyz/q-alarm-clock/releases/download/v1.6.0/q-alarm-clock-1.6.0.apk) · [Release & SHA-256](https://github.com/qbiexyz/q-alarm-clock/releases/tag/v1.6.0) · [What’s new](CHANGELOG.md) · [Speaker compatibility](COMPATIBILITY.md)

<p>
  <img src="docs/en/alarms.png" width="31%" alt="Grouped alarms with names, notes and the next scheduled time">
  <img src="docs/en/ring.png" width="31%" alt="Ringing screen with an audio route, snooze button and slide to dismiss">
  <img src="docs/en/dial.png" width="31%" alt="Drag the hands or switch to the keyboard to set an alarm in 12-hour time">
</p>

## A different start tomorrow

When switching off a repeating alarm, choose **Skip next alarm** or **Keep off**. Skipping leaves the switch on. Review every time in a group before choosing **Skip next batch**, including overnight alarms and independent reminders. Use **I’m awake** instead to keep the departure reminder. Switching a group off and back on can rearm its skipped backups. Use **Restore** to bring back a specific occurrence.

- **Upcoming changes** appears only when needed. Move 7:00 to 7:20 and skip it. Restore the occurrence to keep 7:20, then cancel the time change to return to 7:00. Past times never replay.
- In **Next 7 days**, tap a date’s alarm to adjust it or show skipped alarms to restore them. Use the 15- and 30-minute dial shortcuts or set a one-off alarm for tomorrow or the day after.
- Long-press a group name to reorder. Duplicates keep times, sounds and backup rules and start off. Use the home card menu to put disabled alarms last.
- **Bedtime check** covers the schedule until the next local noon, permissions, volume and sound preview. **Alarm history** keeps 30 days of actions and Android-reported audio routes on this device.
- Name timer presets, copy lap times or a world time conversion and drag cities to reorder. Tap an hourly forecast for details and view the six-hour rain outlook.

<p>
  <img src="docs/en/skip.png" width="31%" alt="Review every alarm before skipping one batch">
  <img src="docs/en/changes.png" width="31%" alt="Restore a skipped alarm even after closing the app">
  <img src="docs/en/bedtime.png" width="31%" alt="Check the next alarm, permissions and alarm volume before bed">
</p>

## Try the speaker before bedtime

Android and the phone manufacturer have the final say on audio routing. Q Dawn requests the built-in speaker, checks the reported output and retries if necessary. It leaves Bluetooth connected and respects the system alarm volume. Timers follow the system audio output.

1. Install the signed APK over your existing official release. Allow notifications and check full-screen alarm access and the system alarm volume.
2. Take off your headphones, keep them connected and open **Settings → Speaker test**. The test has its own volume control.
3. Schedule a regular alarm a few minutes ahead with your chosen tone. Lock the screen and listen for the phone speaker. Repeat while media is playing through the headphones. Keep a separate backup alarm until you’ve confirmed the result.

[Share a device result](https://github.com/qbiexyz/q-alarm-clock/issues/new?template=speaker.yml) · [Read the test notes](docs/verification.md)

## Skip the backups, keep the reminder

Create a group and use the **+** beside its name. Set three alarms five minutes apart and make the second and third backups. Add a separate reminder in the same group.

| Time | Alarm | After you dismiss the 7 AM alarm |
| --- | --- | --- |
| 7:00 AM | Wake up | Dismissed |
| 7:05 AM | Backup | Skipped |
| 7:10 AM | Final backup | Skipped |
| 7:30 AM | Leave for work | Rings as scheduled |

Slide to dismiss or press a volume key while the ringing screen is active. Only future alarms marked as backups are skipped, even when the batch crosses midnight. Snoozing or letting an alarm time out keeps the backups active. You can undo a skip before the alarm is due. The next batch starts fresh.

## Adjust the next morning

- **Tap the large time** to change a regular alarm. Select **Next only** for a one-time change. If a backup would ring first, check the new order and optionally move the backups with it. Q Dawn flags overlaps and keeps each alert separate.
- **Open ⋮ on the next alarm** for **I’m awake**, **Quick nap** or **Next 7 days**. Review what will be skipped before confirming. Naps use the alarm speaker preference and leave no permanent alarm.
- **Long-press an alarm** to skip once, duplicate it into an editable draft or delete it. Undo recent changes from the bottom of the screen. Group summaries remember which groups you collapsed.
- **Tap a name or note** to preview the selected tone for five seconds at the system alarm volume. This also checks the inherited group or default sound. An off alarm stays off unless you enable it.

<details>
<summary>Fine-tune your routine</summary>

- Tap the time to drag the hands or type a time. Quick edits preserve the switch and any future one-off date. Tap the name to edit the date, sound or note. Notes can appear on the lock screen and in notifications.
- Change just the next occurrence, pause for a vacation or add exceptions. Each group can follow [Taiwan’s government workday calendar](docs/taiwan-calendar.md) for recurring alarms. The bundled 2025–2027 data falls back to weekdays outside those years.
- Choose an audio file such as FLAC and an optional fade-in. An alarm’s sound takes priority over its group, then the app default. If the file is unavailable, Q Dawn plays its built-in alert.
- Snooze defaults to five minutes and can be set from 1 to 60 minutes. Simultaneous alerts queue separately. To silence the rest of a group for today, confirm the group action on the ringing screen.
- Export settings as JSON before changing phones. The app reads versions 1 and 2. Reselect your sound files after changing devices. After a force stop, reopen Q Dawn and check the next alarm.

</details>

## A clock for the rest of the day

<p>
  <img src="docs/en/weather.png" width="31%" alt="Local forecast with hourly weather and the next five days">
  <img src="docs/en/world.png" width="31%" alt="World clocks with dates and time differences">
  <img src="docs/en/widget.png" width="31%" alt="Transparent home screen clock with a sunrise watermark and today’s weather">
</p>

- **Weather** — Search worldwide, pick a Taiwan city or county, or use approximate location. See the next 24 hours, sunrise, sunset and five days ahead. Choose °C (default) or °F in weather settings.
- **Transparent widget** — Resize the 4 × 2 clock to fit your launcher. Tap the time for alarms or the weather row for the forecast. In Weather settings, choose the sunrise intensity, light or dark text and whether to show the next alarm. A stale forecast is marked on the widget.
- **World clock** — Search in English or Chinese and convert a time for a specific date across time zones.
- **Stopwatch and timers** — Compare laps, save presets and run multiple timers. Pause, resume or add a minute to each timer from its notification.

Choose English, Traditional Chinese or the system language in **Settings → Language**. Times use your phone’s 12/24-hour preference. The clock works offline, with no account, ads or analytics. [Privacy and permissions](PRIVACY.md)

<details>
<summary>Widget sizing and background weather</summary>

If a launcher such as HyperOS places the widget in three columns, long-press and drag the edge. If there are no handles after upgrading, remove the widget and add it again. The launcher controls available sizes. Small layouts give the time priority.

A fixed city works without location permission. For automatic updates as you move, add the widget and allow location access all the time. Android schedules network checks approximately every 30 minutes. Typical forecast intervals are one hour by day and two hours between midnight and 6 AM, with earlier updates possible after a move of about 5 km. Power saving, location availability and connectivity can delay updates. Check the status in weather settings.

</details>

## Build and contribute

Q Dawn uses Kotlin and Jetpack Compose. With JDK 21, Android SDK 37.2 and Build Tools 37.0.0, run the included Gradle wrapper.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows, use `gradlew.bat`. See the [contribution guide](CONTRIBUTING.md) for translation, testing and signing details.

## Code and data credits

- [MIT license](LICENSE) for Q Dawn code. Third-party components retain their own licenses.
- [Open-Meteo forecasts](https://open-meteo.com/) and [city search](https://open-meteo.com/en/docs/geocoding-api), with place data from [GeoNames](https://www.geonames.org/), under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Q Dawn filters time windows, converts and rounds temperatures, and displays weather codes as text and icons. The [free API terms](https://open-meteo.com/en/terms) cover non-commercial use.
- Taiwan’s Directorate-General of Personnel Administration provides the [workday data](docs/taiwan-calendar.md) under the [Open Government Data License 1.0](https://data.gov.tw/license).
