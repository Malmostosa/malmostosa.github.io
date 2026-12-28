"""Two exports a few weeks apart, made up, covering what can change between them.

Export A (older, complete):
  - giulia.rx_123: 5 messages; two photos sent in the same millisecond (must stay two)
  - marco_456: 3 messages
  - followers a, b, c; following a, x, y
Export B (later, overlapping A by two messages):
  - the chat with Giulia is now giulia.rossi_123, display name "Giulia Rossi"
  - the overlapping message at t4 now has her reaction
  - marco's chat is gone (deleted on the phone): it must stay in the history
  - a new chat, sofia_789
  - my display name changed from "Davide" to "Davide S.": my old messages are still mine
  - followers: c left, d arrived, b became bb (same follow date); following: y became yy
Export C: only followers, a few of them (a date-limited download): must not replace the snapshot.

Used by tests/test_merge.py and by tools/make_android_fixture.py (which writes them as zips for Kotlin).
"""
DAY = 86_400_000
T0 = 1_760_000_000_000
INBOX = "your_instagram_activity/messages/inbox/"
FOLLOW = "connections/followers_and_following/"


def _chat(folder, me, other, lines):
    msgs = [{"sender_name": me if mine else other, "timestamp_ms": ts, **extra} for mine, ts, extra in lines]
    return (INBOX + folder + "/message_1.json", {"participants": [{"name": other}, {"name": me}], "messages": msgs[::-1]})


def _followers(d):
    return (FOLLOW + "followers_1.json", [{"string_list_data": [{"value": u, "timestamp": ts}]} for u, ts in d.items()])


def _following(d):
    return (FOLLOW + "following.json", {"relationships_following": [
        {"title": u, "string_list_data": [{"timestamp": ts}]} for u, ts in d.items()]})


def export_a():
    me = "Davide"
    return [
        _chat("giulia.rx_123", me, "Giulia R.", [
            (True, T0, {"content": "ciao!"}),
            (False, T0 + 60000, {"content": "ciao, sono appena arrivata"}),
            (True, T0 + DAY, {"photos": [{"uri": "a.jpg"}]}),
            (True, T0 + DAY, {"photos": [{"uri": "b.jpg"}]}),
            (True, T0 + 3 * DAY, {"content": "usciamo sabato?"}),
        ]),
        _chat("marco_456", me, "Marco", [
            (False, T0, {"content": "bro"}),
            (True, T0 + 1000, {"content": "dimmi"}),
            (False, T0 + 2000, {"content": "niente ahah"}),
        ]),
        _followers({"a": 1, "b": 2, "c": 3}),
        _following({"a": 1, "x": 5, "y": 6}),
    ]


def export_b():
    me = "Davide S."
    return [
        _chat("giulia.rossi_123", me, "Giulia Rossi", [
            (True, T0 + DAY, {"photos": [{"uri": "a.jpg"}]}),
            (True, T0 + DAY, {"photos": [{"uri": "b.jpg"}]}),
            (True, T0 + 3 * DAY, {"content": "usciamo sabato?", "reactions": [{"reaction": "❤", "actor": "Giulia Rossi"}]}),
            (False, T0 + 3 * DAY + 60000, {"content": "sì dai"}),
            (True, T0 + 20 * DAY, {"content": "com'è andata?"}),
        ]),
        _chat("sofia_789", me, "Sofia", [
            (True, T0 + 21 * DAY, {"content": "ciao sofia"}),
            (False, T0 + 21 * DAY + 5000, {"content": "ciao!"}),
        ]),
        _followers({"a": 1, "bb": 2, "d": 9}),
        _following({"a": 1, "x": 5, "yy": 6}),
    ]


def export_c():
    return [_followers({"a": 1}), _following({"a": 1})]


def _html_people(title, people, following=False):
    """Same structure as Instagram's HTML export (followers_1.html / following.html)."""
    rows = []
    for u, date in people:
        link = f"https://www.instagram.com/_u/{u}" if following else f"https://www.instagram.com/{u}"
        head = f'<h2 class="_3-95 _2pim _a6-h _a6-i">{u}</h2>' if following else ""
        rows.append(f'<div class="pam _3-95 _2ph- _a6-g uiBoxWhite noborder">{head}<div class="_a6-p"><div><div>'
                    f'<a target="_blank" href="{link}">{link if following else u}</a></div><div>{date}</div></div></div></div>')
    return f'<html><head><title>{title}</title></head><body><main>{"".join(rows)}</main></body></html>'


def export_html():
    """Export D: follower lists only, downloaded as HTML (dates to the minute). bb kept following, d left, e arrived."""
    return [
        (FOLLOW + "followers_1.html", _html_people("Follower", [("a", "gen 1, 1970 12:00 am"), ("bb", "gen 1, 1970 12:00 am"), ("e", "dic 24, 2026 4:19 pm")])),
        (FOLLOW + "following.html", _html_people("Seguiti", [("a", "gen 1, 1970 12:00 am"), ("x", "gen 1, 1970 12:00 am"), ("yy", "Dec 23, 2026 11:26 pm")], following=True)),
    ]
