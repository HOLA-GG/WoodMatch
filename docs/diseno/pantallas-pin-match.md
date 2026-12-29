# Propuestas de pantallas — dirección pin-match

Coherentes con el concepto B elegido el 2026-12-25: pin de ubicación hecho de
piezas de madera que encajan. Paleta: verde bosque `#1E5B3A`, madera clara
`#B07A45`, madera oscura `#7A4E2D`, crema `#F4E9D8`. Son propuestas para
decidir, no pantallas implementadas.

> **Actualización 2026-12-29:** el PR #28 (fusionado el 2026-12-28) ya
> implementó pantallas del piloto, navegación y pines del mapa; estas
> propuestas quedan como referencia para contrastar con lo implementado,
> no como tarea pendiente de aplicar tal cual.

## Principios

- El pin-match es el símbolo de «aquí hay madera para ti»: aparece como
  marcador del mapa, en estados vacíos y como remate de confirmaciones.
- Crema como fondo cálido, verde bosque para acciones principales y texto de
  marca, maderas para acentos y tipos de material. Contraste AA mínimo en
  texto; el foco visible no debe depender solo del color madera (ver UX-03 de
  la auditoría del dashboard: oscurecer el anillo de foco).
- Iconografía de línea redondeada, sin emojis como iconos de interfaz.

## Pantallas propuestas

1. **Inicio / mapa de Suba**
   - Mapa a pantalla completa con pines pin-match; el color de la pieza
     inferior indica tipo de material (poda, estiba, tabla, mueble) y un
     anillo distingue hallazgo (sin reserva) de oferta (reservable).
   - Tarjeta inferior deslizable con foto, distancia aproximada y estado;
     botón principal verde «Solicitar» solo en ofertas.
   - Estado vacío: pin-match grande en crema con «Aún no hay madera cerca».

2. **Publicar oferta / hallazgo**
   - Flujo por pasos con progreso de piezas que encajan (cada paso completa
     una pieza del pin).
   - Foto primero, luego tipo de material con fichas de madera, ubicación con
     pin arrastrable y aviso claro de qué ubicación se comparte.

3. **Detalle y solicitud**
   - Foto, descripción, generador, ventana de respuesta de 72 h visible como
     cuenta regresiva amable («responde antes del jueves»).
   - Confirmación de solicitud con el pin-match «encajando» (animación corta,
     respetando reducción de movimiento).

4. **Pase de retiro (QR / código)**
   - Tarjeta crema con borde de veta sutil, QR grande, código de 8 dígitos en
     tipografía monoespaciada y vigencia de 10 minutos con barra de tiempo.
   - Doble confirmación con dos piezas que se unen al confirmar ambas partes;
     comprobante final con el pin completo.

5. **Álbum botánico / escáner**
   - Marco de cámara con esquinas de madera, resultado con hoja y nombre de
     especie, nivel de confianza y fuente (Pl@ntNet/Gemini) sin prometer
     certeza.
   - Álbum como colección de fichas crema con la foto y la especie.

6. **Mi actividad**
   - Línea de tiempo por estado (solicitado, reservado, retirado) con
     mini-pines; comprobantes descargables PDF/JSON.

7. **Dashboard web**
   - Misma paleta y marca SVG (`icono-concepto-b.svg`) en la cabecera, sin
     partir símbolo y texto en tablet (UX-02); navegación colapsable en móvil
     (UX-04) y secciones deshabilitadas con etiqueta «Requiere iniciar
     sesión» cuando no hay sesión (UX-01).

## Pendientes de decisión

- [ ] Ícono adaptativo de launcher a partir del vector (fondo crema o verde).
- [ ] Pines por tipo de material: ¿color de pieza o icono interior?
- [ ] Aplicar paleta a temas claro/oscuro y estaciones existentes sin perder
      contraste.
- [ ] Registrar el cambio visual en `CHANGELOG.md` con su versión al
      implementarse.
