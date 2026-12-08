"""Bounded image-evidence validation; synthetic fixtures, no Quest actions."""
import json
from pathlib import Path
import sys
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
import capture_quest_images_4052 as tool

NAME = "eye-capture-b0-f360-c30-i0-xr.json"

def row(**extra):
    value = dict(schema=1, batch=0, frame=360, chain=30, imageIndex=0, role="xr",
                 phase="END_OF_EYE_BEFORE_RELEASE", imageFile=NAME[:-5]+".ppm",
                 driverWidth=2, driverHeight=1, readRequested=True, readBufferChanged=True,
                 menuOrGameVisibilityVerified=False, glErrorConsumed=False,
                 pid=200, renderTid=201, clock="CLOCK_BOOTTIME", monotonicMs=100,
                 clockValid=True)
    value.update(extra)
    return value

class CollectionTest(unittest.TestCase):
    def test_only_bounded_native_names_are_selected(self):
        self.assertEqual([NAME], tool.selected_names("runtime.log\n"+NAME+"\n"))
        for names in ["eye-capture-../../account.json", "\n".join([NAME]*25), NAME+"\n"+NAME]:
            with self.assertRaises(ValueError): tool.selected_names(names)

    def test_metadata_must_match_exact_frame_chain_index_and_role(self):
        self.assertEqual(360, tool.metadata(NAME, json.dumps(row()).encode())["frame"])
        for change in [dict(chain=31), dict(frame=361), dict(role="scene"), dict(imageIndex=1),
                       dict(imageFile="../account.json"), dict(menuOrGameVisibilityVerified=True),
                       dict(glErrorConsumed=True), dict(phase="BEFORE_POSTPROCESS_DRAW")]:
            with self.assertRaises(ValueError): tool.metadata(NAME, json.dumps(row(**change)).encode())
        with self.assertRaises(ValueError): tool.metadata(NAME,json.dumps(row(pid=199)).encode(),200,90)
        with self.assertRaises(ValueError): tool.metadata(NAME,json.dumps(row()).encode(),200,110)
        with self.assertRaises(ValueError): tool.metadata(NAME,json.dumps(row(clock="wall")).encode())

    def test_ppm_requires_exact_dimensions_length_and_actual_read(self):
        data=b"P6\n2 1\n255\n"+bytes([1,2,3,4,5,6])
        self.assertEqual(2, tool.ppm(data,row())["width"])
        for bad in [data[:-1], data+b"x", b"P6\n99999 99999\n255\n"]:
            with self.assertRaises(ValueError): tool.ppm(bad,row())
        with self.assertRaises(ValueError): tool.ppm(data,row(driverWidth=3))
        with self.assertRaises(ValueError): tool.ppm(data,row(readRequested=False))
        with self.assertRaises(ValueError): tool.ppm(data,row(readBufferChanged=False))

    def test_black_image_remains_a_read_request_not_gl_success(self):
        data=b"P6\n2 1\n255\n"+bytes(6)
        self.assertEqual("NOT_CHECKED",tool.ppm(data,row())["readbackSuccessByGlError"])

if __name__ == "__main__": unittest.main()
