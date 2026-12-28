"""Run with: python3 -m unittest discover tests"""
import json
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from importer import load_export  # noqa: E402

DAY = 86_400_000
T0 = 1_700_000_000_000  # old enough that no turn falls in the "too recent" window


def mojibake(s):
    """What Instagram actually writes: UTF-8 bytes read as latin-1."""
    return s.encode("utf-8").decode("latin-1")


class ImporterTest(unittest.TestCase):
    def setUp(self):
        self.dir = Path(tempfile.mkdtemp())
        base = "connections/followers_and_following/"
        # part 1 of a split export: followers in the old format (username in value), across two files
        with zipfile.ZipFile(self.dir / "part1.zip", "w") as z:
            z.writestr(base + "followers_1.json", json.dumps([
                {"string_list_data": [{"href": "https://www.instagram.com/Ale.Ferri", "value": "Ale.Ferri", "timestamp": 1}]},
            ]))
            z.writestr(base + "followers_2.json", json.dumps([
                {"string_list_data": [{"href": "https://www.instagram.com/giulia.rx", "value": "giulia.rx", "timestamp": 2}]},
            ]))
            # newer format: username in title
            z.writestr(base + "following.json", json.dumps({"relationships_following": [
                {"title": "ale.ferri", "string_list_data": [{"href": "https://www.instagram.com/_u/ale.ferri", "timestamp": 10}]},
                {"title": "giulia.rx", "string_list_data": [{"timestamp": 11}]},
                {"title": "", "string_list_data": [{"href": "https://www.instagram.com/_u/martii.b", "timestamp": 12}]},
            ]}))
        # part 2: messages, with the mojibake bug
        inbox = "your_instagram_activity/messages/inbox/giuliarx_123/"
        me, her = mojibake("Davide"), mojibake("Giulia Città")
        msgs = []
        t = T0
        for i in range(4):  # I write, she answers after 5 min
            msgs += [{"sender_name": me, "timestamp_ms": t, "content": mojibake("perché?")},
                     {"sender_name": her, "timestamp_ms": t + 5 * 60000, "content": "ok"}]
            t += DAY
        msgs.append({"sender_name": me, "timestamp_ms": t, "content": "ci sei?"})  # never answered
        msgs.append({"sender_name": me, "timestamp_ms": t + 1000, "content": "??"})  # same turn
        group = {"participants": [{"name": me}, {"name": "A"}, {"name": "B"}],
                 "messages": [{"sender_name": "A", "timestamp_ms": T0, "content": "x"}]}
        with zipfile.ZipFile(self.dir / "part2.zip", "w") as z:
            z.writestr(inbox + "message_1.json", json.dumps(
                {"participants": [{"name": her}, {"name": me}], "messages": msgs[::-1]}))
            z.writestr("your_instagram_activity/messages/inbox/grp_9/message_1.json", json.dumps(group))
            z.writestr("your_instagram_activity/messages/inbox/other_7/message_1.json", json.dumps(
                {"participants": [{"name": "C"}, {"name": me}],
                 # the latest message in the export: everything in Giulia's chat is older than the 14-day cutoff
                 "messages": [{"sender_name": me, "timestamp_ms": T0 + 60 * DAY, "content": "ciao"}]}))

    def test_export(self):
        d = load_export(self.dir)
        self.assertEqual(d["counts"]["followers"], 2)  # both followers_N files read
        self.assertEqual([m["username"] for m in d["malmostose"]], ["martii.b"])  # case-insensitive, href fallback
        self.assertEqual(d["me"], "Davide")
        giulia = next(c for c in d["contacts"] if c["id"] == "123")
        self.assertEqual(giulia["name"], "Giulia Città")  # encoding fixed
        self.assertEqual(giulia["reply_rate"], 0.8)  # 4 of 5 turns answered
        self.assertEqual(giulia["median_reply_min"], 5)
        self.assertNotIn("9", [c["id"] for c in d["contacts"]])  # groups skipped
        self.assertIn("perché?", [m["content"] for m in d["threads"]["123"]["messages"]])

    def test_not_an_export(self):
        (self.dir / "part1.zip").unlink()
        (self.dir / "part2.zip").unlink()
        (self.dir / "x.json").write_text("{}")
        with self.assertRaises(ValueError):
            load_export(self.dir)


if __name__ == "__main__":
    unittest.main()
