import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class Servidor {

    private static final int PUERTO = 5000;
    private static final int TIMEOUT_INACTIVIDAD_MS = 300_000;   // 5 min sin actividad libera al cliente
    private static final int MAX_INTENTOS = 3;
    private static final long MAX_COMPROBANTE = 5L * 1024 * 1024;
    private static final Path CARPETA = Paths.get("comprobantes_recibidos");

    // Datos de prueba: arreglos paralelos (nombre <-> cantidad).
    private static final String[] PRODUCTOS  = {"Teclado Mecanico", "Mouse Gamer", "Monitor 24 pulgadas",
                                                "Auricular Bluetooth", "Notebook 15", "Webcam HD"};
    private static final int[]    CANTIDADES = {25, 40, 12, 0, 7, 18};

    // Credenciales de prueba (en un sistema real irian con hash en una base de datos).
    private static final String[] USUARIOS = {"admin", "cliente"};
    private static final String[] CLAVES   = {"1234", "abcd"};

    private static final String MENU = "Menu de Soporte: 1. Estado de Envio | 2. Devoluciones | 3. Reclamos. "
                                     + "Por favor, introduzca un comando valido.";

    // Estado de la sesion actual (un solo cliente a la vez).
    private static boolean autenticado;
    private static String usuarioActual;
    private static int intentosFallidos;

    public static void main(String[] args) {
        Log.banner("SERVIDOR DE CHAT COMERCIAL  |  puerto " + PUERTO);
        try {
            Files.createDirectories(CARPETA);
        } catch (IOException e) {
            Log.error("SISTEMA", "No se pudo crear la carpeta de comprobantes: " + e.getMessage());
        }
        try (ServerSocket servidor = new ServerSocket(PUERTO)) {
            Log.ok("SISTEMA", "Servidor iniciado y escuchando en el puerto " + PUERTO);
            while (true) {
                Log.info("ESPERA", "Esperando conexion de un cliente...");
                try (Socket cliente = servidor.accept()) {
                    atender(cliente);
                } catch (IOException e) {
                    Log.error("ERROR", "Fallo al aceptar/cerrar la conexion: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            Log.error("FATAL", "No se pudo abrir el puerto " + PUERTO + ": " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ sesion

    private static void atender(Socket socket) {
        String origen = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
        autenticado = false;
        usuarioActual = null;
        intentosFallidos = 0;
        Log.ok("CONEXION", "Cliente conectado desde " + origen);

        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {

            socket.setSoTimeout(TIMEOUT_INACTIVIDAD_MS);
            boolean activa = true;
            while (activa) {
                String mensaje = recibirTexto(in);
                int sep = mensaje.indexOf('|');
                String cmd = sep < 0 ? mensaje : mensaje.substring(0, sep);
                String arg = sep < 0 ? "" : mensaje.substring(sep + 1);

                switch (cmd) {
                    case "AUTH":
                        activa = procesarAuth(arg, out);
                        break;
                    case "AYUDA":
                        responder(out, "OK|" + textoAyuda());
                        break;
                    case "STOCK":
                        if (exigirAutenticacion(out, "consultar stock")) {
                            responder(out, consultarStock(arg));
                        }
                        break;
                    case "SUBIR":
                        activa = procesarSubida(arg, in, out);
                        break;
                    case "MSG":
                        responder(out, "OK|" + responderChat(arg));
                        break;
                    case "SALIR":
                        Log.info("SESION", "El cliente solicito salir");
                        responder(out, "BYE|Sesion finalizada. Hasta pronto!");
                        activa = false;
                        break;
                    default:
                        Log.aviso("PROTOCOLO", "Comando desconocido: " + cmd);
                        responder(out, "ERR|Comando desconocido.");
                }
            }
        } catch (EOFException e) {
            Log.error("DESCONEXION", "El cliente cerro la conexion sin enviar salir");
        } catch (SocketTimeoutException e) {
            Log.error("TIMEOUT", "Cliente inactivo mas de " + (TIMEOUT_INACTIVIDAD_MS / 1000) + " s; se libera la conexion");
        } catch (GeneralSecurityException e) {
            Log.error("CRIPTO", "No se pudo desencriptar (clave distinta o datos alterados): " + e.getMessage());
        } catch (IOException e) {
            Log.error("ERROR", "Error de red con " + origen + ": " + e.getMessage());
        } finally {
            Log.info("DESCONEXION", "Sesion con " + origen + " terminada; streams y socket cerrados");
        }
    }

    // ---------------------------------------------------------------- comandos

    private static boolean procesarAuth(String arg, DataOutputStream out) throws IOException, GeneralSecurityException {
        String[] p = arg.split("\\|", 2);
        String usuario = p[0].trim();
        String clave = p.length > 1 ? p[1] : "";
        for (int i = 0; i < USUARIOS.length; i++) {
            if (USUARIOS[i].equals(usuario) && CLAVES[i].equals(clave)) {
                autenticado = true;
                usuarioActual = usuario;
                intentosFallidos = 0;
                Log.ok("AUTH", "Usuario " + usuario + " autenticado correctamente");
                responder(out, "OK|Autenticacion exitosa. Bienvenido, " + usuario + ".");
                return true;
            }
        }
        intentosFallidos++;
        Log.aviso("AUTH", "Credenciales invalidas para " + usuario + " (intento " + intentosFallidos + "/" + MAX_INTENTOS + ")");
        if (intentosFallidos >= MAX_INTENTOS) {
            Log.error("SEGURIDAD", "Maximo de intentos alcanzado; se cierra la conexion");
            responder(out, "BYE|Demasiados intentos fallidos. Conexion cerrada.");
            return false;
        }
        responder(out, "ERR|Credenciales invalidas. Intentos restantes: " + (MAX_INTENTOS - intentosFallidos));
        return true;
    }

    private static boolean procesarSubida(String arg, DataInputStream in, DataOutputStream out)
            throws IOException, GeneralSecurityException {
        if (!exigirAutenticacion(out, "subir comprobantes")) {
            return true;
        }
        String[] p = arg.split("\\|", 2);
        long tamano;
        try {
            tamano = Long.parseLong(p[1]);
        } catch (RuntimeException e) {
            responder(out, "ERR|Encabezado de subida invalido.");
            return true;
        }
        if (tamano <= 0 || tamano > MAX_COMPROBANTE) {
            responder(out, "ERR|Tamano no permitido (maximo " + (MAX_COMPROBANTE / 1024 / 1024) + " MB).");
            return true;
        }
        String nombre = sanitizarNombre(p[0]);

        responder(out, "OK|LISTO");
        Log.info("ARCHIVO", "Esperando " + tamano + " bytes del comprobante " + nombre + "");
        byte[] trama = Cripto.recibir(in);
        Log.cifrado("CIFRADO RX", Cripto.resumen(trama));
        byte[] datos = Cripto.desencriptar(trama);

        if (datos.length != tamano) {
            Log.error("ARCHIVO", "Tamano recibido (" + datos.length + ") distinto del declarado (" + tamano + ")");
            responder(out, "ERR|El tamano recibido no coincide con el declarado.");
            return true;
        }
        String marca = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path destino = CARPETA.resolve(marca + "_" + nombre);
        Files.write(destino, datos);
        String hash = sha256(datos);
        Log.ok("ARCHIVO", "Guardado en " + destino + " (" + datos.length + " bytes)\nSHA-256: " + hash);
        responder(out, "OK|Comprobante " + nombre + " recibido (" + datos.length + " bytes).\nSHA-256: " + hash);
        return true;
    }

    private static boolean exigirAutenticacion(DataOutputStream out, String accion)
            throws IOException, GeneralSecurityException {
        if (autenticado) {
            return true;
        }
        Log.aviso("ACCESO", "Intento de " + accion + " sin autenticacion");
        responder(out, "ERR|Acceso denegado: ejecute primero el comando autenticar.");
        return false;
    }

    private static String consultarStock(String consulta) {
        String q = normalizar(consulta);
        if (q.isEmpty()) {
            return "ERR|Indique el nombre del producto.";
        }
        int idx = -1;
        for (int i = 0; i < PRODUCTOS.length && idx < 0; i++) {
            if (normalizar(PRODUCTOS[i]).equals(q)) idx = i;
        }
        for (int i = 0; i < PRODUCTOS.length && idx < 0; i++) {
            if (normalizar(PRODUCTOS[i]).contains(q)) idx = i;
        }
        if (idx < 0) {
            return "ERR|Producto " + consulta.trim() + " no encontrado. Disponibles: " + String.join(", ", PRODUCTOS) + ".";
        }
        String estado = CANTIDADES[idx] == 0 ? "SIN STOCK" : "disponible";
        return "OK|Producto: " + PRODUCTOS[idx] + " | Existencias: " + CANTIDADES[idx] + " unidades (" + estado + ")";
    }

    // ----------------------------------------------------------------- chatbot

    private static String textoAyuda() {
        return "Preguntas base del asistente (escriba el numero o la consulta):\n"
             + "  1. Estado de envio\n"
             + "  2. Devoluciones\n"
             + "  3. Reclamos\n"
             + "  4. Medios de pago\n"
             + "  5. Plazos de entrega\n"
             + "Comandos: autenticar | ayuda | ver stock <producto> | subir comprobante | ver historial de chat | salir";
    }

    private static String responderChat(String texto) {
        String t = normalizar(texto);
        if (t.equals("5") || t.contains("plazo") || t.contains("tarda") || t.contains("demora")) {
            return "Plazos de entrega: CABA y GBA entre 24 y 72 horas habiles; interior del pais entre 3 y 7 dias habiles.";
        }
        if (t.equals("1") || t.contains("estado") || t.contains("envio") || t.contains("seguimiento")) {
            return "Estado de Envio: su pedido se encuentra en transito. El plazo estimado de entrega es de 3 a 5 dias habiles desde el despacho.";
        }
        if (t.equals("2") || t.contains("devol") || t.contains("reembolso")) {
            return "Devoluciones: dispone de 30 dias corridos desde la recepcion para devolver el producto sin uso y en su embalaje original. El reembolso se acredita en 5 a 7 dias habiles.";
        }
        if (t.equals("3") || t.contains("reclamo")) {
            return "Reclamos: indique su numero de pedido y describa el inconveniente. Un agente respondera dentro de las 48 horas habiles. Puede adjuntar evidencia con el comando subir comprobante.";
        }
        if (t.equals("4") || t.contains("pago") || t.contains("tarjeta")) {
            return "Medios de pago: tarjetas de credito y debito, transferencia bancaria y billeteras virtuales. Hasta 6 cuotas sin interes.";
        }
        if (t.contains("gracias")) {
            return "Con gusto. Escriba ayuda para ver las preguntas disponibles.";
        }
        if (t.contains("hola") || t.contains("buenas") || t.contains("problema") || t.contains("pedido") || t.contains("soporte")) {
            return MENU;
        }
        return "No se reconoce la consulta. Escriba ayuda para ver las preguntas base.";
    }

    // --------------------------------------------------------------- utilidades

    private static String recibirTexto(DataInputStream in) throws IOException, GeneralSecurityException {
        byte[] trama = Cripto.recibir(in);
        Log.cifrado("CIFRADO RX", Cripto.resumen(trama));
        String mensaje = new String(Cripto.desencriptar(trama), StandardCharsets.UTF_8);
        String vista = mensaje;
        if (mensaje.startsWith("AUTH|")) {                    // nunca se registra la contrasena
            String[] p = mensaje.split("\\|", 3);
            vista = "AUTH|" + p[1] + "|****";
        }
        Log.recibido("RECIBIDO", vista);
        return mensaje;
    }

    private static void responder(DataOutputStream out, String texto) throws IOException, GeneralSecurityException {
        Log.enviado("ENVIADO", texto);
        byte[] trama = Cripto.enviar(out, texto.getBytes(StandardCharsets.UTF_8));
        Log.cifrado("CIFRADO TX", Cripto.resumen(trama));
    }

    private static String normalizar(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private static String sanitizarNombre(String nombre) {
        String base;
        try {
            base = Paths.get(nombre).getFileName().toString();
        } catch (InvalidPathException | NullPointerException e) {
            base = "comprobante.bin";
        }
        base = base.replaceAll("[^A-Za-z0-9._-]", "_");
        return base.isEmpty() ? "comprobante.bin" : base;
    }

    private static String sha256(byte[] datos) throws GeneralSecurityException {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(datos);
        StringBuilder sb = new StringBuilder();
        for (byte b : h) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
