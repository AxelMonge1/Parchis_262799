package org.itson.model;

import org.itson.contracts.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

public class ModeloJuego implements IGameState {
    private UUID idPartida = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private UUID turnoActualUUID;
    private int turnoActual = 1;
    private boolean dadoLanzado = false;
    private int seisConsecutivos = 0;
    private int ultimaFichaMovida = -1;
    private int pasosExtraPendientes = 0;
    private int cantFichasPorJugador = 4;
    private int casillasSegurasPorAla = 2;
    private int numSalida = 5;
    private final Dado dado = new Dado();
    private final Map<Integer, Map<Integer, Integer>> posicionesFichas = new HashMap<>();
    private final Map<Integer, Map<Integer, Integer>> pasosRecorridos = new HashMap<>();
    private final Map<UUID, Integer> slotPorJugador = new LinkedHashMap<>();
    private final Map<UUID, String> nombrePorJugador = new LinkedHashMap<>();
    private final Queue<UUID> colaTurnos = new LinkedList<>();
    private final Set<UUID> jugadoresActivos = new LinkedHashSet<>();
    private final Set<UUID> jugadoresAbandonaron = new LinkedHashSet<>();
    private final List<IObserver> observadores = new CopyOnWriteArrayList<>();
    private final ReentrantLock lockEstado = new ReentrantLock();
    private static final int TOTAL_CASILLAS_RECORRIDO = 68;
    private static final int PASOS_PARA_META = 72;
    private static final Map<Integer, Integer> CASILLAS_SALIDA = Map.of(
            1, 39,
            2, 22,
            3, 56,
            4, 5
    );
    private boolean partidaIniciada = false;

    public ModeloJuego() {
        reiniciarTablero();
    }

    public void configurarPartida(int cantFichas, int casillasSeguras, int numSalida) {
        this.cantFichasPorJugador = Math.max(3, Math.min(6, cantFichas));
        this.casillasSegurasPorAla = Math.max(1, Math.min(5, casillasSeguras));
        this.numSalida = Math.max(1, Math.min(6, numSalida));
        reiniciarTablero();
    }

    public void reiniciarTablero() {
        posicionesFichas.clear();
        pasosRecorridos.clear();
        for (int j = 1; j <= 4; j++) {
            Map<Integer, Integer> fichas = new HashMap<>();
            Map<Integer, Integer> pasos = new HashMap<>();
            for (int f = 1; f <= cantFichasPorJugador; f++) {
                fichas.put(f, -1);
                pasos.put(f, 0);
            }
            posicionesFichas.put(j, fichas);
            pasosRecorridos.put(j, pasos);
        }
    }

    public void registrarJugadorEnSala(UUID idJugador, String nombre) {
        lockEstado.lock();
        try {
            if (!slotPorJugador.containsKey(idJugador) && slotPorJugador.size() < 4) {
                int slot = slotPorJugador.size() + 1;
                slotPorJugador.put(idJugador, slot);
                nombrePorJugador.put(idJugador, (nombre != null && !nombre.isBlank()) ? nombre : "Jugador " + slot);
                jugadoresActivos.add(idJugador);
                colaTurnos.add(idJugador);
                if (turnoActualUUID == null) {
                    turnoActualUUID = idJugador;
                    turnoActual = slot;
                }
            }
        } finally {
            lockEstado.unlock();
        }
    }

    @Override
    public EstadoPartidaDTO registrarAbandono(UUID idJugador) {
        lockEstado.lock();
        try {
            Integer slot = slotPorJugador.get(idJugador);
            if (slot != null && posicionesFichas.containsKey(slot)) {
                posicionesFichas.get(slot).replaceAll((f, pos) -> -1);
                pasosRecorridos.get(slot).replaceAll((f, p) -> 0);
            }
            boolean eraSuTurno = idJugador.equals(this.turnoActualUUID);
            jugadoresActivos.remove(idJugador);
            jugadoresAbandonaron.add(idJugador);
            colaTurnos.remove(idJugador);
            if (eraSuTurno && !colaTurnos.isEmpty()) {
                this.turnoActualUUID = colaTurnos.peek();
                this.turnoActual = slotPorJugador.getOrDefault(this.turnoActualUUID, 1);
                this.dadoLanzado = false;
                this.seisConsecutivos = 0;
                this.pasosExtraPendientes = 0;
            } else if (!colaTurnos.isEmpty()) {
                sincronizarCabezaColaTurnos();
            }
            boolean quedaUnSoloJugador = (jugadoresActivos.size() == 1);
            EstadoPartidaDTO dto = construirEstadoDTO(
                    quedaUnSoloJugador ? TipoEvento.FIN_POR_ABANDONO : TipoEvento.ABANDONO,
                    idJugador
            );
            if (quedaUnSoloJugador) {
                dto.setIdGanador(jugadoresActivos.iterator().next());
            }
            notificaObservadores(dto);
            return dto;
        } finally {
            lockEstado.unlock();
        }
    }

