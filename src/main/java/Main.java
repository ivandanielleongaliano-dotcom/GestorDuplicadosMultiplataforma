import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Buscador de ficheros duplicados con cálculo concurrente de hashes.
 *
 * Uso: java Main <carpeta> [--hilos N] [--algoritmo ALG] [--grupos N] [--benchmark] [--ayuda]
 */
public class Main {

    /** Opciones de ejecución leídas de la línea de comandos. */
    private record Opciones(Path carpeta, int hilos, String algoritmo, int maxGrupos, boolean benchmark) {}

    public static void main(String[] args) {
        try {
            Opciones op = leerArgumentos(args);
            ejecutar(op);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println();
            mostrarAyuda();
            System.exit(1);
        } catch (IOException e) {
            System.err.println("Error de entrada/salida: " + e.getMessage());
            System.exit(2);
        }
    }

    // ===================== LECTURA Y VALIDACIÓN DE ARGUMENTOS =====================

    private static Opciones leerArgumentos(String[] args) {
        // Valores por defecto
        Path carpeta = null;
        int hilos = Runtime.getRuntime().availableProcessors();
        String algoritmo = "SHA-256";
        int maxGrupos = 5;
        boolean benchmark = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--hilos" -> {
                    hilos = leerEntero(args, i, "--hilos");
                    i++;   // saltar el valor ya leído
                }
                case "--algoritmo" -> {
                    algoritmo = leerValor(args, i, "--algoritmo");
                    i++;
                }
                case "--grupos" -> {
                    maxGrupos = leerEntero(args, i, "--grupos");
                    i++;
                }
                case "--benchmark" -> benchmark = true;
                case "--ayuda" -> {
                    mostrarAyuda();
                    System.exit(0);
                }
                default -> {
                    if (args[i].startsWith("--")) {
                        throw new IllegalArgumentException("Opción desconocida: " + args[i]);
                    }
                    if (carpeta != null) {
                        throw new IllegalArgumentException("Solo se puede indicar una carpeta (sobra: " + args[i] + ")");
                    }
                    carpeta = Path.of(args[i]);
                }
            }
        }

        // Validaciones
        if (carpeta == null) {
            throw new IllegalArgumentException("Falta la carpeta a analizar");
        }
        if (!Files.isDirectory(carpeta)) {
            throw new IllegalArgumentException("No existe o no es una carpeta: " + carpeta.toAbsolutePath());
        }
        if (hilos < 1) {
            throw new IllegalArgumentException("--hilos debe ser al menos 1");
        }
        if (maxGrupos < 0) {
            throw new IllegalArgumentException("--grupos no puede ser negativo");
        }
        // El algoritmo se valida UNA sola vez aquí, no por cada fichero
        try {
            MessageDigest.getInstance(algoritmo);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalArgumentException("Algoritmo no soportado: " + algoritmo + " (prueba SHA-256, SHA-1 o MD5)");
        }

        return new Opciones(carpeta, hilos, algoritmo, maxGrupos, benchmark);
    }

    /** Devuelve el valor que sigue a una opción, o error si no lo hay. */
    private static String leerValor(String[] args, int i, String opcion) {
        if (i + 1 >= args.length) {
            throw new IllegalArgumentException(opcion + " necesita un valor");
        }
        return args[i + 1];
    }

    /** Como leerValor, pero además comprueba que sea un número entero. */
    private static int leerEntero(String[] args, int i, String opcion) {
        String valor = leerValor(args, i, opcion);
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(opcion + " debe ser un número entero (recibido: " + valor + ")");
        }
    }

    // ===================== EJECUCIÓN =====================

    private static void ejecutar(Opciones op) throws IOException {
        System.out.println("Analizando: " + op.carpeta().toAbsolutePath());
        System.out.println("Hilos: " + op.hilos() + " | Algoritmo: " + op.algoritmo());

        // Fase 1: escanear y agrupar por tamaño (un solo hilo)
        Escaner escaner = new Escaner();
        Map<Long, List<Path>> candidatos = escaner.agruparPorTamano(op.carpeta());

        // Fase 2: calcular hashes de los candidatos en paralelo
        BuscadorConcurrente buscador = new BuscadorConcurrente(op.hilos());
        long inicio = System.nanoTime();
        Map<String, List<Path>> duplicados = buscador.buscar(candidatos, op.algoritmo());
        double ms = (System.nanoTime() - inicio) / 1_000_000.0;

        // Resultados
        List<String> errores = new ArrayList<>();
        errores.addAll(escaner.getErrores());
        errores.addAll(buscador.getErrores());

        Informe.mostrar(duplicados, errores, op.maxGrupos());
        System.out.printf("%nTiempo de cálculo de hashes: %.2f ms%n", ms);

        // Benchmark opcional: secuencial vs concurrente con varias configuraciones
        if (op.benchmark()) {
            System.out.println();
            System.out.println("=== BENCHMARK ===");
            Benchmark benchmark = new Benchmark(candidatos, op.algoritmo(), 5);
            benchmark.ejecutar(new int[]{1, 2, 4, 6, 8, 12, 16});
        }
    }

    // ===================== AYUDA =====================

    private static void mostrarAyuda() {
        System.out.println("""
                Uso: java Main <carpeta> [opciones]

                Busca ficheros duplicados en <carpeta> y sus subcarpetas.

                Opciones:
                  --hilos N        Hilos para calcular hashes (por defecto: nº de procesadores)
                  --algoritmo ALG  Algoritmo de hash: SHA-256, SHA-1, MD5 (por defecto: SHA-256)
                  --grupos N       Cuántos grupos mostrar en el informe (por defecto: 5)
                  --benchmark      Compara secuencial vs concurrente con 1..16 hilos
                  --ayuda          Muestra esta ayuda

                Ejemplos:
                  java Main pruebaMediana
                  java Main pruebaGrande --hilos 4 --benchmark
                """);
    }
}