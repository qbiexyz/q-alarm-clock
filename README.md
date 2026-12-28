# Q晨響

Q晨響是繁體中文的 Android 鬧鐘。連著耳機時，鬧鐘會優先使用手機內建喇叭。音量跟隨系統「聲音與震動 → 鬧鐘」，計時器則跟隨系統的音訊輸出。

[下載 v1.0.0 簽章 APK](https://github.com/qbiexyz/q-alarm-clock/releases/download/v1.0.0/q-alarm-clock-1.0.0.apk) · [版本與 SHA-256](https://github.com/qbiexyz/q-alarm-clock/releases/tag/v1.0.0) · [驗證紀錄](docs/verification.md)

支援 Android 13 以上。已安裝 v0.1.0-alpha.1 的使用者可直接覆蓋安裝。

<p>
  <img src="docs/alarms.png" width="23%" alt="分組鬧鐘與下一次提醒">
  <img src="docs/watch.png" width="23%" alt="碼錶與分圈">
  <img src="docs/timers.png" width="23%" alt="同時倒數">
  <img src="docs/world.png" width="23%" alt="台北和各城市的時差">
</p>

## 第一次使用

1. 開啟「新增鬧鐘」，設定時間後儲存。依提示允許通知，並確認全螢幕響鈴和系統鬧鐘音量。
2. 先取下耳機，保持藍牙連線。在「設定 → 外放測試」確認輸出。測試音量只影響短測，日常鬧鐘跟隨系統。
3. 選好實際要用的鈴聲，設定幾分鐘後響鈴並鎖屏。分別試試未連耳機、已連藍牙和耳機播放媒體三種情境。請以手機喇叭實際有聲為準，確認前保留備用鬧鐘。

## 鬧鐘

- **群組與批次**　新增群組後，按群組旁的 ＋。開啟「批次新增」，起始 07:00、間隔 5 分、次數 3 會建立 07:00、07:05、07:10。整組暫關後仍保留個別開關。
- **鈴聲**　點「鈴聲 → 從檔案選擇」挑選手機裡的音訊，例如 FLAC。個別設定優先，其次是群組和 App 預設。預設為內建短提示音，可選漸強。讀不到該檔案時會改用內建提示音。
- **調整日期**　點鬧鐘或群組鉛筆可「只改下一次」、略過一次或「休假暫停」。休假含開始與結束日，翌日恢復原排程。例外日期可以指定響鈴或略過。
- **台灣上班日**　每組獨立選用，預設關閉。啟用後，重複鬧鐘依[政府行政機關辦公日曆](docs/taiwan-calendar.md)安排，單次鬧鐘保留指定日期。內建 2025–2027 年資料，其他年份暫依週一至週五，會顯示提示。
- **響鈴時**　點一下貪睡，預設 5 分鐘，可調 1–60 分鐘。向右滑動停止本次。響鈴畫面在前景時，按音量上或下也能停止本次。選「今天整組不再響」並確認，可跳過同組今天剩下的提醒。
- **同時到期**　鬧鐘和貪睡逐一處理，停止一個仍會接著響下一個。鬧鐘優先於計時器。單次響鈴最長 10 分鐘。

## 其他功能

- **碼錶**　分圈、累計、最快與最慢圈。**計時器**　自訂名稱、常用時間、同時倒數、加一分鐘。兩者執行中可從通知查看時間，即時通知外觀依裝置及權限而定。
- **世界時鐘**　搜尋中文、英文或時區名稱，支援排序、跨日、夏令時間及指定日期換算。
- **桌面小工具**　從「設定 → 加入時鐘桌面小工具」或長按桌面新增。點小工具可直接開啟鬧鐘頁。
- **匯出與匯入**　JSON 備份保留鬧鐘、群組、城市、常用時間及偏好。檔案內包含標籤、鈴聲名稱及位置，請妥善保管。音訊檔案、讀取授權、貪睡、進行中的碼錶和計時器都不會匯出。換機後請重新選取鈴聲。

## 排程、音訊與隱私

使用 Android 精準鬧鐘、前景播放服務、喚醒鎖、震動、通知和全螢幕提醒。重開機後會恢復排程。解鎖前若無法讀取自選音訊，會使用內建提示音。強制停止 App 後請重新開啟並核對下一次鬧鐘。

一般鬧鐘與自選鈴聲都使用鬧鐘音訊類型。App 會要求優先輸出到內建喇叭，並觀察系統回報的輸出，必要時重試、退回系統鬧鐘路由及提示異常。勿擾模式、通話、廠商背景限制和實際音訊路由仍可能影響結果。App 不會強制中斷藍牙、調高裝置音量或攔截電源鍵。

資料儲存在裝置內。App 不要求網路、麥克風、讀取整個音樂庫或藍牙掃描權限。APK 不包含歌曲。

## 開發

使用 JDK 21、Android SDK 37.2、Build Tools 37.0.0 和專案內的 Gradle Wrapper。在 Windows 可執行下列指令。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease :app:assembleDebug
```

Debug APK 位於 `app/build/outputs/apk/debug/`。公開版使用獨立的本機簽章，私鑰不在版本庫中。自行建置的版本若簽章不同，無法直接覆蓋安裝。

技術參考見 [AudioRouting](https://developer.android.com/reference/android/media/AudioRouting)、[精準鬧鐘](https://developer.android.com/develop/background-work/services/alarms)、[Doze 模式](https://developer.android.com/training/monitoring-device-state/doze-standby) 和 [Android 17 背景音訊規定](https://developer.android.com/about/versions/17/changes/bg-audio)。
