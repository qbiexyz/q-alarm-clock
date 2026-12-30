# Q Dawn 1.6.0 · Q晨響驗證紀錄

[English](../README.md) · [繁體中文](../README.zh-TW.md) · [Speaker compatibility / 外放相容性](../COMPATIBILITY.md)

## Android 17 · API 37

We tested signed release builds on a 360 dp Android 17 emulator in English (12-hour clock) and Traditional Chinese (24-hour clock), using synthetic alarms and the built-in sound.

- Upgraded from v1.5.0. All four disabled alarms kept their state and notes. After a single skip, the restore action remained available across a cold start.
- Moved a 7 AM alarm by 15 minutes with both backups. Skipping and restoring preserved the new time. In a separate 7:20 test, restoring a skip returned to 7:20. Cancelling the temporary change then restored 7 AM.
- Checked the batch preview with 7:00, 7:05, 7:10 and a separate 7:30 reminder. Skipped the batch and restored it from the list and the seven-day view. Changed one date and checked that the following day retained its usual time.
- Checked the unsaved editor prompt, bedtime review, local history, lap copying, two named five-minute timer presets, copying a world time conversion and hourly forecasts. A duplicated group started off. Reordered two groups and two cities by long press and drag, then reopened the app to verify both orders.
- Started scheduled alarms on the locked emulator in both languages. Android reported an active `USAGE_ALARM` player and the phone speaker. Volume up and volume down stopped the alarm, left the 30-minute reminder scheduled and skipped two backups. Checked the recorded dismissal method.
- Checked the group sheet at 130% font size. Tested **Keep off** and **Keep group off**. Enabling a group again rearmed the pending backups. The pinned widget showed **Adjusted** when enabled, without the alarm note.
- 163 unit tests passed, including overnight groups, partial restoration, workday overrides, edits after the original time and backup round trips. Debug and release lint were clean. Both languages have 516 matching string keys and format parameters. No new permission or library was added.

This emulator does not establish audible volume or routing with Bluetooth headphones. System processes logged timeouts during startup under load. No Q Dawn crash or ANR was observed in the test logs. See [device checks](../COMPATIBILITY.md) for physical-device results.

## 繁中摘要

- 使用 Android 17 模擬器反覆測試繁中 24 小時制與英文 12 小時制。從 v1.5.0 升級後，四顆測試鬧鐘仍維持關閉，備註保留。略過後重開 App 仍可復原。
- 驗證 07:00 改到 07:20，略過後按「恢復這次」回到 07:20，再按「取消調整」回到 07:00。整批預覽包含出門提醒，也能從「未來七天」恢復整批。只改一天不影響隔天。
- 檢查離開編輯時的提示、睡前排程、鬧鐘紀錄、分圈複製、同時長的具名常用計時、時間換算複製與逐時預報。複製群組預設關閉。群組、城市長按拖曳後，重開 App 維持排序。兩種語言都測過鎖屏響鈴和音量鍵停止，兩顆備用鬧鐘略過，出門提醒保留。
- 英文群組選單在 130% 字體仍可操作。單顆與整組均測過持續關閉及重新開啟。整組關閉再開啟後，未到時的備用鬧鐘重新排入。開啟小工具的鬧鐘列會標示調整，未顯示備註。
- 163 項單元測試通過，兩種建置的 lint 均無警告或錯誤。中英文各 516 個字串，格式參數一致。沒有增加權限或相依套件。
- 模擬器啟動時曾出現系統程序逾時，測試紀錄未見 Q晨響當機或無回應。Android 回報使用手機喇叭，實際音量及 HyperOS 連接藍牙時的外放仍需實機確認。

---

# Q Dawn 1.5.0 · Q晨響驗證紀錄

[English](../README.md) · [繁體中文](../README.zh-TW.md) · [Speaker compatibility / 外放相容性](../COMPATIBILITY.md)

## Android 17 · API 37

