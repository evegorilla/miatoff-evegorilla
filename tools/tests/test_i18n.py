"""The Korean builder localisation: lookup, fallback, dynamic strings, coverage of the tweak list.

SPDX-License-Identifier: GPL-3.0-or-later
"""
import os
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import i18n  # noqa: E402
import stickflow  # noqa: E402


class Korean(unittest.TestCase):
    def setUp(self):
        i18n.set_language("ko")

    def tearDown(self):
        i18n.set_language("en")

    def test_exact_and_prefix(self):
        self.assertEqual(i18n.t("Prepare USB"), "USB 준비")
        self.assertEqual(i18n.t("✓  USB ready"), "✓  USB 준비 완료")
        self.assertEqual(i18n.t("•  Start the engine and wait for the home screen."),
                         "•  시동을 걸고 홈 화면이 나올 때까지 기다리세요.")

    def test_unknown_falls_back_to_english(self):
        self.assertEqual(i18n.t("Some future string"), "Some future string")
        self.assertEqual(i18n.t(""), "")

    def test_dynamic_strings(self):
        self.assertIn("E:\\", i18n.t("Write the read-only check to the USB stick E:\\?"))
        self.assertEqual(i18n.t("3 of 5 pages chosen. Your choice is saved on this computer."),
                         "페이지 5개 중 3개 선택됨. 선택 사항이 이 컴퓨터에 저장됩니다.")
        self.assertTrue(i18n.t(stickflow.car_line(None)).startswith("차량: 기본 ND1 1.5"))

    def test_tweak_list_is_translated(self):
        for category, items in stickflow.COMPONENTS:
            self.assertNotEqual(i18n.t(category), category)
            for _key, title, description, install_label, remove_label in items:
                for text in (title, description, install_label, remove_label):
                    if text in ("SiriusXM", "Pandora", "Stitcher", "Aha", "Meters"):
                        continue  # proper nouns stay as they are
                    self.assertNotEqual(i18n.t(text), text, text)

    def test_english_is_untouched(self):
        i18n.set_language("en")
        self.assertEqual(i18n.t("Prepare USB"), "Prepare USB")

    def test_env_selects_korean(self):
        i18n._language = None
        os.environ["MIATOFF_LANG"] = "ko"
        try:
            self.assertEqual(i18n.language(), "ko")
        finally:
            del os.environ["MIATOFF_LANG"]
            i18n._language = None


if __name__ == "__main__":
    unittest.main()
