import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Console;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;

public class Cliente {

    private static final int TIMEOUT_CONEXION_MS = 5_000;
    private static final int TIMEOUT_RESPUESTA_MS = 15_000;
    private static final long MAX_COMPROBANTE = 5L * 1024 * 1024;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final List<String[]> historial = new ArrayList<>();   // {hora, enviado, respuesta}
    private static boolean conectado = false;
    private static boolean sesionActiva = true;
    private static boolean autenticado = false;

    private static final class Respuesta {
        final String tipo;
        final String texto;
        Respuesta(String tipo, String texto) { this.tipo = tipo; this.texto = texto; }
        boolean ok() { return "OK".equals(tipo); }
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int puerto = 5000;
        if (args.length > 1) {
            try {
                puerto = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                Log.error("ARGUMENTOS", "Puerto invalido: " + args[1]);
                return;
            }
        }
        Log.banner("CLIENTE DE CHAT COMERCIAL");
        Scanner teclado = new Scanner(System.in, "UTF-8");

        try (Socket socket = conectar(host, puerto);
             DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            sesion(teclado, in, out);
        } catch (ConnectException e) {
            Log.error("CONEXION", "Conexion rechazada por " + host + ":" + puerto + ". El servidor esta activo y el firewall abierto?");
        } catch (SocketTimeoutException e) {
            Log.error("TIMEOUT", "Tiempo de espera agotado: " + e.getMessage());
        } catch (UnknownHostException e) {
            Log.error("CONEXION", "No se pudo resolver el host: " + host);
        } catch (EOFException e) {
            Log.error("DESCONEXION", "El servidor cerro la conexion inesperadamente");
        } catch (GeneralSecurityException e) {
            Log.error("CRIPTO", "Error de encriptacion/desencriptacion (clave distinta?): " + e.getMessage());
        } catch (IOException e) {
            Log.error("ERROR", "Error de red: " + e.getMessage());
        } finally {
            if (conectado) {
                Log.ok("DESCONEXION", "Streams y socket cerrados correctamente");
            } else {
                Log.info("FIN", "Cliente finalizado sin conexion");
            }
        }
    }

