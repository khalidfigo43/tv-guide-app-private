import unittest

from collectors.original_titles import clean_english, judge, use_original_titles


def airing(title, title_en=None, source="shahid", start="05:30", channel=11):
    return {"source": source, "channelId": channel, "date": "2026-12-25", "startTime": start, "title": title, "title_en": title_en}


class OriginalTitlesTest(unittest.TestCase):
    def test_spelled_out_english_is_foreign(self):
        for ar, en in (("تو ذي أركتيك", "To The Arctic"), ("ذي أوتدور سبورتس شو", "The Outdoor Sports Show"),
                       ("ساوند أوف فريدوم", "Sound of Freedom"), ("كيتشن بوس", "Kitchen Boss")):
            self.assertIs(judge(ar, en), True, en)

    def test_arabic_and_translations_stay_arabic(self):
        for ar, en in (("آخر الشهر", "A'akher Al Shahr"), ("ساحرة الجنوب", "Saherat Al Janoub"), ("أبطال المجازفات", "Stunt Heroes"),
                       ("الأرانب الشجاعة", "Brave Bunnies"), ("من خبرتي", "Men Khebrati"), ("برامج نسمة", "نسمة Programming")):
            self.assertIs(judge(ar, en), False, en)
        for ar, en in (("أنت من أحببت", "Ant Man Ahbabt"), ("إخوتي", "Ikhwaty"), ("حلم أشرف", "Holm Esref")):
            self.assertIsNot(judge(ar, en), True, en)

    def test_rename_keeps_arabic_spelling_as_second_title(self):
        items = [airing("تو ذي أركتيك", "To The Arctic"), airing("آخر الشهر", "A'akher Al Shahr")]
        self.assertEqual(use_original_titles(items), 1)
        self.assertEqual((items[0]["title"], items[0]["title_en"]), ("To The Arctic", "تو ذي أركتيك"))
        self.assertEqual(items[1]["title"], "آخر الشهر")

    def test_elcinema_supplies_a_missing_original(self):
        items = [airing("لووف سارة", source="bein"), airing("Love Sarah", source="elcinema_live", start="05:35"),
                 airing("حب في الزنزانة", source="bein", start="09:00"), airing("Heat", source="elcinema_live", start="09:00")]
        use_original_titles(items)
        self.assertEqual([i["title"] for i in items], ["Love Sarah", "Love Sarah", "حب في الزنزانة", "Heat"])

    def test_one_word_follows_the_channel(self):
        films = [("ساوند أوف فريدوم", "Sound of Freedom"), ("ذا ليتل ثينغز", "The Little Things"), ("كيتشن بوس", "Kitchen Boss"),
                 ("ذا تاور", "The Tower"), ("ذي أرتيست", "The Artist"), ("ذا شاينينغ", "The Shining"), ("ذا ميول", "The Mule"),
                 ("ذا لاست فرونتير", "The Last Frontier")]
        foreign = [airing(a, e, channel=1) for a, e in films] + [airing("بلانك", "Blank", channel=1)]
        local = [airing("تاج", "Tag", channel=2)]
        use_original_titles(foreign + local)
        self.assertEqual(foreign[-1]["title"], "Blank")
        self.assertEqual(local[0]["title"], "تاج")

    def test_translation_followed_by_spelled_original(self):
        self.assertIs(judge("اللوتس الأبيض - ذا وايت لوتس", "The White Lotus"), True)

    def test_clean_english(self):
        self.assertEqual(clean_english("Shaun The Sheep Season 7 Episode 1"), "Shaun The Sheep")
        self.assertEqual(clean_english("North Star (S1)"), "North Star")
        self.assertEqual(clean_english("Shark Tank S18 | E2"), "Shark Tank")
        self.assertEqual(clean_english("The Open Road - The Open Road"), "The Open Road")


if __name__ == "__main__":
    unittest.main()