We installed the signed APK over v1.4.0 on a 360 dp Android 17 emulator. The four existing test alarms retained their notes and off states. The pinned widget still displayed the selected city. Tests used synthetic schedules and the built-in tone.

- Moved a daily 7 AM alarm to 7:20, reviewed the 7:05 and 7:10 backups, moved them to 7:25 and 7:30, then undid the change. Checked the collision with a separate 7:30 reminder. Repeated with **Next only** in Traditional Chinese and checked that the fixed times stayed unchanged.
- Checked **I’m awake**, a single skip, **Tomorrow** in the weekly view, duplicating a group member, a 20-minute nap and cancellation, collapse after a cold start, deletion and undo. Edited an off alarm in both the dial and the full editor, then enabled it explicitly.
- Checked five-second preview and manual stop. Scheduled lock-screen alarms in both languages used an active `USAGE_ALARM` player. Android reported the phone speaker. Volume down in English and volume up in Traditional Chinese each dismissed the alarm, skipped two backups and kept the reminder. Restoring a backup made it the next alarm.
- On an upgrade test, Android reported English once while the active UI still showed Traditional Chinese. We added a fallback for that mismatch. Retests covered switching languages immediately after install, reopening the app and changing the 12/24-hour preference. Checked the English dial in landscape and the alarm screen, dial and forecast at 130% font size.
- Both debug and release lint reported no issues. All 130 unit tests passed. Both locales have the same 439 translatable string keys and matching format placeholders. No new app permission or dependency was added.
- The Android 17 emulator logged System UI and other system timeouts at boot under host load. The application had no crash or ANR event during the checks. The emulator cannot verify audible headphone or phone output.
- Ran 10- and 15-minute timers together. From the notification we added a minute, paused, added another minute (14:54 → 15:54) and resumed. The other timer continued counting down. Checked the stopwatch lap and world clocks.
- Checked all three sunrise levels on a transparent widget, both tap targets and a new 4 × 2 placement. Offline, the forecast showed the previous timestamp and a connection warning. The widget replaced the weather readings with a retry prompt. Both recovered after reconnection.

### 繁體中文

在 Android 17 模擬器以相同簽章從 v1.4.0 升級。原有四顆測試鬧鐘的備註與關閉狀態、已釘選小工具的城市都保留。使用合成排程和內建提示音。

- 測試從首頁修改固定時間、「只改下次」、選擇一起移動備用鬧鐘、同時段提醒和復原。兩個編輯入口都保留關閉狀態，選擇開啟才重新排程。
- 驗證「我已起床」、單次略過與恢復、七天預覽和明天篩選、複製草稿、建立與取消 20 分鐘午睡、群組收合後重啟，以及刪除復原。
- 試聽可手動停止或五秒自停。中英文鎖屏鬧鐘到點後，Android 都回報鬧鐘音訊通道和手機喇叭。英文按音量下鍵、繁中按音量上鍵停止，兩顆備用略過，出門提醒保留。恢復備用後，下一個鬧鐘同步更新。
- 曾在覆蓋安裝後遇到系統已選英文、畫面留在繁中的情況。已加上語言不一致時的處理，重新測試安裝後立刻換語言、冷啟動和 12／24 小時制。另測英文橫向鐘面與 130% 字體下的鬧鐘、鐘面和天氣。
- 130 項單元測試通過，Debug 和 Release Lint 均無問題。兩種語言各 439 個可翻譯字串，鍵名與格式參數一致。沒有新增 App 權限或相依套件。
- 模擬器啟動時主機負載較高，曾記錄 System UI 和其他系統服務逾時。檢查期間未發現 Q晨響 的當機或無回應事件。
- 同時倒數 10 和 15 分鐘。從通知控制其中一顆，測試暫停、加一分鐘與繼續，另一顆持續倒數。另檢查碼錶分圈和世界時鐘。
- 實測小工具日出圖標淡、標準、深，點時間與點天氣各自進入對應頁面。重新加入時系統顯示 4 × 2。斷網時預報保留快取時間和錯誤提示，小工具隱藏舊讀數。恢復連線後兩邊都能更新。

