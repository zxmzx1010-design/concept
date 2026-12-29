import com.roploop.app.core.BackgroundStyle;
import com.roploop.app.core.Brush;
import com.roploop.app.core.BrushKind;
import com.roploop.app.core.BrushLibrary;
import com.roploop.app.core.BrushPack;
import com.roploop.app.core.Camera;
import com.roploop.app.core.ColorMath;
import com.roploop.app.core.DxfExporter;
import com.roploop.app.core.PaperStyle;
import com.roploop.app.core.PdfExporter;
import com.roploop.app.core.PressureInk;
import com.roploop.app.core.PsdWriter;
import com.roploop.app.core.ShapeGuide;
import com.roploop.app.core.ShapeSnapper;
import com.roploop.app.core.Sketch;
import com.roploop.app.core.Stroke;
import com.roploop.app.core.StrokePathBuilder;
import com.roploop.app.core.StrokePoint;
import com.roploop.app.core.StrokeSmoother;
import com.roploop.app.core.StrokeTool;
import com.roploop.app.core.SvgExporter;
import com.roploop.app.core.SvgOptions;
import com.roploop.app.core.Symmetry;
import com.roploop.app.core.TextItem;
import com.roploop.app.core.Vec2;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Roploop JVM preview generator (Java2D).
 * Renders core-model showcases and real exporter artifacts into
 * app/build/previews/ so the design can be verified without a device.
 */
public class Preview {

    static final Camera CAMERA = new Camera(1f, 120f, 80f, 0f);
    static final Color INK = new Color(0x21, 0x21, 0x21);
    static final Color ACCENT = new Color(0x1E, 0x88, 0xE5);
    static final Color MUTED = new Color(0x75, 0x75, 0x75);
    static final Color PAPER = new Color(0xFD, 0xFB, 0xF4);

    public static void main(String[] args) throws Exception {
        File out = new File("app/build/previews");
        out.mkdirs();
        renderCanvas(new File(out, "canvas.png"));
        renderWheel(new File(out, "wheel.png"));
        renderBrushChart(new File(out, "brushes.png"));
        renderShapes(new File(out, "shapes.png"));
        renderAutoShapes(new File(out, "shapes_auto.png"));
        renderPapers(new File(out, "papers.png"));
        renderShowcase(new File(out, "artwork_demo.png"));
        writeExportSamples(out);
        System.out.println("PREVIEWS_DONE " + out.getAbsolutePath());
    }

    // ------------------------------------------------------------------
    // 1) Core showcase: pressure pen, smoothing, symmetry, highlighter
    // ------------------------------------------------------------------
    static void renderCanvas(File file) throws Exception {
        int w = 900;
        int h = 620;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);

        g.setColor(new Color(0xE3, 0xE3, 0xE3));
        float spacing = 64f;
        for (float gx = -256; gx < 2048; gx += spacing) {
            for (float gy = -256; gy < 2048; gy += spacing) {
                Vec2 sp = CAMERA.worldToScreen(gx, gy);
                if (sp.getX() >= 0 && sp.getX() <= w && sp.getY() >= 0 && sp.getY() <= h) {
                    g.fillOval((int) sp.getX() - 2, (int) sp.getY() - 2, 4, 4);
                }
            }
        }

        Stroke pen = new Stroke(StrokeTool.PEN, 0xFF1E88E5, 6f, new ArrayList<>(), "basics.pen", 1f);
        for (int i = 0; i <= 40; i++) {
            float t = i / 40f;
            float pressure = 0.3f + 0.7f * (float) Math.sin(t * Math.PI);
            pen.add(50f + t * 260f, 110f + (float) Math.sin(t * 2 * Math.PI) * 45f, pressure);
        }
        List<StrokePoint> smoothed = StrokeSmoother.INSTANCE.chaikin(pen.getPoints(), 2);
        pen.getPoints().clear();
        pen.getPoints().addAll(smoothed);

        Stroke red = new Stroke(StrokeTool.PEN, 0xFFB71C1C, 4f, new ArrayList<>(), "basics.pen", 1f);
        for (int i = 0; i <= 30; i++) {
            float t = i / 30f;
            red.add(420f + t * 220f, 260f + (float) Math.cos(t * 8f) * 55f, 1f);
        }

        Stroke hl = new Stroke(StrokeTool.HIGHLIGHTER, 0xFFFBC02D, 5f, new ArrayList<>(), "basics.pen", 1f);
        for (int i = 0; i <= 20; i++) {
            float t = i / 20f;
            hl.add(120f + t * 260f, 430f + (float) Math.sin(t * 3f) * 22f, 1f);
        }

