package fcc.spaceinvaders;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Graphics;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Bounds;
import javafx.embed.swing.JFXPanel;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.shape.Rectangle;
import javafx.stage.Window;

/** Reproduce un MP4 externo como fondo de victoria, con controles Swing. */
final class VideoVictoria extends JPanel implements AutoCloseable {
    private static volatile boolean runtimeIniciado;
    private final JPanel centro = new JPanel(new BorderLayout());
    private final JLabel estado = new JLabel("Cargando video…", SwingConstants.CENTER);
    private final JButton pausa = new JButton("Pausar / P");
    private final JButton sonido = new JButton();
    private final Timer espera;
    private final Timer refresco;
    private final int puntos;
    private final TipoBoss tipoBoss;
    private volatile boolean cerrado;
    private volatile boolean terminado;
    private volatile boolean pausaManual;
    private volatile boolean pausaFoco;
    private volatile boolean silenciado;
    private volatile boolean fallo;
    private JFXPanel panelFx;
    private boolean iniciado;
    private volatile boolean escenaAdjunta;
    private volatile boolean superficiePintada;
    // Esta bandera solo se modifica en el hilo JavaFX.
    private boolean distribucionLista;
    private final Runnable pulsoPresentacion = this::comprobarPresentacionFx;
    private Scene escenaVideo;
    private Window ventanaVideo;
    private LienzoVideo lienzoVideo;
    private final ChangeListener<Boolean> visibilidadFx =
            (observable, antes, ahora) -> aplicarPausaFx();
    private final ChangeListener<Window> ventanaEscena =
            (observable, antes, ahora) -> observarVentanaFx(ahora);
    // El reproductor y su escena se utilizan exclusivamente en el hilo JavaFX.
    private MediaPlayer reproductor;

    VideoVictoria(int puntos, Runnable reiniciar, Runnable menu,
            Runnable alternarAudio, BooleanSupplier estaSilenciado) {
        this(puntos, TipoBoss.RASPUTIN, reiniciar, menu, alternarAudio, estaSilenciado);
    }

    VideoVictoria(int puntos, TipoBoss tipoBoss, Runnable reiniciar, Runnable menu,
            Runnable alternarAudio, BooleanSupplier estaSilenciado) {
        this.puntos = puntos;
        this.tipoBoss = java.util.Objects.requireNonNull(tipoBoss);
        silenciado = estaSilenciado.getAsBoolean();
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(512, 512));
        setBackground(Color.BLACK);
        setFocusable(true);
        centro.setBackground(Color.BLACK);
        centro.add(tituloAlternativo(), BorderLayout.CENTER);
        add(centro, BorderLayout.CENTER);

