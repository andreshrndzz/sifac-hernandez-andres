# SIFAC — Sistema de Facturación para Ferretería (`sifac_andres`)

**Curso:** BIS06 · Programación III — Universidad Latina de Costa Rica
**Estudiante:** Andrés Hernández · **Docente:** Bryan Alejandro Vega Rondón
**Entorno:** Java 23 (funciona desde Java 17), Apache NetBeans 24 (proyecto Ant), JUnit 4 sobre JUnit Platform

SIFAC no es un programa sino **tres programas** que corren al mismo tiempo y se
comunican por sockets:

| Componente | Clase principal | Puerto | Responsabilidad |
|------------|-----------------|--------|-----------------|
| Servidor de Padrón | `sifac.padron.servidor.ServidorConcurrente` | 5051 | Recibe una cédula y devuelve el nombre (un hilo por cliente) |
| Servidor Central | `sifac.central.servidor.ServidorCentral` | 5052 | Guarda los documentos, asigna el consecutivo global y controla el inventario; atiende varias cajas a la vez |
| Cliente de Caja | `sifac.caja.ui.ConsolaCaja` | — | El cajero arma el documento; la caja consulta el padrón, el tipo de cambio del BCCR y envía al central desde su cola local |

---

## 1. Cómo levantar el sistema (orden de arranque)

> **Orden: 1) Padrón → 2) Central → 3) Cajas.** Las cajas funcionan aunque el padrón,
> el central o el BCCR no estén (degradan con gracia y avisan), pero para la
> demostración completa se levantan en ese orden.

### 1.1 Desde NetBeans (recomendado)

El proyecto trae **configuraciones de ejecución** (`nbproject/configs`). En la barra de
herramientas, en la lista desplegable de configuración (junto al martillo), elija una
y pulse *Run Project* (F6). Cada ejecución abre su propia pestaña de salida.

1. Elija **`1_Servidor_Padron`** y pulse F6. Espere `[servidor] escuchando en el puerto 5051`.
2. Elija **`2_Servidor_Central`** y pulse F6. Espere `[central] escuchando en el puerto 5052`.
3. Elija **`3_Caja_01`** y pulse F6. Para una segunda caja simultánea, **`4_Caja_02`**.
4. Opcional: **`5_Simulador_Cajas`** lanza 5 cajas automáticas contra el central.
5. **`6_Caja_Local_sin_red`** corre la caja sola, como en la Entrega 1.

Para escribir en la consola de la caja o del central, haga clic en su pestaña de *Output*.
En el central: `D` documentos, `I` inventario, `E` estado, `S` salir.

### 1.2 Desde la terminal

Compile una vez (o use *Clean and Build* en NetBeans, que deja las clases en `build/classes`):

```bash
# Windows (PowerShell o CMD), desde la carpeta del proyecto
mkdir build\classes
javac -encoding UTF-8 -d build/classes -sourcepath src src/sifac/padron/servidor/ServidorConcurrente.java src/sifac/central/servidor/ServidorCentral.java src/sifac/caja/ui/ConsolaCaja.java src/sifac/pruebas/SimuladorCajas.java src/sifac/pruebas/DemoConsecutivoCentral.java
```

Luego, **cada componente en su propia terminal**, en este orden:

```bash
# Terminal 1 - Servidor de Padron   [puerto] [archivoPadron] [archivoDistelec]
java -cp build/classes sifac.padron.servidor.ServidorConcurrente 5051 PADRON_SINTETICO.txt Distelec.txt

# Terminal 2 - Servidor Central     [puerto] [archivoDocumentos]
java -cp build/classes sifac.central.servidor.ServidorCentral 5052 datos/central_documentos.txt

# Terminal 3 y 4 - Cajas            [idCaja] [hostPadron:puerto] [hostCentral:puerto]
java -cp build/classes sifac.caja.ui.ConsolaCaja CAJA-01 localhost:5051 localhost:5052
java -cp build/classes sifac.caja.ui.ConsolaCaja CAJA-02 localhost:5051 localhost:5052
```

**En máquinas distintas:** cambie `localhost` por la IP del equipo donde corre cada
servidor (por ejemplo `CAJA-02 192.168.1.20:5051 192.168.1.20:5052`) y permita los
puertos 5051/5052 en el firewall.

