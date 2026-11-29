import java.nio.file.Path;
import java.util.*;

/**
 * Compara el rendimiento de la versión secuencial y la concurrente
 * con distintos números de hilos, con calentamiento y repeticiones.
 */
public class Benchmark {

    /** Rondas de calentamiento sin medir (JIT + caché del SO). */
    private static final int RONDAS_CALENTAMIENTO = 3;

    /** Resultado de una ejecución: cuánto tardó y qué encontró. */
    private record Medicion(double ms, Map<String, List<Path>> resultado) {}

    private final Map<Long, List<Path>> candidatos;
    private final String algoritmo;
    private final int repeticiones;

    public Benchmark(Map<Long, List<Path>> candidatos, String algoritmo, int repeticiones) {
        if (repeticiones < 1) {
            throw new IllegalArgumentException("Las repeticiones deben ser al menos 1 (recibido: " + repeticiones + ")");
        }
        this.candidatos = candidatos;
        this.algoritmo = algoritmo;
        this.repeticiones = repeticiones;
    }

    public void ejecutar(int[] configuracionesHilos) {
        if (configuracionesHilos.length == 0) {
            throw new IllegalArgumentException("Hay que indicar al menos una configuración de hilos");
        }

        // Calentamiento: varias rondas sin medir para que el JIT optimice el código
        // y los ficheros entren en la caché del SO antes de empezar a medir
        System.out.println("Calentando (" + RONDAS_CALENTAMIENTO + " rondas)...");
        for (int i = 0; i < RONDAS_CALENTAMIENTO; i++) {
            medirSecuencial();
            medirConcurrente(configuracionesHilos[0]);
        }

        // Secuencial: media de N repeticiones y resultado de referencia
        double sumaSecuencial = 0;
        Set<Set<Path>> referencia = null;

        for (int i = 0; i < repeticiones; i++) {
            Medicion m = medirSecuencial();
            sumaSecuencial += m.ms();
            referencia = normalizar(m.resultado());
        }

        double mediaSecuencial = sumaSecuencial / repeticiones;

        System.out.println();
        System.out.printf("%-15s %12s %10s %12s%n", "Configuración", "Media (ms)", "Speedup", "¿Correcto?");
        System.out.printf("%-15s %12.2f %9.2fx %12s%n", "Secuencial", mediaSecuencial, 1.0, "referencia");

        // Concurrente: para cada nº de hilos, media de N repeticiones
        // y comprobación de que TODAS coinciden con la referencia
        for (int numHilos : configuracionesHilos) {
            double suma = 0;
            boolean correcto = true;   // bandera: solo se baja, nunca se vuelve a subir

            for (int i = 0; i < repeticiones; i++) {
                Medicion m = medirConcurrente(numHilos);
                suma += m.ms();
                if (!normalizar(m.resultado()).equals(referencia)) {
                    correcto = false;
                }
            }

            double media = suma / repeticiones;
            double speedup = mediaSecuencial / media;

            System.out.printf("%-15s %12.2f %9.2fx %12s%n",
                    numHilos + (numHilos == 1 ? " hilo" : " hilos"),
                    media,
                    speedup,
                    correcto ? "SÍ" : "NO ← ERROR");
        }
    }

    /** Ejecuta una vez la versión secuencial. */
    private Medicion medirSecuencial() {
        BuscadorSecuencial secuencial = new BuscadorSecuencial();
        long inicio = System.nanoTime();
        Map<String, List<Path>> resultado = secuencial.buscar(candidatos, algoritmo);
        long fin = System.nanoTime();
        return new Medicion((fin - inicio) / 1_000_000.0, resultado);
    }

    /** Ejecuta una vez la versión concurrente con numHilos hilos. */
    private Medicion medirConcurrente(int numHilos) {
        BuscadorConcurrente concurrente = new BuscadorConcurrente(numHilos);
        long inicio = System.nanoTime();
        Map<String, List<Path>> resultado = concurrente.buscar(candidatos, algoritmo);
        long fin = System.nanoTime();
        return new Medicion((fin - inicio) / 1_000_000.0, resultado);
    }

    /** Convierte un resultado en conjunto de conjuntos para compararlo sin importar el orden. */
    private static Set<Set<Path>> normalizar(Map<String, List<Path>> resultado) {
        Set<Set<Path>> grupos = new HashSet<>();
        for (List<Path> lista : resultado.values()) {
            grupos.add(new HashSet<>(lista));
        }
        return grupos;
    }
}