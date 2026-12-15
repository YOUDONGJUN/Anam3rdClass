"""
아이폰 앱스토어 서명 준비 — Mac 없이 윈도우에서 한 번 돌린다 (docs/ios-release.md)

App Store Connect API 키로 아래를 만든다:
  1. 번들 ID kr.anam3.app 등록 (없으면) + 푸시 알림 · Apple 로그인 · 연결된 도메인(유니버설 링크) 기능 켜기
  2. 배포 인증서 (Apple Distribution) — 개인 키는 이 PC 에서 만든다
  3. App Store 프로비저닝 프로파일
결과는 --out 폴더에 저장하고, --set-github-secrets 를 주면 GitHub 저장소 Secrets 7개도 넣는다.

  python -m pip install cryptography
  python frontend/ios/signing-setup.py --key-id XXXXXXXXXX --issuer-id xxxxxxxx-... --p8 C:/Users/me/anam3-keys/AuthKey_XXXXXXXXXX.p8

인증서·프로파일은 1년마다 만료된다 → 만료되면 --force 로 다시 돌린다.
기능만 새로 켰을 때는 --profile-only: 있는 배포 인증서(--out 의 dist.cer)로 프로파일만 다시 만들고,
--set-github-secrets 를 주면 IOS_PROFILE 만 바꾼다.
"""

import argparse
import base64
import datetime as dt
import json
import secrets
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec, rsa
from cryptography.hazmat.primitives.asymmetric.utils import decode_dss_signature
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

BUNDLE_ID = "kr.anam3.app"
API = "https://api.appstoreconnect.apple.com/v1"


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def make_token(key_id: str, issuer_id: str, p8: Path) -> str:
    key = serialization.load_pem_private_key(p8.read_bytes(), password=None)
    header = {"alg": "ES256", "kid": key_id, "typ": "JWT"}
    now = int(time.time())
    payload = {"iss": issuer_id, "iat": now, "exp": now + 15 * 60, "aud": "appstoreconnect-v1"}
    signing_input = f"{b64url(json.dumps(header).encode())}.{b64url(json.dumps(payload).encode())}"
    r, s = decode_dss_signature(key.sign(signing_input.encode(), ec.ECDSA(hashes.SHA256())))
    return f"{signing_input}.{b64url(r.to_bytes(32, 'big') + s.to_bytes(32, 'big'))}"


