# Memoria técnica: Buscador de ficheros duplicados multihilo

**Módulo:** Programación de Servicios y Procesos, 2.º DAM, IES Celia Viñas
**Unidad:** UD2, Programación multihilo
**Autor:** Iván Daniel León Galiano
**Fecha de entrega:** 6 de diciembre de 2026

---

## Índice

1. [Planteamiento del problema](#1-planteamiento-del-problema)
2. [Investigación previa](#2-investigación-previa)
3. [Solución propuesta](#3-solución-propuesta)
4. [Diseño técnico](#4-diseño-técnico)
5. [Diseño de concurrencia](#5-diseño-de-concurrencia)
6. [Instalación y ejecución](#6-instalación-y-ejecución)
7. [Casos prácticos de prueba](#7-casos-prácticos-de-prueba)
8. [Comprobación de la concurrencia](#8-comprobación-de-la-concurrencia)
9. [Pruebas de rendimiento](#9-pruebas-de-rendimiento)
10. [Problemas encontrados y soluciones](#10-problemas-encontrados-y-soluciones)
11. [Limitaciones y posibles mejoras](#11-limitaciones-y-posibles-mejoras)
12. [Conclusiones](#12-conclusiones)
13. [Referencias](#13-referencias)
14. [Anexo: uso de inteligencia artificial](#14-anexo-uso-de-inteligencia-artificial)

---

## 1. Planteamiento del problema

### Necesidad

Con el tiempo, cualquier disco acumula ficheros repetidos: fotos copiadas varias veces, descargas duplicadas, copias de seguridad manuales dentro de otras carpetas... Localizarlos a mano es inviable cuando hay miles de ficheros, y comparar los ficheros por nombre no sirve, porque dos copias pueden llamarse distinto y dos ficheros distintos pueden llamarse igual.

La forma fiable de saber si dos ficheros son iguales es comparar su **contenido**. Para no comparar todos con todos, se calcula un **hash** de cada fichero: si dos hashes coinciden, el contenido es el mismo. El problema es que calcular un hash obliga a **leer el fichero entero**, y con muchos ficheros o ficheros grandes es lento.

### Relación con la práctica anterior

Este proyecto parte de la práctica de la UD1, una herramienta que calculaba hashes de varios ficheros repartiendo el trabajo entre **procesos** hijo. Con autorización del profesor, en esta UD se ha:

- **reimplementado la paralelización con hilos** en lugar de procesos;
- **ampliado la funcionalidad** a un buscador de duplicados completo (la ampliación que quedó pendiente en la UD1).

### Objetivos

1. Encontrar todos los ficheros duplicados de una carpeta y sus subcarpetas.
2. Informar del espacio que se podría liberar.
3. Reducir el tiempo de cálculo repartiendo los hashes entre varios hilos.
4. Demostrar con mediciones si la concurrencia mejora el rendimiento, cuánto, y por qué.
5. Garantizar que la versión concurrente da **exactamente** el mismo resultado que la secuencial.

---

## 2. Investigación previa

### Herramientas existentes

Existen varias herramientas para buscar duplicados, como `fdupes`, `jdupes`, `rmlint` o `dupeGuru`. Todas siguen, con variantes, la misma estrategia que se ha adoptado aquí:

1. **Agrupar por tamaño** (barato, no hay que leer ficheros).
2. Calcular un **hash** solo de los ficheros que comparten tamaño.
3. Opcionalmente, **comparar byte a byte** para descartar colisiones.

Esta investigación ha servido para adoptar el filtro previo por tamaño, que evita calcular el hash de la mayoría de ficheros. La comparación byte a byte se ha dejado como mejora (ver §11).

**Aporte de esta solución:** no busca competir con estas herramientas, sino servir como caso de estudio que **mide** cuánto aporta la concurrencia al cálculo de hashes y en qué condiciones deja de aportar.

### Mecanismos de concurrencia de Java considerados

| Mecanismo | Valoración |
|---|---|
| `Thread` creado a mano por cada fichero | **Descartado.** Con miles de ficheros se crearían miles de hilos, con un gran gasto de memoria y de cambios de contexto. El enunciado pide expresamente evitarlo. |
| `ExecutorService` (pool fijo) + `Callable` + `Future` | **Elegido.** Limita el número de hilos, reparte las tareas dinámicamente mediante su cola interna y permite que cada tarea **devuelva** su resultado. |
| `ConcurrentHashMap` compartido | **Descartado** como forma de reunir resultados (ver §5.5). |
| `ForkJoinPool` / `RecursiveTask` | **Descartado.** Está pensado para problemas de "divide y vencerás" recursivos. Aquí las tareas son independientes y planas (un fichero = una tarea), así que no hay nada que dividir recursivamente. |
| Streams paralelos (`parallelStream()`) | **Descartado.** Ocultan la gestión de hilos y no permiten controlar el número de hilos de forma sencilla, que es justo lo que se quería medir. |
| Hilos virtuales (Java 21) | **Valorado, no usado.** Brillan con miles de tareas que pasan mucho tiempo **bloqueadas** (red, E/S lenta). Aquí el trabajo es sobre todo cálculo de CPU, donde no aportan frente a un pool de hilos de plataforma. |
| `CountDownLatch` | **No necesario.** `Future.get()` ya permite esperar a cada tarea y recoger su resultado. |

### Limitaciones detectadas

- El cálculo de un hash es **secuencial por naturaleza**: un fichero no se puede repartir entre varios hilos. La unidad mínima de trabajo es "un fichero", lo que limita el reparto cuando hay pocos ficheros grandes (§9.4).
- La velocidad de lectura del disco puede limitar más que la CPU, y la caché del sistema operativo altera las mediciones (§9.5).

---

## 3. Solución propuesta

Aplicación de consola en Java que:

1. Recibe una carpeta y opciones por línea de comandos (hilos, algoritmo, nº de grupos a mostrar, benchmark).
2. **Fase 1:** recorre la carpeta en un hilo y agrupa los ficheros por tamaño, descartando ficheros vacíos, ocultos y no regulares.
3. **Fase 2:** calcula en paralelo el hash de los ficheros candidatos y los agrupa por hash.
4. Muestra un informe con los grupos ordenados por espacio recuperable.
5. Opcionalmente, ejecuta un **benchmark** que compara la versión secuencial con la concurrente para distintos números de hilos, comprobando además que los resultados son idénticos.

### Decisiones de diseño principales

| Decisión | Justificación |
|---|---|
| Filtrar por tamaño antes de calcular hashes | Mirar el tamaño es casi gratis; calcular un hash exige leer el fichero entero. Se evita leer la mayoría de ficheros. |
| La fase 1 no es concurrente | Recorrer carpetas es rápido comparado con leer ficheros completos. Paralelizarla complicaría el código sin una ganancia apreciable. |
| Descartar ficheros vacíos | Todos los ficheros de 0 bytes serían "duplicados" entre sí y no liberan espacio. |
| Descartar ficheros ocultos | Suelen ser ficheros de sistema o de configuración que el usuario no quiere tocar. |
| No seguir enlaces simbólicos | `Files.walkFileTree` no los sigue por defecto, lo que evita bucles infinitos si un enlace apunta a una carpeta padre. |
| Un error en un fichero no detiene el programa | Se registra y se sigue. Un fichero bloqueado no debe arruinar el análisis de miles. |
| Agrupar solo por hash (no por tamaño + hash) | Con SHA-256, la probabilidad de que dos ficheros distintos tengan el mismo hash es despreciable en la práctica. |
| SHA-256 por defecto | Es más seguro que MD5 (que tiene colisiones conocidas) y, en el equipo de pruebas, además resultó más rápido (§9.6). |
| Nº de hilos por defecto = procesadores lógicos | Las mediciones muestran que el máximo rendimiento se alcanza ahí (§9). |
| Validar el algoritmo una sola vez al inicio | Si el algoritmo no existe, se informa con un mensaje claro en lugar de un error por cada fichero. |

---

## 4. Diseño técnico

### Flujo del programa

```
               argumentos
                   │
                   ▼
   ┌───────────────────────────────┐
   │ Main.leerArgumentos()         │  valida carpeta, hilos, algoritmo...
   └───────────────┬───────────────┘
                   ▼
   ┌───────────────────────────────┐
   │ Escaner (1 hilo)              │  recorre la carpeta
   │ → Map<tamaño, List<Path>>     │  descarta grupos de 1 fichero
   └───────────────┬───────────────┘
                   ▼  candidatos
   ┌───────────────────────────────┐
   │ BuscadorConcurrente (N hilos) │  hash de cada candidato en paralelo
   │ → Map<hash, List<Path>>       │  descarta grupos de 1 fichero
   └───────────────┬───────────────┘
                   ▼  duplicados
   ┌───────────────────────────────┐
   │ Informe                       │  ordena por espacio recuperable
   └───────────────────────────────┘
          (+ Benchmark si --benchmark)
```

### Clases

| Clase | Responsabilidad | ¿Concurrente? |
|---|---|---|
| `Main` | Lee y valida argumentos, coordina las fases, gestiona errores y códigos de salida | No |
| `Escaner` | Recorre el árbol con `Files.walkFileTree` y un `SimpleFileVisitor`; agrupa por tamaño | No |
| `Hasher` | `calcular(Path, String)`: lee el fichero en bloques de 8 KB y devuelve el hash en hexadecimal | Se ejecuta **desde** varios hilos; es seguro (§5.4) |
| `BuscadorSecuencial` | Calcula los hashes de los candidatos en un bucle | No |
| `BuscadorConcurrente` | Calcula los hashes con un pool fijo de hilos | **Sí** |
| `Informe` | Muestra resumen, espacio recuperable, los N grupos mayores y los errores | No |
| `Benchmark` | Calentamiento, repeticiones, medias, speedup y comprobación de resultados | Usa las dos versiones |
| `GeneradorPruebas` | Genera carpetas con duplicados conocidos (semilla fija) | No |
| `GenerarConjuntos` | Genera los tres conjuntos de prueba | No |

### Detalles de implementación relevantes

**`Escaner`.** Usa el patrón Visitor: Java recorre el árbol y llama a `visitFile` por cada fichero. Los filtros se aplican del más barato al más caro (tipo y tamaño vienen en `BasicFileAttributes`; `Files.isHidden` puede consultar el disco). `visitFileFailed` registra el error y devuelve `CONTINUE`; sin él, el comportamiento por defecto aborta todo el recorrido ante un fichero inaccesible.

**Agrupación.** Tanto por tamaño como por hash se usa:
```java
mapa.computeIfAbsent(clave, k -> new ArrayList<>()).add(fichero);
```
y al final se eliminan los grupos de un único fichero con `values().removeIf(...)`.

**`Informe`.** El espacio recuperable de un grupo es `tamaño × (nº de ficheros − 1)`, porque hay que conservar una copia. Los grupos se ordenan con `Comparator.comparingLong(Informe::espacioRecuperable).reversed()`.

**`Main`.** Las opciones se agrupan en un `record Opciones`. Toda la validación se hace en `leerArgumentos`; los errores del usuario se lanzan como `IllegalArgumentException`, que el `main` captura para mostrar el mensaje, la ayuda y salir con código 1.

---

## 5. Diseño de concurrencia

### 5.1. Hilos que intervienen

| Hilo | Cuántos | Qué hace | Cómo empieza y termina |
|---|---|---|---|
| **Principal** (`main`) | 1 | Escanea, envía las tareas al pool, recoge los resultados con `Future.get()` y construye el mapa de duplicados | Empieza con el programa; termina al acabar `main` |
| **Trabajadores del pool** | N (configurable; por defecto, nº de procesadores lógicos) | Cada uno toma tareas de la cola interna del pool. Cada tarea calcula el hash de **un** fichero y lo **devuelve** | Los crea `Executors.newFixedThreadPool(N)`; terminan tras `shutdown()` / `shutdownNow()` |

### 5.2. Tareas

Cada tarea es un `Callable<String>`:

```java
pool.submit(() -> Hasher.calcular(fichero, algoritmo));
```

- No recibe parámetros: usa `fichero` y `algoritmo`, que son variables efectivamente finales capturadas por la lambda.
- Devuelve el hash como `String`.
- Si lanza una excepción (por ejemplo, fichero ilegible), esta queda guardada en el `Future` y se recibe en el hilo principal como `ExecutionException`.

### 5.3. Funcionamiento en dos fases: enviar todo y recoger todo

```java
// 1. Enviar todas las tareas (no bloquea)
for (...) pendientes.put(fichero, pool.submit(...));
pool.shutdown();

// 2. Recoger los resultados (bloquea en cada get si la tarea no ha terminado)
for (...) {
    String hash = futuro.get();
    porHash.computeIfAbsent(hash, ...).add(fichero);
}
```

Si se hiciera `get()` justo después de cada `submit()`, el hilo principal esperaría a que terminase cada tarea antes de enviar la siguiente, y solo habría una tarea en marcha cada vez: un programa secuencial con más código.

### 5.4. Datos compartidos y por qué no hay condiciones de carrera

El diseño se basa en **evitar el estado mutable compartido**:

| Dato | ¿Quién lo lee? | ¿Quién lo escribe? | ¿Por qué es seguro? |
|---|---|---|---|
| `candidatos` | Principal | Nadie (tras la fase 1) | Solo lectura |
| `fichero`, `algoritmo` (capturados por cada lambda) | Un trabajador | Nadie | Inmutables (`Path`, `String`) |
| `MessageDigest` y `buffer` dentro de `Hasher.calcular` | Un trabajador | Un trabajador | Son **variables locales**: cada llamada crea las suyas. `Hasher` no tiene atributos. *(`MessageDigest` no es thread-safe: si fuera un atributo `static` compartido, daría hashes incorrectos sin ningún error visible.)* |
| `pendientes` (mapa fichero → `Future`) | Principal | Principal | Un único hilo |
| `porHash` (resultado) | Principal | **Solo el principal** | Un único escritor: por eso es un `HashMap` normal |
| `errores` del `BuscadorConcurrente` | Principal | Solo el principal (en los `catch` del `get()`) | Un único hilo |
| Cola de tareas del pool | Principal y trabajadores | Principal y trabajadores | La gestiona internamente `ThreadPoolExecutor` con una cola bloqueante thread-safe |

**El único punto de sincronización es `Future.get()`**: bloquea al hilo principal hasta que la tarea termina y garantiza que el resultado escrito por el trabajador es visible para el hilo principal (relación *happens-before* que establece la API de `java.util.concurrent`).

### 5.5. Alternativa descartada: mapa compartido

La alternativa era que cada trabajador escribiera directamente en un mapa compartido:

```java
compartido.computeIfAbsent(hash, k -> new ArrayList<>()).add(fichero);   // desde N hilos
```

Aun usando `ConcurrentHashMap` (cuyo `computeIfAbsent` sí es atómico), el `.add()` se haría sobre un `ArrayList`, que **no** es thread-safe. Si dos hilos encontraran a la vez dos ficheros con el mismo hash, podrían añadir simultáneamente a la misma lista y **perder un fichero** o corromperla. Habría que usar además listas sincronizadas o bloques `synchronized`.

Se eligió que cada tarea **devuelva** su resultado y que solo el hilo principal construya el mapa. Así, la corrección no depende de usar bien varias estructuras concurrentes.

### 5.6. Finalización, interrupciones y errores

| Situación | Tratamiento |
|---|---|
| Ejecución normal | `pool.shutdown()` tras enviar las tareas: no acepta más, pero termina las pendientes. Los hilos del pool no son *daemon*: sin cerrarlo, el programa no terminaría nunca. |
| Excepción inesperada en cualquier punto | Todo el trabajo con el pool está dentro de `try { ... } finally { pool.shutdownNow(); }`. Pase lo que pase, al salir del método no queda ningún hilo vivo. |
| Error en una tarea (fichero ilegible) | `get()` lanza `ExecutionException`. Se registra `fichero -> e.getCause().getMessage()` y se continúa con el resto. |
| Interrupción del hilo principal mientras espera en `get()` | Se captura `InterruptedException`, se **restaura la marca** con `Thread.currentThread().interrupt()` (Java la borra al lanzar la excepción), se registra que los resultados son incompletos y se sale del bucle con `break`. El `finally` cancela las tareas restantes con `shutdownNow()`. |
| Tareas en marcha durante `shutdownNow()` | `Files.newInputStream` usa un canal de fichero **interrumpible**: al interrumpir el hilo, la lectura se aborta con `ClosedByInterruptException` y la tarea termina. |

### 5.7. Interbloqueos y esperas indefinidas

- **No hay interbloqueos posibles:** el código no usa ningún cerrojo (`synchronized`, `Lock`) propio, y las tareas no esperan unas a otras.
- **Esperas indefinidas:** el hilo principal solo espera en `get()` a tareas que ya están en el pool y que siempre terminan (con resultado o con excepción). Una espera indefinida solo ocurriría si una tarea se descartara sin completarse; precisamente ese fallo apareció durante el desarrollo (§10.1).

---

## 6. Instalación y ejecución

### Requisitos

- **Java 17 o superior.** Versión usada en el desarrollo: **[JDK 26]**.
- IntelliJ IDEA (opcional).
- Sin dependencias externas.

### Compilación y ejecución desde la terminal

Desde la raíz del proyecto:

```bash
javac -d out src/main/java/*.java
java -cp out GenerarConjuntos            # genera las carpetas de prueba (una sola vez)
java -cp out Main pruebaMediana
```

### Opciones

```
java Main <carpeta> [--hilos N] [--algoritmo ALG] [--grupos N] [--benchmark] [--ayuda]
```

| Opción | Descripción | Por defecto |
|---|---|---|
| `<carpeta>` | Carpeta a analizar | Obligatoria |
| `--hilos N` | Hilos del pool | `availableProcessors()` |
| `--algoritmo ALG` | `SHA-256`, `SHA-1`, `MD5` | `SHA-256` |
| `--grupos N` | Grupos que muestra el informe | 5 |
| `--benchmark` | Tabla secuencial frente a 1, 2, 4, 6, 8, 12 y 16 hilos (3 rondas de calentamiento + 5 repeticiones) | desactivado |
| `--ayuda` | Muestra la ayuda | — |

Códigos de salida: `0` correcto, `1` argumentos incorrectos, `2` error de E/S.

### Ejemplo de salida

```
Analizando: C:\...\SPTema2Hilos\pruebaMediana
Hilos: 12 | Algoritmo: SHA-256

=== RESULTADOS ===
Grupos de duplicados: 92 (192 ficheros)
Espacio recuperable:  53,3 MB

Los 5 grupos que más espacio ocupan:
  Grupo 1 - 3 ficheros iguales de 905,0 KB → recuperables 1,8 MB
     pruebaMediana\sub2\copia_95.bin
     pruebaMediana\sub10\unico_38.bin
     pruebaMediana\sub6\copia_16.bin
  ...
  ... y 87 grupos más

Errores: 0
```

---

## 7. Casos prácticos de prueba

### 7.1. Datos de prueba

**Carpeta manual `pruebaDuplicados`:**

| Fichero | Contenido | Tamaño | Esperado |
|---|---|---|---|
| `a.txt` | `hola` | 4 B | Duplicado |
| `a - copia.txt` | `hola` | 4 B | Duplicado |
| `sub\a.txt` | `hola` | 4 B | Duplicado (prueba las subcarpetas) |
| `oculto.txt` (atributo oculto) | `hola` | 4 B | Ignorado por estar oculto |
| `z.txt` | `chau` | 4 B | Pasa el filtro de tamaño; se descarta por hash |
| `b.txt` | `adios` | 5 B | Ignorado por tamaño único |
| `vacio.txt` | — | 0 B | Ignorado por estar vacío |

**Carpetas generadas** con `GeneradorPruebas` (semilla 42, 10 subcarpetas). Cada una contiene ficheros **únicos** (bytes aleatorios), **copias** de únicos elegidos al azar y ficheros **trampa** (mismo tamaño que un único, contenido distinto; un 10 % del número de únicos). El resultado esperado se calcula durante la generación, contando los originales distintos que se han copiado mediante un `Set`.

| Conjunto | Únicos | Copias | Trampas | Total | Tamaño | Esperado |
|---|---|---|---|---|---|---|
| `pruebaPequena` | 2.000 | 300 | 200 | 2.500 | 1–10 KB | 276 grupos / 576 ficheros |
| `pruebaMediana` | 500 | 100 | 50 | 650 | 100 KB–1 MB | 92 grupos / 192 ficheros |
| `pruebaGrande` | 20 | 5 | 2 | 27 | 20–50 MB | 3 grupos / 8 ficheros |

### 7.2. Casos normales

| ID | Entrada | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| CP-01 | `pruebaDuplicados` | 1 grupo: `a.txt`, `a - copia.txt`, `sub\a.txt` | ✅ Correcto, tras marcar `oculto.txt` con `attrib +h` (ver §10.6) **[PENDIENTE: captura]** |
| CP-02 | `pruebaPequena` | 276 grupos / 576 ficheros | ✅ 276 / 576 |
| CP-03 | `pruebaMediana` | 92 grupos / 192 ficheros | ✅ 92 / 192, 53,3 MB recuperables |
| CP-04 | `pruebaGrande` | 3 grupos / 8 ficheros | ✅ 3 / 8 |
| CP-05 | `pruebaMediana --algoritmo MD5` | Los mismos grupos que con SHA-256 | ✅ 92 / 192 |
| CP-06 | `pruebaMediana --hilos 1` | Los mismos grupos que con 12 hilos | **[PENDIENTE]** |
| CP-07 | `pruebaGrande --benchmark` | Todas las configuraciones "SÍ" | ✅ |

En todos los casos se comprobó además que no aparece ningún fichero `trampa_` en los grupos.

---

## 8. Comprobación de la concurrencia

### 8.1. Integridad de los resultados

La versión secuencial actúa como **oráculo**: la concurrente debe encontrar exactamente los mismos grupos. Como el orden de los grupos y de los ficheros dentro de cada grupo puede variar entre ejecuciones, ambos resultados se convierten a `Set<Set<Path>>` (conjunto de grupos, cada uno un conjunto de ficheros) antes de compararlos con `equals`, que en un `Set` no tiene en cuenta el orden.

El `Benchmark` hace esta comprobación **en cada repetición**, no solo en una, porque un error de concurrencia puede aparecer solo en algunas ejecuciones. La variable `correcto` actúa como **bandera**: empieza a `true`, pasa a `false` en el primer fallo y no vuelve a cambiar.

**Resultado:** en los 3 conjuntos × 7 configuraciones de hilos × 5 repeticiones (105 ejecuciones concurrentes), todas coincidieron con la referencia.

### 8.2. Finalización correcta de los hilos

Todas las ejecuciones terminan con `Process finished with exit code 0`. Si el pool no se cerrara, sus hilos (no *daemon*) mantendrían viva la JVM y el programa no terminaría.

### 8.3. Ausencia de bloqueos

Ninguna ejecución se ha quedado colgada, incluidas las de 16 hilos (más hilos que procesadores lógicos) y las de 1 hilo.

---

## 9. Pruebas de rendimiento

### 9.1. Condiciones de ejecución

| Elemento | Valor |
|---|---|
| CPU | **[Ryzen 5 7430 U]** AMD, 6 núcleos / 12 procesadores lógicos |
| RAM | **[16GB DDR4]** |
| Disco | **[SSD]** |
| Sistema operativo | Windows **[11 PRO]** |
| Java | **[JDK26]** |
| Entorno | IntelliJ IDEA, con otras aplicaciones abiertas |

### 9.2. Metodología

- Se mide **solo la fase 2** (cálculo de hashes), que es la que se paraleliza. El escaneo es común a ambas versiones.
- Se mide con `System.nanoTime()` (reloj monotónico), no con `currentTimeMillis()`, que puede saltar si se ajusta la hora del sistema.
- **3 rondas de calentamiento** sin medir (secuencial y concurrente), para que la JVM cargue las clases, el compilador JIT optimice el código y los ficheros entren en la caché del sistema operativo.
- **5 repeticiones** por configuración; se muestra la media.
- **Speedup** = tiempo medio secuencial / tiempo medio concurrente.
- **Eficiencia** = speedup / nº de hilos.

### 9.3. Resultados

**Conjunto pequeño** (2.500 ficheros de 1–10 KB):

| Configuración | Media (ms) | Speedup | Eficiencia |
|---|---|---|---|
| Secuencial | 89,55 | 1,00x | — |
| 1 hilo | 88,93 | 1,01x | 101 % |
| 2 hilos | 53,83 | 1,66x | 83 % |
| 4 hilos | 31,73 | 2,82x | 71 % |
| 6 hilos | 29,42 | 3,04x | 51 % |
| 8 hilos | 25,43 | 3,52x | 44 % |
| **12 hilos** | **25,08** | **3,57x** | 30 % |
| 16 hilos | 26,95 | 3,32x | 21 % |

**Conjunto mediano** (650 ficheros de 100 KB–1 MB):

| Configuración | Media (ms) | Speedup | Eficiencia |
|---|---|---|---|
| Secuencial | 173,20 | 1,00x | — |
| 1 hilo | 173,37 | 1,00x | 100 % |
| 2 hilos | 91,46 | 1,89x | 95 % |
| 4 hilos | 48,61 | 3,56x | 89 % |
| 6 hilos | 35,38 | 4,90x | 82 % |
| 8 hilos | 32,45 | 5,34x | 67 % |
| **12 hilos** | **25,64** | **6,75x** | 56 % |
| 16 hilos | 24,92 | 6,95x | 43 % |

**Conjunto grande** (27 ficheros de 20–50 MB):

| Configuración | Media (ms) | Speedup | Eficiencia |
|---|---|---|---|
| Secuencial | 475,99 | 1,00x | — |
| 1 hilo | 487,48 | 0,98x | 98 % |
| 2 hilos | 268,91 | 1,77x | 89 % |
| 4 hilos | 160,79 | 2,96x | 74 % |
| 6 hilos | 115,88 | 4,11x | 68 % |
| 8 hilos | 107,54 | 4,43x | 55 % |
| **12 hilos** | **76,54** | **6,22x** | 52 % |
| 16 hilos | 81,45 | 5,84x | 37 % |

En todas las configuraciones el resultado coincidió con el secuencial.

### 9.4. Análisis

**La concurrencia mejora claramente el rendimiento:** entre 3,6x y 6,8x con 12 hilos, según el conjunto.

**1 hilo ≈ secuencial (0,98x–1,01x).** Esta diferencia mide el coste de gestionar el pool (enviar tareas, crear `Future`s, `get()`), que es como mucho de un 2–3 %: despreciable.

**Escalado según el número de hilos.** La curva coincide con el hardware (6 núcleos físicos, 12 lógicos con SMT):

- **1 → 6 hilos:** la mejora es casi lineal en el conjunto mediano (eficiencia > 80 %): cada hilo dispone de un núcleo físico.
- **6 → 12 hilos:** se sigue mejorando, pero menos por cada hilo añadido: los hilos pasan a compartir núcleo físico (SMT) y sus unidades de cálculo. Aun así, se superan las 6x con 6 núcleos, así que el SMT sí aporta en esta carga.
- **Más de 12 hilos:** no mejora o empeora (de 6,22x a 5,84x en el grande; de 3,57x a 3,32x en el pequeño). Hay más hilos que procesadores lógicos y se pierde tiempo en cambios de contexto. La pequeña mejora del mediano con 16 hilos (6,95x frente a 6,75x) está dentro del ruido de medición (§9.5).

→ **Conclusión: el número óptimo de hilos coincide con el de procesadores lógicos**, lo que justifica usar `availableProcessors()` por defecto.

**Influencia del tamaño de los ficheros.** Con ficheros pequeños el máximo es 3,57x; con medianos, 6,75x. En el conjunto pequeño, cada tarea calcula el hash de unos pocos KB (microsegundos), y el coste fijo de cada tarea (enviarla al pool, crear el `Future`, abrir y cerrar el fichero, el `get()` del hilo principal) es una parte importante del total. Con ficheros de cientos de KB, cada tarea tiene mucho más trabajo útil y ese coste fijo se diluye.

**Granularidad y desequilibrio de carga (conjunto grande).** El conjunto grande tiene muy pocos candidatos (en torno a 10 **[PENDIENTE: confirmar el nº exacto]**) y de tamaño muy desigual (20–50 MB). Se observa:

| Hilos | Rondas aproximadas (≈10 ficheros) | Speedup |
|---|---|---|
| 6 | 2 | 4,11x |
| 8 | 2 | 4,43x (casi no mejora) |
| 12 | 1 | 6,22x (salto) |

Como un fichero no se puede repartir entre hilos, el tiempo baja a saltos según el número de "rondas" (`⌈ficheros / hilos⌉`). Pasar de 6 a 8 hilos no reduce el número de rondas, y por eso apenas mejora. Además, con 12 hilos el tiempo total (≈77 ms) se aproxima a lo que tarda en calcularse el hash del **fichero más grande** por sí solo: el programa no puede terminar antes que su tarea más lenta.

### 9.5. Factores que afectan a las mediciones

- **Calentamiento de la JVM.** La primera ejecución secuencial, en frío, tardaba 267 ms en el conjunto pequeño; con calentamiento, unos 90 ms. Sin calentamiento, el speedup parecía de 3,46x con 4 hilos, cuando en realidad es de 2,82x.
- **Caché del sistema operativo.** Tras el calentamiento, los ficheros están en la caché de RAM de Windows y no se leen del disco. Las mediciones reflejan el caso **"en caliente"**, en el que el cuello de botella es la CPU (cálculo de SHA-256). En frío, el resultado dependería del disco, y en un disco mecánico la concurrencia podría incluso empeorar el rendimiento por los saltos del cabezal entre ficheros. **[PENDIENTE: medición en frío del conjunto grande tras reiniciar, si da tiempo]**
- **Ruido.** Repetir el mismo benchmark dio, para el mediano con 12 hilos, 6,29x en una ejecución y 6,75x en otra. Diferencias menores del 5–10 % entre configuraciones no son significativas.

### 9.6. SHA-256 frente a MD5

En una ejecución sin calentamiento con 12 hilos sobre `pruebaMediana`, MD5 tardó 105,45 ms frente a unos 52 ms con SHA-256, al contrario de lo que cabría esperar de un algoritmo más simple. La explicación probable es que la CPU dispone de **instrucciones de aceleración por hardware para SHA-256**, que la JVM utiliza automáticamente, mientras que MD5 se calcula por software. **[PENDIENTE: confirmar con `--benchmark` para ambos algoritmos y comprobar las extensiones SHA del modelo de CPU]**

---

## 10. Problemas encontrados y soluciones

### 10.1. `finally` dentro del bucle de recogida → programa colgado

**Problema:** el `finally { pool.shutdownNow(); }` se colocó inicialmente en el `try` **interior**, el de cada iteración del bucle de `get()`. Se ejecutaba tras recoger el **primer** resultado: `shutdownNow()` descartaba las tareas de la cola, que nunca se ejecutarían, y sus `Future` nunca recibirían resultado, así que el siguiente `get()` sobre una de ellas **esperaba para siempre**.

**Por qué no se detectaba:** con la carpeta de prueba manual (4 ficheros, 4 hilos) todas las tareas arrancaban a la vez y no había cola. El fallo solo aparece cuando hay más tareas que hilos.

**Solución:** un `try/finally` **exterior** que envuelve todo el trabajo con el pool, de modo que `shutdownNow()` se ejecuta una sola vez, al salir del método.

### 10.2. Bandera de corrección que se "reseteaba"

**Problema:** en el `Benchmark`, la comprobación tenía un `else { correcto = true; }`, así que la variable reflejaba solo la **última** repetición. Un fallo en la repetición 2 quedaba oculto si la 3 era correcta.

**Solución:** eliminar el `else`. La bandera empieza en `true` y solo puede pasar a `false`.

### 10.3. Calentamiento insuficiente

**Problema:** con una sola ronda de calentamiento, la versión de 1 hilo parecía un 15 % más rápida que la secuencial (1,15x), lo que no tiene sentido porque hace el mismo trabajo y además gestiona el pool. El JIT seguía optimizando `Hasher.calcular` durante las repeticiones del secuencial, que se medía primero.

**Solución:** 3 rondas de calentamiento de ambas versiones. La versión de 1 hilo pasó a 1,01x.

### 10.4. Mensajes de error de las tareas

**Problema:** `get()` envuelve la excepción original en una `ExecutionException`, y `e.getMessage()` mostraba `java.io.IOException: ...`, distinto del formato de la versión secuencial.

**Solución:** usar `e.getCause().getMessage()` para obtener el mensaje de la excepción original.

### 10.5. Salida desordenada en consola

**Problema:** al imprimir resultados por `System.out` y errores por `System.err`, la consola de IntelliJ mezclaba ambos canales (aparecía `Speedup: Errores: 0`).

**Solución:** reorganizar el `Main` en dos bloques: primero se calcula todo y después se muestra todo.

### 10.6. Fichero oculto que no se ignoraba

**Problema:** `oculto.txt` aparecía como duplicado. El atributo "oculto" de Windows no se conserva al comprimir y descomprimir la carpeta.

**Solución:** marcarlo con `attrib +h`. Queda documentado en el README.

### 10.7. Clases en el paquete por defecto

**Problema:** al crear `GenerarConjuntos` en un paquete con nombre, no podía usar `GeneradorPruebas`, que estaba en el paquete por defecto. En Java, las clases del paquete por defecto **no se pueden importar** desde un paquete con nombre.

**Solución:** colocar todas las clases en el mismo paquete.

### 10.8. Errores menores

- *Off-by-one* al crear las subcarpetas (`i < 9` creaba 9 carpetas en lugar de 10).
- `random.nextInt(min, max)` excluye `max`: hace falta `max + 1`.
- El resultado esperado del generador se calculaba inicialmente sin contar los originales de cada grupo; se corrigió usando un `Set` de originales copiados (un mismo original puede copiarse varias veces).

---

## 11. Limitaciones y posibles mejoras

### Limitaciones

- **Mediciones solo en caliente** (ficheros en la caché del SO): no reflejan el coste de lectura del disco.
- **Carpetas ocultas:** se ignoran los *ficheros* ocultos, pero se recorre el contenido de las *carpetas* ocultas (por ejemplo `.git`), cuyos ficheros no están marcados individualmente como ocultos.
- **Pocas tareas grandes:** con pocos ficheros de gran tamaño, el reparto queda limitado por el fichero más grande (§9.4).
- **Colisiones de hash:** se asume que mismo hash implica mismo contenido. Con SHA-256 es razonable; con MD5 existen colisiones fabricadas a propósito.
- **Comportamiento dependiente del SO:** `Files.isHidden` mira el atributo "oculto" en Windows y el punto inicial del nombre en Linux/macOS.
- **Memoria:** el hilo principal guarda un `Future` por cada candidato; con millones de ficheros, este mapa sería grande.
- **El generador** convierte el tamaño a `int`, así que no admite ficheros de más de 2 GB.

### Posibles mejoras

| Mejora | Detalle |
|---|---|
| Progreso en vivo | Un `AtomicLong` de bytes procesados, actualizado por los trabajadores, y un hilo planificado (`ScheduledExecutorService`) que lo muestre cada segundo |
| Nombres de hilo visibles | Un `ThreadFactory` propio para mostrar qué hilo procesa cada fichero |
| Tiempo límite | `get(timeout, unidad)` para no esperar indefinidamente a un fichero en una unidad de red bloqueada |
| Hash parcial previo | Calcular primero el hash de los primeros KB de cada candidato y solo hacer el hash completo de los que coincidan. Reduciría mucho la lectura en ficheros grandes del mismo tamaño |
| Saltar carpetas ocultas | Implementar `preVisitDirectory` devolviendo `SKIP_SUBTREE` (sin excluir la carpeta raíz) |
| Verificación byte a byte | Comparación final de los ficheros de cada grupo para descartar colisiones |
| Benchmark con dispersión | Mostrar mínimo, máximo o desviación típica, además de la media |
| Benchmark en frío | Medir sin caché del SO para estudiar el efecto del disco |
| Acciones sobre los duplicados | Exportar el informe o mover las copias a una carpeta de revisión |

---

## 12. Conclusiones

Se ha desarrollado una herramienta funcional que encuentra correctamente los ficheros duplicados de una carpeta, informa del espacio recuperable y gestiona los errores de entrada y de ficheros sin detenerse.

En cuanto a la concurrencia:

- El diseño basado en **tareas que devuelven su resultado** (`Callable` + `Future`) y un **único hilo escritor** elimina por construcción las condiciones de carrera, sin necesidad de estructuras concurrentes ni cerrojos.
- La versión concurrente da **exactamente el mismo resultado** que la secuencial en todas las pruebas (105 ejecuciones comprobadas).
- La mejora de rendimiento es **real y significativa**: hasta 6,75x en el caso más favorable.
- El número óptimo de hilos coincide con el de **procesadores lógicos** del equipo.
- La concurrencia **no siempre escala igual**: depende del tamaño de las tareas (coste fijo por tarea), de su número (granularidad) y del hardware (núcleos físicos frente a lógicos).

Durante el desarrollo se han encontrado varios de los problemas típicos de la programación concurrente: un cierre del pool mal colocado que solo se manifestaba con suficientes tareas, y mediciones engañosas por el calentamiento de la JVM y la caché del SO. Ambos refuerzan la importancia de probar con volúmenes de datos realistas y de medir con metodología.

Se han cumplido los objetivos planteados. Quedan como líneas de mejora el progreso en vivo, el hash parcial y las mediciones en frío.

---

## 13. Referencias

- Oracle. *Java SE API: `java.util.concurrent.ExecutorService`, `Executors`, `Future`, `Callable`.* Documentación oficial de Java.
- Oracle. *Java SE API: `java.nio.file.Files` (`walkFileTree`, `isHidden`, `newInputStream`), `FileVisitor`, `SimpleFileVisitor`.*
- Oracle. *Java SE API: `java.security.MessageDigest`, `java.util.HexFormat`.*
- Oracle. *The Java Tutorials: Concurrency* (Executors, Thread Pools).
- Apuntes de la UD2 del módulo Programación de Servicios y Procesos, IES Celia Viñas.
- Herramientas de búsqueda de duplicados consultadas: `fdupes`, `jdupes`, `rmlint`, `dupeGuru`.
- **[PENDIENTE: añadir enlaces concretos y otras fuentes consultadas]**

---

## 14. Anexo: uso de inteligencia artificial

### Herramienta y forma de uso

Se ha utilizado **Claude** (Anthropic) como **asistente/profesor** durante todo el desarrollo. Se le pidió expresamente que no generase la solución completa, sino que guiase paso a paso, explicase los conceptos y diese código parcial. La conversación completa se entrega junto al proyecto.

### Prompts relevantes

| # | Prompt (resumido) | Uso |
|---|---|---|
| 1 | "Tengo que hacer el proyecto del tema 2 [...] puedo hacer una reversión del anterior con hilos en vez de procesos. Haz de profesor/asistente y no generes código completo." | Planteamiento y propuesta de arquitectura |
| 2 | "Hagamos la ampliación [a duplicados] para mejorarlo." | Diseño de las fases tamaño → hash |
| 3 | "Pásame el esqueleto [de la clase Escaner]" / "Explícame qué hace cada cosa" | Esqueletos con huecos y explicaciones de `walkFileTree`, `computeIfAbsent`, etc. |
| 4 | "¿Cómo funciona el método computeIfAbsent?" / "¿Qué hacen Future y pool.submit?" | Explicaciones conceptuales |
| 5 | Elección entre mapa compartido o tareas que devuelven resultado | Decisión de diseño de concurrencia (elegida por el alumno, opción B) |
| 6 | "¿Ahora está bien la clase o debo añadir algo?" | Revisión de código: detectó el `finally` mal colocado y el mensaje de `ExecutionException` |
| 7 | "Pásame directamente la clase para probar el generador" / "Pásame el main corregido" | Código de prueba y de presentación |
| 8 | Envío de las tablas de rendimiento | Ayuda en la interpretación de los resultados |
| 9 | "Genera el doc.md y un README con todos los datos" | Borrador de esta memoria |

### Qué escribió el alumno y qué se aprovechó de la IA

| Parte | Autoría |
|---|---|
| `Hasher` | Alumno (de la práctica UD1) |
| `Escaner` | Alumno, completando un esqueleto con huecos y pistas |
| `BuscadorSecuencial` | Alumno, paso a paso con pistas |
| `BuscadorConcurrente` | Alumno, paso a paso: pool, envío de tareas, recogida y gestión de excepciones. La IA explicó la estructura y detectó dos errores en la revisión |
| `GeneradorPruebas` | Mixto: el alumno escribió la mayor parte (TODOs 1–3); la IA proporcionó los bloques de copias, trampas y resumen |
| `Benchmark` | Mixto: esqueleto, `record Medicion` y formato de la tabla por parte de la IA; medición, cálculo de medias y comprobación por parte del alumno |
| `Informe`, `Main` final, `GenerarConjuntos` | Generados por la IA (código de presentación y de lectura de argumentos, sin lógica concurrente), revisados y probados por el alumno |
| Decisiones de diseño | Del alumno: reutilizar la UD1, ampliar a duplicados, descartar vacíos y ocultos, opción B para los resultados, opciones con nombre en la línea de comandos, tamaños de los conjuntos de prueba |
| Esta memoria y el README | Borrador generado por la IA a partir de la conversación; revisado y completado por el alumno |

### Propuestas descartadas o corregidas

- Se descartó la opción de un mapa compartido entre hilos (§5.5).
- La IA indicó inicialmente que las tareas en marcha no se detendrían con `shutdownNow()`; se corrigió al comprobar que `Files.newInputStream` usa un canal interrumpible (§5.6).
- La IA predijo que el SMT aportaría poco; las mediciones del conjunto mediano mostraron que sí aporta (más de 6x con 6 núcleos).
- Se aplazó la mejora de saltar carpetas ocultas (`preVisitDirectory`) para simplificar.

### Cómo se verificó el código

- **Resultado esperado conocido:** el generador calcula de antemano cuántos grupos y ficheros duplicados deben encontrarse, y se comparó con la salida del programa en los tres conjuntos.
- **Comparación con la versión secuencial** en cada repetición del benchmark.
- **Ficheros trampa:** se comprobó que ninguno aparece en los resultados.
- **Casos de entrada incorrecta** probados uno a uno (§7.3).
- **Comprensión:** cada fragmento se revisó y se pidieron explicaciones de lo que no estaba claro (patrón Visitor, `computeIfAbsent`, `Future`, `finally`, interrupciones, `record`...).

