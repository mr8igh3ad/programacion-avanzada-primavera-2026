package fcc.spaceinvaders;

import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.Random;
import java.util.function.IntConsumer;
import javax.swing.*;

public class SpaceInvaders extends JPanel implements ActionListener, KeyListener {
    
    private enum EstadoJuego {
    MENU,
    JUGANDO,
    PAUSA,
    GAME_OVER,
    VICTORIA
    }
    
    //board
    int tileSize = 32;
    int rows = 16;
    int columns = 16;

    int boardWidth = tileSize * columns; // 32 * 16
    int boardHeight = tileSize * rows; // 32 * 16

    Image shipImg;
    Image alienImg;
    Image alienCyanImg;
    Image alienMagentaImg;
    Image alienYellowImg;
    ArrayList<Image> alienImgArray;

    class Block {
        int x;
        int y;
        int width;
        int height;
        Image img;
        boolean alive = true; //used for aliens
        boolean used = false; //used for bullets
        ArrayList<Point> rastro = new ArrayList<Point>(); // Posiciones visuales anteriores
        int edadVisual = 0;
        double faseVisual = 0;
        
        Block(int x, int y, int width, int height, Image img) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.img = img;
        }
    }

    //ship
    int shipWidth = tileSize*2;
    int shipHeight = tileSize;
    int shipX = tileSize * columns/2 - tileSize;
    int shipY = tileSize * rows - tileSize*2;
    int shipVelocityX = 4; // Píxeles por actualización mientras se mantiene la flecha
    Block ship;
    private boolean izquierdaPresionada = false;
    private boolean derechaPresionada = false;

    //aliens
    ArrayList<Block> alienArray;
    int alienWidth = tileSize*2;
    int alienHeight = tileSize;
    int alienX = tileSize;
    int alienY = 120; // Espacio para el boss y su barra de resistencia

    int alienRows = 2;
    int alienColumns = 3;
    int alienCount = 0; //number of aliens to defeat
    int alienVelocityX = 1; //alien moving speed
    private int descensoPendiente = 0;
    private final int velocidadDescenso = 2; // Píxeles por actualización

    //bullets
    ArrayList<Block> bulletArray;
    int bulletWidth = tileSize/8;
    int bulletHeight = tileSize/2;
    int bulletVelocityY = -10; //bullet moving speed

    Timer gameLoop;
    private EstadoJuego estado = EstadoJuego.MENU;
    int score = 0;
    int vidas = 3;
    int nivel = 1;
    private final Sonidos sonidos;
    private final Boss boss;
    private IntConsumer alGanar = puntos -> { };
    private static final int DURACION_EXPLOSION_BOSS = 45;
    private int fotogramasVictoria;
    private boolean victoriaNotificada;
    private int fotogramasSonidoAlien = 0;

    // Los efectos se actualizan con el juego y se congelan durante la pausa
    private int fotogramaEfectos = 0;
    private int destelloDisparo = 0;
    private static final int DURACION_DESTELLO = 6;
    private static final int MAX_RASTRO_ALIEN = 4;
    private static final float FACTOR_EFECTOS = 1f / 3f;
    private static final Color COLOR_LASER = new Color(80, 220, 255);
    private static final Color COLOR_ALIEN_BLANCO = new Color(185, 230, 255);

    SpaceInvaders() {
        this(new Sonidos());
    }

    SpaceInvaders(Sonidos sonidos) {
        this(sonidos, TipoBoss.RASPUTIN);
    }

    SpaceInvaders(Sonidos sonidos, TipoBoss tipoBoss) {
        this.sonidos = sonidos;
        boss = new Boss(boardWidth, tipoBoss);
        setPreferredSize(new Dimension(boardWidth, boardHeight));
        setBackground(Color.black);
        setFocusable(true);
        addKeyListener(this);
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                limpiarTeclas();
                if (estado == EstadoJuego.JUGANDO) {
                    estado = EstadoJuego.PAUSA;
                    sonidos.pausar();
                }
                repaint();
            }
        });

        //load images
        //shipImg = new ImageIcon(getClass().getResource("./ship.png")).getImage();
        //alienImg = new ImageIcon(getClass().getResource("./alien.png")).getImage();
        //alienCyanImg = new ImageIcon(getClass().getResource("./alien-cyan.png")).getImage();
        //alienMagentaImg = new ImageIcon(getClass().getResource("./alien-magenta.png")).getImage();
        //alienYellowImg = new ImageIcon(getClass().getResource("./alien-yellow.png")).getImage();
        
        shipImg = new ImageIcon(getClass().getResource("/fcc/spaceinvaders/ship.png")).getImage();
        alienImg = new ImageIcon(getClass().getResource("/fcc/spaceinvaders/alien.png")).getImage();
        alienCyanImg = new ImageIcon(getClass().getResource("/fcc/spaceinvaders/alien-cyan.png")).getImage();
        alienMagentaImg = new ImageIcon(getClass().getResource("/fcc/spaceinvaders/alien-magenta.png")).getImage();
        alienYellowImg = new ImageIcon(getClass().getResource("/fcc/spaceinvaders/alien-yellow.png")).getImage();

        
        
        alienImgArray = new ArrayList<Image>();
        alienImgArray.add(alienImg);
        alienImgArray.add(alienCyanImg);
        alienImgArray.add(alienMagentaImg);
        alienImgArray.add(alienYellowImg);

        ship = new Block(shipX, shipY, shipWidth, shipHeight, shipImg);
        alienArray = new ArrayList<Block>();
        bulletArray = new ArrayList<Block>();

        //game timer
        gameLoop = new Timer(1000/60, this); //1000/60 = 16.6
        createAliens();
        gameLoop.start();
    }

    public void paintComponent(Graphics g) {
        super.paintComponent(g);
        draw(g);
    }

    public void draw(Graphics g) {
        if (estado == EstadoJuego.MENU) {
            dibujarMenu(g);
            return;
        }
        
        //ship
        g.drawImage(ship.img, ship.x, ship.y, ship.width, ship.height, null);

        Graphics2D efectos = (Graphics2D) g.create();
        try {
            efectos.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            efectos.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

            for (Block alien : alienArray) {
                if (alien.alive) {
                    dibujarAlienConEfectos(efectos, alien);
                }
            }
            boss.dibujar(efectos);
            if (estado == EstadoJuego.VICTORIA && fotogramasVictoria > 0) {
                boss.dibujarExplosion(efectos, fotogramasVictoria, DURACION_EXPLOSION_BOSS);
            }
            for (Block bullet : bulletArray) {
                if (!bullet.used) {
                    dibujarLaser(efectos, bullet);
                }
            }
            dibujarDestelloDisparo(efectos);
        } finally {
            efectos.dispose();
        }

        //score
        g.setColor(Color.white);
        g.setFont(new Font("Arial", Font.PLAIN, 20));
        g.drawString("Puntos: " + score, 10, 24);
        
        String textoNivel = "Nivel: " + nivel;
    int nivelX = (boardWidth - g.getFontMetrics().stringWidth(textoNivel)) / 2;
    g.drawString(textoNivel, nivelX, 24);

        // Mostrar las vidas alineadas a la derecha
        String textoVidas = "Vidas: " + vidas;
        int vidasX = boardWidth - g.getFontMetrics().stringWidth(textoVidas) - 10;
        g.drawString(textoVidas, vidasX, 24);

        g.setFont(new Font("Arial", Font.PLAIN, 12));
        g.setColor(Color.LIGHT_GRAY);
        g.drawString("M: sonido " + sonidos.estadoSonido(), 10, boardHeight - 10);
        g.setColor(Color.WHITE);

        if (estado == EstadoJuego.VICTORIA) {
            dibujarTextoCentrado(g, "¡VICTORIA!", 250, 36);
            dibujarTextoCentrado(g, boss.tipo().mensajeVictoria(), 290, 18);
        }

        if (estado == EstadoJuego.PAUSA) {
            dibujarTextoCentrado(g, "PAUSA", 250, 36);
            dibujarTextoCentrado(g, "Presiona P para continuar", 290, 18);
           }

        if (estado == EstadoJuego.GAME_OVER) {
            dibujarTextoCentrado(g, "GAME OVER", 250, 36);
            dibujarTextoCentrado(g, "Presiona ENTER para reiniciar", 290, 18);
        }
    }

    private Color colorAlien(Block alien) {
        if (alien.img == alienCyanImg) {
            return COLOR_LASER;
        }
        if (alien.img == alienMagentaImg) {
            return Color.MAGENTA;
        }
        if (alien.img == alienYellowImg) {
            return Color.YELLOW;
        }
        return COLOR_ALIEN_BLANCO;
    }

    private void dibujarAlienConEfectos(Graphics2D g, Block alien) {
        // Copias transparentes de posiciones reales; las colisiones usan alien.x/y
        for (int i = 0; i < alien.rastro.size(); i++) {
            Point posicion = alien.rastro.get(i);
            float opacidad = 0.035f * (i + 1) * FACTOR_EFECTOS;
            int xRastro = Math.round(alien.x + (posicion.x - alien.x) * FACTOR_EFECTOS);
            int yRastro = Math.round(alien.y + (posicion.y - alien.y) * FACTOR_EFECTOS);
            g.setComposite(AlphaComposite.SrcOver.derive(opacidad));
            g.drawImage(alien.img, xRastro, yRastro,
                    alien.width, alien.height, null);
        }
        g.setComposite(AlphaComposite.SrcOver);

        float pulso = (float) (0.5 + 0.5 * Math.sin(
                fotogramaEfectos * Math.PI / 60.0 + alien.faseVisual));
        Color color = colorAlien(alien);
        float radio = alien.width / 2f + 14f + 6f * pulso;
        Graphics2D halo = (Graphics2D) g.create();
        try {
            halo.setComposite(AlphaComposite.SrcOver.derive(FACTOR_EFECTOS));
            halo.translate(alien.x + alien.width / 2.0, alien.y + alien.height / 2.0);
            halo.scale(1.0, 0.65);
            halo.setPaint(new RadialGradientPaint(0f, 0f, radio,
                    new float[]{0f, 0.6f, 1f},
                    new Color[]{
                        new Color(color.getRed(), color.getGreen(), color.getBlue(),
                                140 + (int) (100 * pulso)),
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), 120),
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), 0)
                    }));
            int alcance = (int) Math.ceil(radio);
            halo.fillOval(-alcance, -alcance, alcance * 2, alcance * 2);
        } finally {
            halo.dispose();
        }
        g.drawImage(alien.img, alien.x, alien.y, alien.width, alien.height, null);
    }

    private void dibujarLaser(Graphics2D g, Block bullet) {
        g.setComposite(AlphaComposite.SrcOver.derive(FACTOR_EFECTOS));
        int longitudEstela = Math.round(Math.min(80,
                bullet.edadVisual * Math.abs(bulletVelocityY)) * FACTOR_EFECTOS);
        int anchoEstela = Math.max(1, Math.round((bullet.width + 8) * FACTOR_EFECTOS));
        int xEstela = bullet.x + (bullet.width - anchoEstela) / 2;
        int inicioEstela = bullet.y + bullet.height;
        if (longitudEstela > 0) {
            g.setPaint(new GradientPaint(bullet.x, inicioEstela,
                    new Color(80, 220, 255, 240),
                    bullet.x, inicioEstela + longitudEstela,
                    new Color(80, 220, 255, 0)));
            g.fillRoundRect(xEstela, inicioEstela,
                    anchoEstela, longitudEstela, 4, 4);
        }
        g.setColor(new Color(80, 220, 255, 60));
        g.fillRoundRect(bullet.x - 5, bullet.y - 5,
                bullet.width + 10, bullet.height + 10, 12, 12);
        g.setColor(new Color(80, 220, 255, 180));
        g.fillRoundRect(bullet.x - 2, bullet.y - 2,
                bullet.width + 4, bullet.height + 4, 6, 6);
        // Mantener nítido el núcleo del proyectil
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(Color.WHITE);
        g.fillRoundRect(bullet.x, bullet.y, bullet.width, bullet.height, 3, 3);
    }

    private void dibujarDestelloDisparo(Graphics2D g) {
        if (destelloDisparo <= 0) {
            return;
        }
        g.setComposite(AlphaComposite.SrcOver.derive(FACTOR_EFECTOS));
        float intensidad = destelloDisparo / (float) DURACION_DESTELLO;
        int x = ship.x + shipWidth * 15 / 32 + bulletWidth / 2;
        int y = ship.y;
        int radio = 8 + Math.round(10 * intensidad);
        g.setPaint(new RadialGradientPaint((float) x, (float) y, (float) radio,
                new float[]{0f, 0.4f, 1f},
                new Color[]{
                    new Color(255, 255, 255, Math.round(240 * intensidad)),
                    new Color(80, 220, 255, Math.round(160 * intensidad)),
                    new Color(80, 220, 255, 0)
                }));
        g.fillOval(x - radio, y - radio, radio * 2, radio * 2);
        int punta = 3 + Math.round(6 * intensidad);
        g.setColor(new Color(225, 250, 255, Math.round(230 * intensidad)));
        g.fillPolygon(new int[]{x, x + 3, x + punta, x + 3,
                    x, x - 3, x - punta, x - 3},
                new int[]{y - punta, y - 3, y, y + 3,
                    y + punta, y + 3, y, y - 3}, 8);
        g.setComposite(AlphaComposite.SrcOver);
    }

    private void actualizarEfectos() {
        fotogramaEfectos = (fotogramaEfectos + 1) % 240;
        if (destelloDisparo > 0) {
            destelloDisparo--;
        }
        if (fotogramaEfectos % 3 == 0) {
            for (Block alien : alienArray) {
                if (alien.alive) {
                    alien.rastro.add(new Point(alien.x, alien.y));
                    if (alien.rastro.size() > MAX_RASTRO_ALIEN) {
                        alien.rastro.remove(0);
                    }
                }
            }
        }
        for (Block bullet : bulletArray) {
            if (!bullet.used) {
                bullet.edadVisual++;
            }
        }
    }

    private void dibujarMenu(Graphics g) {
        g.setColor(Color.WHITE);
        
        dibujarTextoCentrado(g, "Proyecto Final de Programación Avanzada", 90, 15);
        dibujarTextoCentrado(g, "SPACE INVADERS", 185, 36);
        dibujarTextoCentrado(g, "Presiona ENTER para jugar", 260, 20);
        dibujarTextoCentrado(g, "Flechas <-- y -->: para mover la nave | ESPACIO: para disparar", 310, 14);
        dibujarTextoCentrado(g, "P: pausar o continuar", 340, 14);
        dibujarTextoCentrado(g, "M: sonido " + sonidos.estadoSonido(), 370, 14);
        //dibujarTextoCentrado(g, "Derrota a " + boss.tipo().nombre() + " para liberar la galaxia", 405, 14);
        dibujarTextoCentrado(g, "Derrota a todos los Bosses para liberar la galaxia", 405, 14);
    }

    private void dibujarTextoCentrado(Graphics g, String texto, int y, int tamano) {
        g.setFont(new Font("Arial", Font.BOLD, tamano));

        FontMetrics medidas = g.getFontMetrics();
        int x = (boardWidth - medidas.stringWidth(texto)) / 2;

        g.drawString(texto, x, y);
    }
    
    private void limpiarTeclas() {
        izquierdaPresionada = false;
        derechaPresionada = false;
    }

    private void moverNave() {
        int direccion = 0;
        if (izquierdaPresionada) {
            direccion--;
        }
        if (derechaPresionada) {
            direccion++;
        }

        int xAnterior = ship.x;
        int nuevaX = ship.x + direccion * shipVelocityX;
        ship.x = Math.max(0, Math.min(nuevaX, boardWidth - ship.width));
        sonidos.movimientoNave(ship.x != xAnterior);
    }

    private boolean moverAliens() {
        int limiteIzquierdo = boardWidth;
        int limiteDerecho = 0;
        boolean hayAliensVivos = false;

        for (Block alien : alienArray) {
            if (alien.alive) {
                hayAliensVivos = true;
                limiteIzquierdo = Math.min(limiteIzquierdo, alien.x);
                limiteDerecho = Math.max(limiteDerecho, alien.x + alien.width);
            }
        }

        if (!hayAliensVivos) {
            return true;
        }

        if (descensoPendiente > 0) {
            // Repartir el descenso entre varias actualizaciones del temporizador
            int paso = Math.min(velocidadDescenso, descensoPendiente);
            for (Block alien : alienArray) {
                if (alien.alive) {
                    alien.y += paso;
                }
            }
            descensoPendiente -= paso;
        } else {
            int desplazamiento = alienVelocityX;

            // Resolver el giro una sola vez para toda la formación
            if (alienVelocityX > 0 && limiteDerecho + desplazamiento >= boardWidth) {
                desplazamiento = boardWidth - limiteDerecho;
                alienVelocityX = -Math.abs(alienVelocityX);
                descensoPendiente = alienHeight;
            } else if (alienVelocityX < 0 && limiteIzquierdo + desplazamiento <= 0) {
                desplazamiento = -limiteIzquierdo;
                alienVelocityX = Math.abs(alienVelocityX);
                descensoPendiente = alienHeight;
            }

            for (Block alien : alienArray) {
                if (alien.alive) {
                    alien.x += desplazamiento;
                }
            }
        }

        for (Block alien : alienArray) {
            if (alien.alive && alien.y >= ship.y) {
                perderVida();
                return false;
            }
        }
        return true;
    }

    public void move() {
        if (estado == EstadoJuego.VICTORIA) return;
        moverNave();
        boss.actualizar();
        if (!moverAliens()) {
            return;
        }
        //bullets
        for (int i = 0; i < bulletArray.size(); i++) {
            Block bullet = bulletArray.get(i);
            bullet.y += bulletVelocityY;

            //bullet collision with aliens
            for (int j = 0; j < alienArray.size(); j++) {
                Block alien = alienArray.get(j);
                if (!bullet.used && alien.alive && detectCollision(bullet, alien)) {
                    bullet.used = true;
                    alien.alive = false;
                    alienCount--;
                    score += 100;
                    sonidos.explosion();
                }
            }
            if (!bullet.used && boss.recibeImpacto(new Rectangle(
                    bullet.x, bullet.y, bullet.width, bullet.height))) {
                bullet.used = true;
                if (!boss.estaVivo()) {
                    score += boss.tipo().puntos();
                    iniciarVictoria();
                    return; // Evitar generar otra oleada tras el impacto final.
                }
            }
        }

        //clear bullets
        while (bulletArray.size() > 0 && (bulletArray.get(0).used || bulletArray.get(0).y < 0)) {
            bulletArray.remove(0); //removes the first element of the array
        }

        //next level
        if (alienCount == 0) {
            //increase the number of aliens in columns and rows by 1
            score += alienColumns * alienRows * 100; //bonus points :)
            nivel++;
            alienVelocityX = Math.min(nivel, 10)/2;
            alienColumns = Math.min(alienColumns + 1, columns/2 -2); //cap at 16/2 -2 = 6
            alienRows = Math.min(alienRows + 1, rows-6);  //cap at 16-6 = 10
            alienArray.clear();
            bulletArray.clear();
            createAliens();
        }
    }

    public void createAliens() {
        descensoPendiente = 0;
        fotogramaEfectos = 0;
        destelloDisparo = 0;
        fotogramasSonidoAlien = 0;
        Random random = new Random();
        for (int c = 0; c < alienColumns; c++) {
            for (int r = 0; r < alienRows; r++) {
                int randomImgIndex = random.nextInt(alienImgArray.size());
                Block alien = new Block(
                    alienX + c*alienWidth, 
                    alienY + r*alienHeight, 
                    alienWidth, 
                    alienHeight,
                    alienImgArray.get(randomImgIndex)
                );
                alien.faseVisual = c * 0.7 + r * 0.9;
                alienArray.add(alien);
            }
        }
        alienCount = alienArray.size();
    }
    

    public boolean detectCollision(Block a, Block b) {
        return  a.x < b.x + b.width &&  //a's top left corner doesn't reach b's top right corner
                a.x + a.width > b.x &&  //a's top right corner passes b's top left corner
                a.y < b.y + b.height && //a's top left corner doesn't reach b's bottom left corner
                a.y + a.height > b.y;   //a's bottom left corner passes b's top left corner
    }

    private void actualizarSonidoAliens() {
        if (alienCount <= 0) {
            return;
        }
        if (fotogramasSonidoAlien <= 0) {
            sonidos.pasoAlien();
            fotogramasSonidoAlien = Math.max(8, 26 - Math.abs(alienVelocityX) * 4);
        }
        fotogramasSonidoAlien--;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        if (estado == EstadoJuego.JUGANDO) {
            move();
            if (estado == EstadoJuego.JUGANDO) {
                actualizarEfectos();
                actualizarSonidoAliens();
            }
        } else if (estado == EstadoJuego.VICTORIA && !victoriaNotificada) {
            if (--fotogramasVictoria <= 0) {
                victoriaNotificada = true;
                sonidos.pausar();
                gameLoop.stop();
                alGanar.accept(score);
            }
        }

        repaint();
    }

    @Override
    public void keyPressed(KeyEvent e) {
        if (estado != EstadoJuego.JUGANDO) {
            return;
        }
        if (e.getKeyCode() == KeyEvent.VK_LEFT) {
            izquierdaPresionada = true;
        } else if (e.getKeyCode() == KeyEvent.VK_RIGHT) {
            derechaPresionada = true;
        }
    }

    @Override
    public void keyTyped(KeyEvent e) {}

    @Override
    public void keyReleased(KeyEvent e) {

        int tecla = e.getKeyCode();
        if (tecla == KeyEvent.VK_LEFT) {
            izquierdaPresionada = false;
        } else if (tecla == KeyEvent.VK_RIGHT) {
            derechaPresionada = false;
        }

        if (tecla == KeyEvent.VK_M) {
            alternarSonido();
            repaint();
            return;
        }

        if (estado == EstadoJuego.VICTORIA) return;

        // Iniciar la partida desde el menu
        if (estado == EstadoJuego.MENU) {
            if (tecla == KeyEvent.VK_ENTER) {
                reiniciarPartida();
            }
            repaint();
            return;
        }

        // Reiniciar despues de perder
        if (estado == EstadoJuego.GAME_OVER) {
            if (tecla == KeyEvent.VK_ENTER) {
                reiniciarPartida();
            }
            repaint();
            return;
        }

        // Alternar entre jugar y pausa
        if (tecla == KeyEvent.VK_P) {
            if (estado == EstadoJuego.JUGANDO) {
                estado = EstadoJuego.PAUSA;
            } else if (estado == EstadoJuego.PAUSA) {
                estado = EstadoJuego.JUGANDO;
            }
            limpiarTeclas();
            if (estado == EstadoJuego.PAUSA) {
                sonidos.pausar();
            } else {
                sonidos.reanudar();
            }
            repaint();
            return;
        }

        // Ignorar movimientos si no estamos jugando
        if (estado != EstadoJuego.JUGANDO) {
            return;
        }

        // Disparar al soltar ESPACIO; el movimiento se actualiza en move()
        if (tecla == KeyEvent.VK_SPACE) {
            Block bullet = new Block(
                    ship.x + shipWidth * 15 / 32,
                    ship.y,
                    bulletWidth,
                    bulletHeight,
                    null
            );
            bulletArray.add(bullet);
            destelloDisparo = DURACION_DESTELLO;
            sonidos.disparo();
        }

        repaint();     
    }
    
    private void perderVida() {
        limpiarTeclas();
        sonidos.detenerEfectos();
        destelloDisparo = 0;
        vidas--;
        if (vidas <= 0) {
            estado = EstadoJuego.GAME_OVER;
            sonidos.pausar();
            return;
        }

        boss.recolocar(); // Conservar el daño causado al boss al perder una vida.

        // Regresar la nave a su posición inicial
        ship.x = shipX;
        ship.y = shipY;

        // Limpiar los disparos
        bulletArray.clear();

        // Reiniciar los enemigos
        alienArray.clear();

        // Restaurar la dirección de avance
        alienVelocityX = Math.abs(alienVelocityX);

        createAliens();
    }
    
    
    public void cerrar() {
        gameLoop.stop();
        sonidos.close();
    }

    TipoBoss tipoBoss() {
        return boss.tipo();
    }

    void alGanar(IntConsumer accion) {
        alGanar = java.util.Objects.requireNonNull(accion);
    }

    private void iniciarVictoria() {
        estado = EstadoJuego.VICTORIA;
        limpiarTeclas();
        bulletArray.clear();
        destelloDisparo = 0;
        fotogramasVictoria = DURACION_EXPLOSION_BOSS;
        victoriaNotificada = false;
        sonidos.detenerEfectos();
        sonidos.explosion();
    }

    void alternarSonido() {
        sonidos.alternarSilencio();
    }

    boolean sonidoSilenciado() {
        return sonidos.estaSilenciado();
    }

    void volverAlMenu() {
        limpiarTeclas();
        sonidos.pausar();
        estado = EstadoJuego.MENU;
        bulletArray.clear();
        gameLoop.start();
        repaint();
    }

    void reiniciarPartida() {
        boolean venimosDeVictoria = estado == EstadoJuego.VICTORIA;
        limpiarTeclas();
        ship.x = shipX;
        ship.y = shipY;

        bulletArray.clear();
        alienArray.clear();

        boss.reiniciar();
        fotogramasVictoria = 0;
        victoriaNotificada = false;
        score = 0;
        vidas = 3;
        nivel = 1;
        alienColumns = 3;
        alienRows = 2;
        alienVelocityX = 1;

        createAliens();

        estado = EstadoJuego.JUGANDO;
        sonidos.reiniciar();
        if (venimosDeVictoria) gameLoop.start();
    }
}