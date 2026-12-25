# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 ferlagod
# Mis Libros — https://github.com/MisApps-labs/mis_libros
"""Dibuja el logo de Mis Libros y genera todos los iconos a partir de él.

Uso, desde la raíz del proyecto:   python3 tools/generate_icons.py
Necesita Pillow (pip install pillow).

El logo sigue el estilo de Mis Apps: fondo crema, una mancha de color, un dibujo de línea blanca y
el nombre con letras gordas. Está definido una sola vez, como una lista de trazos en un lienzo de
512 x 512. Si cambias un número aquí y vuelves a lanzar el script, cambian a la vez el icono de
Android, el SVG y las imágenes de la tienda.
"""
import math
import os
import re
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
STORE = os.path.join(ROOT, "fastlane", "metadata", "android", "es-ES", "images")

PLUM, WHITE, CREAM, GOLD = "#A0526D", "#FFFFFF", "#FFFBF5", "#FFD9A0"

BLOB = ("M262,38 C330,36 392,84 428,134 C456,174 468,214 468,252 C468,336 424,404 376,434 "
        "C338,460 300,468 260,468 C190,470 112,440 70,394 C44,364 33,326 34,284 "
        "C36,214 66,132 120,86 C160,52 214,40 262,38 Z")

# Cada letra se dibuja en un cuadro de 1 x 1: ancho relativo y trazos.
LETTERS = {
    "M": (0.95, ["M0,1 L0.06,0 L0.5,0.66 L0.94,0 L1,1"]),
    "I": (0.0, ["M0,0 L0,1"]),
    "S": (0.62, ["M0.94,0.15 C0.74,-0.05 0.08,-0.06 0.07,0.25 C0.06,0.56 0.97,0.42 0.96,0.74 C0.94,1.07 0.2,1.05 0,0.84"]),
    "L": (0.52, ["M0,0 L0,1 L1,1"]),
    "B": (0.6, ["M0,1 L0,0 C0.6,-0.03 0.88,0.05 0.88,0.24 C0.88,0.42 0.5,0.47 0,0.47 C0.7,0.45 1,0.55 1,0.74 C1,0.97 0.6,1.02 0,1"]),
    "R": (0.62, ["M0,1 L0,0 C0.65,-0.03 0.95,0.06 0.95,0.27 C0.95,0.5 0.5,0.56 0,0.55", "M0.45,0.55 L1,1"]),
    "O": (0.78, ["M0.5,0 C0.78,0 1,0.22 1,0.5 C1,0.78 0.78,1 0.5,1 C0.22,1 0,0.78 0,0.5 C0,0.22 0.22,0 0.5,0 Z"]),
}


def transform(path, fn):
    """Aplica fn(x, y) a todos los puntos de un trazo escrito como en SVG."""
    return re.sub(r"(-?[\d.]+),(-?[\d.]+)", lambda m: "%.1f,%.1f" % fn(float(m[1]), float(m[2])), path)


def word(text, cx, top, height, width, gap):
    total = sum(LETTERS[c][0] * height for c in text) + gap * (len(text) - 1)
    x, out = cx - total / 2, []
    for c in text:
        w, strokes = LETTERS[c]
        out += [("stroke", transform(s, lambda a, b: (x + a * w * height, top + b * height)), WHITE, width) for s in strokes]
        x += w * height + gap
    return out


def box(x0, y0, x1, y1, r=6):
    return (f"M{x0+r},{y0} L{x1-r},{y0} C{x1},{y0} {x1},{y0} {x1},{y0+r} L{x1},{y1-r} C{x1},{y1} {x1},{y1} {x1-r},{y1} "
            f"L{x0+r},{y1} C{x0},{y1} {x0},{y1} {x0},{y1-r} L{x0},{y0+r} C{x0},{y0} {x0},{y0} {x0+r},{y0} Z")


def rotated(path, deg, cx, cy):
    a = math.radians(deg)
    return transform(path, lambda x, y: (cx + (x - cx) * math.cos(a) - (y - cy) * math.sin(a), cy + (x - cx) * math.sin(a) + (y - cy) * math.cos(a)))


def star(cx, cy, r):
    pts = [(cx + (r if i % 2 == 0 else r * 0.45) * math.sin(i * math.pi / 5), cy - (r if i % 2 == 0 else r * 0.45) * math.cos(i * math.pi / 5)) for i in range(10)]
    return "M" + " L".join("%.1f,%.1f" % p for p in pts) + " Z"


def art():
    """Estante con tres libros de pie y uno apoyado, y una estrella encima."""
    s = [("stroke", box(150, 126, 188, 254), WHITE, 10), ("stroke", "M150,152 L188,152", WHITE, 7),
         ("stroke", box(188, 104, 222, 254), WHITE, 10), ("stroke", "M205,130 L205,176", WHITE, 7),
         ("stroke", box(222, 140, 264, 254), WHITE, 10), ("stroke", "M222,228 L264,228", WHITE, 7),
         ("stroke", rotated(box(303, 126, 337, 254), -17, 303, 254), WHITE, 10),
         ("stroke", "M124,262 L388,262", WHITE, 12),
         ("fill", star(374, 158, 26), GOLD, 0)]
    return s + word("MIS", 256, 290, 34, 11, 17) + word("LIBROS", 254, 346, 50, 15, 21)


