# Privacy · 隱私說明

Q Dawn / Q晨響 v1.6.0 · [繁體中文](#繁體中文) · [English overview](README.md) · [繁中介紹](README.zh-TW.md)

## English

**The clock works offline.** Q Dawn has no account system, ads or analytics. Weather is optional. You can use the alarms, stopwatch, timers and world clock with location permission denied.

### On your phone

- The app saves alarm groups, names, notes, schedules, tone references, world clock cities, timer and stopwatch state, settings and the last speaker test result locally. Android device-protected storage lets the alarm service read its schedule before the first unlock after a reboot. The app excludes its preferences from Android cloud backup and device transfer.
- Alarm history stores local timestamps, alarm names, actions and the audio output reported by Android. It excludes notes and recordings. The app prunes entries older than 30 days at launch and when accessing history. You can clear history in the app. It is separate from exported settings and excluded from backup. Copying laps or a time conversion writes the selected text to the Android clipboard.
- Alarm names and notes can appear on the lock screen and in notifications. The widget can show a place and the next alarm name. It omits the alarm note.
- Android’s file picker grants access to a tone you choose. The app does not request the microphone, Bluetooth scanning or access to the whole audio library.
- **Export settings** writes a plain JSON file to the destination you choose. It can contain names, notes, schedules, world clock cities, timer presets and sound file references. It excludes audio files, file permissions, weather locations and running sessions. A cloud file provider may sync your export. Keep it private and reselect tones after a device change.

### Optional weather

| Choice | Information used |
| --- | --- |
| Search for a city | Submitting a search sends the query and interface language to [Open-Meteo Geocoding](https://open-meteo.com/en/docs/geocoding-api), which uses [GeoNames](https://www.geonames.org/). The app keeps no search history. The 22 Taiwan shortcuts work without an online search. |
| Select a search result | The app stores the chosen city, region, country code, time zone, public place ID and rounded representative coordinates. Manual choices require no device location permission. |
| Use automatic location | Android supplies an approximate location. Its geocoding service may use a network connection to find a district name. The app keeps the last automatic coordinates in memory only. |
| Fetch a forecast | The app sends coordinates rounded to a 0.05° grid and, when available, the selected city’s time zone to [Open-Meteo](https://open-meteo.com/) over HTTPS. It caches the latest forecast, place name and update status. |

The weather and search services receive the connection’s IP address. A search term, grid point or district can reveal a general area. See [Open-Meteo’s privacy information](https://open-meteo.com/en/terms#privacy).

To update as you move with the widget installed, automatic location needs background location permission. You can revoke it in Android settings or switch to a fixed city. Removing the last widget stops scheduled weather checks. Turning weather off clears its forecast cache.

### Alarm permissions and data controls

Exact alarms and boot broadcasts let Android deliver and restore schedules. A foreground playback service, wake lock, vibration, notifications and full-screen access support ringing. Progress notifications show timers and the stopwatch. Network access supports weather.

You can delete individual alarms in the app. Clearing app storage erases local settings and reminders. Keep a separate alarm before doing this. Delete exported files separately. [GitHub reports](COMPATIBILITY.md) are public and voluntary. The app does not submit them.

## 繁體中文

**時鐘可離線使用。** Q晨響免帳號，沒有廣告或使用行為分析。天氣由你選擇是否啟用。即使拒絕定位權限，仍可使用鬧鐘、碼錶、計時器和世界時鐘。

### 手機裡的資料

- 鬧鐘紀錄只存在手機，包含時間、鬧鐘名稱、操作及系統回報的音訊輸出。紀錄不含備註、錄音，不會匯出或備份。啟動或讀寫紀錄時清除超過 30 天的項目，也可自行清除。手動複製分圈或時間換算結果時會將文字放到 Android 剪貼簿。
- 鬧鐘群組、名稱、備註、排程、鈴聲檔案位置、世界時鐘城市、倒數與碼錶狀態、偏好設定及最近一次外放測試結果都保存在裝置內。鬧鐘資料使用 Android 裝置保護儲存空間，重開機後首次解鎖前仍能讀取排程。App 偏好設定已排除於 Android 雲端備份與裝置移轉之外。
- 鬧鐘名稱與備註可能出現在鎖屏和通知。桌面小工具可顯示地點和下一個鬧鐘的名稱，會隱藏備註。
- 透過 Android 檔案選擇器授權讀取你指定的鈴聲。App 不要求麥克風、藍牙掃描或讀取整個音樂庫的權限。
- **匯出設定**會在你指定的位置建立純文字 JSON 檔，可能含名稱、備註、排程、世界時鐘城市、常用計時和鈴聲檔案位置。匯出內容不含音訊檔案、讀取授權、天氣地點和進行中的計時。雲端檔案服務可能同步這份檔案。請妥善保管，換機後重新選取鈴聲。

### 選用天氣

| 操作 | 使用的資料 |
| --- | --- |
| 搜尋城市 | 送出搜尋時，[Open-Meteo 地名服務](https://open-meteo.com/en/docs/geocoding-api)會收到關鍵字及介面語言。地名資料來自 [GeoNames](https://www.geonames.org/)。App 不保留搜尋紀錄。台灣 22 縣市可直接選取，免連線搜尋。 |
| 選用搜尋結果 | 儲存所選的城市、行政區、國家代碼、時區、公開地點代碼與取整後的代表座標。手選地點免定位權限。 |
| 自動定位 | 使用 Android 提供的概略位置。系統地名服務可能透過網路查詢行政區。App 只在記憶體中暫存最近的自動定位座標。 |
| 取得預報 | 透過 HTTPS 將取整至 0.05° 網格的座標與可取得的所選城市時區送往 [Open-Meteo](https://open-meteo.com/)。本機快取最新預報、地名及更新狀態。 |

預報與搜尋服務會收到網路連線的 IP 位址。關鍵字、網格座標和行政區名稱都可能透露大致位置。詳見 [Open-Meteo 隱私說明](https://open-meteo.com/en/terms#privacy)。

放置小工具並希望它隨移動更新時，自動定位需要背景位置權限。可從 Android 設定撤銷權限，或改用固定城市。移除最後一個小工具會停止天氣背景排程，關閉天氣會清除預報快取。

### 響鈴權限與資料管理

精準鬧鐘與開機廣播用於準時觸發及恢復排程。前景播放服務、喚醒鎖、震動、通知及全螢幕權限支援響鈴。進度通知顯示碼錶和倒數計時。網路權限供天氣功能使用。

可在 App 裡刪除個別鬧鐘。清除 App 儲存空間會移除本機設定及提醒，請先另設備用鬧鐘。匯出檔須另外刪除。[GitHub 相容性回報](COMPATIBILITY.md)為自願公開提交，App 不會自動上傳。
