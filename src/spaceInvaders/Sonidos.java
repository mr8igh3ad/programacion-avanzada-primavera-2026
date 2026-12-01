package fcc.spaceinvaders;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;

/** Precarga los WAV y reproduce sus efectos fuera del hilo de Swing. */
public final class Sonidos implements AutoCloseable {
    private static final long MAX_RETRASO_NANOS = 150_000_000L;
    private static final AudioFormat FORMATO = BancoSonidos.FORMATO;

    // Esta separación permite comprobar el juego sin abrir altavoces en las pruebas.
    interface Canal {
        void reproducir(boolean continuo);
        void detener();
        void cerrar();
    }

    interface FabricaCanales {
        Canal crear(String nombre, AudioFormat formato, byte[] pcm) throws Exception;
    }

    private final ArrayBlockingQueue<Runnable> pendientes = new ArrayBlockingQueue<>(32);
    private final AtomicLong generacion = new AtomicLong();
    private final ArrayList<Canal> canales = new ArrayList<>();
    private final Thread hilo;
    private volatile boolean jugando;
    private volatile boolean naveMoviendose;
    private volatile boolean silenciado;
    private volatile boolean cerrado;
    private volatile boolean listo;
    private volatile boolean disponible;

    // Estos campos se utilizan exclusivamente en el hilo de audio.
    private Canal[] disparos;
    private Canal[] explosiones;
    private Canal[] pasosAlien;
    private Canal motor;
    private int siguienteDisparo;
    private int siguienteExplosion;
    private int siguientePaso;
    private boolean motorActivo;
    private long ultimaGeneracion = -1;

    public Sonidos() {
        this(Boolean.getBoolean("spaceinvaders.sinAudio") ? null : Sonidos::crearCanalReal,
                new BancoSonidos());
    }

    Sonidos(FabricaCanales fabrica) {
        this(fabrica, new BancoSonidos());
    }

    Sonidos(FabricaCanales fabrica, BancoSonidos banco) {
        if (fabrica == null) {
            listo = true;
            hilo = null;
            return;
        }
        hilo = new Thread(() -> ejecutarAudio(fabrica, banco), "space-invaders-audio");
        hilo.setDaemon(true);
        hilo.start();
    }

    public String estadoSonido() {
        if (cerrado) {
            return "apagado";
        }
        if (silenciado) {
            return "silenciado";
        }
        if (!listo) {
            return "cargando";
        }
        return disponible ? "activado" : "no disponible";
    }

    public boolean estaSilenciado() {
        return silenciado;
    }

    public void alternarSilencio() {
        silenciado = !silenciado;
        generacion.incrementAndGet();
        despertar();
    }

    public void reanudar() {
        jugando = true;
        generacion.incrementAndGet();
        despertar();
    }

    public void pausar() {
        jugando = false;
        naveMoviendose = false;
        generacion.incrementAndGet();
        despertar();
    }

    public void reiniciar() {
        jugando = true;
        detenerEfectos();
    }

    public void detenerEfectos() {
        naveMoviendose = false;
        generacion.incrementAndGet();
        despertar();
    }

    public void movimientoNave(boolean moviendose) {
        if (naveMoviendose != moviendose) {
            naveMoviendose = moviendose;
            despertar();
        }
    }

    public void disparo() {
        efecto(() -> {
            disparos[siguienteDisparo].reproducir(false);
            siguienteDisparo = (siguienteDisparo + 1) % disparos.length;
        });
    }

    public void explosion() {
        efecto(() -> {
            explosiones[siguienteExplosion].reproducir(false);
            siguienteExplosion = (siguienteExplosion + 1) % explosiones.length;
        });
    }

    public void pasoAlien() {
        efecto(() -> {
            pasosAlien[siguientePaso].reproducir(false);
            siguientePaso = (siguientePaso + 1) % pasosAlien.length;
        });
    }

    private void efecto(Runnable reproduccion) {
        if (cerrado || silenciado || !jugando) {
            return;
        }
        long version = generacion.get();
        long instante = System.nanoTime();
        enviar(() -> {
            if (disponible && !cerrado && jugando && !silenciado
                    && version == generacion.get()
                    && System.nanoTime() - instante <= MAX_RETRASO_NANOS) {
                reproduccion.run();
            }
        });
    }

