package org.itson.contracts;

import java.util.UUID;

public interface IGameState {
    EstadoPartidaDTO registrarAbandono(UUID idJugador);
}
