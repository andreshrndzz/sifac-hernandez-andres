# Evidencia de la Entrega 2 — SIFAC con los tres componentes en red

**Estudiante:** Andrés Hernández · **Fecha de la corrida:** 15 de diciembre de 2026

Las salidas completas, sin editar, están en [`evidencia/entrega2/`](evidencia/entrega2/).
El padrón se levantó con el archivo **sintético** del paquete de arranque (3 000
electores): no se incluyen datos reales del padrón. El tipo de cambio se consultó en
vivo al servicio SDDE del BCCR con un token que **no** está en el repositorio.

| Archivo | Qué muestra |
|---------|-------------|
| `1_padron.txt` | Servidor de Padrón: un hilo por consulta |
| `2_central.txt` | Servidor Central: un hilo por conexión, consecutivos `CEN-000001`… |
| `3_caja01_normal.txt` | Caja 1: factura en dólares con deshacer, nota de crédito, proforma, cierre, orden por monto y búsqueda binaria |
| `4_simulador.txt` | 5 cajas simultáneas contra el central (requisitos 12 y 13) |
| `5_caja01_padron_bccr_caidos.txt` | Padrón apagado y BCCR sin respuesta: la caja sigue con el último dato y avisa |
| `6_central_reiniciado.txt` / `7_caja02_central_caido.txt` | Central caído: la caja encola, reintenta y entrega cuando el central vuelve |
| `8_central_documentos.txt` | Archivo de documentos del central (86 registros, consecutivos sin huecos ni repetidos) |
| `9_demo_consecutivo.txt` | Condición de carrera del consecutivo provocada y corregida |

Para reproducirla, siga el orden de arranque del [README](README.md).

---

## Requisito 10: la caja obtiene el nombre consultando el padrón por socket

```text
Opcion: Cedula del cliente: Forma de pago (CONTADO/CREDITO): CLIENTE | 104560789 | BRYAN ALEJANDRO VEGA RONDON
```
```text
[servidor] hilo creado cliente-1 estado NEW
[servidor] hilo arrancado cliente-1 estado RUNNABLE
[cliente-1] atendiendo
[cliente-1] respondio 104560789
[cliente-1] termino
```

## Requisito 11: la caja envía al central por socket y recibe confirmación

El hilo `consumidor-cola-envio` de la caja toma cada documento de la `ColaEnvio`
propia, lo envía y guarda el consecutivo que devuelve el central:

```text
[18:39:34.504][caja-conexion-1] CAJA-01@20261215-183931/FC-001 (FacturaContado) -> ACEPTADO CEN-000001
[18:39:35.984][caja-conexion-2] CAJA-01@20261215-183931/NC-001 (NotaCredito) -> ACEPTADO CEN-000002
[18:39:37.498][caja-conexion-3] CAJA-01@20261215-183931/PRO-001 (Proforma) -> ACEPTADO CEN-000003
```
```text
--- CIERRE DE CAJA DEL DIA (CAJA-01) ---
FC-001    FacturaContado      18786.25 | CEN-000001  | ENVIADO
NC-001    NotaCredito         -3390.00 | CEN-000002  | ENVIADO
PRO-001   Proforma          6780000.00 | CEN-000003  | ENVIADO
Cierre de caja total (sin rechazados): CRC 6795396.25
```

## Requisitos 12 y 13: varias cajas a la vez, consecutivo e inventario consistentes

`SimuladorCajas`: 5 cajas, cada una con su propio servicio, cola e hilo consumidor,
emiten 20 ventas de 1 unidad de `PNT-03` (80 en el central) **al mismo tiempo**:

```text
=== SIMULADOR: 5 cajas x 20 documentos de 1 unidad de PNT-03 (stock en el central: 80) ===
...
Aceptados: 80 | Rechazados por stock: 20 | Pendientes: 0
Consecutivos distintos: 80 (debe ser igual a aceptados)
Stock en el central: 80 -> 0 (debe bajar exactamente 80)
RESULTADO: CONSISTENTE
```

Antes y después (`DemoConsecutivoCentral`, 10 cajas × 10 documentos):

```text
--- 1. ASIGNACION SIN SINCRONIZAR (condicion de carrera provocada) ---
Consecutivos entregados: 100
Consecutivos distintos:  11   <-- 89 DOCUMENTOS CON NUMERO REPETIDO

--- 2. ServicioCentral.registrar() SYNCHRONIZED (corregido) ---
Consecutivos entregados: 100
Consecutivos distintos:  100   <-- SIN REPETIDOS
Stock de CLV-02 en el central: 500 -> 400 (bajo exactamente 100)
```

