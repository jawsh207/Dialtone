#!/usr/bin/env python3
"""Builds a list of phone numbers that many people recently reported as unwanted callers.

The source is the Federal Trade Commission's public "Do Not Call" complaint data, through its API:
https://www.ftc.gov/developer/api/v0/endpoints/do-not-call-dnc-reported-calls-data-api
(The same data comes as daily files, but the FTC's website refuses downloads from GitHub.)
It needs a free key from https://api.data.gov/signup/ in the FTC_API_KEY environment variable.

Complaints aren't verified and scammers fake other people's numbers, so a number is listed only
if it was reported several times, on more than one day, and recently. Only the numbers are
published, never anything about the people who complained.

The API gives 50 complaints per request and limits requests per hour, so a run loads as many days
as it may, newest first, and keeps each day's count per number in a cache folder. The first runs
are partial: until MIN_LOADED days are in, no list is written. If something looks wrong (stale
data, an odd list size) the script fails. Either way the last good list stays published. Uses only
Python's standard library.
"""
import argparse
import datetime as dt
import json
import os
import pathlib
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from zoneinfo import ZoneInfo

API = "https://api.ftc.gov/v0/dnc-complaints"
AGENT = "Dialtone-spam-list (+https://github.com/jawsh207/Dialtone)"

WINDOW_DAYS = 90    # complaints older than this are ignored
RECENT_DAYS = 30    # a number must have been reported at least once this recently
MIN_COMPLAINTS = 5  # see the cutoff table in the run's summary before changing
MIN_DAYS = 2        # on this many different days, so one burst isn't enough

PAGE = 50           # the API's maximum
MAX_REQUESTS = 900  # per run; a key normally allows 1,000 an hour
SETTLED_DAYS = 7    # the FTC can still add complaints to days newer than this
MIN_LOADED = 60     # days needed before a list is worth publishing

# Outside these limits something has probably gone wrong with the data.
MAX_STALE_DAYS = 7
LIST_SIZE = (100, 200_000)

CUTOFFS = (2, 3, 5, 10, 20)


class OutOfRequests(Exception):
    """This run has used its share of requests; the next run carries on."""


class Api:
    def __init__(self, key, budget=MAX_REQUESTS):
        self.key, self.left = key, budget
        self.used, self.limit = 0, "not stated"
        self.biggest_day = 0  # pages, to judge whether another day still fits in this run

    def page(self, day, offset):
        """One page of the complaints made on a day; short or empty at the end."""
        query = urllib.parse.urlencode({
            "created_date": f'"{day}"', "items_per_page": PAGE, "offset": offset, "sort_order": "ASC",
        })
        # The key goes in a header, not the address, so it can't show up in an error or a log.
        headers = {"X-Api-Key": self.key, "User-Agent": AGENT, "Accept": "application/json"}
        for attempt in range(4):
            if self.left <= 0:
                raise OutOfRequests
            self.left -= 1
            self.used += 1
            try:
                with urllib.request.urlopen(urllib.request.Request(f"{API}?{query}", headers=headers), timeout=60) as reply:
                    self.limit = reply.headers.get("X-RateLimit-Limit", self.limit)
                    allowed = reply.headers.get("X-RateLimit-Remaining", "")
                    if allowed.isdigit():
                        self.left = min(self.left, int(allowed))
                    body = json.load(reply)
                try:
                    return [item["attributes"] for item in body["data"]]
                except (KeyError, TypeError):
                    sys.exit(f"unexpected reply from the FTC's API for {day}: top level {list(body)}")
            except urllib.error.HTTPError as error:
                if error.code == 429:
                    self.left = 0
                    raise OutOfRequests from None
                if error.code < 500 or attempt == 3:
                    detail = re.sub(r"\s+", " ", error.read(300).decode(errors="replace"))
                    sys.exit(f"the FTC's API answered {error.code} {error.reason} for {day}: {detail}")
            except (urllib.error.URLError, TimeoutError):
                if attempt == 3:
                    raise
            time.sleep(5 * (attempt + 1))


