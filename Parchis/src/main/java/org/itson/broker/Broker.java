package org.itson.broker;


import org.itson.contracts.EventoJuegoJSON;
import org.itson.contracts.IBroker;
import org.itson.contracts.ISuscriptor;
import org.itson.contracts.TipoEvento;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class Broker implements IBroker {
    private final Map<String, List<ISuscriptor>> suscriptoresPorTopico = new ConcurrentHashMap<>();
    private final List<ClienteConectado> clientes = new CopyOnWriteArrayList<>();
    private volatile boolean activo = true;

    public void iniciar(int puerto) throws IOException {
        try (ServerSocket serverSocket = new ServerSocket(puerto)) {
            System.out.println("Servidor iniciado en el puerto " + puerto);
            while (activo) {
                Socket socket = serverSocket.accept();
                UUID idAsignado = UUID.randomUUID();
                ClienteConectado cliente = new ClienteConectado(idAsignado, socket);
                clientes.add(cliente);
                new Thread(cliente).start();
            }
        }
    }

    @Override
    public void publicar(String topico, EventoJuegoJSON payload) {
        List<ISuscriptor> lista = suscriptoresPorTopico.get(topico);
        if (lista == null) {
            return;
        }
        for (ISuscriptor sub : lista) {
            sub.onMensajeRecibido(topico, payload);
        }
    }

    @Override
    public boolean suscribir(String topico, ISuscriptor suscriptor) {
        suscriptoresPorTopico.computeIfAbsent(topico, k -> new CopyOnWriteArrayList<>()).add(suscriptor);
        System.out.println("[Broker] Suscriptor agregado a " + topico + " (Total: " + suscriptoresPorTopico.get(topico).size() + ")");
        return true;
    }

    @Override
    public boolean desuscribir(String topico, ISuscriptor suscriptor) {
        List<ISuscriptor> lista = suscriptoresPorTopico.get(topico);
        if (lista != null) {
            boolean eliminado = lista.remove(suscriptor);
            System.out.println("[Broker] Suscriptor removido de " + topico + " (" + eliminado + ")");
            return eliminado;
        }
        return false;
    }

    private class ClienteConectado implements ISuscriptor, Runnable {
        private final UUID idJugador;
        private final Socket socket;
        private BufferedReader in;
        private PrintWriter out;
        private String topicoActual = "partida/default";

        public ClienteConectado(UUID idJugador, Socket socket) {
            this.idJugador = idJugador;
            this.socket = socket;
            try {
                this.in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                this.out = new PrintWriter(socket.getOutputStream(), true);
            } catch (IOException e) {
                cerrar();
            }
        }

        @Override
        public void onMensajeRecibido(String topico, EventoJuegoJSON payload) {
            if (out != null && !socket.isClosed()) {
                out.println(payload.serializar());
                out.flush();
            }
        }

        @Override
        public void run() {
            try {
                onMensajeRecibido(topicoActual, new EventoJuegoJSON(
                        topicoActual, TipoEvento.ASIGNAR_ID, idJugador, idJugador.toString()
                ));
                String linea;
                while ((linea = in.readLine()) != null) {
                    EventoJuegoJSON evento = EventoJuegoJSON.deserializar(linea);
                    if (evento == null) continue;
                    this.topicoActual = evento.getTopico();
                    if (evento.getTipo() == TipoEvento.SUSCRIBIR) {
                        suscribir(topicoActual, this);
                        publicar(topicoActual, new EventoJuegoJSON(
                                topicoActual, TipoEvento.JUGADOR_LISTO, idJugador, idJugador.toString()
                        ));
                    } else if (evento.getTipo() == TipoEvento.DESUSCRIBIR) {
                        desuscribir(topicoActual, this);
                        cerrar();
                        break;
                    } else if (evento.getTipo() == TipoEvento.HEARTBEAT) {
                        onMensajeRecibido(topicoActual, new EventoJuegoJSON(
                                topicoActual, TipoEvento.HEARTBEAT, idJugador, "PONG"
                        ));
                    } else {
                        publicar(topicoActual, evento);
                    }
                }
            } catch (IOException e) {
                System.out.println("[Broker] Desconexión inesperada de " + idJugador);
            } finally {
                desuscribir(topicoActual, this);
                clientes.remove(this);
                cerrar();
            }
        }

        private void cerrar() {
            try {
                if (socket != null && !socket.isClosed()) socket.close();
            } catch (IOException ignored) {}
        }
    }

    public static void main(String[] args) throws IOException {
        int puerto = (args.length > 0) ? Integer.parseInt(args[0]) : 5000;
        new Broker().iniciar(puerto);
    }
}