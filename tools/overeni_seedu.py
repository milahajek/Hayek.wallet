#!/usr/bin/env python3
"""
Nezávislá referenční implementace (jen standardní knihovna Pythonu, žádný kód z aplikace ani z BDK):
hody kostkou -> SHA-256 -> BIP39 slova -> BIP32 seed -> BIP84 adresy.

Nejdřív se sama ověří proti oficiálním vektorům (trezor/python-mnemonic vectors.json, BIP84),
teprve potom spočítá hodnoty pro hody kostkou.

Očekávané hodnoty v testech Bip39VectorsTest, Bip84VectorsTest a DiceSeedTest pocházejí z tohoto skriptu.
Mimo aplikaci: nepoužívá BDK ani kód aplikace, jen standardní knihovnu Pythonu 3.8+ (hashlib s ripemd160).

Použití (z kořene repozitáře):
    curl -sSfLo /tmp/vectors.json https://raw.githubusercontent.com/trezor/python-mnemonic/master/vectors.json
    python3 -I tools/overeni_seedu.py /tmp/vectors.json [app/src/main/assets/bip39_english.txt]

Seznam slov se kontroluje proti SHA-256 oficiálního seznamu z bitcoin/bips (bip-0039/english.txt).
Jiné hody si můžete ověřit takto:  python3 -I tools/overeni_seedu.py /tmp/vectors.json - 123456...
"""
import hashlib, hmac, json, sys, os

VECTORS = sys.argv[1]
WORDLIST = sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] != "-" else "app/src/main/assets/bip39_english.txt"
EXTRA_ROLLS = sys.argv[3:]
WORDS = open(WORDLIST).read().split()
assert len(WORDS) == 2048
assert hashlib.sha256(open(WORDLIST, "rb").read()).hexdigest() == \
    "2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda"

