import importlib.util
import pathlib
import unittest
spec=importlib.util.spec_from_file_location("alignment",pathlib.Path(__file__).with_name("check-elf-alignment.py"))
mod=importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

class AlignmentTests(unittest.TestCase):
    def test_valid(self):
        for align in ("0x4000","0x10000","0x200000"):
            self.assertEqual(1,mod.verify("LOAD 0x0000 0x0000 0x0000 0x1000 0x1000 R E "+align))
    def test_invalid(self):
        for row in ("", "LOAD 0x0000 0x0000 0x0000 0x1000 0x1000 R E 0x1000",
                    "LOAD 0x0001 0x0000 0x0000 0x1000 0x1000 R E 0x4000",
                    "LOAD 0x0000 0x0000 0x0000 0x1000 0x1000 R E 0x6000"):
            with self.assertRaises(ValueError):
                mod.verify(row)
if __name__=="__main__":
    unittest.main()
