"""Build-time helper: slices the supplied icon artwork into Android launcher resources (adaptive foreground + legacy PNGs)."""
import sys, os, numpy as np
from PIL import Image, ImageDraw
src, res = sys.argv[1], sys.argv[2]
im = Image.open(src).convert('RGB'); a = np.array(im).astype(float)
H, W, _ = a.shape
# art window: the gold book only (outside the teal rounded square is white and is never used)
x0, x1, y0, y1 = 100, 1180, 250, 1030
win = a[y0:y1, x0:x1]
# per-row background estimate sampled left of the artwork inside the teal tile
bg = np.stack([np.median(a[y0:y1, 60:90], axis=1)] * (x1 - x0), axis=1)
alpha = np.clip((win[:, :, 0] - bg[:, :, 0] - 20) / 140.0, 0, 1)
gold = np.array([250.0, 200.0, 110.0])
safe = alpha.copy()
with np.errstate(divide='ignore', invalid='ignore'):
    rgb = np.where(alpha[..., None] > 0.02, (win - (1 - alpha[..., None]) * bg) / np.maximum(alpha[..., None], 0.02), gold)
rgb = np.clip(rgb, 0, 255)
ys, xs = np.where(alpha > 0.15)
bx0, bx1, by0, by1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
art = np.dstack([rgb, alpha * 255]).astype(np.uint8)[by0:by1, bx0:bx1]
aw, ah = art.shape[1], art.shape[0]
art_im = Image.fromarray(art, 'RGBA')
print('art bbox', aw, ah)
dens = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
for d, k in dens.items():
    os.makedirs(f'{res}/mipmap-{d}', exist_ok=True)
    S = int(108 * k)
    # adaptive safe zone is a 66dp circle: keep the art's diagonal within 64dp
    diag = (aw ** 2 + ah ** 2) ** 0.5
    sc = (64 * k) / diag
    w, h = max(1, int(aw * sc)), max(1, int(ah * sc))
    fg = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    fg.paste(art_im.resize((w, h), Image.LANCZOS), ((S - w) // 2, (S - h) // 2))
    fg.save(f'{res}/mipmap-{d}/ic_launcher_foreground.png')
    # legacy icon: the full teal tile, 48dp
    tile = im.crop((37, 39, 1244, 1242)).resize((int(48 * k), int(48 * k)), Image.LANCZOS)
    m = Image.new('L', tile.size, 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, tile.size[0] - 1, tile.size[1] - 1), radius=int(tile.size[0] * 0.22), fill=255)
    out = Image.new('RGBA', tile.size, (0, 0, 0, 0)); out.paste(tile, (0, 0), m); out.save(f'{res}/mipmap-{d}/ic_launcher.png')
