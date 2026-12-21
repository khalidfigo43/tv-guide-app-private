import unittest

from generate_fresh_daily_schedules import validate_schedules


def make(channels: int, per_channel: int, date: str = "2026-12-22"):
    return [
        {"channelId": c, "date": date, "startTime": f"{h:02d}:00"}
        for c in range(1, channels + 1)
        for h in range(per_channel)
    ]


class ValidationGuardTest(unittest.TestCase):
    def test_healthy_dataset_passes(self):
        res = validate_schedules(make(60, 20), baseline_count=1200, today_str="2026-12-21", collector_reports={})
        self.assertTrue(res["is_valid"], res["errors"])

    def test_channel_collapse_fails(self):
        res = validate_schedules(make(10, 20), baseline_count=0, today_str="2026-12-21", collector_reports={})
        self.assertFalse(res["is_valid"])

    def test_duplicates_fail(self):
        data = make(60, 20)
        data.append(dict(data[0]))
        res = validate_schedules(data, baseline_count=0, today_str="2026-12-21", collector_reports={})
        self.assertFalse(res["is_valid"])


if __name__ == "__main__":
    unittest.main()