# --- Salidas ---------------------------------------------------------------

def points(path, steps=24):
    """Convierte las curvas en muchos segmentos cortos para que Pillow los pueda dibujar."""
    subs, cur = [], []
    for cmd, args in re.findall(r"([MLCZ])([^MLCZ]*)", path):
        p = [tuple(map(float, q.split(","))) for q in args.split()]
        if cmd == "M":
            cur = [p[0]]; subs.append(cur)
        elif cmd == "L":
            cur += p
        elif cmd == "C":
            for i in range(0, len(p), 3):
                a, (b, c, d) = cur[-1], p[i:i + 3]
                for k in range(1, steps + 1):
                    t = k / steps; u = 1 - t
                    cur.append(tuple(u**3 * a[j] + 3*u*u*t * b[j] + 3*u*t*t * c[j] + t**3 * d[j] for j in (0, 1)))
        else:
            cur.append(cur[0])
    return subs


def render(px, shapes, scale=1.0, background=None, size=None):
    ss = 4  # se dibuja 4 veces más grande y se reduce: así los bordes salen suaves
    w, h = size or (px, px)
    im = Image.new("RGBA", (w * ss, h * ss), background or (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    k = px * ss / 512 * scale
    ox = oy = px * ss * (1 - scale) / 2
    for kind, path, color, width in shapes:
        for sub in points(path):
            pts = [(ox + x * k, oy + y * k) for x, y in sub]
            if kind == "fill":
                d.polygon(pts, fill=color)
            else:
                r = width * k / 2
                d.line(pts, fill=color, width=round(2 * r))
                for x, y in pts:
                    d.ellipse((x - r, y - r, x + r, y + r), fill=color)
    return im.resize((w, h), Image.LANCZOS)


XML = '<?xml version="1.0" encoding="utf-8"?>\n<!--\n  SPDX-License-Identifier: GPL-3.0-or-later\n  Copyright (C) 2026 ferlagod\n  Generado por tools/generate_icons.py: no lo edites a mano.\n-->\n'


def vector(shapes, scale, mono=False):
    t = 512 * (1 - scale) / 2
    out = [XML + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="108dp"\n    android:height="108dp"\n    android:viewportWidth="512"\n    android:viewportHeight="512">',
           f'    <group android:scaleX="{scale}" android:scaleY="{scale}" android:translateX="{t:.2f}" android:translateY="{t:.2f}">']
    for kind, path, color, width in shapes:
        c = WHITE if mono else color
        if kind == "fill":
            out.append(f'        <path android:fillColor="{c}" android:pathData="{path}" />')
        else:
            out.append(f'        <path android:strokeColor="{c}" android:strokeWidth="{width}" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{path}" />')
    return "\n".join(out + ["    </group>", "</vector>", ""])


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


def main():
    circle = ("fill", "M256,0 C397.4,0 512,114.6 512,256 C512,397.4 397.4,512 256,512 C114.6,512 0,397.4 0,256 C0,114.6 114.6,0 256,0 Z", CREAM, 0)
    logo = [("fill", BLOB, PLUM, 0)] + art()

    draw = os.path.join(RES, "drawable")
    write(f"{draw}/ic_launcher_foreground.xml", vector(logo, 0.72))
    write(f"{draw}/ic_launcher_monochrome.xml", vector(art(), 0.72, mono=True))
    # En la pantalla de arranque Android solo enseña un círculo de 2/3 del dibujo.
    write(f"{draw}/ic_splash_logo.xml", vector([circle] + logo, 0.64))
    adaptive = XML + '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@color/ic_launcher_background" />\n    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n'
    for name in ("ic_launcher", "ic_launcher_round"):
        write(f"{RES}/mipmap-anydpi/{name}.xml", adaptive)

    svg = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" role="img" aria-label="Mis Libros">']
    for kind, path, color, width in [circle] + logo:
        svg.append(f'<path d="{path}" fill="{color}"/>' if kind == "fill" else f'<path d="{path}" fill="none" stroke="{color}" stroke-width="{width}" stroke-linecap="round" stroke-linejoin="round"/>')
    write(f"{ROOT}/docs/img/logo.svg", "\n".join(svg + ["</svg>", ""]))

    os.makedirs(STORE, exist_ok=True)
    render(512, logo, 0.98, CREAM).convert("RGB").save(f"{STORE}/icon.png", optimize=True)
    render(256, [circle] + logo).save(f"{ROOT}/docs/img/logo.png", optimize=True)

    # Gráfico destacado de la tienda: logo a la izquierda, nombre y lema a la derecha.
    feature = Image.new("RGB", (1024, 500), CREAM)
    mark = render(420, logo)
    feature.paste(mark, (50, 40), mark)
    d = ImageDraw.Draw(feature)

    def font(size, weight):
        f = ImageFont.truetype(f"{RES}/font/outfit.ttf", size)
        f.set_variation_by_axes([weight])
        return f
    d.text((500, 150), "Mis Libros", font=font(88, 700), fill="#3A0B1E")
    d.text((504, 268), "Tus lecturas, en tu móvil", font=font(36, 500), fill="#8C4460")
    d.text((504, 316), "y en tu Nextcloud.", font=font(36, 500), fill="#8C4460")
    feature.save(f"{STORE}/featureGraphic.png", optimize=True)
    print("Iconos generados")


if __name__ == "__main__":
    main()
