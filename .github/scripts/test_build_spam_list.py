"""Tests for build_spam_list.py: which complaints count, and which numbers get listed.

Run with: python3 -m unittest discover .github/scripts
"""
import datetime as dt
import json
import pathlib
import tempfile
import unittest
from collections import Counter

import build_spam_list as b

TODAY = dt.date(2026, 12, 21)
A, B = "2125550100", "3035550199"


def ago(days):
    return TODAY - dt.timedelta(days=days)


class SpamListTest(unittest.TestCase):
    def test_normalize(self):
        for good in ("2125550100", "12125550100", "+1 (212) 555-0100"):
            self.assertEqual(b.normalize(good), A)
        for bad in ("", None, "0000000000", "1234567890", "9115550100", "2121550100", "442079460000", "55501"):
            self.assertIsNone(b.normalize(bad), bad)

    def test_read_numbers_drops_repeats(self):
        first = {"company-phone-number": A, "created-date": "2026-12-01 10:00:00"}
        later = {"company-phone-number": A, "created-date": "2026-12-01 11:00:00"}
        blank = {"company-phone-number": "", "created-date": "2026-12-01 11:00:00"}
        self.assertEqual(b.read_numbers([first, dict(first), later, blank]), [A, A])

    def test_changed_format_fails(self):
        with self.assertRaises(KeyError):
            b.read_numbers([{"phone": A}])

    def test_loads_whole_days_and_reuses_them(self):
        class FakeApi:
            def __init__(self, total, left):
                self.total, self.left, self.asked = total, left, []

            def page(self, day, offset):
                self.asked.append(offset)
                self.left -= 1
                size = min(b.PAGE, self.total - offset)
                return self.total, [{"company-phone-number": A, "id": offset + i} for i in range(size)]

        with tempfile.TemporaryDirectory() as folder:
            folder = pathlib.Path(folder)
            # Too few requests left to finish the day: nothing is saved.
            with self.assertRaises(b.OutOfRequests):
                b.load_day(FakeApi(120, 2), ago(20), TODAY, folder)
            self.assertEqual(list(folder.iterdir()), [])
            api = FakeApi(120, 3)
            self.assertEqual(b.load_day(api, ago(20), TODAY, folder), {A: 120})
            self.assertEqual(api.asked, [0, 50, 100])
            # Settled days aren't asked about again; recent ones only reload if they grew.
            api = FakeApi(999, 9)
            self.assertEqual(b.load_day(api, ago(20), TODAY, folder), {A: 120})
            self.assertEqual(api.asked, [])
            b.load_day(FakeApi(60, 9), ago(2), TODAY, folder)
            api = FakeApi(60, 9)
            b.load_day(api, ago(2), TODAY, folder)
            self.assertEqual(api.asked, [0])
            self.assertEqual(b.load_day(FakeApi(70, 9), ago(2), TODAY, folder), {A: 70})
            self.assertEqual(json.loads((folder / f"{ago(2)}.json").read_text())["total"], 70)

    def listed(self, complaints, **options):
        return b.select(b.tally(complaints, TODAY), TODAY, **options)

    def test_needs_enough_complaints_on_different_days(self):
        self.assertEqual(self.listed({ago(1): Counter({A: 4, B: 9}), ago(2): Counter({A: 1})}), {A})
        self.assertEqual(self.listed({ago(1): Counter({A: 3}), ago(2): Counter({A: 1})}), set())

    def test_old_complaints_expire(self):
        self.assertEqual(self.listed({ago(40): Counter({A: 9}), ago(41): Counter({A: 9})}), set())
        self.assertEqual(self.listed({ago(1): Counter({A: 1}), ago(95): Counter({A: 9})}), set())

    def test_never_list_wins(self):
        reported = {ago(1): Counter({A: 9}), ago(2): Counter({A: 9})}
        self.assertEqual(self.listed(reported, never={A}), set())

    def test_never_file(self):
        with tempfile.TemporaryDirectory() as folder:
            path = pathlib.Path(folder, "never.txt")
            path.write_text("# note\n\n(212) 555-0100  # wrongly listed\n")
            self.assertEqual(b.read_never(path), {A})
            path.write_text("oops\n")
            with self.assertRaises(ValueError):
                b.read_never(path)

    def test_cutoff_table_only_uses_older_complaints(self):
        # B is first reported in the last week, so a week-old list couldn't have caught it.
        complaints = {ago(10): Counter({A: 5}), ago(9): Counter({A: 5}), ago(1): Counter({A: 1, B: 3})}
        self.assertIn("| 5 (used) | 1 | 25.0% |", b.cutoff_table(complaints, TODAY, set()))

    def test_render(self):
        lines = b.render({B, A}, ago(1)).splitlines()
        self.assertEqual(lines[:3], ["# dialtone-spam-list 1", "# data-through: 2026-12-20", "# count: 2"])
        self.assertEqual([x for x in lines if not x.startswith("#")], [A, B])


if __name__ == "__main__":
    unittest.main()
