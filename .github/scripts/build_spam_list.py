#!/usr/bin/env python3
"""Builds a list of phone numbers that many people recently reported as unwanted callers.

The source is the Federal Trade Commission's public "Do Not Call" complaint data: one CSV per
weekday, https://www.ftc.gov/policy-notices/open-government/data-sets/do-not-call-data

Complaints aren't verified and scammers fake other people's numbers, so a number is listed only
if it was reported several times, on more than one day, and recently. Only the numbers are
published, never anything about the people who complained.

Downloaded files are kept in a cache folder, so each run only asks the FTC for new ones. If
something looks wrong (too few files, stale data, an odd list size) the script fails, so the
last good list stays published. Uses only Python's standard library.
"""
import argparse
import csv
import datetime as dt
import pathlib
import re
import sys
import time
import urllib.error
import urllib.request
from collections import Counter
from zoneinfo import ZoneInfo

URL = "https://www.ftc.gov/sites/default/files/DNC_Complaint_Numbers_{}.csv"
AGENT = "Dialtone-spam-list (+https://github.com/jawsh207/Dialtone)"

WINDOW_DAYS = 90    # complaints older than this are ignored
RECENT_DAYS = 30    # a number must have been reported at least once this recently
MIN_COMPLAINTS = 5  # see the cutoff table in the run's summary before changing
MIN_DAYS = 2        # on this many different days, so one burst isn't enough

# Outside these limits something has probably gone wrong with the data.
MIN_FILES = 20
MAX_STALE_DAYS = 7
LIST_SIZE = (100, 200_000)

CUTOFFS = (2, 3, 5, 10, 20)


def weekdays(today):
    """Weekdays in the window, oldest first. The FTC publishes no weekend files."""
    days = (today - dt.timedelta(days=n) for n in range(WINDOW_DAYS, -1, -1))
    return [d for d in days if d.weekday() < 5]


def download(day, folder):
    """Fetches one day's file unless cached. False if the FTC has none (holiday, or not out yet)."""
    path = folder / f"{day}.csv"
    if path.exists():
        return True
    for attempt in range(3):
        try:
            request = urllib.request.Request(URL.format(day), headers={"User-Agent": AGENT})
            with urllib.request.urlopen(request, timeout=60) as reply:
                data = reply.read()
            break
        except urllib.error.HTTPError as error:
            if error.code == 404:
                return False
            # A refusal (such as 403) is the FTC's answer: stop rather than keep asking.
            if error.code < 500 or attempt == 2:
                server = error.headers.get("Server", "unknown server")
                sys.exit(f"the FTC's site answered {error.code} {error.reason} for the {day} file ({server})")
        except (urllib.error.URLError, TimeoutError):
            if attempt == 2:
                raise
        time.sleep(10 * (attempt + 1))
    if data.lstrip()[:1] == b"<":
        raise ValueError(f"{day}: got a web page instead of a CSV")
    path.write_bytes(data)
    time.sleep(1)  # go easy on the FTC's site when filling an empty cache
    return True


def normalize(number):
    """Ten digits, or None if it can't be a real US/Canada number (many complaints have junk)."""
    digits = re.sub(r"\D", "", number or "")
    if len(digits) == 11 and digits[0] == "1":
        digits = digits[1:]
    # Area codes and exchanges start with 2-9, and no area code ends in 11 (411, 911...).
    if not re.fullmatch(r"[2-9]\d\d[2-9]\d{6}", digits) or digits[1:3] == "11":
        return None
    return digits


def read_numbers(lines):
    """The valid numbers in one CSV, one per complaint. Exact repeats of a row count once."""
    rows = csv.reader(lines)
    header = [name.strip().lower().replace("_", " ") for name in next(rows, [])]
    column = next((i for i, name in enumerate(header) if "phone" in name), None)
    if column is None:
        raise ValueError(f"no phone number column in {header}")
    unique = {tuple(row) for row in rows if len(row) > column}
    return [n for n in (normalize(row[column]) for row in unique) if n]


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
    wanted = weekdays(today)
    for old in args.cache.glob("*.csv"):
        if old.stem not in {str(d) for d in wanted}:
            old.unlink()

    complaints = {}
    for day in reversed(wanted):  # newest first, so a failure says whether current files work
        if download(day, args.cache):
            text = (args.cache / f"{day}.csv").read_text(encoding="utf-8-sig", errors="replace")
            complaints[day] = Counter(read_numbers(text.splitlines()))
    if len(complaints) < MIN_FILES:
        sys.exit(f"only {len(complaints)} daily files found; expected at least {MIN_FILES}")
    newest = max(complaints)
    if (today - newest).days > MAX_STALE_DAYS:
        sys.exit(f"newest file is from {newest}; the FTC may have stopped or moved the data")

    numbers = select(tally(complaints, today), today, never=never)
    summary = "\n".join([
        "## Spam list", "",
        f"{len(numbers):,} numbers, from {sum(sum(c.values()) for c in complaints.values()):,} "
        f"complaints in {len(complaints)} daily files ({min(complaints)} to {newest}).", "",
        cutoff_table(complaints, today, never), "",
        f"Every cutoff also needs reports on {MIN_DAYS} or more days, one in the last {RECENT_DAYS} days.",
    ])
    print(summary)
    if args.summary:
        with args.summary.open("a") as file:
            file.write(summary + "\n")
    if not LIST_SIZE[0] <= len(numbers) <= LIST_SIZE[1]:
        sys.exit(f"{len(numbers)} numbers is outside the expected range {LIST_SIZE}")
    args.out.write_text(render(numbers, newest))


if __name__ == "__main__":
    main()
