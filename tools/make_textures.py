"""Textures of Capture Eggs, drawn from the vanilla egg.

python3 tools/make_textures.py [<minecraft-client.jar>] -> textures/item/capture_egg.png, ultra_capture_egg.png,
guide_book.png and icon.png under src/main/resources/assets/captureeggs. The jar defaults to the one in Loom's cache for 26.2.

The capture egg is the vanilla egg's shape and shading: eggshell on top, ender-pearl teal below, a dark band with a
gold clasp between them; the ultra capture egg the same in purple and diamond blue. The guide book is the template's book in the same teal. The icon is the egg, big, on a
teal glow.
"""
import io
import os
import sys
import zipfile

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, 'src', 'main', 'resources', 'assets', 'captureeggs')
JAR = os.path.expanduser('~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar')

# vanilla egg grey levels -> shell (top) and teal (bottom), dark to bright
SHELL = {0x4a: (128, 112, 88), 0x65: (150, 132, 104), 0x79: (186, 170, 140), 0x9c: (214, 202, 176),
         0xc2: (238, 230, 210), 0xde: (255, 252, 240)}
TEAL = {0x4a: (8, 52, 48), 0x65: (14, 74, 68), 0x79: (24, 100, 90), 0x9c: (34, 130, 116),
        0xc2: (52, 160, 142), 0xde: (120, 214, 196)}
# the ultra capture egg: deep purple shell above diamond blue
ULTRA_SHELL = {0x4a: (34, 14, 52), 0x65: (48, 20, 72), 0x79: (70, 32, 104), 0x9c: (96, 48, 140),
               0xc2: (124, 70, 176), 0xde: (186, 140, 230)}
DIAMOND = {0x4a: (14, 72, 84), 0x65: (20, 102, 112), 0x79: (32, 148, 156), 0x9c: (60, 196, 196),
           0xc2: (110, 230, 222), 0xde: (210, 255, 250)}
BAND = (34, 30, 38)
GOLD, GOLD_DARK = (255, 214, 82), (190, 136, 30)
BAND_Y = 9  # the row of the band; the egg spans rows 3-13


def vanilla(jar, name):
    with zipfile.ZipFile(jar) as z:
        return Image.open(io.BytesIO(z.read('assets/minecraft/textures/item/%s.png' % name))).convert('RGBA')


def nearest(level, table):
    return table[min(table, key=lambda k: abs(k - level))]


def capture_egg(egg, shell=SHELL, bottom=TEAL, speckles=(TEAL[0x9c], TEAL[0xc2])):
    out = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            r, g, b, a = egg.getpixel((x, y))
            if a == 0:
                continue
            level = (r + g + b) // 3
            if y == BAND_Y:
                colour = BAND
            else:
                colour = nearest(level, shell if y < BAND_Y else bottom)
            out.putpixel((x, y), colour + (255,))
    # the clasp: a gold pixel with a darker edge in the middle of the band, a little left like the egg's highlight
    out.putpixel((7, BAND_Y), GOLD + (255,))
    out.putpixel((8, BAND_Y), GOLD_DARK + (255,))
    for x, y in [(7, BAND_Y - 1), (7, BAND_Y + 1)]:
        out.putpixel((x, y), GOLD_DARK + (255,))
    # two teal speckles on the shell
    out.putpixel((8, 5), speckles[0] + (255,))
    out.putpixel((6, 7), speckles[1] + (255,))
    return out


def guide_book(template):
    """The template's three-tone book (cover, cover shadow, pages) with a teal cover and a gold clasp."""
    colours = {(70, 70, 80): (14, 74, 68), (120, 120, 135): (40, 140, 124)}
    out = template.copy()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = out.getpixel((x, y))
            if a and (r, g, b) in colours:
                out.putpixel((x, y), colours[(r, g, b)] + (a,))
    return out


def icon(egg):
    size = 128
    img = Image.new('RGBA', (size, size))
    d = ImageDraw.Draw(img)
    for r in range(size, 0, -1):  # radial teal glow, bright in the middle
        t = r / size
        colour = tuple(int(a + (b - a) * t) for a, b in zip((96, 200, 180), (10, 46, 44))) + (255,)
        d.ellipse([size / 2 - r * 0.75, size / 2 - r * 0.75, size / 2 + r * 0.75, size / 2 + r * 0.75], fill=colour)
    big = egg.resize((16 * 8, 16 * 8), Image.NEAREST)
    shadow = Image.new('RGBA', big.size, (0, 20, 18, 0))
    shadow.putalpha(big.split()[3].point(lambda v: 120 if v else 0))
    shadow = shadow.filter(ImageFilter.GaussianBlur(5))
    img.alpha_composite(shadow, (4, 8))
    img.alpha_composite(big, (0, 0))
    mask = Image.new('L', (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1], radius=18, fill=255)
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def main():
    jar = sys.argv[1] if len(sys.argv) > 1 else JAR
    egg = capture_egg(vanilla(jar, 'egg'))
    egg.save(os.path.join(ASSETS, 'textures', 'item', 'capture_egg.png'))
    capture_egg(vanilla(jar, 'egg'), ULTRA_SHELL, DIAMOND, (DIAMOND[0xc2], DIAMOND[0xde])) \
        .save(os.path.join(ASSETS, 'textures', 'item', 'ultra_capture_egg.png'))
    book_path = os.path.join(ASSETS, 'textures', 'item', 'guide_book.png')
    template = os.path.join(ROOT, '..', 'bcf-mod-template', 'skeleton', 'src', 'main', 'resources', 'assets',
                            '__MODID__', 'textures', 'item', 'guide_book.png')
    guide_book(Image.open(template).convert('RGBA')).save(book_path)
    icon(egg).save(os.path.join(ASSETS, 'icon.png'))
    print('wrote capture_egg.png, ultra_capture_egg.png, guide_book.png, icon.png')


if __name__ == '__main__':
    main()
