# 台灣上班日

Q晨響以政府行政機關的辦公日曆判定上班日，含週末補行上班及平日補假。公司輪班、學校行事曆、地方臨時停班等可能與此表不同。資料隨 APK 提供，查詢時不必連網。超出收錄年度時，`TaiwanCalendar.workingDay` 回傳 `null`，供排程端辨識資料缺口。

## 資料來源與授權

行政院人事行政總處，[中華民國政府行政機關辦公日曆表](https://data.gov.tw/dataset/14718)，2025 年（114 年 10 月 20 日更新）、2026 年、2027 年版。原始資料依[政府資料開放授權條款第 1 版（Open Government Data License）](https://data.gov.tw/license)公開，遵守條款即可利用。本專案將逐日紀錄整理為平日放假和週末上班兩份例外清單。

| 原始逐日 CSV | 日期數 | 上班 | 放假 | 平日放假 | 週末上班 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [2025（114 年修正版）](https://www.dgpa.gov.tw/FileConversion?filename=dgpa%2Ffiles%2F202510%2Fb84cb88a-803c-4621-a843-d637b2775615.csv&name=114%E5%B9%B4%E4%B8%AD%E8%8F%AF%E6%B0%91%E5%9C%8B%E6%94%BF%E5%BA%9C%E8%A1%8C%E6%94%BF%E6%A9%9F%E9%97%9C%E8%BE%A6%E5%85%AC%E6%97%A5%E6%9B%86%E8%A1%A8%281141020%E6%9B%B4%E6%96%B0%29.csv&nfix=) | 365 | 247 | 118 | 15 | 1 |
| [2026（115 年）](https://www.dgpa.gov.tw/FileConversion?filename=dgpa%2Ffiles%2F202506%2Fa52331bd-a189-466b-b0f0-cae3062bbf74.csv&name=115%E5%B9%B4%E4%B8%AD%E8%8F%AF%E6%B0%91%E5%9C%8B%E6%94%BF%E5%BA%9C%E8%A1%8C%E6%94%BF%E6%A9%9F%E9%97%9C%E8%BE%A6%E5%85%AC%E6%97%A5%E6%9B%86%E8%A1%A8.csv&nfix=) | 365 | 245 | 120 | 16 | 0 |
| [2027（116 年）](https://www.dgpa.gov.tw/FileConversion?filename=dgpa%2Ffiles%2F202607%2Ff538b1ff-ba60-4c63-9477-10db8e6612d1.csv&name=116%E5%B9%B4%E4%B8%AD%E8%8F%AF%E6%B0%91%E5%9C%8B%E6%94%BF%E5%BA%9C%E8%A1%8C%E6%94%BF%E6%A9%9F%E9%97%9C%E8%BE%A6%E5%85%AC%E6%97%A5%E6%9B%86%E8%A1%A8_utf8bom.csv&nfix=) | 365 | 244 | 121 | 17 | 0 |

## 更新與驗證

1. 從上述資料集選取最新的逐日 CSV，避開 Google 行事曆專用版本。下載至 `.local/calendar/`，以西元年命名。
2. 在專案根目錄執行 `python tools/update-calendar.py .local/calendar/2027.csv`，替換為要核對的檔名。工具只讀取指定檔案，會檢查標頭、完整年度、逐日順序、星期和放假代碼，並列出例外日期及驗證值。支援 UTF-8 與 CP950。
3. 比對官方修訂，更新 `TaiwanCalendar.kt` 的例外日期、連續年度範圍和顯名文字，再更新本頁與 `TaiwanCalendarTest.kt`。新年度未完整核對前，保留原有範圍。
4. 執行 `TaiwanCalendarTest`。測試依照日期順序將每日結果轉回「是否放假」欄的 ASCII 字元（上班為 `0`、放假為 `2`），不含表頭、分隔符或換行。每年結果的 SHA-256 必須與官方 CSV 該欄的驗證值一致。另檢查週六補班、年末補假及範圍外日期。