### 1.3 Datos que necesita cada componente

* **Padrón:** `PADRON_SINTETICO.txt` y `Distelec.txt` (padrón sintético del paquete de
  arranque de la Semana 8) en la carpeta del proyecto. No se versionan (`.gitignore`):
  cópielos de `paquete-de-arranque/codigo_arranque/`. Si faltan, el servidor igual
  arranca con las cinco cédulas sintéticas de la guía (`104560789`, `112340567`,
  `203450678`, `305670123`, `704560890`).
* **Central:** crea solo `datos/central_documentos.txt`; al reiniciar lo vuelve a leer y
  el consecutivo continúa.
* **Caja / BCCR:** el token **no** está en el repositorio. Copie
  `config/bccr.properties.ejemplo` como `config/bccr.properties` y pegue su token del
  SDDE, o defina la variable de entorno `BCCR_TOKEN`. Sin token la caja usa el último
  tipo de cambio guardado en `datos/tipo_cambio_cache.txt` y lo avisa.

### 1.4 Guion de demostración (12 minutos)

1. Levantar padrón y central; abrir dos cajas (`3_Caja_01`, `4_Caja_02`).
2. Caja 1: opción 1, cédula `104560789`, CONTADO → el nombre llega del padrón.
   Opción 4: `PVC-050` x 10 y `CEM-01` x 2; opción 5 (deshacer); opción 11 (dólares,
   BCCR); opción 7 (cerrar) → el central muestra `ACEPTADO CEN-00000N`.
3. Caja 2: nota de crédito (`112340567`) y proforma (`203450678`) de 500 `PNT-03`:
   la proforma no toca el inventario y la nota de crédito lo repone.
4. Ejecutar `5_Simulador_Cajas`: 100 ventas simultáneas sobre 80 unidades →
   `RESULTADO: CONSISTENTE`.
5. Degradación: detener el padrón (botón rojo de su pestaña) y abrir otra factura con
   `104560789` → aviso y último nombre conocido. Detener el central, cerrar un
   documento → queda en la cola (opción 13) y la caja sigue; levantar el central →
   llega solo.
6. Opción 8 (cierre), 9 (orden por monto) y 10 (búsqueda binaria); en el central, `D` e `I`.

---

## 2. Arquitectura en capas

```text
src/sifac/
├── comun/                      capa transversal, compartida por los tres componentes
│   ├── entidades/              Documento (abstracta), FacturaContado, FacturaCredito, NotaCredito,
│   │                           Proforma, LineaDetalle, Producto, Cliente, TipoCambio, ConfirmacionEnvio
│   ├── estructuras/            NodoEstado + HistorialEstados (lista enlazada), NodoLinea + ListaLineas,
│   │                           PilaOperaciones (pila), NodoDoc + ColaEnvio (cola productor/consumidor)
│   ├── datos/                  INTERFACES: RepositorioClientes, RepositorioProductos,
│   │                           RepositorioTipoCambio, CanalEnvioDocumentos
│   │                           IMPLEMENTACIONES: ...Memoria, RepositorioClientesPadron (socket),
│   │                           RepositorioClientesConRespaldo (caché), TipoCambioBCCR (HTTP),
│   │                           TipoCambioConRespaldo (caché), EnvioCentralSocket, EnvioLocalSimulado
│   │                           PROTOCOLOS: ProtocoloPadron, ProtocoloCentral, FabricaDocumentos
│   └── logica/                 ServicioFacturacion, ServicioTipoCambio (sin System.out, sin sockets)
├── padron/                     Servidor de Padrón (Semanas 8 y 11, no evaluado)
├── central/
│   ├── entidades/              RegistroDocumento
│   ├── datos/                  RepositorioDocumentosCentral (interfaz), ...Memoria, ...Archivo
│   ├── logica/                 ServicioCentral (consecutivo, idempotencia, inventario todo-o-nada)
│   └── servidor/               ServidorCentral (aceptador + apagado), AtencionCaja (un hilo por caja)
├── caja/ui/                    ConsolaCaja (presentación y punto de composición), ConfiguracionCaja
└── pruebas/                    DemoCondicionCarrera (S9), DemoConsecutivoCentral, SimuladorCajas,
                                VerificarPadron (S11)
```

