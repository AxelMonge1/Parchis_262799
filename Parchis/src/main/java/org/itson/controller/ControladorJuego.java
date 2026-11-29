package org.itson.controller;

import org.itson.conection.Suscriptor;
import org.itson.contracts.*;
import org.itson.model.ModeloJuego;
import org.itson.view.VistaJuego;
import java.util.UUID;

public class ControladorJuego implements IUIEventos {
    private final ModeloJuego modelo;
    private final VistaJuego vista;
    private final IBroker broker;
    private final Suscriptor suscriptorLocal;

    public ControladorJuego(ModeloJuego modelo, VistaJuego vista, Suscriptor suscriptor) {
        this.modelo = modelo;
        this.vista = vista;
        this.broker = suscriptor;
        this.suscriptorLocal = suscriptor;
        this.modelo.agregarObservador(this.vista);
    }

    @Override
    public void onAbandonarPartida(UUID idPartida, UUID idJugador) {
        if (idPartida == null || idJugador == null) {
            return;
        }
        EstadoPartidaDTO estadoDTO = modelo.registrarAbandono(idJugador);
        String topico = "partida/" + idPartida.toString();
        EventoJuegoJSON payload = serializarEvento(topico, estadoDTO, idJugador);
        broker.publicar(topico, payload);
        broker.desuscribir(topico, suscriptorLocal);
    }

    private EventoJuegoJSON serializarEvento(String topico, EstadoPartidaDTO estadoDTO, UUID idEmisor) {
        return new EventoJuegoJSON(
                topico,
                estadoDTO.getTipoEvento(),
                idEmisor,
                estadoDTO.toJsonPlano()
        );
    }

    @Override
    public void procesarTiradaDado() {
        if (!modelo.isPartidaIniciada() || modelo.getSlotPorJugador().size() < 2) {
            vista.mostrarMensaje("La partida aún no ha iniciado. Espera a otro jugador y presiona Listo.");
            return;
        }

        UUID miUUID = suscriptorLocal.getIdClienteLocal();
        Integer miSlot = modelo.getSlotDeJugador(miUUID);
        if (miSlot == null || modelo.getTurnoActual() != miSlot) {
            vista.mostrarMensaje("No es tu turno para lanzar el dado.");
            return;
        }
        if (modelo.isDadoLanzado() || modelo.getPasosExtraPendientes() > 0) {
            vista.mostrarMensaje("Ya lanzaste el dado. Selecciona una ficha.");
            return;
        }

        int resultado = modelo.getDado().lanzar();
        vista.mostrarResultadoDado(resultado);

        boolean sigueTurno = modelo.registrarLanzamientoDado(resultado);
        if (!sigueTurno) {
            vista.mostrarMensaje("Sacaste tres 6 seguidos. Tu última ficha regresa a casa y pierdes el turno.");
            publicarEstado(TipoEvento.SYNC_ESTADO, miUUID);
            return;
        }

        if (!modelo.tieneMovimientosValidos(miSlot)) {
            vista.mostrarMensaje("Sin movimientos válidos con " + resultado + ". Pasa el turno.");
            modelo.cambiarTurno();
        }
        publicarEstado(TipoEvento.SYNC_ESTADO, miUUID);
    }

    @Override
    public void procesarAccionJugador(int slotJugador, int idFicha) {
        UUID miUUID = suscriptorLocal.getIdClienteLocal();
        Integer miSlot = modelo.getSlotDeJugador(miUUID);
        if (miSlot == null || slotJugador != miSlot || slotJugador != modelo.getTurnoActual()) {
            return;
        }
        if (!modelo.isDadoLanzado() && modelo.getPasosExtraPendientes() == 0) {
            vista.mostrarMensaje("Debes lanzar el dado antes de mover una ficha.");
            return;
        }
        if (modelo.moverFicha(idFicha)) {
            if (modelo.hayGanadorPorMeta()) {
                EstadoPartidaDTO finDto = modelo.construirEstadoDTO(TipoEvento.FIN_PARTIDA, miUUID);
                finDto.setIdGanador(miUUID);
                modelo.notificaObservadores(finDto);
                String topico = "partida/" + modelo.getIdPartida().toString();
                broker.publicar(topico, serializarEvento(topico, finDto, miUUID));
                return;
            }
            if (modelo.getPasosExtraPendientes() > 0) {
                vista.mostrarMensaje("¡Ganaste " + modelo.getPasosExtraPendientes() + " pasos extra! Selecciona una ficha.");
            } else if (modelo.getDado().getValorActual() == 6 && modelo.getTurnoActual() == miSlot) {
                vista.mostrarMensaje("¡Sacaste 6! Vuelve a lanzar el dado.");
            }
            publicarEstado(TipoEvento.SYNC_ESTADO, miUUID);
        } else {
            vista.mostrarMensaje("Movimiento inválido (revisa barreras o número de salida " + modelo.getNumSalida() + ").");
        }
    }

    @Override
    public void presionarBotonListo() {
        UUID miUUID = suscriptorLocal.getIdClienteLocal();
        if (modelo.getSlotPorJugador().size() >= 2) {
            modelo.setPartidaIniciada(true);
            publicarEstado(TipoEvento.INICIAR_JUEGO, miUUID);
        } else {
            vista.mostrarMensaje("Se necesitan al menos 2 jugadores para iniciar.");
        }
    }

    private void publicarEstado(TipoEvento tipo, UUID emisor) {
        EstadoPartidaDTO dto = modelo.construirEstadoDTO(tipo, emisor);
        modelo.notificaObservadores(dto);
        String topico = "partida/" + modelo.getIdPartida().toString();
        broker.publicar(topico, serializarEvento(topico, dto, emisor));
    }
}