**Limits · 限制** — The emulator cannot establish audible output on Xiaomi hardware, Bluetooth coexistence or HyperOS scheduling. See the [physical-device checklist](../COMPATIBILITY.md). 實體喇叭是否發聲、連接藍牙耳機播放媒體時的結果，以及 HyperOS 的背景排程和桌面格數，仍需在手機上確認。

---

# Q Dawn 1.4.0 · Q晨響驗證紀錄

[English](../README.md) · [繁體中文](../README.zh-TW.md) · [Speaker compatibility / 外放相容性](../COMPATIBILITY.md)

## Android 17 · API 37

We tested signed release builds on a 360 dp Android 17 emulator in UTC. The screenshots show sample alarms and public city forecasts. We installed over v1.3.0 with the same signing certificate and checked existing names, notes, group switches, weather settings and the pinned widget.

- Switched between English and Traditional Chinese. Checked all five tabs, notifications, the lock screen and the widget. Changing the phone's 12/24-hour preference while editing 7 PM preserved 19:00. The list and widget followed the new preference. Checked the English dial in landscape and the alarm list, forecast and world clock at 130% font size.
- Scheduled real alarms and locked the emulator. In both languages Android reported an active, unmuted alarm stream and the app reported the phone speaker. A volume key dismissed the active alarm. The two backups were skipped, the departure reminder stayed scheduled and undo restored a backup.
- Checked stopwatch laps and reset, a five-minute timer, its notification and pause/delete controls. Opened the world clock converter. Searched for London and checked results for multiple countries. The forecast and widget displayed London in °F and Taipei in °C. Verified the hourly and five-day rows and both widget shortcuts.
- All 101 unit tests passed. Android Lint reported zero errors and warnings for debug and release. All 392 translatable entries have matching arguments. The packaged resources keep the two supported languages.

**Device limits.** Software routing reports cannot establish how loud a phone is, whether Bluetooth headphones also play audio, or how HyperOS treats overnight battery use. Repeat the [physical checks](../COMPATIBILITY.md) on each device. Updates can be delayed by network and power restrictions.

## 繁體中文

測試使用 Android 17 模擬器、360 dp 寬的直向畫面及原簽章 Release APK。以 UTC 為裝置時區，預報依城市當地時間顯示。從 v1.3.0 覆蓋升級後，原有名稱、備註、群組開關、天氣設定和桌面小工具都保留。截圖使用示範資料。

- 切換繁中、英文，檢查五個分頁、通知、鎖屏和桌面。編輯晚上 7 點時切換系統時間制，仍儲存為 19:00。列表和小工具跟隨系統更新。另檢查橫向英文鐘面，以及 130% 字型下的鬧鐘列表、天氣和世界時鐘。
- 兩種語言都排定正式鬧鐘並鎖屏。系統記錄為播放中、未靜音的鬧鐘音訊，畫面回報手機喇叭。按音量鍵停止，略過兩個備用鬧鐘，保留出門提醒。按「復原」可重新排回備用鬧鐘。
- 操作碼錶分圈與重設、五分鐘計時及通知、暫停和刪除，開啟世界時間換算。搜尋 London 可區分不同國家的同名城市。預報與小工具同步顯示倫敦華氏或台北攝氏，並核對逐時、五日預報和兩個桌面入口。
- 101 項單元測試全部通過。Debug 和 Release 的 Android Lint 均為零錯誤、零警告。392 組可翻譯資源的格式參數一致，APK 僅保留兩種支援語言。

**實機限制**　系統回報無法證明實體喇叭的音量、耳機是否同時出聲或 HyperOS 整夜省電行為。請依[外放相容性指南](../COMPATIBILITY.md)實測。網路與省電限制可能讓天氣延後更新。