**Regla de dependencia:** presentación → lógica → interfaces de datos → entidades.
Las entidades no conocen ninguna otra capa; la lógica no importa nada de red, archivos
ni consola. Las implementaciones concretas se eligen **solo** en `ConsolaCaja.main` y
`ServidorCentral.main`.

**El requisito del padrón sin modificar la lógica** está en el commit
*"Requisito Entrega 2: repositorio de clientes del padron con respaldo, sin tocar la
logica"*: **un archivo nuevo** (`RepositorioClientesConRespaldo.java`) y **una línea** en
`ConsolaCaja.main`. `ServicioFacturacion` no cambió en ese commit.

```bash
git log --oneline --stat --grep="padron con respaldo"
```

### 2.1 Protocolo Caja ↔ Central (texto, una línea por mensaje, UTF-8)

```text
DOCUMENTO|idCaja|numero|tipo|cedula|nombre|moneda|tipoCambio|total|COD*cant;COD*cant
  -> ACK|idCaja|numero|CEN-000123        registrado (o reintento ya registrado)
  -> RECHAZO|idCaja|numero|motivo        regla de negocio (stock, total, producto)
  -> ERROR|motivo                        mensaje mal formado
PING -> PONG|n      STOCK|codigo -> STOCK|codigo|existencias      SALIR
```

`idCaja` lleva el turno de la caja (`CAJA-01@20261215-183931`): al reiniciarse, la
numeración local vuelve a `FC-001` sin chocar con la del turno anterior.

### 2.2 Decisiones de diseño (en términos del negocio)

* **El central es la fuente de verdad del inventario.** La caja valida contra su copia
  local para rechazar al instante una venta imposible (requisito 4); el central vuelve a
  validar de forma atómica. Si otra caja vendió las últimas unidades, el central
  responde `RECHAZO`, la caja marca el documento `RECHAZADO_CENTRAL`, revierte su stock
  local y lo excluye del cierre.
* **Cada documento afecta el inventario según su tipo, sin `if`:** factura descuenta,
  nota de crédito repone, proforma (cotización) no toca nada. El central usa el mismo
  método polimórfico.
* **Todo o nada en el central:** si una línea no alcanza, se revierten las anteriores y
  no se consume consecutivo.
* **Idempotencia:** si se pierde el `ACK`, la caja reintenta; el central reconoce el
  mismo `idCaja/numero` y devuelve el mismo consecutivo, sin descontar dos veces.
* **Orden de emisión:** si un envío falla, el documento vuelve al **frente** de la cola.
* **Degradación con gracia:** padrón → último nombre conocido (o nombre pendiente, la
  venta no se pierde); BCCR → último tipo de cambio guardado (si nunca hubo uno, la caja
  sigue en colones); central → cola local con reintentos (1, 2, 4, 8 s). Siempre se avisa.
* **Montos en colones internamente;** el documento en dólares guarda el tipo de cambio
  de venta usado y muestra el total convertido.

---

## 3. Requisitos y dónde se cumplen

