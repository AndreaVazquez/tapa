# Tapa — 3D models / modelos 3D

![Tapa models](../docs/img/stl-preview.png)

A 36 × 36 × 12 mm squircle with a padlock engraved on top and a slot for a **25 mm NFC sticker** (NTAG213/215).
Un squircle de 36 × 36 × 12 mm con un candado grabado arriba y hueco para una **pegatina NFC de 25 mm** (NTAG213/215).

| File / Archivo | What it is / Qué es |
|---|---|
| `tapa-onepiece.stl` | **Recommended.** One piece with a closed cavity at Z 8.8–10.0 mm. Add a **pause at the start of the layer at Z = 10.2 mm** (0.2 mm layers), drop the sticker in and resume. · **Recomendado.** Una sola pieza con cavidad cerrada en Z 8,8–10,0 mm. Añade una **pausa al empezar la capa de Z = 10,2 mm** (capas de 0,2), mete la pegatina y reanuda. |
| `tapa-body.stl` + `tapa-lid.stl` | No pauses. Glue the sticker to the bottom of the slot and the lid on top (print the lid in another colour, logo up). · Sin pausas. Pega la pegatina al fondo del hueco y encima la tapita (imprímela en otro color, con el logo hacia arriba). |

## Printing tips / Consejos

- PLA or PETG. **No metal-filled filament**: it blocks NFC. · PLA o PETG. **Nada de filamento con metal**: bloquea el NFC.
- 3–4 perimeters, 40 %+ infill so it has some weight. · 3–4 perímetros, relleno del 40 % o más para que pese un poco.
- Turn off ironing on the pause layer. · Desactiva el *ironing* en la capa de la pausa.
- Trick: change filament at Z = 11.6 mm and the padlock stands out in another colour. · Truco: cambia de filamento en Z = 11,6 mm y el candado contrasta en otro color.

## Changing the size / Cambiar las medidas

Edit the constants at the top of `make_tapa.py` and run: · Edita las constantes al principio de `make_tapa.py` y ejecuta:

```sh
pip install numpy manifold3d
python3 make_tapa.py
```

## License / Licencia

The models and `make_tapa.py` are licensed under [CC BY-SA 4.0](LICENSE): you can print, sell and modify them as long as you credit Tapa and share your changes under the same licence.
Los modelos y `make_tapa.py` tienen licencia [CC BY-SA 4.0](LICENSE): puedes imprimirlos, venderlos y modificarlos citando a Tapa y compartiendo tus cambios con la misma licencia.