---

# Q晨響 1.3.0 驗證紀錄

測試使用 Android 17（API 37）模擬器、四欄 Pixel 桌面與原簽章的 Release APK。裝置時區為 UTC，城市預報依當地時區顯示。從 1.2.0 覆蓋升級並分輪修正，原本的「晨間」群組、單次鬧鐘、台北市設定和桌面小工具均保留。畫面使用測試資料。

## 實際操作

- 在群組批次新增 02:23、02:24、02:25，第二個起設成備用。02:23 鎖屏響鈴時檢查全螢幕畫面、通知標題與內文，再按音量下鍵停止。兩個備用鬧鐘都略過。單獨復原 02:24 後，它如期響鈴，滑動停止。02:25 保持略過，時間到後沒有再次啟動響鈴服務。
- 點列表時間，測試圓形鐘面、時分切換、鍵盤輸入、取消和確認。確認已關閉的鬧鐘改成 07:03 後仍然關閉。修正橫向鐘面底部被裁切，重測 0–23 點均在畫面內並可操作。
- 第一次待機檢查沿用已排到明天的單次鬧鐘，核對日期後改以今天的提醒重測。02:45 在淺度待機測試中啟動。裝置預設在下一顆鬧鐘前一小時內不會強制進入深度待機，另將測試機門檻暫調為 1 秒，02:47 在深度待機維護時段（IDLE_MAINTENANCE）啟動，音量上鍵可以停止。測後還原原值。未覆蓋整夜深度待機。
- 逐一開啟五個分頁。檢查體感溫度，橫向捲動核對跨午夜的 24 個整點及穿插的日出、日落。調整間距後，360 dp 寬的直向畫面可看到 12/30 至 1/3 的五列預報。字型放大到 130% 時可捲動。中斷行動網路和 Wi-Fi 後保留有效預報，更新時間旁顯示失敗原因，重新連線可手動更新。
- 選擇自動定位，確認僅一筆需要網路的週期工作。在模擬器注入台北、高雄兩處測試位置，停留在桌面並手動觸發 Android 的 JobScheduler。小工具從信義區更新成新興區，點天氣列進入天氣分頁，點時鐘進入鬧鐘。完成後已移除測試定位來源並還原設定。
- 桌面從 4×2 依序縮到 3×2、2×2、2×1 後再放大，檢查資訊取捨和日出圖標位置。測試深色與白色字切換。開啟「顯示下個鬧鐘」後，桌面顯示名稱 Dawn，沒有顯示備註 TakeBadge。

## 自動檢查與限制

