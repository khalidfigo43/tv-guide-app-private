import contextlib
import io
import unittest
from datetime import datetime
from unittest import mock

import generate_fresh_daily_schedules as g


def airing(day, start, end, title, **extra):
    return {"channelId": 10, "channelName": "قناة", "date": day, "startTime": start, "endTime": end, "title": title, **extra}


class MergeKeepsStartedTest(unittest.TestCase):
    def merge(self, stored, fresh, now):
        with mock.patch.object(g, "cairo_now", lambda: now), contextlib.redirect_stdout(io.StringIO()):
            rows, _ = g.merge_and_upsert_schedules(stored, fresh, now.strftime("%Y-%m-%d"), {10: {"name_ar": "قناة"}})
        return sorted((r["date"], r["startTime"], r["title"]) for r in rows)

    def test_airing_under_way_survives_a_sync(self):
        stored = [airing("2026-12-25", "00:00", "01:00", "أ"), airing("2026-12-25", "01:00", "02:00", "قديم")]
        fresh = [airing("2026-12-25", "01:00", "02:00", "ب", source="elcinema_live")]
        self.assertEqual(self.merge(stored, fresh, datetime(2026, 12, 25, 0, 30)),
                         [("2026-12-25", "00:00", "أ"), ("2026-12-25", "01:00", "ب")])

    def test_stale_future_airing_is_still_replaced(self):
        stored = [airing("2026-12-26", "00:00", "01:00", "قديم")]
        fresh = [airing("2026-12-26", "01:00", "02:00", "ب", source="elcinema_live")]
        self.assertEqual(self.merge(stored, fresh, datetime(2026, 12, 25, 0, 30)), [("2026-12-26", "01:00", "ب")])


if __name__ == "__main__":
    unittest.main()
