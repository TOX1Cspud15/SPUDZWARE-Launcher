"""Composite the actual host Canvas panel onto the actual mesh's software preview.
No fabricated headset result: this omits device lighting, animation and account skin.
"""
from pathlib import Path
from PIL import Image
R=Path(__file__).resolve().parents[2];D=R/'Reports/deck4098'
scene=Image.open(D/'SCENE.ppm').convert('RGBA');scene.save(D/'SCENE.png')
panel=Image.open(D/'HOME_PANEL.png').convert('RGBA')
width=round(2.8/2.4*540);height=round(width*720/1280)
panel=panel.resize((width,height),Image.Resampling.LANCZOS)
scene.alpha_composite(panel,((scene.width-width)//2,(scene.height-height)//2))
scene.convert('RGB').save(D/'LAUNCHER_HOST_PREVIEW.png')
print('Offline launcher preview saved; not a headset capture.')