# ---------- BIP39
def entropy_to_mnemonic(ent: bytes) -> str:
    bits = len(ent) * 8
    cs = bits // 32
    n = int.from_bytes(ent, "big") << cs | (hashlib.sha256(ent).digest()[0] >> (8 - cs))
    total = bits + cs
    return " ".join(WORDS[(n >> (total - 11 * (i + 1))) & 2047] for i in range(total // 11))

def mnemonic_to_seed(m: str, passphrase: str = "") -> bytes:
    return hashlib.pbkdf2_hmac("sha512", m.encode(), ("mnemonic" + passphrase).encode(), 2048)

# ---------- secp256k1
P = 2**256 - 2**32 - 977
N = 0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141
G = (0x79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798,
     0x483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8)

def add(a, b):
    if a is None: return b
    if b is None: return a
    if a[0] == b[0] and (a[1] + b[1]) % P == 0: return None
    if a == b: l = 3 * a[0] * a[0] * pow(2 * a[1], -1, P) % P
    else: l = (b[1] - a[1]) * pow(b[0] - a[0], -1, P) % P
    x = (l * l - a[0] - b[0]) % P
    return (x, (l * (a[0] - x) - a[1]) % P)

def mul(k, p=G):
    r = None
    while k:
        if k & 1: r = add(r, p)
        p = add(p, p); k >>= 1
    return r

def ser_p(pt): return bytes([2 + (pt[1] & 1)]) + pt[0].to_bytes(32, "big")
def h160(b): return hashlib.new("ripemd160", hashlib.sha256(b).digest()).digest()

# ---------- base58check
B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
def b58c(data: bytes) -> str:
    full = data + hashlib.sha256(hashlib.sha256(data).digest()).digest()[:4]
    n = int.from_bytes(full, "big"); s = ""
    while n: n, r = divmod(n, 58); s = B58[r] + s
    return "1" * (len(full) - len(full.lstrip(b"\0"))) + s

# ---------- BIP32
def master(seed):
    I = hmac.new(b"Bitcoin seed", seed, hashlib.sha512).digest()
    return int.from_bytes(I[:32], "big"), I[32:]

def ckd_priv(k, c, i):
    if i >= 2**31: data = b"\0" + k.to_bytes(32, "big") + i.to_bytes(4, "big")
    else: data = ser_p(mul(k)) + i.to_bytes(4, "big")
    I = hmac.new(c, data, hashlib.sha512).digest()
    return (int.from_bytes(I[:32], "big") + k) % N, I[32:]

def xkey(version, depth, fpr, child, chain, keydata):
    return b58c(version + bytes([depth]) + fpr + child.to_bytes(4, "big") + chain + keydata)

XPRV, XPUB, ZPUB, ZPRV = (bytes.fromhex(h) for h in ("0488ade4", "0488b21e", "04b24746", "04b2430c"))
H = 2**31

# ---------- bech32 (BIP173)
CH = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
def polymod(v):
    g = [0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3]; c = 1
    for x in v:
        b = c >> 25; c = (c & 0x1ffffff) << 5 ^ x
        for i in range(5): c ^= g[i] if (b >> i) & 1 else 0
    return c
def p2wpkh(pub: bytes, hrp="bc") -> str:
    prog = h160(pub); acc = bits = 0; d = [0]
    for b in prog:
        acc = acc << 8 | b; bits += 8
        while bits >= 5: bits -= 5; d.append(acc >> bits & 31)
    if bits: d.append(acc << (5 - bits) & 31)
    hx = [ord(x) >> 5 for x in hrp] + [0] + [ord(x) & 31 for x in hrp]
    pm = polymod(hx + d + [0] * 6) ^ 1
    return hrp + "1" + "".join(CH[x] for x in d + [(pm >> 5 * (5 - i)) & 31 for i in range(6)])

def bip84(m: str, passphrase=""):
    k, c = master(mnemonic_to_seed(m, passphrase))
    root_fpr = h160(ser_p(mul(k)))[:4]
    for i in (84 + H, 0 + H):
        k, c = ckd_priv(k, c, i)
    pk = ser_p(mul(k)); fpr = h160(pk)[:4]
    k3, c3 = ckd_priv(k, c, 0 + H)
    acct_pub = ser_p(mul(k3))
    zpub = xkey(ZPUB, 3, fpr, H, c3, acct_pub)
    xpub = xkey(XPUB, 3, fpr, H, c3, acct_pub)
    def addr(chain, idx):
        kk, cc = ckd_priv(k3, c3, chain); kk, cc = ckd_priv(kk, cc, idx)
        return p2wpkh(ser_p(mul(kk)))
    return dict(fingerprint=root_fpr.hex(), zpub=zpub, xpub=xpub,
                recv0=addr(0, 0), recv1=addr(0, 1), change0=addr(1, 0))

# ===== 1) Samokontrola proti trezor/python-mnemonic vectors.json (passphrase "TREZOR")
vec = json.load(open(VECTORS))["english"]
for ent, mn, seed, xprv in vec:
    assert entropy_to_mnemonic(bytes.fromhex(ent)) == mn, ent
    s = mnemonic_to_seed(mn, "TREZOR"); assert s.hex() == seed, ent
    k, c = master(s); assert xkey(XPRV, 0, b"\0" * 4, 0, c, b"\0" + k.to_bytes(32, "big")) == xprv, ent
print(f"OK: {len(vec)} vektorů BIP39 (entropie -> slova -> seed -> xprv) sedí")

# ===== 2) Samokontrola proti BIP84 (bitcoin/bips, bip-0084.mediawiki)
b = bip84("abandon " * 11 + "about")
assert b["zpub"] == "zpub6rFR7y4Q2AijBEqTUquhVz398htDFrtymD9xYYfG1m4wAcvPhXNfE3EfH1r1ADqtfSdVCToUG868RvUUkgDKf31mGDtKsAYz2oz2AGutZYs"
assert b["recv0"] == "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
assert b["recv1"] == "bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g"
assert b["change0"] == "bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el"
print("OK: BIP84 vektor sedí; xpub k oficiálnímu zpub =", b["xpub"], "fingerprint", b["fingerprint"])

# ===== 3) Hody kostkou (metoda Coldcard: SHA-256 z ASCII textu hodů)
def dice(rolls: str) -> str:
    return entropy_to_mnemonic(hashlib.sha256(rolls.encode("ascii")).digest())

assert hashlib.sha256(b"123456").hexdigest() == "8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92"  # Coldcard docs
assert dice("123456").split()[:3] == ["mirror", "reject", "rookie"]  # Coldcard docs, rolls.py

# Pevná "realistická" sekvence 99 hodů (vygenerovaná jednou, pak už jen konstanta).
REAL99 = "416235215362441365251346623145526313462514253616234152463152643512365142536241653214563251436125463"
assert len(REAL99) == 99 and set(REAL99) <= set("123456")
cases = {
    "123456": "123456",
    "1x99": "1" * 99,
    "6x99": "6" * 99,
    "mixed": "123456" * 16 + "123",
    "real99": REAL99,
    "real99+5": REAL99 + "5",
    "real200": (REAL99 * 3)[:200],
}
for i, r in enumerate(EXTRA_ROLLS):
    assert set(r) <= set("123456"), "hody smí obsahovat jen 1–6"
    cases[f"vlastní {i + 1}"] = r
for name, r in cases.items():
    m = dice(r); info = bip84(m)
    print(f"\n[{name}] len={len(r)} sha256={hashlib.sha256(r.encode()).hexdigest()}")
    print("  words  :", m)
    for k in ("fingerprint", "zpub", "recv0", "recv1", "change0"): print(f"  {k:7}:", info[k])
