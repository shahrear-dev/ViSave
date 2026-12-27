import hashlib
import tempfile
import unittest
from pathlib import Path
import release


class ReleaseTest(unittest.TestCase):
    def test_first_and_increasing(self):
        release.check_history(8, [])
        release.check_history(10, [{"tag_name": "visave-9"}])

    def test_stale_duplicate_or_unknown(self):
        for code, old in [(7, []), (8, ["visave-8"]), (9, ["visave-10"]), (10, ["v1"])]:
            with self.assertRaises(ValueError):
                release.check_history(code, [{"tag_name": t} for t in old])

    def test_only_matching_signed_release(self):
        signature = ("Verified using v2 scheme (APK Signature Scheme v2): true\n"
                     "Signer #1 certificate SHA-256 digest: " + release.CERT)
        badge = ("package: name='" + release.PACKAGE + "' versionCode='8' versionName='0.8'\n"
                 "native-code: 'arm64-v8a'")
        self.assertEqual((8, "0.8"), release.validate(signature, badge, release.ABIS[0]))
        for report, info in [(signature.replace(release.CERT, "f"*64), badge),
                             (signature.replace("true", "false"), badge),
                             (signature, badge.replace(release.PACKAGE, "wrong")),
                             (signature, badge + "\napplication-debuggable"),
                             (signature, badge.replace("arm64-v8a", "armeabi-v7a"))]:
            with self.assertRaises(ValueError):
                release.validate(report, info, release.ABIS[0])

    def test_metadata_uses_file_bytes_and_version(self):
        with tempfile.TemporaryDirectory() as temp:
            folder = Path(temp)
            for abi in release.ABIS:
                (folder / f"ViSave-{abi}.apk").write_bytes(abi.encode())
            versions = [(8, "0.8")] * 2
            result = release.manifest(folder, versions, ["Test"], False)
            self.assertFalse(result["mandatory"])
            self.assertTrue(release.manifest(folder, versions, ["Test"], True)["mandatory"])
            for abi in release.ABIS:
                asset = result["assets"][abi]
                self.assertEqual(hashlib.sha256(abi.encode()).hexdigest(), asset["sha256"])
                self.assertEqual(len(abi), asset["bytes"])
                self.assertEqual(release.BASE + "visave-8/ViSave-" + abi + ".apk", asset["downloadUrl"])
            with self.assertRaises(ValueError):
                release.manifest(folder, [(8, "0.8"), (9, "0.9")], ["Test"], False)
