"""Finds how far a source's clock is from a source with known-correct Cairo times.

Some sites show times in a zone they pick from the visitor's IP address, so the same
page read from Cairo and from a CI server abroad gives different hours. Comparing
programmes that both sources list on the same channel reveals the difference.

ElCinema converts only the hours: its day headers stay on the Cairo date. Items marked
`cairoDate` therefore keep their date and only have their time of day corrected.
"""
import re
from collections import Counter, defaultdict
from datetime import datetime, timedelta
from typing import Any, Dict, List, Optional

FMT = "%Y-%m-%d %H:%M"
MAX_OFFSET_MIN = 14 * 60
MIN_MATCHES = 20
MIN_LEAD = 1.5


def _title_key(title: Any) -> str:
    t = re.sub(r"\s+ج\s*\d+\s*$", "", str(title or "").lower())
    t = re.sub(r"[أإآ]", "ا", t).replace("ة", "ه").replace("ى", "ي")
    return re.sub(r"[^\w]", "", t)


def _start(item: Dict[str, Any]) -> datetime:
    return datetime.strptime(f"{item['date']} {item['startTime']}", FMT)


def find_offset(items: List[Dict[str, Any]], reference: List[Dict[str, Any]]) -> Optional[int]:
    """Minutes by which `items` run ahead of `reference`, or None when it is not clear."""
    known = defaultdict(set)
    for r in reference:
        known[(r["channelId"], _title_key(r["title"]))].add(_start(r))

    votes: Counter = Counter()
    for it in items:
        start = _start(it)
        for ref in known.get((it["channelId"], _title_key(it["title"])), ()):
            # Time zones differ by multiples of 30 minutes; listings drift by a few.
            minutes = round((start - ref).total_seconds() / 60 / 30) * 30
            if it.get("cairoDate") and abs(minutes) < 24 * 60:
                minutes = (minutes + 12 * 60) % (24 * 60) - 12 * 60
            if abs(minutes) <= MAX_OFFSET_MIN:
                votes[minutes] += 1

    top = votes.most_common(2)
    if not top or top[0][1] < MIN_MATCHES:
        return None
    if len(top) > 1 and top[0][1] < top[1][1] * MIN_LEAD:
        return None
    return top[0][0]


def shift(items: List[Dict[str, Any]], minutes: int) -> None:
    """Moves every item by `minutes`, in place."""
    if not minutes:
        return
    delta = timedelta(minutes=minutes)
    for it in items:
        start = _start(it) + delta
        if it.get("cairoDate"):
            start = datetime.combine(datetime.strptime(it["date"], "%Y-%m-%d"), start.time())
        it["date"], it["startTime"] = start.strftime(FMT).split(" ")
        if it.get("endTime"):
            end = datetime.strptime(it["endTime"], "%H:%M") + delta
            it["endTime"] = end.strftime("%H:%M")
            it["endDate"] = (start + timedelta(days=1) if it["endTime"] < it["startTime"] else start).strftime("%Y-%m-%d")
