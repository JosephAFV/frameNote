import time
import unittest

from app.formats import detect_format
from app.signer import MediaUrlSigner


class FormatsAndSignerTest(unittest.TestCase):
    def test_detect_mp4(self):
        fmt = detect_format(b"\x00\x00\x00\x18ftypisom\x00\x00\x02\x00")
        self.assertIsNotNone(fmt)
        self.assertEqual(fmt["code"], "MP4")

    def test_detect_mov(self):
        fmt = detect_format(b"\x00\x00\x00\x14ftypqt  \x20\x05\x03\x00")
        self.assertIsNotNone(fmt)
        self.assertEqual(fmt["code"], "MOV")

    def test_detect_webm_and_mkv(self):
        webm = detect_format(b"\x1a\x45\xdf\xa3\x01\x00\x00\x00webm\x00\x00")
        mkv = detect_format(b"\x1a\x45\xdf\xa3\x01\x00\x00\x00matroska\x00")
        self.assertEqual(webm["code"], "WEBM")
        self.assertEqual(mkv["code"], "MKV")

    def test_detect_avi_and_invalid(self):
        avi = detect_format(b"RIFF\x24\x00\x00\x00AVI \x00\x00")
        self.assertEqual(avi["code"], "AVI")
        self.assertIsNone(detect_format(b"NOT_A_VIDEO_HEADER"))

    def test_hmac_signer_valid_and_expired(self):
        signer = MediaUrlSigner("secret-token-123")
        future = int(time.time()) + 300
        sig = signer.sign("ver-1", future)
        self.assertTrue(signer.verify("ver-1", future, sig))
        self.assertFalse(signer.verify("ver-1", future, "bad-sig"))
        self.assertFalse(signer.verify("ver-1", int(time.time()) - 10, sig))


if __name__ == "__main__":
    unittest.main()
