"""The Pol 2.0 mark (#3 — Frosted Ceramic Liquid Glass 'P.' with luminous cobalt dot).

Drawn at high supersampling with diagonal ceramic glass gradient, internal blue
caustic bloom, Fresnel specular rim, obsidian 'P', and 3D cobalt glass orb.
Generates a Windows 11 taskbar-compatible .ico (BMP frames <256px, PNG for 256px).
"""
import io
import math
import os
import struct
import sys

from PIL import Image, ImageChops, ImageDraw, ImageFilter

INK = (21, 24, 32, 255)
PAPER = (246, 248, 252, 255)
COBALT = (45, 125, 255, 255)
OK_GREEN = (46, 213, 115, 255)
SIGNAL_RED = (238, 42, 36, 255)

_ICO_SIZES = (16, 20, 24, 32, 40, 48, 64, 128, 256)


def _lerp(a, b, t):
    return int(round(a + (b - a) * t))


def _lerp_rgb(c1, c2, t):
    return (_lerp(c1[0], c2[0], t), _lerp(c1[1], c2[1], t), _lerp(c1[2], c2[2], t), 255)


def _ceramic_bg(s: int, connected: bool) -> Image.Image:
    """Fast diagonal frosted-ceramic glass gradient + bottom-right blue caustic glow."""
    # Render smooth gradient at 128x128 and upscale bicubically (instant & zero banding)
    g = 128
    base = Image.new("RGBA", (g, g))
    px = base.load()
    if connected:
        c_top, c_mid, c_bot = (255, 255, 255), (234, 239, 245), (208, 217, 229)
    else:
        c_top, c_mid, c_bot = (176, 184, 196), (144, 152, 166), (112, 120, 134)

    cx, cy, cr = 0.74 * g, 0.72 * g, 0.48 * g
    for y in range(g):
        for x in range(g):
            t = min(1.0, max(0.0, (0.25 * x + 0.75 * y) / g))
            col = _lerp_rgb(c_top, c_mid, t / 0.55) if t < 0.55 else _lerp_rgb(c_mid, c_bot, (t - 0.55) / 0.45)
            if connected:
                dist = math.hypot(x - cx, y - cy)
                if dist < cr:
                    glow = ((1.0 - dist / cr) ** 1.7) * 0.36
                    col = (
                        _lerp(col[0], 59, glow),
                        _lerp(col[1], 138, glow),
                        _lerp(col[2], 255, glow),
                        255,
                    )
            px[x, y] = col
    return base.resize((s, s), Image.BICUBIC)


def _cobalt_orb(diameter: int, connected: bool) -> Image.Image:
    """3D backlit cobalt blue glass sphere with upper-left specular highlight."""
    g = max(32, min(128, diameter))
    orb = Image.new("RGBA", (g, g), (0, 0, 0, 0))
    px = orb.load()
    r = g / 2.0
    hx, hy = g * 0.35, g * 0.28
    c0 = (176, 218, 255) if connected else (196, 204, 216)
    c1 = (45, 125, 255) if connected else (130, 138, 152)
    c2 = (14, 68, 184) if connected else (82, 88, 100)
    for y in range(g):
        for x in range(g):
            d_center = math.hypot(x + 0.5 - r, y + 0.5 - r)
            if d_center > r:
                continue
            alpha = 255 if d_center <= r - 1.0 else int(max(0.0, (r - d_center)) * 255)
            t = min(1.0, math.hypot(x - hx, y - hy) / (g * 0.78))
            rgb = _lerp_rgb(c0, c1, t / 0.48) if t < 0.48 else _lerp_rgb(c1, c2, (t - 0.48) / 0.52)
            px[x, y] = (rgb[0], rgb[1], rgb[2], alpha)
    return orb.resize((diameter, diameter), Image.LANCZOS)


def _dot(draw, cx, cy, r, fill):
    draw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=fill)