class Api:
    def __init__(self, token: str):
        self.token = token

    def call(self, method: str, path: str, body: dict | None = None) -> dict:
        req = urllib.request.Request(
            API + path,
            method=method,
            data=json.dumps(body).encode() if body else None,
            headers={"Authorization": f"Bearer {self.token}", "Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(req) as res:
                return json.loads(res.read() or b"{}")
        except urllib.error.HTTPError as e:
            sys.exit(f"App Store Connect API 오류 {e.code} ({method} {path}):\n{e.read().decode()}")


def ensure_bundle_id(api: Api) -> tuple[str, str]:
    found = api.call("GET", f"/bundleIds?filter[identifier]={BUNDLE_ID}&limit=200")
    for item in found["data"]:
        if item["attributes"]["identifier"] == BUNDLE_ID:
            print(f"번들 ID 있음: {BUNDLE_ID}")
            return item["id"], item["attributes"]["seedId"]
    made = api.call("POST", "/bundleIds", {"data": {"type": "bundleIds", "attributes": {
        "identifier": BUNDLE_ID, "name": "Anam3", "platform": "IOS"}}})
    print(f"번들 ID 등록: {BUNDLE_ID}")
    return made["data"]["id"], made["data"]["attributes"]["seedId"]


# 번들 ID 에 켜 둘 기능. 프로파일을 만들기 전에 켜야 프로파일에 권한이 들어간다 (App.entitlements 와 같게)
CAPABILITIES = {
    "PUSH_NOTIFICATIONS": None,
    "APPLE_ID_AUTH": [{"key": "APPLE_ID_AUTH_APP_CONSENT", "options": [{"key": "PRIMARY_APP_CONSENT"}]}],
    # 체크인 QR · 공유 링크(https://anam3.onrender.com/meetups/…)를 사파리 대신 앱으로 연다 (ios-release.yml 이 applinks 를 붙인다)
    "ASSOCIATED_DOMAINS": None,
}


def ensure_capabilities(api: Api, bundle_pk: str) -> None:
    found = api.call("GET", f"/bundleIds/{bundle_pk}/bundleIdCapabilities")
    have = {item["attributes"]["capabilityType"] for item in found["data"]}
    for capability, settings in CAPABILITIES.items():
        if capability in have:
            print(f"기능 있음: {capability}")
            continue
        attributes = {"capabilityType": capability}
        if settings:
            attributes["settings"] = settings
        api.call("POST", "/bundleIdCapabilities", {"data": {
            "type": "bundleIdCapabilities",
            "attributes": attributes,
            "relationships": {"bundleId": {"data": {"type": "bundleIds", "id": bundle_pk}}}}})
        print(f"기능 켬: {capability}")


def create_certificate(api: Api, out: Path) -> tuple[str, rsa.RSAPrivateKey, x509.Certificate]:
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    csr = (x509.CertificateSigningRequestBuilder()
           .subject_name(x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Anam3 Distribution"),
                                    x509.NameAttribute(NameOID.COUNTRY_NAME, "KR")]))
           .sign(key, hashes.SHA256()))
    (out / "dist-key.pem").write_bytes(key.private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    made = api.call("POST", "/certificates", {"data": {"type": "certificates", "attributes": {
        "certificateType": "DISTRIBUTION",
        "csrContent": csr.public_bytes(serialization.Encoding.PEM).decode()}}})
    der = base64.b64decode(made["data"]["attributes"]["certificateContent"])
    (out / "dist.cer").write_bytes(der)
    print(f"배포 인증서 만듦 (만료 {made['data']['attributes']['expirationDate'][:10]})")
    return made["data"]["id"], key, x509.load_der_x509_certificate(der)


def find_certificate(api: Api, out: Path) -> str:
    """--out 의 dist.cer 와 같은 배포 인증서의 id (없거나 만료·폐기됐으면 끝낸다)"""
    cer = out / "dist.cer"
    if not cer.exists():
        sys.exit(f"{cer} 가 없어요. 처음이면 --profile-only 없이 돌려 주세요")
    serial = f"{x509.load_der_x509_certificate(cer.read_bytes()).serial_number:X}"
    found = api.call("GET", "/certificates?filter[certificateType]=DISTRIBUTION&limit=200")
    for item in found["data"]:
        if item["attributes"].get("serialNumber", "").upper().lstrip("0") == serial.lstrip("0"):
            print(f"배포 인증서 있음 (만료 {item['attributes']['expirationDate'][:10]})")
            return item["id"]
    sys.exit("dist.cer 와 같은 배포 인증서가 Apple 에 없어요 (만료 · 폐기). --force 로 새로 만들어 주세요")


def write_p12(out: Path, key: rsa.RSAPrivateKey, cert: x509.Certificate) -> str:
    password = secrets.token_urlsafe(18)
    # Mac 키체인이 확실히 읽는 예전 방식(3DES · SHA1)으로 묶는다
    enc = (serialization.PrivateFormat.PKCS12.encryption_builder()
           .kdf_rounds(50000)
           .key_cert_algorithm(pkcs12.PBES.PBESv1SHA1And3KeyTripleDESCBC)
           .hmac_hash(hashes.SHA1())
           .build(password.encode()))
    (out / "dist.p12").write_bytes(pkcs12.serialize_key_and_certificates(b"Anam3 Distribution", key, cert, None, enc))
    (out / "dist-p12-password.txt").write_text(password)
    return password


def create_profile(api: Api, out: Path, bundle_pk: str, cert_id: str) -> Path:
    name = f"Anam3 App Store {dt.date.today():%Y-%m-%d}"
    made = api.call("POST", "/profiles", {"data": {
        "type": "profiles",
        "attributes": {"name": name, "profileType": "IOS_APP_STORE"},
        "relationships": {
            "bundleId": {"data": {"type": "bundleIds", "id": bundle_pk}},
            "certificates": {"data": [{"type": "certificates", "id": cert_id}]},
        }}})
    path = out / "anam3-appstore.mobileprovision"
    path.write_bytes(base64.b64decode(made["data"]["attributes"]["profileContent"]))
    print(f"프로파일 만듦: {name}")
    return path


def set_github_secrets(values: dict[str, str]) -> None:
    for name, value in values.items():
        subprocess.run(["gh", "secret", "set", name], input=value.encode(), check=True)
        print(f"GitHub Secret 넣음: {name}")


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--key-id", required=True)
    p.add_argument("--issuer-id", required=True)
    p.add_argument("--p8", required=True, type=Path)
    p.add_argument("--out", type=Path, default=Path.home() / "anam3-keys" / "ios")
    p.add_argument("--force", action="store_true", help="이미 만든 인증서가 있어도 새로 만든다 (만료됐을 때)")
    p.add_argument("--profile-only", action="store_true", help="있는 인증서로 프로파일만 다시 만든다 (기능을 새로 켰을 때)")
    p.add_argument("--set-github-secrets", action="store_true")
    a = p.parse_args()

    a.out.mkdir(parents=True, exist_ok=True)
    if a.profile_only:
        api = Api(make_token(a.key_id, a.issuer_id, a.p8))
        bundle_pk, _ = ensure_bundle_id(api)
        ensure_capabilities(api, bundle_pk)
        profile = create_profile(api, a.out, bundle_pk, find_certificate(api, a.out))
        print(f"저장한 곳: {profile}")
        if a.set_github_secrets:
            set_github_secrets({"IOS_PROFILE": base64.b64encode(profile.read_bytes()).decode()})
        return
    if (a.out / "dist.p12").exists() and not a.force:
        sys.exit(f"{a.out / 'dist.p12'} 가 이미 있어요. 다시 만들려면 --force (배포 인증서는 계정당 몇 개까지만 돼요)")

    api = Api(make_token(a.key_id, a.issuer_id, a.p8))
    bundle_pk, team_id = ensure_bundle_id(api)
    ensure_capabilities(api, bundle_pk)
    cert_id, key, cert = create_certificate(api, a.out)
    password = write_p12(a.out, key, cert)
    profile = create_profile(api, a.out, bundle_pk, cert_id)
    (a.out / "team-id.txt").write_text(team_id)
    print(f"팀 ID: {team_id}\n저장한 곳: {a.out}")

    if a.set_github_secrets:
        set_github_secrets({
            "APPLE_TEAM_ID": team_id,
            "ASC_KEY_ID": a.key_id,
            "ASC_ISSUER_ID": a.issuer_id,
            "ASC_KEY_P8": a.p8.read_text(),
            "IOS_DIST_CERT_P12": base64.b64encode((a.out / "dist.p12").read_bytes()).decode(),
            "IOS_DIST_CERT_PASSWORD": password,
            "IOS_PROFILE": base64.b64encode(profile.read_bytes()).decode(),
        })


if __name__ == "__main__":
    main()
