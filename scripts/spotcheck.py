#!/usr/bin/env python3
"""Independent check of the headline numbers in the committed snapshot.

Reads the gzipped CSV with the standard library only, shares no code with the application, and prints the median resale
price over the last twelve complete months, for all towns and for ANG MO KIO 4 ROOM. Exact duplicate rows are removed,
as the application does. Usage: python3 -I scripts/spotcheck.py <snapshot.csv.gz>
"""
import csv
import gzip
import statistics
import sys
from collections import Counter

LATEST_PARTIAL = "2026-12"  # the month the snapshot was retrieved in: still in progress
WINDOW = 12


def months_back(month, count):
    year, mon = map(int, month.split("-"))
    total = year * 12 + mon - 1 - count
    return f"{total // 12}-{total % 12 + 1:02d}"


def main(path):
    with gzip.open(path, "rt", encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f))
    keys = list(rows[0].keys())
    seen = Counter(tuple(r[k] for k in keys) for r in rows)
    unique = []
    done = set()
    for r in rows:
        key = tuple(r[k] for k in keys)
        if key not in done:
            done.add(key)
            unique.append(r)
    last_complete = months_back(LATEST_PARTIAL, 1)
    first = months_back(last_complete, WINDOW - 1)
    window = [r for r in unique if first <= r["month"] <= last_complete]
    amk = [r for r in window if r["town"] == "ANG MO KIO" and r["flat_type"] == "4 ROOM"]
    print(f"rows read: {len(rows)}, exact duplicates removed: {len(rows) - len(unique)}")
    print(f"window: {first} to {last_complete}")
    print(f"all towns: median S${statistics.median(float(r['resale_price']) for r in window):,.0f} "
          f"over {len(window)} sales")
    print(f"ANG MO KIO 4 ROOM: median S${statistics.median(float(r['resale_price']) for r in amk):,.0f} "
          f"over {len(amk)} sales")


if __name__ == "__main__":
    main(sys.argv[1])
