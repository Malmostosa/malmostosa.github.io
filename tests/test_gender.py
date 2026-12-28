"""Run with: python3 -m unittest discover tests"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import gender  # noqa: E402

ME = "Tu"


def chat(*lines):
    return [{"sender_name": ME if mine else "X", "content": t} for mine, t in lines]


class GenderTest(unittest.TestCase):
    def test_from_her_own_words(self):
        g = gender.guess(chat((False, "sono stanchissima"), (False, "sono appena arrivata"), (True, "ok")), ME, "Ale")
        self.assertEqual((g["guess"], g["source"], g["f"]), ("f", "messaggi", 2))

    def test_from_how_i_address_him(self):
        g = gender.guess(chat((True, "ma sei serio??"), (True, "sei stato bravissimo")), ME, "Ale")
        self.assertEqual(g["guess"], "m")

    def test_her_words_about_me_do_not_count(self):
        # "sei bravo" written by her describes me, not her
        g = gender.guess(chat((False, "sei bravo"), (False, "sei pazzo"), (False, "sono pronta")), ME, "Ale")
        self.assertEqual((g["f"], g["m"]), (1, 0))

    def test_mixed_signals_fall_back_to_name(self):
        g = gender.guess(chat((False, "sono pronta"), (False, "sono stanco")), ME, "Giulia R.")  # 50/50
        self.assertEqual((g["guess"], g["source"]), ("f", "nome"))

    def test_vocatives(self):
        self.assertEqual(gender.guess(chat((True, "ciao bella!")), ME, "Ale")["guess"], "f")
        self.assertEqual(gender.guess(chat((True, "grazie caro")), ME, "Ale")["guess"], "m")
        # "ok bella" is "ok, nice"; "bro" goes to girls too
        self.assertIsNone(gender.guess(chat((True, "ok bella"), (True, "grazie bro")), ME, "Ale")["guess"])

    def test_stylised_names(self):
        self.assertEqual(gender.from_name("𝓖𝓲𝓾𝓵𝓲𝓪 🌸"), "f")

    def test_names(self):
        self.assertEqual([gender.from_name(n) for n in ["Giulia R.", "Marco", "Luca", "Irene", "Davide", "Ale", "🔥", "Nico"]],
                         ["f", "m", "m", "f", "m", None, None, "m"])

    def test_plain_words_are_not_signals(self):
        g = gender.guess(chat((False, "sono qua"), (False, "sono ancora a casa"), (False, "sono solo io")), ME, "Ale")
        self.assertEqual((g["f"], g["m"], g["guess"]), (0, 0, None))


if __name__ == "__main__":
    unittest.main()
