package fcc.spaceinvaders;

import java.io.BufferedInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Lee todos los WAV una vez, antes de abrir los canales de reproducción. */
public final class BancoSonidos {
    static final AudioFormat FORMATO = new AudioFormat(44100, 16, 1, true, false);
    static final List<String> ARCHIVOS = List.of(
            "disparo.wav", "explosion.wav", "motor_nave.wav",
            "alien_1.wav", "alien_2.wav", "alien_3.wav", "alien_4.wav");
    private static final String RECURSOS = "fcc/spaceinvaders/sonidos/";
    private static final int MAX_BYTES_PCM = 44100 * 2 * 30;

    private final Path carpetaExterna;
    private final ClassLoader recursos;

    public BancoSonidos() {
        this(Path.of(System.getProperty("spaceinvaders.sonidos", "sonidos")));
    }

    BancoSonidos(Path carpetaExterna) {
        this(carpetaExterna, BancoSonidos.class.getClassLoader());
    }

    BancoSonidos(Path carpetaExterna, ClassLoader recursos) {
        this.carpetaExterna = carpetaExterna.toAbsolutePath().normalize();
        this.recursos = Objects.requireNonNull(recursos);
    }

    public Map<String, byte[]> cargar() throws IOException, UnsupportedAudioFileException {
        Map<String, byte[]> muestras = new LinkedHashMap<>();
        for (String nombre : ARCHIVOS) {
            muestras.put(nombre, cargarUno(nombre));
        }
        return Map.copyOf(muestras);
    }

    private byte[] cargarUno(String nombre) throws IOException, UnsupportedAudioFileException {
        Path archivo = carpetaExterna.resolve(nombre);
        if (Files.exists(archivo)) {
            try (InputStream entrada = Files.newInputStream(archivo)) {
                return decodificar(entrada);
            } catch (IOException | UnsupportedAudioFileException
                    | IllegalArgumentException | SecurityException error) {
                System.err.println("No se pudo cargar " + nombre + ": "
                        + error.getMessage() + ". Se usa el WAV de respaldo.");
            }
        }

        InputStream incluido = recursos.getResourceAsStream(RECURSOS + nombre);
        if (incluido == null) {
            throw new FileNotFoundException("Falta el recurso de audio: " + RECURSOS + nombre);
        }
        try (InputStream entrada = incluido) {
            return decodificar(entrada);
        }
    }

    private static byte[] decodificar(InputStream archivo)
            throws IOException, UnsupportedAudioFileException {
        try (BufferedInputStream entrada = new BufferedInputStream(archivo);
                AudioInputStream original = AudioSystem.getAudioInputStream(entrada)) {
            if (original.getFormat().matches(FORMATO)) {
                return leerPcm(original);
            }
            if (!AudioSystem.isConversionSupported(FORMATO, original.getFormat())) {
                throw new UnsupportedAudioFileException(
                        "Formato WAV no convertible: " + original.getFormat());
            }
            try (AudioInputStream convertido = AudioSystem.getAudioInputStream(FORMATO, original)) {
                return leerPcm(convertido);
            }
        }
    }

    private static byte[] leerPcm(AudioInputStream entrada) throws IOException {
        byte[] pcm = entrada.readNBytes(MAX_BYTES_PCM + FORMATO.getFrameSize());
        if (pcm.length == 0) {
            throw new IOException("El WAV no contiene muestras de audio");
        }
        if (pcm.length > MAX_BYTES_PCM) {
            throw new IOException("El WAV supera los 30 segundos admitidos por efecto");
        }
        if (pcm.length % FORMATO.getFrameSize() != 0) {
            throw new IOException("El WAV contiene una muestra incompleta");
        }
        return pcm;
    }
}
