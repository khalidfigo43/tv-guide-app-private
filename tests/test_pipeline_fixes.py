import unittest

from classifier.content_classifier import generate_stable_program_id
from collectors.timeutil import epoch_ms_to_cairo
from generate_fresh_daily_schedules import dedupe_slots, drop_unknown_channels, merge_and_upsert_schedules


class ProgramIdTest(unittest.TestCase):
    def test_existing_id_is_not_prefixed_again(self):
        self.assertEqual(generate_stable_program_id("x", source_id="prog_abc123"), "prog_abc123")

    def test_repeated_prefixes_collapse(self):
        self.assertEqual(generate_stable_program_id("x", source_id="prog_prog_prog_abc123"), "prog_abc123")

    def test_is_stable_across_runs(self):
        first = generate_stable_program_id("فيلم الناظر", source_id="abc123")
        self.assertEqual(generate_stable_program_id("فيلم الناظر", source_id=first), first)


class CairoTimeTest(unittest.TestCase):
    def test_winter_is_utc_plus_2(self):
        # 2026-12-22 18:00 UTC
        self.assertEqual(epoch_ms_to_cairo(1797962400000).strftime("%Y-%m-%d %H:%M"), "2026-12-22 20:00")

    def test_summer_is_utc_plus_3(self):
        # 2026-07-22 16:00 UTC
        self.assertEqual(epoch_ms_to_cairo(1784736000000).strftime("%Y-%m-%d %H:%M"), "2026-07-22 19:00")


class MergeTest(unittest.TestCase):
    catalog = {1: {"id": 1, "name_ar": "قناة", "logo_url": ""}}

    def test_fresh_day_replaces_old_slots_for_that_channel_date(self):
        existing = [{"channelId": 1, "channelName": "قناة", "date": "2026-12-22", "startTime": "21:00", "title": "A"}]
        fresh = [{"channelId": 1, "channelName": "قناة", "date": "2026-12-22", "startTime": "20:00", "title": "A",
                  "source": "osn_official_api"}]
        merged, _ = merge_and_upsert_schedules(existing, fresh, "2026-12-21", self.catalog)
        self.assertEqual([m["startTime"] for m in merged if m["date"] == "2026-12-22"], ["20:00"])

    def test_old_slots_on_other_days_are_kept(self):
        existing = [{"channelId": 1, "channelName": "قناة", "date": "2026-12-23", "startTime": "21:00", "title": "B"}]
        fresh = [{"channelId": 1, "channelName": "قناة", "date": "2026-12-22", "startTime": "20:00", "title": "A",
                  "source": "osn_official_api"}]
        merged, _ = merge_and_upsert_schedules(existing, fresh, "2026-12-21", self.catalog)
        self.assertEqual(sorted(m["date"] for m in merged), ["2026-12-22", "2026-12-23"])

    def test_unknown_channels_are_dropped(self):
        kept = drop_unknown_channels([{"channelId": 1}, {"channelId": 999}], self.catalog)
        self.assertEqual(kept, [{"channelId": 1}])

    def test_dedupe_keeps_last(self):
        rows = [{"channelId": 1, "date": "d", "startTime": "t", "v": 1}, {"channelId": 1, "date": "d", "startTime": "t", "v": 2}]
        self.assertEqual(dedupe_slots(rows), [rows[1]])


if __name__ == "__main__":
    unittest.main()


class RealPosterTest(unittest.TestCase):
    def test_rejects_channel_logos_and_placeholders(self):
        from generate_fresh_daily_schedules import real_poster
        self.assertIsNone(real_poster("https://images.tv.osn.com/colossus/images/channel_logos/v1/TLC.png"))
        self.assertIsNone(real_poster("https://content.osn.com/bob/channellogo/x/Fan_Legacy.png"))
        self.assertIsNone(real_poster("https://media0106.elcinema.com/blank_photos/150x200.jpg"))
        self.assertIsNone(real_poster("data:image/png;base64,AA"))
        self.assertIsNone(real_poster(None))

    def test_keeps_real_poster(self):
        from generate_fresh_daily_schedules import real_poster
        url = "https://image.tmdb.org/t/p/w500/abc.jpg"
        self.assertEqual(real_poster(url), url)


class StoredPosterTest(unittest.TestCase):
    def test_retained_items_drop_stored_poster(self):
        from generate_fresh_daily_schedules import merge_and_upsert_schedules
        existing = [{"channelId": 1, "channelName": "A", "title": "Show", "date": "2099-01-02",
                     "startTime": "10:00", "endTime": "11:00",
                     "poster": "https://osn-artwork.anghcdn.co/leaked.jpg"}]
        merged, _ = merge_and_upsert_schedules(existing, [], "2099-01-01", {1: {"id": 1}})
        self.assertIsNone(merged[0].get("poster"))

    def test_fresh_poster_is_kept(self):
        from generate_fresh_daily_schedules import merge_and_upsert_schedules
        fresh = [{"channelId": 1, "channelName": "A", "title": "Show", "date": "2099-01-02",
                  "startTime": "10:00", "endTime": "11:00", "poster": "https://img.example/show.jpg"}]
        merged, _ = merge_and_upsert_schedules([], fresh, "2099-01-01", {1: {"id": 1}})
        self.assertEqual(merged[0]["poster"], "https://img.example/show.jpg")


class ProgramTypeTest(unittest.TestCase):
    def test_elcinema_box_types(self):
        from sync_accurate_elcinema import elcinema_program_type
        self.assertEqual(elcinema_program_type(["boxed-category-1", "padded-half"], "1000 مبروك فيلم (2009)"), "movie")
        self.assertEqual(elcinema_program_type(["boxed-category-3", "padded-half"], "بـ١٠٠ راجل مسلسل (2024)"), "series")
        self.assertEqual(elcinema_program_type(["boxed-category-3"], "Digimon مسلسل - رسوم متحركة (2025)"), "cartoon")
        self.assertEqual(elcinema_program_type(["boxed-category-16"], "هالة شو برنامج (2004)"), "program")
        self.assertIsNone(elcinema_program_type(["boxed-category-0"], "كأس السوبر"))

    def test_osn_movie_label_needs_runtime_and_year(self):
        from collectors.osn.collector import osn_program_type
        self.assertEqual(osn_program_type({"programType": "movie", "runtime": 9000, "year": 2009}), "movie")
        self.assertIsNone(osn_program_type({"programType": "movie", "runtime": 660}))
        self.assertIsNone(osn_program_type({"programType": "movie", "runtime": 3600}))
        self.assertEqual(osn_program_type({"programType": "episode"}), "episode")
