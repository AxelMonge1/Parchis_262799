package org.itson.conection;

import org.itson.contracts.*;
import org.itson.model.ModeloJuego;
import java.io.*;
import java.net.Socket;
import java.util.UUID;
import java.util.function.Consumer;

public class Suscriptor implements ISuscriptor, IBroker {
    private final ModeloJuego modeloLocal;
    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private UUID idClienteLocal;
    private String nombreLocal = "Jugador";
    private String topicoActual;
    private Consumer<UUID> onIdAsignadoCallback;

    public Suscriptor(ModeloJuego modeloLocal) {
        this.modeloLocal = modeloLocal;
    }

    public boolean conectar(String ip, int puerto, UUID idPartida, String nombreJugador, Consumer<UUID> onIdAsignado) {
        this.topicoActual = "partida/" + idPartida.toString();
        this.nombreLocal = nombreJugador;
        this.onIdAsignadoCallback = onIdAsignado;
        try {
            this.socket = new Socket(ip, puerto);
            this.in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            this.out = new PrintWriter(socket.getOutputStream(), true);
            new Thread(this::escucharBroker).start();
            return true;
        } catch (IOException e) {
            System.err.println("Error conectando al Bróker: " + e.getMessage());
            return false;
        }
    }

    private void escucharBroker() {
        try {
            String linea;
            while ((linea = in.readLine()) != null) {
                EventoJuegoJSON evento = EventoJuegoJSON.deserializar(linea);
                if (evento == null) {
                    continue;
                }
                if (evento.getTipo() == TipoEvento.ASIGNAR_ID) {
                    this.idClienteLocal = UUID.fromString(evento.getContenidoJson());
                    modeloLocal.registrarJugadorEnSala(this.idClienteLocal, this.nombreLocal);
                    EstadoPartidaDTO estadoInicial = modeloLocal.construirEstadoDTO(TipoEvento.SYNC_ESTADO, this.idClienteLocal);
                    modeloLocal.notificaObservadores(estadoInicial);
                    if (onIdAsignadoCallback != null) {
                        onIdAsignadoCallback.accept(this.idClienteLocal);
                    }
                    suscribir(topicoActual, this);
                } else {
                    onMensajeRecibido(evento.getTopico(), evento);
                }
            }
        } catch (IOException e) {
            System.out.println("Conexión con Bróker finalizada.");
        }
    }

    @Override
    public void onMensajeRecibido(String topico, EventoJuegoJSON payload) {
        if (payload.getTipo() == TipoEvento.JUGADOR_UNIDO) {
            if (payload.getIdEmisor() != null && !payload.getIdEmisor().equals(idClienteLocal)) {
                modeloLocal.registrarJugadorEnSala(payload.getIdEmisor(), payload.getContenidoJson());
                EstadoPartidaDTO dto = modeloLocal.construirEstadoDTO(TipoEvento.SYNC_ESTADO, idClienteLocal);
                modeloLocal.notificaObservadores(dto);
                new Thread(() -> {
                    try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                    publicar(topico, new EventoJuegoJSON(topico, TipoEvento.SYNC_ESTADO, idClienteLocal, dto.toJsonPlano()));
                }).start();
            }
            return;
        }
        if (payload.getIdEmisor() != null && payload.getIdEmisor().equals(idClienteLocal) &&
                (payload.getTipo() == TipoEvento.ABANDONO || payload.getTipo() == TipoEvento.FIN_POR_ABANDONO)) {
            return;
        }
        if (payload.getTipo() == TipoEvento.ABANDONO ||
                payload.getTipo() == TipoEvento.FIN_POR_ABANDONO ||
                payload.getTipo() == TipoEvento.FIN_PARTIDA ||
                payload.getTipo() == TipoEvento.INICIAR_JUEGO ||
                payload.getTipo() == TipoEvento.SYNC_ESTADO) {

            EstadoPartidaDTO dto = deserializarEvento(payload);
            modeloLocal.aplicarEstadoRemotoDTO(dto);
        }
    }

    private EstadoPartidaDTO deserializarEvento(EventoJuegoJSON payload) {
        EstadoPartidaDTO dto = EstadoPartidaDTO.fromJsonPlano(payload.getContenidoJson());
        dto.setTipoEvento(payload.getTipo());
        return dto;
    }

    @Override
    public void publicar(String topico, EventoJuegoJSON payload) {
        if (out != null && socket != null && !socket.isClosed()) {
            out.println(payload.serializar());
            out.flush();
        }
    }

    @Override
    public boolean suscribir(String topico, ISuscriptor suscriptor) {
        publicar(topico, new EventoJuegoJSON(topico, TipoEvento.SUSCRIBIR, idClienteLocal, nombreLocal));
        return true;
    }

    @Override
    public boolean desuscribir(String topico, ISuscriptor suscriptor) {
        publicar(topico, new EventoJuegoJSON(topico, TipoEvento.DESUSCRIBIR, idClienteLocal, ""));
        cerrar();
        return true;
    }

    public void cerrar() {
        try {
            if (socket != null && !socket.isClosed()) socket.close();
        } catch (IOException ignored) {
        }
    }

    public UUID getIdClienteLocal() { return idClienteLocal; }
}