# Helfer für testhandy.sh: mehrere Fotos nebeneinander auf ein Blatt.
# testhandy-blatt.py <ordner> <blatt.png> <name1> <name2> …
import sys
from PIL import Image, ImageDraw

ordner, ziel, *namen = sys.argv[1:]
MASS, LUFT, KOPF = 0.62, 14, 24
bilder = [Image.open(f"{ordner}/{n}.png").convert("L") for n in namen]
bilder = [b.resize((int(b.width * MASS), int(b.height * MASS)), Image.LANCZOS) for b in bilder]
blatt = Image.new("L", (sum(b.width + LUFT for b in bilder) + LUFT, max(b.height for b in bilder) + KOPF + 10), 150)
stift, x = ImageDraw.Draw(blatt), LUFT
for b, n in zip(bilder, namen):
    stift.text((x, 6), n, fill=0)
    blatt.paste(b, (x, KOPF))
    x += b.width + LUFT
blatt.save(f"{ordner}/{ziel}")
print(f"{ordner}/{ziel}")
