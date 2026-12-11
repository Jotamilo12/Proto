# -*- coding: utf-8 -*-
"""Genera los iconos PNG de Proto.

La marca es una «p» trazada de un solo gesto: el palo sube y el anillo de
progreso da la vuelta (naranja -> ámbar -> lima -> menta). Las mismas medidas
están en android/app/src/main/res/drawable/ic_launcher_*.xml (lienzo de 108).
Requiere Pillow y NumPy.
"""
import math
import pathlib
import numpy as np
from PIL import Image, ImageDraw

AQUI = pathlib.Path(__file__).resolve().parent
OUT = AQUI / "assets"
OUT.mkdir(exist_ok=True)

# Geometría en el lienzo adaptativo de Android (108 x 108; zona segura r=33).
CX, CY, R, W = 54.0, 47.0, 15.0, 8.0     # anillo
SX, SY0, SY1 = 39.0, 76.0, 47.0           # palo de la p (abajo -> arriba)
FIN = 100.0                               # ángulo final del arco (grados, horario)

ARCO = [(0.00, "#a3e635"), (0.28, "#22d3a6"), (0.33, "#22d3a6"), (0.45, "#f97316"),
        (0.50, "#f97316"), (0.75, "#fbbf24"), (1.00, "#a3e635")]
PALO = ("#ef4f1a", "#f97316")             # abajo, arriba
FONDO = ("#18213f", "#070a14")            # arriba-izquierda, abajo-derecha


def rgb(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], dtype=np.float32)


def interp(t, stops):
    t = np.clip(t, 0, 1)
    out = np.zeros(t.shape + (3,), np.float32)
    for (a, ca), (b, cb) in zip(stops, stops[1:]):
        m = (t >= a) & (t <= b)
        k = ((t - a) / (b - a if b > a else 1))[m][:, None]
        out[m] = rgb(ca) * (1 - k) + rgb(cb) * k
    return out


def mascaras(S, u, ox, oy):
    """Máscaras del arco y del palo en coordenadas de píxel (u píxeles por unidad)."""
    P = lambda x, y: ((x - ox) * u, (y - oy) * u)
    arco = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(arco)
    cx, cy = P(CX, CY)
    ro = (R + W / 2) * u
    caja = [cx - ro, cy - ro, cx + ro, cy + ro]
    d.arc(caja, 180, 360, fill=255, width=round(W * u))
    d.arc(caja, 0, FIN, fill=255, width=round(W * u))
    for ang in (180.0, FIN):
        ex, ey = P(CX + R * math.cos(math.radians(ang)), CY + R * math.sin(math.radians(ang)))
        rr = W / 2 * u
        d.ellipse([ex - rr, ey - rr, ex + rr, ey + rr], fill=255)
    palo = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(palo)
    x0, y0 = P(SX, SY0)
    x1, y1 = P(SX, SY1)
    rr = W / 2 * u
    d.rectangle([x0 - rr, y1, x0 + rr, y0], fill=255)
    # Solo el extremo inferior es redondo: arriba el palo se funde con el anillo.
    d.ellipse([x0 - rr, y0 - rr, x0 + rr, y0 + rr], fill=255)
    return arco, palo


def capa_marca(S, u, ox, oy):
    arco, palo = mascaras(S, u, ox, oy)
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx, cy = (CX - ox) * u, (CY - oy) * u
    ang = (np.degrees(np.arctan2(yy - cy, xx - cx)) + 360) % 360
    col_arco = interp(ang / 360.0, ARCO)
    py0, py1 = (SY0 - oy) * u, (SY1 - oy) * u
    t = (py0 + W / 2 * u - yy) / ((py0 - py1) + W / 2 * u)
    col_palo = interp(t, [(0, PALO[0]), (1, PALO[1])])
    a_arco = np.asarray(arco, np.float32)[..., None] / 255
    a_palo = np.asarray(palo, np.float32)[..., None] / 255
    color = col_arco * a_arco * (1 - a_palo) + col_palo * a_palo
    alfa = a_arco + a_palo * (1 - a_arco)
    color = np.where(alfa > 0, color / np.maximum(alfa, 1e-6), 0)
    return np.dstack([color, alfa * 255]).clip(0, 255).astype(np.uint8)


def fondo(S, u, ox, oy):
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    t = ((xx + yy) / (2 * S))
    base = interp(t, [(0, FONDO[0]), (1, FONDO[1])])
    gx, gy = (84 - ox) * u, (20 - oy) * u
    dist = np.sqrt((xx - gx) ** 2 + (yy - gy) ** 2) / (60 * u)
    brillo = np.clip(1 - dist, 0, 1)[..., None] ** 2 * 0.28
    base = base * (1 - brillo) + rgb("#f97316") * brillo
    return np.dstack([base, np.full((S, S), 255, np.float32)]).astype(np.uint8)


def icono(lado, vista=72.0, con_fondo=True, esquinas=0.0):
    """vista: unidades visibles del lienzo de 108 (72 = lo que muestra el lanzador)."""
    S = lado * 4
    u = S / vista
    o = (108 - vista) / 2
    marca = Image.fromarray(capa_marca(S, u, o, o), "RGBA")
    if con_fondo:
        img = Image.fromarray(fondo(S, u, o, o), "RGBA")
        img.alpha_composite(marca)
        if esquinas:
            m = Image.new("L", (S, S), 0)
            ImageDraw.Draw(m).rounded_rectangle([0, 0, S - 1, S - 1], radius=S * esquinas, fill=255)
            img.putalpha(m)
    else:
        img = marca
    return img.resize((lado, lado), Image.LANCZOS)


if __name__ == "__main__":
    salidas = [
        (180, dict(), "icono-180.png"),
        (192, dict(), "icono-192.png"),
        (512, dict(), "icono-512.png"),
        (512, dict(vista=108.0), "icono-512-mask.png"),
        (512, dict(esquinas=0.23), "icono-512-redondeado.png"),
        (128, dict(vista=56.0, con_fondo=False), "marca-128.png"),
    ]
    for lado, opciones, nombre in salidas:
        p = OUT / nombre
        icono(lado, **opciones).save(p, "PNG", optimize=True)
        print("%9d  %s" % (p.stat().st_size, nombre))
