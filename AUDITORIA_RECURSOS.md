# Auditoría de recursos — SIFAC (Semana 13, Entrega 2)

**Estudiante:** Andrés Hernández · **Curso:** BIS06 Programación III

Se revisaron todas las clases que abren un recurso del sistema operativo: sockets
(cliente y servidor), flujos de red, conexiones HTTP, archivos, el `Scanner` de la
consola y los hilos. Para cada uno se verificó **quién lo abre, quién lo cierra y qué
pasa si ocurre una excepción en medio**.

Criterio aplicado: todo recurso `AutoCloseable` se abre en un `try-with-resources`, de
modo que se cierra en orden inverso a su apertura aunque `connect`, `write` o
`readLine` lancen excepción. Toda operación de red tiene **tiempo máximo** de
conexión y de lectura, para que un servicio caído no congele la caja.

## 1. Inventario de recursos y cómo se cierran

| # | Clase | Recurso | Cierre | Tiempo máximo |
|---|-------|---------|--------|---------------|
| 1 | `comun.datos.EnvioCentralSocket` | `Socket` + `BufferedWriter` + `BufferedReader` hacia el central | try-with-resources anidado (socket afuera, flujos adentro) | conexión 2,5 s · lectura 5 s |
| 2 | `comun.datos.RepositorioClientesPadron` | `Socket` + flujos hacia el padrón | try-with-resources anidado | conexión 2,5 s · lectura 4,5 s |
| 3 | `comun.datos.TipoCambioBCCR` | `HttpURLConnection` + `InputStream` del cuerpo y del error | `disconnect()` en `finally`; cuerpo y flujo de error en try-with-resources | conexión 5 s · lectura 5 s |
| 4 | `comun.datos.TipoCambioConRespaldo` | archivo `datos/tipo_cambio_cache.txt` | `Files.newBufferedReader/Writer` en try-with-resources | — |
| 5 | `comun.datos.RepositorioClientesConRespaldo` | archivo `datos/clientes_cache.txt` | try-with-resources (lectura y anexado) | — |
| 6 | `central.servidor.ServidorCentral` | `ServerSocket` | try-with-resources en el hilo aceptador **y** `close()` desde `detener()`; el `accept()` bloqueado termina con `SocketException` | — |
| 7 | `central.servidor.AtencionCaja` | `Socket` de cada caja + lector + escritor | try-with-resources con el socket como primer recurso; `finally` lo quita del registro de conexiones activas | inactividad 60 s |
| 8 | `central.servidor.ServidorCentral` | conexiones abiertas al apagar | `detener()` recorre `conexionesActivas` y cierra cada socket: los hilos salen de `readLine` | — |
| 9 | `central.datos.RepositorioDocumentosArchivo` | archivo `datos/central_documentos.txt` | try-with-resources por cada línea anexada y al cargar | — |
| 10 | `caja.ui.ConsolaCaja` | `Scanner(System.in)` | try-with-resources en `main` | — |
| 11 | `caja.ui.ConfiguracionCaja` | `config/bccr.properties` | try-with-resources | — |
| 12 | `comun.logica.ServicioFacturacion` | hilo `consumidor-cola-envio` | `detenerProcesadorEnvio()`: cierra la cola, `notifyAll`, `join(15 s)` y, si sigue vivo, `interrupt()` + `join` | — |
| 13 | `central.servidor.ServidorCentral` | hilo `central-aceptador` e hilos `caja-conexion-N` | `detener()` cierra el puerto y las conexiones; `join` del aceptador; hook de apagado para Ctrl+C | — |
| 14 | `padron.servidor.ServidorConcurrente` | `ServerSocket` | try-with-resources (corregido, ver H1) | — |
| 15 | `padron.servidor.AtencionCliente` | `Socket` + flujos | flujos en try-with-resources, socket en `finally` | inactividad 60 s (corregido, ver H3) |

## 2. Hallazgos y corrección

