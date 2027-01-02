"""Compatibility entry point for the organized test suite."""
import pathlib
import runpy
import sys

tests = pathlib.Path(__file__).resolve().parent / "tests"
sys.path.insert(0, str(tests))
runpy.run_path(str(tests / "run_tests.py"), run_name="__main__")
