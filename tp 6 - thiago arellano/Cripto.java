import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

public final class Cripto {

    private static final String TRANSFORMACION = "AES/GCM/NoPadding";
    private static final int LONG_IV = 12;
    private static final int LONG_TAG_BITS = 128;
    private static final int MAX_TRAMA = 16 * 1024 * 1024;
    private static final SecureRandom RNG = new SecureRandom();
    private static final SecretKeySpec CLAVE = derivarClave();

    private Cripto() { }

    private static SecretKeySpec derivarClave() {
        // Ambos extremos deben usar el mismo secreto. Se puede cambiar con la variable CHAT_CLAVE.
        String secreto = System.getenv("CHAT_CLAVE");
        if (secreto == null || secreto.isEmpty()) {
            secreto = "ChatComercio-ClaveCompartida-2026";
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(secreto.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(hash, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo derivar la clave AES", e);
        }
    }

    public static byte[] encriptar(byte[] plano) throws GeneralSecurityException {
        byte[] iv = new byte[LONG_IV];
        RNG.nextBytes(iv);                                   // IV nuevo en cada mensaje
        Cipher cipher = Cipher.getInstance(TRANSFORMACION);
        cipher.init(Cipher.ENCRYPT_MODE, CLAVE, new GCMParameterSpec(LONG_TAG_BITS, iv));
        byte[] cifrado = cipher.doFinal(plano);
        byte[] trama = new byte[LONG_IV + cifrado.length];
        System.arraycopy(iv, 0, trama, 0, LONG_IV);
        System.arraycopy(cifrado, 0, trama, LONG_IV, cifrado.length);
        return trama;
    }

    public static byte[] desencriptar(byte[] trama) throws GeneralSecurityException {
        if (trama.length <= LONG_IV) {
            throw new GeneralSecurityException("Trama demasiado corta");
        }
        byte[] iv = Arrays.copyOfRange(trama, 0, LONG_IV);
        Cipher cipher = Cipher.getInstance(TRANSFORMACION);
        cipher.init(Cipher.DECRYPT_MODE, CLAVE, new GCMParameterSpec(LONG_TAG_BITS, iv));
        return cipher.doFinal(trama, LONG_IV, trama.length - LONG_IV);
    }

    public static byte[] enviar(DataOutputStream out, byte[] plano) throws IOException, GeneralSecurityException {
        byte[] trama = encriptar(plano);
        out.writeInt(trama.length);
        out.write(trama);
        out.flush();
        return trama;
    }

    public static byte[] recibir(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n <= 0 || n > MAX_TRAMA) {
            throw new IOException("Longitud de trama invalida: " + n);
        }
        byte[] trama = new byte[n];
        in.readFully(trama);
        return trama;
    }

    public static String resumen(byte[] trama) {
        byte[] inicio = Arrays.copyOf(trama, Math.min(18, trama.length));
        return "AES-256-GCM | " + trama.length + " bytes | " + Base64.getEncoder().encodeToString(inicio) + "...";
    }
}
