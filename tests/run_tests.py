"""Compile all Java sources, then run unit and network regression tests."""
import pathlib
import shutil
import subprocess
import tempfile
import test_redis

ROOT = pathlib.Path(__file__).resolve().parents[1]

def main():
    sources = sorted((ROOT / "src" / "main" / "java").glob("*.java"))
    with tempfile.TemporaryDirectory(prefix="redis-test-classes-") as directory:
        compiler = ["javac"] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
        subprocess.run(compiler + ["-encoding", "UTF-8", "-d", directory, *map(str, sources),
                       str(ROOT / "tests" / "RedisUnitTests.java")], check=True)
        subprocess.run(["java", "-cp", directory, "RedisUnitTests"], check=True)
        test_redis.CLASSES = directory
        test_redis.run()

if __name__ == "__main__":
    main()