def make_icon(size=256, small=None, connected=True, badge=False):
    """Logo #3: Frosted Ceramic Liquid Glass squircle + Obsidian 'P' + glowing Cobalt orb."""
    if small is None:
        small = size <= 24
    scale = 4 if size >= 128 else 8
    s = size * scale
    u = s / 120.0

    # Squircle mask
    mask = Image.new("L", (s, s), 0)
    md = ImageDraw.Draw(mask)
    rad = int(round(28 * u))
    pad = max(1, int(round(2 * u)))
    md.rounded_rectangle((pad, pad, s - 1 - pad, s - 1 - pad), radius=rad, fill=255)

    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    bg = _ceramic_bg(s, connected)
    img.paste(bg, (0, 0), mask)

    # Top specular glass meniscus + Fresnel outer rim
    rim_layer = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rim_layer)
    # Soft white upper highlight sheen
    rd.rounded_rectangle((pad + u, pad + u, s - 1 - pad - u, int(58 * u)), radius=rad, fill=(255, 255, 255, 58 if connected else 34))
    rim_layer = Image.composite(rim_layer, Image.new("RGBA", (s, s), (0, 0, 0, 0)), mask)
    img = Image.alpha_composite(img, rim_layer)

    # Crisp glass rim stroke (bright top, subtle dark refractive bottom)
    d = ImageDraw.Draw(img)
    rim_w = max(2, int(round(2.4 * u)))
    d.rounded_rectangle((pad, pad, s - 1 - pad, s - 1 - pad), radius=rad, outline=(100, 116, 139, 95), width=rim_w)
    d.rounded_rectangle((pad + rim_w // 2, pad + rim_w // 2, s - 1 - pad - rim_w // 2, s - 1 - pad - rim_w // 2),
                        radius=max(1, rad - 1), outline=(255, 255, 255, 220 if connected else 140), width=max(1, rim_w // 2))

    # Draw geometric 'P' onto an isolated transparent layer so inner cutout stays clean over gradient!
    p_layer = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    pd = ImageDraw.Draw(p_layer)
    sw = (14.4 if small else 12.5) * u
    r = sw / 2.0
    p_col = INK if connected else (25, 29, 38, 255)

    cx, cy, R = 61 * u, 52.5 * u, 19.5 * u
    ro, ri = R + r, R - r
    pd.pieslice((cx - ro, cy - ro, cx + ro, cy + ro), 270, 90, fill=p_col)
    if ri > 0:
        pd.pieslice((cx - ri, cy - ri, cx + ri, cy + ri), 270, 90, fill=(0, 0, 0, 0))
        pd.rectangle((cx - 2, cy - ri, cx + 1, cy + ri), fill=(0, 0, 0, 0))

    x_stem, y_top, y_bot, y_mid, x_ret = 34 * u, 33 * u, 87 * u, 72 * u, 47 * u
    pd.rectangle((x_stem, y_top - r, cx + 1, y_top + r), fill=p_col)
    pd.rectangle((x_ret, y_mid - r, cx + 1, y_mid + r), fill=p_col)
    _dot(pd, x_ret, y_mid, r, p_col)
    pd.rectangle((x_stem - r, y_top, x_stem + r, y_bot), fill=p_col)
    _dot(pd, x_stem, y_top, r, p_col)
    _dot(pd, x_stem, y_bot, r, p_col)

    img = Image.alpha_composite(img, p_layer)

    # 3D Luminous Liquid Cobalt orb at (85, 81)
    dot_r = (10.4 if small else 9.6) * u
    diam = max(4, int(round(dot_r * 2)))
    orb = _cobalt_orb(diam, connected)
    ox = int(round(85 * u - diam / 2))
    oy = int(round(81 * u - diam / 2))
    img.alpha_composite(orb, (ox, oy))

    if badge:
        bd = ImageDraw.Draw(img)
        br = 18 * u
        bx, by = 96 * u, 24 * u
        _dot(bd, bx, by, br * 1.25, PAPER)
        _dot(bd, bx, by, br, SIGNAL_RED if connected else COBALT)

    return img.resize((size, size), Image.LANCZOS)


def _ico(frames):
    """An .ico with plain bitmaps below 256 px and PNG only for 256 (Windows 11 taskbar fix)."""
    blobs = []
    for img in frames:
        w, h = img.size
        if w >= 256:
            buf = io.BytesIO()
            img.save(buf, format="PNG")
            blobs.append(buf.getvalue())
            continue
        rows = img.transpose(Image.FLIP_TOP_BOTTOM).tobytes("raw", "BGRA")
        mask = bytes(((w + 31) // 32) * 4 * h)
        header = struct.pack("<IiiHHIIiiII", 40, w, h * 2, 1, 32, 0, len(rows) + len(mask), 0, 0, 0, 0)
        blobs.append(header + rows + mask)
    out = struct.pack("<HHH", 0, 1, len(frames))
    offset = 6 + 16 * len(frames)
    for img, blob in zip(frames, blobs):
        w, h = img.size
        out += struct.pack("<BBBBHHII", w % 256, h % 256, 0, 0, 1, 32, len(blob), offset)
        offset += len(blob)
    return out + b"".join(blobs)


def icon_file(force=False):
    """Path of pol-glass.ico next to this module (or executable when frozen), written on first use.

    Using a distinct filename busts Windows 11 Explorer's path-keyed icon cache immediately.
    """
    if getattr(sys, "frozen", False):
        base = os.path.dirname(sys.executable)
    else:
        base = os.path.dirname(os.path.abspath(__file__))
    path = os.path.join(base, "pol-glass.ico")
    legacy = os.path.join(base, "pol.ico")
    if force or not os.path.exists(path):
        blob = _ico([make_icon(size) for size in _ICO_SIZES])
        try:
            with open(path, "wb") as fh:
                fh.write(blob)
            with open(legacy, "wb") as fh:
                fh.write(blob)
        except OSError:
            fallback = os.path.join(os.environ.get("LOCALAPPDATA", "."), "Pol")
            os.makedirs(fallback, exist_ok=True)
            path = os.path.join(fallback, "pol-glass.ico")
            if force or not os.path.exists(path):
                with open(path, "wb") as fh:
                    fh.write(blob)
    return path
