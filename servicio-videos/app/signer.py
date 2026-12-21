import base64
import hashlib
import hmac
import time


class MediaUrlSigner:
    """Firma temporal HMAC-SHA256 para enlaces de reproducción /api/media/{versionId}."""

    def __init__(self, secret: str) -> None:
        self._secret = secret.encode("utf-8")

    def sign(self, version_id: str, expires_epoch_sec: int) -> str:
        msg = f"{version_id}:{expires_epoch_sec}".encode("utf-8")
        digest = hmac.new(self._secret, msg, hashlib.sha256).digest()
        return base64.urlsafe_b64encode(digest).rstrip(b"=").decode("ascii")

    def verify(self, version_id: str, expires_epoch_sec: int, signature: str) -> bool:
        if not signature or expires_epoch_sec < int(time.time()):
            return False
        expected = self.sign(version_id, expires_epoch_sec)
        return hmac.compare_digest(expected, signature)
