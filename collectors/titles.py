"""Recognises titles that do not name a programme, whatever source they come from.

The app applies the same rules (TitleRules.kt); tests/title_cases.json is checked against
both, so change them together.
"""
import re
from typing import Any, Dict, List, Optional, Tuple

_ALTERNATIVES = (
    r"(?:ال)?(?:حلقه|جزء|موسم)(?: ?(?:رقم )?(?:[0-9]+|ال(?:اولي|اول|ثانيه|ثاني|ثالثه|ثالث|رابعه|رابع|خامسه|خامس|سادسه|سادس|سابعه|سابع|ثامنه|ثامن|تاسعه|تاسع|عاشره|عاشر|اخيره|اخير)))?(?: ?[:،,-]? ?(?:ال)?(?:حلقه|جزء|موسم) ?(?:رقم )?(?:[0-9]+|ال(?:اولي|اول|ثانيه|ثاني|ثالثه|ثالث|رابعه|رابع|خامسه|خامس|سادسه|سادس|سابعه|سابع|ثامنه|ثامن|تاسعه|تاسع|عاشره|عاشر|اخيره|اخير)))?",
    r"(?:season ?[0-9]+,? ?)?(?:episode|ep[.]?|part|season) ?[0-9]+",
    r"(?:ال)?(?:فيلم|فلم|افلام|برنامج|برامج|مسلسل|مسلسلات|فقره|فتره|سهره|عرض|مسرحيه)(?: (?:ال)?(?:عربي|عربيه|اجنبي|اجنبيه|هندي|هنديه|تركي|تركيه|وثائقي|وثائقيه|تسجيلي|تسجيليه|كوميدي|كوميديه|فكاهي|قصير|قصيره|دراما|درامي|عادي|ديني|دينيه|غنائي|غنائيه|رياضي|رياضيه|تلفزيوني|تليفزيوني|متنوع|متنوعه|منوعات|كرتون|اطفال|جديد|جديده))?",
    r"(?:عربي|عربيه|اجنبي|اجنبيه|هندي|هنديه|تركي|تركيه|وثائقي|وثائقيه|تسجيلي|تسجيليه|كوميدي|كوميديه|فكاهي|قصير|قصيره|دراما|درامي|عادي|ديني|دينيه|غنائي|غنائيه|رياضي|رياضيه|تلفزيوني|تليفزيوني|متنوع|متنوعه|منوعات|كرتون|اطفال)",
    r"(?:arabic |foreign )?(?:movie|film|programme|program|documentary)",
    r"tba|tbc|to be (?:announced|confirmed)|untitled|unknown|no information(?: available)?",
    r"(?:سيعلن|يعلن|سيتم الاعلان|يحدد)(?: عنه)? لاحقا|غير معروف|بدون (?:عنوان|اسم)",
)
_UNNAMED = re.compile("^(?:" + "|".join(_ALTERNATIVES) + ")$")

# "Lost (موسم 5، حلقة15)", "Tiny Tales Season 1 Episode 1", "The Game: حلقة 4"
_EPISODE_SUFFIXES = (
    re.compile(r"\s*[(\[]\s*(?:ال)?موسم\s*\d+\s*[،,]?\s*(?:ال)?حلق[ةه]\s*\d+\s*[)\]]\s*$"),
    re.compile(r"\s+Season\s*\d+\s*,?\s*Episode\s*\d+\s*$", re.IGNORECASE),
    re.compile(r"\s*[:\-–|]\s*(?:ال)?حلق[ةه]\s*\d+(?:\s*[(\-]?\s*إعاد[ةه]\s*\)?)?\s*$"),
)


def _normalize(title: Any) -> str:
    t = re.sub(r"[\u064b-\u0652\u0640]", "", str(title or "").lower())
    t = re.sub(r"[أإآ]", "ا", t).replace("ة", "ه").replace("ى", "ي")
    t = re.sub(r"\[[^\]]*\]", " ", t)
    return re.sub(r"\s+", " ", t).strip()


def is_unnamed(title: Any) -> bool:
    """True for a kind of programme or an episode number on its own: "فيلم عربي", "الحلقة 23"."""
    t = _normalize(title)
    return not t or bool(_UNNAMED.match(t))


def split_episode(title: str) -> Tuple[str, Optional[str]]:
    """Separates a show's name from an episode number after it: (name, episode or None)."""
    for suffix in _EPISODE_SUFFIXES:
        m = suffix.search(title)
        if m:
            name = title[: m.start()].strip()
            if not is_unnamed(name):
                return name, m.group(0).strip(" \t:-–|()[]")
    return title, None


def clean_titles(items: List[Dict[str, Any]]) -> Dict[str, Tuple[int, int]]:
    """Files episodes under their show, in place. Returns {source: (unnamed, total)}."""
    counts: Dict[str, Tuple[int, int]] = {}
    for it in items:
        name, episode = split_episode(str(it.get("title") or "").strip())
        if episode:
            it["title"] = name
            it["overview"] = f"{episode} - {it['overview']}" if it.get("overview") else episode
        source = str(it.get("source") or "unknown")
        unnamed, total = counts.get(source, (0, 0))
        counts[source] = (unnamed + is_unnamed(it.get("title")), total + 1)
    return counts
