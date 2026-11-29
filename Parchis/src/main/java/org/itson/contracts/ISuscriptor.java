package org.itson.contracts;

public interface ISuscriptor {
    void onMensajeRecibido(String topico, EventoJuegoJSON payload);
}
