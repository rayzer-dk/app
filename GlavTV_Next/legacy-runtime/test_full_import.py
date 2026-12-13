import hashlib
import pathlib
import tempfile
import unittest
import zipfile
from unittest.mock import patch
from full_import import PREFIX, source_path, import_full

class FullImportTests(unittest.TestCase):
    def test_allowed_and_private_paths(self):
        allowed={"demo","kinovod"}
        self.assertEqual(source_path(PREFIX+"services/demo/demoService.inc",allowed),"services/demo/demoService.inc")
        self.assertEqual(source_path(PREFIX+"services/kinovod/KinovodService.inc",allowed),"services/kinovod/kinovodService.inc")
        for path in (PREFIX+"services/other/otherService.inc",PREFIX+"services/demo/../../index.php",PREFIX+"services/demo/config.ini",PREFIX+"update.zip","GlavTV_FULL/www/GlavTV-cfg/auth.ini"):
            self.assertIsNone(source_path(path,allowed))

    def test_import_never_approves_or_copies_private_config(self):
        with tempfile.TemporaryDirectory() as work:
            root=pathlib.Path(work)
            archive=root/"fixture.zip"
            with zipfile.ZipFile(archive,"w") as z:
                for name in ("index.php","invoker.inc","interfaces/channel.inc","services/demo/demoService.inc","services/other/otherService.inc"):
                    z.writestr(PREFIX+name,"fixture")
                z.writestr(PREFIX+"platform.ini","useLocalPath = 1\n")
                z.writestr("GlavTV_FULL/www/GlavTV-cfg/auth.ini","secret fixture")
            target=root/"private"
            with patch("full_import.ARCHIVE_SHA256",hashlib.sha256(archive.read_bytes()).hexdigest()):
                report=import_full(archive,target,{"demo","missing"})
                self.assertEqual(report["imported"],["demo"])
                self.assertEqual(report["missing"],["missing"])
                self.assertEqual(report["catalogues_verified"],0)
                self.assertEqual((target/"approved-services.json").read_text(),"[]\n")
                self.assertFalse((target/"www/GlavTV-cfg/auth.ini").exists())
                self.assertFalse((target/"www/GlavTV/services/other").exists())
                self.assertIn("useLocalPath = 0",(target/"www/GlavTV/platform.ini").read_text())
                with self.assertRaises(ValueError):
                    import_full(archive,target,{"demo"})
            with self.assertRaises(ValueError):
                import_full(archive,root/"bad",{"demo"})

if __name__=="__main__":
    unittest.main()
