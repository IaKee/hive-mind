"""Generate the tiny, deterministic HUD damage-source sprites.

Every sprite is authored on the final 9x9 grid, the same pixel density as the
vanilla HUD hearts. Keeping the source as text makes future palette and
silhouette changes reviewable without resampling the PNGs.

The current 9x9 grids (26 Nov 2026) follow the project palette and silhouette
rules so each sprite stays crisp at native HUD scale.
"""

from pathlib import Path

from PIL import Image


OUTPUT_DIR = Path(
    "src/main/resources/assets/oneinventorymanyregrets/textures/gui/sprites/hud/damage"
)

PALETTE = {
    "K": (24, 22, 26, 255),
    "D": (47, 51, 61, 255),
    "G": (82, 91, 105, 255),
    "L": (164, 177, 194, 255),
    "W": (231, 237, 245, 255),
    "R": (156, 24, 37, 255),
    "r": (226, 43, 55, 255),
    "p": (255, 111, 120, 255),
    "O": (174, 52, 3, 255),
    "o": (245, 91, 5, 255),
    "Y": (255, 184, 28, 255),
    "y": (255, 238, 111, 255),
    "B": (73, 42, 24, 255),
    "b": (126, 79, 42, 255),
    "T": (184, 119, 65, 255),
    "N": (9, 57, 120, 255),
    "U": (18, 105, 184, 255),
    "u": (48, 157, 226, 255),
    "C": (115, 209, 245, 255),
    "c": (218, 246, 255, 255),
    "P": (55, 12, 94, 255),
    "V": (103, 31, 162, 255),
    "v": (171, 68, 219, 255),
    "M": (226, 186, 246, 255),
    "E": (19, 83, 34, 255),
    "H": (45, 136, 55, 255),
    "h": (98, 190, 94, 255),
    "A": (0, 91, 89, 255),
    "Q": (0, 151, 167, 255),
    "q": (77, 208, 225, 255),
}

