"""Rasterize palette variants of SPUDZWARE's existing vector world for all platforms.

Requires CairoSVG only when regenerating assets. Builds use the checked-in PNGs.
No external artwork, textures or runtime image service is used.
"""
from pathlib import Path
import re
import cairosvg

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'src/assets/world.svg'
OUTPUT = ROOT / 'native/shared/src/main/assets/instance-covers'
BASE = ['#5e82a1', '#c2ccd0', '#e0e4e3', '#151020',
        '#334b45', '#415c49', '#547257', '#505f70', '#647080', '#7c8790',
        '#456b85', '#507c94', '#668fa0', '#334f49', '#426555', '#587761',
        '#514b42', '#5d5648', '#78644d']
PALETTES = {
    'meadow': BASE,
    'twilight': ['#201b42', '#8271a9', '#d7c8f0', '#120e24',
                 '#393355', '#51426c', '#77628f', '#484762', '#666582', '#9a92b5',
                 '#333b71', '#4c568b', '#717db2', '#333451', '#4e486b', '#74638e',
                 '#47384e', '#5b4861', '#8e7091'],
    'mesa': ['#77538a', '#e6ad94', '#f4d7bd', '#241221',
             '#7e4947', '#ab6652', '#d79670', '#83544f', '#b57a65', '#e0b38a',
             '#3b6a78', '#508894', '#84afb5', '#4b5f50', '#6d7c59', '#9d9c70',
             '#674644', '#8c5e50', '#bd8663'],
    'frost': ['#354d7b', '#abcbd8', '#eaf4f6', '#10162d',
              '#3f647b', '#6a8f9e', '#c6dfe3', '#57758c', '#89a6b7', '#e3edf1',
              '#3f6c9c', '#6691b7', '#9ec3d8', '#335f6c', '#517e87', '#add2d3',
              '#42546c', '#637c91', '#a1baca'],
}

def main():
    source = SOURCE.read_text()
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for name, colors in PALETTES.items():
        palette = dict(zip(BASE, colors))
        svg = re.sub(r'#[0-9a-fA-F]{6}', lambda m: palette.get(m[0], m[0]), source)
        cairosvg.svg2png(bytestring=svg.encode(), write_to=str(OUTPUT / (name + '.png')),
                        output_width=768, output_height=432)
        print(name + '.png')

if __name__ == '__main__':
    main()
