"""Prepare isolated test certificates/configuration. Never reads Azure/Supabase credentials."""
import importlib.util
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent
STATE = ROOT / ".state"
PASSWORD = "1" * 64  # Public test-only credential; not usable outside this fixture.

def run(*args):
    subprocess.run(args, check=True, capture_output=True)

def main():
    (STATE / "tls").mkdir(parents=True, exist_ok=True)
    store = STATE / "tls" / "broker.p12"
    trust = STATE / "trust.p12"
    certificate = STATE / "fixture.crt"
    if not store.exists():
        run("keytool", "-genkeypair", "-alias", "fixture", "-keyalg", "RSA", "-keysize", "2048",
            "-dname", "CN=localhost", "-ext", "SAN=dns:localhost,dns:broker", "-validity", "365",
            "-keystore", str(store), "-storetype", "PKCS12", "-storepass", PASSWORD, "-keypass", PASSWORD)
    run("keytool", "-exportcert", "-rfc", "-alias", "fixture", "-keystore", str(store),
        "-storepass", PASSWORD, "-file", str(certificate))
    if not trust.exists():
        run("keytool", "-importcert", "-noprompt", "-alias", "fixture", "-file", str(certificate),
            "-keystore", str(trust), "-storetype", "PKCS12", "-storepass", PASSWORD)
    broker = ROOT.parent.parent / "lifeline-broker"
    xml = STATE / "broker.xml"
    shutil.copyfile(broker / "instance" / "etc" / "broker.xml", xml)
    env = STATE / "fixture.env"
    env.write_text("BROKER_KEYSTORE_PASSWORD=" + PASSWORD + "\n", encoding="utf-8")
    spec = importlib.util.spec_from_file_location("broker_config", broker / "azure" / "configure-broker.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.configure(xml, env)
    print("Prepared isolated PostgreSQL/Artemis TLS fixture. No production resources were changed.")

if __name__ == "__main__":
    main()
