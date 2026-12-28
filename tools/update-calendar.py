"""Validate official DGPA daily CSVs and print the Kotlin data for review."""

import argparse
import csv
import hashlib
import io
from datetime import date, timedelta
from pathlib import Path


def summarize(path: Path) -> None:
    data = path.read_bytes()
    try:
        text = data.decode("utf-8-sig")
    except UnicodeDecodeError:
        text = data.decode("cp950")
    rows = csv.reader(io.StringIO(text, newline=""), strict=True)
    if next(rows, None) != ["西元日期", "星期", "是否放假", "備註"]:
        raise ValueError(f"{path}: expected the DGPA daily calendar header")
    records = list(rows)
    if not records:
        raise ValueError(f"{path}: no dates")
    year = int(records[0][0][:4])
    first = date(year, 1, 1)
    if len(records) != (date(year + 1, 1, 1) - first).days:
        raise ValueError(f"{path}: incomplete year or extra rows")

    holidays, workdays = [], []
    flags = bytearray()
    for offset, (key, weekday, flag, _) in enumerate(records):
        day = first + timedelta(days=offset)
        if key != day.strftime("%Y%m%d") or weekday != "一二三四五六日"[day.weekday()]:
            raise ValueError(f"{path}: expected {day} with matching weekday")
        if flag not in ("0", "2"):
            raise ValueError(f"{path}: invalid holiday flag for {day}")
        flags.extend(flag.encode("ascii"))
        if day.weekday() < 5 and flag == "2":
            holidays.append(day.strftime("%Y_%m_%d"))
        elif day.weekday() >= 5 and flag == "0":
            workdays.append(day.strftime("%Y_%m_%d"))

    print(f"{path} | {flags.count(b'0')} working days | {flags.count(b'2')} days off")
    print("weekdayHolidays:", ", ".join(holidays))
    print("weekendWorkdays:", ", ".join(workdays))
    print(f'{year} to "{hashlib.sha256(flags).hexdigest()}",')


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", nargs="+", type=Path)
    args = parser.parse_args()
    for source in args.files:
        summarize(source)
