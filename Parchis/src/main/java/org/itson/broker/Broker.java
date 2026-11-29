package org.itson.broker;

import org.itson.contracts.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class Broker implements IBroker {
    private final Map<String, List<ISuscriptor>> suscriptoresPorTopico = new ConcurrentHashMap<>();
    private final Map<String, Map<UUID, String>> jugadoresPorTopico = new ConcurrentHashMap<>();
    private final List<ClienteConectado> clientes = new CopyOnWriteArrayList<>();
    private volatile boolean activo = true;

    public void iniciar(int puerto) throws IOException {
        try (ServerSocket serverSocket = new ServerSocket(puerto)) {
            System.out.println("=== SERVIDOR BROKER INICIADO EN PUERTO " + puerto + " ===");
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

    private String construirRosterTopico(String topico) {
        Map<UUID, String> mapa = jugadoresPorTopico.get(topico);
        if (mapa == null || mapa.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<UUID, String> entry : mapa.entrySet()) {
            if (sb.length() > 0) sb.append(",");
            String nombreLimpio = entry.getValue().replace(",", "").replace("=", "").replace("|", "");
            sb.append(entry.getKey().toString()).append("=").append(nombreLimpio);
        }
        return sb.toString();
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
                    if (evento == null) {
                        continue;
                    }
                    this.topicoActual = evento.getTopico();
                    if (evento.getTipo() == TipoEvento.SUSCRIBIR) {
                        suscribir(topicoActual, this);
                        Map<UUID, String> roster = jugadoresPorTopico.computeIfAbsent(topicoActual, k -> Collections.synchronizedMap(new LinkedHashMap<>()));
                        String nombre = (evento.getContenidoJson() != null && !evento.getContenidoJson().isBlank())
                                ? evento.getContenidoJson().trim()
                                : "Jugador";
                        roster.put(idJugador, nombre);
                        String rosterSerializado = construirRosterTopico(topicoActual);
                        publicar(topicoActual, new EventoJuegoJSON(
                                topicoActual, TipoEvento.JUGADOR_UNIDO, idJugador, rosterSerializado
                        ));
                    } else if (evento.getTipo() == TipoEvento.DESUSCRIBIR) {
                        desuscribir(topicoActual, this);
                        Map<UUID, String> roster = jugadoresPorTopico.get(topicoActual);
                        if (roster != null) roster.remove(idJugador);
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
                Map<UUID, String> roster = jugadoresPorTopico.get(topicoActual);
                if (roster != null) roster.remove(idJugador);
                clientes.remove(this);
                cerrar();
            }
        }
        private void cerrar() {
            try {
                if (socket != null && !socket.isClosed()) socket.close();
            } catch (IOException ignored) {
            }
        }
    }
    public static void main(String[] args) throws IOException {
        int puerto = (args.length > 0) ? Integer.parseInt(args[0]) : 5000;
        new Broker().iniciar(puerto);
    }
}