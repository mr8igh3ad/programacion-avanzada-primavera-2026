package fcc.spaceinvaders;

import java.awt.CardLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/** Mantiene el juego y el cierre de victoria en la misma ventana. */
public class App {
    private final JFrame ventana = new JFrame("Space Invaders — Programacion Avanzada");
    private final CardLayout tarjetas = new CardLayout();
    private final JPanel contenido = new JPanel(tarjetas);
    private final SpaceInvaders juego = new SpaceInvaders();
    private VideoVictoria victoria;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new App().iniciar());
    }

    private void iniciar() {
        juego.alGanar(this::mostrarVictoria);
        contenido.add(juego, "juego");
        ventana.setContentPane(contenido);
        ventana.setResizable(false);
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        ventana.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cerrarVideo();
                juego.cerrar();
                VideoVictoria.cerrarRuntime();
            }
            @Override
            public void windowDeactivated(WindowEvent e) {
                if (victoria != null) victoria.pausarPorFoco(true);
            }
            @Override
            public void windowActivated(WindowEvent e) {
                if (victoria != null) victoria.pausarPorFoco(false);
            }
        });
        ventana.pack();
        ventana.setLocationRelativeTo(null);
        ventana.setVisible(true);
        juego.requestFocusInWindow();
    }

    private void mostrarVictoria(int puntos) {
        cerrarVideo();
        victoria = new VideoVictoria(puntos, juego.tipoBoss(), this::volverAJugar, this::volverAlMenu,
                juego::alternarSonido, juego::sonidoSilenciado);
        contenido.add(victoria, "victoria");
        tarjetas.show(contenido, "victoria");
        contenido.revalidate();
        contenido.validate();
        contenido.repaint();
        VideoVictoria pantalla = victoria;
        pantalla.pausarPorFoco(!ventana.isActive());
        SwingUtilities.invokeLater(() -> {
            if (victoria == pantalla) {
                pantalla.mostrarVideo();
                pantalla.requestFocusInWindow();
            }
        });
    }

    private void volverAJugar() {
        cerrarVideo();
        tarjetas.show(contenido, "juego");
        juego.reiniciarPartida();
        juego.requestFocusInWindow();
    }

    private void volverAlMenu() {
        cerrarVideo();
        tarjetas.show(contenido, "juego");
        juego.volverAlMenu();
        juego.requestFocusInWindow();
    }

    private void cerrarVideo() {
        if (victoria != null) {
            victoria.close();
            contenido.remove(victoria);
            victoria = null;
        }
    }
}
