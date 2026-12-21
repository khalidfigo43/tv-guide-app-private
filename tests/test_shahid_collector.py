import unittest

from collectors.shahid.collector import clean_poster, clean_title, dedupe, parse_epg, program_type
from generate_fresh_daily_schedules import merge_and_upsert_schedules

PAYLOAD = {
    "items": [
        {
            "channelId": 387290,  # MBC Masr
            "items": [
                {
                    "title": "حلم أشرف  موسم 1 حلقة 31",
                    "actualFrom": "2026-12-20T23:58:00.023+00:00",
                    "actualTo": "2026-12-21T01:09:00.004+00:00",
                    "productPoster": "https://shahid.mbc.net/mediaObject/abc?height={height}&width={width}",
                    "genres": ["دراما", "تركي"],
                    "showSubType": "SERIES",
                    "emptySlot": False,
                },
                {
                    "title": "جدول البرامج غير متاح",
                    "actualFrom": "2026-12-21T05:53:00.000+00:00",
                    "actualTo": "2026-12-21T06:20:00.000+00:00",
                    "genres": [],
                },
                {
                    "title": "الحكاية مع عمرو أديب  موسم 2026 حلقة 159",
                    "actualFrom": "2026-12-21T06:20:00.000+00:00",
                    "actualTo": "2026-12-21T08:24:00.000+00:00",
                    "genres": ["سياسي", "برنامج حواري"],
                    "productSubType": "EPISODE",
                    "showSubType": "SERIES",
                },
            ],
        },
        {"channelId": 999999, "items": [{"title": "unmapped", "actualFrom": "2026-12-21T06:00:00Z", "actualTo": "2026-12-21T07:00:00Z"}]},
    ]
}


class ShahidParserTest(unittest.TestCase):
    def test_parse_converts_to_cairo_and_skips_placeholders(self):
        items = parse_epg(PAYLOAD)
        self.assertEqual(len(items), 2)
        first = items[0]
        self.assertEqual(first["channelId"], 16)
        self.assertEqual((first["date"], first["startTime"], first["endTime"]), ("2026-12-21", "01:58", "03:09"))
        self.assertEqual(first["title"], "حلم أشرف")
        self.assertEqual(first["programType"], "series")
        self.assertEqual(first["poster"], "https://shahid.mbc.net/mediaObject/abc")

    def test_talk_show_episode_is_a_program(self):
        items = parse_epg(PAYLOAD)
        self.assertEqual(items[1]["title"], "الحكاية مع عمرو أديب")
        self.assertEqual(items[1]["programType"], "program")

    def test_clean_title(self):
        self.assertEqual(clean_title("سكة سفر الموسم 2 الحلقة 24"), "سكة سفر")
        self.assertEqual(clean_title("باب الحارة"), "باب الحارة")

    def test_program_type(self):
        self.assertEqual(program_type({"showSubType": "MOVIE", "genres": ["أكشن"]}), "movie")
        self.assertEqual(program_type({"genres": ["رسوم متحركة"]}), "cartoon")
        self.assertEqual(program_type({"genres": ["دراما"]}), "series")
        self.assertIsNone(program_type({"genres": []}))

    def test_clean_poster(self):
        self.assertIsNone(clean_poster(None))
        self.assertEqual(clean_poster("https://x/y.jpg?w=1"), "https://x/y.jpg")

    def test_dedupe(self):
        items = parse_epg(PAYLOAD) + parse_epg(PAYLOAD)
        self.assertEqual(len(dedupe(items)), 2)


class ShahidPrecedenceTest(unittest.TestCase):
    def test_other_sources_yield_to_shahid_on_same_channel_date(self):
        base = {"channelId": 16, "channelName": "MBC Masr", "date": "2099-01-02", "endTime": "11:00"}
        fresh = [
            dict(base, title="from shahid", startTime="10:00", source="shahid"),
            dict(base, title="from elcinema", startTime="10:05", source="elcinema_live"),
        ]
        merged, _ = merge_and_upsert_schedules([], fresh, "2099-01-01", {16: {"id": 16}})
        self.assertEqual([m["title"] for m in merged], ["from shahid"])


if __name__ == "__main__":
    unittest.main()
