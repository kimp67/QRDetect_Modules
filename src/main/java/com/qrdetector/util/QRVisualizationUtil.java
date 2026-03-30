package com.qrdetector.util;

import com.qrdetector.model.QRDetectionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * QR 코드 감지 결과를 이미지에 시각화하는 유틸리티.
 *
 * <h3>시각화 요소</h3>
 * <ul>
 *   <li>QR 코드 경계 사각형 (초록색 박스)</li>
 *   <li>Finder pattern 꼭짓점 (빨간 점)</li>
 *   <li>중심 십자가 (파란색)</li>
 *   <li>회전 방향 화살표</li>
 *   <li>정보 텍스트 오버레이</li>
 * </ul>
 */
public class QRVisualizationUtil {

    private static final Logger log = LoggerFactory.getLogger(QRVisualizationUtil.class);

    /* ── 색상 팔레트 ───────────────────────────────────────────── */
    private static final Color COLOR_BOX          = new Color(0, 220, 80, 220);
    private static final Color COLOR_CORNER        = new Color(255, 60, 60, 240);
    private static final Color COLOR_CENTER        = new Color(30, 130, 255, 240);
    private static final Color COLOR_TEXT_BG       = new Color(0, 0, 0, 160);
    private static final Color COLOR_TEXT_FG       = new Color(255, 255, 255);
    private static final Color COLOR_ARROW         = new Color(255, 200, 0, 220);
    private static final Color COLOR_GRID          = new Color(180, 180, 180, 60);

    private static final int CORNER_RADIUS  = 6;
    private static final int CENTER_CROSS   = 14;
    private static final float BOX_STROKE   = 2.5f;

    private QRVisualizationUtil() {}

    /* ── 공개 API ─────────────────────────────────────────────── */

    /**
     * 감지 결과를 원본 이미지 위에 시각화하여 파일로 저장한다.
     *
     * @param sourceImage 원본 이미지
     * @param result      감지 결과
     * @param outputFile  저장 파일
     * @throws IOException 파일 저장 실패 시
     */
    public static void visualize(BufferedImage sourceImage,
                                 QRDetectionResult result,
                                 File outputFile) throws IOException {
        if (sourceImage == null || result == null || outputFile == null) return;

        // 원본 이미지 복사
        BufferedImage canvas = deepCopy(sourceImage);
        Graphics2D g = canvas.createGraphics();
        setupGraphics(g);

        // 격자 오버레이 (약하게)
        drawGrid(g, canvas.getWidth(), canvas.getHeight());

        // QR 경계 다각형
        drawQRBoundary(g, result);

        // Finder pattern 꼭짓점
        drawCornerPoints(g, result);

        // 중심 십자가
        drawCenter(g, result);

        // 회전 방향 화살표
        drawRotationArrow(g, result);

        // 정보 텍스트
        drawInfoOverlay(g, result, canvas.getWidth(), canvas.getHeight());

        g.dispose();

        // 파일 저장
        String fmt = getExtension(outputFile.getName());
        ImageIO.write(canvas, fmt, outputFile);
        log.info("Visualization saved: {}", outputFile.getAbsolutePath());
    }

    /* ── 그리기 메서드 ────────────────────────────────────────── */

    private static void drawGrid(Graphics2D g, int w, int h) {
        g.setColor(COLOR_GRID);
        g.setStroke(new BasicStroke(0.5f));
        int cols = 12, rows = 7;
        for (int i = 1; i < cols; i++) {
            int x = w * i / cols;
            g.drawLine(x, 0, x, h);
        }
        for (int i = 1; i < rows; i++) {
            int y = h * i / rows;
            g.drawLine(0, y, w, y);
        }
    }

