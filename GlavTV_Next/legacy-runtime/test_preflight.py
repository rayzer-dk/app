import json
import pathlib
import tempfile
import unittest
from preflight import inspect, FRAMEWORK

class PreflightTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = pathlib.Path(self.temp.name)
        for path in ("index.php","invoker.inc","interfaces/channel.inc","interfaces/item.inc","coretools/xml.inc","platform.ini"):
            self.write("www/GlavTV/"+path)
        self.write("approved-services.json","[]")
    def tearDown(self):
        self.temp.cleanup()
    def write(self,path,body="fixture"):
        p=self.root/path
        p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text(body,encoding="utf-8")
    def complete(self):
        for name in FRAMEWORK:self.write("www/GlavTV/providers/classes/"+name)
        self.write("www/GlavTV-cfg/config.ini","SECRET_FIXTURE")
        self.write("www/GlavTV/services/demo/demoService.inc")
        self.write("approved-services.json",json.dumps([{"id":"demo","start":"catalog","methods":["catalog"],"parameters":["page"]}]))
    def test_base_core_is_not_ready(self):
        p=inspect(self.root)
        self.assertTrue(p["core_present"])
        self.assertEqual(len(p["missing_framework"]),7)
        self.assertFalse(p["structural_ready"])
    def test_complete_fixture_is_only_structural(self):
        self.complete()
        p=inspect(self.root)
        self.assertTrue(p["structural_ready"])
        self.assertFalse(p["live_catalogue_verified"])
        self.assertFalse(p["native_android_runtime_verified"])
        self.assertNotIn("SECRET_FIXTURE",json.dumps(p))
    def test_missing_shared_dependency_blocks(self):
        self.complete()
        (self.root/"www/GlavTV/providers/classes/movieHandler.inc").unlink()
        self.assertFalse(inspect(self.root)["structural_ready"])
    def test_invalid_method_blocks(self):
        self.complete()
        self.write("approved-services.json",json.dumps([{"id":"demo","start":"update","methods":["update"]}]))
        self.assertFalse(inspect(self.root)["structural_ready"])
    def test_empty_file_blocks(self):
        self.complete()
        self.write("www/GlavTV/services/demo/demoService.inc","")
        self.assertFalse(inspect(self.root)["structural_ready"])
    def test_symlink_outside_tree_blocks(self):
        self.complete()
        with tempfile.TemporaryDirectory() as external:
            target=pathlib.Path(external)/"outside.inc"
            target.write_text("fixture")
            p=self.root/"www/GlavTV/services/demo/demoService.inc"
            p.unlink()
            p.symlink_to(target)
            self.assertFalse(inspect(self.root)["structural_ready"])

if __name__=="__main__":
    unittest.main()
