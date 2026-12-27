# Q晨響

<img align="right" src="docs/test-screen.png" width="192" alt="Q晨響外放測試首頁">

藍牙耳機還連著，手機喇叭能不能把你叫醒？Q晨響是以手機喇叭為優先的 Android 鬧鐘。第一階段提供兩種短測，讓你在自己的手機上確認聲音從哪裡傳出。

**目前是外放測試版，請保留原本的起床鬧鐘。** 每次最多播放約 15 秒，沒有每天重複、貪睡或重開機後恢復排程功能。

[下載簽章 APK](https://github.com/qbiexyz/q-alarm-clock/releases/download/v0.1.0-alpha.1/q-alarm-clock-0.1.0-alpha.1.apk) · [版本與校驗碼](https://github.com/qbiexyz/q-alarm-clock/releases/tag/v0.1.0-alpha.1)

## 如何測試

1. **先取下耳機，保持藍牙連線。** 確認系統的鬧鐘音量大於零，先用預設 25% 測試音量。若耳機有佩戴感應，取下後請確認仍有連線。
2. 按「立即測試」，直接聽手機喇叭有沒有發出間歇的雙嗶聲。按「停止響鈴」後查看「上次輸出」及說明。
3. 按「1 分鐘後測試」，依提示允許通知。確認畫面開始倒數再鎖屏。如果有需要，可從響鈴通知停止播放。測完回到 App 查看結果。
4. 在耳機播放音樂或其他媒體時再測一次。測試會暫時請求音訊焦點，原本的播放可能會暫停。可再斷開耳機做對照。

<br clear="right">

| 鎖屏時的狀況 | 手機喇叭有聲音？ | 耳機有聲音？ | App 顯示的上次輸出 |
| --- | --- | --- | --- |
| 未連耳機 | | | |
| 已連藍牙，未播放媒體 | | | |
| 已連藍牙，正在播放媒體 | | | |

**判定以手機喇叭實際有聲為準。** 只要手機有響，耳機有沒有一起響都可以。若結果不同，回報手機型號、系統版本、耳機型號、上表結果和 App 顯示的說明即可。公開回報前請遮蔽個資。

## 輸出與限制

- 「已連接」表示 Android 列出的可用音訊輸出。「目前輸出」和「上次輸出」取自播放中的音軌。系統回報的路由無法證明喇叭確實有聲。
- 以鬧鐘用途播放，優先指定內建喇叭。若未偵測到喇叭，會重試一次，再試系統預設鬧鐘路由。持續未確認時嘗試震動。勿擾模式、通話、音量和各廠牌的背景或音訊政策都可能影響結果。
- 測試音量只調整 App 自己的音軌。偵測到其他音訊裝置、輸出未明或 Android 13–15 無法讀取多路輸出時，最高使用 25% 的音軌增益。這不是實際音量或聽力保證。請勿戴著耳機進行測試。
- 測試採一次性排程。請勿在倒數期間強制停止、重新開機、更新 App 或手動調整系統時間。
- Android 13 以上可安裝。優先驗證 Android 17。Android 16 起支援讀取同一音軌的多個輸出。

## 權限與資料

以 `USE_EXACT_ALARM` 和 `setAlarmClock` 執行使用者設定的精準排程。媒體播放前景服務及短暫的喚醒鎖用於執行測試，通知提供停止按鈕，震動用於提示異常。測試不會主動關閉藍牙或修改全機音量。

不要求網路、麥克風或藍牙掃描權限。測試在本機產生提示音，只在本機保存排程、上次觀察結果與測試設定。清除 App 資料即可移除紀錄。

## 開發

使用 JDK 21、Android SDK 37.2、Build Tools 37.0.0 和專案內的 Gradle Wrapper。Windows 可在專案根目錄執行下列指令。

```powershell
.\gradlew.bat :app:test :app:lintRelease :app:assembleDebug
```

自行建置的 Debug APK 位於 `app/build/outputs/apk/debug/`。公開版使用獨立的本機簽章，私鑰不在版本庫中。自行建置版本的簽章與公開版不同，無法直接覆蓋安裝。

技術參考見 [AudioRouting](https://developer.android.com/reference/android/media/AudioRouting)、[精準鬧鐘](https://developer.android.com/develop/background-work/services/alarms) 和 [Android 17 背景音訊規定](https://developer.android.com/about/versions/17/changes/bg-audio)。