SPRITES = {
    "crush": (
        " KKKKKKK ",
        "KWWLLLLGK",
        "KWLLLLGGK",
        "KLLGGGGDK",
        " KKDDDKK ",
        "  KGGDK  ",
        "  KLLGK  ",
        " KLGGGDK ",
        " KKKKKKK ",
    ),
    "drown": (
        " KK      ",
        "KcCK     ",
        "KCuKKKK  ",
        " KKKccCK ",
        "  KcCuuuK",
        "  KCuUUuK",
        "  KuUUuCK",
        "   KuCCK ",
        "    KKK  ",
    ),
    "explosion": (
        "   K     ",
        "  KoK K  ",
        " KKoYKoK ",
        "KoYyyYoK ",
        "KoYyWyYoK",
        " KYYyyYoK",
        "KoYKKYOK ",
        " KK KoK  ",
        "     K   ",
    ),
    "fall": (
        "   L L   ",
        "   W W L ",
        "     W W ",
        " KKKK  W ",
        " KTbK    ",
        " KTTKKK  ",
        " KTTTTbK ",
        "yKBBbbbKy",
        "yYKKKKKYy",
    ),
    "fire": (
        "     K   ",
        "    KoK  ",
        "  KKoYK  ",
        " KoKoYK  ",
        "KoYoYyYK ",
        "KoYyyyYoK",
        "KoYyyyYOK",
        " KoYyyOK ",
        "  KKKKK  ",
    ),
    "freeze": (
        "    K    ",
        "   KCK   ",
        "  KCcCK  ",
        " KCKcKCK ",
        "KCccWcCuK",
        " KCKcKuK ",
        "  KCCuK  ",
        "   KuK   ",
        "    K    ",
    ),
    "generic": (
        " KKK KKK ",
        "KpprKrrrK",
        "KprrKrrrK",
        "KrrKKrrrK",
        "KrrKrrrRK",
        " KrrKrRK ",
        "  KKrRK  ",
        "   KrK   ",
        "    K    ",
    ),
    "lava": (
        "  KKKK   ",
        " KoYYoK  ",
        "KoYyyYoK ",
        "KoYYoYoK ",
        "KooYyyYoK",
        "KoYYoYYoK",
        " KOooYoOK",
        "  KOOooK ",
        "   KKKK  ",
    ),
    "lightning": (
        "    KKK  ",
        "   KyyYK ",
        "  KWyYK  ",
        " KWyYKKK ",
        "KyyyyyyYK",
        " KKKyYKK ",
        "  KyYK   ",
        "  KYK    ",
        "   K     ",
    ),
    "mace": (
        "     K   ",
        "    KWK  ",
        "   KLLGK ",
        "  KWLGDLK",
        "   KGGDK ",
        "  KTKLK  ",
        " KbK K   ",
        "KbK      ",
        " K       ",
    ),
    "magic": (
        "  KKKK   ",
        " KTTbBK  ",
        "  KWLK   ",
        " KWWLLK  ",
        "KMMvvvVK ",
        "KMvvvVVK ",
        "KvvvVVVK ",
        " KvvVVK  ",
        "  KKKK   ",
    ),
    "melee": (
        "      KKK",
        "     KWWK",
        "    KWWLK",
        " KKKWWLK ",
        "KyyWWLK  ",
        " KyYLK   ",
        " KbYYK   ",
        "KTbKYK   ",
        " KK K    ",
    ),
    "projectile": (
        "     KKKK",
        "    KWWWK",
        "     KWLK",
        "    KTKLK",
        " KKKbK K ",
        "KWWbK    ",
        " KGWK    ",
        "  KLK    ",
        "   K     ",
    ),
    "sonic": (
        "  K   K  ",
        " KqK KqK ",
        "KqQKKKQqK",
        "KqKKqKKqK",
        "KqKqcqKQK",
        "KQKKQKKQK",
        "KQAKKKAQK",
        " KQK KQK ",
        "  K   K  ",
    ),
    "starve": (
        "    KKK  ",
        "   KTTTK ",
        "  KTTBbbK",
        "  KTBbbBK",
        "  KbbbBK ",
        " KWWBBK  ",
        "KWLKKKK  ",
        " KLK     ",
        "  K      ",
    ),
    "thorns": (
        "   KKK K ",
        "  KhhEKHK",
        " KKhHEKHK",
        "KhKhHEHEK",
        "KHKHHEKK ",
        "KHHHHEK  ",
        " KKHHEK  ",
        "  KHEEK  ",
        "   KKK   ",
    ),
    "trident": (
        "    K  K ",
        "   KcKKcK",
        "   KqKqK ",
        "   KqqKK ",
        "   KQqqcK",
        "  KQKKKK ",
        " KQK     ",
        "KAK      ",
        " K       ",
    ),
    "void": (
        "  KKKKK  ",
        " KMMvvvK ",
        "KMVVVVPvK",
        "KvVKKKPvK",
        "KvVKKKPVK",
        "KvVKKKPVK",
        "KvVPPPPVK",
        " KvvVVVK ",
        "  KKKKK  ",
    ),
    "wither": (
        "  KKKKK  ",
        " KGGDDDK ",
        "KGGDDDDDK",
        "KDWLDWLDK",
        "KDDDKDDDK",
        "KDDDDDDDK",
        " KDDDDDK ",
        " KDKDKDK ",
        "  KKKKK  ",
    ),
}


def render_sprite(rows: tuple[str, ...]) -> Image.Image:
    if len(rows) != 9 or any(len(row) != 9 for row in rows):
        raise ValueError(f"Sprite must be exactly 9x9: {rows!r}")
    image = Image.new("RGBA", (9, 9), (0, 0, 0, 0))
    pixels = image.load()
    for y, row in enumerate(rows):
        for x, symbol in enumerate(row):
            if symbol != " ":
                pixels[x, y] = PALETTE[symbol]
    return image


def main() -> None:
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, rows in SPRITES.items():
        render_sprite(rows).save(OUTPUT_DIR / f"{name}.png", optimize=True)


if __name__ == "__main__":
    main()
