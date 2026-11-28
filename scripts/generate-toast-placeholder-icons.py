"""Generate temporary 18x18 placeholder sprites for onboarding tutorial toast cards.

These are explicitly temporary placeholders pending final toast artwork.
"""

from pathlib import Path

from PIL import Image


OUTPUT_DIR = Path("src/main/resources/assets/hivemind/textures/gui/sprites/toast")

PALETTE = {
    ".": (0, 0, 0, 0),
    "K": (28, 22, 20, 255),
    "Y": (246, 186, 52, 255),
    "y": (255, 228, 118, 255),
    "O": (196, 116, 22, 255),
    "R": (214, 48, 62, 255),
    "r": (255, 112, 124, 255),
    "D": (128, 20, 32, 255),
    "W": (246, 246, 248, 255),
    "C": (78, 202, 232, 255),
    "c": (162, 236, 252, 255),
    "B": (34, 112, 158, 255),
    "G": (88, 198, 92, 255),
    "g": (44, 122, 54, 255),
    "S": (146, 156, 172, 255),
    "s": (74, 82, 94, 255),
}

SPRITES = {
    "hive_link": (
        "......KKKKKK......",
        "....KKyyyyyyKK....",
        "...KyyYYYYYYyyK...",
        "..KyYYOOOOOOYYyK..",
        "..KyYO..KK..OYyK..",
        ".KyYO..KccK..OYyK.",
        ".KyYO.KcCCcK.OYyK.",
        ".KyYO.KcCBcK.OYyK.",
        ".KyYO..KBBK..OYyK.",
        ".KyYO...KK...OYyK.",
        "..KyYO.KyyK.OYyK..",
        "..KyYOKyYYyKOYyK..",
        "...KyYOOOOOOYyK...",
        "....KKyYYYYyKK....",
        "......KKKKKK......",
        "..................",
        "..................",
        "..................",
    ),
    "affinity": (
        "..................",
        "...KKKK....KKKK...",
        "..KrrrrK..KrrrrK..",
        ".KrRRRRrKKrRRRRrK.",
        ".KrRWWRRRRRRRRRrK.",
        ".KrRWRRRRRRRRRRrK.",
        ".KrRRRRRRRRRRRRrK.",
        "..KrRRRRRRRRRRrK..",
        "..KDRRRRRRRRRRDK..",
        "...KDRRRRRRRRDK...",
        "....KDRRRRRRDK....",
        ".....KDRRRRDK.....",
        "......KDRRDK......",
        ".......KDDK.......",
        "........KK........",
        "..................",
        "..................",
        "..................",
    ),
    "shared_body": (
        ".....KKKKKKKK.....",
        "...KKSSSSSSSSKK...",
        "..KSSWWWWWWWWSSK..",
        ".KSWWKKKKKKKKWWSK.",
        ".KSWKRRRRRRRRKWSK.",
        ".KSWKRWWrrrrRKWSK.",
        ".KSWKCCCCCCCCKWSK.",
        ".KSWKCccCCCCCKWSK.",
        ".KSWKGGGGGGGGKWSK.",
        ".KSWKGyyGGGGgKWSK.",
        "..KSWKKKKKKKKWSK..",
        "..KSSssssssssSSK..",
        "...KKssssssssKK...",
        ".....KKKKKKKK.....",
        "..................",
        "..................",
        "..................",
        "..................",
    ),
    "hive_guide": (
        "....KKKKKKKKKK....",
        "...KWWWWWWWWWWK...",
        "..KWCCCCCCCCCCWK..",
        "..KWCCCCCCCCCCWK..",
        "..KWCCCWWWWCCCWK..",
        "..KWCCWWCCWWCCWK..",
        "..KWCCCCWWCCCCWK..",
        "..KWCCCCWWCCCCWK..",
        "..KWCCCCCCCCCCWK..",
        "..KWCCCCWWCCCCWK..",
        "..KWCCCCCCCCCCWK..",
        "...KBBBBBBBBBBK...",
        "....KKKKKKKKKK....",
        "..................",
        "..................",
        "..................",
        "..................",
        "..................",
    ),
}


def main() -> None:
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, rows in SPRITES.items():
        if len(rows) != 18 or any(len(row) != 18 for row in rows):
            raise ValueError(f"Sprite {name} must be 18x18")
        img = Image.new("RGBA", (18, 18))
        pixels = img.load()
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                pixels[x, y] = PALETTE[ch]
        img.save(OUTPUT_DIR / f"{name}.png")
        print(f"wrote {OUTPUT_DIR / f'{name}.png'}")


if __name__ == "__main__":
    main()
