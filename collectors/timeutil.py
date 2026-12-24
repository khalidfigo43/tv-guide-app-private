"""Time helpers shared by the collectors.

All published schedule dates and times are Africa/Cairo local time (DST-aware).
"""
from datetime import datetime, timezone

try:
    from zoneinfo import ZoneInfo

    CAIRO_TZ = ZoneInfo("Africa/Cairo")
except Exception:  # pragma: no cover - tzdata missing
    CAIRO_TZ = None


def cairo_now() -> datetime:
    """Current naive Cairo local time. CI servers run in UTC, so datetime.now() is wrong there."""
    if CAIRO_TZ is None:
        raise RuntimeError("Africa/Cairo time zone data is unavailable; install tzdata")
    return datetime.now(timezone.utc).astimezone(CAIRO_TZ).replace(tzinfo=None)


def epoch_ms_to_cairo(ms: float) -> datetime:
    """Converts a UTC epoch timestamp in milliseconds to naive Cairo local time."""
    utc_dt = datetime.fromtimestamp(ms / 1000, tz=timezone.utc)
    if CAIRO_TZ is None:
        raise RuntimeError("Africa/Cairo time zone data is unavailable; install tzdata")
    return utc_dt.astimezone(CAIRO_TZ).replace(tzinfo=None)
