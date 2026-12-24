"""Shahid (MBC Group) live-channel EPG collector.

Uses the public EPG endpoint behind shahid.mbc.net (the same one the open-source
iptv-org/epg grabber uses). It returns about 7 days ahead, in UTC, with the
product type, genres, description and poster of every slot.

Output items follow the shared collector format; dates and times are Cairo local.
"""
import json
import re
import time
import urllib.request
from datetime import datetime, timedelta, timezone
from typing import Any, Dict, Iterable, List, Optional

from collectors.original_titles import add_english_titles
from collectors.timeutil import CAIRO_TZ

EPG_URL = (
    "https://api2.shahid.net/proxy/v2.1/shahid-epg-api/"
    "?csvChannelIds={ids}&from={start}T00:00:00.000Z&to={end}T23:59:59.999Z"
    "&country=SA&language={lang}&Accept-Language={lang}"
)
HEADERS = {"User-Agent": "Mozilla/5.0 (TvGuide schedule sync)", "Accept": "application/json"}
DAYS_AHEAD = 7
BATCH_SIZE = 6

# Shahid live-channel id -> our catalog channel ids. Some channels exist twice in
# the catalog (an ElCinema entry and an OSN entry); both get the Shahid schedule.
SHAHID_TO_CATALOG: Dict[str, List[int]] = {
    "387238": [10],         # MBC1
    "400917": [11],         # MBC2
    "409385": [116],        # MBC3
    "400919": [12],         # MBC4
    "387937": [117],        # MBC5
    "400921": [13],         # MBC Action
    "400924": [14],         # MBC Max
    "387251": [15],         # MBC Drama
    "387290": [16],         # MBC Masr
    "387293": [17, 244],    # MBC Masr 2
    "49923122575716": [162],  # MBC Masr Drama
    "387294": [19],         # MBC Iraq
    "409387": [18, 163],    # MBC Bollywood
    "387296": [171, 247],   # MBC+ Drama
    "49923890387395": [249],  # MBC Mood
    "387286": [112],        # Al Arabiya
    "387288": [219],        # Al Hadath
    "946940": [100],        # SBC
    "946938": [101],        # Al Saudiya
    "946945": [102],        # Thikrayat
    "49923518527492": [107],  # MTV Lebanon
}

# "الحفرة  موسم 4 حلقة 374", "سكة سفر الموسم 2 الحلقة 24" -> show title only.
_EPISODE_SUFFIX = re.compile(r"\s+(?:ال)?موسم\s+\S+(?:\s+(?:ال)?حلقة\s+\d+)?\s*$|\s+(?:ال)?حلقة\s+\d+\s*$")
_PLACEHOLDER_TITLES = {"جدول البرامج غير متاح"}

_NEWS_TALK = ("أخبار", "إخباري", "برنامج حواري", "رياضة", "الأحداث الجارية", "سياسي", "منوعات", "أسلوب حياة", "ديني", "وثائقي", "طبخ")
_CARTOON = ("رسوم متحركة", "أطفال", "أنمي")


def clean_title(raw: str) -> str:
    title = re.sub(r"\s+", " ", raw or "").strip()
    return _EPISODE_SUFFIX.sub("", title).strip() or title


def program_type(item: Dict[str, Any]) -> Optional[str]:
    """Map Shahid's product metadata to our content types."""
    sub = str(item.get("showSubType") or item.get("productSubType") or "").upper()
    genres = [str(g).strip() for g in (item.get("genres") or [])]
    if any(any(k in g for k in _CARTOON) for g in genres):
        return "cartoon"
    if sub == "MOVIE":
        return "movie"
    if any(any(k in g for k in _NEWS_TALK) for g in genres):
        return "program"
    if sub in ("SERIES", "EPISODE") or "دراما" in genres:
        return "series"
    return None


def clean_poster(url: Optional[str]) -> Optional[str]:
    """Drop the {height}/{width} template query; the bare URL serves the image."""
    if not url or not url.startswith("http"):
        return None
    return url.split("?", 1)[0]


def _utc_to_cairo(iso: str) -> datetime:
    dt = datetime.fromisoformat(iso.replace("Z", "+00:00"))
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    # Shahid slots carry stray milliseconds (e.g. 00:55:00.004); round to the minute.
    dt = (dt + timedelta(seconds=30)).replace(second=0, microsecond=0)
    return dt.astimezone(CAIRO_TZ).replace(tzinfo=None)


