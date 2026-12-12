# -*- coding: utf-8 -*-
"""Assemble per-locale strings.xml from plain.txt / base.* / extra.txt + legacy strings.xml."""
import os, re, glob, html
from opencc import OpenCC

HERE = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.join(HERE, "..", "..", "app", "src", "main", "res")
W = HERE

plain = [l.rstrip("\n") for l in open(W + "/plain.txt", encoding="utf-8")]

master = {}  # key -> {"zh":..., "en":...}

for f in sorted(glob.glob(W + "/base.*")):
    for line in open(f, encoding="utf-8"):
        p = line.rstrip("\n").split("|", 2)
        if len(p) >= 2 and p[1] != "-":
            n, key, en = int(p[0]), p[1], p[2]
            master[key] = {"zh": plain[n - 1], "en": en}

for line in open(W + "/extra.txt", encoding="utf-8"):
    if not line.strip():
        continue
    p = line.rstrip("\n").split("|", 2)
    master[p[0]] = {"zh": p[1], "en": p[2]}

# Legacy strings.xml: provide zh for keys not already mapped (adb pairing + a few tabs).
old = {}
for line in open(BASE + "/values/strings.xml", encoding="utf-8"):
    m = re.search(r'<string name="([^"]+)">(.*?)</string>', line)
    if m:
        old[m.group(1)] = m.group(2)

LEGACY_EN = {
    "app_name": "Mikan",
    "tab_chat": "Chat",
    "tab_models": "Models",
    "action_import": "Import GGUF file",
    "action_add_url": "Add custom model",
    "adb_channel": "Wireless debugging pairing",
    "adb_searching": "Looking for the pairing port",
    "adb_searching_text": "Open “Wireless debugging → Pair device with pairing code” in system settings; the port appears automatically.",
    "adb_stop": "Stop",
    "adb_found": "Pairing port found %1$d",
    "adb_found_text": "Tap the button on the right and enter the 6-digit code from the system popup",
    "adb_code_action": "Enter pairing code",
    "adb_code_label": "6-digit pairing code",
    "adb_pairing": "Pairing…",
    "adb_pair_failed": "Pairing failed",
    "adb_pair_wrong_code": "Wrong code, or the popup has closed. Try again.",
    "adb_pair_ok": "Paired",
    "adb_pair_ok_text": "Wireless debugging connected, ready to use.",
    "adb_pair_ok_no_link": "Paired, but could not connect",
    "adb_pair_ok_no_link_text": "%1$s",
    "adb_pair_closed": "The pairing port did not respond (popup closed? try again)",
    "adb_retry": "Pair again",
    "adb_retry_connect": "Retry connection",
}
for k, zh in old.items():
    if k not in master:
        master[k] = {"zh": zh, "en": LEGACY_EN.get(k, zh)}


def esc(v: str) -> str:
    # Undo Kotlin quote/backslash escapes carried over from source strings.
    v = v.replace('\\"', '"').replace("\\'", "'")
    v = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    # AAPT requires the apostrophe to be escaped.
    v = v.replace("'", "\\'")
    return v


def load_overrides(tag: str) -> dict:
    path = W + "/locales/" + tag + ".tsv"
    out = {}
    if os.path.exists(path):
        for line in open(path, encoding="utf-8"):
            if not line.strip() or line.startswith("#"):
                continue
            k, _, t = line.rstrip("\n").partition("\t")
            out[k] = t
    return out


cc_tw = OpenCC("s2tw")
cc_hk = OpenCC("s2hk")

LOCALES = {
    "values": ("en", None),
    "values-b+zh+HANS": ("zh", None),
    "values-b+zh+HANT": ("zh", "tw"),
    "values-zh-rHK": ("zh", "hk"),
    "values-zh-rMO": ("zh", "tw"),
    "values-ja": ("ja", None),
    "values-de": ("de", None),
    "values-fr": ("fr", None),
    "values-es": ("es", None),
    "values-ru": ("ru", None),
}

# Manual traditional-character / terminology overrides (key -> traditional text).
TW_OVERRIDES = {}
HK_OVERRIDES = {}

for dirname, (src, conv) in LOCALES.items():
    overrides = load_overrides(dirname.split("/")[-1])
    rows = []
    for key in sorted(master):
        zh = master[key]["zh"]
        en = master[key]["en"]
        if src == "en":
            val = en
        elif src == "zh":
            val = zh
            if conv == "tw":
                val = TW_OVERRIDES.get(key, cc_tw.convert(zh))
            elif conv == "hk":
                val = HK_OVERRIDES.get(key, cc_hk.convert(zh))
        else:
            val = en
        val = overrides.get(key, val)
        rows.append(f'    <string name="{key}">{esc(val)}</string>')
    out_dir = os.path.join(BASE, dirname)
    os.makedirs(out_dir, exist_ok=True)
    out = os.path.join(out_dir, "strings.xml")
    header = '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
    open(out, "w", encoding="utf-8").write(header + "\n".join(rows) + "\n</resources>\n")
    print(dirname, len(rows))

print("total keys:", len(master))
