import json

with open("public/assets/aistudio/manifest_97bb3566.json", "r") as f:
    data = json.load(f)

print("Top-level keys:", data.keys())
print("version:", data.get("version"))
print("created:", data.get("created"))
print("isEncrypted:", data.get("isEncrypted"))
print("salt:", data.get("salt"))
print("iv:", data.get("iv"))
print("verifier:", data.get("verifier"))
print("encryptedPayload length:", len(data.get("encryptedPayload", "")))
