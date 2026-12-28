"""Synthetic Instagram export, used only while export/ is empty.

Every name and message here is invented. It goes through the same parser as a real
export, so the demo shows exactly what the real data will produce.
"""
import random
import time

ME = "Tu"
DAY = 86_400_000
H = 3_600_000

# name, handle, months of history, conversations per week, P(they reply), P(I start), chat went quiet N days ago
PEOPLE = [
    ("Giulia R.", "giulia.rx", 18, 6, 0.9, 0.5, 0),
    ("Ale Ferri", "ale.ferri", 24, 9, 0.95, 0.4, 0),
    ("Marco", "marco_bnc", 14, 3, 0.75, 0.6, 0),
    ("Luca", "lucaa.dv", 10, 2, 0.7, 0.55, 0),
    ("Sofia", "sofi.aaa", 8, 1.5, 0.55, 0.75, 25),
    ("Chiara", "chiaraa_m", 6, 0.8, 0.35, 0.85, 60),
    ("Nico", "nico.prt", 20, 1, 0.8, 0.3, 0),
]
MINE = ["ahah no vabbè", "raga stasera?", "giuro 😭", "ok ci sta", "dimmi tutto",
        "che fai di bello?", "nooo 😂", "passo da te dopo", "hai visto la storia?", "top 🔥",
        "domani ci sei?", "ti adoro ❤️", "madonna che giornata", "andiamo a ballare sabato?"]
THEIRS = ["ahahah", "sì dai", "boh vediamo", "nooo", "sto lavorando", "ci sentiamo dopo",
          "troppo forte 😂", "va bene", "ma dai!", "stasera non posso", "ok 👍", "che ridere"]
# Lines that carry grammatical gender, so the gender guess has something to read.
THEIRS_G = {"f": ["sono stanca morta", "sono appena arrivata", "sono pronta!"],
            "m": ["sono stanco morto", "sono appena arrivato", "sono pronto!"]}
MINE_G = {"f": ["ma sei seria??"], "m": ["ma sei serio??"]}
GENDER = {"giulia.rx": "f", "ale.ferri": "f", "marco_bnc": "m", "lucaa.dv": "m", "sofi.aaa": "f",
          "chiaraa_m": "f", "nico.prt": "m"}
REEL = {"link": "https://www.instagram.com/reel/demo/"}
STORY = {"link": "https://www.instagram.com/stories/tu/3141592653589793/"}   # their reply to my story
# Chats I opened that went nowhere, or not far: name, handle, days ago, exchange (True = mine)
COLD = [
    ("Bea", "bea.lls", 200, [(True, "ahah bellissima la storia")]),
    ("Irene", "irenee_v", 150, [(True, "ciao! ma eri al concerto sabato?")]),
    ("Marta", "marta.qz", 120, [(True, "che posto è?? 😍")]),
    ("Elena", "elena.cpr", 90, [(True, "giuro anche io"), (False, "ahah sì"), (True, "di dove sei?")]),
    ("Vale", "vale.ntina_", 70, [(True, "top questa foto"), (False, "grazie 🙈"), (True, "dove l'hai fatta?"),
                                 (False, "a lisbona"), (True, "che invidia")]),
    ("Gaia", "gaia_rss", 45, [(True, "ma quel locale com'è?"), (False, "bellissimo, ci devi andare"),
                              (True, "allora ci vediamo lì sabato?"), (False, "ahah vediamo")]),
]


def files():
    rnd = random.Random(7)
    rnd_like = random.Random(11)   # separate stream: adding like notices leaves the rest of the demo unchanged
    now = int(time.time() * 1000)
    out = []
    for name, handle, months, per_week, p_reply, p_start, quiet in PEOPLE:
        msgs = []
        start = now - months * 30 * DAY
        t = start
        while t < now - DAY:
            t += int(rnd.expovariate(per_week / 7) * DAY)
            hour = rnd.choice([9, 13, 14, 18, 19, 21, 22, 22, 23, 23, 0, 1])
            ts = t - t % DAY + hour * H + rnd.randint(0, 59) * 60000
            if ts >= now:
                break
            me_first = rnd.random() < p_start
            for turn in range(rnd.randint(1, 6)):
                mine = (turn % 2 == 0) == me_first
                if turn and not mine and rnd.random() > p_reply:
                    break  # they leave it there
                ts += int(rnd.expovariate(1 / (6 if mine else 25)) * 60000) + 30000
                for _ in range(rnd.randint(1, 3)):
                    m = {"sender_name": ME if mine else name, "timestamp_ms": ts,
                         "content": rnd.choice(MINE + MINE_G[GENDER[handle]] if mine else THEIRS + THEIRS_G[GENDER[handle]])}
                    if rnd.random() < 0.08:
                        m = {"sender_name": m["sender_name"], "timestamp_ms": ts, "share": REEL}
                    elif not mine and turn == 0 and rnd.random() < 0.15 * p_reply:
                        m = {"sender_name": name, "timestamp_ms": ts, "share": STORY, "content": rnd.choice(["ahahah", "nooo 😂", "che bella!"])}
                    if mine and rnd.random() < 0.06 * p_reply:
                        m["reactions"] = [{"reaction": "❤", "actor": name}]
                        # the notice Instagram adds as a message of theirs; sometimes hours later (closing the chat)
                        if rnd_like.random() < 0.3:
                            later = rnd_like.choice([2, 10, 40, 60 * 8]) * 60000
                            msgs.append({"sender_name": name, "timestamp_ms": ts + later,
                                         "content": rnd_like.choice(["Liked a message", "Reacted ❤️ to your message "])})
                    msgs.append(m)
                    ts += rnd.randint(5, 90) * 1000
        if handle in ("giulia.rx", "marco_bnc") and len(msgs) > 60:  # the "let's meet" moment
            msgs.insert(40, {"sender_name": ME, "timestamp_ms": msgs[39]["timestamp_ms"] + 60000,
                             "content": "prendiamo un caffè uno di questi giorni?"})
        if quiet:  # the chat died on my unanswered message
            cut = now - quiet * DAY
            msgs = [m for m in msgs if m["timestamp_ms"] < cut]
            msgs.append({"sender_name": ME, "timestamp_ms": cut, "content": "ci sei?"})
        out.append((f"your_instagram_activity/messages/inbox/{handle}_10{len(out)}/message_1.json",
                    {"participants": [{"name": name}, {"name": ME}], "messages": msgs[::-1]}))

    for name, handle, ago, lines in COLD:
        ts = now - ago * DAY + 21 * H
        msgs = []
        for mine, text in lines:
            msgs.append({"sender_name": ME if mine else name, "timestamp_ms": ts, "content": text})
            ts += rnd.randint(3, 120) * 60000
        out.append((f"your_instagram_activity/messages/inbox/{handle}_10{len(out)}/message_1.json",
                    {"participants": [{"name": name}, {"name": ME}], "messages": msgs[::-1]}))

    base = "connections/followers_and_following/"
    follow_back = ["giulia.rx", "ale.ferri", "marco_bnc", "lucaa.dv", "nico.prt", "sofi.aaa"]
    not_back = ["vale.ntina_", "ilfotografodimilano", "martii.b", "streetwear.daily.it", "giorgia_lll", "fede.ricoo", "chiaraa_m"]
    out.append((base + "followers_1.json",
                [{"string_list_data": [{"value": u, "timestamp": 0}]} for u in follow_back + ["unfan_123"]]))
    out.append((base + "following.json", {"relationships_following": [
        {"title": u, "string_list_data": [{"timestamp": (now - rnd.randint(5, 900) * DAY) // 1000}]}
        for u in follow_back + not_back]}))
    return out
