import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public class Hasher {
    public static String calcular(Path fichero, String algoritmo)
            throws IOException, NoSuchAlgorithmException {

        MessageDigest md = MessageDigest.getInstance(algoritmo);
        byte[] buffer = new byte[8192];

        try (InputStream in = Files.newInputStream(fichero)) {
            int n;
            while((n=in.read(buffer))!=-1){
                md.update(buffer, 0, n);
            }
        }

        byte[] resumen = md.digest();
        String hash= HexFormat.of().formatHex(resumen);

        return hash;
    }
}
