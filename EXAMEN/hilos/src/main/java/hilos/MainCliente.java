package hilos;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

public class MainCliente {

    // Código único otorgado por el servidor del profesor: XXXX-XXXX

    // Apellido registrado localmente (Consigna 3, en mayúsculas)
    private static final String APELLIDO = "ARELLANO";

    private static volatile boolean conectado = true;

    public static void main(String[] args) {
        BufferedReader teclado = new BufferedReader(new InputStreamReader(System.in));

        try {
            System.out.print(Cifrado.AMARILLO + "Ingrese IP: " + Cifrado.RESET);
            String ip = teclado.readLine().trim();
            System.out.print(Cifrado.AMARILLO + "Ingrese puerto: " + Cifrado.RESET);
            int puerto = Integer.parseInt(teclado.readLine().trim());

            Socket socket = new Socket(ip, puerto);
            BufferedReader entrada = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), "UTF-8"));
            PrintWriter salida = new PrintWriter(socket.getOutputStream(), true, java.nio.charset.StandardCharsets.UTF_8);

            System.out.println(Cifrado.AMARILLO + "\n[SISTEMA] Conectado a " + ip + ":" + puerto + Cifrado.RESET + "\n");

            // Hilo 1: escucha al servidor en segundo plano
            Thread escucha = new Thread(() -> escuchar(entrada, salida), "ESCUCHA");
            escucha.start();

            // Hilo 2 (main): lee el teclado y envía
            String texto;
            while (conectado && (texto = teclado.readLine()) != null) {
                texto = texto.trim();
                if (texto.isEmpty()) {
                    continue;
                }
                // Todo lo que se envía va cifrado
                salida.println(Cifrado.encriptar(Cifrado.CLAVE, texto));

                if (texto.equalsIgnoreCase("/logout")) {
                    conectado = false;
                    break;
                }
            }

            conectado = false;
            socket.close();
            System.out.println(Cifrado.AMARILLO + "\n[SISTEMA] Desconectado." + Cifrado.RESET);

        } catch (NumberFormatException e) {
            System.out.println(Cifrado.ROJO + "Puerto inválido." + Cifrado.RESET);
        } catch (IOException e) {
            System.out.println(Cifrado.ROJO + "No se pudo conectar: " + e.getMessage() + Cifrado.RESET);
        }
    }

    private static void escuchar(BufferedReader entrada, PrintWriter salida) {
        try {
            String linea;
            while (conectado && (linea = entrada.readLine()) != null) {

                String msg = Cifrado.decriptarOTexto(Cifrado.CLAVE, linea).trim();
                
             // Consigna 1:
                if (msg.equals("/PING_CHECK")) {
                    salida.println(Cifrado.encriptar(Cifrado.CLAVE, "/PONG_ALIVE"));
                    continue;
                }

                String limpio = msg.replaceAll("\u001B\\[[0-9;]*m", "").trim();

                // Consigna 2: /DESAFIO_CIFRADO <ClaveTemporal16Bytes> <Oracion con espacios>
                if (limpio.startsWith("/DESAFIO_CIFRADO ")) {
                    String[] p = limpio.split("\\s+", 3);
                    if (p.length == 3) {
                        String cifrado = Cifrado.encriptar(p[1], p[2]);
                        salida.println(Cifrado.encriptar(Cifrado.CLAVE, "/RESPUESTA_CIFRADO " + cifrado));
                        System.out.println("\n\t" + Cifrado.AMARILLO + "[SISTEMA] Desafío cifrado respondido" + Cifrado.RESET);
                        continue;
                    }
                }

                // Consigna 3: /AUDITORIA_EQUIPO <ClaveAuditoria16Bytes> <TokenUnico>
                if (limpio.startsWith("/AUDITORIA_EQUIPO ")) {
                    String[] p = limpio.split("\\s+");
                    if (p.length == 3) {
                        String cifrado = Cifrado.encriptar(p[1], p[2] + ":" + APELLIDO);
                        salida.println(Cifrado.encriptar(Cifrado.CLAVE, "/RESPUESTA_AUDITORIA " + cifrado));
                        System.out.println("\n\t" + Cifrado.AMARILLO + "[SISTEMA] Reto de auditoría respondido" + Cifrado.RESET);
                        continue;
                    }
                }

                System.out.println("\n\t" + Cifrado.CIAN + "[SERVIDOR] " + Cifrado.RESET + msg);
                System.out.print(Cifrado.VERDE + "Vos > " + Cifrado.RESET);
            }
        } catch (IOException e) {
        }
        if (conectado) {
            conectado = false;
            System.out.println("\n" + Cifrado.ROJO + "[SISTEMA] Conexión cerrada por el servidor. Presioná Enter para salir." + Cifrado.RESET);
        }
    }
}
