package fcc.spaceinvaders;

import java.awt.*;

/** Nave comandante: conserva su resistencia hasta comenzar otra partida. */
final class Boss {
    static final int ANCHO = 112;
    static final int ALTO = 38;
    private final int anchoTablero;
    private final TipoBoss tipo;
    private int x;
    private int y;
    private int velocidad;
    private int resistencia;
    private int destello;
    private int fotograma;

    Boss(int anchoTablero) {
        this(anchoTablero, TipoBoss.RASPUTIN);
    }

    Boss(int anchoTablero, TipoBoss tipo) {
        this.anchoTablero = anchoTablero;
        this.tipo = java.util.Objects.requireNonNull(tipo);
        reiniciar();
    }

    void reiniciar() {
        resistencia = tipo.resistenciaMaxima();
        recolocar();
    }

    void recolocar() {
        x = (anchoTablero - ANCHO) / 2;
        y = 52;
        velocidad = 2;
        destello = 0;
        fotograma = 0;
    }

    void actualizar() {
        if (!estaVivo()) return;
        x += velocidad;
        if (x <= 8 || x + ANCHO >= anchoTablero - 8) {
            x = Math.max(8, Math.min(x, anchoTablero - ANCHO - 8));
            velocidad = -velocidad;
        }
        fotograma = (fotograma + 1) % 120;
        y = 52 + (int) Math.round(3 * Math.sin(fotograma * Math.PI / 60));
        if (destello > 0) destello--;
    }

    boolean recibeImpacto(Rectangle disparo) {
        if (!estaVivo() || !limites().intersects(disparo)) return false;
        resistencia--;
        destello = 7;
        return true;
    }

    TipoBoss tipo() { return tipo; }
    String textoResistencia() {
        return tipo.nombre() + " " + resistencia + "/" + tipo.resistenciaMaxima();
    }
    boolean estaVivo() { return resistencia > 0; }
    int resistencia() { return resistencia; }
    Rectangle limites() { return new Rectangle(x, y, ANCHO, ALTO); }

    void dibujar(Graphics2D original) {
        if (!estaVivo()) return;
        Graphics2D g = (Graphics2D) original.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(new Font("Arial", Font.BOLD, 10));
            g.setColor(new Color(255, 210, 110));
            String texto = textoResistencia();
            g.drawString(texto, x + (ANCHO - g.getFontMetrics().stringWidth(texto)) / 2, y - 11);
            g.setColor(new Color(65, 40, 50));
            g.fillRoundRect(x, y - 7, ANCHO, 4, 4, 4);
            g.setColor(new Color(255, 110, 95));
            g.fillRoundRect(x, y - 7, ANCHO * resistencia / tipo.resistenciaMaxima(), 4, 4, 4);
            g.setColor(destello > 0 ? Color.WHITE : new Color(100, 205, 235));
            g.fillArc(x + 32, y, 48, 36, 0, 180);
            g.setPaint(new GradientPaint(x, y + 14, new Color(210, 125, 235),
                    x, y + ALTO, new Color(90, 40, 130)));
            g.fillOval(x, y + 12, ANCHO, 24);
            g.setColor(destello > 0 ? Color.WHITE : new Color(255, 190, 100));
            g.setStroke(new BasicStroke(2));
            g.drawOval(x + 1, y + 13, ANCHO - 2, 22);
            for (int i = 0; i < 5; i++) {
                g.setColor((fotograma / 10 + i) % 2 == 0
                        ? new Color(255, 235, 160) : new Color(185, 100, 75));
                g.fillOval(x + 17 + i * 18, y + 24, 6, 5);
            }
        } finally { g.dispose(); }
    }

    void dibujarExplosion(Graphics2D original, int restante, int duracion) {
        Graphics2D g = (Graphics2D) original.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double avance = 1.0 - restante / (double) duracion;
            int cx = x + ANCHO / 2;
            int cy = y + ALTO / 2;
            int radio = 8 + (int) (70 * avance);
            g.setColor(new Color(255, 160, 55, Math.max(0, (int) (210 * (1 - avance)))));
            g.setStroke(new BasicStroke(4));
            g.drawOval(cx - radio, cy - radio, radio * 2, radio * 2);
            for (int i = 0; i < 12; i++) {
                double angulo = i * Math.PI / 6;
                int px = cx + (int) (radio * Math.cos(angulo));
                int py = cy + (int) (radio * Math.sin(angulo));
                g.fillOval(px - 3, py - 3, 6, 6);
            }
        } finally { g.dispose(); }
    }
}
