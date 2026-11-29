package org.itson.contracts;

public interface IBroker {
    void publicar(String topico, EventoJuegoJSON payload);
    boolean suscribir(String topico, ISuscriptor suscriptor);
    boolean desuscribir(String topico, ISuscriptor suscriptor);
}
