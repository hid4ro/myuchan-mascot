import json
import os
import tempfile
import unittest
from datetime import date
from pathlib import Path
from unittest.mock import patch

from diary_intercom import make_intervals, mode_source, timestamp, write_input

DAY = date(2026, 12, 6)


def event(seq, when, kind, **fields):
    return {
        "seq": seq, "install_id": "abc", "type": kind,
        "at": f"2026-12-06T{when}:00+09:00", "boot_count": 1,
        "connected": None, "dup_of": None,
        **fields,
    }


class DiaryIntercomTest(unittest.TestCase):
    def test_duplicate_snapshot_and_road_overlap(self):
        rows = [
            event(1, "10:00", "connected"),
            event(2, "10:01", "connected", dup_of=1),
            event(3, "10:45", "snapshot", connected=False),
        ]
        intervals, unknown = make_intervals(DAY, rows)
        self.assertEqual(unknown, [])
        self.assertEqual(len(intervals), 1)
        self.assertEqual(intervals[0]["end_kind"], "snapshot")
        self.assertEqual(timestamp(intervals[0]["start"]), timestamp(rows[0]["at"]))
        feed = {"fetch_status": "ok", "intervals": intervals, "unknown": unknown}
        start = timestamp("2026-12-06T09:55:00+09:00")
        end = timestamp("2026-12-06T11:05:00+09:00")
        self.assertEqual(mode_source(start, end, True, feed), "intercom")
        self.assertEqual(mode_source(start, end, False, feed), "estimate")
        feed["unknown"] = [{"start": rows[0]["at"], "end": rows[2]["at"]}]
        self.assertEqual(mode_source(start, end, True, feed), "estimate")

    def test_service_stop_cuts_link_and_manifest_is_unknown(self):
        rows = [
            event(1, "10:00", "connected"),
            event(2, "10:15", "service_stopped"),
            event(3, "10:30", "disconnected"),
            event(4, "10:45", "service_started"),
            event(5, "10:46", "snapshot", connected=False),
        ]
        intervals, unknown = make_intervals(DAY, rows)
        self.assertEqual(intervals[0]["end_kind"], "cut")
        self.assertEqual(unknown[0]["reason"], "service_stopped")
        self.assertEqual(timestamp(unknown[0]["end"]), timestamp(rows[3]["at"]))

    def test_reboot_and_dropped_ranges_cut_the_link(self):
        rows = [
            event(1, "10:00", "connected"),
            event(4, "10:20", "snapshot", connected=True),
            event(5, "10:25", "dropped", from_seq=2, to_seq=3),
            event(6, "10:35", "snapshot", connected=True),
            event(7, "10:46", "service_started", boot_count=2),
            event(8, "10:50", "snapshot", boot_count=2, connected=False),
        ]
        intervals, unknown = make_intervals(DAY, rows)
        self.assertEqual(intervals[0]["end_kind"], "cut")
        self.assertEqual([span["reason"] for span in unknown], ["dropped", "reboot"])

    def test_unavailable_relay_still_writes_diary_input(self):
        with tempfile.TemporaryDirectory() as directory, patch.dict(
            os.environ, {"INTERCOM_RELAY_URL": "https://example.invalid", "DIARY_READ_KEY": "test"}
        ), patch("diary_intercom.fetch", side_effect=OSError("offline")):
            result = write_input(DAY, Path(directory))
            data = json.loads(result.read_text())
        self.assertEqual(data["fetch_status"], "unavailable")
        self.assertEqual(data["intervals"], [])


if __name__ == "__main__":
    unittest.main()