**Qué protege `synchronized` en `ServicioCentral.registrar`:** el consecutivo, la
tabla de documentos ya registrados (idempotencia) y el inventario de todas las líneas
del documento (todo o nada) deben cambiar juntos. La lectura y escritura del socket
ocurre fuera de ese método, en el hilo de cada conexión, por eso una caja lenta no
bloquea a las demás.

## Requisito 14: facturar en dólares con el tipo de cambio del BCCR

```text
Opcion: Documento FC-001 facturado en dolares. Tipo de cambio de venta: 445.11 (2026-12-15)
Total actual: CRC 18786.25 = USD 42.21
```
```text
Total en dolares: USD 42.21 (tipo de cambio de venta 445.11)
Consecutivo del central: CEN-000001
```

## Requisito 15: degradación con gracia

**Padrón apagado:** con una cédula ya consultada se usa el último nombre conocido; con
una cédula nueva la venta continúa con el nombre pendiente. En ambos casos se avisa.

```text
>>> AVISO: Padron no disponible (... Connection refused ...). Se usa el ultimo nombre conocido para 104560789.
CLIENTE | 104560789 | BRYAN ALEJANDRO VEGA RONDON
>>> AVISO: Padron no disponible (...) y la cedula 305670123 no esta en el cache. Se continua con el nombre pendiente.
CLIENTE | 305670123 | (NOMBRE PENDIENTE - PADRON NO DISPONIBLE)
```

**BCCR sin respuesta:** se usa el último tipo de cambio guardado en
`datos/tipo_cambio_cache.txt` y se avisa:

```text
>>> AVISO: El BCCR no respondio (...). Se usa el ultimo tipo de cambio conocido: 2026-12-15 compra 438.78 venta 445.11
Documento FC-001 facturado en dolares. Tipo de cambio de venta: 445.11 (2026-12-15)
```

**Central caído:** la caja sigue facturando, el documento espera en la cola local y el
hilo reintenta con pausa creciente. Al volver el central, el documento llega y el
consecutivo continúa desde el archivo (`85` previos → `CEN-000086`):

```text
Opcion: Cola de envio (FIFO): 1 pendientes -> FC-001
Confirmados: 0 | Rechazados: 0 | Intentos sin conexion: 3
  >>> CENTRAL SIN RESPUESTA: Central no disponible en localhost:5052 (Connection refused: getsockopt)
  >>> La caja sigue operando; los documentos esperan en la cola local y se reintentan.
Opcion: Cola de envio (FIFO): 0 pendientes -> (ninguno)
Confirmados: 1 | Rechazados: 0 | Intentos sin conexion: 3
```
```text
Documentos previos cargados de ...\datos\central_documentos.txt: 85 (ultimo consecutivo 85)
[18:39:50.103][caja-conexion-1] CAJA-02@20261215-183942/FC-001 (FacturaContado) -> ACEPTADO CEN-000086
```

## Correcciones de la retroalimentación de la Entrega 1

| Observación | Corrección | Dónde se comprueba |
|-------------|------------|--------------------|
| La proforma y la nota de crédito descontaban inventario | `Documento.aplicarAlInventario` es polimórfico: las facturas descuentan, la nota de crédito repone y la proforma no toca el stock | `InvariantesDocumentoTest`; en la corrida la proforma de 500 pinturas dejó el stock en 80 |
| Documentos cerrados sin proteger | `Documento.cerrar()` y `validarAbierto()`: no se agregan líneas, no se deshace y no se vuelve a cerrar | `InvariantesDocumentoTest` (5 casos de rechazo) |
| Historial compartido entre hilos sin sincronizar | `HistorialEstados` con todos sus métodos `synchronized` y sin exponer la cabeza | `HistorialEstadosConcurrenteTest` (8 escritores + 1 lector) |

## Pruebas automáticas

`ant test` (o *Test Project* en NetBeans): **80 pruebas, 0 fallos**. Entre ellas, las de
red levantan un `ServidorCentral` real en un puerto libre (`CajaCentralSocketTest`) y
un padrón de ensayo (`RepositorioClientesConRespaldoTest`).
