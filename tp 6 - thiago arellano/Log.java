import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public final class Log {

    public static final String RESET    = "\u001B[0m";
    public static final String NEGRITA  = "\u001B[1m";
    public static final String ROJO     = "\u001B[31m";
    public static final String VERDE    = "\u001B[32m";
    public static final String AMARILLO = "\u001B[33m";
    public static final String AZUL     = "\u001B[34m";
    public static final String MAGENTA  = "\u001B[35m";
    public static final String CIAN     = "\u001B[36m";
    public static final String GRIS     = "\u001B[90m";

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    static {
        // Fuerza UTF-8 en la salida para que tildes y simbolos se vean bien.
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
    }

    private Log() { }

    public static void banner(String titulo) {
        String linea = "=".repeat(72);
        System.out.println(CIAN + NEGRITA + linea);
        System.out.println("  " + titulo);
        System.out.println(linea + RESET);
    }

    public static void info(String tipo, String detalle)     { linea(CIAN, "", tipo, detalle); }
    public static void ok(String tipo, String detalle)       { linea(VERDE, "", tipo, detalle); }
    public static void recibido(String tipo, String detalle) { linea(AZUL, "", tipo, detalle); }
    public static void enviado(String tipo, String detalle)  { linea(MAGENTA, "", tipo, detalle); }
    public static void cifrado(String tipo, String detalle)  { linea(GRIS, GRIS, tipo, detalle); }
    public static void aviso(String tipo, String detalle)    { linea(AMARILLO, AMARILLO, tipo, detalle); }
    public static void error(String tipo, String detalle)    { linea(ROJO, ROJO, tipo, detalle); }

    private static void linea(String colorTipo, String colorDetalle, String tipo, String detalle) {
        String hora = LocalTime.now().format(HORA);              // 12 caracteres
        String[] partes = detalle.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        // "[hh:mm:ss.SSS]" = 14 col -> TAB (col 16) -> tipo 14 col (col 30) -> TAB (col 32)
        sb.append(GRIS).append('[').append(hora).append(']').append(RESET).append('\t')
          .append(colorTipo).append(NEGRITA).append(String.format("%-14s", tipo)).append(RESET).append('\t')
          .append(colorDetalle).append(partes[0]).append(RESET);
        for (int i = 1; i < partes.length; i++) {
            sb.append('\n').append("\t\t\t\t").append(colorDetalle).append(partes[i]).append(RESET);
        }
        System.out.println(sb);
    }
}
