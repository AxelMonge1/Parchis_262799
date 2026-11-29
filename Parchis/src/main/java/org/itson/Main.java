package org.itson;

import org.itson.conection.Suscriptor;
import org.itson.controller.ControladorJuego;
import org.itson.model.ModeloJuego;
import org.itson.view.VistaJuego;

import javax.swing.*;
import java.util.UUID;

public class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            ModeloJuego modelo = new ModeloJuego();
            VistaJuego vista = new VistaJuego();
            vista.setModelo(modelo);
            Suscriptor suscriptor = new Suscriptor(modelo);
            ControladorJuego controlador = new ControladorJuego(modelo, vista, suscriptor);
            vista.setControlador(controlador);
            UUID idPartida = UUID.fromString("00000000-0000-0000-0000-000000000001");
            modelo.setIdPartida(idPartida);
            vista.getBtnConfirmarCrear().addActionListener(e -> {
                modelo.configurarPartida(
                        vista.getCantFichasSeleccionadas(),
                        vista.getCasillasSegurasSeleccionadas(),
                        vista.getNumSalidaSeleccionado()
                );
                String nombre = vista.getNombreUsuarioCrear();
                if (suscriptor.conectar("127.0.0.1", 5000, idPartida, nombre, idAsignado -> {
                    vista.setIdentificadores(idPartida, idAsignado);
                })) {
                    vista.mostrarPantalla(VistaJuego.PANTALLA_JUEGO);
                    vista.actualizarTextoEstado("Sala creada. Esperando jugadores...");
                } else {
                    JOptionPane.showMessageDialog(vista, "No se pudo conectar con servidor-broker.jar en el puerto 5000.");
                }
            });
            vista.getBtnConfirmarUnirse().addActionListener(e -> {
                String ip = vista.getIpServidor();
                String nombre = vista.getNombreUsuarioUnirse();
                if (suscriptor.conectar(ip, 5000, idPartida, nombre, idAsignado -> {
                    vista.setIdentificadores(idPartida, idAsignado);
                })) {
                    vista.mostrarPantalla(VistaJuego.PANTALLA_JUEGO);
                    vista.actualizarTextoEstado("Conectado a la sala. Presiona Listo / Comenzar.");
                } else {
                    JOptionPane.showMessageDialog(vista, "No se pudo conectar con el servidor Bróker en " + ip);
                }
            });
            vista.getBtnDado().addActionListener(e -> controlador.procesarTiradaDado());
            vista.getBtnAccionLobby().addActionListener(e -> controlador.presionarBotonListo());
            vista.setVisible(true);
        });
    }
}