"""Shows foreign programmes under their original name.

Broadcasters spell foreign titles in Arabic letters ("تو ذي أركتيك" for "To The Arctic"),
which viewers do not recognise and poster searches cannot find. They also spell Arabic
titles in Latin letters ("A'akher Al Shahr"), so having an English title proves nothing:
the original is taken only when the Arabic is a spelling of real English words.
Genuine translations ("أبطال المجازفات" for "Stunt Heroes") stay in Arabic.
"""
import re
from collections import defaultdict
from datetime import datetime
from difflib import SequenceMatcher
from pathlib import Path
from typing import Any, Dict, List, Optional

_WORDS = Path(__file__).parent / "words"
MIN_SOUND_MATCH = 0.62
FOREIGN_CHANNEL_SHARE = 0.7
MIN_CHANNEL_TITLES = 8

# Spellings of English function words, never Arabic ones.
_SPELLED_ENGLISH = {"ذا", "ذي", "ذه", "اوف", "اند", "تو", "فور", "ماي", "ايه", "اي", "ويذ", "فروم", "ات", "اون", "يو"}
# Arabic words that never appear in a spelled-out English title.
_ARABIC_ONLY = {"مع", "من", "علي", "الي", "عن", "هذا", "هذه"}
# Latin spellings of Arabic function words.
_ROMANISED_ARABIC = {"al", "el", "wa", "wal", "fi", "fel", "min", "bel", "bil", "ya", "abu", "abou", "ibn", "bint", "bent", "maa", "ala", "ma"}

_AR_SOUND = str.maketrans({
    "ب": "b", "پ": "b", "ت": "t", "ط": "t", "ث": "t", "ج": "j", "چ": "j", "خ": "k", "د": "t", "ض": "t", "ذ": "t", "ظ": "t",
    "ر": "r", "ز": "s", "س": "s", "ص": "s", "ش": "s", "غ": "j", "ف": "f", "ڤ": "f", "ق": "k", "ك": "k", "ل": "l", "م": "m", "ن": "n",
})


def _load(name: str) -> frozenset:
    return frozenset((_WORDS / name).read_text(encoding="utf-8").split())


ENGLISH = _load("english.txt")
ARABIC = _load("arabic.txt")


def fold_arabic(text: str) -> str:
    text = re.sub(r"[\u064b-\u0652\u0640]", "", text)
    return re.sub(r"[أإآ]", "ا", text).replace("ى", "ي").replace("ة", "ه")


def _arabic_sound(text: str) -> str:
    s = re.sub(r"[^a-z0-9]", "", fold_arabic(text).translate(_AR_SOUND))
    return re.sub(r"(.)\1+", r"\1", s)


def _latin_sound(text: str) -> str:
    t = text.lower().replace("&", " and ")
    for a, b in (("tch", "ts"), ("ch", "ts"), ("sh", "s"), ("ph", "f"), ("th", "t"), ("ck", "k"), ("gh", "j"), ("kn", "n"), ("wr", "r"), ("x", "ks"), ("qu", "k")):
        t = t.replace(a, b)
    t = re.sub(r"c(?=[eiy])", "s", t)
    t = t.translate(str.maketrans({"c": "k", "q": "k", "g": "j", "d": "t", "p": "b", "v": "f", "z": "s"}))
    return re.sub(r"(.)\1+", r"\1", re.sub(r"[^bfjklmnrst0-9]", "", t))


def is_spelling_of(arabic: str, latin: str) -> bool:
    a, b = _arabic_sound(arabic), _latin_sound(latin)
    return bool(a and b) and SequenceMatcher(None, a, b, autojunk=False).ratio() >= MIN_SOUND_MATCH


def clean_english(title: Any) -> str:
    t = re.sub(r"\s+", " ", str(title or "")).strip()
    t = re.sub(r"\s+Season\s*\d+(?:\s*,?\s*Episode\s*\d+)?\s*$", "", t, flags=re.IGNORECASE)
    t = re.sub(r"\s+S\d+(?:\s*\|\s*E\d+)?\s*$|\s+E\d+\s*$", "", t)  # beIN: "Shark Tank S18 | E2"
    t = re.sub(r"^(.{4,}) - \1$", r"\1", t)
    t = re.sub(r"(?:\s*\((?:S\s*\d+|\d{4})\))+\s*$", "", t)
    t = t.replace("Fianc?", "Fiancé")  # OSN loses the accent
    return re.sub(r"\s+Repeat\s*$", "", t).strip()


