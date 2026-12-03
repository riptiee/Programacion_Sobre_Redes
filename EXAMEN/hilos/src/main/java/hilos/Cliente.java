package hilos;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class Cliente implements Runnable {

    private static final String BIENVENIDA = "BIENVENIDO AL SERVIDOR LOCAL";

    private final Socket socket;
    private final Servidor server;
    private BufferedReader entrada;
    private PrintWriter salida;

    public Cliente(Socket socket, Servidor server) throws IOException {
        this.socket = socket;
        this.server = server;
        this.entrada = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.salida = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
    }

    @Override
    public void run() {
        try {
            salida.println(BIENVENIDA);

            String linea;
            while ((linea = entrada.readLine()) != null) {
                String msg = Cifrado.decriptarOTexto(Cifrado.CLAVE, linea).trim();
                if (msg.isEmpty()) {
                    continue;
                }

                if (msg.startsWith("/")) {
                    if (msg.equalsIgnoreCase("/hi")) {
                        salida.println(BIENVENIDA);
                    } else if (msg.equalsIgnoreCase("/logout")) {
                        break;
                    } else {
                        enviar("COMANDO DESCONOCIDO");
                    }
                } else {
                    System.out.println(Cifrado.CIAN + "[CHAT] " + msg + Cifrado.RESET);
                    server.difundir(msg);
                }
            }
        } catch (IOException e) {}
        finally {
            cerrar();
        }
    }

    public void enviar(String msg) {
        salida.println(Cifrado.encriptar(Cifrado.CLAVE, msg));
    }

    private void cerrar() {
        server.quitar(this);
        try {
            socket.close();
        } catch (IOException e) {}
    }
}