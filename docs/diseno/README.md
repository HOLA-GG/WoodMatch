# Dirección visual de WoodMatch

**Concepto elegido (2026-12-25): B — pin-match.**
Un pin de ubicación hecho de dos piezas de madera que encajan: cuenta a la vez
*dónde* está la madera y el *match* entre quien la ofrece y quien la necesita.

## Archivos

| Archivo | Uso |
|---|---|
| `app/src/main/res/drawable/ic_woodmatch_pin.xml` | Vector Android listo para usar como símbolo/ícono en pantallas y pines del mapa |
| `docs/diseno/icono-concepto-b.svg` | Misma marca en SVG para documentos, dashboard y presentaciones |

## Paleta

- Verde bosque `#1E5B3A` (pin, marca principal)
- Madera clara `#B07A45` y madera oscura `#7A4E2D` (piezas)
- Crema `#F4E9D8` (fondo interior)

## Pendiente para el cambio completo

- [ ] Generar el ícono adaptativo de launcher (`mipmap-anydpi-v26`) a partir de este vector
- [x] Usar el pin-match como marcador en el mapa (hecho en el PR #28, fusionado el 2026-12-28, con pines por estado)
- [ ] Aplicar la paleta a pantallas: inicio/mapa, publicar oferta, pase QR, álbum botánico
- [x] Registrar el cambio en el CHANGELOG (entrada del PR #28)
