import hashlib
import binascii
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.backends import default_backend

salt = binascii.unhexlify("493381fa7241779702983bbcbe739350")
iv = binascii.unhexlify("09ba58c4931796887f03a896f1acac11")
verifier_target = binascii.unhexlify("0208256d3c391927ac057508b5687d71b3e2551de7eca5093e841bd841226985")
expected = b"KAMUS_VAULT_PROTECTED_2026"

candidates = [
    "kamus", "kamus2026", "abadi", "renjana", "1234", "2026", "vault", "kunci", "rahasia",
    "password", "admin", "123456", "0000", "1111", "7777", "8888", "9999", "asmaraloka",
    "arunika", "swastamita", "samudra", "nirwana", "mahakarya", "lentera", "gemintang",
    "harmoni", "derana", "cendekia", "cakrawala", "baskara", "bahtera", "anala", "alun",
    "aksara", "agrapana", "amerta", "atma", "anitya", "afeksi", "adab", "KAMUS", "KAMUS2026",
    "Kamus2026", "Kamus", "Vault", "VAULT", "12345", "12345678", "password123", "secret", "secret123",
    "123456789", "0123456789", "qwerty", "letmein", "123321", "112233", "2024", "2025"
]

curated = [
    "abadi", "adab", "afeksi", "anitya", "asmaraloka", "arunika", "atma", "amerta", "agrapana",
    "aksara", "alun", "anala", "bahtera", "baskara", "cakrawala", "cendekia", "derana", "harmoni",
    "gemintang", "lentera", "mahakarya", "kamus", "persada", "saujana", "renjana", "swastamita",
    "samudra", "nirwana"
]
candidates.extend(curated)

# Also test all numbers from 0000 to 9999 as 4-digit PINs!
for i in range(10000):
    candidates.append(f"{i:04d}")

found = False
for word in set(candidates):
    key = hashlib.pbkdf2_hmac('sha256', word.encode('utf-8'), salt, 10000, 32)
    try:
        cipher = Cipher(algorithms.AES(key), modes.CBC(iv), backend=default_backend())
        decryptor = cipher.decryptor()
        decrypted = decryptor.update(verifier_target) + decryptor.finalize()
        pad_len = decrypted[-1]
        unpadded = decrypted[:-pad_len]
        if unpadded == expected:
            print(f"FOUND PASSWORD: {word}")
            found = True
            break
    except Exception as e:
        pass

if not found:
    print("Not found in candidates + 4-digit PINs.")