        JPanel pie = new JPanel(new BorderLayout(0, 6));
        pie.setBackground(Color.BLACK);
        pie.setBorder(BorderFactory.createEmptyBorder(6, 10, 10, 10));
        estado.setForeground(Color.LIGHT_GRAY);
        estado.setFont(new Font("Arial", Font.PLAIN, 12));
        pie.add(estado, BorderLayout.NORTH);
        JPanel botones = new JPanel(new GridLayout(2, 2, 6, 6));
        botones.setOpaque(false);
        JButton jugar = new JButton("Volver a jugar / ENTER");
        JButton salir = new JButton("Menú / ESC");
        jugar.addActionListener(e -> salir(reiniciar));
        salir.addActionListener(e -> salir(menu));
        pausa.setEnabled(false);
        pausa.addActionListener(e -> alternarPausa());
        sonido.addActionListener(e -> {
            if (cerrado) return;
            alternarAudio.run();
            silenciado = estaSilenciado.getAsBoolean();
            actualizarTextoSonido();
            ejecutarFx(() -> {
                if (reproductor != null && !cerrado) reproductor.setMute(silenciado);
            });
        });
        actualizarTextoSonido();
        for (JButton boton : new JButton[]{jugar, salir, pausa, sonido}) {
            boton.setFocusable(false);
            botones.add(boton);
        }
        pie.add(botones, BorderLayout.CENTER);
        add(pie, BorderLayout.SOUTH);
        atajo(KeyEvent.VK_ENTER, "jugar", () -> salir(reiniciar));
        atajo(KeyEvent.VK_ESCAPE, "menu", () -> salir(menu));
        atajo(KeyEvent.VK_P, "pausa", this::alternarPausa);
        atajo(KeyEvent.VK_M, "sonido", sonido::doClick);
        espera = new Timer(15_000,
                e -> fallar("El video no respondió. Puedes volver a jugar o regresar al menú."));
        espera.setRepeats(false);
        refresco = new Timer(1000 / 30, e -> refrescarImagen());
        refresco.setCoalesce(true);
        // App iniciará el video después de mostrar y distribuir esta tarjeta.
    }

    static Path localizarVideo() {
        return localizarVideo(TipoBoss.RASPUTIN);
    }

    static Path localizarVideo(TipoBoss tipoBoss) {
        String ruta = System.getProperty("spaceinvaders.video");
        return (ruta == null || ruta.isBlank()
                ? tipoBoss.video() : Path.of(ruta)).toAbsolutePath();
    }

    private JLabel tituloAlternativo() {
        JLabel titulo = new JLabel("<html><div style='text-align:center'>"
                + "<h1>¡VICTORIA!</h1>" + tipoBoss.mensajeVictoria() + "<br>Puntos: "
                + puntos + "</div></html>", SwingConstants.CENTER);
        titulo.setForeground(Color.WHITE);
        return titulo;
    }

    void mostrarVideo() {
        if (cerrado || iniciado || !isShowing()
                || centro.getWidth() <= 0 || centro.getHeight() <= 0) return;
        iniciado = true;
        try {
            Path archivo = localizarVideo(tipoBoss);
            if (!Files.isRegularFile(archivo) || !Files.isReadable(archivo)) {
                fallar("No se encontró el video de " + tipoBoss.nombre() + ": " + archivo);
                return;
            }
            // Crear el puente con su contenedor ya visible evita una superficie de 0 × 0.
            Dimension medida = centro.getSize();
            panelFx = new PanelVideo();
            panelFx.setPreferredSize(medida);
            panelFx.setMinimumSize(new Dimension(1, 1));
            runtimeIniciado = true;
            panelFx.setFocusable(false);
            centro.removeAll();
            centro.add(panelFx, BorderLayout.CENTER);
            centro.revalidate();
            centro.doLayout();
            centro.repaint();
            int ancho = Math.max(1, panelFx.getWidth());
            int alto = Math.max(1, panelFx.getHeight());
            espera.start();
            actualizarRefresco();
            Platform.runLater(() -> prepararEscena(archivo, ancho, alto));
        } catch (Exception | LinkageError error) {
            fallar("No se pudo iniciar el video: " + error.getMessage());
        }
    }

    private void prepararEscena(Path archivo, int ancho, int alto) {
        if (cerrado || fallo) return;
        try {
            Platform.setImplicitExit(false);
            StackPane fondo = new StackPane();
            fondo.setStyle("-fx-background-color: black;");
            fondo.setMinSize(0, 0);
            fondo.setPrefSize(ancho, alto);
            Label titulo = new Label("¡VICTORIA!");
            titulo.setStyle("-fx-text-fill: #ffdf8a; -fx-font-size: 28px; -fx-font-weight: bold;");
            Label marcador = new Label(tipoBoss.mensajeVictoria() + " · Puntos: " + puntos);
            marcador.setStyle("-fx-text-fill: white; -fx-font-size: 14px;");
            VBox resumen = new VBox(4, titulo, marcador);
            resumen.setAlignment(Pos.CENTER);
            resumen.setMaxHeight(86);
            resumen.setMouseTransparent(true);
            resumen.setStyle("-fx-background-color: rgba(0,0,0,0.65); -fx-padding: 12px;");

            Media media = new Media(archivo.toUri().toString());
            media.setOnError(() -> fallar("Formato de video no disponible: " + media.getError()));
            MediaPlayer nuevo = new MediaPlayer(media);
            reproductor = nuevo;
            reproductor.setMute(silenciado);
            reproductor.setCycleCount(1);
            reproductor.setOnError(() -> fallar("No se pudo reproducir el video: " + nuevo.getError()));
            reproductor.setOnHalted(() -> fallar("La reproducción del video se interrumpió."));
            reproductor.setOnEndOfMedia(() -> {
                terminado = true;
                SwingUtilities.invokeLater(() -> {
                    if (cerrado || fallo) return;
                    pausa.setEnabled(false);
                    actualizarRefresco();
                    estado.setText("Video terminado · ENTER: jugar · ESC: menú");
                });
            });
            reproductor.setOnReady(() -> {
                if (cerrado || fallo) { liberarFx(); return; }
                if (lienzoVideo != null) lienzoVideo.requestLayout();
                aplicarPausaFx();
                SwingUtilities.invokeLater(() -> {
                    if (cerrado || fallo) return;
                    espera.stop();
                    pausa.setEnabled(true);
                    actualizarTextoPausa();
                    actualizarRefresco();
                });
            });
            lienzoVideo = new LienzoVideo(reproductor, ancho, alto);
            lienzoVideo.vista.setOnError(e -> fallar("No se pudo mostrar la imagen del video."));
            fondo.getChildren().addAll(lienzoVideo, resumen);
            StackPane.setAlignment(resumen, Pos.TOP_CENTER);
            escenaVideo = new Scene(fondo, ancho, alto);
            escenaVideo.windowProperty().addListener(ventanaEscena);
            escenaVideo.addPostLayoutPulseListener(pulsoPresentacion);
            panelFx.setScene(escenaVideo);
            escenaAdjunta = true;
            Platform.requestNextPulse();
            SwingUtilities.invokeLater(() -> {
                if (!cerrado && !fallo) refrescarImagen();
            });
            observarVentanaFx(escenaVideo.getWindow());
            fondo.applyCss();
            fondo.layout();
            System.out.println("Video de victoria: área " + ancho + "x" + alto
                    + ", archivo " + archivo.getFileName());
            if (media.getError() != null || reproductor.getError() != null) {
                fallar("El archivo no pudo abrirse. Utiliza MP4 con video H.264 y audio AAC.");
            }
        } catch (Exception | LinkageError error) {
            fallar("No se pudo abrir el video: " + error.getMessage());
        }
    }

    private void alternarPausa() {
        if (cerrado || terminado || fallo || !pausa.isEnabled()) return;
        pausaManual = !pausaManual;
        actualizarTextoPausa();
        actualizarRefresco();
        ejecutarFx(this::aplicarPausaFx);
    }

    void pausarPorFoco(boolean pausar) {
        if (cerrado || terminado || fallo) return;
        pausaFoco = pausar;
        if (pausa.isEnabled()) actualizarTextoPausa();
        actualizarRefresco();
        if (!pausar) refrescarImagen();
        ejecutarFx(this::aplicarPausaFx);
    }

    private void actualizarTextoPausa() {
        pausa.setText(pausaManual ? "Continuar / P" : "Pausar / P");
        //estado.setText(pausaManual || pausaFoco ? "Video en pausa"
        //        : "P: pausa · M: sonido · ESC: regresar al menú");
        estado.setText(pausaManual || pausaFoco ? "Video en pausa"
                : "Elige una opción");
    }

    private void actualizarTextoSonido() {
        sonido.setText(silenciado ? "Activar sonido / M" : "Silenciar / M");
    }

    private void aplicarPausaFx() {
        if (cerrado || terminado || fallo || reproductor == null) return;
        boolean visible = escenaVideo != null && ventanaVideo != null
                && ventanaVideo.isShowing()
                && escenaVideo.getWidth() > 0 && escenaVideo.getHeight() > 0;
        if (pausaManual || pausaFoco || !visible || !distribucionLista) reproductor.pause();
        else reproductor.play();
    }

    private void observarVentanaFx(Window nueva) {
        if (ventanaVideo != nueva) {
            if (ventanaVideo != null) ventanaVideo.showingProperty().removeListener(visibilidadFx);
            ventanaVideo = nueva;
            if (ventanaVideo != null) ventanaVideo.showingProperty().addListener(visibilidadFx);
        }
        aplicarPausaFx();
    }

    private void comprobarPresentacionFx() {
        if (cerrado || fallo || escenaVideo == null) return;
        boolean lista = superficiePintada && ventanaVideo != null && ventanaVideo.isShowing()
                && escenaVideo.getWidth() > 0 && escenaVideo.getHeight() > 0;
        if (lista != distribucionLista) {
            distribucionLista = lista;
            // Reanudar fuera de la fase de distribución de este fotograma.
            Platform.runLater(this::aplicarPausaFx);
        }
    }

    private void actualizarRefresco() {
        boolean activo = iniciado && !cerrado && !fallo && !terminado
                && !pausaManual && !pausaFoco && isShowing() && panelFx != null;
        if (activo) refresco.start();
        else refresco.stop();
    }

    private void refrescarImagen() {
        if (cerrado || fallo || terminado || !isShowing() || panelFx == null) return;
        // El audio puede avanzar aunque se pierda una notificación de repintado de Swing.
        panelFx.repaint();
        if (escenaAdjunta) Platform.requestNextPulse();
    }

    private final class PanelVideo extends JFXPanel {
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (!superficiePintada && escenaAdjunta && !cerrado && !fallo
                    && isShowing() && getWidth() > 0 && getHeight() > 0) {
                superficiePintada = true;
                Platform.requestNextPulse();
            }
        }
    }

    private void atajo(int tecla, String nombre, Runnable accion) {
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(tecla, 0, true), nombre);
        getActionMap().put(nombre, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { accion.run(); }
        });
    }

    private void salir(Runnable accion) {
        if (cerrado) return;
        close();
        accion.run();
    }

    private void fallar(String mensaje) {
        SwingUtilities.invokeLater(() -> {
            if (cerrado || fallo) return;
            fallo = true;
            espera.stop();
            refresco.stop();
            pausa.setEnabled(false);
            estado.setText("Video no disponible · ENTER: jugar · ESC: menú");
            centro.removeAll();
            centro.add(tituloAlternativo(), BorderLayout.CENTER);
            centro.revalidate();
            centro.repaint();
            System.err.println(mensaje);
            ejecutarFx(this::liberarFx);
        });
    }

    private void ejecutarFx(Runnable accion) {
        if (runtimeIniciado) Platform.runLater(accion);
    }

    private void liberarFx() {
        escenaAdjunta = false;
        superficiePintada = false;
        distribucionLista = false;
        if (escenaVideo != null) {
            escenaVideo.removePostLayoutPulseListener(pulsoPresentacion);
            escenaVideo.windowProperty().removeListener(ventanaEscena);
        }
        if (ventanaVideo != null) ventanaVideo.showingProperty().removeListener(visibilidadFx);
        ventanaVideo = null;
        if (lienzoVideo != null) {
            lienzoVideo.vista.setMediaPlayer(null);
            lienzoVideo = null;
        }
        if (reproductor != null) {
            reproductor.setOnReady(null);
            reproductor.setOnEndOfMedia(null);
            reproductor.setOnError(null);
            reproductor.setOnHalted(null);
            reproductor.getMedia().setOnError(null);
            reproductor.dispose();
            reproductor = null;
        }
        if (panelFx != null) panelFx.setScene(null);
        escenaVideo = null;
    }

    @Override public void close() {
        if (cerrado) return;
        cerrado = true;
        espera.stop();
        refresco.stop();
        ejecutarFx(this::liberarFx);
    }

    /** El tamaño natural del MP4 no modifica el tamaño del contenedor Swing. */
    private static final class LienzoVideo extends Pane {
        final MediaView vista;

        LienzoVideo(MediaPlayer player, double ancho, double alto) {
            setMinSize(0, 0);
            setPrefSize(ancho, alto);
            vista = new MediaView(player);
            vista.setPreserveRatio(true);
            vista.setManaged(false);
            vista.layoutBoundsProperty().addListener((o, antes, ahora) -> requestLayout());
            getChildren().add(vista);
            Rectangle recorte = new Rectangle();
            recorte.widthProperty().bind(widthProperty());
            recorte.heightProperty().bind(heightProperty());
            setClip(recorte);
            if (player != null) {
                player.getMedia().widthProperty().addListener((o, a, b) -> requestLayout());
                player.getMedia().heightProperty().addListener((o, a, b) -> requestLayout());
            }
        }

        @Override protected void layoutChildren() {
            vista.setFitWidth(Math.max(1, getWidth()));
            vista.setFitHeight(Math.max(1, getHeight()));
            Bounds imagen = vista.getLayoutBounds();
            vista.relocate((getWidth() - imagen.getWidth()) / 2,
                    (getHeight() - imagen.getHeight()) / 2);
        }
    }

    static void cerrarRuntime() {
        if (runtimeIniciado) Platform.exit();
    }
}
