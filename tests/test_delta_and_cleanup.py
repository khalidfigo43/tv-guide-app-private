import unittest

from generate_fresh_daily_schedules import drop_channel_name_fillers, trim_overlaps
from scripts.generate_delta import generate_delta, normalize_pk


def row(ch, date, start, end="", title="A", **extra):
    return {"channelId": ch, "date": date, "startTime": start, "endTime": end, "title": title, **extra}


class DeltaTest(unittest.TestCase):
    def test_applying_delta_to_previous_gives_current(self):
        prev = [row(1, "2026-12-20", "10:00"), row(1, "2026-12-23", "10:00"), row(1, "2026-12-23", "11:00"),
                row(2, "2026-12-23", "09:00")]
        curr = [row(1, "2026-12-23", "10:00", title="B"), row(1, "2026-12-23", "11:30"),
                row(2, "2026-12-23", "09:00", poster="https://img.example/p.jpg")]
        delta = generate_delta(prev, curr, 1, 2)
        state = {normalize_pk(s): s for s in prev}
        for key in delta["deleted"]:
            state.pop(normalize_pk(key))
        for item in delta["added"] + delta["updated"]:
            state[normalize_pk(item)] = item
        self.assertEqual(state, {normalize_pk(s): s for s in curr})

    def test_unchanged_rows_are_not_sent(self):
        rows = [row(1, "2026-12-23", "10:00")]
        self.assertEqual(generate_delta(rows, rows, 1, 2)["summary"]["addedCount"], 0)


class OverlapTest(unittest.TestCase):
    def test_end_is_trimmed_to_next_start(self):
        rows = [row(1, "2026-12-23", "10:00", "11:30"), row(1, "2026-12-23", "11:00", "12:00")]
        self.assertEqual(trim_overlaps(rows), 1)
        self.assertEqual(rows[0]["endTime"], "11:00")

    def test_across_midnight(self):
        rows = [row(1, "2026-12-23", "23:00", "01:00"), row(1, "2026-12-24", "00:30", "02:00")]
        self.assertEqual(trim_overlaps(rows), 1)
        self.assertEqual(rows[0]["endTime"], "00:30")

    def test_gaps_and_other_channels_are_untouched(self):
        rows = [row(1, "2026-12-23", "10:00", "11:00"), row(2, "2026-12-23", "10:30", "11:00"),
                row(1, "2026-12-23", "12:00", "13:00"), row(1, "2026-12-23", "23:00", "00:30")]
        self.assertEqual(trim_overlaps(rows), 0)


class FillerTest(unittest.TestCase):
    catalog = {
        10: {"id": 10, "name_ar": "إم بي سي 1", "name_en": "MBC 1", "category": "general"},
        112: {"id": 112, "name_ar": "العربية", "name_en": "Al Arabiya", "category": "news"},
    }

    def test_channel_name_is_dropped(self):
        rows = [row(10, "d", "02:00", title="MBC 1"), row(10, "d", "03:00", title="أم بي سي 1"), row(10, "d", "04:00", title="فيلم")]
        self.assertEqual([r["title"] for r in drop_channel_name_fillers(rows, self.catalog)], ["فيلم"])

    def test_news_channel_is_kept(self):
        rows = [row(112, "d", "02:00", title="العربية")]
        self.assertEqual(drop_channel_name_fillers(rows, self.catalog), rows)


if __name__ == "__main__":
    unittest.main()
