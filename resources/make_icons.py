"""Builds the Android launcher icons + splash screens from resources/icon-source.png.
Run:  python3 resources/make_icons.py   (needs Pillow).  Output: resources/android-res/  (copied into the app by the workflow)"""
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, 'android-res')
BG = (20, 22, 58)            # #14163A, matches the dark edge of the artwork
BOX = (104, 104, 920, 920)   # the rounded square inside the supplied picture

src = Image.open(os.path.join(HERE, 'icon-source.png')).convert('RGB').crop(BOX)
N = src.size[0]
SS = 4  # supersample the masks for smooth edges


def mask(shape, size=N, radius=0.25):
    big = Image.new('L', (size * SS, size * SS), 0)
    d = ImageDraw.Draw(big)
    if shape == 'circle':
        d.ellipse((0, 0, size * SS - 1, size * SS - 1), fill=255)
    else:
        d.rounded_rectangle((0, 0, size * SS - 1, size * SS - 1), radius=int(size * SS * radius), fill=255)
    return big.resize((size, size), Image.LANCZOS)


def with_alpha(shape, radius=0.25):
    im = src.copy().convert('RGBA')
    im.putalpha(mask(shape, N, radius))
    return im


square = with_alpha('square')
circle = with_alpha('circle', 0)


def save(img, rel):
    p = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p, optimize=True)


dens = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
for d, k in dens.items():
    s = int(48 * k)
    save(square.resize((s, s), Image.LANCZOS), f'mipmap-{d}/ic_launcher.png')
    save(circle.resize((s, s), Image.LANCZOS), f'mipmap-{d}/ic_launcher_round.png')
    # adaptive icon foreground: 108dp canvas, artwork at 80% so it stays inside the visible 72dp window
    c = int(108 * k)
    art = int(c * 0.80)
    fg = Image.new('RGBA', (c, c), (0, 0, 0, 0))
    a = square.resize((art, art), Image.LANCZOS)
    fg.paste(a, ((c - art) // 2, (c - art) // 2), a)
    save(fg, f'mipmap-{d}/ic_launcher_foreground.png')

os.makedirs(os.path.join(OUT, 'values'), exist_ok=True)
open(os.path.join(OUT, 'values/ic_launcher_background.xml'), 'w').write(
    '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#14163A</color>\n</resources>\n')

# splash screens: dark background with the icon in the middle (same sizes as Capacitor's defaults)
splash_sizes = {
    'drawable': (480, 320),
    'drawable-land-mdpi': (480, 320), 'drawable-land-hdpi': (800, 480), 'drawable-land-xhdpi': (1280, 720),
    'drawable-land-xxhdpi': (1600, 960), 'drawable-land-xxxhdpi': (1920, 1280),
    'drawable-port-mdpi': (320, 480), 'drawable-port-hdpi': (480, 800), 'drawable-port-xhdpi': (720, 1280),
    'drawable-port-xxhdpi': (960, 1600), 'drawable-port-xxxhdpi': (1280, 1920),
}
for folder, (w, h) in splash_sizes.items():
    im = Image.new('RGB', (w, h), BG)
    s = int(min(w, h) * 0.34)
    ic = square.resize((s, s), Image.LANCZOS)
    im.paste(ic, ((w - s) // 2, (h - s) // 2), ic)
    save(im, f'{folder}/splash.png')
print('done')
