#!/usr/bin/env python3
"""Converte os ícones do Android (vector XML) em SVG para o app iPhone e desenha o ícone do app. Uso: python3 tools/gerar-recursos-ios.py (requer Pillow)."""
import json, pathlib, re
from PIL import Image, ImageDraw

root = pathlib.Path(__file__).resolve().parent.parent
src = root / "core/designsystem/src/main/res/drawable"
out = root / "ios/MusicPlayer/Assets.xcassets"
ICONS = ("add album arrow_back check close expand_more folder home home_fill library library_fill more music_note next pause person play "
         "playing previous queue repeat repeat_one search settings settings_fill shuffle sort").split()
INFO = {"author": "xcode", "version": 1}

def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")

write(out / "Contents.json", {"info": INFO})
for name in ICONS:
    xml = (src / f"ic_{name}.xml").read_text()
    shift = re.search(r'translateY="([\d.]+)"', xml)
    paths = "".join(f'<path d="{d}"/>' for d in re.findall(r'pathData="([^"]+)"', xml))
    folder = out / f"ic_{name}.imageset"
    write(folder / "Contents.json", {
        "images": [{"filename": f"{name}.svg", "idiom": "universal"}], "info": INFO,
        "properties": {"preserves-vector-representation": True, "template-rendering-intent": "template"}})
    (folder / f"{name}.svg").write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 960 960"><g transform="translate(0 {shift[1] if shift else 0})">{paths}</g></svg>\n')

# Mesmo desenho de ic_launcher_foreground, na área visível do ícone adaptável (18 a 90 de 108).
S = 4096
k = S / 72
def box(*v): return [(c - 18) * k for c in v]
icon = Image.new("RGB", (S, S), "#2F6FA8")
draw = ImageDraw.Draw(icon)
draw.ellipse(box(44, 59, 68, 83), fill="white")
draw.rectangle(box(62, 30, 68, 71), fill="white")
draw.rectangle(box(62, 30, 78, 42), fill="white")
write(out / "AppIcon.appiconset/Contents.json", {"images": [{"filename": "icon.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"}], "info": INFO})
icon.resize((1024, 1024), Image.LANCZOS).save(out / "AppIcon.appiconset/icon.png")
