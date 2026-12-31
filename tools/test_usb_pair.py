import unittest
from unittest.mock import patch

import usb_pair

ORIGIN = "https://clock.example.test:8445"
TOKENS = "x_" + "A" * 41 + " " + "B" * 42 + "-"
LINE = ORIGIN + " " + TOKENS


class Transfer(unittest.TestCase):
    def test_accepts_complete_line(self):
        self.assertEqual(usb_pair.configuration(LINE), LINE)

    def test_raw_record_requires_local_origin(self):
        record = "tablet " + TOKENS
        with self.assertRaises(ValueError):
            usb_pair.configuration(record)
        self.assertEqual(usb_pair.configuration(record, ORIGIN), LINE)

    def test_rejects_invalid_origin_or_tokens(self):
        for line in ("http://host " + TOKENS, "https://host/path " + TOKENS,
                     "https://host:99999 " + TOKENS, "https://host%s " + TOKENS,
                     LINE + ";", ORIGIN + " short short", LINE + " extra"):
            with self.subTest(line=line), self.assertRaises(ValueError):
                usb_pair.configuration(line)

    @patch("usb_pair.tablet")
    def test_send_as_stdin(self, tablet):
        usb_pair.type_over_usb(LINE)
        command, data = tablet.call_args.args
        self.assertNotIn(TOKENS.split()[0], command)
        self.assertEqual(data, LINE.replace(" ", "%s") + "\n")

    @patch("usb_pair.tablet")
    def test_each_supported_tablet_requires_the_clock(self, tablet):
        for model in ("SM-T865", "TB330FU"):
            with self.subTest(model=model):
                tablet.side_effect = [model, "other app"]
                with self.assertRaises(SystemExit):
                    usb_pair.ensure_clock_focused()
                tablet.side_effect = [model, "mCurrentFocus=Window{123 u0 clock.probe/clock.probe.ClockActivity}"]
                usb_pair.ensure_clock_focused()

    @patch("usb_pair.tablet")
    def test_wrong_device_or_app_blocks_transfer(self, tablet):
        for replies in (["another model"], ["SM-T865", "other app"]):
            tablet.side_effect = replies
            with self.assertRaises(SystemExit):
                usb_pair.ensure_clock_focused()
