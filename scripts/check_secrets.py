"""Fail on tracked sensitive filenames or common literal secret formats; never print values."""
import pathlib, re, subprocess, sys
patterns = [
    rb"(?:xkeysib-|xsmtpsib-|sb_secret_)[A-Za-z0-9_-]{20,}",
    rb"\b\d{8,}:[A-Za-z0-9_-]{30,}\b",
    rb"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----",
    rb"postgres(?:ql)?://[^/\s'\"]+:[^@\s'\"]+@",
    rb"eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}",
]
bad = []
for name in subprocess.check_output(["git", "ls-files", "-z"]).decode().split("\0"):
    if not name:
        continue
    p = pathlib.Path(name)
    if (p.name.startswith(".env") and p.name != ".env.example") or p.suffix in (".pem", ".key", ".p12", ".pfx", ".env", ".jks", ".keystore") or ".vercel" in p.parts:
        bad.append((name, "sensitive filename"))
        continue
    if p.is_file() and p.stat().st_size < 2_000_000 and any(re.search(pattern, p.read_bytes()) for pattern in patterns):
        bad.append((name, "possible embedded secret"))
    if p.parts[0] == "frontend" and p.name == ".env.example":
        bad.append((name, "environment template inside deployed frontend"))
for name, reason in bad:
    print(f"{name}: {reason}")
print("Secret pattern check:", "FAILED" if bad else "OK")
sys.exit(bool(bad))
