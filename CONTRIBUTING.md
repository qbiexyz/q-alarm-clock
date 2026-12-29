# Contributing · 貢獻指南

[繁體中文](#繁體中文) · [English overview](README.md) · [繁中介紹](README.zh-TW.md)

## English

You can help by [testing a phone speaker](COMPATIBILITY.md), improving a translation or fixing a bug. For a bug report, include the app and Android versions, what you did, what you expected and what happened. Use made-up alarms and places when sharing screenshots. Leave out private notes, audio files, account data, signing material and full device logs.

### Build locally

Install JDK 21, Android SDK 37.2 and Build Tools 37.0.0. Use the repository’s Gradle wrapper. On Windows, replace `./gradlew` with `.\gradlew.bat`.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. A debug signing key cannot update the official release in place. Use a separate emulator to avoid losing your daily alarms. Release signing keys stay outside this repository.

### Translate the app

- Start in [Android resources](app/src/main/res). Match keys between the English defaults in `values` and Traditional Chinese in `values-zh-rTW`. Keep format arguments and units meaningful in each language.
- Use the same wording across settings, notifications, widgets, accessibility labels and the ringing screen. Keep user-entered text intact. Use stable identifiers for preferences and saved data.
- Try the longest label on a narrow display with larger type. Check both 12- and 24-hour time, especially midnight and noon. Test switching languages with an existing alarm and a pinned widget.

### Submit a change

Describe the visible result, the checks you ran and any gaps. Add a regression test for a bug when possible. For scheduling changes, try overlapping snoozes and overnight groups. For audio, distinguish the route reported by Android from the sound heard on a physical phone. See [test notes](docs/verification.md) and the [Taiwan workday data guide](docs/taiwan-calendar.md).

The project code uses the [MIT license](LICENSE). Include the source and terms for new assets or data. Commercial forks using weather services should review [Open-Meteo’s service terms](https://open-meteo.com/en/terms) before distributing a build.

## 繁體中文

歡迎[回報手機外放結果](COMPATIBILITY.md)、改善翻譯或修正問題。回報錯誤時請提供 App 與 Android 版本、操作步驟、預期及實際結果。截圖請使用虛構的鬧鐘和示範地點。請勿公開私人備註、音訊檔、帳號資料、簽章資料或完整裝置日誌。

### 本機建置

準備 JDK 21、Android SDK 37.2 和 Build Tools 37.0.0。Windows 使用下列 Gradle Wrapper 指令，macOS 與 Linux 可改用上方的指令。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug
```

測試 APK 位於 `app/build/outputs/apk/debug/app-debug.apk`。測試簽章無法直接覆蓋官方版本，建議使用獨立模擬器，避免影響日常鬧鐘。正式版簽章私鑰保留在版本庫外。

### 翻譯介面

- 從 [Android 資源](app/src/main/res)開始，核對預設英文 `values` 和繁中 `values-zh-rTW` 的名稱與格式參數，並留意單位。
- 設定、通知、小工具、無障礙標籤與響鈴畫面應使用一致用詞。保留使用者輸入的文字，偏好及儲存資料使用固定識別值。
- 以窄螢幕和放大字體檢查長文字。測試 12／24 小時制的午夜與正午，並在已有鬧鐘和桌面小工具時切換語言。

### 提交變更

請說明使用者會看到的結果、已執行的檢查及未驗證項目。修正問題時盡量加入回歸測試。排程調整請涵蓋貪睡重疊與跨午夜群組，音訊測試請分開記錄 Android 回報的輸出路徑與手機實際發聲情形。參考[測試紀錄](docs/verification.md)和[台灣上班日資料指南](docs/taiwan-calendar.md)。

專案程式碼採 [MIT 授權](LICENSE)。新增素材或資料時請列出來源及適用條款。衍生版本若要商用，發布前請另確認 [Open-Meteo 服務條款](https://open-meteo.com/en/terms)。