def load_day(api, day, today, folder):
    """Brings one day's cached counts up to date, and returns them."""
    path = folder / f"{day}.json"
    saved = json.loads(path.read_text()) if path.exists() else None
    if saved and saved["settled"]:
        return Counter(saved["counts"])
    settled = (today - day).days > SETTLED_DAYS
    # The API's own total is broken (it returns a complaint instead), so ask for whatever
    # comes after the complaints already read: nothing there means nothing was added.
    if saved and not api.page(day, saved["read"]):
        counts, read = Counter(saved["counts"]), saved["read"]
    else:
        # Don't start a day this run probably can't finish.
        if api.left <= api.biggest_day:
            raise OutOfRequests
        complaints, page = [], None
        while page is None or len(page) == PAGE:
            page = api.page(day, len(complaints))
            complaints += page
        api.biggest_day = max(api.biggest_day, len(complaints) // PAGE + 1)
        counts, read = Counter(read_numbers(complaints)), len(complaints)
    path.write_text(json.dumps({"read": read, "settled": settled, "counts": counts}))
    return counts


def normalize(number):
    """Ten digits, or None if it can't be a real US/Canada number (many complaints have junk)."""
    digits = re.sub(r"\D", "", number or "")
    if len(digits) == 11 and digits[0] == "1":
        digits = digits[1:]
    # Area codes and exchanges start with 2-9, and no area code ends in 11 (411, 911...).
    if not re.fullmatch(r"[2-9]\d\d[2-9]\d{6}", digits) or digits[1:3] == "11":
        return None
    return digits


def read_numbers(complaints):
    """The valid numbers, one per complaint. Exact repeats of a complaint count once."""
    # "seq" numbers the records, so it differs even between copies of the same complaint.
    unique = {
        json.dumps({k: v for k, v in complaint.items() if k != "seq"}, sort_keys=True): complaint
        for complaint in complaints
    }
    # A missing field means the API changed: better to fail than to publish an empty list.
    numbers = (normalize(complaint["company-phone-number"]) for complaint in unique.values())
    return [number for number in numbers if number]


def tally(complaints, today):
    """number -> (complaints, different days, newest day), from {day: Counter} up to today."""
    count, days, newest = Counter(), Counter(), {}
    oldest = today - dt.timedelta(days=WINDOW_DAYS)
    for day in sorted(complaints):
        if oldest <= day <= today:
            for number, n in complaints[day].items():
                count[number] += n
                days[number] += 1
                newest[number] = day
    return {n: (count[n], days[n], newest[n]) for n in count}


def select(tallied, today, min_complaints=MIN_COMPLAINTS, never=frozenset()):
    recent = today - dt.timedelta(days=RECENT_DAYS)
    return {
        number for number, (count, days, newest) in tallied.items()
        if count >= min_complaints and days >= MIN_DAYS and newest >= recent and number not in never
    }


def cutoff_table(complaints, today, never):
    """How long the list is at each cutoff, and how useful it would have been.

    "Caught" pretends it is a week ago: it builds the list from older complaints only, then
    counts how many of the past week's complaints were about a number already on it.
    """
    week_ago = max(complaints) - dt.timedelta(days=7)
    now, before = tally(complaints, today), tally(complaints, week_ago)
    later = Counter()
    for day, numbers in complaints.items():
        if day > week_ago:
            later.update(numbers)
    total = sum(later.values()) or 1
    lines = ["| Complaints needed | Numbers listed | Caught of next week's complaints |", "| --- | --- | --- |"]
    for cutoff in CUTOFFS:
        old = select(before, week_ago, cutoff, never)
        caught = sum(n for number, n in later.items() if number in old)
        mark = " (used)" if cutoff == MIN_COMPLAINTS else ""
        lines.append(f"| {cutoff}{mark} | {len(select(now, today, cutoff, never)):,} | {caught / total:.1%} |")
    return "\n".join(lines)


def read_never(path):
    entries = (line.split("#")[0].strip() for line in path.read_text().splitlines())
    numbers = set()
    for entry in filter(None, entries):
        number = normalize(entry)
        if number is None:
            raise ValueError(f"not a phone number in {path.name}: {entry}")
        numbers.add(number)
    return numbers


def render(numbers, newest):
    head = [
        "# dialtone-spam-list 1",
        f"# data-through: {newest}",
        f"# count: {len(numbers)}",
        "# Numbers reported to the US Federal Trade Commission. Reports are not verified, and",
        "# numbers can be faked: being listed does not mean the number's owner did anything wrong.",
    ]
    return "\n".join(head + sorted(numbers)) + "\n"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", type=pathlib.Path, required=True)
    parser.add_argument("--never", type=pathlib.Path, required=True)
    parser.add_argument("--out", type=pathlib.Path, required=True)
    parser.add_argument("--summary", type=pathlib.Path)
    args = parser.parse_args()

    # The FTC's own time zone: in UTC, an evening run would ask for tomorrow's file.
    today = dt.datetime.now(ZoneInfo("America/New_York")).date()
    never = read_never(args.never)
    args.cache.mkdir(parents=True, exist_ok=True)
    key = os.environ.get("FTC_API_KEY", "").strip()
    if not key:
        sys.exit("no API key: add FTC_API_KEY under Settings > Secrets and variables > Actions")

    window = [today - dt.timedelta(days=n) for n in range(1, WINDOW_DAYS + 1)]  # newest first
    for old in args.cache.glob("*.json"):
        if old.stem not in {str(day) for day in window}:
            old.unlink()
    api, loaded = Api(key), {}
    for day in window:
        try:
            loaded[day] = load_day(api, day, today, args.cache)
        except OutOfRequests:
            break
    # Days further back that earlier runs finished still count.
    for day in window:
        path = args.cache / f"{day}.json"
        if day not in loaded and path.exists():
            loaded[day] = Counter(json.loads(path.read_text())["counts"])

    # What this run cost, and how much of each day was usable (many complaints have no number).
    print(f"{api.used} requests made, {api.left} left for now; the key's hourly limit is {api.limit}.")
    for day in sorted(loaded, reverse=True)[:10]:
        read = json.loads((args.cache / f"{day}.json").read_text())["read"]
        print(f"{day}: {read:,} complaints read, {sum(loaded[day].values()):,} usable")
    print()

    complaints = {day: counts for day, counts in loaded.items() if counts}
    if not complaints:
        sys.exit(f"no complaints in the {len(loaded)} days loaded")
    newest = max(complaints)
    if (today - newest).days > MAX_STALE_DAYS:
        sys.exit(f"newest complaints are from {newest}; the FTC may have stopped or moved the data")

    numbers = select(tally(complaints, today), today, never=never)
    summary = "\n".join([
        "## Spam list", "",
        f"{len(numbers):,} numbers, from {sum(sum(c.values()) for c in complaints.values()):,} "
        f"complaints made {min(complaints)} to {newest}. {len(loaded)} of {WINDOW_DAYS} days loaded.", "",
        cutoff_table(complaints, today, never), "",
        f"Every cutoff also needs reports on {MIN_DAYS} or more days, one in the last {RECENT_DAYS} days.",
    ])
    print(summary)
    if args.summary:
        with args.summary.open("a") as file:
            file.write(summary + "\n")
    if len(loaded) < MIN_LOADED:
        print(f"Still loading: a list is published once {MIN_LOADED} days are in.")
        return
    if not LIST_SIZE[0] <= len(numbers) <= LIST_SIZE[1]:
        sys.exit(f"{len(numbers)} numbers is outside the expected range {LIST_SIZE}")
    args.out.write_text(render(numbers, newest))


if __name__ == "__main__":
    main()