    public boolean registrarLanzamientoDado(int valor) {
        dado.setValorActual(valor);
        dadoLanzado = true;
        if (valor == 6) {
            seisConsecutivos++;
            if (seisConsecutivos >= 3) {
                if (ultimaFichaMovida != -1) {
                    posicionesFichas.get(turnoActual).put(ultimaFichaMovida, -1);
                    pasosRecorridos.get(turnoActual).put(ultimaFichaMovida, 0);
                }
                seisConsecutivos = 0;
                ultimaFichaMovida = -1;
                cambiarTurno();
                return false;
            }
        } else {
            seisConsecutivos = 0;
        }
        return true;
    }

    public boolean puedeMoverFicha(int slotJugador, int idFicha) {
        if ((!dadoLanzado && pasosExtraPendientes == 0) || slotJugador != turnoActual) {
            return false;
        }
        Map<Integer, Integer> fichas = posicionesFichas.get(slotJugador);
        if (fichas == null || !fichas.containsKey(idFicha)) {
            return false;
        }
        int pos = fichas.get(idFicha);
        if (pos == 108) {
            return false;
        }
        int avance = (pasosExtraPendientes > 0) ? pasosExtraPendientes : dado.getValorActual();
        if (pasosExtraPendientes == 0 && avance == 6 && tieneBarreraPropia(slotJugador)) {
            if (!esFichaEnBarrera(slotJugador, pos)) {
                return false;
            }
        }
        if (pos == -1) {
            return pasosExtraPendientes == 0 && avance == numSalida;
        }
        int pasosAct = pasosRecorridos.get(slotJugador).getOrDefault(idFicha, 0);
        return !hayBarreraEnCamino(slotJugador, pos, pasosAct, avance);
    }

    public boolean moverFicha(int idFicha) {
        if (!puedeMoverFicha(turnoActual, idFicha)) {
            return false;
        }
        int avance = (pasosExtraPendientes > 0) ? pasosExtraPendientes : dado.getValorActual();
        boolean eraPasoExtra = (pasosExtraPendientes > 0);
        pasosExtraPendientes = 0;
        Map<Integer, Integer> fichas = posicionesFichas.get(turnoActual);
        Map<Integer, Integer> pasosMap = pasosRecorridos.get(turnoActual);
        int posActual = fichas.get(idFicha);
        int salida = CASILLAS_SALIDA.get(turnoActual);
        if (posActual == -1) {
            fichas.put(idFicha, salida);
            pasosMap.put(idFicha, 1);
            evaluarCaptura(turnoActual, salida);
        } else {
            int pasosPrevios = pasosMap.get(idFicha);
            int pasosNuevos = pasosPrevios + avance;
            if (pasosNuevos > PASOS_PARA_META) {
                int exceso = pasosNuevos - PASOS_PARA_META;
                pasosNuevos = PASOS_PARA_META - exceso;
            }
            pasosMap.put(idFicha, pasosNuevos);
            if (pasosNuevos == PASOS_PARA_META) {
                fichas.put(idFicha, 108);
                pasosExtraPendientes = 10;
            } else if (pasosNuevos > 64) {
                int casillaPasillo = 100 + (pasosNuevos - 64);
                fichas.put(idFicha, casillaPasillo);
            } else {
                int nuevaPos = ((salida - 1 + (pasosNuevos - 1)) % TOTAL_CASILLAS_RECORRIDO) + 1;
                fichas.put(idFicha, nuevaPos);
                evaluarCaptura(turnoActual, nuevaPos);
            }
        }
        this.ultimaFichaMovida = idFicha;
        this.dadoLanzado = false;
        if (pasosExtraPendientes > 0) {
            if (tieneMovimientosValidos(turnoActual)) {
                return true;
            }
            pasosExtraPendientes = 0;
        }
        if (!eraPasoExtra && dado.getValorActual() == 6) {
            return true;
        }
        cambiarTurno();
        return true;
    }

