package hilos;

import java.io.IOException;

public class MainServidor {

    public static final int PUERTO = 5000;

    public static void main(String[] args) {
        try {
            Servidor servidor = new Servidor(PUERTO);
            servidor.iniciar();
        } catch (IOException e) {
            System.out.println(Cifrado.ROJO + "No se pudo iniciar el servidor: " + e.getMessage() + Cifrado.RESET);
        }
    }
}