def _share_of_arabic_words(title: str) -> float:
    words = [fold_arabic(w) for w in re.findall(r"[\u0621-\u0652]+", title)]
    return sum(w in ARABIC for w in words) / max(1, len(words))


def add_english_titles(items: List[Dict[str, Any]], english: List[Dict[str, Any]]) -> None:
    """Joins the English copy of a schedule to the Arabic one by channel and time."""
    names = {(e["channelId"], e["date"], e["startTime"]): e["title"] for e in english}
    for it in items:
        it["title_en"] = clean_english(names.get((it["channelId"], it["date"], it["startTime"]))) or None


def judge(arabic: str, english: str) -> Optional[bool]:
    """True: `arabic` spells a foreign title. False: it is Arabic. None: names only, unclear."""
    if not re.search(r"[\u0621-\u064a]", arabic) or not re.search(r"[A-Za-z]", english) or re.search(r"[\u0621-\u064a]", english):
        return False
    if not is_spelling_of(arabic, english):
        # "اللوتس الأبيض - ذا وايت لوتس": a translation, then the spelled-out original.
        spelled = arabic.rsplit(" - ", 1)[-1]
        return spelled != arabic and judge(spelled, english) is True
    latin = re.findall(r"[a-z]+", english.lower().replace("'", "").replace("’", ""))
    if any(w in _ROMANISED_ARABIC for w in latin):
        return False
    words = [fold_arabic(w) for w in re.findall(r"[\u0621-\u0652]+", arabic)]
    if any(w in _ARABIC_ONLY for w in words):
        return False
    if any(w in _SPELLED_ENGLISH for w in words):
        return True
    if len(latin) == 1:
        return None  # one word can be both: "تاج" is not "Tag"
    known_ar = _share_of_arabic_words(arabic)
    known_en = sum(w in ENGLISH for w in latin if len(w) > 1) / max(1, sum(len(w) > 1 for w in latin))
    if known_en >= 0.5 and known_ar < 0.5:
        return True
    if known_en >= 0.6 and len(latin) >= 3:
        return True
    return None


def _start(item: Dict[str, Any]) -> datetime:
    return datetime.strptime(f"{item['date']} {item['startTime']}", "%Y-%m-%d %H:%M")


def use_original_titles(items: List[Dict[str, Any]]) -> int:
    """Renames foreign programmes to their original title, in place; returns how many airings.

    The Arabic spelling moves to `title_en` (the second title), so searching for it still works.
    """
    # ElCinema's editors write foreign works in Latin letters and Arabic ones in Arabic.
    elcinema = defaultdict(list)
    for it in items:
        if it.get("source") == "elcinema_live" and re.search(r"[A-Za-z]{2}", it["title"]) and not re.search(r"[\u0621-\u064a]", it["title"]):
            elcinema[it["channelId"]].append((_start(it), it["title"].strip()))

    verdicts: Dict[int, Optional[bool]] = {}
    english: Dict[int, str] = {}
    foreign, arabic = defaultdict(set), defaultdict(set)
    for i, it in enumerate(items):
        title, name = str(it.get("title") or "").strip(), clean_english(it.get("title_en"))
        if not re.search(r"[\u0621-\u064a]", title):
            continue
        verdict = judge(title, name) if name else None
        if verdict is not True and _share_of_arabic_words(title) <= 0.5:
            start = _start(it)
            for when, latin in elcinema.get(it["channelId"], ()):
                if abs((when - start).total_seconds()) <= 15 * 60 and is_spelling_of(title, latin):
                    verdict, name = True, name if name and is_spelling_of(title, name) else latin
                    break
        if not name:
            continue
        verdicts[i], english[i] = verdict, name
        if verdict:
            foreign[it["channelId"]].add(title)
        elif verdict is False and is_spelling_of(title, name):
            arabic[it["channelId"]].add(title)

    # Names alone ("بليبي" / "Blippi") follow the channel: foreign on a foreign channel.
    names: Dict[str, str] = {}
    for i, verdict in verdicts.items():
        ch, title = items[i]["channelId"], items[i]["title"].strip()
        n = len(foreign[ch])
        if verdict is None and n >= MIN_CHANNEL_TITLES and n >= FOREIGN_CHANNEL_SHARE * (n + len(arabic[ch])):
            verdict = verdicts[i] = True
        if verdict:
            names.setdefault(title, english[i])

    renamed = 0
    for i, it in enumerate(items):
        title = str(it.get("title") or "").strip()
        if title in names and verdicts.get(i) is not False:
            it["title"], it["title_en"] = (english[i] if verdicts.get(i) else names[title]), title
            renamed += 1
    return renamed