    private static void drawQRBoundary(Graphics2D g, QRDetectionResult r) {
        float[] cx = r.getCornerX();
        float[] cy = r.getCornerY();
        int n = cx.length;
        if (n < 3) return;

        // 볼록 껍질 형태의 다각형 (0=BL, 1=TL, 2=TR 순)
        int[] xs, ys;
        if (n >= 4 && r.getCornerX()[3] != 0) {
            // 4점: BL(0), TL(1), TR(2), BR (alignment)
            // ZXing alignment 은 오른쪽 아래 부근
            xs = new int[]{(int)cx[1], (int)cx[2], (int)cx[3], (int)cx[0]};
            ys = new int[]{(int)cy[1], (int)cy[2], (int)cy[3], (int)cy[0]};
        } else {
            // 3점: TL(1), TR(2), BL(0) → 세 꼭짓점 + BR 추정
            float brX = cx[2] + (cx[0] - cx[1]);
            float brY = cy[2] + (cy[0] - cy[1]);
            xs = new int[]{(int)cx[1], (int)cx[2], (int)brX, (int)cx[0]};
            ys = new int[]{(int)cy[1], (int)cy[2], (int)brY, (int)cy[0]};
        }

        g.setColor(COLOR_BOX);
        g.setStroke(new BasicStroke(BOX_STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawPolygon(xs, ys, 4);
    }

    private static void drawCornerPoints(Graphics2D g, QRDetectionResult r) {
        float[] cx = r.getCornerX();
        float[] cy = r.getCornerY();
        g.setColor(COLOR_CORNER);
        g.setStroke(new BasicStroke(2.0f));
        for (int i = 0; i < cx.length; i++) {
            int x = (int)(cx[i] - CORNER_RADIUS);
            int y = (int)(cy[i] - CORNER_RADIUS);
            g.fillOval(x, y, CORNER_RADIUS * 2, CORNER_RADIUS * 2);
            // 꼭짓점 번호
            g.setColor(COLOR_TEXT_FG);
            g.setFont(new Font("SansSerif", Font.BOLD, 11));
            g.drawString(String.valueOf(i), (int)cx[i] + 8, (int)cy[i] - 4);
            g.setColor(COLOR_CORNER);
        }
    }

    private static void drawCenter(Graphics2D g, QRDetectionResult r) {
        int cx = (int) r.getCenterX();
        int cy = (int) r.getCenterY();
        g.setColor(COLOR_CENTER);
        g.setStroke(new BasicStroke(2.5f));
        g.drawLine(cx - CENTER_CROSS, cy, cx + CENTER_CROSS, cy);
        g.drawLine(cx, cy - CENTER_CROSS, cx, cy + CENTER_CROSS);
        g.fillOval(cx - 4, cy - 4, 8, 8);
    }

    private static void drawRotationArrow(Graphics2D g, QRDetectionResult r) {
        double angle = Math.toRadians(r.getRotationAngleDeg());
        int cx = (int) r.getCenterX();
        int cy = (int) r.getCenterY();
        int len = 50;

        int ex = cx + (int)(Math.cos(angle) * len);
        int ey = cy + (int)(Math.sin(angle) * len);

        g.setColor(COLOR_ARROW);
        g.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(cx, cy, ex, ey);

        // 화살촉
        double arrowAngle = Math.atan2(ey - cy, ex - cx);
        int tipLen = 10;
        int ax1 = ex - (int)(tipLen * Math.cos(arrowAngle - 0.4));
        int ay1 = ey - (int)(tipLen * Math.sin(arrowAngle - 0.4));
        int ax2 = ex - (int)(tipLen * Math.cos(arrowAngle + 0.4));
        int ay2 = ey - (int)(tipLen * Math.sin(arrowAngle + 0.4));
        g.drawLine(ex, ey, ax1, ay1);
        g.drawLine(ex, ey, ax2, ay2);
    }

    private static void drawInfoOverlay(Graphics2D g, QRDetectionResult r,
                                        int imgW, int imgH) {
        String[] lines = {
            "QR: " + truncate(r.getQrData(), 30),
            String.format("Center : (%.0f, %.0f)  [%.2f%%, %.2f%%]",
                r.getCenterX(), r.getCenterY(),
                r.getNormalizedCenterX() * 100,
                r.getNormalizedCenterY() * 100),
            String.format("Rotation: %.2f°", r.getRotationAngleDeg()),
            String.format("Size   : %.1f px", r.getEstimatedSizePx()),
            String.format("Image  : %d×%d", r.getImageWidth(), r.getImageHeight())
        };

        Font font = new Font("Monospaced", Font.PLAIN, 14);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics(font);
        int lineH = fm.getHeight() + 2;
        int padding = 8;
        int boxW = 0;
        for (String line : lines) boxW = Math.max(boxW, fm.stringWidth(line));
        boxW += padding * 2;

        int bx = 10;
        int by = imgH - lines.length * lineH - padding * 2 - 10;

        // 배경
        g.setColor(COLOR_TEXT_BG);
        g.fillRoundRect(bx, by, boxW, lines.length * lineH + padding * 2, 8, 8);

        // 텍스트
        g.setColor(COLOR_TEXT_FG);
        for (int i = 0; i < lines.length; i++) {
            g.drawString(lines[i], bx + padding, by + padding + fm.getAscent() + i * lineH);
        }
    }

    /* ── 유틸리티 ─────────────────────────────────────────────── */

    private static void setupGraphics(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,   RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,      RenderingHints.VALUE_RENDER_QUALITY);
    }

    private static BufferedImage deepCopy(BufferedImage src) {
        BufferedImage copy = new BufferedImage(
                src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static String getExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0) return "png";
        String ext = filename.substring(dot + 1).toLowerCase();
        return ext.equals("jpg") ? "jpeg" : ext;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "null";
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }
}
