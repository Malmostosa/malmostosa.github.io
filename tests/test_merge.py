"""Run with: python3 -m unittest discover tests"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import importer  # noqa: E402
import merge  # noqa: E402
from incremental_fixture import DAY, export_a, export_b, export_c, export_html  # noqa: E402

NOW = 1_770_000_000_000


def merged(*exports):
    store = merge.empty()
    reports = [merge.merge(store, importer.read_raw(e), f"e{i}", NOW + i * DAY) for i, e in enumerate(exports)]
    return store, reports


class MergeTest(unittest.TestCase):
    def test_overlap_counts_once_and_keeps_history(self):
        store, (ra, rb) = merged(export_a(), export_b())
        d = importer.compute(store, NOW)
        giulia = next(c for c in d["contacts"] if c["id"] == "123")
        self.assertEqual(giulia["messages"], 7)   # 5 from A + 2 new from B; the two same-ms photos stay two
        self.assertEqual((ra["new_messages"], rb["new_messages"]), (8, 4))
        self.assertIn("456", [c["id"] for c in d["contacts"]])   # deleted on the phone, kept here
        self.assertIn("789", [c["id"] for c in d["contacts"]])

    def test_rename_of_chat(self):
        store, (_, rb) = merged(export_a(), export_b())
        d = importer.compute(store, NOW)
        giulia = next(c for c in d["contacts"] if c["id"] == "123")
        self.assertEqual((giulia["name"], giulia["handle"]), ("Giulia Rossi", "giulia.rossi"))
        self.assertEqual([(a["name"], a["handle"]) for a in giulia["aliases"]], [("Giulia R.", "giulia.rx")])
        self.assertEqual(len(rb["renamed_chats"]), 1)

    def test_newer_copy_wins_and_owner_rename(self):
        store, _ = merged(export_a(), export_b())
        d = importer.compute(store, NOW)
        msgs = d["threads"]["123"]["messages"]
        sat = next(m for m in msgs if m.get("content") == "usciamo sabato?")
        self.assertEqual(sat["reactions"][0]["actor"], "Giulia Rossi")   # reaction added after export A
        self.assertEqual(d["me"], "Davide S.")
        # my first message came from export A, under my old name: still mine
        self.assertEqual(msgs[0]["sender_name"], "Davide S.")
        self.assertEqual(next(c for c in d["contacts"] if c["id"] == "456")["my_turns"], 1)

    def test_same_export_twice_adds_nothing(self):
        _, (_, rb, rb2) = merged(export_a(), export_b(), export_b())
        self.assertEqual(rb2["new_messages"], 0)
        self.assertEqual(rb2["new_chats"], 0)

    def test_follow_renames_and_changes(self):
        store, _ = merged(export_a(), export_b())
        ch = importer.compute(store, NOW)["follow_changes"]
        self.assertEqual(ch["unfollowed_you"], ["c"])
        self.assertEqual(ch["new_followers"], ["d"])
        self.assertEqual([(r["from"], r["to"]) for r in ch["renamed"]], [("b", "bb"), ("y", "yy")])

    def test_partial_follow_list_is_kept_out(self):
        store, (_, _, rc) = merged(export_a(), export_b(), export_c())
        self.assertEqual(rc["follow"], "partial")
        self.assertEqual(len(store["follow"]), 2)
        self.assertEqual(importer.compute(store, NOW)["counts"]["followers"], 3)

    def test_months_only_export(self):
        store, (_, rb) = merged(export_a(), [f for f in export_b() if "inbox" in f[0]])
        self.assertEqual(rb["follow"], "missing")
        self.assertEqual(importer.compute(store, NOW)["counts"]["followers"], 3)   # the snapshot from A stays

    def test_html_follow_lists(self):
        raw = importer.read_raw(export_html())
        self.assertEqual(raw["follow_format"], "html")
        self.assertEqual(sorted(raw["followers"]), ["a", "bb", "e"])
        self.assertEqual(raw["followers"]["e"], 1798129140)   # dic 24, 2026 4:19 pm, read as UTC
        self.assertEqual(raw["following"]["yy"], 1798068360)  # English month names too

    def test_html_after_json_does_not_guess_renames(self):
        store, (_, _, rd) = merged(export_a(), export_b(), export_html())
        self.assertEqual(rd["follow"], "used")
        ch = importer.compute(store, NOW)["follow_changes"]
        self.assertFalse(ch["renames_checked"])
        self.assertEqual(ch["renamed"], [])
        self.assertEqual((ch["unfollowed_you"], ch["new_followers"]), (["d"], ["e"]))


if __name__ == "__main__":
    unittest.main()
