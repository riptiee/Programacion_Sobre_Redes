package hilos;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class Servidor {

    private final ServerSocket server;
    private final List<Cliente> clientes = new CopyOnWriteArrayList<>();

    public Servidor(int puerto) throws IOException {
        server = new ServerSocket(puerto);
    }

    public void iniciar() {
        System.out.println(Cifrado.VERDE + "[SERVIDOR] Escuchando en puerto " + server.getLocalPort() + Cifrado.RESET);

        while (true) {
            try {
                Socket socket = server.accept();
                System.out.println(Cifrado.AMARILLO + "[CONEXION] " + socket.getInetAddress().getHostAddress() + Cifrado.RESET);

                Cliente cliente = new Cliente(socket, this);
                clientes.add(cliente);
                new Thread(cliente).start();  
            } catch (IOException e) {
                System.out.println(Cifrado.ROJO + "[ERROR] " + e.getMessage() + Cifrado.RESET);
                break;
            }
        }
    }

    public void difundir(String mensaje) {
        for (Cliente c : clientes) {
            c.enviar(mensaje);
        }
    }

    public void quitar(Cliente cliente) {
        clientes.remove(cliente);
        System.out.println(Cifrado.AMARILLO + "[DESCONECTADO] Clientes conectados: " + clientes.size() + Cifrado.RESET);
    }
}