    private void evaluarCaptura(int slotAtacante, int casillaDestino) {
        if (esCasillaSegura(casillaDestino)) {
            return;
        }
        for (int otroSlot = 1; otroSlot <= 4; otroSlot++) {
            if (otroSlot == slotAtacante) {
                continue;
            }
            Map<Integer, Integer> fichasRival = posicionesFichas.get(otroSlot);
            for (Map.Entry<Integer, Integer> entry : fichasRival.entrySet()) {
                if (entry.getValue() == casillaDestino) {
                    entry.setValue(-1);
                    pasosRecorridos.get(otroSlot).put(entry.getKey(), 0);
                    this.pasosExtraPendientes = 20;
                    return;
                }
            }
        }
    }

    public boolean esCasillaSegura(int casilla) {
        Set<Integer> seguras = new HashSet<>(Arrays.asList(5, 22, 39, 56, 17, 34, 51, 68));
        if (casillasSegurasPorAla >= 2) {
            seguras.addAll(Arrays.asList(12, 29, 46, 63));
        }
        if (casillasSegurasPorAla >= 3) {
            seguras.addAll(Arrays.asList(8, 25, 42, 59));
        }
        if (casillasSegurasPorAla >= 4) {
            seguras.addAll(Arrays.asList(2, 19, 36, 53));
        }
        if (casillasSegurasPorAla >= 5) {
            seguras.addAll(Arrays.asList(15, 32, 49, 66));
        }
        return seguras.contains(casilla);
    }

