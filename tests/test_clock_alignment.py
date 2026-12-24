import contextlib
import io
import os
import tempfile
import unittest
from datetime import datetime, timedelta
from unittest import mock

from collectors.align import find_offset, shift
from generate_fresh_daily_schedules import align_collector_clocks
import sync_accurate_elcinema
from sync_accurate_elcinema import parse_channel_page, parse_day_header


def listing(source, minutes=0, channel=10):
    out = []
    for i in range(30):
        start = datetime(2026, 12, 24, 1, 0) + timedelta(hours=2 * i, minutes=minutes)
        end = start + timedelta(hours=2)
        out.append({"source": source, "channelId": channel, "title": f"حكاية رقم {i}",
                    "date": start.strftime("%Y-%m-%d"), "startTime": start.strftime("%H:%M"),
                    "endTime": end.strftime("%H:%M")})
    return out


def slots(items):
    return [(i["date"], i["startTime"], i["endTime"]) for i in items]


class AlignTest(unittest.TestCase):
    def test_elcinema_and_rotana_are_moved_to_cairo_time(self):
        for off in (-600, -330, 0, 60):
            elc, rot = listing("elcinema_live", off), listing("rotana", -120)
            align_collector_clocks(listing("shahid") + elc + rot, {})
            self.assertEqual(slots(elc), slots(listing("x")), off)
            self.assertEqual(slots(rot), slots(listing("x")), off)

    def test_hours_are_corrected_under_cairo_day_headers(self):
        for off in (-720, -600, -420, 60):
            elc = listing("elcinema_live", off)
            for item, cairo in zip(elc, listing("x")):
                item.update(date=cairo["date"], cairoDate=True)
            align_collector_clocks(listing("shahid") + elc, {})
            self.assertEqual(slots(elc), slots(listing("x")), off)

    def test_collector_output_keeps_cairo_dates_when_corrected(self):
        """Through the real collector: a page read 7 hours behind Cairo."""
        cairo = listing("shahid")
        html, day = "", None
        for item in cairo:
            if item["date"] != day:
                day = item["date"]
                html += f'<div class=" dates">يوم {int(day[8:])} ديسمبر</div>'
            seen = datetime.strptime(item["startTime"], "%H:%M") - timedelta(hours=7)
            html += (f'<div class="boxed-category-1"><ul class="no-margin"><li><a href="/work/1/">{item["title"]}</a></li></ul>'
                     f'<span>{seen.strftime("%I:%M")} {"صباحًا" if seen.hour < 12 else "مساءً"}</span> [120 دقيقة]</div>')
        catalog = [{"id": 10, "name_ar": "قناة", "elcinema_id": 1}]
        cwd = os.getcwd()
        with tempfile.TemporaryDirectory() as tmp, contextlib.redirect_stdout(io.StringIO()), \
                mock.patch.object(sync_accurate_elcinema, "ALL_CHANNELS_CATALOG", catalog), \
                mock.patch.object(sync_accurate_elcinema, "fetch_channel_schedule",
                                  lambda cid, today: parse_channel_page(html, "2026-12-24")):
            os.chdir(tmp)
            os.mkdir("data")
            try:
                items = sync_accurate_elcinema.run_collector()["data"]
            finally:
                os.chdir(cwd)
            align_collector_clocks(cairo + items, {})
        self.assertEqual(slots(items), slots(cairo))

    def test_unverifiable_elcinema_is_left_out(self):
        reports = {}
        kept = align_collector_clocks(listing("elcinema_live"), reports)
        self.assertEqual(kept, [])
        self.assertEqual(reports["elcinema"]["status"], "CLOCK_UNVERIFIED")

    def test_shift_crosses_midnight(self):
        item = {"channelId": 1, "title": "x", "date": "2026-12-31", "startTime": "23:00", "endTime": "23:30"}
        shift([item], 45)
        self.assertEqual((item["date"], item["startTime"], item["endTime"], item["endDate"]),
                         ("2026-12-31", "23:45", "00:15", "2027-01-01"))

    def test_no_reference_means_unknown(self):
        self.assertIsNone(find_offset(listing("a"), []))


class DayHeaderTest(unittest.TestCase):
    def test_year_is_inferred(self):
        self.assertEqual(parse_day_header("الخميس 24 ديسمبر", "2026-12-24"), "2026-12-24")
        self.assertEqual(parse_day_header("الجمعة 1 يناير", "2026-12-31"), "2027-01-01")
        self.assertIsNone(parse_day_header("جدول", "2026-12-31"))

    def test_page_dates_win_over_server_date(self):
        box = '<div class="boxed-category-1"><ul class="no-margin"><li><a href="/work/1/">{t}</a></li></ul><span>{h}</span></div>'
        html = ('<div class=" dates">الخميس 24 ديسمبر</div>' + box.format(t="فيلم أول", h="09:00 صباحًا")
                + '<div class=" dates">الجمعة 25 ديسمبر</div>' + box.format(t="فيلم تاني", h="10:00 صباحًا"))
        items = parse_channel_page(html, "2026-12-23")
        self.assertEqual([(i["date"], i["startTime"]) for i in items], [("2026-12-24", "09:00"), ("2026-12-25", "10:00")])


if __name__ == "__main__":
    unittest.main()
