package com.qrdetector.analyzer;

import com.qrdetector.model.QRDetectionResult;
import com.qrdetector.model.QRMotionEvent;
import com.qrdetector.model.QRMotionEvent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 연속 프레임 간 QR 코드의 움직임을 분석하는 모듈.
 *
 * <h3>감지 항목</h3>
 * <ul>
 *   <li><b>Translation</b>  : 화면 내 위치 이동 (상/하/좌/우 + 대각선)</li>
 *   <li><b>Vertical Move</b>: Y축 상하 이동 (VERTICAL_UP / VERTICAL_DOWN)</li>
 *   <li><b>Rotation</b>     : QR 코드 자체 회전 (CW / CCW)</li>
 *   <li><b>Scale</b>        : 크기 변화 (SCALE_UP / SCALE_DOWN)</li>
 * </ul>
 *
 * <h3>임계값 설명</h3>
 * <pre>
 *  movementThresholdPx   ─ 위치 이동 최소 픽셀 (기본 5px)
 *  rotationThresholdDeg  ─ 회전 최소 각도    (기본 2°)
 *  scaleThreshold        ─ 크기 변화 비율   (기본 0.05 = 5%)
 * </pre>
 */
public class QRMotionAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(QRMotionAnalyzer.class);

    /* ── 임계값 ───────────────────────────────────────────────── */

    /** 위치 이동 최소 픽셀 */
    private final double movementThresholdPx;

    /** 회전 감지 최소 각도 */
    private final double rotationThresholdDeg;

    /** 크기 변화 임계값 비율 (1.0 기준) */
    private final double scaleThreshold;

    /* ── 생성자 ───────────────────────────────────────────────── */

    /** 기본 파라미터 생성자 */
    public QRMotionAnalyzer() {
        this(5.0, 2.0, 0.05);
    }

    /**
     * 파라미터 생성자.
     *
     * @param movementThresholdPx  이동 감지 최소 픽셀
     * @param rotationThresholdDeg 회전 감지 최소 각도(도)
     * @param scaleThreshold       크기 변화 감지 최소 비율 (e.g., 0.05 = 5%)
     */
    public QRMotionAnalyzer(double movementThresholdPx,
                             double rotationThresholdDeg,
                             double scaleThreshold) {
        this.movementThresholdPx  = movementThresholdPx;
        this.rotationThresholdDeg = rotationThresholdDeg;
        this.scaleThreshold       = scaleThreshold;
    }

    /* ── 공개 API ─────────────────────────────────────────────── */

    /**
     * 이전/현재 프레임 감지 결과를 비교하여 움직임 이벤트를 생성한다.
     *
     * @param prev 이전 프레임 결과 (null 이면 null 반환)
     * @param curr 현재 프레임 결과 (null 이면 null 반환)
     * @return {@link QRMotionEvent} 또는 {@code null}
     */
    public QRMotionEvent analyze(QRDetectionResult prev, QRDetectionResult curr) {
        if (prev == null || curr == null) {
            log.debug("analyze: prev or curr is null, skipping");
            return null;
        }

        // ── 기본 수치 계산 ──
        double deltaX = curr.getCenterX() - prev.getCenterX();
        double deltaY = curr.getCenterY() - prev.getCenterY();
        double horizontalMovePx = Math.abs(deltaX);
        double verticalMovePx   = Math.abs(deltaY);
        double totalMovePx      = Math.hypot(deltaX, deltaY);

        // ── 회전 변화량 계산 (각도 차이를 [-180, 180] 범위로) ──
        double rotationDelta = normalizeAngleDelta(
                curr.getRotationAngleDeg() - prev.getRotationAngleDeg());

        // ── 크기 변화 비율 ──
        double scaleRatio = (prev.getEstimatedSizePx() > 0)
                ? curr.getEstimatedSizePx() / prev.getEstimatedSizePx()
                : 1.0;

        // ── 경과 시간 ──
        long elapsedMs = curr.getTimestampMs() - prev.getTimestampMs();

        // ── 움직임 유형 판정 ──
        List<MotionType> types = classifyMotion(
                deltaX, deltaY, horizontalMovePx, verticalMovePx,
                rotationDelta, scaleRatio);

        // ── 주 이동 방향 ──
        Direction direction = calcPrimaryDirection(deltaX, deltaY, horizontalMovePx, verticalMovePx);

        // ── 회전 방향 ──
        RotationDirection rotDir = calcRotationDirection(rotationDelta);

        log.debug("Motion: dX={} dY={} rot={}° scale={} types={}",
                String.format("%.1f", deltaX), String.format("%.1f", deltaY),
                String.format("%.2f", rotationDelta), String.format("%.3f", scaleRatio),
                types);

        return new QRMotionEvent(
                prev, curr,
                deltaX, deltaY,
                horizontalMovePx, verticalMovePx, totalMovePx,
                rotationDelta, scaleRatio, elapsedMs,
                types.toArray(new MotionType[0]),
                direction, rotDir);
    }

    /* ── 내부 메서드: 움직임 유형 분류 ──────────────────────────── */

    private List<MotionType> classifyMotion(
            double deltaX, double deltaY,
            double hMovePx, double vMovePx,
            double rotDelta, double scaleRatio) {

        List<MotionType> types = new ArrayList<>();

        // 위치 이동 판정
        if (hMovePx >= movementThresholdPx || vMovePx >= movementThresholdPx) {
            types.add(MotionType.TRANSLATION);

            // 수직 이동
            if (vMovePx >= movementThresholdPx) {
                types.add(deltaY < 0 ? MotionType.VERTICAL_UP : MotionType.VERTICAL_DOWN);
            }
            // 수평 이동
            if (hMovePx >= movementThresholdPx) {
                types.add(deltaX < 0 ? MotionType.HORIZONTAL_LEFT : MotionType.HORIZONTAL_RIGHT);
            }
        }

        // 회전 판정
        if (Math.abs(rotDelta) >= rotationThresholdDeg) {
            types.add(rotDelta > 0 ? MotionType.ROTATION_CW : MotionType.ROTATION_CCW);
        }

        // 크기(Scale) 판정
        if (Math.abs(scaleRatio - 1.0) >= scaleThreshold) {
            types.add(scaleRatio > 1.0 ? MotionType.SCALE_UP : MotionType.SCALE_DOWN);
        }

        if (types.isEmpty()) {
            types.add(MotionType.NONE);
        }
        return types;
    }

    /* ── 내부 메서드: 주 이동 방향 계산 ─────────────────────────── */

    /**
     * 8방향 중 주 이동 방향을 결정한다.
     * X/Y 움직임 비율에 따라 대각선(UP_LEFT 등) 혹은 단방향을 반환.
     *
     * 대각선 판정: |dx| / |dy| 비율이 0.33 ~ 3.0 범위이면 대각선으로 간주.
     */
    private Direction calcPrimaryDirection(
            double deltaX, double deltaY,
            double hMove, double vMove) {

        boolean moveH = hMove >= movementThresholdPx;
        boolean moveV = vMove >= movementThresholdPx;

        if (!moveH && !moveV) return Direction.NONE;

        if (moveH && moveV) {
            double ratio = hMove / vMove;
            if (ratio >= 0.33 && ratio <= 3.0) {
                // 대각선
                if (deltaX < 0 && deltaY < 0) return Direction.UP_LEFT;
                if (deltaX > 0 && deltaY < 0) return Direction.UP_RIGHT;
                if (deltaX < 0 && deltaY > 0) return Direction.DOWN_LEFT;
                return Direction.DOWN_RIGHT;
            }
            // 한쪽이 압도적으로 큼 → 단방향
        }

        if (hMove > vMove) {
            return deltaX < 0 ? Direction.LEFT : Direction.RIGHT;
        } else {
            return deltaY < 0 ? Direction.UP : Direction.DOWN;
        }
    }

    /* ── 내부 메서드: 회전 방향 ──────────────────────────────────── */

    private RotationDirection calcRotationDirection(double rotDelta) {
        if (Math.abs(rotDelta) < rotationThresholdDeg) return RotationDirection.NONE;
        return rotDelta > 0 ? RotationDirection.CLOCKWISE : RotationDirection.COUNTER_CLOCKWISE;
    }

    /* ── 내부 메서드: 각도 정규화 ────────────────────────────────── */

    /**
     * 각도 차이를 [-180, 180] 범위로 정규화.
     * 예: 350° 차이 → -10°
     */
    private double normalizeAngleDelta(double delta) {
        while (delta >  180.0) delta -= 360.0;
        while (delta <= -180.0) delta += 360.0;
        return delta;
    }

    /* ── 배치 분석 ────────────────────────────────────────────── */

    /**
     * 감지 결과 목록을 받아 연속 프레임 간의 모든 움직임 이벤트를 반환한다.
     *
     * @param results 시간 순으로 정렬된 감지 결과 목록
     * @return 움직임 이벤트 목록 (크기 = results.size() - 1)
     */
    public List<QRMotionEvent> analyzeSequence(List<QRDetectionResult> results) {
        List<QRMotionEvent> events = new ArrayList<>();
        if (results == null || results.size() < 2) return events;

        for (int i = 1; i < results.size(); i++) {
            QRMotionEvent event = analyze(results.get(i - 1), results.get(i));
            if (event != null) {
                events.add(event);
            }
        }
        return events;
    }

    /* ── 움직임 요약 ──────────────────────────────────────────── */

    /**
     * 이벤트 목록을 사람이 읽기 쉬운 요약 문자열로 변환한다.
     */
    public String summarizeEvents(List<QRMotionEvent> events) {
        if (events == null || events.isEmpty()) return "No motion events";

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Total frames: %d%n", events.size() + 1));

        double totalDx = 0, totalDy = 0, totalRot = 0;
        int cntTranslation = 0, cntRotCW = 0, cntRotCCW = 0;
        int cntScaleUp = 0, cntScaleDown = 0;

        for (QRMotionEvent e : events) {
            totalDx  += e.getDeltaX();
            totalDy  += e.getDeltaY();
            totalRot += e.getRotationDeltaDeg();
            if (e.hasMotionType(MotionType.TRANSLATION))    cntTranslation++;
            if (e.hasMotionType(MotionType.ROTATION_CW))    cntRotCW++;
            if (e.hasMotionType(MotionType.ROTATION_CCW))   cntRotCCW++;
            if (e.hasMotionType(MotionType.SCALE_UP))       cntScaleUp++;
            if (e.hasMotionType(MotionType.SCALE_DOWN))     cntScaleDown++;
        }

        sb.append(String.format("Total displacement  : (%.1f, %.1f) px%n", totalDx, totalDy));
        sb.append(String.format("Total rotation      : %.2f°%n", totalRot));
        sb.append(String.format("Translation frames  : %d%n", cntTranslation));
        sb.append(String.format("Rotation CW frames  : %d%n", cntRotCW));
        sb.append(String.format("Rotation CCW frames : %d%n", cntRotCCW));
        sb.append(String.format("Scale-up frames     : %d%n", cntScaleUp));
        sb.append(String.format("Scale-down frames   : %d%n", cntScaleDown));

        return sb.toString();
    }

    /* ── Getters ──────────────────────────────────────────────── */

    public double getMovementThresholdPx()  { return movementThresholdPx; }
    public double getRotationThresholdDeg() { return rotationThresholdDeg; }
    public double getScaleThreshold()       { return scaleThreshold; }
}