    private boolean tieneBarreraPropia(int slotJugador) {
        Map<Integer, Integer> conteo = new HashMap<>();
        for (int pos : posicionesFichas.get(slotJugador).values()) {
            if (pos >= 1 && pos <= 68) {
                conteo.put(pos, conteo.getOrDefault(pos, 0) + 1);
                if (conteo.get(pos) >= 2) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean esFichaEnBarrera(int slotJugador, int pos) {
        if (pos < 1 || pos > 68) {
            return false;
        }
        long iguales = posicionesFichas.get(slotJugador).values().stream().filter(p -> p == pos).count();
        return iguales >= 2;
    }

    private boolean hayBarreraEnCamino(int slotJugador, int posInicio, int pasosPrevios, int avance) {
        for (int i = 1; i <= avance; i++) {
            if (pasosPrevios + i > 64) {
                break;
            }
            int casillaPaso = ((posInicio - 1 + i) % TOTAL_CASILLAS_RECORRIDO) + 1;
            for (int j = 1; j <= 4; j++) {
                long enCasilla = posicionesFichas.get(j).values().stream().filter(p -> p == casillaPaso).count();
                if (enCasilla >= 2) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean hayGanadorPorMeta() {
        Map<Integer, Integer> fichas = posicionesFichas.get(turnoActual);
        if (fichas == null) {
            return false;
        }
        return fichas.values().stream().allMatch(pos -> pos == 108);
    }

    public String generarTablaPosiciones() {
        List<Object[]> ranking = new ArrayList<>();
        for (UUID idJug : slotPorJugador.keySet()) {
            int slot = slotPorJugador.get(idJug);
            int faltantes = 0;
            for (int f = 1; f <= cantFichasPorJugador; f++) {
                int recorridos = pasosRecorridos.get(slot).getOrDefault(f, 0);
                faltantes += Math.max(0, PASOS_PARA_META - recorridos);
            }
            if (jugadoresAbandonaron.contains(idJug)) {
                faltantes += 10000;
            }
            ranking.add(new Object[]{idJug, faltantes});
        }
        ranking.sort((a, b) -> Integer.compare((Integer) a[1], (Integer) b[1]));
        StringBuilder sb = new StringBuilder("=== TABLA DE POSICIONES ===\n\n");
        int puesto = 1;
        for (Object[] item : ranking) {
            UUID id = (UUID) item[0];
            int faltantes = (Integer) item[1];
            String nombre = nombrePorJugador.getOrDefault(id, "Jugador");
            if (jugadoresAbandonaron.contains(id)) {
                sb.append(puesto++).append("° - ").append(nombre).append(" (ABANDONÓ)\n");
            } else {
                sb.append(puesto++).append("° - ").append(nombre)
                        .append(" | Casillas faltantes: ").append(faltantes).append("\n");
            }
        }
        return sb.toString();
    }

    public boolean tieneMovimientosValidos(int slotJugador) {
        Map<Integer, Integer> fichas = posicionesFichas.get(slotJugador);
        if (fichas == null) {
            return false;
        }
        for (Integer idFicha : fichas.keySet()) {
            if (puedeMoverFicha(slotJugador, idFicha)) {
                return true;
            }
        }
        return false;
    }

    public void cambiarTurno() {
        this.dadoLanzado = false;
        this.pasosExtraPendientes = 0;
        this.seisConsecutivos = 0;
        if (!colaTurnos.isEmpty()) {
            UUID actual = colaTurnos.poll();
            if (actual != null && jugadoresActivos.contains(actual)) {
                colaTurnos.offer(actual);
            }
            if (!colaTurnos.isEmpty()) {
                this.turnoActualUUID = colaTurnos.peek();
                this.turnoActual = slotPorJugador.getOrDefault(this.turnoActualUUID, 1);
            }
        }
    }

    public EstadoPartidaDTO construirEstadoDTO(TipoEvento tipo, UUID idAfectado) {
        EstadoPartidaDTO dto = new EstadoPartidaDTO();
        dto.setIdPartida(this.idPartida);
        dto.setTipoEvento(tipo);
        dto.setTurnoActual(this.turnoActualUUID);
        dto.setIdJugadorAfectado(idAfectado);
        dto.setJugadoresActivos(new LinkedHashSet<>(this.jugadoresActivos));
        dto.setSlotsJugadores(new LinkedHashMap<>(this.slotPorJugador));
        dto.setNombresJugadores(new LinkedHashMap<>(this.nombrePorJugador));
        dto.setEstadoTableroSerializado(obtenerEstadoSerializado());
        return dto;
    }

    public void aplicarEstadoRemotoDTO(EstadoPartidaDTO dto) {
        lockEstado.lock();
        try {
            actualizarDesdeRed(dto.getEstadoTableroSerializado());
            if (dto.getSlotsJugadores() != null && !dto.getSlotsJugadores().isEmpty()) {
                this.slotPorJugador.clear();
                this.slotPorJugador.putAll(dto.getSlotsJugadores());
            }
            if (dto.getNombresJugadores() != null && !dto.getNombresJugadores().isEmpty()) {
                this.nombrePorJugador.putAll(dto.getNombresJugadores());
            }
            if (dto.getJugadoresActivos() != null) {
                for (UUID id : slotPorJugador.keySet()) {
                    if (!dto.getJugadoresActivos().contains(id)) {
                        jugadoresAbandonaron.add(id);
                    }
                }
                this.jugadoresActivos.clear();
                this.jugadoresActivos.addAll(dto.getJugadoresActivos());
                this.colaTurnos.clear();
                this.colaTurnos.addAll(this.jugadoresActivos);
            }
            if (dto.getTurnoActual() != null) {
                this.turnoActualUUID = dto.getTurnoActual();
                this.turnoActual = slotPorJugador.getOrDefault(this.turnoActualUUID, 1);
                sincronizarCabezaColaTurnos();
            }
            if (dto.getTipoEvento() == TipoEvento.INICIAR_JUEGO) {
                this.partidaIniciada = true;
            }
            if (dto.getTipoEvento() == TipoEvento.INICIAR_JUEGO) {
                this.partidaIniciada = true;
            } else if (dto.getTipoEvento() == TipoEvento.FIN_PARTIDA || dto.getTipoEvento() == TipoEvento.FIN_POR_ABANDONO) {
                this.partidaIniciada = false;
            }
            notificaObservadores(dto);
        } finally {
            lockEstado.unlock();
        }
    }

    public String obtenerEstadoSerializado() {
        StringBuilder sb = new StringBuilder();
        sb.append(turnoActual).append(";")
                .append(dado.getValorActual()).append(";")
                .append(dadoLanzado).append(";")
                .append(numSalida).append(";")
                .append(cantFichasPorJugador).append(";")
                .append(casillasSegurasPorAla).append("#");
        posicionesFichas.forEach((slot, fichas) -> {
            sb.append(slot).append(":");
            fichas.forEach((fichaId, pos) -> {
                int pasos = pasosRecorridos.get(slot).getOrDefault(fichaId, 0);
                sb.append(fichaId).append(",").append(pos).append(",").append(pasos).append("|");
            });
            sb.append(";");
        });
        return sb.toString();
    }

    public void actualizarDesdeRed(String datos) {
        if (datos == null || datos.trim().isEmpty()) {
            return;
        }
        try {
            String[] partes = datos.split("#");
            String[] cab = partes[0].split(";");
            this.turnoActual = Integer.parseInt(cab[0]);
            this.dado.setValorActual(Integer.parseInt(cab[1]));
            this.dadoLanzado = Boolean.parseBoolean(cab[2]);
            if (cab.length >= 4) {
                this.numSalida = Integer.parseInt(cab[3]);
            }
            if (cab.length >= 5) {
                this.cantFichasPorJugador = Integer.parseInt(cab[4]);
            }
            if (cab.length >= 6) {
                this.casillasSegurasPorAla = Integer.parseInt(cab[5]);
            }
            if (partes.length >= 2) {
                for (String jugData : partes[1].split(";")) {
                    if (jugData.trim().isEmpty()) {
                        continue;
                    }
                    String[] jp = jugData.split(":");
                    int slot = Integer.parseInt(jp[0]);
                    Map<Integer, Integer> fMap = posicionesFichas.computeIfAbsent(slot, k -> new HashMap<>());
                    Map<Integer, Integer> pMap = pasosRecorridos.computeIfAbsent(slot, k -> new HashMap<>());
                    for (String fData : jp[1].split("\\|")) {
                        if (fData.trim().isEmpty()) {
                            continue;
                        }
                        String[] fp = fData.split(",");
                        int idF = Integer.parseInt(fp[0]);
                        fMap.put(idF, Integer.parseInt(fp[1]));
                        if (fp.length >= 3) {
                            pMap.put(idF, Integer.parseInt(fp[2]));
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Error deserializando tablero: " + e.getMessage());
        }
    }

    public void agregarObservador(IObserver obs) {
        if (obs != null && !observadores.contains(obs)) {
            observadores.add(obs);
        }
    }

    public void notificaObservadores(EstadoPartidaDTO dto) {
        for (IObserver obs : observadores) {
            obs.update(dto);
        }
    }

    public void reiniciarParaNuevaRonda() {
        lockEstado.lock();
        try {
            this.partidaIniciada = false;
            this.dadoLanzado = false;
            this.seisConsecutivos = 0;
            this.ultimaFichaMovida = -1;
            this.pasosExtraPendientes = 0;
            this.dado.setValorActual(0);
            this.jugadoresAbandonaron.clear();
            this.colaTurnos.clear();
            this.colaTurnos.addAll(this.jugadoresActivos);
            if (!this.colaTurnos.isEmpty()) {
                this.turnoActualUUID = this.colaTurnos.peek();
                this.turnoActual = slotPorJugador.getOrDefault(this.turnoActualUUID, 1);
            }
            reiniciarTablero();
        } finally {
            lockEstado.unlock();
        }
    }

    public static class Dado {
        private int valorActual = 0;
        public int lanzar() { this.valorActual = (int) (Math.random() * 6) + 1; return this.valorActual; }
        public int getValorActual() { return valorActual; }
        public void setValorActual(int valor) { this.valorActual = valor; }
    }

    private void sincronizarCabezaColaTurnos() {
        if (turnoActualUUID == null || colaTurnos.isEmpty() || !colaTurnos.contains(turnoActualUUID)) {
            return;
        }
        int intentos = colaTurnos.size();
        while (intentos > 0 && !turnoActualUUID.equals(colaTurnos.peek())) {
            colaTurnos.offer(colaTurnos.poll());
            intentos--;
        }
    }

    public UUID getIdPartida() { return idPartida; }
    public void setIdPartida(UUID idPartida) { this.idPartida = idPartida; }
    public UUID getTurnoActualUUID() { return turnoActualUUID; }
    public int getTurnoActual() { return turnoActual; }
    public Integer getSlotDeJugador(UUID idJugador) { return slotPorJugador.get(idJugador); }
    public boolean isDadoLanzado() { return dadoLanzado; }
    public int getPasosExtraPendientes() { return pasosExtraPendientes; }
    public int getNumSalida() { return numSalida; }
    public int getCantFichasPorJugador() { return cantFichasPorJugador; }
    public int getCasillasSegurasPorAla() { return casillasSegurasPorAla; }
    public Dado getDado() { return dado; }
    public Map<Integer, Map<Integer, Integer>> getPosicionesFichas() { return posicionesFichas; }
    public Map<UUID, Integer> getSlotPorJugador() { return slotPorJugador; }
    public boolean isPartidaIniciada() { return partidaIniciada; }
    public void setPartidaIniciada(boolean partidaIniciada) { this.partidaIniciada = partidaIniciada; }
}