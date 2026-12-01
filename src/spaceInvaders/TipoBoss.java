package fcc.spaceinvaders;

import java.nio.file.Path;

/** Reúne los datos de cada comandante y el video que corresponde a su derrota. */
enum TipoBoss {
    RASPUTIN("Rasputin", 10, 1000, Path.of("videos", "victoria.mp4"));

    private final String nombre;
    private final int resistenciaMaxima;
    private final int puntos;
    private final Path video;

    TipoBoss(String nombre, int resistenciaMaxima, int puntos, Path video) {
        this.nombre = nombre;
        this.resistenciaMaxima = resistenciaMaxima;
        this.puntos = puntos;
        this.video = video;
    }

    String nombre() { return nombre; }
    int resistenciaMaxima() { return resistenciaMaxima; }
    int puntos() { return puntos; }
    Path video() { return video; }
    String mensajeVictoria() { return "Has derrotado a " + nombre; }
}
