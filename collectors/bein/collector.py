"""beIN entertainment EPG collector (bein.com).

Reads the public schedule widget on bein.com (the same endpoint the open-source
iptv-org/epg grabber uses). Each programme carries full start/end datetimes in
Qatar time and a category (أفلام / مسلسلات / ...). The site has about 4-5 days.

Output items follow the shared collector format; dates and times are Cairo local.
"""
import re
import time
import urllib.request
from datetime import datetime, timedelta, timezone
from typing import Any, Dict, Iterable, List, Optional

from bs4 import BeautifulSoup

from collectors.original_titles import add_english_titles
from collectors.timeutil import CAIRO_TZ

try:
    from zoneinfo import ZoneInfo

    QATAR_TZ = ZoneInfo("Asia/Qatar")
except Exception:  # pragma: no cover - tzdata missing
    QATAR_TZ = None

EPG_URL = (
    "https://www.bein.com/ar/epg-ajax-template/?action=epg_fetch&category=entertainment"
    "&cdate={date}&language=AR&loadindex=0&mins=00&offset=0&postid=25344&serviceidentity=bein.net"
)
EPG_URL_ENGLISH = EPG_URL.replace("/ar/", "/en/").replace("language=AR", "language=EN").replace("postid=25344", "postid=25356")
HEADERS = {"User-Agent": "Mozilla/5.0 (TvGuide schedule sync)"}
DAYS_AHEAD = 6

# Channels are identified by their logo file (the widget's div ids are positional).
# Only channels whose schedule beIN owns, or that have no other source, are mapped.
LOGO_TO_CATALOG = [
    ("MOVIES1_PREMIERE", 123),   # beIN Movies Premiere
    ("MOVIES2_ACTION", 124),     # beIN Movies Action
    ("MOVIES3_DRAMA", 125),      # beIN Movies Drama
    ("MOVIES4_FAMILY", 126),     # beIN Movies Family
    ("SERIES1_", 127),           # beIN Series
    ("Drama_Stacked", 128),      # beIN Drama
    ("Star_Movies", 118),        # Star Movies
    ("Star_Action", 119),        # Star Action
    ("Star_World", 120),         # Star World
    ("Aljazeera-Documentary", 85),  # Al Jazeera Documentary
]

CATEGORY_TYPES = {
    "أفلام": "movie",
    "مسلسلات": "series",
    "برامج الأطفال": "cartoon",
}

# "E8 | S2 أكاديمية بطلي" -> "أكاديمية بطلي"
_EPISODE_PREFIX = re.compile(r"^\s*(?:E\d+\s*\|\s*)?(?:S\d+\s+)?")


def clean_title(raw: str) -> str:
    title = re.sub(r"\s+", " ", raw or "").strip()
    return _EPISODE_PREFIX.sub("", title).strip() or title


def catalog_id_for_logo(logo_url: str) -> Optional[int]:
    for key, ch_id in LOGO_TO_CATALOG:
        if key in (logo_url or ""):
            return ch_id
    return None


def _qatar_to_cairo(text: str) -> Optional[datetime]:
    try:
        dt = datetime.strptime(text.strip(), "%Y-%m-%d %H:%M:%S")
    except (ValueError, AttributeError):
        return None
    return dt.replace(tzinfo=QATAR_TZ).astimezone(CAIRO_TZ).replace(tzinfo=None)


def parse_day(html: str) -> List[Dict[str, Any]]:
    soup = BeautifulSoup(html, "html.parser")
    out: List[Dict[str, Any]] = []
    for div in soup.select(".container-tvguide > div"):
        if not re.match(r"channels_\d+$", div.get("id") or ""):
            continue
        img = div.find("img")
        ch_id = catalog_id_for_logo(img.get("src") if img else "")
        if ch_id is None:
            continue
        for li in div.select(".slider > ul:first-child > li"):
            title_el = li.select_one(".title")
            prog = li.select_one(".progress")
            if not title_el or not prog:
                continue
            title = clean_title(title_el.get_text(" ", strip=True))
            st = _qatar_to_cairo(prog.get("data-start"))
            et = _qatar_to_cairo(prog.get("data-end"))
            if not title or not st or not et or et <= st:
                continue
            category = (li.get("category") or "").strip()
            out.append({
                "source": "bein",
                "is_verified": True,
                "channelId": ch_id,
                "title": title,
                "date": st.strftime("%Y-%m-%d"),
                "startTime": st.strftime("%H:%M"),
                "endTime": et.strftime("%H:%M"),
                "endDate": et.strftime("%Y-%m-%d"),
                "programType": CATEGORY_TYPES.get(category, "program" if category else None),
                "category": category or None,
                "overview": (li.get("data-desc") or "").strip() or None,
            })
    return out


def dedupe(items: Iterable[Dict[str, Any]]) -> List[Dict[str, Any]]:
    """Consecutive days overlap around midnight; keep one slot per (channel, date, start)."""
    seen = {}
    for it in items:
        seen.setdefault((it["channelId"], it["date"], it["startTime"]), it)
    return sorted(seen.values(), key=lambda x: (x["channelId"], x["date"], x["startTime"]))


def _fetch(url: str, retries: int = 3) -> Optional[str]:
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=HEADERS)
            with urllib.request.urlopen(req, timeout=40) as resp:
                return resp.read().decode("utf-8")
        except Exception as e:
            print(f"  beIN fetch failed (attempt {attempt + 1}): {e}")
            time.sleep(1 + attempt)
    return None


def run_collector() -> Dict[str, Any]:
    now_cairo = datetime.now(timezone.utc).astimezone(CAIRO_TZ)
    today_str = now_cairo.strftime("%Y-%m-%d")

    raw: List[Dict[str, Any]] = []
    for offset in range(DAYS_AHEAD):
        day = (now_cairo + timedelta(days=offset)).strftime("%Y-%m-%d")
        html = _fetch(EPG_URL.format(date=day))
        if html:
            day_items = parse_day(html)
            if not day_items:
                break  # past the end of the published schedule
            # Only names come from the English copy, so losing it is not a failure.
            add_english_titles(day_items, parse_day(_fetch(EPG_URL_ENGLISH.format(date=day), retries=2) or ""))
            raw.extend(day_items)

    schedules = [s for s in dedupe(raw) if s["date"] >= today_str]
    dates = sorted({s["date"] for s in schedules})
    channels_ok = len({s["channelId"] for s in schedules})
    expected = len(LOGO_TO_CATALOG)

    if not schedules:
        status = "COLLECTOR_FAILED"
    elif channels_ok < expected * 0.5:
        status = "PARTIAL_DATA"
    elif dates[-1] > today_str:
        status = "SUCCESS_WITH_FUTURE"
    else:
        status = "NO_FUTURE_DATA"

    print(f"✓ beIN: {len(schedules)} broadcasts on {channels_ok}/{expected} channels ({status})")
    return {
        "collector": "bein",
        "status": status,
        "channels_attempted": expected,
        "channels_succeeded": channels_ok,
        "broadcasts_count": len(schedules),
        "min_date": dates[0] if dates else None,
        "max_date": dates[-1] if dates else None,
        "data": schedules,
    }


if __name__ == "__main__":
    res = run_collector()
    print({k: v for k, v in res.items() if k != "data"})
