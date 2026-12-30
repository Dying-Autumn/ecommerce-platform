"""Run the customer integration suite in a disposable MySQL 8.0 instance.

Never accepts a URL, an existing data directory, or existing DB credentials.
"""
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time


def binary(name):
    path = shutil.which(name)
    if not path:
        raise SystemExit(f"{name} not found on PATH")
    return path


def main():
    server = binary("mysqld")
    admin = binary("mysqladmin")
    maven = binary("mvn.cmd" if os.name == "nt" else "mvn")
    version = subprocess.check_output([server, "--no-defaults", "--version"], text=True)
    if "Ver 8.0." not in version:
        raise SystemExit("MySQL 8.0 required")
    print(version, flush=True)
    with tempfile.TemporaryDirectory(prefix="customer-mysql8-") as tmp:
        root = Path(tmp).resolve()
        data = root / "data"
        init = root / "init.sql"
        opts = root / "admin.cnf"
        prefix = "customerit" + secrets.token_hex(8)
        password = secrets.token_hex(24)
        secret = secrets.token_hex(24)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        # The initializer runs offline. Set fresh credentials before accepting connections.
        init.write_text(
            f"ALTER USER 'root'@'localhost' IDENTIFIED BY '{secret}';\n"
            f"CREATE USER 'carttest'@'127.0.0.1' IDENTIFIED BY '{password}';\n"
            f"GRANT ALL ON `{prefix}%`.* TO 'carttest'@'127.0.0.1';\n", encoding="ascii")
        opts.write_text(f"[client]\nuser=root\npassword={secret}\n", encoding="ascii")
        for f in (opts, init):
            f.chmod(0o600)
        base = [server, "--no-defaults", f"--datadir={data}", f"--tmpdir={root}",
                "--skip-log-bin", "--secure-file-priv=NULL", "--innodb-buffer-pool-size=32M"]
        subprocess.run(base + ["--initialize-insecure"], cwd=root, check=True, timeout=120)
        args = base + ["--bind-address=127.0.0.1", f"--port={port}", "--mysqlx=OFF",
                       f"--init-file={init}", f"--pid-file={root / 'instance.pid'}",
                       f"--log-error={root / 'server.err'}"]
        stop = [admin, f"--defaults-file={opts}", "--protocol=tcp", "--host=127.0.0.1",
                f"--port={port}", "--connect-timeout=2", "shutdown"]
        proc = subprocess.Popen(args, cwd=root)
        try:
            for _ in range(120):
                if proc.poll() is not None:
                    log = (root / "server.err").read_text(errors="replace")
                    raise RuntimeError(log.replace(password, "***").replace(secret, "***")[-1800:])
                # TCP can listen before MySQL finishes reading the startup file on Windows.
                probe = subprocess.run(stop[:-1] + ["status"], cwd=root, timeout=10,
                                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                if probe.returncode == 0:
                    break
                time.sleep(0.5)
            else:
                raise TimeoutError("MySQL startup timed out")
            env = dict(os.environ, CUSTOMER_IT_PORT=str(port), CUSTOMER_IT_PREFIX=prefix,
                       CUSTOMER_IT_PASSWORD=password)
            print(f"Isolated instance 127.0.0.1:{port}, PID {proc.pid}", flush=True)
            subprocess.run([maven, "-B", "-ntp", "-pl", "user-service", "-am",
                            "-Dtest=CustomerMySqlIT", "-Dsurefire.failIfNoSpecifiedTests=false", "test"],
                           cwd=Path(__file__).resolve().parents[3], env=env, check=True, timeout=300)
        finally:
            if proc.poll() is None:
                try:
                    subprocess.run(stop, cwd=root, timeout=30, check=True)
                    proc.wait(timeout=20)
                finally:
                    if proc.poll() is None:
                        proc.terminate()
                        proc.wait(timeout=20)
            print("Temporary MySQL instance stopped.", flush=True)


if __name__ == "__main__":
    main()
