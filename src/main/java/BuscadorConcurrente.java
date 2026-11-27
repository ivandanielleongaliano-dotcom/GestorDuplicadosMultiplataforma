import java.io.IOException;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;

/**
 * Fase 2 en versión concurrente: reparte el cálculo de hashes entre un pool de hilos.
 * <p>
 * Diseño de concurrencia:
 * - Cada tarea calcula el hash de UN fichero y lo DEVUELVE (no escribe en nada compartido).
 * - Solo el hilo principal construye el mapa de resultados -> sin condiciones de carrera.
 * - Future.get() es el punto de sincronización: bloquea hasta que la tarea termina.
 */
public class BuscadorConcurrente {

    private final int numHilos;
    private final List<String> errores = new ArrayList<>();

    public BuscadorConcurrente(int numHilos) {
        if(numHilos<1){
            throw new IllegalArgumentException("El número de hilos debe ser al menos 1 (recibido: " + numHilos + ")");
        }
        this.numHilos = numHilos;
    }

    public Map<String, List<Path>> buscar(Map<Long, List<Path>> candidatos, String algoritmo) {
        Map<String, List<Path>> porHash = new HashMap<>();

        ExecutorService pool = Executors.newFixedThreadPool(numHilos);
        try {

            // Enviar todas las tareas
            Map<Path, Future<String>> pendientes = new HashMap<>();
            for (List<Path> grupo : candidatos.values()) {
                for (Path fichero : grupo) {
                    Future<String> futuro = pool.submit(() -> Hasher.calcular(fichero, algoritmo));
                    pendientes.put(fichero, futuro);
                }
            }

            pool.shutdown();

            // Recoger los resultados
            for (Map.Entry<Path, Future<String>> entrada : pendientes.entrySet()) {
                Path fichero = entrada.getKey();
                Future<String> futuro = entrada.getValue();
                try {
                    String hash = futuro.get();
                    porHash.computeIfAbsent(hash, k -> new ArrayList<>()).add(fichero);
                } catch (ExecutionException e) {
                    errores.add(fichero + " -> " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    pool.shutdownNow();
                    errores.add("Búsqueda interrumpida: resultados incompletos");
                    break;
                }
            }

        } finally {
            pool.shutdownNow();
        }
        porHash.values().removeIf(lista -> lista.size() < 2);
        return porHash;
    }

    public List<String> getErrores() {
        return errores;
    }
}
