package org.itson.contracts;

import java.util.UUID;

public interface IUIEventos {
    void onAbandonarPartida(UUID idPartida, UUID idJugador);
    void procesarTiradaDado();
    void procesarAccionJugador(int slotJugador, int idFicha);
    void presionarBotonListo();
}