        g.setColor(new Color(0xBB, 0xD9, 0xF9));
        g.setStroke(new BasicStroke(14f * CAMERA.getScale(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawSmooth(g, red);
        g.setColor(new Color(0xB7, 0x1C, 0x1C));
        g.setStroke(new BasicStroke(4f * CAMERA.getScale(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawSmooth(g, red);

        drawStroke(g, pen);
        drawStroke(g, hl);

        float axisX = 350f;
        for (Symmetry.Mode mode : Symmetry.INSTANCE.mirrorModes(Symmetry.Mode.VERTICAL)) {
            Stroke m = Symmetry.INSTANCE.mirroredStroke(pen, mode, axisX, 0f);
            if (m != null) drawStroke(g, m);
        }
        g.setColor(ACCENT);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                new float[] { 12f, 8f }, 0f));
        Vec2 a0 = CAMERA.worldToScreen(axisX, -120f);
        Vec2 a1 = CAMERA.worldToScreen(axisX, 720f);
        g.drawLine((int) a0.getX(), (int) a0.getY(), (int) a1.getX(), (int) a1.getY());

        g.dispose();
        ImageIO.write(img, "png", file);
    }

    // ------------------------------------------------------------------
    // 2) Color wheel math showcase
    // ------------------------------------------------------------------
    static void renderWheel(File file) throws Exception {
        int size = 460;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();

        float c = size / 2f;
        float r = size / 2f - 6f;
        for (int py = 0; py < size; py++) {
            for (int px = 0; px < size; px++) {
                float dx = px - c;
                float dy = py - c;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist <= r) {
                    float angle = (float) Math.toDegrees(Math.atan2(dy, dx));
                    if (angle < 0) angle += 360f;
                    float ratio = Math.min(1f, Math.max(0f, dist / r));
                    img.setRGB(px, py, ColorMath.INSTANCE.wheelColor(angle, ratio, 1f));
                }
            }
        }

        float pointerAngle = 210f;
        float pointerRatio = 0.8f;
        double rad = Math.toRadians(pointerAngle);
        float px = (float) (c + Math.cos(rad) * pointerRatio * r);
        float py = (float) (c + Math.sin(rad) * pointerRatio * r);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(6f));
        g.drawOval((int) px - 11, (int) py - 11, 22, 22);
        g.setColor(INK);
        g.fillOval((int) px - 8, (int) py - 8, 16, 16);

        g.dispose();
        ImageIO.write(img, "png", file);
    }

    // ------------------------------------------------------------------
    // 3) Full brush library chart: 14 packs, 182 brushes, 18 engines
    // ------------------------------------------------------------------
    static final int CHART_W = 1560;
    static final int CHART_CELLS = 5;
    static final int CHART_CELL_H = 64;
    static final int CHART_HEADER_H = 36;
    static final int CHART_MARGIN = 24;
    static final int CHART_TOP = 78;

    static void renderBrushChart(File file) throws Exception {
        List<BrushPack> packs = BrushLibrary.INSTANCE.getPacks();
        int contentH = 0;
        for (BrushPack p : packs) {
            contentH += CHART_HEADER_H + ((p.getBrushes().size() + CHART_CELLS - 1) / CHART_CELLS) * CHART_CELL_H + 10;
        }
        int h = CHART_TOP + contentH + 24;
        BufferedImage img = new BufferedImage(CHART_W, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(PAPER);
        g.fillRect(0, 0, CHART_W, h);

        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 26));
        g.drawString("Roploop 4.0 — Brush Library", CHART_MARGIN, 40);
        g.setColor(MUTED);
        g.setFont(new Font("SansSerif", Font.PLAIN, 14));
        g.drawString(packs.size() + " packs · " + BrushLibrary.INSTANCE.getBrushes().size()
                + " brushes · " + BrushKind.values().length + " procedural engines (Java2D approximation)", CHART_MARGIN, 62);

        int y = CHART_TOP;
        int cellW = (CHART_W - 2 * CHART_MARGIN) / CHART_CELLS;
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        FontMetrics fm = g.getFontMetrics();
        for (int pi = 0; pi < packs.size(); pi++) {
            BrushPack pack = packs.get(pi);
            g.setColor(new Color(0xEE, 0xF4, 0xFB));
            g.fill(new RoundRectangle2D.Float(CHART_MARGIN, y, CHART_W - 2 * CHART_MARGIN, CHART_HEADER_H - 4, 8, 8));
            g.setColor(ACCENT);
            g.fillRect(CHART_MARGIN, y, 4, CHART_HEADER_H - 4);
            g.setColor(INK);
            g.setFont(new Font("SansSerif", Font.BOLD, 15));
            g.drawString(pack.getName(), CHART_MARGIN + 14, y + 22);
            int nameW = g.getFontMetrics().stringWidth(pack.getName());
            g.setColor(MUTED);
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            String info = "  ·  " + pack.getBrushes().size() + " brushes"
                    + (pack.getDescription().isEmpty() ? "" : "  ·  " + pack.getDescription());
            int avail = CHART_W - CHART_MARGIN * 2 - 24 - nameW;
            g.drawString(clampText(g.getFontMetrics(), info, avail), CHART_MARGIN + 14 + nameW, y + 22);
            y += CHART_HEADER_H;

            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            fm = g.getFontMetrics();
            int col = 0;
            for (Brush b : pack.getBrushes()) {
                int x = CHART_MARGIN + col * cellW;
                drawBrushCell(g, b, x, y, cellW, CHART_CELL_H, fm);
                col++;
                if (col >= CHART_CELLS) {
                    col = 0;
                    y += CHART_CELL_H;
                }
            }
            if (col != 0) y += CHART_CELL_H;
            y += 10;
        }
        g.dispose();
        ImageIO.write(img, "png", file);
    }

    static void drawBrushCell(Graphics2D g, Brush b, int x, int y, int cw, int ch, FontMetrics fm) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(new Color(255, 255, 255, 190));
        g2.fill(new RoundRectangle2D.Float(x + 3, y + 2, cw - 6, ch - 4, 7, 7));
        g2.setColor(new Color(0x22, 0x88, 0x88, 0x88));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(new RoundRectangle2D.Float(x + 3, y + 2, cw - 6, ch - 4, 7, 7));

        drawBrushSample(g2, b, x + 16, y + 8, cw - 32, 34);

