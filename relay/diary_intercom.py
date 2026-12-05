"""Fetch the intercom feed for a diary date and write its independent input file."""
from __future__ import annotations

import argparse
import json
import os
import tempfile
from datetime import date, datetime, time, timedelta
from pathlib import Path
from urllib.parse import urlencode, urlsplit, urlunsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from zoneinfo import ZoneInfo

JST = ZoneInfo("Asia/Tokyo")


def bounds(day: date) -> tuple[datetime, datetime]:
    return (
        datetime.combine(day, time(3), JST),
        datetime.combine(day + timedelta(days=1), time(5), JST),
    )


def timestamp(value: str) -> datetime:
    parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if parsed.tzinfo is None:
        raise ValueError("missing time zone")
    return parsed.astimezone(JST)


def at_text(value: datetime) -> str:
    return value.isoformat(timespec="milliseconds")


def make_intervals(day: date, records: list[dict]) -> tuple[list[dict], list[dict]]:
    since, until = bounds(day)
    ordered = []
    loss_notices = {}
    for event in records:
        at = timestamp(event["at"])
        if not since <= at < until:
            continue
        if event["type"] == "dropped":
            loss_notices.setdefault(event["install_id"], []).append(
                (event["from_seq"], event["to_seq"])
            )
        if event.get("dup_of") is None and event["type"] not in {"test", "dropped"}:
            ordered.append((at, event))
    ordered.sort(key=lambda row: (row[0], row[1]["install_id"], row[1]["seq"]))

    intervals: list[dict] = []
    unknown: list[dict] = []
    start = None
    start_kind = None
    missing_since = None
    reason = None
    previous = None

    def close_link(at: datetime, kind: str) -> None:
        nonlocal start
        if start is None:
            return
        if start < at:
            intervals.append({
                "start": at_text(start), "end": at_text(at),
                "start_kind": start_kind, "end_kind": kind,
            })
        start = None

    def begin_unknown(at: datetime, why: str) -> None:
        nonlocal missing_since, reason
        close_link(at, "cut")
        if missing_since is None:
            missing_since, reason = at, why

    def end_unknown(at: datetime) -> None:
        nonlocal missing_since
        if missing_since is not None and missing_since < at:
            unknown.append({
                "start": at_text(missing_since), "end": at_text(at), "reason": reason,
            })
        missing_since = None

    for at, event in ordered:
        kind = event["type"]
        if previous is not None:
            previous_at, earlier = previous
            same_install = earlier["install_id"] == event["install_id"]
            earlier_boot, current_boot = earlier["boot_count"], event["boot_count"]
            if not same_install or (earlier_boot >= 0 and current_boot >= 0 and earlier_boot != current_boot):
                begin_unknown(previous_at, "reboot" if same_install else "install_changed")
            elif any(
                start_seq < event["seq"] and end_seq > earlier["seq"]
                for start_seq, end_seq in loss_notices.get(event["install_id"], ())
            ):
                begin_unknown(previous_at, "dropped")
        previous = (at, event)

        if kind in {"service_stopped", "permission_missing"}:
            begin_unknown(at, kind)
            continue
        if kind == "service_started":
            end_unknown(at)
            continue
        link_event = kind in {"connected", "disconnected", "snapshot", "adapter_off"}
        if reason in {"permission_missing", "dropped"} and link_event:
            end_unknown(at)
        if missing_since is not None:
            continue

        connected = kind == "connected" or (kind == "snapshot" and event["connected"] is True)
        disconnected = kind in {"disconnected", "adapter_off"} or (
            kind == "snapshot" and event["connected"] is False
        )
        if connected and start is None:
            start = at
            start_kind = "snapshot" if kind == "snapshot" else "event"
        elif disconnected:
            close_link(at, "snapshot" if kind == "snapshot" else "event")

    if start is not None:
        # A live session with no closing edge is known only up to the last observed state.
        assert previous is not None
        close_link(previous[0], "cut")
        begin_unknown(previous[0], "end_unobserved")
    end_unknown(until)
    return intervals, unknown


def mode_source(start: datetime, end: datetime, is_road: bool, feed: dict) -> str:
    """Return the diary input mode for a road segment using the overlap threshold."""
    if not is_road or feed.get("fetch_status") != "ok" or end <= start:
        return "estimate"
    half = (end - start) / 2

    def overlaps(rows: list[dict]) -> list[tuple[datetime, datetime]]:
        spans = [(max(start, timestamp(row["start"])), min(end, timestamp(row["end"]))) for row in rows]
        return sorted((left, right) for left, right in spans if left < right)

    unknown_duration = timedelta()
    cursor = start
    for left, right in overlaps(feed["unknown"]):
        if right > cursor:
            unknown_duration += right - max(left, cursor)
            cursor = right
    if unknown_duration >= half:
        return "estimate"
    if any(right - left >= half for left, right in overlaps(feed["intervals"])):
        return "intercom"
    return "estimate"


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def fetch(day: date, relay_url: str, key: str) -> list[dict]:
    parts = urlsplit(relay_url)
    if parts.scheme != "https" or not parts.hostname or parts.username or parts.password:
        raise ValueError("invalid relay URL")
    since, until = bounds(day)
    query = urlencode({"since": at_text(since), "until": at_text(until)})
    url = urlunsplit((parts.scheme, parts.netloc, "/intercom/events", query, ""))
    request = Request(url, headers={"X-Diary-Key": key, "Accept": "application/json"})
    with build_opener(NoRedirect()).open(request, timeout=10) as response:
        return json.load(response)["events"]


def write_input(day: date, inputs: Path) -> Path:
    relay = os.environ.get("INTERCOM_RELAY_URL")
    key = os.environ.get("DIARY_READ_KEY")
    payload = {
        "schema": "intercom-intervals/1",
        "date": day.isoformat(),
        "intervals": [],
        "unknown": [],
        "fetched_at": at_text(datetime.now(JST)),
        "fetch_status": "unconfigured",
    }
    if relay and key:
        try:
            payload["intervals"], payload["unknown"] = make_intervals(day, fetch(day, relay, key))
            payload["fetch_status"] = "ok"
        except (OSError, ValueError, KeyError, TypeError, OverflowError):
            payload["fetch_status"] = "unavailable"

    target = inputs / day.isoformat() / "intercom.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(
        mode="w", encoding="utf-8", dir=target.parent, delete=False
    ) as stream:
        temporary = Path(stream.name)
        try:
            json.dump(payload, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
            stream.flush()
            os.replace(temporary, target)
        finally:
            temporary.unlink(missing_ok=True)
    return target


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("date", type=date.fromisoformat)
    parser.add_argument("--inputs", type=Path, default=Path("inputs"))
    args = parser.parse_args()
    write_input(args.date, args.inputs)


if __name__ == "__main__":
    main()