def parse_epg(payload: Dict[str, Any]) -> List[Dict[str, Any]]:
    """Turns one EPG response into collector items (one per catalog channel)."""
    out: List[Dict[str, Any]] = []
    for block in payload.get("items") or []:
        shahid_id = str(block.get("channelId"))
        catalog_ids = SHAHID_TO_CATALOG.get(shahid_id)
        if not catalog_ids:
            continue
        for it in block.get("items") or []:
            raw_title = it.get("title") or ""
            if it.get("emptySlot") or raw_title.strip() in _PLACEHOLDER_TITLES:
                continue
            start_iso = it.get("actualFrom") or it.get("from")
            end_iso = it.get("actualTo") or it.get("to")
            if not start_iso or not end_iso:
                continue
            st = _utc_to_cairo(start_iso)
            et = _utc_to_cairo(end_iso)
            if et <= st:
                continue
            for ch_id in catalog_ids:
                out.append({
                    "source": "shahid",
                    "is_verified": True,
                    "channelId": ch_id,
                    "title": clean_title(raw_title),
                    "date": st.strftime("%Y-%m-%d"),
                    "startTime": st.strftime("%H:%M"),
                    "endTime": et.strftime("%H:%M"),
                    "endDate": et.strftime("%Y-%m-%d"),
                    "poster": clean_poster(it.get("productPoster")),
                    "overview": (it.get("description") or "").strip() or None,
                    "programType": program_type(it),
                    "genres": [g.strip() for g in (it.get("genres") or []) if str(g).strip()],
                    "year": it.get("productionYear"),
                })
    return out


def dedupe(items: Iterable[Dict[str, Any]]) -> List[Dict[str, Any]]:
    """Batches/day windows overlap; keep one slot per (channel, date, start)."""
    seen = {}
    for it in items:
        seen.setdefault((it["channelId"], it["date"], it["startTime"]), it)
    return sorted(seen.values(), key=lambda x: (x["channelId"], x["date"], x["startTime"]))


def _fetch(url: str, retries: int = 3) -> Optional[Dict[str, Any]]:
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=HEADERS)
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as e:  # network / JSON errors: retry, then give up on this batch
            print(f"  Shahid fetch failed (attempt {attempt + 1}): {e}")
            time.sleep(1 + attempt)
    return None


def run_collector() -> Dict[str, Any]:
    now_cairo = datetime.now(timezone.utc).astimezone(CAIRO_TZ)
    today_str = now_cairo.strftime("%Y-%m-%d")
    # Query in UTC days; start a day early so the Cairo morning is covered.
    start = (now_cairo - timedelta(days=1)).strftime("%Y-%m-%d")
    end = (now_cairo + timedelta(days=DAYS_AHEAD)).strftime("%Y-%m-%d")

    ids = list(SHAHID_TO_CATALOG)
    raw: List[Dict[str, Any]] = []
    for i in range(0, len(ids), BATCH_SIZE):
        batch = ids[i:i + BATCH_SIZE]
        url = {lang: EPG_URL.format(ids=",".join(batch), start=start, end=end, lang=lang) for lang in ("ar", "en")}
        payload = _fetch(url["ar"])
        if payload:
            items = parse_epg(payload)
            # Only names come from the English copy, so losing it is not a failure.
            add_english_titles(items, parse_epg(_fetch(url["en"]) or {}))
            raw.extend(items)

    schedules = [s for s in dedupe(raw) if s["date"] >= today_str]
    dates = sorted({s["date"] for s in schedules})
    channels_ok = len({s["channelId"] for s in schedules})
    expected = sum(len(v) for v in SHAHID_TO_CATALOG.values())

    if not schedules:
        status = "COLLECTOR_FAILED"
    elif channels_ok < expected * 0.5:
        status = "PARTIAL_DATA"
    elif dates[-1] > today_str:
        status = "SUCCESS_WITH_FUTURE"
    else:
        status = "NO_FUTURE_DATA"

    print(f"✓ Shahid: {len(schedules)} broadcasts on {channels_ok}/{expected} channels ({status})")
    return {
        "collector": "shahid",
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
