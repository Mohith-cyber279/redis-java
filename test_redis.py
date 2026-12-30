"""Local smoke/regression tests. Requires Python 3 and Java 21 on PATH."""
import concurrent.futures
import pathlib
import socket
import subprocess
import tempfile
import time
import sys

ROOT = pathlib.Path(__file__).resolve().parent
SOURCE = ROOT / "src" / "main" / "java" / "Main.java"
if not SOURCE.is_file():
    SOURCE = ROOT / "Main.java"

class RedisError(Exception):
    pass

def encode(*args):
    values = [str(a).encode("utf-8") for a in args]
    return b"*%d\r\n" % len(values) + b"".join(
        b"$%d\r\n" % len(v) + v + b"\r\n" for v in values
    )

def read_resp(f):
    line = f.readline()
    if not line.endswith(b"\r\n"):
        raise EOFError("Incomplete RESP response: %r" % line)
    kind, value = line[:1], line[1:-2]
    if kind == b"+":
        return value.decode()
    if kind == b"-":
        return RedisError(value.decode())
    if kind == b":":
        return int(value)
    if kind == b"$":
        n = int(value)
        if n == -1:
            return None
        result = f.read(n)
        assert f.read(2) == b"\r\n"
        return result.decode("utf-8")
    if kind == b"*":
        n = int(value)
        return None if n == -1 else [read_resp(f) for _ in range(n)]
    raise AssertionError(line)

class Client:
    def __init__(self, port):
        self.s = socket.create_connection(("127.0.0.1", port), timeout=5)
        self.f = self.s.makefile("rb")
    def __enter__(self):
        return self
    def __exit__(self, *_):
        self.f.close()
        self.s.close()
    def cmd(self, *args):
        self.s.sendall(encode(*args))
        return read_resp(self.f)

def expect(actual, expected):
    assert actual == expected, (actual, expected)

def error(actual, prefix):
    assert isinstance(actual, RedisError) and str(actual).startswith(prefix), actual

def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]

def wait_for(check, duration=20):
    end = time.monotonic() + duration
    while time.monotonic() < end:
        try:
            if check():
                return
        except (OSError, EOFError):
            pass
        time.sleep(.05)
    raise AssertionError("Timed out waiting for server or replication")

def start(port, directory, *extra):
    log = open(directory / f"server-{port}.log", "ab")
    proc = subprocess.Popen(
        ["java", str(SOURCE), "--port", str(port), "--dir", str(directory),
         "--dbfilename", "dump.rdb", *extra],
        stdout=log, stderr=subprocess.STDOUT
    )
    log.close()
    def ready():
        if proc.poll() is not None:
            raise RuntimeError((directory / f"server-{port}.log").read_text())
        with Client(port) as c:
            return c.cmd("PING") == "PONG"
    try:
        wait_for(ready, 30)
    except BaseException:
        stop(proc)
        raise
    return proc

def stop(proc):
    if proc is None or proc.poll() is not None:
        return
    proc.terminate()
    try:
        proc.wait(timeout=5)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait()

def passed(text):
    print("PASS:", text, flush=True)

