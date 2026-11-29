import java.nio.file.Path;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {
        Path raiz = Path.of("pruebaGrande");   // de momento fijo; luego vendrá de args
        String algoritmo = "SHA-256";
        int numHilos = 4;

        // ===================== CÁLCULO =====================

        // PASO 1: escanear y agrupar por tamaño
        Escaner escaner = new Escaner();
        Map<Long, List<Path>> candidatos = escaner.agruparPorTamano(raiz);

        Benchmark benchmark = new Benchmark(candidatos, algoritmo, 5);
        benchmark.ejecutar(new int[]{1, 2, 4, 6, 8, 12, 16});

        // PASO 2: versión secuencial, midiendo el tiempo
        BuscadorSecuencial secuencial = new BuscadorSecuencial();
        long inicio = System.nanoTime();
        Map<String, List<Path>> duplicados = secuencial.buscar(candidatos, algoritmo);
        long fin = System.nanoTime();
        double ms = (fin - inicio) / 1_000_000.0;

        // PASO 3: versión concurrente, midiendo el tiempo
        BuscadorConcurrente concurrente = new BuscadorConcurrente(numHilos);
        long inicioC = System.nanoTime();
        Map<String, List<Path>> duplicadosConcurrente = concurrente.buscar(candidatos, algoritmo);
        long finC = System.nanoTime();
        double msC = (finC - inicioC) / 1_000_000.0;

        // ===================== RESULTADOS =====================

        // Recuento de grupos y ficheros (para comparar con el resultado esperado del generador)
        int totalFicheros = 0;
        for (List<Path> grupo : duplicados.values()) {
            totalFicheros += grupo.size();
        }
        System.out.println("TOTAL: " + duplicados.size() + " grupos con " + totalFicheros + " ficheros");

        // Tiempos
        System.out.println("Tiempo secuencial: " + ms + " ms");
        System.out.println("Tiempo concurrente (" + numHilos + " hilos): " + msC + " ms");
        System.out.printf("Speedup: %.2fx%n", ms / msC);

        // Comprobación de corrección: ambas versiones deben encontrar los mismos grupos
        boolean iguales = normalizar(duplicados).equals(normalizar(duplicadosConcurrente));
        System.out.println("¿Mismos resultados en ambas versiones? " + (iguales ? "SÍ" : "NO ← ERROR"));

        // Errores de las tres fases
        List<String> errores = new ArrayList<>();
        errores.addAll(escaner.getErrores());
        errores.addAll(secuencial.getErrores());
        errores.addAll(concurrente.getErrores());

        System.out.println("Errores: " + errores.size());
        for (String error : errores) {
            System.out.println("   " + error);
        }
    }

    /**
     * Convierte el resultado a un conjunto de conjuntos, para comparar
     * dos resultados sin que importe el orden de los grupos ni de los ficheros.
     */
    private static Set<Set<Path>> normalizar(Map<String, List<Path>> resultado) {
        Set<Set<Path>> grupos = new HashSet<>();
        for (List<Path> lista : resultado.values()) {
            grupos.add(new HashSet<>(lista));
        }
        return grupos;
    }
}