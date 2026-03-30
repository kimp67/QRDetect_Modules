package com.qrdetector.detector;

import com.google.zxing.*;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.qrdetector.model.QRDetectionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.List;

/**
 * FHD 이미지에서 QR 코드를 감지·디코딩하는 핵심 모듈.
 *
 * <h3>처리 흐름</h3>
 * <pre>
 *  BufferedImage (FHD 1920×1080)
 *       │
 *       ▼
 *  전처리 (그레이스케일, 이진화, 선택적 스케일)
 *       │
 *       ▼
 *  ZXing MultiFormatReader / QRCodeReader
 *       │
 *       ├── 실패 시 → 회전 보정 재시도 (90°/180°/270°)
 *       │
 *       └── 성공 시 → ResultPoint → 중심·각도·크기 계산
 *                         │
 *                         ▼
 *                  QRDetectionResult
 * </pre>
 *
 * <h3>회전 각도 계산</h3>
 * ZXing 이 반환하는 finder pattern 좌표를 이용:
 * <ul>
 *   <li>points[0] = bottom-left finder</li>
 *   <li>points[1] = top-left finder</li>
 *   <li>points[2] = top-right finder</li>
 * </ul>
 * top-left → top-right 벡터의 X 축 기준 각도를 계산하여
 * QR 코드의 회전 상태를 도(degree) 단위로 반환한다.
 */
public class QRCodeDetector {

    private static final Logger log = LoggerFactory.getLogger(QRCodeDetector.class);

    /* ── 감지 파라미터 ────────────────────────────────────────── */

    /** 이동 감지 최소 픽셀 임계값 */
    private final double movementThresholdPx;

    /** 회전 감지 최소 각도 임계값 (도) */
    private final double rotationThresholdDeg;

    /** FHD 이상 이미지에서 성능 개선을 위한 다운스케일 여부 */
    private final boolean enableDownscale;

    /** 다운스케일 비율 (0 < ratio <= 1.0) */
    private final double downscaleRatio;

    /** 감지 재시도 시 이미지 회전 여부 */
    private final boolean enableRotationRetry;

    /* ── 생성자 ───────────────────────────────────────────────── */

    /** 기본 설정 생성자 */
    public QRCodeDetector() {
        this(5.0, 2.0, true, 1.0, true);
    }

    /**
     * 상세 설정 생성자.
     *
     * @param movementThresholdPx  이동 감지 픽셀 임계값
     * @param rotationThresholdDeg 회전 감지 각도 임계값
     * @param enableDownscale      다운스케일 활성화
     * @param downscaleRatio       다운스케일 비율 (e.g., 0.5 = 50%)
     * @param enableRotationRetry  90° 회전 재시도 활성화
     */
    public QRCodeDetector(double movementThresholdPx,
                          double rotationThresholdDeg,
                          boolean enableDownscale,
                          double downscaleRatio,
                          boolean enableRotationRetry) {
        this.movementThresholdPx  = movementThresholdPx;
        this.rotationThresholdDeg = rotationThresholdDeg;
        this.enableDownscale      = enableDownscale;
        this.downscaleRatio       = Math.min(1.0, Math.max(0.1, downscaleRatio));
        this.enableRotationRetry  = enableRotationRetry;
    }

    /* ── 공개 API ─────────────────────────────────────────────── */

    /**
     * 이미지 파일로부터 QR 코드를 감지한다.
     *
     * @param imageFile 입력 이미지 파일 (FHD JPEG/PNG 권장)
     * @return 감지 성공 시 {@link QRDetectionResult}, 실패 시 {@code null}
     */
    public QRDetectionResult detect(File imageFile) {
        if (imageFile == null || !imageFile.exists()) {
            log.error("Image file not found: {}", imageFile);
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(imageFile);
            if (image == null) {
                log.error("Cannot read image: {}", imageFile.getAbsolutePath());
                return null;
            }
            return detect(image, imageFile.getName());
        } catch (IOException e) {
            log.error("IO error reading image: {}", imageFile.getAbsolutePath(), e);
            return null;
        }
    }

