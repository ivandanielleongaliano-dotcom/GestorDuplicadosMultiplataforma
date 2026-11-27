import java.nio.file.Path;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {
        Path raiz = Path.of("pruebaDuplicados");   // de momento fijo; luego vendrá de args
        String algoritmo = "SHA-256";

        // PASO 1: escanear y agrupar por tamaño
        Escaner escaner = new Escaner();
        Map<Long, List<Path>> candidatos = escaner.agruparPorTamano(raiz);
        // PASO 2: buscar duplicados por hash, midiendo el tiempo
        // PASO 2: buscar duplicados por hash, midiendo el tiempo
        BuscadorSecuencial secuencial = new BuscadorSecuencial();

        long inicio = System.nanoTime();                                   // miro el cronómetro
        Map<String, List<Path>> duplicados = secuencial.buscar(candidatos, algoritmo);  // lo que quiero medir
        long fin = System.nanoTime();                                      // vuelvo a mirarlo

        double ms = (fin - inicio) / 1_000_000.0;
        System.out.println("Tiempo secuencial: " + ms + " ms");
        // PASO 3: mostrar resultados
        int numGrupo = 1;
        for (Map.Entry<String, List<Path>> entrada : duplicados.entrySet()) {
            String hash = entrada.getKey();
            List<Path> ficheros = entrada.getValue();

            System.out.println("Grupo " + numGrupo + " (" + ficheros.size() + " ficheros) - hash " + hash);

            for (Path fichero : ficheros) {
                System.out.println("   " + fichero.toString());
            }
            numGrupo++;
        }
        // PASO 4: mostrar errores
        int totalErrores = escaner.getErrores().size() + secuencial.getErrores().size();
        System.out.println();
        System.err.println("Errores: " + totalErrores);

        for (String error : escaner.getErrores()) {
            System.err.println("   " + error);
        }

        for (String error : secuencial.getErrores()) {
            System.err.println("   " + error);
        }

        // PASO 2b: buscar duplicados con hilos, midiendo el tiempo
        int numHilos = 4;
        BuscadorConcurrente concurrente = new BuscadorConcurrente(numHilos);

        long inicioC = System.nanoTime();
        Map<String, List<Path>> duplicadosConcurrente = concurrente.buscar(candidatos, algoritmo);
        long finC = System.nanoTime();

        double msC = (finC - inicioC) / 1_000_000.0;
        System.out.println("Tiempo concurrente (" + numHilos + " hilos): " + msC + " ms");
        System.out.printf("Speedup: %.2fx%n", ms / msC);

        // Comprobación de corrección: ambas versiones deben encontrar los mismos grupos
        boolean iguales = normalizar(duplicados).equals(normalizar(duplicadosConcurrente));
        System.out.println("¿Mismos resultados en ambas versiones? " + (iguales ? "SÍ" : "NO ← ERROR"));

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
