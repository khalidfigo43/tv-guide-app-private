import unittest

from collectors.bein.collector import catalog_id_for_logo, clean_title, dedupe, parse_day
from generate_fresh_daily_schedules import merge_and_upsert_schedules

HTML = """
<div class="container-tvguide">
  <div id="channels_1"><img src="https://assets.bein.com/x/MOVIES1_PREMIERE_DIGITAL_Mono.png">
    <div class="slider"><ul>
      <li category="أفلام"><p class="title">هامنت</p>
        <div class="progress" data-start="2026-12-21 11:29:00" data-end="2026-12-21 13:30:00"></div></li>
      <li category="مسلسلات"><p class="title">E8 | S2 أكاديمية بطلي</p>
        <div class="progress" data-start="2026-12-21 23:30:00" data-end="2026-12-22 00:30:00"></div></li>
    </ul></div>
  </div>
  <div id="channels_99"><img src="https://assets.bein.com/x/UNKNOWN.png">
    <div class="slider"><ul><li category="أفلام"><p class="title">x</p>
      <div class="progress" data-start="2026-12-21 10:00:00" data-end="2026-12-21 11:00:00"></div></li></ul></div>
  </div>
</div>
"""


class BeinParserTest(unittest.TestCase):
    def test_qatar_time_converted_to_cairo(self):
        items = parse_day(HTML)
        self.assertEqual(len(items), 2)
        first = items[0]
        self.assertEqual(first["channelId"], 123)
        self.assertEqual((first["date"], first["startTime"], first["endTime"]), ("2026-12-21", "10:29", "12:30"))
        self.assertEqual(first["programType"], "movie")

    def test_episode_prefix_stripped(self):
        second = parse_day(HTML)[1]
        self.assertEqual(second["title"], "أكاديمية بطلي")
        self.assertEqual(second["programType"], "series")
        self.assertEqual((second["date"], second["startTime"], second["endDate"]), ("2026-12-21", "22:30", "2026-12-21"))

    def test_helpers(self):
        self.assertEqual(clean_title("E14 | S2 أكاديمية بطلي"), "أكاديمية بطلي")
        self.assertEqual(clean_title("الملهم"), "الملهم")
        self.assertIsNone(catalog_id_for_logo("https://x/OTHER.png"))
        self.assertEqual(len(dedupe(parse_day(HTML) + parse_day(HTML))), 2)

    def test_elcinema_yields_to_bein(self):
        base = {"channelId": 123, "channelName": "beIN Movies", "date": "2099-01-02", "endTime": "12:00"}
        fresh = [
            dict(base, title="from elcinema", startTime="10:30", source="elcinema_live"),
            dict(base, title="from bein", startTime="10:29", source="bein"),
        ]
        merged, _ = merge_and_upsert_schedules([], fresh, "2099-01-01", {123: {"id": 123}})
        self.assertEqual([m["title"] for m in merged], ["from bein"])


if __name__ == "__main__":
    unittest.main()


class PaidChannelTest(unittest.TestCase):
    def test_subscription_networks_are_paid(self):
        from collectors.channels_catalog import ALL_CHANNELS_CATALOG, is_paid_channel
        by_id = {c["id"]: c for c in ALL_CHANNELS_CATALOG}
        for cid in (118, 119, 120, 123, 127, 128, 57, 62, 165, 247):
            self.assertTrue(by_id[cid]["is_paid"], cid)
        for cid in (10, 16, 29, 85, 109):
            self.assertFalse(by_id[cid]["is_paid"], cid)
        self.assertTrue(is_paid_channel({"name_en": "beIN Series 2"}))
        self.assertFalse(is_paid_channel({"name_en": "Smart TV", "name_ar": "سمارت"}))