    /**
     * BufferedImage 로부터 QR 코드를 감지한다.
     *
     * @param image       입력 이미지
     * @param imageSource 이미지 식별 문자열 (파일명 등)
     * @return 감지 성공 시 {@link QRDetectionResult}, 실패 시 {@code null}
     */
    public QRDetectionResult detect(BufferedImage image, String imageSource) {
        if (image == null) return null;

        // ── 전체 감지 시작 시간 ──
        long totalStart = System.currentTimeMillis();

        int origW = image.getWidth();
        int origH = image.getHeight();

        // RGB 이미지 보장 (ZXing BufferedImageLuminanceSource 는 INT_RGB 권장)
        BufferedImage rgbImage = toRgb(image);

        // 다운스케일 이미지 준비 (성능 최적화용)
        BufferedImage processImage = prepareImage(rgbImage);
        double scaleFactor = (processImage == rgbImage) ? 1.0 :
                (double) processImage.getWidth() / origW;

        // ── QR 디코딩(문자열 추출) 시간 측정 시작 ──
        long decodeStart = System.currentTimeMillis();

        // 1차 시도: 원본 방향
        Result result = tryDecode(processImage);

        // 2차 시도: 90° 단위 회전 재시도
        if (result == null && enableRotationRetry) {
            int[] retryAngles = {90, 180, 270};
            for (int angle : retryAngles) {
                BufferedImage rotated = rotateImage(processImage, angle);
                result = tryDecode(rotated);
                if (result != null) {
                    log.debug("QR decoded after {}° rotation", angle);
                    // 좌표를 원본 기준으로 역변환
                    result = compensateRotation(result, angle,
                            processImage.getWidth(), processImage.getHeight());
                    break;
                }
            }
        }

        // ── QR 디코딩 소요 시간 확정 ──
        long qrDecodingTimeMs = System.currentTimeMillis() - decodeStart;

        if (result == null) {
            log.debug("No QR code found in: {}", imageSource);
            return null;
        }

        // ── 4개 코너포인트 좌표 계산 시간 측정 시작 ──
        long cornerStart = System.currentTimeMillis();

        QRDetectionResult detectionResult =
                buildResult(result, imageSource, origW, origH, scaleFactor,
                            qrDecodingTimeMs, cornerStart, totalStart);

        log.debug("Detection timing: total={}ms, decode={}ms, corner={}ms",
                detectionResult.getTotalDetectionTimeMs(),
                detectionResult.getQrDecodingTimeMs(),
                detectionResult.getCornerDetectionTimeMs());

        return detectionResult;
    }

    /* ── 내부 메서드: 전처리 ─────────────────────────────────── */

