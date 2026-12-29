# Q晨響 — Android 鬧鐘

[English](README.md) · **繁體中文** · Android 13 以上 · APK 2.86 MB · [MIT 授權](LICENSE)

**耳機保持連線，讓手機喚醒你。**

Q晨響（Q Dawn）讓鬧鐘優先從手機喇叭響起，睡前連著藍牙耳機也能用。擔心睡過頭，可以多設幾個備用鬧鐘。起床後手動停止第一個，後面的備用鬧鐘就能自動略過，出門提醒仍會照常響。

[**下載 v1.4.0 簽章 APK**](https://github.com/qbiexyz/q-alarm-clock/releases/download/v1.4.0/q-alarm-clock-1.4.0.apk) · [版本與 SHA-256](https://github.com/qbiexyz/q-alarm-clock/releases/tag/v1.4.0) · [更新紀錄](CHANGELOG.md) · [外放相容性](COMPATIBILITY.md)

<p>
  <img src="docs/zh-TW/alarms.png" width="31%" alt="鬧鐘群組、名稱、備註及下一個鬧鐘">
  <img src="docs/zh-TW/ring.png" width="31%" alt="響鈴時顯示音訊輸出、貪睡和滑動停止">
  <img src="docs/zh-TW/dial.png" width="31%" alt="24 小時制的圓形鐘面，支援拖曳指針與鍵盤輸入">
</p>

## 睡前先試一次外放

實際音訊輸出取決於 Android 和手機廠商的設定。Q晨響會優先指定內建喇叭，檢查系統回報的輸出，必要時重試。藍牙維持連線，音量跟隨系統「聲音與震動 → 鬧鐘」。計時器則跟隨系統音訊輸出。

1. 已安裝官方版本可直接覆蓋安裝。依提示允許通知，確認全螢幕響鈴權限與系統鬧鐘音量。
2. 先取下耳機並保持連線，在「設定 → 外放測試」試聽。測試音量只影響短測。
3. 選好平常使用的鈴聲，設定幾分鐘後響鈴並鎖屏，直接聽手機喇叭是否有聲。再試一次耳機正在播放媒體的情況。確認前請保留另一個備用鬧鐘。

[回報實機結果](https://github.com/qbiexyz/q-alarm-clock/issues/new?template=speaker.yml) · [查看測試紀錄](docs/verification.md)

## 略過備用鬧鐘，保留出門提醒

建立群組，點群組旁的 **＋**。開啟「批次新增」，設定 07:00 開始、間隔 5 分鐘、共 3 次，勾選「第二個起設為備用鬧鐘」。再於同組新增一個照常響鈴的出門提醒。

| 時間 | 名稱 | 07:00 手動停止後 |
| --- | --- | --- |
| 07:00 | 起床 | 已停止 |
| 07:05 | 備用 | 略過 |
| 07:10 | 最後一次 | 略過 |
| 07:30 | 出門 | 照常響鈴 |

在響鈴畫面向右滑動或按音量鍵停止，只有同組尚未到期、設為備用的鬧鐘會略過。同一批跨午夜也有效。按貪睡或逾時未操作，備用鬧鐘都會照常響。略過後可在到期前按「復原」，下一批自動恢復。

<details>
<summary>更多鬧鐘設定</summary>

- 點時間拖曳時針和分針，也能切換鍵盤輸入。快速修改會保留開關狀態及已排定的未來日期。點名稱可編輯日期、鈴聲和備註。鎖屏和通知可能顯示備註。
- 支援「只改下一次」、略過一次、休假暫停與例外日期。每組可選用[台灣政府行政機關辦公日曆](docs/taiwan-calendar.md)，套用於重複鬧鐘。內建 2025–2027 年資料，其他年份暫依週一至週五。
- 可自選 FLAC 等音訊檔並設定漸強。鈴聲依序採用個別鬧鐘、群組及 App 預設值。讀不到檔案時會改用內建提示音。
- 貪睡預設 5 分鐘，可調整為 1–60 分鐘。同時到期的提醒會逐一響鈴。若要一起關閉同組剩餘的提醒，可在響鈴畫面選「今天整組不再響」並確認。
- 換機前可匯出 JSON 設定，支援匯入第 1、2 版。換機後請重新選取鈴聲。強制停止 App 後請重新開啟並核對下一個鬧鐘。

</details>

## 從早到晚的時鐘工具

<p>
  <img src="docs/zh-TW/weather.png" width="31%" alt="逐時天氣與未來五天預報">
  <img src="docs/zh-TW/world.png" width="31%" alt="世界時鐘、日期與時差">
  <img src="docs/zh-TW/widget.png" width="31%" alt="透明桌面時鐘、日出浮水印及今日天氣">
</p>

- **天氣**　全球城市搜尋、台灣縣市快速選取或自動定位。查看未來 24 小時、日出日落和明日起五天的預報，預設 °C，可在天氣設定切換為 °F。
- **透明小工具**　預設 4 × 2，可依桌面調整寬高。點時間進入鬧鐘，點天氣列查看預報。可切換深淺字色及顯示下一個鬧鐘。
- **世界時鐘**　支援中英文搜尋與指定日期的跨時區換算。
- **碼錶與計時器**　比較分圈時間、儲存常用計時、同時倒數，從通知查看進度。

在「設定 → 語言」可切換繁體中文、英文或跟隨系統，時間跟隨手機的 12／24 小時制。時鐘可離線使用，免帳號、無廣告，也沒有使用行為分析。[隱私與權限說明](PRIVACY.md#繁體中文)

<details>
<summary>桌面尺寸與背景天氣更新</summary>

若 HyperOS 等桌面只分配三欄，可長按小工具拖曳邊緣。升級後若沒有調整框，請移除小工具後重新加入。可用格數由桌面決定，尺寸較小時優先顯示時間。

手選城市免定位權限。希望小工具隨移動更新時，請放置小工具、選用自動定位，將位置權限設為「一律允許」。Android 約每 30 分鐘安排一次有網路時的檢查。通常白天約每小時下載預報，當地零時到早上六時約每兩小時。有近期概略位置並移動約 5 公里時可能提早更新。省電、定位與連線情況都可能延後更新，可從天氣設定查看狀態。

</details>

## 開發與貢獻

Q晨響使用 Kotlin 與 Jetpack Compose。準備 JDK 21、Android SDK 37.2、Build Tools 37.0.0 後，以專案內的 Gradle Wrapper 建置。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

macOS 與 Linux 可使用 `./gradlew`。翻譯、測試和簽章說明請見[貢獻指南](CONTRIBUTING.md#繁體中文)。

## 授權與資料來源

- Q晨響程式碼採 [MIT 授權](LICENSE)，第三方元件各自適用原有授權。
- [Open-Meteo 天氣預報](https://open-meteo.com/)及[城市搜尋](https://open-meteo.com/en/docs/geocoding-api)，地名來自 [GeoNames](https://www.geonames.org/)，資料依 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) 授權。Q晨響篩選時段、換算及取整溫度，將天氣代碼轉為文字與圖示。[免費 API 條款](https://open-meteo.com/en/terms)適用於非商業用途。
- 行政院人事行政總處提供[政府行政機關辦公日曆](docs/taiwan-calendar.md)，適用[政府資料開放授權條款第 1 版](https://data.gov.tw/license)。
