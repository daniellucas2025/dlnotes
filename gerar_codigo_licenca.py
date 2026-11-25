import hashlib
import hmac
import sys

SECRET = b"DLN_2026_OFFLINE_LICENSE_SECRET_KEY_V1"

def gerar_codigo(email: str) -> str:
    norm = email.strip().lower().encode("utf-8")
    digest = hmac.new(SECRET, norm, hashlib.sha256).hexdigest().upper()[:12]
    return f"DLN-{digest[0:4]}-{digest[4:8]}-{digest[8:12]}"

if __name__ == "__main__":
    if len(sys.argv) > 1:
        email = sys.argv[1]
    else:
        email = input("Digite o e-mail do usuário: ")
    print(f"E-mail: {email.strip().lower()}")
    print(f"Código: {gerar_codigo(email)}")
