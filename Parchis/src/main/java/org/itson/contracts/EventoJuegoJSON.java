package org.itson.contracts;

import java.util.UUID;

public class EventoJuegoJSON {
    private String topico;
    private TipoEvento tipo;
    private UUID idEmisor;
    private long timeStamp;
    private String contenidoJson;

    public EventoJuegoJSON() {}

    public EventoJuegoJSON(String topico, TipoEvento tipo, UUID idEmisor, String contenidoJson) {
        this.topico = topico;
        this.tipo = tipo;
        this.idEmisor = idEmisor;
        this.timeStamp = System.currentTimeMillis();
        this.contenidoJson = contenidoJson;
    }

    public String serializar() {
        String emisorStr = (idEmisor != null) ? idEmisor.toString() : "00000000-0000-0000-0000-000000000000";
        String payloadSeguro = (contenidoJson == null) ? "" : contenidoJson.replace("\n", " ");
        return topico + "|" + tipo.name() + "|" + emisorStr + "|" + timeStamp + "|" + payloadSeguro;
    }

    public static EventoJuegoJSON deserializar(String linea) {
        if (linea == null || linea.trim().isEmpty()) return null;
        String[] p = linea.split("\\|", 5);
        if (p.length < 5) {
            return null;
        }
        EventoJuegoJSON ev = new EventoJuegoJSON();
        ev.setTopico(p[0]);
        ev.setTipo(TipoEvento.valueOf(p[1]));
        ev.setIdEmisor(UUID.fromString(p[2]));
        ev.setTimeStamp(Long.parseLong(p[3]));
        ev.setContenidoJson(p[4]);
        return ev;
    }

    public String getTopico() { return topico; }
    public void setTopico(String topico) { this.topico = topico; }
    public TipoEvento getTipo() { return tipo; }
    public void setTipo(TipoEvento tipo) { this.tipo = tipo; }
    public UUID getIdEmisor() { return idEmisor; }
    public void setIdEmisor(UUID idEmisor) { this.idEmisor = idEmisor; }
    public long getTimeStamp() { return timeStamp; }
    public void setTimeStamp(long timeStamp) { this.timeStamp = timeStamp; }
    public String getContenidoJson() { return contenidoJson; }
    public void setContenidoJson(String contenidoJson) { this.contenidoJson = contenidoJson; }
}