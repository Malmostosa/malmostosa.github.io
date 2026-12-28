"""Guess whether a 1:1 chat is with a woman or a man, from Italian grammar. No model.

Two signals, both from agreement of gendered adjectives and participles:
  - how they talk about themselves: "sono stanca", "sono appena arrivato"
  - how I address them: "sei seria??", "sei stata bravissima"
If those are too few or mixed, fall back to the first name ("Giulia", "Marco"), then to the username.
Stylised Unicode names (𝓖𝓲𝓾𝓵𝓲𝓪) are folded to plain letters first.
Undecided chats stay None: the user sets them by hand.
"""
import re
import unicodedata

_STEMS = (
    "stanch|stanc|pront|arrivat|uscit|tornat|andat|stat|sicur|content|mort|distrutt|cott|ubriac|svegli|"
    "nervos|incazzat|arrabbiat|innamorat|fidanzat|malat|impegnat|occupat|rimast|partit|entrat|nat|vestit|"
    "preparat|curios|gelos|fortunat|sfigat|scem|offes|dispiaciut|preoccupat|emozionat|agitat|rilassat|"
    "annoiat|addormentat|pers|finit|seri|brav|bell|matt|pazz|simpatic|carin|stupend|fantastic|fig"
)
_MOD = r"(?:(?:così|cosi|molto|troppo|super|davvero|proprio|già|gia|appena|ancora|parecchio|un po')\s+)?"
_TAIL = rf"{_MOD}(?:{_STEMS})(?:h?issim)?([ao])\b"
SELF = re.compile(rf"\b(?:sono|ero|sarò|saro|sarei|son)\s+{_TAIL}", re.I)
YOU = re.compile(rf"\b(?:sei|eri|sarai|saresti)\s+{_TAIL}", re.I)
# How I call them after a greeting: "ciao bella", "grazie cara". Not after "ok"/"dai": "ok bella" often means "ok, nice".
# "bro"/"fra" are left out on purpose: on the owner's real chats they go to girls too (checked against names).
VOCATIVE = re.compile(r"\b(?:ciao|ehi|ehy|hey|ei|buongiorno|buonanotte|notte|grazie|auguri)[\s,!]+"
                      r"(bell[ao]|bellissim[ao]|car[ao]|amic[ao])\b", re.I)

MIN_SIGNALS = 1   # one clear signal with nothing against it is enough
MAJORITY = 0.75
MALE_A = {"andrea", "luca", "nicola", "mattia", "elia", "enea", "tobia", "gianluca", "battista", "zaccaria", "joshua", "ilya", "misha"}
FEMALE_OTHER = {"alice", "beatrice", "irene", "rachele", "adele", "noemi", "agnese", "matilde", "ester",
                "carmen", "miriam", "nicole", "chloe", "sharon", "ines", "desiree", "elisabeth", "sarah", "sara",
                "hannah", "deborah", "rebecca", "carly", "kelly", "emily", "ashley", "lily", "lilly", "molly", "megan",
                "giuls", "giuly", "giuli", "marty", "ely", "elly", "bea", "cate", "chiaretta",
                "jessy", "jenny", "betty", "sofy", "sophie", "zoe", "zoé", "nathalie", "natalie", "isabel", "rachel",
                "esther", "ruth", "eleonore", "stefanie", "melanie", "valerie", "caroline", "charlotte", "jasmine",
                "yasmine", "rose", "grace", "eve", "elisabet", "giusi", "titti", "vivi", "lulu", "noemie"}
MALE_OTHER = {"daniele", "gabriele", "emanuele", "michele", "samuele", "raffaele", "davide", "simone",
              "giuseppe", "cristian", "christian", "kevin", "manuel", "joel", "gioele", "mohamed", "ivan",
              "omar", "ali", "andre", "adam", "nathan", "jonathan", "william", "michael", "john", "mark", "max",
              "leo", "teo", "matte", "pietro", "giacomo", "thomas", "tommy", "jack", "james", "david",
              "daniel", "samuel", "gabriel", "luis", "louis", "carlos", "ahmed", "youssef", "amir", "karim", "hamza",
              "angel", "miguel", "felix", "oscar", "victor", "hector", "igor", "yuri", "vlad", "denis", "alexis",
              "francis", "frank", "paul", "peter", "steve", "brian", "ryan", "dylan", "justin", "patrick", "edoardo",
              "riccardo", "lorenzo", "filippo", "giorgio", "nicolò", "nicolo", "christopher"}
_FIRST = re.compile(r"[a-zàèéìòù]+")


def from_name(name):
    m = _FIRST.search(unicodedata.normalize("NFKC", name or "").lower())
    if not m:
        return None
    first = m.group(0)
    if first in MALE_A or first in MALE_OTHER:
        return "m"
    if first in FEMALE_OTHER:
        return "f"
    if len(first) >= 3 and first.endswith("a"):
        return "f"
    if len(first) >= 3 and first.endswith("o"):
        return "m"
    return None


def guess(messages, me, name, handle=None):
    """messages: the thread's messages (any order). Returns guess, source and the counts behind it."""
    f = m = 0
    for msg in messages:
        text = msg.get("content") or ""
        if not text:
            continue
        if msg.get("sender_name") == me:
            ends = YOU.findall(text) + [w[-1] for w in VOCATIVE.findall(text)]
        else:
            ends = SELF.findall(text)
        for end in ends:
            if end.lower() == "a":
                f += 1
            else:
                m += 1
    total = f + m
    if total >= MIN_SIGNALS and max(f, m) / total >= MAJORITY:
        return {"guess": "f" if f > m else "m", "source": "messaggi", "f": f, "m": m}
    g = from_name(name) or from_name(handle)
    return {"guess": g, "source": "nome" if g else None, "f": f, "m": m}
