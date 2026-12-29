# Speaker compatibility · 喇叭外放相容性

[Report a phone / 回報實機結果](https://github.com/qbiexyz/q-alarm-clock/issues/new?template=speaker.yml) · [Test notes / 測試紀錄](docs/verification.md) · [English](README.md) · [繁體中文](README.zh-TW.md)

**Did sound come from the phone itself?** Count a result as audible even if the headphones also played. A route label alone cannot establish that the speaker made a sound.

**手機喇叭實際有聲嗎？** 耳機同時有聲也算外放成功。畫面上的音訊輸出名稱只能輔助判讀，請以手機實際發聲為準。

## Device reports · 實機回報

| Device / 裝置 | Android | Version / 版本 | Disconnected / 未連線 | Connected / 已連線 | Playing media / 播放中 |
| --- | --- | --- | --- | --- | --- |
| Xiaomi · HyperOS 4 | 17 | Early speaker test / 初期外放測試 | Audible / 有聲 | Audible / 有聲 | Audible / 有聲 |

One person reported the three results above during the initial Bluetooth tests. The exact APK build was not recorded. **v1.4.0 awaits a physical-device report.** Routing can change after an OS update, with a different headset, or when a call is in progress. Emulator checks are listed separately in the [test notes](docs/verification.md).

以上是同一位使用者在初期藍牙測試中的三種實測結果，當時未記錄確切 APK 版號。**v1.4.0 仍待實機回報。** 系統更新、耳機型號及通話狀態皆可能影響輸出。[測試紀錄](docs/verification.md)另列模擬器結果。

## Repeat the test · 重現方式

1. Take off the headphones. Check the system alarm volume and run **Settings → Speaker test** at a low test volume. Keep a separate backup alarm until you have confirmed the setup.
2. Schedule a regular alarm with the tone you plan to use. Lock the screen, wait for it to ring and listen to the phone. Repeat with headphones disconnected, connected but idle, and playing media. Some earbuds pause or disconnect when removed.
3. Submit a [public report](https://github.com/qbiexyz/q-alarm-clock/issues/new?template=speaker.yml) with the phone model, OS, app version and test method. Mark any untested case as unknown. Omit device IDs, personal labels, logs and screenshots.

1. 先取下耳機，確認系統鬧鐘音量。在「設定 → 外放測試」從較低測試音量開始，確認外放前請保留另一個備用鬧鐘。
2. 選用平常的鈴聲排定一般鬧鐘，鎖屏等到響鈴，直接聽手機是否有聲。分別測試耳機未連線、已連線但閒置、正在播放媒體。部分耳機取下後會自動暫停或斷線。
3. 在[公開表單](https://github.com/qbiexyz/q-alarm-clock/issues/new?template=speaker.yml)填寫手機型號、系統版本、App 版本和測試方式。未測的項目請選「未測或不確定」。請勿附上裝置識別碼、私人名稱、日誌或截圖。

For new entries, link the public issue and keep different builds, methods and conflicting outcomes in separate rows.

新增紀錄請連結公開回報。版本、測試方式或結果不同時請分列，保留差異。