    private static Socket conectar(String host, int puerto) throws IOException {
        Log.info("CONEXION", "Conectando a " + host + ":" + puerto + " ...");
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, puerto), TIMEOUT_CONEXION_MS);
            s.setSoTimeout(TIMEOUT_RESPUESTA_MS);
        } catch (IOException e) {
            s.close();
            throw e;
        }
        conectado = true;
        Log.ok("CONEXION", "Conexion establecida con " + host + ":" + puerto + " (puerto local " + s.getLocalPort() + ")");
        return s;
    }

    // ------------------------------------------------------------------ sesion

    private static void sesion(Scanner teclado, DataInputStream in, DataOutputStream out)
            throws IOException, GeneralSecurityException {
        Log.info("SISTEMA", "Comandos: autenticar | ayuda | ver stock <producto> | subir comprobante | ver historial de chat | salir\n"
                          + "Cualquier otro texto se envia al chatbot.");
        while (sesionActiva) {
            System.out.print("\n" + Log.CIAN + Log.NEGRITA + "Cliente> " + Log.RESET);
            System.out.flush();
            if (!teclado.hasNextLine()) {                      // fin de entrada (Ctrl+D / Ctrl+Z)
                consultar(in, out, "SALIR|", "SALIR|");
                break;
            }
            String linea = teclado.nextLine().trim().replaceAll("\\s+", " ");
            if (linea.isEmpty()) {
                continue;
            }
            String cmd = linea.toLowerCase(Locale.ROOT);

            if (cmd.equals("salir")) {
                consultar(in, out, "SALIR|", "SALIR|");
                sesionActiva = false;
            } else if (cmd.equals("autenticar")) {
                comandoAutenticar(teclado, in, out);
            } else if (cmd.equals("ayuda")) {
                Respuesta r = consultar(in, out, "AYUDA|", "AYUDA|");
                registrar(linea, r.texto);
            } else if (cmd.equals("ver stock") || cmd.startsWith("ver stock ")) {
                comandoStock(teclado, in, out, linea);
            } else if (cmd.equals("subir comprobante")) {
                comandoSubir(teclado, in, out);
            } else if (cmd.equals("ver historial de chat")) {
                mostrarHistorial();
            } else {
                Respuesta r = consultar(in, out, "MSG|" + linea, "MSG|" + linea);
                registrar(linea, r.texto);
            }
        }
    }

    private static void comandoAutenticar(Scanner teclado, DataInputStream in, DataOutputStream out)
            throws IOException, GeneralSecurityException {
        if (autenticado) {
            Log.aviso("AUTH", "Ya existe una sesion autenticada.");
            return;
        }
        String usuario = leer(teclado, "Usuario: ");
        if (usuario.isEmpty() || usuario.contains("|")) {
            Log.error("AUTH", "Usuario invalido.");
            return;
        }
        String clave = leerClave(teclado);
        Respuesta r = consultar(in, out, "AUTH|" + usuario + "|" + clave, "AUTH|" + usuario + "|****");
        if (r.ok()) {
            autenticado = true;
        }
        registrar("autenticar (usuario: " + usuario + ")", r.texto);
    }

    private static void comandoStock(Scanner teclado, DataInputStream in, DataOutputStream out, String linea)
            throws IOException, GeneralSecurityException {
        String producto = linea.length() > 9 ? linea.substring(9).trim() : "";
        if (producto.isEmpty()) {
            producto = leer(teclado, "Producto: ");
        }
        if (producto.isEmpty()) {
            Log.error("STOCK", "Debe indicar un producto.");
            return;
        }
        Respuesta r = consultar(in, out, "STOCK|" + producto, "STOCK|" + producto);
        registrar("ver stock " + producto, r.texto);
    }

    private static void comandoSubir(Scanner teclado, DataInputStream in, DataOutputStream out)
            throws IOException, GeneralSecurityException {
        String ruta = leer(teclado, "Ruta del comprobante: ").replaceAll("^\"|\"$", "");
        Path archivo;
        try {
            archivo = Paths.get(ruta);
        } catch (InvalidPathException e) {
            Log.error("ARCHIVO", "Ruta invalida: " + ruta);
            return;
        }
        if (!Files.isRegularFile(archivo)) {
            Log.error("ARCHIVO", "El archivo no existe: " + ruta);
            return;
        }
        byte[] datos;
        try {
            datos = Files.readAllBytes(archivo);
        } catch (IOException e) {
            Log.error("ARCHIVO", "No se pudo leer el archivo: " + e.getMessage());
            return;
        }
        if (datos.length == 0 || datos.length > MAX_COMPROBANTE) {
            Log.error("ARCHIVO", "Tamano no permitido (1 byte a " + (MAX_COMPROBANTE / 1024 / 1024) + " MB).");
            return;
        }
        String nombre = archivo.getFileName().toString();
        String cabecera = "SUBIR|" + nombre + "|" + datos.length;
        Respuesta r = consultar(in, out, cabecera, cabecera);
        if (!r.ok()) {
            registrar("subir comprobante: " + nombre, r.texto);
            return;
        }
        Log.info("ARCHIVO", "Enviando " + nombre + " (" + datos.length + " bytes) encriptado...");
        byte[] trama = Cripto.enviar(out, datos);
        Log.cifrado("CIFRADO TX", Cripto.resumen(trama));
        Respuesta fin = recibirRespuesta(in);
        registrar("subir comprobante: " + nombre, fin.texto);
    }

    private static void mostrarHistorial() {
        if (historial.isEmpty()) {
            Log.aviso("HISTORIAL", "No hay mensajes registrados en esta sesion.");
            return;
        }
        StringBuilder sb = new StringBuilder("Mensajes de la sesion (" + historial.size() + "):");
        int n = 1;
        for (String[] h : historial) {
            sb.append('\n').append(String.format("%02d  [%s]  Tu       : %s", n, h[0], h[1]));
            sb.append('\n').append(String.format("    [%s]  Servidor : %s", h[0], h[2].replace('\n', ' ')));
            n++;
        }
        Log.info("HISTORIAL", sb.toString());
    }

    // --------------------------------------------------------------- red / util

    private static Respuesta consultar(DataInputStream in, DataOutputStream out, String payload, String vistaLog)
            throws IOException, GeneralSecurityException {
        Log.enviado("ENVIADO", vistaLog);
        byte[] trama = Cripto.enviar(out, payload.getBytes(StandardCharsets.UTF_8));
        Log.cifrado("CIFRADO TX", Cripto.resumen(trama));
        return recibirRespuesta(in);
    }

    private static Respuesta recibirRespuesta(DataInputStream in) throws IOException, GeneralSecurityException {
        byte[] trama = Cripto.recibir(in);
        Log.cifrado("CIFRADO RX", Cripto.resumen(trama));
        String bruto = new String(Cripto.desencriptar(trama), StandardCharsets.UTF_8);
        int sep = bruto.indexOf('|');
        String tipo = sep < 0 ? "ERR" : bruto.substring(0, sep);
        String texto = sep < 0 ? bruto : bruto.substring(sep + 1);
        switch (tipo) {
            case "OK":
                Log.recibido("RECIBIDO", texto);
                break;
            case "BYE":
                Log.recibido("RECIBIDO", texto);
                sesionActiva = false;
                break;
            default:
                Log.error("RECHAZADO", texto);
        }
        return new Respuesta(tipo, texto);
    }

    private static void registrar(String enviado, String respuesta) {
        historial.add(new String[]{LocalTime.now().format(HORA), enviado, respuesta});
    }

    private static String leer(Scanner teclado, String prompt) {
        System.out.print(Log.AMARILLO + prompt + Log.RESET);
        System.out.flush();
        return teclado.hasNextLine() ? teclado.nextLine().trim() : "";
    }

    private static String leerClave(Scanner teclado) {
        Console consola = System.console();
        if (consola != null) {
            char[] c = consola.readPassword("%s", Log.AMARILLO + "Contrasena: " + Log.RESET);
            return c == null ? "" : new String(c);
        }
        return leer(teclado, "Contrasena: ");
    }
}
