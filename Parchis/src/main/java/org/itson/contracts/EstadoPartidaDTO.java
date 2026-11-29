package org.itson.contracts;

import java.util.*;

public class EstadoPartidaDTO {
    private UUID idPartida;
    private TipoEvento tipoEvento;
    private UUID turnoActual;
    private UUID idJugadorAfectado;
    private UUID idGanador;
    private Set<UUID> jugadoresActivos = new LinkedHashSet<>();
    private Map<UUID, Integer> slotsJugadores = new LinkedHashMap<>();
    private Map<UUID, String> nombresJugadores = new LinkedHashMap<>();
    private String estadoTableroSerializado;

    public EstadoPartidaDTO() {
    }

    public String toJsonPlano() {
        StringBuilder activos = new StringBuilder();
        for (UUID id : jugadoresActivos) {
            if (activos.length() > 0) activos.append(",");
            activos.append(id.toString());
        }

        StringBuilder slots = new StringBuilder();
        for (Map.Entry<UUID, Integer> entry : slotsJugadores.entrySet()) {
            if (slots.length() > 0) slots.append(",");
            slots.append(entry.getKey().toString()).append("=").append(entry.getValue());
        }

        StringBuilder nombres = new StringBuilder();
        for (Map.Entry<UUID, String> entry : nombresJugadores.entrySet()) {
            if (nombres.length() > 0) nombres.append(",");
            String nombreLimpio = entry.getValue().replace(",", "").replace("=", "").replace("\"", "");
            nombres.append(entry.getKey().toString()).append("=").append(nombreLimpio);
        }

        return String.format(
                "{\"idPartida\":\"%s\",\"tipoEvento\":\"%s\",\"turnoActual\":\"%s\",\"idJugadorAfectado\":\"%s\",\"idGanador\":\"%s\",\"activos\":\"%s\",\"slots\":\"%s\",\"nombres\":\"%s\",\"tablero\":\"%s\"}",
                idPartida != null ? idPartida.toString() : "",
                tipoEvento != null ? tipoEvento.name() : TipoEvento.SYNC_ESTADO.name(),
                turnoActual != null ? turnoActual.toString() : "",
                idJugadorAfectado != null ? idJugadorAfectado.toString() : "",
                idGanador != null ? idGanador.toString() : "",
                activos.toString(),
                slots.toString(),
                nombres.toString(),
                estadoTableroSerializado != null ? estadoTableroSerializado : ""
        );
    }

    public static EstadoPartidaDTO fromJsonPlano(String json) {
        EstadoPartidaDTO dto = new EstadoPartidaDTO();
        if (json == null || json.isEmpty()) return dto;

        String pId = extraerValor(json, "idPartida");
        if (!pId.isEmpty()) dto.setIdPartida(UUID.fromString(pId));

        String tEv = extraerValor(json, "tipoEvento");
        if (!tEv.isEmpty()) dto.setTipoEvento(TipoEvento.valueOf(tEv));

        String turno = extraerValor(json, "turnoActual");
        if (!turno.isEmpty()) dto.setTurnoActual(UUID.fromString(turno));

        String afectado = extraerValor(json, "idJugadorAfectado");
        if (!afectado.isEmpty()) dto.setIdJugadorAfectado(UUID.fromString(afectado));

        String ganador = extraerValor(json, "idGanador");
        if (!ganador.isEmpty()) dto.setIdGanador(UUID.fromString(ganador));

        String activosStr = extraerValor(json, "activos");
        if (!activosStr.isEmpty()) {
            for (String s : activosStr.split(",")) {
                if (!s.trim().isEmpty()) dto.getJugadoresActivos().add(UUID.fromString(s.trim()));
            }
        }

        String slotsStr = extraerValor(json, "slots");
        if (!slotsStr.isEmpty()) {
            for (String par : slotsStr.split(",")) {
                String[] kv = par.split("=");
                if (kv.length == 2) {
                    dto.getSlotsJugadores().put(UUID.fromString(kv[0].trim()), Integer.parseInt(kv[1].trim()));
                }
            }
        }

        String nombresStr = extraerValor(json, "nombres");
        if (!nombresStr.isEmpty()) {
            for (String par : nombresStr.split(",")) {
                String[] kv = par.split("=");
                if (kv.length == 2) {
                    dto.getNombresJugadores().put(UUID.fromString(kv[0].trim()), kv[1].trim());
                }
            }
        }

        dto.setEstadoTableroSerializado(extraerValor(json, "tablero"));
        return dto;
    }

    private static String extraerValor(String json, String clave) {
        String patron = "\"" + clave + "\":\"";
        int idx = json.indexOf(patron);
        if (idx == -1) return "";
        int inicio = idx + patron.length();
        int fin = json.indexOf('"', inicio);
        return fin > inicio ? json.substring(inicio, fin) : "";
    }

    public UUID getIdPartida() { return idPartida; }
    public void setIdPartida(UUID idPartida) { this.idPartida = idPartida; }
    public TipoEvento getTipoEvento() { return tipoEvento; }
    public void setTipoEvento(TipoEvento tipoEvento) { this.tipoEvento = tipoEvento; }
    public UUID getTurnoActual() { return turnoActual; }
    public void setTurnoActual(UUID turnoActual) { this.turnoActual = turnoActual; }
    public UUID getIdJugadorAfectado() { return idJugadorAfectado; }
    public void setIdJugadorAfectado(UUID idJugadorAfectado) { this.idJugadorAfectado = idJugadorAfectado; }
    public UUID getIdGanador() { return idGanador; }
    public void setIdGanador(UUID idGanador) { this.idGanador = idGanador; }
    public Set<UUID> getJugadoresActivos() { return jugadoresActivos; }
    public void setJugadoresActivos(Set<UUID> jugadoresActivos) { this.jugadoresActivos = jugadoresActivos; }
    public Map<UUID, Integer> getSlotsJugadores() { return slotsJugadores; }
    public void setSlotsJugadores(Map<UUID, Integer> slotsJugadores) { this.slotsJugadores = slotsJugadores; }
    public Map<UUID, String> getNombresJugadores() { return nombresJugadores; }
    public void setNombresJugadores(Map<UUID, String> nombresJugadores) { this.nombresJugadores = nombresJugadores; }
    public String getEstadoTableroSerializado() { return estadoTableroSerializado; }
    public void setEstadoTableroSerializado(String estadoTableroSerializado) { this.estadoTableroSerializado = estadoTableroSerializado; }
}