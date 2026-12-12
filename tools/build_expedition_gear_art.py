"""Rasterize the 32px expedition tools' original item sprites."""
from pathlib import Path
from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[1] / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/item"


def tool(name, pick):
    image = Image.new("RGBA", (32, 32))
    draw = ImageDraw.Draw(image)
    draw.line([(3,29),(21,11)],fill="#232427",width=5)
    draw.line([(3,28),(21,10)],fill="#8b664b" if pick else "#65647c",width=3)
    for x in (4,7,10,13):
        y = 31-x
        draw.line((x-1,y-1,x+1,y+1),fill="#b4a080" if pick else "#a59fb1",width=1)
    if pick:
        draw.polygon([(10,3),(15,3),(21,6),(25,10),(29,17),(30,24),(25,19),(21,13),(18,11),(15,11),(17,8)],fill="#633e39",outline="#292830")
        draw.line([(11,4),(16,4),(22,8),(26,12),(28,17)],fill="#dfa277",width=2)
        draw.line([(16,6),(21,9),(24,13),(25,15)],fill="#a7674f",width=2)
        draw.polygon([(17,8),(20,8),(24,11),(20,14),(17,11)],fill="#717278",outline="#34383c")
        draw.point((20,10),fill="#d6c5a6")
    else:
        draw.polygon([(16,10),(19,5),(23,4),(21,8),(21,11),(24,12),(29,8),(28,13),(24,16),(20,16),(15,12)],fill="#9e8396",outline="#333240")
        draw.line([(18,9),(20,6),(22,5)],fill="#dfcfab")
        draw.line([(22,14),(25,14),(28,11)],fill="#d4b6aa")
        draw.polygon([(22,8),(25,3),(28,3),(27,7),(23,10)],fill="#72b5be",outline="#405f6d")
        draw.line((24,7,26,4),fill="#e6f7e3")
        draw.line((15,13,18,16),fill="#cfb885",width=2)
    OUT.mkdir(parents=True,exist_ok=True)
    image.save(OUT/(name+".png"))


if __name__ == "__main__":
    tool("eclipse_resonance_baton", False)
    tool("ferric_guard_pick", True)