- 86 項單元測試全部通過，含同時到期、貪睡重疊、逾時、跨午夜、復原、上班日、舊備份相容性、跨日預報與快取界線。Debug 及 Release 的 Android Lint 均為零錯誤、零警告。
- Android 記錄了 AudioHardening 與 AppOps 提示。對照 [Android 17 背景音訊規定](https://developer.android.com/about/versions/17/changes/bg-audio)，另排 02:50 的鎖屏鬧鐘，確認第 2 秒與第 5 秒的 MediaPlayer 均為 started、USAGE_ALARM、mutedState:none。按音量鍵停止前後系統鬧鐘音量均為 6/7。停止後音訊焦點、響鈴服務與喚醒鎖均已釋放。
- 日誌另有鍵盤進出掉幀及資源釋放提示，未取得指向特定程式碼的堆疊。本輪未見應用程式當機或無回應。實機仍需留意動畫流暢度。
- 模擬器回報鬧鐘路由為手機喇叭。實際音量、藍牙耳機連線時的外放和 HyperOS 桌面配置仍需在手機上驗證。
- 背景測試驗證了排程註冊與工作執行。實際更新間隔、移動中的定位延遲及整夜耗電會受裝置、權限、網路和系統待機策略影響，本輪未做長時間量測。

---

# Q晨響 1.2.0 驗證紀錄

測試環境為 Android 17（API 37），使用四欄 Pixel 桌面、測試鬧鐘和公開的台灣縣市預報。

## 天氣與導航

- 模擬器冷啟動時系統一度無回應，套件管理員保留 1.1.0 的紀錄但未載入其 APK。以原簽章的 1.1.0 覆蓋安裝，確認原本的台北市設定仍在，重新加入桌面小工具後再升級 1.2.0。升級保留了鬧鐘群組、城市和已放置的小工具。
- 逐一切換五個分頁。從天氣右上角進入偏好設定，返回後仍在天氣頁。從一般設定進入同一處，返回後仍在一般設定。切至橫向再轉回直向，天氣分頁保持選中。
- 檢查沒有選定地點的初始畫面。手選新北市、再換回台北市，確認預報與桌面更新。測試手動更新、點時間進鬧鐘、點天氣列進第五分頁。

## 桌面大小

- 從系統的「小工具」搜尋 Q晨響，預覽明列 4 × 2。實際放置後為 654 × 332 像素，與同一頁的舊小工具占位相同。
- 長按後拖曳右側及底部邊框，檢查 2 × 1、2 × 2、2 × 3、3 × 2、3 × 3、4 × 2 和 4 × 3。從三欄拉回四欄後恢復雨滴及降雨機率。兩個小工具分別設為 2 × 1 和 4 × 2，更新資料後各自保留原來大小。
- 手機桌面決定占用格數，字型、邊距與可縮放範圍都可能不同。尚未在實體 HyperOS 桌面驗證。實機請檢查從系統小工具選單新增後的占位，若為三欄，長按後向右拉滿第四欄。

## 鎖屏與建置

- 設定 12:26 的單次鬧鐘，在天氣分頁鎖屏。到點啟動全螢幕響鈴，畫面顯示「手機喇叭」。系統回報未靜音的 AudioTrack，類型為 USAGE_ALARM。輕觸與短滑未誤關，完整滑動後停止，釋放音訊、前景服務與喚醒鎖，系統鬧鐘音量保持不變。
- 模擬器測試期間未記錄到 Q晨響 當機或無回應，無法驗證實體藍牙耳機下的音量。
- 69 項單元測試全部通過，檢查原有功能及分頁次序、縮放邊界和小工具規格。第一輪 Lint 的版面警告已透過移除多餘的容器修正。最後一輪 Debug 與 Release Lint 均回報 `No issues found.`。

---

# Q晨響 1.1.0 驗證紀錄

本次以 Android 17（API 37）為主。使用專用模擬器、測試鬧鐘與模擬位置，天氣透過網路實際查詢 Open-Meteo。

## 升級與桌面

- 原本的 1.0.0 覆蓋安裝 1.1.0 測試套件後，明天 06:14 的群組鬧鐘仍在。升級前後 Android AlarmManager 的觸發時間相同。
- 既有的 3 × 2 會更新內容，但測試桌面保留原占位。重新加入時選擇器顯示 4 × 2。點時間回到鬧鐘，點天氣開啟預報。
- 測試深淺字色、開關下一次鬧鐘、切換地點及關閉天氣。桌面不顯示來源和後續日期的預報。預報頁顯示今天剩餘時段、未來三天和資料授權。

## 定位與網路

- 允許概略位置後取得預報。拒絕位置權限後，仍能手選新北市並取得預報，系統權限狀態維持拒絕。
- 手選台北市並關閉網路後，更新失敗會顯示提示，桌面保留同一天的資料。離線改選其他地點，桌面清掉原地點的天氣。
- 模擬器允許背景定位後，在離線且沒有快取時新增小工具，確認系統將天氣工作排入等待網路的佇列。回到桌面並恢復網路，系統執行工作，兩個小工具一併更新。
- 這次驗證了背景工作的執行，未測小米桌面、省電管理或實際移動時的更新間隔。定位取概略座標，預報與實測可能不同。模擬器無法證明實體藍牙耳機連線時手機喇叭的音量。

## 建置與鬧鐘回歸

- 66 項單元測試通過。新增的測試涵蓋當地日期、跨日與時間回撥、缺漏和過期預報、快取欄位、座標取整、天氣代碼與小工具規格。Debug 和 Release Lint 都回報 `No issues found.`。
- 檢查簽章、版本代碼 3、APK 內容、Android 17 上已安裝檔案的 SHA-256。天氣工作受系統的 `BIND_JOB_SERVICE` 權限保護，應用程式不要求精確位置。
- 鎖屏測試於 11:47 觸發單次鬧鐘，鎖屏顯示「手機喇叭」。系統回報 `USAGE_ALARM` 和未靜音的 AudioTrack。點擊和短滑未停止，完整滑動才停止。之後確認前景服務結束、音訊與喚醒鎖釋放、系統鬧鐘音量不變。未記錄到 App 當機或無回應。

---

# Q晨響 1.0.0 驗證紀錄

測試重點是鎖定螢幕後能否準時啟動、使用正確的音訊輸出，以及停止一次時會不會影響其他提醒。使用獨立的 Android 模擬器與合成的短音效。測試資料和音效都不隨 APK 發布。

## 自動檢查

- Gradle 9.9.4、JDK 21，執行單元測試、Debug / Release Lint 和 R8 最佳化建置。共 59 項單元測試，失敗 0 項、略過 0 項。兩種組態的 Lint 均回報 `No issues found.`。
- 檢查全部 127 種非空星期組合、256 個同時到期的鬧鐘、跨日批次、每週重複、單次到期、同時到期、貪睡、整組停止、休假與強制日期、夏令時間、時區換算、計時器與碼錶的時間基準、匯入邊界和音訊輸出重試，以及前景與鎖屏通知的 12 種狀態組合。
- 檢查 [台灣辦公日曆](taiwan-calendar.md) 的資料來源、逐年涵蓋範圍與跨年行為。
- 核對簽章、版本、合併後的權限與 APK 內容。Q晨響自有元件只有主畫面對外開放。AndroidX 的 ProfileInstallReceiver 另受系統 `android.permission.DUMP` 權限保護。APK 沒有隨附歌曲、私鑰或開發用檔案。

精準鬧鐘使用 Android 13 以上鬧鐘 App 可用的 [USE_EXACT_ALARM](https://developer.android.com/develop/background-work/services/alarms#permission-exact-alarms)。Lint 32.5.3 在 `setAlarmClock` 上只辨識另一項權限。僅在 `AlarmManager.userAlarm` 對 `MissingPermission` 設例外，保留實際權限檢查、例外處理和 Manifest 回歸測試。

## 裝置與操作

以下涵蓋開發期間及修正後的多輪驗收。測試會對照畫面和 Android 回報的排程、音訊播放器、前景服務及通知狀態。模擬器使用 Android 16.0 與 17.0，最低支援的 Android 13 至 15 未逐版執行裝置測試。

| 情境 | 已核對的結果 |
| --- | --- |
| Android 16.0 全新安裝 | 建立單次鬧鐘時拒絕通知，保留精準排程。首頁可直接開啟 App 通知設定。允許後提示消失。 |
| 時區變更 | 台北 → 東京 → 台北，畫面維持 07:00，系統實際觸發時間提前 3,600 秒後回復。 |
| Android 16 鎖屏與輕度待機 | 02:35 到點出現全螢幕，顯示手機喇叭。AudioTrack 的 USAGE_ALARM 未被靜音。點一下或只滑一半都繼續響，完整滑動停止。已檢查播放、前景服務、喚醒鎖釋放和原鬧鐘音量。 |
| 碼錶 | 分圈、累計、最快和最慢圈、暫停、繼續與重設。Android 16.0 顯示計時通知，Android 17 另核對即時通知標記。 |
| Android 17 覆蓋安裝 | 第一階段測試版升級至 1.0.0，沿用原套件和簽署憑證。 |
| 群組與日曆 | 批次建立 07:00、07:05、07:10，單獨關閉 07:05，整組關閉再開啟仍保留原狀。另核對台灣上班日、只改下一次、休假及指定例外日。 |
| 世界時鐘 | 搜尋、新增、排序和移除城市，用不同城市作基準換算，核對跨日、時差及回到現在。 |
| Android 17 鎖屏重疊 | 第一個鬧鐘選用測試 FLAC，貪睡 1 分鐘，第二個鬧鐘播放內建提示音。長按音量下鍵只停止當前鬧鐘，貪睡鬧鐘繼續。確認「今天整組不再響」後，第三個被略過，明天的排程仍在。 |
| 音量與權限 | 啟動系統禁止打擾使 STREAM_ALARM 靜音，首頁出現提示，恢復後提示消失。取消全螢幕權限後可由首頁提示進入系統設定。音量鍵停止響鈴前後，系統鬧鐘音量保持一致。 |
| 桌面小工具 | 從 App 加到桌面。最後一組關閉時清除舊時間，開啟後更新為下一次日期和時間，點按能回到鬧鐘。 |
| 匯入匯出 | 匯出 JSON，測試取消、拒絕異常時間值，以及在原機還原例外日、群組的 FLAC 選擇和個別鬧鐘繼承關係。 |
| 介面 | Android 16、17 的手機尺寸，正常字級、130% 和 200% 字級。複驗大字級倒數換行、四個分頁標題、碼錶讀數、欄位錯誤及儲存。 |
| 音檔不可用 | 指定無法讀取的音檔，實際鎖屏觸發內建音訊，首頁顯示原因，確認音量上鍵停止和後續排程都正常。 |
| 多組計時 | 兩個不同時間的倒數各有進度通知。核對常用時間、新增名稱、暫停、加一分鐘、重設與刪除。短倒數與長倒數各自在鎖屏輕度待機中到期，個別停止。 |
| 鬧鐘和計時器相撞 | 計時器先響，鬧鐘到期後先由鬧鐘響鈴。滑動停止鬧鐘，計時器接著提醒。依序停止後確認音訊、前景服務和喚醒鎖均已釋放。 |
| 外放測試 | 立即播放、1 分鐘後鎖屏播放和 15 秒內自動停止。滑桿只調整測試音的比例，系統鬧鐘音量不變。 |
| 時間輸入 | 驗證 21:47 改一位後取消，沒有多出鬧鐘。輸入 24 時不能儲存，只顯示時間錯誤。修正後一次建立 21:47、21:52、21:57。 |
| 橫向操作 | 四頁使用單列導覽，碼錶的開始鍵與讀數同屏。轉向時保留響鈴控制，時間和貪睡、滑動停止、整組停止分兩欄顯示。 |
| 測試與正式響鈴相撞 | 04:35 正式鬧鐘先響，04:35:31 略過延遲短測。系統回報同一程序、播放器與工作階段持續播放 44.1 kHz 測試 FLAC。04:39 反向驗證，正在執行的短測交由鬧鐘接手，僅留一個播放器。另驗證取消排程及連續開始、停止後無殘留播放。 |
| 使用其他 App 時 | 保持解鎖並停留在 Android 設定。04:44 的鬧鐘顯示浮動提醒，從通知開啟響鈴頁後，點擊或短滑不會誤關，完整滑動才會停止。 |
| 重開機、待機與自動停止 | 04:56 設定 06:14 的每日鬧鐘，重新開機後不手動開啟 App，核對系統已還原相同的觸發時間。05:05 關閉背景程序、鎖屏並進入深度待機。系統在約 1 小時後自行離開深度待機，06:14:00 喚醒螢幕，06:14:03 記錄到音訊播放，06:24:00 自動停止。下一筆排程和桌面小工具均顯示隔天 06:14，鬧鐘音量維持 6/7。 |

長時間測試的到點與停止時間由 Android 電池、待機、鬧鐘和音訊歷程回查。紀錄包含全螢幕通知喚醒、App 進入前景、44.1 kHz 音訊與播放器釋放，未在該次響鈴期間擷取畫面。其他鎖屏測試另有即時畫面和播放狀態檢查。

## 響鈴與通知的回歸測試

開發期間在 Android 17 找到兩個響鈴時的問題。第一個是 App 已開啟響鈴頁時，系統浮動通知會遮住橫向的操作區。第二個是正式鬧鐘先響、短測稍後到期時，略過測試的服務過早停止，觸發 `ForegroundServiceDidNotStartInTimeException`。當時原程序中斷，即使系統自動重啟服務，該次測試仍視為失敗。修正後又用相同順序測試，確認播放不中斷。

修正方式是讓已解鎖、畫面亮著且位於前景的 Q晨響直接顯示響鈴頁，保留通知欄控制。其他情況沿用系統的[全螢幕通知機制](https://source.android.com/docs/core/permissions/fsi-limits)。已收到但不需播放的啟動要求也會先完成[前景服務啟動流程](https://developer.android.com/develop/background-work/services/fgs/troubleshooting)，隨即移除通知及停止服務。

可在測試裝置用以下順序複驗。音訊檢查使用同一個 App 的 Android 播放紀錄、播放器 ID 和工作階段 ID。請用自行提供的短音效，先取下耳機。

1. 排定正式鬧鐘，在到期前約 10 秒按「立即測試」。鬧鐘應接手，僅剩一個正式播放器。旋轉螢幕後應能直接操作貪睡、滑動停止及整組停止。
2. 改用自選音檔，於到期前 30 秒按「1 分鐘後測試」並鎖屏。等正式鬧鐘響起後，繼續等到測試時間過去，確認程序、播放器和工作階段 ID 保持不變。測試頁應顯示「已略過測試」。
3. 取消尚未響鈴的外放測試，再重複啟動及停止短測。確認沒有多餘排程、殘留播放、喚醒鎖及新的 App 當機紀錄。
4. 在 App 以外的畫面等待另一個正式鬧鐘，檢查系統通知能開啟響鈴頁。再次鎖屏測試全螢幕響鈴。

Android 17 模擬器冷啟動時曾在高負載下出現系統介面與系統服務逾時。測試先等系統負載回落，再進行安裝與操作。系統啟動事件與上述 App 當機分開記錄。

## 手機實測

模擬器可以檢查音訊用途、播放器、系統回報的路由與排程，但不能驗證實體喇叭發聲、藍牙耳機的媒體互動或 HyperOS 的背景管理。請在依賴鬧鐘前使用手機確認。

1. 覆蓋安裝後檢查通知與全螢幕提醒，將系統鬧鐘音量設為容易聽見的音量。保留另一個可靠的鬧鐘。
2. 在「設定 → 預設鈴聲」選手機上的音檔。先取下耳機，讓手機距離自己一段距離。先用「外放測試」，再設兩分鐘後響鈴的正式鬧鐘，鎖定螢幕等待。
3. 分別在未連線、藍牙耳機已連線、耳機正在播放媒體時確認手機喇叭實際有聲。耳機是否同時有聲不影響結果。若只在耳機中聽見，請記下響鈴頁顯示的輸出、耳機型號和當時是否播放媒體。
4. 按音量鍵停止一個鬧鐘，確認系統的鬧鐘音量沒有改變。同組另一個鬧鐘應繼續按自己的排程響鈴。計時器改用系統輸出。
5. 最後再做一次較長時間的鎖屏測試。若系統限制背景活動或自動啟動，請依手機設定檢查 Q晨響 的權限。