| # | Requisito | Clases |
|---|-----------|--------|
| 1 | Cuatro documentos con su total | `FacturaContado`, `FacturaCredito`, `NotaCredito`, `Proforma` (`calcularTotal`) |
| 2 | Líneas con producto existente y cantidad > 0 | `ServicioFacturacion.agregarLinea` |
| 3, 10 | Cliente por cédula (capa de datos / padrón por socket) | `RepositorioClientesPadron`, `RepositorioClientesConRespaldo` |
| 4 | Descontar inventario y rechazar si no alcanza | `Documento.aplicarAlInventario`, `Producto.descontarExistencias` (synchronized) |
| 5 | Deshacer última línea | `PilaOperaciones`, `ServicioFacturacion.deshacerUltimaLinea` |
| 6 | Historial de estados | `HistorialEstados` (lista enlazada propia, sincronizada) |
| 7 | Cola de envío en segundo plano | `ColaEnvio` (wait/notifyAll), hilo `consumidor-cola-envio` |
| 8 | Cierre de caja | `ServicioFacturacion.cerrarCaja` / `cerrarCajaDelDia` (polimórfico) |
| 9 | Orden por monto y búsqueda por número | `Collections.sort` + `Comparator`, `Collections.binarySearch` |
| 11 | Envío al central con confirmación | `EnvioCentralSocket`, `ProtocoloCentral`, `ConfirmacionEnvio` |
| 12 | Varias cajas simultáneas | `ServidorCentral` + `AtencionCaja` (un hilo por conexión) |
| 13 | Consecutivo e inventario consistentes | `ServicioCentral.registrar` (synchronized, todo o nada, idempotente) |
| 14 | Facturar en dólares con el BCCR | `TipoCambioBCCR` (URL + HttpURLConnection), `ServicioFacturacion.facturarEnDolares` |
| 15 | Degradación con gracia | `RepositorioClientesConRespaldo`, `TipoCambioConRespaldo`, reintentos de la cola |
| T | Cierre de sockets y flujos, auditoría | [`AUDITORIA_RECURSOS.md`](AUDITORIA_RECURSOS.md) |

---

## 4. Pruebas

* **NetBeans:** *Test Project* (Alt+F6). **Terminal:** `ant test` (usa
  `lib/junit-platform-console-standalone-1.14.4.jar`).
* Resultado esperado: **80 pruebas, 0 fallos**.

| Clase de prueba | Qué cubre |
|-----------------|-----------|
| `ServicioFacturacionTest` | Totales, cierre mixto, rechazos (cantidad 0, cliente inexistente, stock), pila, cola, orden y búsqueda, `ListaLineas` |
| `InvariantesDocumentoTest` | Inventario por tipo de documento y documento cerrado protegido (correcciones E1) |
| `HistorialEstadosConcurrenteTest` | Escritores y lector concurrentes sobre el historial |
| `ServicioCentralTest` | Consecutivo global, idempotencia, conflicto, todo o nada, total alterado, 8 cajas concurrentes, persistencia |
| `ProtocoloCentralTest` | Codificación ida y vuelta y mensajes mal formados |
| `TipoCambioConRespaldoTest` | Caché, vigencia, archivo tras reinicio, sin token, lectura del JSON del BCCR |
| `RepositorioClientesConRespaldoTest` | Padrón por socket, caída con y sin dato conocido, `NOTFOUND`, cédula inválida |
| `CajaCentralSocketTest` | Sockets reales: envío y ACK, cuatro cajas a la vez, rechazo, caída y regreso del central, timeout, cierre de conexiones |

## 5. Evidencias

* Entrega 2: [`EVIDENCIA_ENTREGA2.md`](EVIDENCIA_ENTREGA2.md) y salidas en `evidencia/entrega2/`.
* Condición de carrera del inventario (S9): [`EVIDENCIA_CONDICION_CARRERA.md`](EVIDENCIA_CONDICION_CARRERA.md) (`DemoCondicionCarrera`).
* Condición de carrera del consecutivo del central: `DemoConsecutivoCentral`.
* Auditoría de recursos (S13): [`AUDITORIA_RECURSOS.md`](AUDITORIA_RECURSOS.md).
* Semanas 11 y 12: `EVIDENCIA_S11.md`, `EVIDENCIA_S12.txt`.

## 6. Limitaciones conocidas

* **Sin autenticación entre caja y central:** cualquier equipo de la red que conozca el
  protocolo puede enviar documentos. Es aceptable en la red interna de la ferretería y
  queda fuera del alcance del curso; en producción se usaría TLS con un secreto por caja.
* **Los pendientes no sobreviven al cierre de la caja:** si se cierra la caja con el
  central caído, los documentos sin enviar se listan en pantalla pero no se guardan en
  disco.
* **El inventario local de cada caja no se sincroniza** con el del central al arrancar;
  la consistencia la garantiza el central, que rechaza lo que ya no alcanza.
* **Proforma en el central:** la vigencia no viaja en el protocolo (no afecta
  inventario ni total).
* **Fuera de alcance por enunciado:** facturación electrónica, XML, firma, Hacienda,
  contabilidad y reportes gerenciales.
