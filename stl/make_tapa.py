"""Genera los STL de la Tapa (squircle compacto con logo de candado) para una etiqueta NFC de 25 mm.

tapa-onepiece.stl -> una sola pieza, logo grabado arriba y cavidad interna cerrada:
                    pausa la impresión y mete la etiqueta.
tapa-body.stl     -> cuerpo con hueco escalonado arriba: etiqueta al fondo y encima la tapita.
tapa-lid.stl      -> tapita-moneda con el logo; imprímela en otro color y pégala en el hueco.

Requiere: pip install numpy manifold3d
"""
import math
import struct

import numpy as np
from manifold3d import CrossSection, JoinType, Manifold, Mesh

W = 36.0        # ancho/largo (mm)
H = 12.0        # alto (mm)
N_EXP = 5.0     # forma squircle (2 = elipse, más alto = más cuadrado)
SEG = 240       # resolución del contorno
FILLET = 2.0    # redondeo del canto superior
CHAMFER = 0.4   # chaflán inferior (evita la pata de elefante)

TAG_D = 26.5    # hueco de la etiqueta (25 mm + holgura)
TAG_T = 1.0     # grosor del hueco de la etiqueta
LOGO_DEPTH = 0.6

# Versión pausa: cavidad cerrada
CAV_T = 1.2     # alto de la cavidad
ROOF = 2.0      # plástico encima de la etiqueta (1,4 mm bajo el logo)

# Versión hueco + tapa
LID_T = 1.4     # grosor de la tapa
LID_D = 28.2    # diámetro de la tapa
LEDGE_D = 28.6  # diámetro del asiento de la tapa (0,2 mm de holgura por lado)


# ---------- cuerpo: squircle extruido con canto redondeado ----------

def squircle_ring():
    pts, nrm = [], []
    e = 2.0 / N_EXP
    a = W / 2
    for i in range(SEG):
        t = 2 * math.pi * i / SEG
        c, s = math.cos(t), math.sin(t)
        x = a * math.copysign(abs(c) ** e, c)
        y = a * math.copysign(abs(s) ** e, s)
        # normal = gradiente de |x|^n + |y|^n
        gx = math.copysign(abs(x) ** (N_EXP - 1), x)
        gy = math.copysign(abs(y) ** (N_EXP - 1), y)
        L = math.hypot(gx, gy)
        pts.append((x, y))
        nrm.append((gx / L, gy / L))
    return np.array(pts), np.array(nrm)


def inset_at(z):
    if z < CHAMFER:
        return CHAMFER - z
    z0 = H - FILLET
    if z > z0:
        return FILLET - math.sqrt(max(FILLET**2 - (z - z0) ** 2, 0.0))
    return 0.0


def body():
    pts, nrm = squircle_ring()
    zs = [0.0, CHAMFER] + [H - FILLET + FILLET * math.sin(math.pi / 2 * k / 12) for k in range(13)]
    verts = []
    for z in zs:
        d = inset_at(z)
        ring = pts - d * nrm
        verts += [(x, y, z) for x, y in ring]
    nz = len(zs)
    verts += [(0, 0, 0), (0, 0, H)]
    bot_c, top_c = nz * SEG, nz * SEG + 1
    tris = []
    for j in range(nz - 1):
        for i in range(SEG):
            a, b = j * SEG + i, j * SEG + (i + 1) % SEG
            c, d = a + SEG, b + SEG
            tris += [(a, b, d), (a, d, c)]
    top = (nz - 1) * SEG
    for i in range(SEG):
        tris.append((bot_c, (i + 1) % SEG, i))
        tris.append((top_c, top + i, top + (i + 1) % SEG))
    m = Mesh(vert_properties=np.array(verts, np.float32), tri_verts=np.array(tris, np.uint32))
    return Manifold(m)


# ---------- logo: candado minimalista ----------

def rounded_rect(w, h, r):
    return CrossSection.square((w - 2 * r, h - 2 * r), center=True).offset(r, JoinType.Round, circular_segments=48)


def logo_2d():
    bw, bh = 13.0, 10.0          # cuerpo del candado
    body_y = -3.5                # centro vertical del cuerpo
    R, t = 4.6, 1.7              # arco: radio exterior y grosor
    top_body = body_y + bh / 2
    arc_c = top_body + 2.4       # centro del arco

    lock = rounded_rect(bw, bh, 2.2).translate((0, body_y))
    ring = CrossSection.circle(R, 96) - CrossSection.circle(R - t, 96)
    upper = CrossSection.square((2 * R + 1, R + 1)).translate((-R - 0.5, 0))
    arc = (ring ^ upper).translate((0, arc_c))
    legs = (CrossSection.square((t, arc_c - top_body + 0.5)).translate((-R, top_body - 0.5))
            + CrossSection.square((t, arc_c - top_body + 0.5)).translate((R - t, top_body - 0.5)))
    # el ojo de la cerradura queda en relieve (no se graba)
    key = (CrossSection.circle(1.5, 48).translate((0, body_y + 0.9))
           + CrossSection.square((1.3, 3.2)).translate((-0.65, body_y - 2.6)))
    shape = (lock - key) + arc + legs
    # centrar verticalmente
    _, y0, _, y1 = shape.bounds()
    return shape.translate((0, -(y0 + y1) / 2))


def logo_cut(z_top):
    return logo_2d().extrude(LOGO_DEPTH + 0.5).translate((0, 0, z_top - LOGO_DEPTH))


def cyl(d, z0, z1, seg=160):
    return Manifold.cylinder(z1 - z0, d / 2, d / 2, circular_segments=seg).translate((0, 0, z0))


# ---------- piezas ----------

def pausa():
    c1 = H - ROOF
    c0 = c1 - CAV_T
    return body() - cyl(TAG_D, c0, c1) - logo_cut(H), (c0, c1)


def hueco():
    ledge0 = H - LID_T
    return body() - cyl(LEDGE_D, ledge0, H + 1) - cyl(TAG_D, ledge0 - TAG_T, ledge0 + 0.01)


def tapa():
    ch = 0.4
    disc = cyl(LID_D, 0, LID_T - ch) + Manifold.cylinder(
        ch, LID_D / 2, LID_D / 2 - ch, circular_segments=160).translate((0, 0, LID_T - ch))
    return disc - logo_cut(LID_T)


def write_stl(path, man):
    mesh = man.to_mesh()
    v = np.asarray(mesh.vert_properties)[:, :3].astype(np.float64)
    f = np.asarray(mesh.tri_verts)
    tri = v[f]
    n = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-12)
    with open(path, "wb") as fh:
        fh.write(b"Tapa - CC BY-SA 4.0".ljust(80, b" "))
        fh.write(struct.pack("<I", len(f)))
        rec = np.zeros(len(f), dtype=[("n", "<f4", 3), ("v", "<f4", (3, 3)), ("a", "<u2")])
        rec["n"], rec["v"] = n, tri
        fh.write(rec.tobytes())
    return len(f)


if __name__ == "__main__":
    p, (c0, c1) = pausa()
    for name, m in (("tapa-onepiece.stl", p), ("tapa-body.stl", hueco()), ("tapa-lid.stl", tapa())):
        lo, hi = np.array(m.bounding_box()[:3]), np.array(m.bounding_box()[3:])
        size = " × ".join(f"{x:.1f}" for x in hi - lo)
        print(f"{name}: {write_stl(name, m)} triángulos, {size} mm, {m.volume() / 1000:.1f} cm³, "
              f"manifold: {m.status().name}")
    print(f"Cavidad pausa: Z {c0:.1f}–{c1:.1f} mm")
