import java.io.IOException;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Fase 2 en versión secuencial: calcula el hash de cada fichero candidato
 * en un único hilo y agrupa los que tienen el mismo hash.
 * <p>
 * Sirve como referencia: (1) de tiempo, para comparar con la versión concurrente,
 * y (2) de corrección, porque ambas deben dar exactamente los mismos grupos.
 */
public class BuscadorSecuencial {

    private final List<String> errores = new ArrayList<>();

    public Map<String, List<Path>> buscar(Map<Long, List<Path>> candidatos, String algoritmo) {
        Map<String, List<Path>> porHash = new HashMap<>();
        for (List<Path> grupo : candidatos.values()) {
            for (Path fichero : grupo) {
                try {
                    String hash = Hasher.calcular(fichero, algoritmo);
                    porHash.computeIfAbsent(hash, k -> new ArrayList<>()).add(fichero);
                } catch (IOException | NoSuchAlgorithmException e) {
                    errores.add(fichero + " -> " + e.getMessage());
                }
            }
        }
        porHash.values().removeIf(lista -> lista.size() < 2);
        return porHash;
    }

    public List<String> getErrores() {
        return errores;
    }
}