    private void despertar() {
        enviar(() -> { });
    }

    private void enviar(Runnable tarea) {
        if (!cerrado && hilo != null && hilo.isAlive()) {
            // Descartar un evento excesivo evita bloquear el juego o acumular retraso.
            pendientes.offer(tarea);
        }
    }

    private void ejecutarAudio(FabricaCanales fabrica, BancoSonidos banco) {
        try {
            Map<String, byte[]> muestras = banco.cargar();
            disparos = crearGrupo(fabrica, "disparo", 4, muestras.get("disparo.wav"));
            explosiones = crearGrupo(fabrica, "explosion", 3, muestras.get("explosion.wav"));
            pasosAlien = new Canal[4];
            for (int i = 0; i < pasosAlien.length; i++) {
                pasosAlien[i] = abrir(fabrica, "alien-" + i,
                        muestras.get("alien_" + (i + 1) + ".wav"));
            }
            motor = abrir(fabrica, "motor-nave", muestras.get("motor_nave.wav"));
            disponible = true;
            listo = true;

            while (!cerrado) {
                Runnable tarea = pendientes.poll(50, TimeUnit.MILLISECONDS);
                aplicarEstado();
                if (tarea != null) {
                    tarea.run();
                }
            }
        } catch (InterruptedException interrupcion) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError error) {
            if (!cerrado) {
                System.err.println("Audio no disponible ("
                        + error.getClass().getSimpleName() + "): "
                        + error.getMessage() + ". El juego continúa.");
            }
        } finally {
            disponible = false;
            listo = true;
            cerrarCanales();
        }
    }

    private Canal[] crearGrupo(FabricaCanales fabrica, String nombre,
            int cantidad, byte[] pcm) throws Exception {
        Canal[] grupo = new Canal[cantidad];
        for (int i = 0; i < cantidad; i++) {
            grupo[i] = abrir(fabrica, nombre + "-" + i, pcm);
        }
        return grupo;
    }

    private Canal abrir(FabricaCanales fabrica, String nombre, byte[] pcm) throws Exception {
        if (cerrado || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
        Canal canal = fabrica.crear(nombre, FORMATO, pcm);
        canales.add(canal);
        return canal;
    }

    private void aplicarEstado() {
        long version = generacion.get();
        if (version != ultimaGeneracion) {
            detenerTodos();
            ultimaGeneracion = version;
        }
        boolean motorDeseado = !cerrado && jugando && !silenciado && naveMoviendose;
        if (motor != null && motorDeseado != motorActivo) {
            if (motorDeseado) {
                motor.reproducir(true);
            } else {
                motor.detener();
            }
            motorActivo = motorDeseado;
        }
    }

    private void detenerTodos() {
        for (Canal canal : canales) {
            canal.detener();
        }
        motorActivo = false;
    }

    private void cerrarCanales() {
        for (Canal canal : canales) {
            try {
                canal.cerrar();
            } catch (RuntimeException ignorada) {
                // Continuar cerrando los demás canales.
            }
        }
        canales.clear();
        motorActivo = false;
        pendientes.clear();
    }

    @Override
    public void close() {
        if (!cerrado) {
            cerrado = true;
            jugando = false;
            naveMoviendose = false;
            generacion.incrementAndGet();
            if (hilo != null) {
                hilo.interrupt();
            }
        }
    }

    private static Canal crearCanalReal(String nombre, AudioFormat formato, byte[] pcm)
            throws Exception {
        Clip clip = AudioSystem.getClip();
        try {
            clip.open(formato, pcm, 0, pcm.length);
            return new Canal() {
                @Override
                public void reproducir(boolean continuo) {
                    clip.stop();
                    clip.setFramePosition(0);
                    if (continuo) {
                        clip.loop(Clip.LOOP_CONTINUOUSLY);
                    } else {
                        clip.start();
                    }
                }

                @Override
                public void detener() {
                    clip.stop();
                }

                @Override
                public void cerrar() {
                    clip.stop();
                    clip.close();
                }
            };
        } catch (Exception | LinkageError error) {
            clip.close();
            throw error;
        }
    }

}