| Id | Hallazgo (antes) | Riesgo | Corrección | Commit |
|----|------------------|--------|------------|--------|
| H1 | `ServidorConcurrente` y `ServidorSecuencial` (padrón) creaban el `ServerSocket` sin cerrarlo nunca. | El puerto queda tomado si `accept()` o la carga fallan; no se puede volver a levantar. | `ServerSocket` en try-with-resources. | Auditoría S13 |
| H2 | `ServidorSecuencial.atender` llamaba `s.close()` al final del método, fuera de un `finally`. | Si `readLine` lanzaba excepción, el socket y sus flujos quedaban abiertos. | Socket y flujos en try-with-resources; UTF-8 explícito. | Auditoría S13 |
| H3 | `AtencionCliente` (padrón) no tenía tiempo de espera de lectura. | Un cliente que se conecta y no escribe retiene un hilo para siempre. | `setSoTimeout(60 000)`. | Auditoría S13 |
| H4 | `RepositorioPadron` tenía rutas absolutas a una carpeta personal (`C:\Users\...\OneDrive\...`). | Falla en otra máquina y expone datos del equipo en el repositorio. | Se eliminaron; las rutas llegan como argumentos de `ServidorConcurrente`. | Auditoría S13 |
| H5 | `ClienteConsulta` y `ClienteMasivo` usaban el juego de caracteres de la plataforma. | Nombres con tildes o eñes se corrompen entre máquinas con distinta configuración. | `StandardCharsets.UTF_8` en lector y escritor. | Auditoría S13 |
| H6 | `TipoCambioBCCR` no llamaba `disconnect()`, no consumía el flujo de error e imprimía desde la capa de datos; además inventaba un tipo de cambio fijo si fallaba. | Conexiones HTTP colgadas; la capa de datos decidía la política de degradación. | `disconnect()` en `finally`, lectura del flujo de error, sin `System.out`; la degradación se movió al decorador `TipoCambioConRespaldo`. | Semana 13: tipo de cambio |
| H7 | `CentralDemo` (laboratorio S11) guardaba en un `HashMap` estático y no tenía apagado. | Sin persistencia ni cierre ordenado. | Reemplazado por `ServidorCentral` + `RepositorioDocumentosArchivo`. | Servidor Central |
| H8 | `ConsolaCaja` cerraba el `Scanner` solo si el menú terminaba normalmente. | Recurso abierto ante una excepción no controlada. | `try-with-resources` en `main`. | Caja en red |
| H9 | El consumidor de la cola dormía con `Thread.sleep(300)` y `detenerProcesadorEnvio` esperaba solo 3 s. | Al cerrar con el central caído el hilo podía quedar vivo. | Pausa con `wait(ms)` sobre el monitor de la cola (la despierta `cerrar()`); `join` + `interrupt` como último recurso. | Caja en red |
| H11 | `AtencionCaja` leía con `readLine()`, que acumula sin límite hasta encontrar un salto de línea. | Una conexión que envía una línea infinita agota la memoria del central. | `leerLineaLimitada` corta la conexión pasados 8 KB; el protocolo rechaza documentos de más de 200 líneas. Prueba: `lineaGiganteCortaLaConexionSinTumbarAlCentral`. | Límite de tamaño |
| H10 | `Producto.reponerExistencias` sumaba sin control de desborde. | Una cantidad enorme vuelve negativo el inventario. | `Math.addExact` + límite de 100 000 unidades por línea en el protocolo. | Caja en red |

## 3. Cómo se verificó

* **Pruebas automáticas** (`test/sifac/integracion/CajaCentralSocketTest.java`):
  * `elServidorCierraLasConexionesAlDetenerse`: abre una conexión, apaga el central y
    comprueba que el cliente recibe fin de flujo (`read() == -1`) y que no quedan
    conexiones registradas.
  * `centralQueNoContestaProvocaTiempoDeEsperaControlado`: un servidor que acepta y
    no responde; el envío falla en menos de 2,5 s con un mensaje claro.
  * `centralApagadoNoPierdeElDocumentoYReintentaAlVolver`: el central se cae, el
    documento queda en la cola local y llega cuando el central vuelve.
* **Ejecución real** (ver `EVIDENCIA_ENTREGA2.md`): se levantaron y bajaron el padrón
  y el central varias veces en el mismo puerto sin `BindException`, lo que confirma
  que los `ServerSocket` se liberan.
* **Revisión manual**: búsqueda de `new Socket`, `new ServerSocket`, `openConnection`,
  `new FileReader/FileInputStream`, `Files.newBuffered*`, `new Scanner` y
  `new Thread` en todo `src/`; cada aparición quedó en la tabla de la sección 1.

## 4. Riesgos aceptados

* El Servidor de Padrón conserva el retardo de 1,5 s por consulta pedido en la
  Semana 11; el tiempo de lectura de la caja (4,5 s) lo contempla.
* Los documentos que siguen pendientes cuando se cierra la caja con el central caído
  se informan en pantalla, pero no se guardan en disco (ver Limitaciones en el README).
