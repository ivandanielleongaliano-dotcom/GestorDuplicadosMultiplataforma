# Buscador de ficheros duplicados (multihilo)

Herramienta de consola en Java que busca ficheros duplicados en una carpeta y sus subcarpetas, calculando los hashes de los ficheros en paralelo con un pool de hilos.

Práctica UD2 (Programación multihilo) del módulo Programación de Servicios y Procesos, 2.º DAM, IES Celia Viñas.
Autor: Iván Daniel León Galiano.

## Cómo funciona (resumen)

1. **Fase 1, escaneo (1 hilo):** recorre la carpeta y agrupa los ficheros por tamaño. Dos ficheros de distinto tamaño no pueden ser iguales, así que solo pasan a la fase 2 los que comparten tamaño con otro.
2. **Fase 2, hashes (N hilos):** calcula el hash (SHA-256 por defecto) de cada candidato en un pool de hilos y agrupa los ficheros con el mismo hash.
3. **Informe:** muestra los grupos de duplicados, el espacio que se podría liberar y los errores.

## Requisitos

- **Java 17 o superior** (usa `record`, `switch` con flechas, *text blocks*, `HexFormat` y `Random.nextInt(min, max)`).
- No tiene dependencias externas.

## Compilar y ejecutar

### Desde IntelliJ IDEA

1. Abrir la carpeta del proyecto.
2. Ejecutar la clase `Main`.
3. Los argumentos se indican en **Run → Edit Configurations → Program arguments**.

### Desde la terminal

Desde la raíz del proyecto:

```bash
javac -d out src/main/java/*.java
java -cp out Main pruebaMediana
```

## Uso

```
java Main <carpeta> [opciones]
```

| Opción | Descripción | Por defecto |
|---|---|---|
| `<carpeta>` | Carpeta a analizar (obligatoria) | — |
| `--hilos N` | Hilos del pool para calcular hashes | Nº de procesadores lógicos |
| `--algoritmo ALG` | `SHA-256`, `SHA-1` o `MD5` | `SHA-256` |
| `--grupos N` | Cuántos grupos muestra el informe | 5 |
| `--benchmark` | Compara secuencial frente a concurrente con 1, 2, 4, 6, 8, 12 y 16 hilos | desactivado |
| `--ayuda` | Muestra la ayuda | — |

### Ejemplos

```bash
java -cp out Main pruebaMediana
java -cp out Main pruebaGrande --hilos 4
java -cp out Main pruebaMediana --algoritmo MD5 --grupos 10
java -cp out Main pruebaGrande --benchmark
```

### Códigos de salida

| Código | Significado |
|---|---|
| 0 | Ejecución correcta |
| 1 | Argumentos incorrectos (se muestra el error y la ayuda) |
| 2 | Error de entrada/salida |

## Datos de prueba

El proyecto incluye un generador de carpetas de prueba **reproducibles** (semilla fija 42): con la misma semilla se obtiene exactamente la misma carpeta, byte a byte.

```bash
java -cp out GenerarConjuntos
```

| Carpeta | Ficheros | Tamaño por fichero | Resultado esperado |
|---|---|---|---|
| `pruebaPequena` | 2.500 | 1–10 KB | 276 grupos con 576 ficheros |
| `pruebaMediana` | 650 | 100 KB–1 MB | 92 grupos con 192 ficheros |
| `pruebaGrande` | 27 | 20–50 MB | 3 grupos con 8 ficheros |

El generador **no sobrescribe**: si la carpeta ya existe y tiene contenido, se detiene con un error. Para regenerarla, hay que borrarla antes a mano.

También se incluye `pruebaDuplicados`, una carpeta pequeña hecha a mano con casos concretos (copias, fichero vacío, fichero oculto y fichero del mismo tamaño con otro contenido).

> Nota: el atributo "oculto" de Windows no se conserva al copiar o descomprimir. Para que la prueba del fichero oculto funcione, hay que marcarlo: `attrib +h pruebaDuplicados\oculto.txt`.

## Estructura del código

| Clase | Responsabilidad |
|---|---|
| `Main` | Lee y valida los argumentos y coordina la ejecución |
| `Escaner` | Fase 1: recorre la carpeta y agrupa por tamaño |
| `Hasher` | Calcula el hash de un fichero (sin estado, seguro entre hilos) |
| `BuscadorSecuencial` | Fase 2 en un solo hilo (referencia de tiempo y de corrección) |
| `BuscadorConcurrente` | Fase 2 con un pool de hilos (`ExecutorService` + `Future`) |
| `Informe` | Muestra grupos, espacio recuperable y errores |
| `Benchmark` | Mide secuencial frente a concurrente, con calentamiento y repeticiones |
| `GeneradorPruebas` | Crea carpetas de prueba con un número conocido de duplicados |
| `GenerarConjuntos` | Genera los tres conjuntos de prueba |

La documentación técnica completa está en [`doc.md`](doc.md).
