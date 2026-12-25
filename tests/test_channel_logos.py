"""Every channel needs a logo the app can draw, and never another station's."""
import re
import sys
import unittest
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from collectors.channels_catalog import ALL_CHANNELS_CATALOG
from generate_fresh_daily_schedules import real_poster

# The app caches a picture by its address for good: a changed logo needs a new file name
# (<channel id>-<first 8 of its sha256>.png), or phones keep showing the old one.
HOSTED = "https://raw.githubusercontent.com/khalidfigo43/tv-guide-releases/main/data/logos/"
# State channels that really do share the Egyptian TV logo.
EGYPTIAN_TV = {21, 22, 23, 86}


class ChannelLogos(unittest.TestCase):
    def test_logo_is_a_picture_the_app_can_load(self):
        # The app has no SVG support, so an embedded SVG shows as an empty circle.
        for c in ALL_CHANNELS_CATALOG:
            self.assertTrue(str(c.get("logo_url")).startswith("https://"), c["name_en"])

    def test_hosted_logo_files_exist(self):
        for c in ALL_CHANNELS_CATALOG:
            if c["logo_url"].startswith(HOSTED):
                self.assertTrue((ROOT / "data/logos" / c["logo_url"][len(HOSTED):]).exists(), c["name_en"])

    def test_unrelated_channels_do_not_share_a_logo(self):
        users = defaultdict(list)
        for c in ALL_CHANNELS_CATALOG:
            if c["id"] not in EGYPTIAN_TV:
                users[c["logo_url"]].append(c)
        for url, channels in users.items():
            words = [set(re.findall(r"\w+", c["name_en"].lower())) - {"al", "tv", "hd", "drama"} for c in channels]
            self.assertTrue(set.intersection(*words), (url, [c["name_en"] for c in channels]))

    def test_logo_is_never_a_programme_poster(self):
        self.assertIsNone(real_poster("https://media0106.elcinema.com/tvguide/1137_2.png"))
        self.assertIsNone(real_poster(HOSTED + "6.png"))


if __name__ == "__main__":
    unittest.main()