def run():
    processes = []
    with tempfile.TemporaryDirectory(prefix="redis-java-tests-") as tmp:
        root = pathlib.Path(tmp)
        primary_dir = root / "primary"
        replica_dir = root / "replica"
        primary_dir.mkdir()
        replica_dir.mkdir()
        primary, replica = free_port(), free_port()
        while primary == replica:
            replica = free_port()
        try:
            p = start(primary, primary_dir)
            processes.append(p)
            with Client(primary) as c, Client(primary) as second:
                expect(c.cmd("PING"), "PONG")
                expect(c.cmd("PING", "hello"), "hello")
                expect(c.cmd("ECHO", "hello\r\n世界"), "hello\r\n世界")
                request = encode("ECHO", "fragmented")
                c.s.sendall(request[:7])
                time.sleep(.05)
                c.s.sendall(request[7:] + encode("PING"))
                expect(read_resp(c.f), "fragmented")
                expect(read_resp(c.f), "PONG")
                expect(second.cmd("PING"), "PONG")
                error(c.cmd("PING", "1", "2"), "ERR")
                passed("RESP, UTF-8, fragmented requests, pipelining, multiple clients")
                with socket.create_connection(("127.0.0.1", primary), timeout=5) as bad:
                    bad.sendall(b"*abc\r\n")
                    expect(bad.recv(1), b"")
                expect(c.cmd("PING"), "PONG")
                passed("Malformed request isolation")

                expect(c.cmd("GET", "absent"), None)
                expect(c.cmd("SET", "name", "Mohith"), "OK")
                expect(second.cmd("GET", "name"), "Mohith")
                expect(c.cmd("SET", "temporary", "yes", "PX", 120), "OK")
                wait_for(lambda: c.cmd("GET", "temporary") is None)
                error(c.cmd("SET", "name", "bad", "PX", 0), "ERR")
                expect(c.cmd("GET", "name"), "Mohith")
                passed("Shared strings, missing keys, expiry and validation")

                expect(c.cmd("RPUSH", "orders", "B", "C"), 2)
                expect(c.cmd("LPUSH", "orders", "A"), 3)
                expect(c.cmd("LRANGE", "orders", 0, -1), ["A", "B", "C"])
                expect(c.cmd("LRANGE", "orders", -2, -1), ["B", "C"])
                expect(c.cmd("LLEN", "orders"), 3)
                expect(c.cmd("LPOP", "orders", 2), ["A", "B"])
                expect(c.cmd("LPOP", "orders"), "C")
                expect(c.cmd("LLEN", "orders"), 0)
                expect(c.cmd("LPOP", "orders", 2), None)
                error(c.cmd("LPUSH", "name", "bad"), "WRONGTYPE")
                expect(c.cmd("RPUSH", "persist-list", "x", "y"), 2)
                passed("Lists, negative range, counted pop, wrong-type protection")

                expect(c.cmd("MULTI"), "OK")
                expect(c.cmd("SET", "tx", "pending"), "QUEUED")
                expect(second.cmd("GET", "tx"), None)
                expect(c.cmd("DISCARD"), "OK")
                expect(second.cmd("GET", "tx"), None)
                expect(c.cmd("MULTI"), "OK")
                expect(c.cmd("SET", "tx", "committed"), "QUEUED")
                expect(c.cmd("GET", "tx"), "QUEUED")
                expect(c.cmd("EXEC"), ["OK", "committed"])
                expect(c.cmd("MULTI"), "OK")
                expect(c.cmd("SET", "abort", "bad"), "QUEUED")
                error(c.cmd("GET"), "ERR")
                error(c.cmd("EXEC"), "EXECABORT")
                expect(c.cmd("GET", "abort"), None)
                expect(c.cmd("MULTI"), "OK")
                expect(c.cmd("EXEC"), [])
                error(c.cmd("EXEC"), "ERR")
                passed("Transactions, deferred execution, DISCARD, EXECABORT and empty EXEC")

                def worker(i):
                    with Client(primary) as w:
                        for j in range(30):
                            w.cmd("RPUSH", "concurrent-list", f"{i}:{j}")
                with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
                    list(pool.map(worker, range(6)))
                expect(c.cmd("LLEN", "concurrent-list"), 180)
                expect(len(set(c.cmd("LRANGE", "concurrent-list", 0, -1))), 180)
                passed("Concurrent list writers (180 distinct values)")

                for n in (0, 63, 64, 300, 16383, 16384, 70000):
                    expect(c.cmd("SET", f"length-{n}", "z"*n), "OK")
                expect(c.cmd("SET", "unicode", "hello क्यूटी 世界"), "OK")
                expect(c.cmd("SET", "restart-expired", "gone", "PX", 500), "OK")
                expect(c.cmd("SET", "restart-live", "here", "PX", 60000), "OK")
                expect(c.cmd("SAVE"), "OK")
                expect((primary_dir / "dump.rdb").read_bytes()[:9], b"REDIS0009")
                expect(c.cmd("CONFIG", "GET", "dbfilename"), ["dbfilename", "dump.rdb"])
                assert "name" in c.cmd("KEYS", "*")
                passed("RDB writing, size boundaries, configuration and key enumeration")

            stop(p)
            time.sleep(.6)
            p = start(primary, primary_dir)
            processes.append(p)
            with Client(primary) as c:
                expect(c.cmd("GET", "name"), "Mohith")
                expect(c.cmd("GET", "tx"), "committed")
                expect(c.cmd("LRANGE", "persist-list", 0, -1), ["x", "y"])
                expect(c.cmd("GET", "unicode"), "hello क्यूटी 世界")
                expect(c.cmd("GET", "restart-expired"), None)
                expect(c.cmd("GET", "restart-live"), "here")
                for n in (0, 63, 64, 300, 16383, 16384, 70000):
                    expect(c.cmd("GET", f"length-{n}"), "z"*n)
                passed("Restart restores strings, lists, length boundaries and live expiry")
                r = start(replica, replica_dir, "--replicaof", f"127.0.0.1 {primary}")
                processes.append(r)
                with Client(replica) as rc:
                    wait_for(lambda: rc.cmd("GET", "name") == "Mohith")
                    assert "role:slave" in rc.cmd("INFO", "replication")
                    expect(rc.cmd("LRANGE", "persist-list", 0, -1), ["x", "y"])
                    error(rc.cmd("SET", "illegal", "write"), "READONLY")
                    expect(c.cmd("GET", "illegal"), None)
                    passed("Replica handshake, full snapshot synchronization, read-only clients")
                    expect(c.cmd("SET", "live-update", "new"), "OK")
                    expect(c.cmd("RPUSH", "persist-list", "z"), 3)
                    expect(c.cmd("LPOP", "persist-list"), "x")
                    wait_for(lambda: rc.cmd("GET", "live-update") == "new")
                    wait_for(lambda: rc.cmd("LRANGE", "persist-list", 0, -1) == ["y", "z"])
                    expect(c.cmd("MULTI"), "OK")
                    expect(c.cmd("SET", "rtx", "one"), "QUEUED")
                    expect(c.cmd("SET", "rtx", "two"), "QUEUED")
                    expect(c.cmd("EXEC"), ["OK", "OK"])
                    wait_for(lambda: rc.cmd("GET", "rtx") == "two")
                    expect(c.cmd("SET", "replica-expiry", "yes", "PX", 1200), "OK")
                    wait_for(lambda: rc.cmd("GET", "replica-expiry") == "yes")
                    wait_for(lambda: c.cmd("GET", "replica-expiry") is None)
                    wait_for(lambda: rc.cmd("GET", "replica-expiry") is None)
                    passed("String/list command propagation, transactions and expiry")
            print("All local regression groups passed.")
        except BaseException:
            for d in (primary_dir, replica_dir):
                for log in d.glob("*.log"):
                    print(log.name, log.read_text()[-3500:], file=sys.stderr)
            raise
        finally:
            for proc in reversed(processes):
                stop(proc)

if __name__ == "__main__":
    run()