    /**
     * 이미지를 INT_RGB 타입으로 보장한다.
     * ZXing BufferedImageLuminanceSource 는 INT_RGB 에서 ResultPoint 를 정상 반환한다.
     */
    private BufferedImage toRgb(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_RGB) return src;
        BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(),
                                              BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return rgb;
    }

    /**
     * 이미지 전처리.
     * - INT_RGB 유지 (ZXing 호환성)
     * - 선택적 다운스케일
     */
    private BufferedImage prepareImage(BufferedImage src) {
        // 다운스케일 (성능 최적화) - RGB 유지
        if (enableDownscale && downscaleRatio < 1.0) {
            int newW = (int)(src.getWidth()  * downscaleRatio);
            int newH = (int)(src.getHeight() * downscaleRatio);
            BufferedImage scaled = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                               RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, newW, newH);
            g.drawImage(src, 0, 0, newW, newH, null);
            g.dispose();
            return scaled;
        }
        return src;
    }

    /** 이미지를 그레이스케일로 변환 (미사용, 호환성 유지용) */
    @SuppressWarnings("unused")
    private BufferedImage toGrayscale(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_BYTE_GRAY) return src;
        BufferedImage gray = new BufferedImage(src.getWidth(), src.getHeight(),
                                               BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gray.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return gray;
    }

    /** ZXing 디코딩 시도 - QRCodeReader 직접 사용으로 ResultPoint 보장 */
    private Result tryDecode(BufferedImage image) {
        try {
            LuminanceSource source = new BufferedImageLuminanceSource(image);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));

            Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);

            // QRCodeReader 직접 사용: finder pattern ResultPoint 를 확실히 반환
            com.google.zxing.qrcode.QRCodeReader qrReader =
                    new com.google.zxing.qrcode.QRCodeReader();
            return qrReader.decode(bitmap, hints);

        } catch (NotFoundException e) {
            return null;
        } catch (Exception e) {
            log.warn("Decode error: {}", e.getMessage());
            return null;
        }
    }

    /* ── 내부 메서드: 이미지 회전 ─────────────────────────────── */

    /**
     * 이미지를 지정 각도(시계방향)로 회전.
     *
     * @param src   원본 이미지
     * @param angle 회전 각도 (90, 180, 270)
     * @return 회전된 이미지
     */
    private BufferedImage rotateImage(BufferedImage src, int angle) {
        int w = src.getWidth();
        int h = src.getHeight();

        int newW = (angle == 90 || angle == 270) ? h : w;
        int newH = (angle == 90 || angle == 270) ? w : h;

        BufferedImage rotated = new BufferedImage(newW, newH, src.getType());
        Graphics2D g = rotated.createGraphics();
        g.translate(newW / 2.0, newH / 2.0);
        g.rotate(Math.toRadians(angle));
        g.translate(-w / 2.0, -h / 2.0);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return rotated;
    }

    /**
     * 회전된 이미지에서 얻은 ResultPoint 를 원본 좌표계로 변환.
     */
    private Result compensateRotation(Result result, int rotatedAngle, int origW, int origH) {
        if (result == null) return null;
        ResultPoint[] pts = result.getResultPoints();
        if (pts == null) return result;

        ResultPoint[] newPts = new ResultPoint[pts.length];
        for (int i = 0; i < pts.length; i++) {
            float x = pts[i].getX();
            float y = pts[i].getY();

            float nx, ny;
            switch (rotatedAngle) {
                case 90:  nx = y;          ny = origW - x; break;
                case 180: nx = origW - x;  ny = origH - y; break;
                case 270: nx = origH - y;  ny = x;         break;
                default:  nx = x;          ny = y;         break;
            }
            newPts[i] = new ResultPoint(nx, ny);
        }

        return new Result(result.getText(),
                          result.getRawBytes(),
                          newPts,
                          result.getBarcodeFormat(),
                          result.getTimestamp());
    }

    /* ── 내부 메서드: 결과 빌드 ───────────────────────────────── */

    /**
     * ZXing Result → QRDetectionResult 변환.
     *
     * <h4>finder pattern 배치</h4>
     * <pre>
     *   [1]──[2]
     *    │
     *   [0]
     * </pre>
     * points[0] = bottom-left
     * points[1] = top-left
     * points[2] = top-right
     *
     * @param qrDecodingTimeMs QR 디코딩(ZXing decode 호출)에 걸린 시간 (ms)
     * @param cornerStart      코너포인트 좌표 계산 시작 시점 (currentTimeMillis)
     * @param totalStart       전체 감지 시작 시점 (currentTimeMillis)
     */
    private QRDetectionResult buildResult(Result zxResult,
                                          String imageSource,
                                          int origW, int origH,
                                          double scaleFactor,
                                          long qrDecodingTimeMs,
                                          long cornerStart,
                                          long totalStart) {
        ResultPoint[] pts = zxResult.getResultPoints();

        // pts 가 null 이거나 3점 미만인 경우 부분 복원 시도
        if (pts == null || pts.length < 3) {
            log.debug("Result points insufficient ({}), attempting coordinate estimation",
                      pts == null ? 0 : pts.length);
            long now = System.currentTimeMillis();
            long cornerDetectionTimeMs = now - cornerStart;
            long totalDetectionTimeMs  = now - totalStart;

            double estimatedCx   = origW / 2.0;
            double estimatedCy   = origH / 2.0;
            double estimatedSize = Math.min(origW, origH) * 0.2;
            float[] fallbackX = {(float)estimatedCx};
            float[] fallbackY = {(float)estimatedCy};
            return new QRDetectionResult(
                    imageSource, zxResult.getText(),
                    fallbackX, fallbackY,
                    estimatedCx, estimatedCy,
                    0.0, estimatedSize,
                    now,
                    qrDecodingTimeMs,
                    cornerDetectionTimeMs,
                    totalDetectionTimeMs,
                    origW, origH);
        }

        // 좌표를 원본 이미지 기준으로 스케일 보정
        float[] cx = new float[pts.length];
        float[] cy = new float[pts.length];
        for (int i = 0; i < pts.length; i++) {
            cx[i] = (float)(pts[i].getX() / scaleFactor);
            cy[i] = (float)(pts[i].getY() / scaleFactor);
        }

        // ── 중심 좌표 계산 ──
        // 세 finder pattern 의 무게 중심
        double centerX, centerY;
        if (pts.length >= 4 && pts[3] != null) {
            // alignment pattern 이 있으면 4점 평균
            centerX = (cx[0] + cx[1] + cx[2] + cx[3]) / 4.0;
            centerY = (cy[0] + cy[1] + cy[2] + cy[3]) / 4.0;
        } else {
            // 세 finder pattern 의 중심 (대각 꼭짓점 중점 이용)
            // bottom-left(0), top-right(2) 의 중점 ≈ 전체 중심
            centerX = (cx[0] + cx[2]) / 2.0;
            centerY = (cy[0] + cy[2]) / 2.0;
        }

        // ── 회전 각도 계산 ──
        // top-left(1) → top-right(2) 벡터의 X축 기준 각도
        double dx = cx[2] - cx[1];
        double dy = cy[2] - cy[1];
        double rotationDeg = Math.toDegrees(Math.atan2(dy, dx));
        // 정규화: (-180, 180]
        rotationDeg = normalizeAngle(rotationDeg);

        // ── 크기 추정 ──
        // top-left ~ top-right 간 거리 (픽셀)
        double sizePx = Math.hypot(dx, dy);

        // ── 4개 코너포인트 좌표 계산 소요 시간 확정 ──
        long now = System.currentTimeMillis();
        long cornerDetectionTimeMs = now - cornerStart;
        long totalDetectionTimeMs  = now - totalStart;

        log.debug("QR detected: data='{}', center=({},{}), angle={}°, size={}px, " +
                  "timing: total={}ms, decode={}ms, corner={}ms",
                zxResult.getText(),
                String.format("%.1f", centerX), String.format("%.1f", centerY),
                String.format("%.2f", rotationDeg), String.format("%.1f", sizePx),
                totalDetectionTimeMs, qrDecodingTimeMs, cornerDetectionTimeMs);

        return new QRDetectionResult(
                imageSource,
                zxResult.getText(),
                cx, cy,
                centerX, centerY,
                rotationDeg,
                sizePx,
                now,
                qrDecodingTimeMs,
                cornerDetectionTimeMs,
                totalDetectionTimeMs,
                origW, origH
        );
    }

    /**
     * 각도를 (-180, 180] 범위로 정규화.
     */
    private double normalizeAngle(double deg) {
        while (deg >  180.0) deg -= 360.0;
        while (deg <= -180.0) deg += 360.0;
        return deg;
    }

    /* ── Getters ──────────────────────────────────────────────── */

    public double getMovementThresholdPx()  { return movementThresholdPx; }
    public double getRotationThresholdDeg() { return rotationThresholdDeg; }
}