        g2.setColor(INK);
        g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
        String label = b.getName();
        if (b.getVariant() > 0 && b.getKind() != BrushKind.DOTTED) label = label + " #" + (b.getVariant() + 1);
        g2.drawString(clampText(fm, label, cw - 20), x + 10, y + ch - 8);
        g2.dispose();
    }

    static Color kindColor(BrushKind kind) {
        switch (kind) {
            case PEN: case CALLIGRAPHY: case WIRE: return new Color(0x1E, 0x4E, 0x8C);
            case PENCIL: case CHARCOAL: case GRAIN: return new Color(0x45, 0x4A, 0x50);
            case MARKER: case FILL: return new Color(0xE0, 0x6C, 0x14);
            case AIRBRUSH: case SPRAY: return new Color(0x7B, 0x4F, 0xC9);
            case WATERCOLOR: return new Color(0x1F, 0x9E, 0x9E);
            case SPATTER: case PASTEL: return new Color(0xC2, 0x18, 0x5B);
            case DOTTED: case HALFTONE: return new Color(0x3B, 0x8C, 0x3B);
            case CROSSHATCH: case PATTERN: return new Color(0x8D, 0x5B, 0x2B);
            case WALL: return new Color(0x45, 0x5A, 0x64);
            default: return INK;
        }
    }

    static double wx(double x, double w, double t) { return x + t * w; }

    static double wy(double cy, double h, double t) { return cy + Math.sin(t * Math.PI * 2.0) * h * 0.32; }

    static float clampF(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    /**
     * Approximate Java2D sample for each procedural brush engine. This is a
     * visualization of the brush data; the on-device renderer is StrokePainter.
     */
    static void drawBrushSample(Graphics2D g, Brush b, double x, double y, double w, double h) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setStroke(new BasicStroke(1f));
        Random rnd = new Random(b.getId().hashCode());
        Color base = kindColor(b.getKind());
        float wf = clampF(b.getWidthFactor(), 0.5f, 3.4f);
        float op = clampF(b.getOpacity(), 0f, 1f);
        double cy = y + h * 0.5;
        int N = 64;
        switch (b.getKind()) {
            case PEN: {
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (255 * op)));
                for (int i = 0; i < N; i++) {
                    double t0 = i / (double) N, t1 = (i + 1) / (double) N;
                    float wd = (float) Math.max(0.8, (0.9 + 2.6 * Math.sin(t0 * Math.PI)) * wf * 0.85);
                    g2.setStroke(new BasicStroke(wd, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawLine((int) wx(x, w, t0), (int) wy(cy, h, t0), (int) wx(x, w, t1), (int) wy(cy, h, t1));
                }
                break;
            }
            case PENCIL: case GRAIN: case CHARCOAL: {
                int passes = b.getKind() == BrushKind.PENCIL ? 3 : (b.getKind() == BrushKind.GRAIN ? 5 : 4);
                float baseW = b.getKind() == BrushKind.CHARCOAL ? 2.4f : (b.getKind() == BrushKind.GRAIN ? 1.9f : 1.15f);
                for (int p = 0; p < passes; p++) {
                    int a = (int) (255 * op * (0.35 + 0.25 * p % 0.6));
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.min(230, Math.max(40, a))));
                    g2.setStroke(new BasicStroke(baseW * wf * 0.75f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int i = 0; i < N; i++) {
                        double t0 = i / (double) N, t1 = (i + 1) / (double) N;
                        double j0 = rnd.nextGaussian() * 1.1, j1 = rnd.nextGaussian() * 1.1;
                        g2.drawLine((int) wx(x, w, t0), (int) (wy(cy, h, t0) + j0),
                                (int) wx(x, w, t1), (int) (wy(cy, h, t1) + j1));
                    }
                }
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 110));
                for (int i = 0; i < 60; i++) {
                    double px = x + rnd.nextDouble() * w;
                    double py = cy + rnd.nextGaussian() * h * 0.22;
                    g2.fillOval((int) px, (int) py, 1 + rnd.nextInt(2), 1 + rnd.nextInt(2));
                }
                break;
            }
            case MARKER: {
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (200 * op)));
                g2.setStroke(new BasicStroke((float) (6.5 * wf), BasicStroke.CAP_SQUARE, BasicStroke.JOIN_ROUND));
                drawWaveLine(g2, x, w, cy, h);
                break;
            }
            case AIRBRUSH: {
                for (int pass = 0; pass < 26; pass++) {
                    float spread = 15f * wf * (1f - pass / 30f);
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (9 * op + 6)));
                    g2.setStroke(new BasicStroke(Math.max(2f, spread * 0.4f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    double jitter = (rnd.nextDouble() - 0.5) * 5;
                    for (int i = 0; i < N; i += 2) {
                        double t0 = i / (double) N, t1 = Math.min(1, (i + 3) / (double) N);
                        g2.drawLine((int) wx(x, w, t0), (int) (wy(cy, h, t0) + jitter),
                                (int) wx(x, w, t1), (int) (wy(cy, h, t1) + jitter));
                    }
                }
                break;
            }
            case WATERCOLOR: {
                for (int pass = 0; pass < 6; pass++) {
                    int a = (int) (38 * op + 10);
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), a));
                    for (int i = 0; i < 26; i++) {
                        double t = i / 26.0;
                        double px = wx(x, w, t);
                        double py = wy(cy, h, t) + (rnd.nextDouble() - 0.5) * h * 0.3;
                        double r = (7 + rnd.nextDouble() * 9) * wf * 0.75;
                        g2.fill(new Ellipse2D.Double(px - r, py - r * 0.75, r * 2, r * 1.5));
                    }
                }
                break;
            }
            case SPRAY: {
                for (int i = 0; i < 340; i++) {
                    double t = rnd.nextDouble();
                    double px = wx(x, w, t) + rnd.nextGaussian() * 3;
                    double py = wy(cy, h, t) + rnd.nextGaussian() * h * 0.2 * Math.min(1.6, wf);
                    int size = 1 + rnd.nextInt(2);
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (140 * op) + 25));
                    g2.fillOval((int) px, (int) py, size, size);
                }
                break;
            }
            case SPATTER: {
                for (int i = 0; i < 90; i++) {
                    double t = rnd.nextDouble();
                    double px = wx(x, w, t) + rnd.nextGaussian() * 6;
                    double py = wy(cy, h, t) + rnd.nextGaussian() * h * 0.28;
                    double r = 0.6 + Math.abs(rnd.nextGaussian()) * 1.7;
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (170 * op) + 30));
                    g2.fill(new Ellipse2D.Double(px - r, py - r, r * 2, r * 2));
                }
                break;
            }
            case PASTEL: {
                for (int p = 0; p < 6; p++) {
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (85 * op)));
                    g2.setStroke(new BasicStroke((float) (3.6 * wf), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    double off = rnd.nextGaussian() * 2.4;
                    for (int i = 0; i < N; i += 2) {
                        double t0 = i / (double) N, t1 = Math.min(1, (i + 2) / (double) N);
                        double j = rnd.nextGaussian() * 1.2;
                        g2.drawLine((int) wx(x, w, t0), (int) (wy(cy, h, t0) + off + j),
                                (int) wx(x, w, t1), (int) (wy(cy, h, t1) + off + j));
                    }
                }
                break;
            }
            case CALLIGRAPHY: {
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (255 * op)));
                for (int i = 0; i < N; i++) {
                    double t0 = i / (double) N, t1 = (i + 1) / (double) N;
                    float wd = (float) (Math.max(0.9, 1.0 + 3.4 * Math.abs(Math.sin(t0 * Math.PI + 0.3 + b.getVariant() * 0.4))) * wf * 0.8);
                    g2.setStroke(new BasicStroke(wd, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawLine((int) wx(x, w, t0), (int) (wy(cy, h, t0) - wd * 0.25),
                            (int) wx(x, w, t1), (int) (wy(cy, h, t1) - wd * 0.25));
                }
                break;
            }
            case DOTTED: {
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (255 * op)));
                int dots = 15;
                for (int i = 0; i < dots; i++) {
                    double t = (i + 0.5) / dots;
                    double r = (1.6 + (i % 2) * 0.6) * wf;
                    g2.fill(new Ellipse2D.Double(wx(x, w, t) - r, wy(cy, h, t) - r, r * 2, r * 2));
                }
                break;
            }
            case WIRE: {
                g2.setColor(base);
                g2.setStroke(new BasicStroke(1.2f));
                for (int line = -1; line <= 1; line += 2) {
                    Path2D p = new Path2D.Double();
                    for (int i = 0; i <= N; i++) {
                        double t = i / (double) N;
                        double px = wx(x, w, t), py = wy(cy, h, t) + line * 2.2;
                        if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
                    }
                    g2.draw(p);
                }
                break;
            }
            case FILL: {
                Path2D p = new Path2D.Double();
                p.moveTo(x, cy);
                for (int i = 0; i <= N; i++) {
                    double t = i / (double) N;
                    p.lineTo(wx(x, w, t), wy(cy, h, t) - 5 * wf);
                }
                for (int i = N; i >= 0; i--) {
                    double t = i / (double) N;
                    p.lineTo(wx(x, w, t), wy(cy, h, t) + 5 * wf);
                }
                p.closePath();
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (150 * op) + 40));
                g2.fill(p);
                break;
            }
            case CROSSHATCH: {
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (190 * op) + 30));
                g2.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 34; i++) {
                    double t = (i + 0.5) / 34.0;
                    double px = wx(x, w, t), py = wy(cy, h, t);
                    double len = h * 0.3;
                    boolean dir = (i % 2 == 0);
                    g2.draw(new java.awt.geom.Line2D.Double(px - len * 0.55, py + (dir ? -len : len) * 0.6,
                            px + len * 0.55, py + (dir ? len : -len) * 0.6));
                }
                break;
            }
            case HALFTONE: {
                int cols = 22, rows = 4;
                for (int c = 0; c < cols; c++) {
                    for (int r = 0; r < rows; r++) {
                        double t = c / (double) (cols - 1);
                        double px = wx(x, w, t);
                        double py = wy(cy, h, t) + (r - 1.5) * h * 0.15;
                        double rad = (0.5 + 2.4 * Math.abs(Math.sin(t * Math.PI + (b.getVariant() % 5) * 0.5 + r * 0.4)));
                        g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (225 * op)));
                        g2.fill(new Ellipse2D.Double(px - rad, py - rad, rad * 2, rad * 2));
                    }
                }
                break;
            }
            case PATTERN: {
                int motifs = 7;
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (230 * op)));
                for (int i = 0; i < motifs; i++) {
                    double t = (i + 0.5) / motifs;
                    double px = wx(x, w, t), py = wy(cy, h, t);
                    double s = 4.2 + (i % 3) * 1.4;
                    g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    switch ((i + b.getVariant()) % 4) {
                        case 0: g2.draw(new Ellipse2D.Double(px - s, py - s, s * 2, s * 2)); break;
                        case 1:
                            g2.draw(new java.awt.geom.Rectangle2D.Double(px - s, py - s, s * 2, s * 2)); break;
                        case 2:
                            g2.drawLine((int) (px - s), (int) (py + s), (int) px, (int) (py - s));
                            g2.drawLine((int) px, (int) (py - s), (int) (px + s), (int) (py + s)); break;
                        default:
                            g2.draw(new java.awt.geom.Arc2D.Double(px - s, py - s, s * 2, s * 2, 30, 250, java.awt.geom.Arc2D.OPEN));
                    }
                    if (i < motifs - 1) {
                        double nx = wx(x, w, (i + 1.5) / motifs), ny = wy(cy, h, (i + 1.5) / motifs);
                        g2.draw(new java.awt.geom.Line2D.Double(px + s + 1, py, nx - s - 1, ny));
                    }
                }
                break;
            }
            case WALL: {
                int variant = b.getVariant();
                double top = cy - h * 0.3, bot = cy + h * 0.3;
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 60));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, top, w, bot - top));
                g2.setColor(base);
                g2.setStroke(new BasicStroke(1.1f));
                if (variant % 3 == 0) {
                    for (double px = x; px <= x + w; px += 13) g2.drawLine((int) px, (int) top, (int) px, (int) bot);
                } else if (variant % 3 == 1) {
                    for (double py = top; py <= bot; py += 6) g2.drawLine((int) x, (int) py, (int) (x + w), (int) py);
                } else {
                    for (int r = 0; r < 4; r++) {
                        double py = top + r * (bot - top) / 3.0;
                        g2.draw(new java.awt.geom.Line2D.Double(x, py, x + w, py));
                        double off = (r % 2 == 0) ? 0 : 12;
                        for (double px = x + off; px < x + w; px += 24)
                            g2.draw(new java.awt.geom.Line2D.Double(px, py, px, Math.min(bot, py + (bot - top) / 3.0)));
                    }
                }
                break;
            }
            default: {
                g2.setColor(base);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                drawWaveLine(g2, x, w, cy, h);
            }
        }
        g2.dispose();
    }

    static void drawWaveLine(Graphics2D g, double x, double w, double cy, double h) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i <= 40; i++) {
            double t = i / 40.0;
            double px = wx(x, w, t), py = wy(cy, h, t);
            if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        g.draw(p);
    }

    static String clampText(FontMetrics fm, String s, int maxW) {
        if (fm.stringWidth(s) <= maxW) return s;
        String cut = s;
        while (cut.length() > 1 && fm.stringWidth(cut + "…") > maxW) cut = cut.substring(0, cut.length() - 1);
        return cut + "…";
    }

    // ------------------------------------------------------------------
    // 4) Shape guides: raw wobbly input vs. snapped output (core data)
    // ------------------------------------------------------------------
    static List<StrokePoint> wobbleLine(Random r, double x0, double y0, double x1, double y1, int n, double jitter) {
        List<StrokePoint> pts = new ArrayList<>();
        double nx = -(y1 - y0), ny = (x1 - x0);
        double len = Math.max(1e-6, Math.hypot(nx, ny));
        nx /= len; ny /= len;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double bow = Math.sin(t * Math.PI) * jitter * Math.signum(r.nextGaussian() + 0.01);
            double j = (r.nextDouble() - 0.5) * jitter * 0.8 + bow;
            pts.add(new StrokePoint((float) (x0 + (x1 - x0) * t + nx * j), (float) (y0 + (y1 - y0) * t + ny * j), 0.8f));
        }
        return pts;
    }

    static List<StrokePoint> wobbleRect(Random r, double x, double y, double w, double h) {
        List<StrokePoint> pts = new ArrayList<>();
        corners(new double[][] { {x, y}, {x + w, y}, {x + w, y + h}, {x, y + h}, {x, y} }, r, pts, 12, 5.0);
        return pts;
    }

    static List<StrokePoint> wobbleEllipse(Random r, double cx, double cy, double rx, double ry) {
        List<StrokePoint> pts = new ArrayList<>();
        int n = 44;
        for (int i = 0; i <= n; i++) {
            double a = i / (double) n * Math.PI * 2;
            double k = 1 + (r.nextDouble() - 0.5) * 0.07;
            pts.add(new StrokePoint((float) (cx + Math.cos(a) * rx * k + (r.nextDouble() - 0.5) * 3),
                    (float) (cy + Math.sin(a) * ry * k + (r.nextDouble() - 0.5) * 3), 0.8f));
        }
        return pts;
    }

    static List<StrokePoint> wobbleArc(Random r, double cx, double cy, double rad, double startDeg, double sweepDeg) {
        List<StrokePoint> pts = new ArrayList<>();
        int n = 28;
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(startDeg + sweepDeg * i / (double) n);
            double k = 1 + (r.nextDouble() - 0.5) * 0.05;
            pts.add(new StrokePoint((float) (cx + Math.cos(a) * rad * k + (r.nextDouble() - 0.5) * 2.5),
                    (float) (cy + Math.sin(a) * rad * k + (r.nextDouble() - 0.5) * 2.5), 0.8f));
        }
        return pts;
    }

    static void corners(double[][] cs, Random r, List<StrokePoint> out, int perEdge, double jitter) {
        for (int i = 0; i < cs.length - 1; i++) {
            out.addAll(wobbleLine(r, cs[i][0], cs[i][1], cs[i + 1][0], cs[i + 1][1], perEdge, jitter));
        }
    }

    static void renderShapes(File file) throws Exception {
        int W = 1260, H = 800;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(PAPER);
        g.fillRect(0, 0, W, H);
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 24));
        g.drawString("Shape guides — wobbly input (gray) → snapped output (blue)", 24, 40);
        g.setColor(MUTED);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        g.drawString("Computed live by core ShapeSnapper.applyGuide(...) on synthetic hand-drawn strokes", 24, 62);

        ShapeGuide[] guides = { ShapeGuide.LINE, ShapeGuide.RECTANGLE, ShapeGuide.ELLIPSE, ShapeGuide.ARC, ShapeGuide.ANGLE };
        int cols = 3, panelW = 396, panelH = 320, gap = 18, x0 = 24, y0 = 86;
        for (int i = 0; i < guides.length; i++) {
            int cx = x0 + (i % cols) * (panelW + gap);
            int cy = y0 + (i / cols) * (panelH + gap);
            ShapeGuide guide = guides[i];
            Random r = new Random(100 + i);
            List<StrokePoint> raw;
            switch (guide) {
                case LINE: raw = wobbleLine(r, 70, 200, 320, 100, 26, 15); break;
                case RECTANGLE: raw = wobbleRect(r, 80, 80, 230, 150); break;
                case ELLIPSE: raw = wobbleEllipse(r, 200, 160, 110, 78); break;
                case ARC: raw = wobbleArc(r, 200, 200, 115, 195, 130); break;
                case ANGLE: {
                    raw = new ArrayList<>();
                    raw.addAll(wobbleLine(r, 80, 230, 200, 110, 14, 6));
                    List<StrokePoint> arm = wobbleLine(r, 200, 110, 320, 215, 14, 6);
                    raw.addAll(arm.subList(1, arm.size()));
                    break;
                }
                default: raw = wobbleLine(r, 80, 120, 320, 220, 20, 10);
            }
            List<StrokePoint> snapped = ShapeSnapper.INSTANCE.applyGuide(raw, guide);
            g.setColor(new Color(255, 255, 255, 200));
            g.fill(new RoundRectangle2D.Float(cx, cy, panelW, panelH, 14, 14));
            g.setColor(new Color(0x22, 0x88, 0x88, 0x88));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(cx, cy, panelW, panelH, 14, 14));
            g.setColor(INK);
            g.setFont(new Font("SansSerif", Font.BOLD, 15));
            g.drawString(guide.name(), cx + 14, cy + 24);
            g.setColor(MUTED);
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.drawString(raw.size() + " raw pts → " + snapped.size() + " snapped pts", cx + 14, cy + 42);

            drawPolyline(g, raw, cx + 70, cy + 96, 1.8f, new Color(0x99, 0x99, 0x99, 150), false);
            drawPolyline(g, snapped, cx + 70, cy + 96, 3.2f, ACCENT, false);
            // endpoints
            StrokePoint a = snapped.get(0), b = snapped.get(snapped.size() - 1);
            g.setColor(new Color(0xE0, 0x6C, 0x14));
            g.fillOval((int) (cx + 70 + a.getX() - 4), (int) (cy + 96 + a.getY() - 4), 8, 8);
            g.fillOval((int) (cx + 70 + b.getX() - 4), (int) (cy + 96 + b.getY() - 4), 8, 8);
        }
        // legend panel (6th cell)
        int lx = x0 + 2 * (panelW + gap), ly = y0 + (panelH + gap);
        g.setColor(new Color(255, 255, 255, 200));
        g.fill(new RoundRectangle2D.Float(lx, ly, panelW, panelH, 14, 14));
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.drawString("How it works", lx + 16, ly + 30);
        g.setColor(MUTED);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        String[] lines = {
                "• 5 guides: Line, Rectangle, Ellipse, Arc, Angle",
                "• Auto-detect during freehand drawing (pen)",
                "• Detects straight lines, axis-aligned rectangles,",
                "   ellipses and arcs from raw points",
                "• Pressure is preserved through snapping",
                "• Smoke-tested by 14 unit tests in ShapeSnapperTest"
        };
        for (int i = 0; i < lines.length; i++) g.drawString(lines[i], lx + 16, ly + 64 + i * 26);
        g.setColor(ACCENT);
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(lx + 16, ly + 250, lx + 96, ly + 250);
        g.setColor(new Color(0x99, 0x99, 0x99, 170));
        g.setStroke(new BasicStroke(1.8f));
        g.drawLine(lx + 16, ly + 282, lx + 96, ly + 282);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.drawString("snapped", lx + 110, ly + 255);
        g.drawString("input", lx + 110, ly + 287);

        g.dispose();
        ImageIO.write(img, "png", file);
    }

    static void drawPolyline(Graphics2D g, List<StrokePoint> pts, double ox, double oy, float width, Color c, boolean closed) {
        if (pts.isEmpty()) return;
        Path2D p = new Path2D.Double();
        p.moveTo(ox + pts.get(0).getX(), oy + pts.get(0).getY());
        for (int i = 1; i < pts.size(); i++) p.lineTo(ox + pts.get(i).getX(), oy + pts.get(i).getY());
        if (closed) p.closePath();
        g.setColor(c);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(p);
    }

    // ------------------------------------------------------------------
    // 5) Auto-detect demo using ShapeSnapper.autoDetect
    // ------------------------------------------------------------------
    static void renderAutoShapes(File file) throws Exception {
        int W = 1260, H = 380;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(PAPER);
        g.fillRect(0, 0, W, H);
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString("Auto shape detection — ShapeSnapper.autoDetect(...)", 24, 38);
        g.setColor(MUTED);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        g.drawString("Raw freehand strokes (gray) overlaid with detected geometry (blue); labels show actual detector result", 24, 59);

        Random r = new Random(7);
        Object[][] cases = new Object[4][3];
        cases[0][0] = "wobbly circle";
        cases[0][1] = wobbleEllipse(r, 0, 0, 100, 74);
        cases[1][0] = "wobbly rectangle";
        cases[1][1] = wobbleRect(r, -105, -70, 210, 140);
        cases[2][0] = "wobbly straight line";
        cases[2][1] = wobbleLine(r, -110, -10, 110, 25, 20, 4);
        cases[3][0] = "wobbly triangle (no snap)";
        List<StrokePoint> tri = new ArrayList<>();
        corners(new double[][] { {-100, 72}, {0, -80}, {100, 72}, {-100, 72} }, r, tri, 8, 4.0);
        cases[3][1] = tri;

        int panelW = 292, panelH = 270, gap = 16, x0 = 24, y0 = 78;
        for (int i = 0; i < 4; i++) {
            @SuppressWarnings("unchecked")
            List<StrokePoint> raw = (List<StrokePoint>) cases[i][1];
            List<StrokePoint> det = ShapeSnapper.INSTANCE.autoDetect(raw, 24f);
            int cx = x0 + i * (panelW + gap);
            g.setColor(new Color(255, 255, 255, 205));
            g.fill(new RoundRectangle2D.Float(cx, y0, panelW, panelH, 14, 14));
            g.setColor(new Color(0x22, 0x88, 0x88, 0x88));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(cx, y0, panelW, panelH, 14, 14));
            g.setColor(INK);
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            g.drawString((String) cases[i][0], cx + 14, y0 + 24);
            g.setColor(det == null ? new Color(0xB7, 0x1C, 0x1C) : new Color(0x2E, 0x7D, 0x32));
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.drawString(det == null ? "result: null (kept freehand)" : "result: detected (" + det.size() + " pts)", cx + 14, y0 + 42);
            drawPolyline(g, raw, cx + panelW / 2.0, y0 + 154, 2.0f, new Color(0x99, 0x99, 0x99, 160), true);
            if (det != null) drawPolyline(g, det, cx + panelW / 2.0, y0 + 154, 3.2f, ACCENT, true);
        }
        g.dispose();
        ImageIO.write(img, "png", file);
    }

    // ------------------------------------------------------------------
    // 6) Paper styles swatches (core PaperStyle.color)
    // ------------------------------------------------------------------
    static void renderPapers(File file) throws Exception {
        PaperStyle[] papers = PaperStyle.values();
        int W = 1260, H = 300;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0xF2, 0xF2, 0xF2));
        g.fillRect(0, 0, W, H);
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString("Paper styles — core PaperStyle.color(...)", 24, 38);
        g.setColor(MUTED);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        g.drawString("8 styles including custom pen color; isDark() drives grid contrast and UI contrast", 24, 59);
        int tileW = 140, tileH = 150, gap = 12, x0 = 24, y0 = 82;
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        for (int i = 0; i < papers.length; i++) {
            PaperStyle p = papers[i];
            int cx = x0 + i * (tileW + gap);
            int sampleColor = p == PaperStyle.CUSTOM ? 0xFF2E4A62 : p.color(0xFFF4EDDD);
            g.setColor(new Color(sampleColor, true));
            g.fill(new RoundRectangle2D.Float(cx, y0, tileW, tileH - 36, 10, 10));
            g.setColor(new Color(0x33, 0x00, 0x00, 0x00));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(cx, y0, tileW, tileH - 36, 10, 10));
            boolean dark = p.isDark(0xFFF4EDDD);
            g.setColor(dark ? new Color(0xFF, 0xFF, 0xFF, 200) : new Color(0x21, 0x21, 0x21, 190));
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.drawString(p.name(), cx + 10, y0 + 24);
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g.drawString(p == PaperStyle.TRANSPARENT ? "checker / alpha" : String.format("#%06X", sampleColor & 0xFFFFFF), cx + 10, y0 + 42);
            g.setColor(INK);
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.drawString(p.name(), cx + 4, y0 + tileH - 18);
            g.setColor(MUTED);
            g.drawString(dark ? "dark surface" : "light surface", cx + 4, y0 + tileH - 4);
        }
        g.dispose();
        ImageIO.write(img, "png", file);
    }

    // ------------------------------------------------------------------
    // 7) Composite artwork showcase rendered with Java2D
    // ------------------------------------------------------------------
    static void renderShowcase(File file) throws Exception {
        int W = 1120, H = 760;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(PaperStyle.CREAM.color(0)));
        g.fillRect(0, 0, W, H);
        // dot grid
        g.setColor(new Color(0x1E, 0x00, 0x00, 0x00));
        for (int gx = 32; gx < W; gx += 32)
            for (int gy = 32; gy < H; gy += 32) g.fillOval(gx - 1, gy - 1, 3, 3);

        BrushLibrary lib = BrushLibrary.INSTANCE;
        int y = 108;
        for (String id : new String[] { "basics.pen", "basics.legacy_pencil", "basics.airbrush", "basics.watercolor", "basics.felt_tip_pen" }) {
            Brush b = lib.brush(id);
            if (b == null) continue;
            g.setColor(new Color(0x21, 0x21, 0x21, 170));
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.drawString(b.getName() + "  [" + b.getKind().name() + "]", 64, y - 26);
            drawBrushSample(g, b, 64, y - 18, 520, 62);
            y += 86;
        }

        // Calligraphy quote
        g.setColor(new Color(0x1E, 0x88, 0xE5));
        g.setFont(new Font("Serif", Font.BOLD, 40));
        g.drawString("Roploop 4.0", 650, 130);
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.PLAIN, 16));
        g.drawString("Infinite canvas · 14 brush packs · 182 brushes", 652, 162);
        g.drawString("Layers · Text · Selection · Endless undo", 652, 186);

        // Snapped geometry
        StrokeGuideDemo.draw(g, 660, 230, 340, 170);

        // Highlighter band + text
        g.setColor(new Color(0xFB, 0xC0, 0x2D, 120));
        g.fill(new RoundRectangle2D.Float(640, 430, 400, 34, 14, 14));
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString("Export: PNG · JPG · PDF · SVG · DXF · PSD", 652, 454);

        // color swatch strip
        int[] palette = {0x212121, 0xB71C1C, 0xE64A19, 0xF57C00, 0xFBC02D, 0x689F38, 0x388E3C, 0x00897B, 0x0288D1, 0x303F9F, 0x7B1FA2, 0xC2185B, 0x5D4037, 0x9E9E9E};
        for (int i = 0; i < palette.length; i++) {
            g.setColor(new Color(palette[i] | 0xFF000000));
            g.fillOval(652 + i * 28, 486, 22, 22);
        }

        // footer
        g.setColor(new Color(0x21, 0x21, 0x21, 150));
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.drawString("Java2D approximation for design review — on-device rendering uses StrokePainter (Android Canvas)", 64, H - 28);
        g.dispose();
        ImageIO.write(img, "png", file);
    }

    static class StrokeGuideDemo {
        static void draw(Graphics2D g, double ox, double oy, double w, double h) {
            Random r = new Random(42);
            List<StrokePoint> ellipse = ShapeSnapper.INSTANCE.autoDetect(wobbleEllipse(r, 0, 0, 110, 82), 24f);
            List<StrokePoint> rect = ShapeSnapper.INSTANCE.autoDetect(wobbleRect(r, -80, -60, 160, 120), 24f);
            g.setColor(new Color(0x99, 0x99, 0x99, 150));
            g.setStroke(new BasicStroke(2f));
            Path2D raw = new Path2D.Double();
            boolean first = true;
            for (int i = 0; i <= 30; i++) {
                double a = i / 30.0 * Math.PI * 2;
                double px = ox + 170 + Math.cos(a) * 120, py = oy + 90 + Math.sin(a) * 70;
                if (first) { raw.moveTo(px, py); first = false; } else raw.lineTo(px, py);
            }
            g.draw(raw);
            if (ellipse != null) drawPolyline(g, ellipse, ox + 170, oy + 90, 3f, ACCENT, true);
            if (rect != null) drawPolyline(g, rect, ox + 170, oy + 90, 2f, new Color(0xE0, 0x6C, 0x14, 190), true);
        }
    }

    // ------------------------------------------------------------------
    // 8) Real exporter artifacts written by core exporters
    // ------------------------------------------------------------------
    static Sketch buildSampleSketch() {
        Sketch s = new Sketch();
        s.setBackground(BackgroundStyle.DOTS);
        s.setPaper(PaperStyle.WHITE);

        // Layer 1: pen & calligraphy & highlighter
        Stroke pen = new Stroke(StrokeTool.PEN, 0xFF1E4E8C, 6f, new ArrayList<>(), "basics.pen", 1f);
        List<StrokePoint> rawPen = new ArrayList<>();
        for (int i = 0; i <= 48; i++) {
            float t = i / 48f;
            float pressure = 0.25f + 0.75f * (float) Math.sin(t * Math.PI);
            rawPen.add(new StrokePoint(80f + t * 620f, 220f + (float) Math.sin(t * 2 * Math.PI) * 90f, pressure));
        }
        pen.getPoints().addAll(StrokeSmoother.INSTANCE.chaikin(rawPen, 2));

        Stroke callig = new Stroke(StrokeTool.PEN, 0xFF8D5B2B, 9f, new ArrayList<>(), "basics.dynamic_pen", 1f);
        for (int i = 0; i <= 36; i++) {
            float t = i / 36f;
            callig.add(110f + t * 540f, 470f + (float) Math.sin(t * 3 * Math.PI) * 46f, 0.4f + 0.6f * Math.abs((float) Math.sin(t * 2 * Math.PI)));
        }

        Stroke hl = new Stroke(StrokeTool.HIGHLIGHTER, 0xFFFBC02D, 6f, new ArrayList<>(), "basics.pen", 1f);
        for (int i = 0; i <= 24; i++) {
            float t = i / 24f;
            hl.add(120f + t * 520f, 600f + t * 12f, 1f);
        }

        List<Stroke> layer1 = new ArrayList<>();
        layer1.add(pen);
        layer1.add(callig);
        layer1.add(hl);
        s.addStrokeGroup(layer1);

        // Layer 2: shapes
        s.addLayer();
        Random r = new Random(11);
        List<Stroke> shapes = new ArrayList<>();
        List<StrokePoint> rawRect = wobbleRect(r, 760, 120, 250, 170);
        List<StrokePoint> snapRect = ShapeSnapper.INSTANCE.applyGuide(rawRect, ShapeGuide.RECTANGLE);
        shapes.add(new Stroke(StrokeTool.PEN, 0xFFB71C1C, 5f, new ArrayList<>(snapRect), "basics.pen", 1f));
        List<StrokePoint> rawEll = wobbleEllipse(r, 885, 470, 120, 82);
        List<StrokePoint> snapEll = ShapeSnapper.INSTANCE.applyGuide(rawEll, ShapeGuide.ELLIPSE);
        shapes.add(new Stroke(StrokeTool.PEN, 0xFF1F9E9E, 5f, new ArrayList<>(snapEll), "basics.pen", 1f));
        s.addStrokeGroup(shapes);

        s.addText(new TextItem("Roploop 4.0", 90f, 120f, 54f, 0xFF212121, 0f, true, false, 1f));
        s.addText(new TextItem("Vector export sample", 770f, 360f, 30f, 0xFF303F9F, 0f, false, true, 1f));
        return s;
    }

    static void writeExportSamples(File out) throws Exception {
        Sketch s = buildSampleSketch();
        // SVG (vector, basic text)
        String svg = SvgExporter.INSTANCE.export(s, new SvgOptions(1f, false, true, true));
        Files.write(new File(out, "sample.svg").toPath(), svg.getBytes(StandardCharsets.UTF_8));
        // Vector PDF (Base14 Latin text)
        byte[] pdf = PdfExporter.INSTANCE.exportVector(s);
        Files.write(new File(out, "sample_vector.pdf").toPath(), pdf);
        // DXF
        String dxf = DxfExporter.INSTANCE.export(s);
        Files.write(new File(out, "sample.dxf").toPath(), dxf.getBytes(StandardCharsets.UTF_8));
        // ROPLOOP2 project file
        // PSD from a Java2D render of the same model (raster placeholder; Android exports the live canvas)
        int w = 640, h = 400;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(0x1E, 0x4E, 0x8C));
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new java.awt.geom.CubicCurve2D.Double(40, 150, 180, 20, 320, 260, 590, 90));
        g.setColor(new Color(0xB7, 0x1C, 0x1C));
        g.setStroke(new BasicStroke(4f));
        g.draw(new RoundRectangle2D.Double(60, 230, 190, 120, 4, 4));
        g.setColor(new Color(0x1F, 0x9E, 0x9E));
        g.draw(new Ellipse2D.Double(340, 200, 200, 140));
        g.setColor(new Color(0xFB, 0xC0, 0x2D, 150));
        g.setStroke(new BasicStroke(16f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(70, 355, 560, 365);
        g.setColor(INK);
        g.setFont(new Font("SansSerif", Font.BOLD, 34));
        g.drawString("Roploop 4.0", 56, 70);
        g.dispose();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        byte[] psd = PsdWriter.INSTANCE.writeArgb(argb, w, h);
        Files.write(new File(out, "sample.psd").toPath(), psd);
    }

    // ------------------------------------------------------------------
    // legacy core drawing helpers (used by renderCanvas)
    // ------------------------------------------------------------------
    static void drawStroke(Graphics2D g, Stroke s) {
        if (s.isEmpty() || s.getTool() == StrokeTool.ERASER) return;
        int col = s.getColor();
        Color rgb = new Color((col >> 16) & 0xFF, (col >> 8) & 0xFF, col & 0xFF);
        g.setColor(s.getTool() == StrokeTool.HIGHLIGHTER
                ? new Color(rgb.getRed(), rgb.getGreen(), rgb.getBlue(), 110)
                : rgb);

        List<StrokePoint> pts = s.getPoints();
        if (pts.size() == 1) {
            Vec2 p = CAMERA.worldToScreen(pts.get(0).getX(), pts.get(0).getY());
            float w = PressureInk.INSTANCE.widthFor(s.getBaseWidth(), pts.get(0).getPressure()) * CAMERA.getScale();
            g.fillOval((int) (p.getX() - w / 2), (int) (p.getY() - w / 2), (int) w, (int) w);
            return;
        }

        if (s.hasPressureVariation()) {
            List<Float> ws = s.widths();
            for (int i = 0; i < pts.size() - 1; i++) {
                float width = Math.max(0.5f, (ws.get(i) + ws.get(i + 1)) / 2f * CAMERA.getScale());
                g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Vec2 a = CAMERA.worldToScreen(pts.get(i).getX(), pts.get(i).getY());
                Vec2 b = CAMERA.worldToScreen(pts.get(i + 1).getX(), pts.get(i + 1).getY());
                g.drawLine((int) a.getX(), (int) a.getY(), (int) b.getX(), (int) b.getY());
            }
            return;
        }

        float base = s.getTool() == StrokeTool.HIGHLIGHTER ? s.getBaseWidth() * 3.5f : s.getBaseWidth();
        g.setStroke(new BasicStroke(base * CAMERA.getScale(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawSmooth(g, s);
    }

    static void drawSmooth(Graphics2D g, Stroke s) {
        List<StrokePoint> pts = s.getPoints();
        GeneralPath path = new GeneralPath();
        path.moveTo(pts.get(0).getX(), pts.get(0).getY());
        for (float[] seg : StrokePathBuilder.INSTANCE.segments(pts)) {
            path.quadTo(seg[0], seg[1], seg[2], seg[3]);
        }
        AffineTransform aff = new AffineTransform();
        aff.scale(CAMERA.getScale(), CAMERA.getScale());
        aff.translate(CAMERA.getTx() / CAMERA.getScale(), CAMERA.getTy() / CAMERA.getScale());
        g.draw(aff.createTransformedShape(path));
    }
}
