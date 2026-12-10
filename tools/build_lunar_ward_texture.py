"""Paint the UV atlas for the lunar ward's basalt petals and rotating optical core."""
from pathlib import Path
from random import Random
from PIL import Image, ImageDraw

out = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/entity/lunar_ward.png"
random = Random(803)
skin = Image.new("RGB", (64, 64))
draw = ImageDraw.Draw(skin)
for y in range(64):
    for x in range(64):
        n = random.randrange(-9, 10)
        draw.point((x, y), (70+n, 69+n, 80+n))

# The front, rear, and side faces carry the same amber eye so it stays
# visible as the spindle rotates. The edge pixels are desaturated violet.
for x in (0, 6, 12, 18):
    draw.rectangle((x, 6, x+5, 14), fill="#51415b", outline="#867797")
    draw.polygon([(x+2,7),(x+4,10),(x+2,13),(x,10)], fill="#d8a965")
    draw.rectangle((x+2,9,x+2,11),fill="#fff0ca")
for x in (29, 38):
    draw.line((x+1,4,x+1,13),fill="#81798a")
    draw.line((x+2,7,x+4,5),fill="#c6a67e")
    draw.line((x+2,10,x+4,8),fill="#c6a67e")
for y in (46, 49):
    draw.line((0,y,55,y),fill="#8b7f83")
for x in range(2,56,7):
    draw.point((x,48),fill="#b49c7a")
out.parent.mkdir(parents=True,exist_ok=True)
skin.save(out)
